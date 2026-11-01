package io.github.fgomapper.mapper

/**
 * Stale-frame rule (docs/architecture.md §3): after a gesture the screen animates, so the next
 * press waits for a frame captured at least [settleNanos] after the gesture ended, giving up
 * [maxWaitNanos] after it ended and using the latest frame. Times share one monotonic clock
 * (`System.nanoTime`, which is also the SurfaceTexture/Image timestamp base). Worker thread only.
 */
class FreshFrameGate(
    private val settleNanos: Long = 250_000_000,
    private val maxWaitNanos: Long = 600_000_000,
) {
    private var freshFrom = Long.MIN_VALUE
    private var giveUpAt = Long.MIN_VALUE

    fun gestureEnded(nowNanos: Long) {
        freshFrom = nowNanos + settleNanos
        giveUpAt = nowNanos + maxWaitNanos
    }

    /** True once [frameNanos] is fresh enough or waiting longer is pointless. */
    fun ready(frameNanos: Long, nowNanos: Long) = frameNanos >= freshFrom || nowNanos >= giveUpAt
}
