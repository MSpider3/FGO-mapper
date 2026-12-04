package io.github.fgomapper.record

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import androidx.core.content.ContextCompat
import io.github.fgomapper.capture.GlFanout
import io.github.fgomapper.keymap.KeymapServer
import io.github.fgomapper.mapper.Muxer
import io.github.fgomapper.mapper.MuxerSink
import io.github.fgomapper.mapper.Sample
import io.github.fgomapper.mapper.Track
import io.github.fgomapper.mapper.VideoGeometry
import io.github.fgomapper.settings.RecordingSettings
import io.github.lib_automata.Size
import timber.log.Timber
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * One recording (capture doc §3): GlFanout draws into an AVC encoder's input surface, game audio
 * goes through [AudioCapture], both into one MP4 via [MuxerSink]. Nothing about the capture is
 * recreated; start and stop only attach and detach the encoder target. Use from one thread.
 */
class Recording private constructor(
    private val fanout: GlFanout,
    private val file: RecordingFile,
    private val muxer: MediaMuxer,
    private val sink: MuxerSink<MediaFormat>,
    private val codec: MediaCodec,
    private val input: Surface,
    private val codecThread: HandlerThread,
    private val eos: CountDownLatch,
    private val audio: AudioCapture?,
    /** Null when audio is on; else why not, for the "no game audio" toast. */
    val noAudioReason: String?,
) {
    /** What [stop] left behind; null [Result.name] means nothing was saved. */
    data class Result(val name: String?, val durationSec: Double, val stats: GlFanout.EncoderStats?)

    @Volatile
    private var stopping = false

    /** Finishes the file: detach from GL, end and drain the encoder, stop the muxer, publish. Blocks a few seconds at most. */
    fun stop(): Result {
        stopping = true
        val stats = fanout.stopEncoding()
        runCatching { codec.signalEndOfInputStream() }
        if (!eos.await(STOP_TIMEOUT_MS, TimeUnit.MILLISECONDS)) Timber.tag(TAG).w("video encoder didn't drain in time")
        audio?.stop()
        runCatching { codec.stop() }
        codec.release()
        input.release()
        codecThread.quitSafely()
        val keep = try {
            sink.stop()
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "muxer stop failed")
            false
        }
        runCatching { muxer.release() }
        file.finish(keep)
        val duration = sink.videoDurationUs / 1e6
        Timber.tag(TAG).i(
            "recording %s %s duration=%.1fs frames=%d redrawn=%d dropped=%d early-samples-dropped=%d",
            if (keep) "saved" else "failed, deleted", file.name, duration,
            stats?.frames ?: 0, stats?.redrawn ?: 0, stats?.dropped ?: 0, sink.dropped,
        )
        return Result(file.name.takeIf { keep }, duration, stats)
    }

    companion object {
        private const val TAG = "FgoMapper/Record"
        private const val FPS = 30
        private const val BITRATE = 8_000_000
        private const val IFRAME_SEC = 2
        private const val STOP_TIMEOUT_MS = 2_000L

        /**
         * Starts recording [source]-sized frames from [fanout]. [onError] reports an encoder failure
         * mid-recording, on a codec thread; the caller should then [stop]. Throws if it can't start.
         */
        fun start(
            context: Context,
            projection: MediaProjection,
            fanout: GlFanout,
            source: Size,
            server: KeymapServer,
            settings: RecordingSettings = RecordingSettings(1080, FPS, BITRATE, audioEnabled = true),
            onError: (Throwable) -> Unit,
        ): Recording {
            val undo = ArrayDeque<() -> Unit>()
            try {
                val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).also { undo.addFirst(it::release) }
                val (format, size, actualFps) = videoFormat(codec.codecInfo, source, settings)

                val (file, muxer) = RecordingFile.create(context, server)
                undo.addFirst {
                    muxer.release()
                    file.finish(keep = false)
                }

                val (audioOn, noAudioReason) = when {
                    !settings.audioEnabled -> false to null
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> false to "needs Android 10"
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                        false to "microphone permission off"
                    else -> true to null
                }
                val sink = MuxerSink(AndroidMuxer(muxer), if (audioOn) setOf(Track.VIDEO, Track.AUDIO) else setOf(Track.VIDEO)) {
                    // Samples before the muxer started were dropped, the first key frame with them.
                    runCatching { codec.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) }
                }

                val eos = CountDownLatch(1)
                val codecThread = HandlerThread("RecordCodec").apply { start() }
                undo.addFirst { codecThread.quitSafely() }
                var recording: Recording? = null
                codec.setCallback(
                    object : MediaCodec.Callback() {
                        override fun onInputBufferAvailable(codec: MediaCodec, index: Int) = Unit // surface input

                        override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
                            try {
                                sink.write(Track.VIDEO, codec.getOutputBuffer(index)!!, Sample(info.offset, info.size, info.presentationTimeUs, info.flags))
                                codec.releaseOutputBuffer(index, false)
                                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) eos.countDown()
                            } catch (e: Exception) {
                                fail(e)
                            }
                        }

                        override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) = sink.addTrack(Track.VIDEO, format)

                        override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) = fail(e)

                        private fun fail(e: Exception) {
                            eos.countDown()
                            // Buffers still queued while stop() releases the codec throw; that's expected.
                            // Before start() returns, recording is null: the caller's stop runs after it.
                            if (recording?.stopping == true) return
                            Timber.tag(TAG).e(e, "video encoder failed")
                            onError(e)
                        }
                    },
                    Handler(codecThread.looper),
                )
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                val input = codec.createInputSurface().also { undo.addFirst(it::release) }
                codec.start()
                undo.addFirst { runCatching { codec.stop() } }

                @Suppress("MissingPermission") // checked in audioOn
                val audio = if (audioOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    try {
                        AudioCapture(projection, sink)
                    } catch (e: Exception) {
                        Timber.tag(TAG).e(e, "game audio unavailable, recording video only")
                        sink.abandon(Track.AUDIO)
                        null
                    }
                } else {
                    null
                }
                undo.addFirst { audio?.stop() }

                fanout.startEncoding(input, size, actualFps)
                Timber.tag(TAG).i(
                    "recording started encoder=%s software=%s %dx%d@%dfps %dkbps audio=%s source=%dx%d → %s",
                    codec.name, isSoftware(codec.codecInfo), size.width, size.height, actualFps,
                    format.getInteger(MediaFormat.KEY_BIT_RATE) / 1000,
                    if (!settings.audioEnabled) "disabled" else if (audio != null) "on" else "off (${noAudioReason ?: "capture failed"})",
                    source.width, source.height, file.name,
                )
                return Recording(
                    fanout, file, muxer, sink, codec, input, codecThread, eos, audio,
                    if (!settings.audioEnabled) null else noAudioReason ?: if (audio == null) "capture failed" else null,
                ).also { recording = it }
            } catch (e: Exception) {
                undo.forEach { runCatching(it) }
                throw e
            }
        }

        /**
         * Picks output size/fps/bitrate from [settings], capping height at 720p on software-only
         * encoders (Waydroid's `OMX.google.h264.encoder`) and falling back to 30 fps if 60 fps is unsupported.
         */
        private fun videoFormat(info: MediaCodecInfo, source: Size, settings: RecordingSettings): Triple<MediaFormat, Size, Int> {
            val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val video = checkNotNull(caps.videoCapabilities) { "${info.name} has no video capabilities" }
            val software = isSoftware(info)
            val heights = when {
                software -> listOf(720)
                settings.heightPx == null -> listOf(source.height, 1080, 720).distinct()
                settings.heightPx <= 720 -> listOf(720)
                else -> listOf(1080, 720)
            }
            val fpsCandidates = listOf(settings.fps, FPS).distinct()
            var pickedSize: Size? = null
            var pickedFps = FPS
            for (fps in fpsCandidates) {
                val match = heights.map { VideoGeometry.fit(source, it, video.widthAlignment, video.heightAlignment) }
                    .firstOrNull { video.areSizeAndRateSupported(it.width, it.height, fps.toDouble()) }
                if (match != null) {
                    pickedSize = match
                    pickedFps = fps
                    break
                }
            }
            val size = pickedSize ?: error("${info.name} supports neither 1080p nor 720p at ${settings.fps}/$FPS fps for a ${source.width}x${source.height} screen")
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, size.width, size.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, video.bitrateRange.clamp(settings.bitrateBps))
                setInteger(MediaFormat.KEY_FRAME_RATE, pickedFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, IFRAME_SEC)
            }
            return Triple(format, size, pickedFps)
        }

        // The name check runs on every API: Waydroid (Android 13) reports OMX.google.h264.encoder
        // as isSoftwareOnly=false, recorded 1080p and dropped over half its frames.
        private fun isSoftware(info: MediaCodecInfo) =
            info.name.startsWith("OMX.google.") || info.name.startsWith("c2.android.") ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info.isSoftwareOnly)
    }

    private class AndroidMuxer(private val muxer: MediaMuxer) : Muxer<MediaFormat> {
        private val info = MediaCodec.BufferInfo()

        override fun addTrack(format: MediaFormat) = muxer.addTrack(format)
        override fun start() = muxer.start()

        // Called under the sink's lock, so one BufferInfo is enough.
        override fun writeSample(track: Int, data: ByteBuffer, sample: Sample) {
            info.set(sample.offset, sample.size, sample.presentationUs, sample.flags)
            muxer.writeSampleData(track, data, info)
        }

        override fun stop() = muxer.stop()
    }
}
