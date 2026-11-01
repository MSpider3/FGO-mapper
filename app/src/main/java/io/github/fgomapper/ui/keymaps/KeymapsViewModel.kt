package io.github.fgomapper.ui.keymaps

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.fgomapper.keymap.KeymapRepository
import io.github.fgomapper.keymap.KeymapServer
import io.github.fgomapper.mapper.Action
import io.github.fgomapper.mapper.KeyChord
import io.github.fgomapper.mapper.Keymap
import io.github.fgomapper.mapper.Screen
import io.github.fgomapper.mapper.with
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/** One result line for the snackbar: what happened, or the error (an import's names the JSON path). */
sealed interface KeymapsMessage {
    data class Exported(val server: KeymapServer) : KeymapsMessage
    data class Imported(val server: KeymapServer) : KeymapsMessage
    data class Reset(val server: KeymapServer) : KeymapsMessage
    data class Failed(val error: String) : KeymapsMessage
}

@HiltViewModel
class KeymapsViewModel @Inject constructor(private val repo: KeymapRepository) : ViewModel() {
    val messages = MutableSharedFlow<KeymapsMessage>(extraBufferCapacity = 4)

    fun keymap(server: KeymapServer): StateFlow<Keymap> = repo.keymap(server)

    fun export(server: KeymapServer, uri: Uri) = run({ KeymapsMessage.Exported(server) }) { repo.export(server, uri) }

    fun import(server: KeymapServer, uri: Uri) = run({ KeymapsMessage.Imported(server) }) { repo.import(server, uri) }

    fun reset(server: KeymapServer) = run({ KeymapsMessage.Reset(server) }) { repo.reset(server) }

    /** Binds [chord] (replacing [old] when the key changed) on [screen]. */
    fun save(server: KeymapServer, screen: Screen, old: KeyChord?, chord: KeyChord, action: Action) = run(null) {
        repo.update(server) { km -> (if (old != null && old != chord) km.with(screen, old, null) else km).with(screen, chord, action) }
    }

    fun delete(server: KeymapServer, screen: Screen, chord: KeyChord) = run(null) {
        repo.update(server) { it.with(screen, chord, null) }
    }

    private fun run(done: (() -> KeymapsMessage)?, block: suspend () -> Unit) {
        viewModelScope.launch {
            val message = try {
                block()
                done?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("FgoMapper/Keymap").w(e, "keymap action failed")
                KeymapsMessage.Failed(e.message ?: e.toString())
            }
            message?.let { messages.tryEmit(it) }
        }
    }
}
