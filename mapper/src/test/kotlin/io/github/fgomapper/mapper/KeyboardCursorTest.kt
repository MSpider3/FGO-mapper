package io.github.fgomapper.mapper

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KeyboardCursorTest {
    @Test
    fun `starts mid-screen and moves by step, Shift by big step`() {
        val c = KeyboardCursor()
        assertEquals(Point(1600, 720), c.position(3200)) // wide screen centre
        assertTrue(c.move(KeyChord("DPAD_RIGHT"), 3200))
        assertEquals(Point(1600 + KeyboardCursor.STEP, 720), c.position(3200))
        assertTrue(c.move(KeyChord("DPAD_UP", shift = true), 3200))
        assertEquals(Point(1600 + KeyboardCursor.STEP, 720 - KeyboardCursor.BIG_STEP), c.position(3200))
        assertFalse(c.move(KeyChord("ENTER"), 3200))
    }

    @Test
    fun `stays inside the script area`() {
        val c = KeyboardCursor()
        repeat(20) { c.move(KeyChord("DPAD_LEFT", shift = true), 2560) }
        repeat(20) { c.move(KeyChord("DPAD_DOWN", shift = true), 2560) }
        assertEquals(Point(0, 1439), c.position(2560))
        repeat(30) { c.move(KeyChord("DPAD_RIGHT", shift = true), 2560) }
        assertEquals(2559, c.position(2560).x)
        assertEquals(2399, c.position(2400).x) // narrower after a rotation: clamped again
    }

    @Test
    fun `handles arrows and plain Enter, nothing else`() {
        assertTrue(KeyboardCursor.handles(KeyChord("DPAD_DOWN")))
        assertTrue(KeyboardCursor.handles(KeyChord("DPAD_DOWN", shift = true)))
        assertTrue(KeyboardCursor.handles(KeyChord("ENTER")))
        assertFalse(KeyboardCursor.handles(KeyChord("ENTER", shift = true)))
        assertFalse(KeyboardCursor.handles(KeyChord("DPAD_DOWN", ctrl = true)))
        assertFalse(KeyboardCursor.handles(KeyChord("1")))
        assertFalse(KeyboardCursor.isMove(KeyChord("ENTER")))
    }
}
