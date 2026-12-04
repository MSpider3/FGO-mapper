package io.github.fgomapper.mapper

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Translates primary mouse button press/drag/release and scroll-wheel events into touchscreen
 * gestures for Android 14+ devices where Unity ignores `SOURCE_MOUSE` natively.
 * Main thread only.
 */
class MouseTouchTracker(
    private val touchSlopPx: Float = DEFAULT_TOUCH_SLOP_PX,
    private val scrollDistancePx: Float = DEFAULT_SCROLL_DISTANCE_PX,
) {
    enum class PointerAction { DOWN, MOVE, UP, CANCEL }

    sealed interface MouseGesture {
        data class Tap(val x: Float, val y: Float) : MouseGesture
        data class Swipe(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val durationMs: Long) : MouseGesture
    }

    private var tracking = false
    private var downX = 0f
    private var downY = 0f
    private var downTimeMs = 0L
    private var scrollAccum = 0f
    private var lastScrollMs = Long.MIN_VALUE

    fun reset() {
        tracking = false
        scrollAccum = 0f
        lastScrollMs = Long.MIN_VALUE
    }

    /**
     * Feed one mouse pointer event. Returns a [MouseGesture] on [PointerAction.UP] when [active]
     * is true and a matching [PointerAction.DOWN] was tracked; returns `null` otherwise.
     */
    fun onPointer(
        action: PointerAction,
        x: Float,
        y: Float,
        timeMs: Long,
        active: Boolean,
    ): MouseGesture? = when (action) {
        PointerAction.DOWN -> {
            if (active) {
                tracking = true
                downX = x
                downY = y
                downTimeMs = timeMs
            } else {
                tracking = false
            }
            null
        }
        PointerAction.MOVE -> {
            if (tracking && !active) tracking = false
            null
        }
        PointerAction.UP -> {
            val wasTracking = tracking
            tracking = false
            if (!wasTracking || !active) {
                null
            } else if (hypot(x - downX, y - downY) <= touchSlopPx) {
                MouseGesture.Tap(x, y)
            } else {
                val duration = (timeMs - downTimeMs).coerceIn(MIN_SWIPE_MS, MAX_SWIPE_MS)
                MouseGesture.Swipe(downX, downY, x, y, duration)
            }
        }
        PointerAction.CANCEL -> {
            tracking = false
            null
        }
    }

    /**
     * Converts a vertical wheel scroll (`vScroll > 0` up, `< 0` down) into one bounded swipe
     * centered at `(x, y)` clamped within `[minY, maxY]`, throttled so continuous ticks don't
     * cancel active accessibility gestures.
     */
    fun onScroll(
        x: Float,
        y: Float,
        vScroll: Float,
        timeMs: Long,
        minY: Float,
        maxY: Float,
        active: Boolean,
    ): MouseGesture.Swipe? {
        if (!active) {
            scrollAccum = 0f
            return null
        }
        if (vScroll == 0f || maxY <= minY) return null
        if (scrollAccum != 0f && (vScroll > 0f) != (scrollAccum > 0f)) {
            scrollAccum = 0f
        }
        scrollAccum += vScroll
        if (abs(scrollAccum) < SCROLL_THRESHOLD) return null
        val scrollingUp = scrollAccum > 0f
        scrollAccum = 0f
        if (lastScrollMs != Long.MIN_VALUE && timeMs - lastScrollMs < SCROLL_COOLDOWN_MS) {
            return null
        }
        lastScrollMs = timeMs
        val travel = min(scrollDistancePx, maxY - minY)
        val half = travel / 2f
        val center = y.coerceIn(minY + half, maxY - half)
        val y1 = if (scrollingUp) center - half else center + half
        val y2 = if (scrollingUp) center + half else center - half
        return MouseGesture.Swipe(x, y1, x, y2, SCROLL_SWIPE_MS)
    }

    companion object {
        const val DEFAULT_TOUCH_SLOP_PX = 12f
        const val MIN_SWIPE_MS = 50L
        const val MAX_SWIPE_MS = 1500L
        const val DEFAULT_SCROLL_DISTANCE_PX = 280f
        const val SCROLL_THRESHOLD = 0.5f
        const val SCROLL_SWIPE_MS = 160L
        const val SCROLL_COOLDOWN_MS = 200L

        /**
         * Single policy shared by service source registration and event translation: only claim
         * `SOURCE_MOUSE` while FGO is active and neither Waydroid's fake_touch nor an input-heavy
         * overlay mode needs raw mouse events.
         */
        fun shouldIntercept(
            enabled: Boolean,
            fgoForeground: Boolean,
            paused: Boolean,
            editing: Boolean,
            imeVisible: Boolean,
            waydroidCovers: Boolean,
        ): Boolean = enabled && fgoForeground && !paused && !editing && !imeVisible && !waydroidCovers
    }
}
