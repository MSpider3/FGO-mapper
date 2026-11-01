package io.github.fgomapper.record

import android.Manifest
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresPermission
import io.github.fgomapper.mapper.MuxerSink
import io.github.fgomapper.mapper.Sample
import io.github.fgomapper.mapper.Track
import timber.log.Timber

/**
 * Game audio: playback capture on the projection (USAGE_GAME + USAGE_MEDIA) → AAC-LC → [sink]
 * (capture doc §3). Its own thread reads PCM and runs the encoder synchronously. A failure only
 * loses the audio: the sink then starts, or goes on, with video alone.
 */
@RequiresApi(29)
class AudioCapture @RequiresPermission(Manifest.permission.RECORD_AUDIO) constructor(
    projection: MediaProjection,
    private val sink: MuxerSink<MediaFormat>,
) {
    private val record: AudioRecord
    private val codec: MediaCodec
    private val thread = Thread(::loop, "AudioCapture")

    @Volatile
    private var running = true

    init {
        val config = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .build()
        val pcm = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        record = AudioRecord.Builder()
            .setAudioFormat(pcm)
            .setBufferSizeInBytes(maxOf(min, CHUNK) * 4)
            .setAudioPlaybackCaptureConfig(config)
            .build()
        try {
            check(record.state == AudioRecord.STATE_INITIALIZED) { "AudioRecord not initialized" }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            try {
                val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, BITRATE)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, CHUNK)
                }
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.start()
            } catch (e: Exception) {
                codec.release()
                throw e
            }
            record.startRecording()
        } catch (e: Exception) {
            record.release()
            throw e
        }
        thread.start()
    }

    /** Ends the stream, drains the encoder and frees everything. Blocks up to a few seconds. */
    fun stop() {
        running = false
        // Unblocks a read in progress.
        runCatching { record.stop() }
        thread.join(STOP_TIMEOUT_MS)
        runCatching { codec.stop() }
        codec.release()
        record.release()
    }

    private fun loop() {
        val pcm = ByteArray(CHUNK)
        var startUs = -1L
        var frames = 0L
        val info = MediaCodec.BufferInfo()
        try {
            while (true) {
                val last = !running
                var read = if (last) 0 else record.read(pcm, 0, pcm.size)
                if (read < 0) {
                    check(!running) { "AudioRecord.read: $read" }
                    read = 0 // stop() interrupted the read
                }
                // The chunk was captured before read() returned it.
                if (startUs < 0 && read > 0) startUs = System.nanoTime() / 1000 - read / FRAME_BYTES * 1_000_000L / RATE
                val index = if (read > 0 || last) codec.dequeueInputBuffer(if (last) STOP_POLL_US else 0) else -1
                if (index >= 0) {
                    codec.getInputBuffer(index)!!.apply { clear() }.put(pcm, 0, read)
                    val pts = maxOf(startUs, 0) + frames * 1_000_000L / RATE
                    codec.queueInputBuffer(index, 0, read, pts, if (last) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if (last) return drain(info, untilEos = true)
                } else if (!last && read > 0) {
                    Timber.tag(TAG).w("AAC encoder full, %d bytes of audio lost", read)
                }
                // Lost chunks still advance time, so audio stays in sync with the video.
                frames += read / FRAME_BYTES
                drain(info, untilEos = false)
            }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "game audio failed, the video goes on without it")
            sink.abandon(Track.AUDIO)
        }
    }

    private fun drain(info: MediaCodec.BufferInfo, untilEos: Boolean) {
        val deadline = System.nanoTime() + STOP_TIMEOUT_MS * 1_000_000
        while (true) {
            val out = codec.dequeueOutputBuffer(info, if (untilEos) STOP_POLL_US else 0)
            when {
                out == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!untilEos || System.nanoTime() > deadline) return
                out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> sink.addTrack(Track.AUDIO, codec.outputFormat)
                out >= 0 -> {
                    sink.write(Track.AUDIO, codec.getOutputBuffer(out)!!, Sample(info.offset, info.size, info.presentationTimeUs, info.flags))
                    codec.releaseOutputBuffer(out, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    private companion object {
        const val TAG = "FgoMapper/Record"
        const val RATE = 48_000
        const val BITRATE = 128_000
        const val FRAME_BYTES = 4 // 16-bit stereo

        // 1024 frames, one AAC frame: ~21 ms
        const val CHUNK = 1024 * FRAME_BYTES
        const val STOP_POLL_US = 10_000L
        const val STOP_TIMEOUT_MS = 2_000L
    }
}
