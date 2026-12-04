package io.github.fgomapper.mapper

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * User keymaps as `<dir>/<name>.json` (docs/input-and-keymap.md §4). A missing or unreadable
 * file means the bundled default; nothing is copied, so reset just deletes the user file.
 * [baseDir] keeps a snapshot of the defaults last merged into `<name>.json` so app updates can add
 * new default bindings and update unedited ones without clobbering user edits or deletions.
 * Not thread-safe: the caller serialises calls.
 */
class KeymapStore(
    private val dir: File,
    private val baseDir: File = File(dir.parentFile ?: dir, "${dir.name}-bases"),
    private val defaultJson: () -> String,
) {
    /** [error] is why the user file was skipped (codec message with its JSON path), or null. */
    data class Loaded(val keymap: Keymap, val custom: Boolean, val error: String? = null)

    fun file(name: String) = File(dir, "$name.json")

    private fun baseFile(name: String) = File(baseDir, "$name.json")

    fun load(name: String): Loaded {
        val file = file(name)
        if (!file.exists()) return Loaded(default(), custom = false)
        return try {
            val saved = KeymapCodec.decode(file.readText())
            Loaded(mergeWithLatestDefaults(name, saved), custom = true)
        } catch (e: KeymapException) {
            // The bad file stays until the next save replaces it, so it can still be pulled for a look.
            Loaded(default(), custom = false, error = "${file.name}: ${e.message}")
        } catch (e: IOException) {
            Loaded(default(), custom = false, error = "${file.name}: $e")
        }
    }

    private fun mergeWithLatestDefaults(name: String, saved: Keymap): Keymap {
        val latestRaw = defaultJson()
        val latest = KeymapCodec.decode(latestRaw)
        val base = baseFile(name).takeIf { it.exists() }?.let { bf ->
            runCatching { KeymapCodec.decode(bf.readText()) }.getOrNull()
        }
        val merged = if (base == null) {
            // No baseline from before: only add brand-new screens so intentionally deleted bindings stay gone.
            val missing = latest.screens - saved.screens.keys
            if (missing.isEmpty()) saved else Keymap(LinkedHashMap(saved.screens).apply { putAll(missing) })
        } else if (base == latest) {
            saved
        } else {
            mergeDefaults(saved, base, latest)
        }
        if (merged != saved) writeAtomically(file(name), KeymapCodec.encode(merged))
        if (base != latest) writeAtomically(baseFile(name), latestRaw)
        return merged
    }

    /** The bundled default; an invalid one is a build bug, so every key passes through. */
    fun default(): Keymap = KeymapCodec.decode(defaultJson())

    /**
     * Temp file, fsync, rename: a crash leaves the old file or the new one, never half of it.
     * rename(2) replaces the target atomically on the same filesystem.
     */
    fun save(name: String, keymap: Keymap) {
        writeAtomically(file(name), KeymapCodec.encode(keymap))
        if (!baseFile(name).exists()) writeAtomically(baseFile(name), defaultJson())
    }

    fun reset(name: String) {
        val file = file(name)
        if (file.exists() && !file.delete()) throw IOException("can't delete $file")
        val base = baseFile(name)
        if (base.exists()) base.delete()
    }

    private fun writeAtomically(target: File, text: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(tmp).use {
            it.write(text.toByteArray())
            it.fd.sync()
        }
        if (!tmp.renameTo(target)) {
            tmp.delete()
            throw IOException("can't rename $tmp")
        }
    }

    companion object {
        /**
         * Merges [latest] into [saved] using [baseline] (the default active when [saved] was last synced):
         * - New screens in [latest] are added.
         * - New bindings in [latest] (absent from [baseline] and [saved]) are added.
         * - Unedited defaults (`saved == baseline` for that chord) pick up updates in [latest].
         * - User edits and deleted bindings (`in baseline` but removed from [saved]) are preserved.
         */
        fun mergeDefaults(saved: Keymap, baseline: Keymap, latest: Keymap): Keymap {
            val out = LinkedHashMap<Screen, Map<KeyChord, Action>>()
            saved.screens.forEach { (screen, section) -> out[screen] = LinkedHashMap(section) }
            for ((screen, latestSection) in latest.screens) {
                if (screen !in out) {
                    out[screen] = LinkedHashMap(latestSection)
                    continue
                }
                // User already had this screen (e.g. explicitly emptied) before the default added it.
                if (screen !in baseline.screens) continue
                val savedSection = LinkedHashMap(out.getValue(screen))
                val baseSection = baseline.screens[screen].orEmpty()
                for ((chord, latestAction) in latestSection) {
                    val baseAction = baseSection[chord]
                    when {
                        chord !in savedSection && baseAction == null -> savedSection[chord] = latestAction
                        baseAction != null && savedSection[chord] == baseAction && latestAction != baseAction ->
                            savedSection[chord] = latestAction
                    }
                }
                out[screen] = savedSection
            }
            return Keymap(out)
        }
    }
}
