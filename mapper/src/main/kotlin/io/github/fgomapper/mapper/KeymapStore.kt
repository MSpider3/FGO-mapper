package io.github.fgomapper.mapper

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * User keymaps as `<dir>/<name>.json` (docs/input-and-keymap.md §4). A missing or unreadable
 * file means the bundled default; nothing is copied, so reset just deletes the user file.
 * Not thread-safe: the caller serialises calls.
 */
class KeymapStore(private val dir: File, private val defaultJson: () -> String) {
    /** [error] is why the user file was skipped (codec message with its JSON path), or null. */
    data class Loaded(val keymap: Keymap, val custom: Boolean, val error: String? = null)

    fun file(name: String) = File(dir, "$name.json")

    fun load(name: String): Loaded {
        val file = file(name)
        if (!file.exists()) return Loaded(default(), custom = false)
        return try {
            Loaded(withNewScreens(KeymapCodec.decode(file.readText())), custom = true)
        } catch (e: KeymapException) {
            // The bad file stays until the next save replaces it, so it can still be pulled for a look.
            Loaded(default(), custom = false, error = "${file.name}: ${e.message}")
        } catch (e: IOException) {
            Loaded(default(), custom = false, error = "${file.name}: $e")
        }
    }

    /**
     * Adds the default's screens that [saved] lacks, so an app update's new screens reach users who
     * edited their keymap. Safe because unbinding a screen's last key keeps it as an empty section.
     */
    private fun withNewScreens(saved: Keymap): Keymap {
        val missing = default().screens - saved.screens.keys
        return if (missing.isEmpty()) saved else Keymap(LinkedHashMap(saved.screens).apply { putAll(missing) })
    }

    /** The bundled default; an invalid one is a build bug, so every key passes through. */
    fun default(): Keymap = KeymapCodec.decode(defaultJson())

    /**
     * Temp file, fsync, rename: a crash leaves the old file or the new one, never half of it.
     * rename(2) replaces the target atomically on the same filesystem.
     */
    fun save(name: String, keymap: Keymap) {
        dir.mkdirs()
        val tmp = File(dir, "$name.json.tmp")
        FileOutputStream(tmp).use {
            it.write(KeymapCodec.encode(keymap).toByteArray())
            it.fd.sync()
        }
        if (!tmp.renameTo(file(name))) {
            tmp.delete()
            throw IOException("can't rename $tmp")
        }
    }

    fun reset(name: String) {
        val file = file(name)
        if (file.exists() && !file.delete()) throw IOException("can't delete $file")
    }
}
