package io.github.fgomapper.mapper

import io.github.fgomapper.mapper.MuxerSink.Companion.FLAG_CODEC_CONFIG
import io.github.fgomapper.mapper.MuxerSink.Companion.FLAG_KEY_FRAME
import io.github.lib_automata.Region
import io.github.lib_automata.Size
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MuxerSinkTest {
    /** Records what a MediaMuxer would be asked to do, and fails like it on misuse. */
    private class FakeMuxer : Muxer<String> {
        val tracks = mutableListOf<String>()
        val written = mutableListOf<Pair<Int, Long>>()
        var started = false
        var stopped = false

        override fun addTrack(format: String): Int {
            check(!started) { "addTrack after start" }
            tracks += format
            return tracks.size - 1
        }

        override fun start() {
            check(!started)
            started = true
        }

        override fun writeSample(track: Int, data: ByteBuffer, sample: Sample) {
            check(started && !stopped) { "write outside start..stop" }
            written += track to sample.presentationUs
        }

        override fun stop() {
            check(started)
            stopped = true
        }
    }

    private val buf: ByteBuffer = ByteBuffer.allocate(16)
    private fun sample(us: Long, flags: Int = 0) = Sample(0, 16, us, flags)

    @Test
    fun `starts only after every track has a format and drops earlier samples`() {
        val muxer = FakeMuxer()
        var onStart = 0
        val sink = MuxerSink(muxer, setOf(Track.VIDEO, Track.AUDIO)) { onStart++ }

        sink.addTrack(Track.VIDEO, "avc")
        assertFalse(muxer.started)
        assertFalse(sink.write(Track.VIDEO, buf, sample(0, FLAG_KEY_FRAME)))
        assertFalse(sink.write(Track.AUDIO, buf, sample(0)))

        sink.addTrack(Track.AUDIO, "aac")
        assertTrue(muxer.started)
        assertEquals(1, onStart)
        assertEquals(listOf("avc", "aac"), muxer.tracks)
        assertEquals(2, sink.dropped)
        assertTrue(muxer.written.isEmpty())
    }

    @Test
    fun `video waits for a key frame, audio does not`() {
        val muxer = FakeMuxer()
        val sink = MuxerSink(muxer, setOf(Track.VIDEO, Track.AUDIO))
        sink.addTrack(Track.VIDEO, "avc")
        sink.addTrack(Track.AUDIO, "aac")

        assertFalse(sink.write(Track.VIDEO, buf, sample(100))) // P-frame before the first key frame
        assertTrue(sink.write(Track.AUDIO, buf, sample(110)))
        assertTrue(sink.write(Track.VIDEO, buf, sample(133, FLAG_KEY_FRAME)))
        assertTrue(sink.write(Track.VIDEO, buf, sample(166)))
        assertEquals(listOf(1 to 110L, 0 to 133L, 0 to 166L), muxer.written)
        assertEquals(33, sink.videoDurationUs)
    }

    @Test
    fun `codec config and empty buffers never reach the muxer`() {
        val muxer = FakeMuxer()
        val sink = MuxerSink(muxer, setOf(Track.VIDEO))
        sink.addTrack(Track.VIDEO, "avc")
        assertFalse(sink.write(Track.VIDEO, buf, sample(0, FLAG_CODEC_CONFIG)))
        assertFalse(sink.write(Track.VIDEO, buf, Sample(0, 0, 10, FLAG_KEY_FRAME)))
        assertTrue(muxer.written.isEmpty())
        assertEquals(0, sink.dropped)
    }

    @Test
    fun `video-only mode starts on the video format and ignores audio`() {
        val muxer = FakeMuxer()
        val sink = MuxerSink(muxer, setOf(Track.VIDEO))
        sink.addTrack(Track.VIDEO, "avc")
        assertTrue(muxer.started)
        sink.addTrack(Track.AUDIO, "aac")
        assertEquals(listOf("avc"), muxer.tracks)
        assertFalse(sink.write(Track.AUDIO, buf, sample(0)))
        assertTrue(sink.write(Track.VIDEO, buf, sample(0, FLAG_KEY_FRAME)))
        assertTrue(sink.stop())
        assertTrue(muxer.stopped)
    }

    @Test
    fun `abandoned audio lets video start alone`() {
        val muxer = FakeMuxer()
        val sink = MuxerSink(muxer, setOf(Track.VIDEO, Track.AUDIO))
        sink.addTrack(Track.VIDEO, "avc")
        assertFalse(muxer.started)
        sink.abandon(Track.AUDIO)
        assertTrue(muxer.started)
        assertTrue(sink.write(Track.VIDEO, buf, sample(0, FLAG_KEY_FRAME)))
    }

    @Test
    fun `stop reports whether the file is playable and drops later samples`() {
        val never = MuxerSink(FakeMuxer(), setOf(Track.VIDEO, Track.AUDIO))
        never.addTrack(Track.VIDEO, "avc")
        assertFalse(never.stop()) // never started: nothing to keep

        val noKeyFrame = MuxerSink(FakeMuxer(), setOf(Track.VIDEO))
        noKeyFrame.addTrack(Track.VIDEO, "avc")
        assertFalse(noKeyFrame.stop())

        val muxer = FakeMuxer()
        val ok = MuxerSink(muxer, setOf(Track.VIDEO))
        ok.addTrack(Track.VIDEO, "avc")
        ok.write(Track.VIDEO, buf, sample(0, FLAG_KEY_FRAME))
        assertTrue(ok.stop())
        assertFalse(ok.write(Track.VIDEO, buf, sample(33)))
        assertFalse(ok.stop()) // second stop is a no-op
        assertEquals(1, muxer.written.size)
    }

    @Test
    fun `fit scales down to 1080p or 720p, keeps aspect and alignment, never scales up`() {
        assertEquals(Size(1920, 1040), VideoGeometry.fit(Size(1920, 1040), 1080)) // Waydroid, already fits
        assertEquals(Size(1280, 692), VideoGeometry.fit(Size(1920, 1040), 720))
        assertEquals(Size(1920, 886), VideoGeometry.fit(Size(2340, 1080), 1080)) // 19.5:9 phone
        assertEquals(Size(1080, 1920), VideoGeometry.fit(Size(1440, 2560), 1080)) // portrait
        assertEquals(Size(1280, 688), VideoGeometry.fit(Size(1920, 1040), 720, alignWidth = 16, alignHeight = 16))
        assertEquals(Size(800, 480), VideoGeometry.fit(Size(800, 480), 720))
    }

    @Test
    fun `letterbox centres the source in the encoder frame`() {
        // 692 was rounded down to even, so the same aspect leaves a 1 px bar.
        assertEquals(Region(1, 0, 1278, 692), VideoGeometry.letterbox(Size(1920, 1040), Size(1280, 692)))
        // Rotated to portrait mid-recording: pillarboxed.
        assertEquals(Region(452, 0, 375, 692), VideoGeometry.letterbox(Size(1040, 1920), Size(1280, 692)))
    }
}
