package io.github.fgomapper.mapper

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HotkeysTest {
    private val keymap = KeymapCodec.decode(
        """
        {
          "version": 1,
          "screens": {
            "global": {
              "F1": { "mapper": "toggle_labels", "label": "Labels" },
              "F9": { "mapper": "toggle_record" },
              "SPACE": { "tap": [0, 720], "anchor": "center" }
            }
          }
        }
        """.trimIndent(),
    )

    @Test
    fun `hotkeyOf finds existing command chord`() {
        assertEquals(KeyChord("F1"), keymap.hotkeyOf(MapperCommand.TOGGLE_LABELS))
        assertNull(keymap.hotkeyOf(MapperCommand.PAUSE))
    }

    @Test
    fun `withHotkey replaces old chord, keeps custom label and unrelated bindings`() {
        val updated = keymap.withHotkey(MapperCommand.TOGGLE_LABELS, KeyChord("F4", shift = true))
        assertNull(updated.resolve(Screen.GLOBAL, KeyChord("F1")))
        assertEquals(
            Action.Mapper(MapperCommand.TOGGLE_LABELS, label = "Labels"),
            updated.resolve(Screen.GLOBAL, KeyChord("F4", shift = true)),
        )
        assertEquals(Action.Mapper(MapperCommand.TOGGLE_RECORD), updated.resolve(Screen.GLOBAL, KeyChord("F9")))
        assertEquals(Action.Tap(Point(0, 720), Anchor.CENTER), updated.resolve(Screen.GLOBAL, KeyChord("SPACE")))
    }

    @Test
    fun `withHotkey adds previously unbound command`() {
        val updated = keymap.withHotkey(MapperCommand.PAUSE, KeyChord("P", ctrl = true))
        assertEquals(KeyChord("P", ctrl = true), updated.hotkeyOf(MapperCommand.PAUSE))
    }
}
