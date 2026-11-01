package io.github.fgomapper.mapper

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KeymapEditsTest {
    private val one = KeyChord("1")
    private val space = KeyChord("SPACE")
    private val keymap = Keymap(
        linkedMapOf(
            Screen.GLOBAL to mapOf(space to Action.Back()),
            Screen.BATTLE to linkedMapOf(one to Action.Ref("battle.skill.A1"), KeyChord("2") to Action.Ref("battle.skill.A2")),
        ),
    )

    @Test
    fun `with adds, replaces and removes on one screen only`() {
        val added = keymap.with(Screen.CARDS, one, Action.Tap(Point(1, 2)))
        assertEquals(Action.Tap(Point(1, 2)), added.resolve(Screen.CARDS, one))
        assertEquals(Action.Ref("battle.skill.A1"), added.resolve(Screen.BATTLE, one))
        assertEquals(listOf(Screen.GLOBAL, Screen.BATTLE, Screen.CARDS), added.screens.keys.toList())

        val replaced = keymap.with(Screen.BATTLE, one, Action.Back())
        assertEquals(Action.Back(), replaced.resolve(Screen.BATTLE, one))
        assertEquals(listOf(one, KeyChord("2")), replaced.screens[Screen.BATTLE]!!.keys.toList(), "order kept")

        val removed = keymap.with(Screen.BATTLE, one, null)
        assertNull(removed.screens[Screen.BATTLE]!![one])
        assertEquals(Action.Back(), removed.resolve(Screen.BATTLE, space), "global still applies")
        assertEquals(keymap, keymap.with(Screen.BATTLE, one, Action.Ref("battle.skill.A1")))
    }

    @Test
    fun `edits round trip through the codec`() {
        val edited = keymap.withScreen(Screen.STORY, mapOf(KeyChord("S", ctrl = true) to EditPoints.tap(Point(2500, 80), 2560)))
        assertEquals(edited, KeymapCodec.decode(KeymapCodec.encode(edited)))
    }

    @Test
    fun `anchor follows the third the point is in`() {
        assertEquals(Action.Tap(Point(300, 900), Anchor.LEFT), EditPoints.tap(Point(300, 900), 2560))
        assertEquals(Action.Tap(Point(0, 720), Anchor.CENTER), EditPoints.tap(Point(1280, 720), 2560))
        assertEquals(Action.Tap(Point(-260, 1200), Anchor.RIGHT), EditPoints.tap(Point(2300, 1200), 2560))
        // Waydroid 1920x1040: the script area is 2658 wide, so the far right needs a right anchor.
        assertEquals(Action.Tap(Point(-58, 1200), Anchor.RIGHT), EditPoints.tap(Point(2600, 1200), 2658))
    }

    @Test
    fun `points are clamped to the script area`() {
        assertEquals(Action.Tap(Point(0, 1440), Anchor.LEFT), EditPoints.tap(Point(-50, 1500), 2560))
    }

    @Test
    fun `a moved ref becomes a tap and keeps its label`() {
        val moved = EditPoints.moved(Action.Ref("battle.attack", label = "Go"), listOf(Point(1300, 700)), 2560)
        assertEquals(Action.Tap(Point(20, 700), Anchor.CENTER, "Go"), moved)
    }

    @Test
    fun `a moved swipe keeps both ends under one anchor`() {
        // Starts in the left third, ends past 2560: left would be invalid, so centre.
        val moved = EditPoints.moved(Action.Ref("support.list.swipe"), listOf(Point(100, 1100), Point(2600, 400)), 2658)
        assertEquals(Action.Swipe(Point(100 - 1329, 1100), Point(2600 - 1329, 400), Anchor.CENTER), moved)
        assertEquals(Action.Swipe(Point(100, 1100), Point(200, 400), Anchor.LEFT), EditPoints.moved(moved, listOf(Point(100, 1100), Point(200, 400)), 2658))
    }
}
