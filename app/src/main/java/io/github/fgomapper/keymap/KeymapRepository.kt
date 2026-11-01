package io.github.fgomapper.keymap

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fgomapper.mapper.Keymap
import io.github.fgomapper.mapper.KeymapCodec
import io.github.fgomapper.mapper.KeymapException
import io.github.fgomapper.mapper.KeymapStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Which keymap file: EN and JP keep separate ones (docs/input-and-keymap.md §4). */
enum class KeymapServer(val key: String) {
    EN("en"), JP("jp");

    companion object {
        fun of(server: GameServer?) = if (server is GameServer.Jp) JP else EN
    }
}

/**
 * The user keymaps in `filesDir/keymaps/{en,jp}.json`, falling back to the bundled
 * `assets/keymaps/default.json`. One instance per process: the accessibility service and the app
 * UI share it, so a save reaches the running key router without a restart.
 */
@Singleton
class KeymapRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val store = KeymapStore(File(context.filesDir, "keymaps")) {
        context.assets.open("keymaps/default.json").bufferedReader().use { it.readText() }
    }

    // One writer thread: read-modify-write saves from the overlay and the app never interleave.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(1)

    // shortcut: loads both files on the main thread at first use (a few KB each); move to `io` if
    // keymaps ever get large.
    private val flows = KeymapServer.entries.associateWith { MutableStateFlow(load(it)) }

    /** Always current; read on every key press, so keep it a plain value read. */
    fun keymap(server: KeymapServer): StateFlow<Keymap> = flows.getValue(server).asStateFlow()

    /** Transforms the current keymap and writes the result; the flow changes only after the write succeeds. */
    suspend fun update(server: KeymapServer, transform: (Keymap) -> Keymap) = withContext(io) {
        val flow = flows.getValue(server)
        val next = transform(flow.value)
        store.save(server.key, next)
        flow.value = next
        Timber.tag(TAG).d("saved %s: %d bindings", store.file(server.key), next.screens.values.sumOf { it.size })
    }

    suspend fun save(server: KeymapServer, keymap: Keymap) = update(server) { keymap }

    /** Deletes the user file; the bundled default applies again. */
    suspend fun reset(server: KeymapServer) = withContext(io) {
        store.reset(server.key)
        flows.getValue(server).value = load(server)
        Timber.tag(TAG).d("reset %s", server.key)
    }

    /** Writes the current keymap as JSON to a Storage Access Framework document. */
    suspend fun export(server: KeymapServer, uri: Uri) = withContext(io) {
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("can't open $uri")
        out.use { it.write(KeymapCodec.encode(flows.getValue(server).value).toByteArray()) }
        Timber.tag(TAG).d("exported %s to %s", server.key, uri)
    }

    /**
     * Replaces the keymap with a JSON document, all or nothing: an invalid file throws
     * [KeymapException] (its message names the JSON path) and nothing changes.
     */
    suspend fun import(server: KeymapServer, uri: Uri) = withContext(io) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("can't open $uri")
        val keymap = try {
            KeymapCodec.decode(input.bufferedReader().use { it.readText() })
        } catch (e: KeymapException) {
            Timber.tag(TAG).w("import into %s rejected: %s", server.key, e.message)
            throw e
        }
        update(server) { keymap }
        Timber.tag(TAG).d("imported %s from %s", server.key, uri)
    }

    private fun load(server: KeymapServer): Keymap {
        val loaded = try {
            store.load(server.key)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "default keymap rejected, all keys pass through")
            return Keymap.EMPTY
        }
        loaded.error?.let { Timber.tag(TAG).e("user keymap skipped, using the default: %s", it) }
        Timber.tag(TAG).d("loaded %s custom=%s", server.key, loaded.custom)
        return loaded.keymap
    }

    private companion object {
        const val TAG = "FgoMapper/Keymap"
    }
}
