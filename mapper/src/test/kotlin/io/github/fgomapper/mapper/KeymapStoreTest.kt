package io.github.fgomapper.mapper

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeymapStoreTest {
    private val dir = Files.createTempDirectory("keymaps").toFile().resolve("keymaps")
    private val defaultJson = """{"version":1,"screens":{"global":{"SPACE":{"tap":[0,720],"anchor":"center"}}}}"""
    private val store = KeymapStore(dir) { defaultJson }
    private val default = KeymapCodec.decode(defaultJson)
    private val edited = default.with(Screen.BATTLE, KeyChord("1", shift = true), Action.Tap(Point(300, 900)))

    @Test
    fun `missing file loads the default`() {
        assertEquals(KeymapStore.Loaded(default, custom = false), store.load("en"))
    }

    @Test
    fun `save survives a reload and leaves no temp file`() {
        store.save("en", edited)
        assertEquals(KeymapStore.Loaded(edited, custom = true), KeymapStore(dir) { defaultJson }.load("en"))
        assertEquals(listOf("en.json"), dir.list()!!.toList())
        // The other server is untouched.
        assertEquals(default, store.load("jp").keymap)
    }

    @Test
    fun `screens added to the default after a save are merged in, emptied ones stay empty`() {
        val newDefault = """{"version":1,"screens":{"global":{"SPACE":{"tap":[0,720],"anchor":"center"}},""" +
            """"party":{"ENTER":{"ref":"party.start"}},"story":{"S":{"ref":"story.skip"}}}}"""
        // Saved by an older app version: no party section; story emptied by the user.
        store.save("en", edited.withScreen(Screen.STORY, emptyMap()))
        val loaded = KeymapStore(dir) { newDefault }.load("en").keymap
        assertEquals(Action.Ref("party.start"), loaded.resolve(Screen.PARTY, KeyChord("ENTER")))
        assertEquals(emptyMap(), loaded.screens[Screen.STORY])
        assertEquals(Action.Tap(Point(300, 900)), loaded.resolve(Screen.BATTLE, KeyChord("1", shift = true)))
    }

    @Test
    fun `save replaces an existing file`() {
        store.save("en", default)
        store.save("en", edited)
        assertEquals(edited, store.load("en").keymap)
    }

    @Test
    fun `corrupt file falls back to the default with the codec error`() {
        dir.mkdirs()
        store.file("en").writeText("""{"version":1,"screens":{"battle":{"1":{"tap":[1,2],"back":true}}}}""")
        val loaded = store.load("en")
        assertEquals(default, loaded.keymap)
        assertFalse(loaded.custom)
        assertEquals("en.json: screens.battle.1: exactly one of tap, swipe, taps, ref, back, mapper required", loaded.error)
        assertTrue(store.file("en").exists(), "kept for a look until the next save")
    }

    @Test
    fun `truncated file falls back too`() {
        dir.mkdirs()
        store.file("en").writeText("""{"version":1,"scre""")
        assertNotNull(store.load("en").error)
    }

    @Test
    fun `reset deletes the user file`() {
        store.save("en", edited)
        store.reset("en")
        assertEquals(default, store.load("en").keymap)
        assertNull(store.load("en").error)
        store.reset("en") // nothing to delete is fine
    }

    @Test
    fun `export reset import restores the binding`() {
        store.save("en", edited)
        val exported = KeymapCodec.encode(store.load("en").keymap)
        store.reset("en")
        store.save("en", KeymapCodec.decode(exported))
        assertEquals(Action.Tap(Point(300, 900)), store.load("en").keymap.resolve(Screen.BATTLE, KeyChord("1", shift = true)))
    }

    @Test
    fun `new bindings and unedited default updates merge while preserving user edits and deletions`() {
        val v1Json = """
            {
              "version": 1,
              "screens": {
                "global": {
                  "SPACE": { "tap": [0, 720], "anchor": "center" },
                  "PAGE_DOWN": { "swipe": [[-1250, 940], [-1250, 240]], "anchor": "right" },
                  "DEL": { "tap": [235, 89], "anchor": "left" },
                  "F1": { "mapper": "toggle_labels" }
                }
              }
            }
        """.trimIndent()
        val v2Json = """
            {
              "version": 1,
              "screens": {
                "global": {
                  "SPACE": { "tap": [0, 720], "anchor": "center" },
                  "PAGE_DOWN": { "swipe": [[-1160, 940], [-1160, 240]], "anchor": "right" },
                  "DEL": { "tap": [235, 89], "anchor": "left" },
                  "F1": { "mapper": "toggle_labels" },
                  "F2": { "mapper": "toggle_detection" }
                }
              }
            }
        """.trimIndent()
        val v1Store = KeymapStore(dir) { v1Json }
        val customized = v1Store.default()
            .with(Screen.GLOBAL, KeyChord("DEL"), null) // user deleted DEL
            .with(Screen.GLOBAL, KeyChord("F1"), Action.Mapper(MapperCommand.TOGGLE_LABELS, label = "MyLabels")) // user edited F1
        v1Store.save("en", customized)

        val upgraded = KeymapStore(dir) { v2Json }.load("en").keymap
        // New default F2 was added.
        assertEquals(Action.Mapper(MapperCommand.TOGGLE_DETECTION), upgraded.resolve(Screen.GLOBAL, KeyChord("F2")))
        // Unedited PAGE_DOWN picked up -1160 update.
        assertEquals(
            Action.Swipe(Point(-1160, 940), Point(-1160, 240), Anchor.RIGHT),
            upgraded.resolve(Screen.GLOBAL, KeyChord("PAGE_DOWN")),
        )
        // User deletion (DEL) and user edit (F1) stayed intact.
        assertNull(upgraded.resolve(Screen.GLOBAL, KeyChord("DEL")))
        assertEquals(Action.Mapper(MapperCommand.TOGGLE_LABELS, label = "MyLabels"), upgraded.resolve(Screen.GLOBAL, KeyChord("F1")))
    }
}
