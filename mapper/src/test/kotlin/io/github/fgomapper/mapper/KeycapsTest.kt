package io.github.fgomapper.mapper

import io.github.lib_automata.Location
import io.github.lib_automata.Region
import io.github.lib_automata.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KeycapsTest {
    private val keymap = KeymapCodec.decode(
        """
        { "version": 1, "screens": {
          "global": {
            "SPACE": { "tap": [0, 720], "anchor": "center" },
            "ESCAPE": { "back": true },
            "PAGE_DOWN": { "swipe": [[0, 1070], [0, 370]], "anchor": "center" },
            "F1": { "mapper": "toggle_labels" }
          },
          "battle": {
            "1": { "ref": "battle.skill.A1" },
            "ENTER": { "ref": "battle.attack" },
            "Q": { "taps": [{ "ref": "master.open" }, { "ref": "master.skill.1" }] },
            "SHIFT+1": { "tap": [300, 900], "label": "Custom" }
          },
          "cards": { "ESCAPE": { "ref": "cards.back" } }
        } }
        """,
    )

    private val matcher = FakeMatcher()
    private val resolver = FakeApi(matcher).let { RefResolver(fgaLocations(FakeTransforms(), FakeImages, it), FakeImages, it) }

    private fun caps(screen: Screen) = Keycaps.of(keymap, screen, resolver::resolve).associateBy { it.text }

    @Test
    fun `battle shows its bindings and global points, without back, mapper or unresolved refs`() {
        val caps = caps(Screen.BATTLE)
        assertEquals(listOf("1", "⏎", "Custom", "␣", "PgDn"), caps.keys.toList())
        assertEquals(Plan.Taps(listOf(Point(148, 1158) to Anchor.LEFT)), caps.getValue("1").plan)
        assertEquals(Plan.Taps(listOf(Point(0, 720) to Anchor.CENTER)), caps.getValue("␣").plan)
        assertEquals(Plan.Swipe(Point(0, 1070), Point(0, 370), Anchor.CENTER), caps.getValue("PgDn").plan)
    }

    @Test
    fun `master keys appear once battle_menu matches`() {
        matcher.onScreen = mapOf("battle_menu.png" to (0.95 to Region(2300, 380, 40, 40)))
        val q = caps(Screen.BATTLE).getValue("Q").plan as Plan.Taps
        assertEquals(listOf(Point(2320, 640), Point(2320 - 740 + 178, 620)), q.at.map { it.first })
    }

    @Test
    fun `a screen binding replaces global's, and detection off shows global only`() {
        assertEquals(Plan.Taps(listOf(Point(2400, 1370) to Anchor.LEFT)), caps(Screen.CARDS).getValue("Esc").plan)
        assertEquals(setOf("␣", "PgDn"), caps(Screen.GLOBAL).keys)
    }

    @Test
    fun `labels follow the chord unless the binding names one`() {
        assertEquals("⌃⇧PgUp", Keycaps.label(KeyChord("PAGE_UP", ctrl = true, shift = true), Action.Back()))
        assertEquals("F1", Keycaps.label(KeyChord("F1"), Action.Back()))
        assertEquals("←", Keycaps.label(KeyChord("DPAD_LEFT"), Action.Back()))
        assertEquals("Go", Keycaps.label(KeyChord("1"), Action.Back("Go")))
    }

    @Test
    fun `plans are all or nothing and capped at four taps`() {
        val tap = Action.Tap(Point(1, 1))
        assertNull(Plan.of(Action.Taps(listOf(tap, Action.Ref("nope"))), resolver::resolve))
        assertNull(Plan.of(Action.Taps(List(4) { tap } + Action.Ref("story.skip")), resolver::resolve))
        assertEquals(4, (Plan.of(Action.Taps(List(2) { tap } + Action.Ref("story.skip")), resolver::resolve) as Plan.Taps).at.size)
        assertEquals(Plan.Back, Plan.of(Action.Back(), resolver::resolve))
    }

    @Test
    fun `overlapping keycaps are nudged down by their height`() {
        val box = Region(100, 100, 40, 30)
        val nudged = Keycaps.nudge(listOf(box, box, box, Region(130, 100, 40, 30)))
        assertEquals(listOf(100, 130, 160), nudged.take(3).map { it.y })
        // 25% overlap with the first: stays.
        assertEquals(100, nudged[3].y)
    }

    @Test
    fun `bubble snaps to the nearest edge and stays on screen`() {
        val screen = Size(1920, 1040)
        val bubble = Size(100, 100)
        assertEquals(Location(0, 500), Keycaps.snapToEdge(Location(200, 500), bubble, screen))
        assertEquals(Location(1820, 400), Keycaps.snapToEdge(Location(1700, 400), bubble, screen))
        assertEquals(Location(900, 940), Keycaps.snapToEdge(Location(900, 1000), bubble, screen))
        assertEquals(Location(0, 0), Keycaps.snapToEdge(Location(-50, -50), bubble, screen))
    }
}
