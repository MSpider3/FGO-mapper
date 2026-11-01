package io.github.fgomapper.mapper

import java.nio.ByteBuffer

/** What [MuxerSink] needs of `MediaMuxer`; [F] is `MediaFormat` on Android, anything in tests. */
interface Muxer<F> {
    fun addTrack(format: F): Int
    fun start()
    fun writeSample(track: Int, data: ByteBuffer, sample: Sample)
    fun stop()
}

/** One encoded buffer: `MediaCodec.BufferInfo`'s fields. */
data class Sample(val offset: Int, val size: Int, val presentationUs: Long, val flags: Int)

enum class Track { VIDEO, AUDIO }

/**
 * Thread-safe front of the MP4 muxer, fed by the video codec callbacks and the audio thread
 * (capture doc §3). `MediaMuxer` must have every track added before `start()` and rejects samples
 * before it, so: start once all of [tracks] have a format, drop what comes earlier, and drop
 * video until its first key frame (a file can't start on a P-frame). [onStart] runs once the
 * muxer starts, inside the lock; the recorder asks the encoder for a key frame there.
 */
class MuxerSink<F>(private val muxer: Muxer<F>, tracks: Set<Track>, private val onStart: () -> Unit = {}) {
    private val expected = tracks.toMutableSet()
    private val indices = HashMap<Track, Int>()
    private var started = false
    private var stopped = false
    private var videoKeyed = false
    private var firstVideoUs = 0L
    private var lastVideoUs = 0L

    /** Samples dropped: before start, after stop, or video before its first key frame. */
    var dropped = 0
        private set

    /** First to last written video frame. */
    val videoDurationUs: Long
        @Synchronized get() = if (videoKeyed) lastVideoUs - firstVideoUs else 0L

    /** A codec's output format. A track not in [tracks], or a second format, is ignored. */
    @Synchronized
    fun addTrack(track: Track, format: F) {
        if (started || stopped || track !in expected || track in indices) return
        indices[track] = muxer.addTrack(format)
        maybeStart()
    }

    /** [track] will never come (audio failed): start without it. No-op once started. */
    @Synchronized
    fun abandon(track: Track) {
        if (started || stopped) return
        expected -= track
        maybeStart()
    }

    /** False when [sample] was not written. Codec-config and empty buffers are skipped: the format carries the config. */
    @Synchronized
    fun write(track: Track, data: ByteBuffer, sample: Sample): Boolean {
        if (sample.flags and FLAG_CODEC_CONFIG != 0 || sample.size == 0) return false
        val index = indices[track]
        if (!started || stopped || index == null || track !in expected) return drop()
        if (track == Track.VIDEO) {
            if (!videoKeyed) {
                if (sample.flags and FLAG_KEY_FRAME == 0) return drop()
                videoKeyed = true
                firstVideoUs = sample.presentationUs
            }
            lastVideoUs = maxOf(lastVideoUs, sample.presentationUs)
        }
        muxer.writeSample(index, data, sample)
        return true
    }

    /**
     * Stops the muxer if it started (a second call is a no-op). True when the file holds video, so
     * it plays; false means delete it. A muxer `stop()` failure is thrown.
     */
    @Synchronized
    fun stop(): Boolean {
        if (stopped) return false
        stopped = true
        if (!started) return false
        muxer.stop()
        return videoKeyed
    }

    private fun maybeStart() {
        // An abandoned track that already had its format stays in the muxer, empty.
        if (Track.VIDEO !in expected || !indices.keys.containsAll(expected)) return
        muxer.start()
        started = true
        onStart()
    }

    private fun drop(): Boolean {
        dropped++
        return false
    }

    companion object {
        // MediaCodec.BUFFER_FLAG_* values; :mapper has no Android classes.
        const val FLAG_KEY_FRAME = 1
        const val FLAG_CODEC_CONFIG = 2
        const val FLAG_END_OF_STREAM = 4
    }
}
