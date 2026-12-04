package io.github.fgomapper.mapper

import io.github.fgomapper.mapper.MouseTouchTracker.MouseGesture
import io.github.fgomapper.mapper.MouseTouchTracker.PointerAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MouseTouchTrackerTest {
    @Test
    fun `short click emits tap`() {
        val tracker = MouseTouchTracker(touchSlopPx = 12f)
        assertNull(tracker.onPointer(PointerAction.DOWN, 500f, 300f, 1000L, active = true))
        assertNull(tracker.onPointer(PointerAction.MOVE, 504f, 303f, 1020L, active = true))
        assertEquals(
            MouseGesture.Tap(504f, 303f),
            tracker.onPointer(PointerAction.UP, 504f, 303f, 1040L, active = true),
        )
    }

    @Test
    fun `drag beyond slop emits swipe with clamped duration`() {
        val tracker = MouseTouchTracker(touchSlopPx = 12f)
        assertNull(tracker.onPointer(PointerAction.DOWN, 1300f, 600f, 1000L, active = true))
        assertNull(tracker.onPointer(PointerAction.MOVE, 1300f, 400f, 1100L, active = true))
        assertEquals(
            MouseGesture.Swipe(1300f, 600f, 1300f, 200f, 250L),
            tracker.onPointer(PointerAction.UP, 1300f, 200f, 1250L, active = true),
        )

        // Very quick or very long drags clamp into [50, 1500] ms.
        assertNull(tracker.onPointer(PointerAction.DOWN, 100f, 100f, 2000L, active = true))
        assertEquals(
            MouseGesture.Swipe(100f, 100f, 300f, 100f, 50L),
            tracker.onPointer(PointerAction.UP, 300f, 100f, 2010L, active = true),
        )
        assertNull(tracker.onPointer(PointerAction.DOWN, 100f, 100f, 3000L, active = true))
        assertEquals(
            MouseGesture.Swipe(100f, 100f, 300f, 100f, 1500L),
            tracker.onPointer(PointerAction.UP, 300f, 100f, 8000L, active = true),
        )
    }

    @Test
    fun `inactive state or cancel suppresses gesture`() {
        val tracker = MouseTouchTracker()
        assertNull(tracker.onPointer(PointerAction.DOWN, 100f, 100f, 0L, active = false))
        assertNull(tracker.onPointer(PointerAction.UP, 100f, 100f, 50L, active = false))

        assertNull(tracker.onPointer(PointerAction.DOWN, 100f, 100f, 100L, active = true))
        assertNull(tracker.onPointer(PointerAction.MOVE, 120f, 120f, 120L, active = false))
        assertNull(tracker.onPointer(PointerAction.UP, 120f, 120f, 150L, active = true))

        assertNull(tracker.onPointer(PointerAction.DOWN, 100f, 100f, 200L, active = true))
        assertNull(tracker.onPointer(PointerAction.CANCEL, 100f, 100f, 220L, active = true))
        assertNull(tracker.onPointer(PointerAction.UP, 100f, 100f, 250L, active = true))
    }

    @Test
    fun `wheel scroll emits bounded directional swipe with cooldown and edge clamping`() {
        val tracker = MouseTouchTracker(scrollDistancePx = 280f)
        // Wheel down (vScroll < 0) drags finger upward (y1 > y2).
        assertEquals(
            MouseGesture.Swipe(1200f, 640f, 1200f, 360f, MouseTouchTracker.SCROLL_SWIPE_MS),
            tracker.onScroll(1200f, 500f, -1f, 1000L, minY = 0f, maxY = 1080f, active = true),
        )
        // Rapid consecutive tick within cooldown is throttled cleanly.
        assertNull(tracker.onScroll(1200f, 500f, -1f, 1100L, minY = 0f, maxY = 1080f, active = true))
        // After cooldown, wheel up (vScroll > 0) near top edge clamps within [minY, maxY] preserving travel.
        assertEquals(
            MouseGesture.Swipe(1200f, 0f, 1200f, 280f, MouseTouchTracker.SCROLL_SWIPE_MS),
            tracker.onScroll(1200f, 50f, 1f, 1250L, minY = 0f, maxY = 1080f, active = true),
        )
        // Fractional trackpad ticks accumulate until threshold; reversing direction resets stale delta.
        assertNull(tracker.onScroll(1200f, 500f, -0.3f, 1500L, minY = 0f, maxY = 1080f, active = true))
        assertNull(tracker.onScroll(1200f, 500f, 0.3f, 1520L, minY = 0f, maxY = 1080f, active = true))
        assertEquals(
            MouseGesture.Swipe(1200f, 360f, 1200f, 640f, MouseTouchTracker.SCROLL_SWIPE_MS),
            tracker.onScroll(1200f, 500f, 0.3f, 1540L, minY = 0f, maxY = 1080f, active = true),
        )
        // Inactive state clears delta and emits nothing.
        assertNull(tracker.onScroll(1200f, 500f, -1f, 2000L, minY = 0f, maxY = 1080f, active = false))
    }

    @Test
    fun `interception policy requires active foreground FGO without conflicting modes`() {
        assertEquals(
            true,
            MouseTouchTracker.shouldIntercept(
                enabled = true,
                fgoForeground = true,
                paused = false,
                editing = false,
                imeVisible = false,
                waydroidCovers = false,
            ),
        )
        assertEquals(false, MouseTouchTracker.shouldIntercept(false, true, false, false, false, false))
        assertEquals(false, MouseTouchTracker.shouldIntercept(true, false, false, false, false, false))
        assertEquals(false, MouseTouchTracker.shouldIntercept(true, true, true, false, false, false))
        assertEquals(false, MouseTouchTracker.shouldIntercept(true, true, false, true, false, false))
        assertEquals(false, MouseTouchTracker.shouldIntercept(true, true, false, false, true, false))
        assertEquals(false, MouseTouchTracker.shouldIntercept(true, true, false, false, false, true))
    }
}
