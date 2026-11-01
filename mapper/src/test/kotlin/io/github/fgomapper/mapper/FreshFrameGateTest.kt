package io.github.fgomapper.mapper

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FreshFrameGateTest {
    private val ms = 1_000_000L

    @Test
    fun `no gesture yet means any frame will do`() {
        assertTrue(FreshFrameGate().ready(frameNanos = 0, nowNanos = 0))
    }

    @Test
    fun `waits for a frame 250 ms after the gesture, up to 600 ms`() {
        val gate = FreshFrameGate()
        val end = 10_000 * ms
        gate.gestureEnded(end)
        assertFalse(gate.ready(frameNanos = end + 100 * ms, nowNanos = end + 300 * ms)) // pre-tap animation frame
        assertTrue(gate.ready(frameNanos = end + 250 * ms, nowNanos = end + 300 * ms))
        assertFalse(gate.ready(frameNanos = end - 50 * ms, nowNanos = end + 599 * ms))
        assertTrue(gate.ready(frameNanos = end - 50 * ms, nowNanos = end + 600 * ms)) // give up: latest frame
    }
}
