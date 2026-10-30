package io.github.fgomapper.mapper

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeymapTest {
    private val space = KeyChord("SPACE")
    private val one = KeyChord("1")
    private val pgDn = KeyChord("PAGE_DOWN")
    private val keymap = Keymap(
        mapOf(
            Screen.GLOBAL to mapOf(
                space to Action.Tap(Point(1280, 720)),
                KeyChord("ESCAPE") to Action.Back(),
                pgDn to Action.Swipe(Point(0, 1070), Point(0, 370), Anchor.CENTER),
            ),
            Screen.CARDS to mapOf(KeyChord("ESCAPE") to Action.Ref("cards.back"), one to Action.Ref("cards.face.A")),
        )
    )

    @Test
    fun `chord parse is case-insensitive and format is uppercase in fixed modifier order`() {
        val chord = KeyChord.parse("alt+Shift+page_down")
        assertEquals(KeyChord("PAGE_DOWN", shift = true, alt = true), chord)
        assertEquals("SHIFT+ALT+PAGE_DOWN", chord.toString())
        assertEquals("CTRL+SHIFT+ALT+META+1", KeyChord("1", true, true, true, true).toString())
        listOf("", "SHIFT+", "SHIFT", "HYPER+1", "SHIFT+SHIFT+1", "PAGE DOWN", "+1").forEach {
            assertNull(KeyChord.parse(it), it)
        }
    }

    @Test
    fun `resolve uses the screen map then global`() {
        assertEquals(Action.Ref("cards.back"), keymap.resolve(Screen.CARDS, KeyChord("ESCAPE")))
        assertEquals(Action.Back(), keymap.resolve(Screen.BATTLE, KeyChord("ESCAPE")))
        assertEquals(Action.Tap(Point(1280, 720)), keymap.resolve(Screen.CARDS, space))
        assertNull(keymap.resolve(Screen.GLOBAL, one))
        assertNull(keymap.resolve(Screen.BATTLE, KeyChord("1", shift = true)))
    }

    @Test
    fun `bound anywhere and repeatable`() {
        assertTrue(keymap.isBoundAnywhere(one))
        assertFalse(keymap.isBoundAnywhere(KeyChord("2")))
        assertTrue(keymap.isRepeatable(pgDn))
        assertFalse(keymap.isRepeatable(space))
    }
}
