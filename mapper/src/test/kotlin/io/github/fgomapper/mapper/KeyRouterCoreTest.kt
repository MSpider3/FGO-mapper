package io.github.fgomapper.mapper

import io.github.fgomapper.mapper.KeyRouterCore.Verdict.ACT
import io.github.fgomapper.mapper.KeyRouterCore.Verdict.CONSUME
import io.github.fgomapper.mapper.KeyRouterCore.Verdict.PASS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KeyRouterCoreTest {
    private val space = KeyChord("SPACE")
    private val pgDn = KeyChord("PAGE_DOWN")
    private val pause = KeyChord("SCROLL_LOCK")
    private val unbound = KeyChord("A")
    private val keymap = Keymap(
        mapOf(
            Screen.GLOBAL to mapOf(
                space to Action.Tap(Point(1280, 720)),
                pgDn to Action.Swipe(Point(1280, 1070), Point(1280, 370)),
                pause to Action.Mapper(MapperCommand.PAUSE),
                KeyChord("F3") to Action.Mapper(MapperCommand.TOGGLE_CURSOR),
            ),
            Screen.BATTLE to mapOf(KeyChord("1") to Action.Ref("battle.skill.A1")),
        )
    )

    private fun KeyRouterCore.down(c: KeyChord, t: Long = 0, fg: Boolean = true, ime: Boolean = false) = onKey(c, true, false, t, fg, ime)
    private fun KeyRouterCore.repeat(c: KeyChord, t: Long) = onKey(c, true, true, t, true, false)
    private fun KeyRouterCore.up(c: KeyChord) = onKey(c, false, false, 0, true, false)

    @Test
    fun `gate truth table`() {
        val core = KeyRouterCore(keymap)
        // chord, fgoForeground, imeVisible -> consume
        assertTrue(core.shouldConsume(space, true, false))
        assertTrue(core.shouldConsume(KeyChord("1"), true, false)) // bound on another screen (ADR-005)
        assertFalse(core.shouldConsume(unbound, true, false))
        assertFalse(core.shouldConsume(KeyChord("SPACE", shift = true), true, false))
        assertFalse(core.shouldConsume(space, false, false))
        assertFalse(core.shouldConsume(space, true, true))
        assertTrue(core.shouldConsume(pause, false, true)) // pause works everywhere

        assertEquals(ACT, core.down(pause))
        assertTrue(core.paused)
        assertFalse(core.shouldConsume(space, true, false))
        core.up(pause)
        assertEquals(ACT, core.down(pause))
        assertFalse(core.paused)
    }

    @Test
    fun `up follows its down even if modifiers or state changed`() {
        val core = KeyRouterCore(keymap)
        assertEquals(ACT, core.down(space))
        assertEquals(CONSUME, core.onKey(space, false, false, 0, fgoForeground = false, imeVisible = true))
        assertEquals(PASS, core.up(space)) // already paired
        assertEquals(PASS, core.down(space, fg = false))
        assertEquals(PASS, core.up(space))
        assertEquals(PASS, core.down(unbound))
        assertEquals(PASS, core.up(unbound))
    }

    @Test
    fun `repeats throttle swipes and swallow the rest`() {
        val core = KeyRouterCore(keymap)
        assertEquals(ACT, core.down(pgDn, t = 1000))
        assertEquals(CONSUME, core.repeat(pgDn, 1399))
        assertEquals(ACT, core.repeat(pgDn, 1400))
        assertEquals(CONSUME, core.repeat(pgDn, 1500))
        assertEquals(ACT, core.repeat(pgDn, 1800))
        assertEquals(CONSUME, core.up(pgDn))

        assertEquals(ACT, core.down(space, t = 0))
        assertEquals(CONSUME, core.repeat(space, 5000))
        // a key held since before FGO came forward keeps passing so the game sees a full DOWN…UP
        val fresh = KeyRouterCore(keymap)
        assertEquals(PASS, fresh.repeat(pgDn, 5000))
        assertEquals(PASS, fresh.up(pgDn))
    }

    @Test
    fun `repeat truth table`() {
        val down = KeyChord("DPAD_DOWN")
        val enter = KeyChord("ENTER")
        val km = Keymap(
            mapOf(
                Screen.GLOBAL to mapOf(space to Action.Tap(Point(0, 720))),
                // A swipe ref is repeatable like a swipe; a tap ref isn't.
                Screen.SUPPORT to mapOf(down to Action.Ref("support.list.swipe")),
                Screen.BATTLE to mapOf(enter to Action.Ref("battle.attack")),
            )
        )
        // chord, then (ms since the first DOWN of a repeat, expected verdict)
        val table = listOf(
            down to listOf(0L to ACT, 50L to CONSUME, 399L to CONSUME, 400L to ACT, 750L to CONSUME, 800L to ACT),
            enter to listOf(0L to ACT, 400L to CONSUME, 5000L to CONSUME),
            space to listOf(0L to ACT, 400L to CONSUME),
        )
        for ((chord, steps) in table) {
            val core = KeyRouterCore(km)
            steps.forEachIndexed { i, (t, verdict) ->
                assertEquals(verdict, if (i == 0) core.down(chord, t) else core.repeat(chord, t), "$chord at $t")
            }
            assertEquals(CONSUME, core.up(chord), "$chord up")
        }
        // Paused mid-hold (the pause key is a different key): the rest is swallowed, nothing acts.
        val core = KeyRouterCore(km)
        assertEquals(ACT, core.down(down, 0))
        core.togglePause()
        assertEquals(CONSUME, core.repeat(down, 400))
        assertEquals(CONSUME, core.up(down))
    }

    @Test
    fun `key names are loggable only in fgo without ime`() {
        val core = KeyRouterCore(keymap)
        assertTrue(core.mayLog(fgoForeground = true, imeVisible = false))
        assertFalse(core.mayLog(fgoForeground = false, imeVisible = false))
        assertFalse(core.mayLog(fgoForeground = true, imeVisible = true))
        assertFalse(core.mayLog(fgoForeground = false, imeVisible = true))
    }

    @Test
    fun `cursor takes arrows and Enter only while on`() {
        val core = KeyRouterCore(keymap)
        val left = KeyChord("DPAD_LEFT")
        val enter = KeyChord("ENTER")
        assertFalse(core.shouldConsume(left, true, false)) // unbound, cursor off
        assertEquals(ACT, core.down(KeyChord("F3")))
        assertTrue(core.cursor.on)
        assertTrue(core.shouldConsume(left, true, false))
        assertTrue(core.shouldConsume(KeyChord("DPAD_UP", shift = true), true, false))
        assertTrue(core.shouldConsume(enter, true, false))
        assertFalse(core.shouldConsume(KeyChord("ENTER", ctrl = true), true, false))
        assertFalse(core.shouldConsume(left, true, true)) // a text field gets it
        assertFalse(core.shouldConsume(left, false, false)) // FGO not in front

        assertEquals(ACT, core.down(left))
        assertEquals(ACT, core.repeat(left, 10)) // held arrows keep moving, no 400 ms limit
        assertEquals(ACT, core.repeat(left, 20))
        core.up(left)
        assertEquals(ACT, core.down(enter, 30))
        assertEquals(CONSUME, core.repeat(enter, 40)) // one tap per press
        core.up(enter)

        core.up(KeyChord("F3"))
        assertEquals(ACT, core.down(KeyChord("F3")))
        assertFalse(core.cursor.on)
        assertEquals(PASS, core.down(left))
    }

    @Test
    fun `turning off from notification passes all keys including pause and clears cursor`() {
        val core = KeyRouterCore(keymap)
        assertTrue(core.enabled)
        assertEquals(ACT, core.down(KeyChord("F3")))
        core.up(KeyChord("F3"))
        assertTrue(core.cursor.on)

        // Hold space before turning off, then turn off while held.
        assertEquals(ACT, core.down(space))
        core.setEnabled(false)
        assertFalse(core.enabled)
        assertFalse(core.cursor.on)

        // Paired UP still consumed so game doesn't see a lone UP.
        assertEquals(CONSUME, core.up(space))
        // All new presses (even pauseChord and cursor) pass untouched.
        assertFalse(core.shouldConsume(space, fgoForeground = true, imeVisible = false))
        assertFalse(core.shouldConsume(pause, fgoForeground = true, imeVisible = false))
        assertEquals(PASS, core.down(space))
        assertEquals(PASS, core.down(pause))
        assertEquals(PASS, core.up(space))
        assertEquals(PASS, core.up(pause))

        // Turning back on restores normal routing.
        core.setEnabled(true)
        assertTrue(core.enabled)
        assertTrue(core.shouldConsume(space, fgoForeground = true, imeVisible = false))
        assertEquals(ACT, core.down(space))
        assertEquals(CONSUME, core.up(space))
    }
}
