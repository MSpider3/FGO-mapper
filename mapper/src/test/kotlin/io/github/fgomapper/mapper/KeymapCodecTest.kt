package io.github.fgomapper.mapper

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class KeymapCodecTest {
    private val full = """
        {
          "version": 1,
          "screens": {
            "global": {
              "space":     { "tap": [0, 720], "anchor": "center" },
              "ESCAPE":    { "back": true },
              "PAGE_DOWN": { "swipe": [[0, 1070], [0, 370]], "anchor": "center" },
              "F1":        { "mapper": "toggle_labels" }
            },
            "battle": {
              "1":       { "ref": "battle.skill.A1" },
              "Q":       { "taps": [{ "ref": "master.open" }, { "tap": [-200, 900], "anchor": "right" }] },
              "SHIFT+1": { "tap": [300, 900], "anchor": "left", "label": "Custom" }
            },
            "other": {}
          }
        }
    """.trimIndent()

    @Test
    fun `round trip`() {
        val keymap = KeymapCodec.decode(full)
        assertEquals(Action.Tap(Point(0, 720), Anchor.CENTER), keymap.resolve(Screen.GLOBAL, KeyChord("SPACE")))
        assertEquals(Action.Tap(Point(300, 900), label = "Custom"), keymap.resolve(Screen.BATTLE, KeyChord("1", shift = true)))
        val encoded = KeymapCodec.encode(keymap)
        assertEquals(keymap, KeymapCodec.decode(encoded))
        assertEquals(encoded, KeymapCodec.encode(KeymapCodec.decode(encoded)))
    }

    @Test
    fun `default asset decodes`() {
        val text = java.io.File("../app/src/main/assets/keymaps/default.json").readText()
        val keymap = KeymapCodec.decode(text)
        assertEquals(KeyChord("SCROLL_LOCK"), keymap.pauseChord)
        assertEquals(Action.Back(), keymap.resolve(Screen.GLOBAL, KeyChord("ESCAPE")))
        // Per-screen sections, the screen's own binding first.
        assertEquals(Action.Ref("battle.skill.A1"), keymap.resolve(Screen.BATTLE, KeyChord("1")))
        assertEquals(Action.Ref("cards.face.A"), keymap.resolve(Screen.CARDS, KeyChord("1")))
        assertEquals(Action.Ref("target.servant.A"), keymap.resolve(Screen.SERVANT_TARGET, KeyChord("1")))
        assertEquals(Action.Ref("cards.back"), keymap.resolve(Screen.CARDS, KeyChord("ESCAPE")))
        assertEquals(Action.Back(), keymap.resolve(Screen.BATTLE, KeyChord("ESCAPE")))
        assertEquals(null, keymap.resolve(Screen.OTHER, KeyChord("1")))
        assertEquals(true, keymap.isBoundAnywhere(KeyChord("1")))
    }

    private fun rejects(json: String, message: String) {
        val e = assertFailsWith<KeymapException> { KeymapCodec.decode(json) }
        assertEquals(message, e.message)
    }

    private fun global(binding: String) = """{"version":1,"screens":{"global":{$binding}}}"""

    @Test
    fun `rejections name the json path`() {
        rejects("[]", "expected an object")
        rejects("""{"screens":{}}""", "version: required")
        rejects("""{"version":2,"screens":{}}""", "version: unsupported version 2 (expected 1)")
        rejects("""{"version":"1","screens":{}}""", "version: expected an integer")
        rejects("""{"version":1}""", "screens: required")
        rejects("""{"version":1,"screens":{},"x":1}""", "x: unknown field")
        rejects("""{"version":1,"screens":{"lobby":{}}}""", "screens.lobby: unknown screen")
        rejects(global(""""HYPER+1":{"back":true}"""), "screens.global.HYPER+1: bad key chord")
        rejects(global(""""space":{"back":true},"SPACE":{"back":true}"""), "screens.global.SPACE: duplicate of SPACE")
        val one = "exactly one of tap, swipe, taps, ref, back, mapper required"
        rejects(global(""""A":{}"""), "screens.global.A: $one")
        rejects(global(""""A":{"back":true,"ref":"x"}"""), "screens.global.A: $one")
        rejects(global(""""A":{"back":true,"anchor":"left"}"""), "screens.global.A.anchor: not allowed here")
        rejects(global(""""A":{"back":false}"""), "screens.global.A.back: must be true")
        rejects(global(""""A":{"tap":[1,2,3]}"""), "screens.global.A.tap: expected an array of 2")
        rejects(global(""""A":{"tap":[1.5,2]}"""), "screens.global.A.tap[0]: expected an integer")
        rejects(global(""""A":{"tap":[-1,2]}"""), "screens.global.A.tap[0]: x must be 0..2560 without a center/right anchor")
        rejects(global(""""A":{"tap":[1,1441],"anchor":"center"}"""), "screens.global.A.tap[1]: y must be 0..1440")
        rejects(global(""""A":{"tap":[1,2],"anchor":"top"}"""), "screens.global.A.anchor: expected left, center or right")
        rejects(global(""""A":{"swipe":[[1,2]]}"""), "screens.global.A.swipe: expected an array of 2")
        rejects(global(""""A":{"swipe":[[1,2],[3,9999]]}"""), "screens.global.A.swipe[1][1]: y must be 0..1440")
        rejects(global(""""A":{"taps":[]}"""), "screens.global.A.taps: 1 to 4 items required")
        rejects(global(""""A":{"taps":[{"back":true}]}"""), "screens.global.A.taps[0]: taps items must be tap or ref")
        rejects(global(""""A":{"taps":[{"ref":"a","label":"x"}]}"""), "screens.global.A.taps[0].label: not allowed here")
        val five = List(5) { """{"ref":"a"}""" }.joinToString()
        rejects(global(""""A":{"taps":[$five]}"""), "screens.global.A.taps: 1 to 4 items required")
        rejects(global(""""A":{"ref":"a..b"}"""), "screens.global.A.ref: bad ref name")
        rejects(global(""""A":{"mapper":"autobattle"}"""), "screens.global.A.mapper: unknown command")
        rejects(global(""""A":{"back":true,"label":3}"""), "screens.global.A.label: expected a string")
        rejects(global(""""A":{"back":true,"foo":1}"""), "screens.global.A.foo: not allowed here")
    }

    @Test
    fun `syntax errors are rejected`() {
        assertFailsWith<KeymapException> { KeymapCodec.decode("""{"version":1,""") }
    }
}
