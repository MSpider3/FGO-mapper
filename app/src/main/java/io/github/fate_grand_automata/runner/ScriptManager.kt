package io.github.fate_grand_automata.runner

import dagger.hilt.android.scopes.ServiceScoped
import io.github.fate_grand_automata.accessibility.TapperService
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.ui.runner.ScriptRunnerUIState
import io.github.fate_grand_automata.ui.runner.ScriptRunnerUIStateHolder
import io.github.fate_grand_automata.util.ScriptState
import timber.log.Timber
import javax.inject.Inject

/**
 * fgomapper: the farming entry points, script launcher and their exit dialogs are deleted.
 * What is left is the run state the overlay and service controller still read.
 */
@ServiceScoped
class ScriptManager @Inject constructor(
    private val preferences: IPreferences,
    private val prefsCore: PrefsCore,
    private val uiStateHolder: ScriptRunnerUIStateHolder
) {
    var scriptState: ScriptState = ScriptState.Stopped
        private set

    enum class PauseAction {
        Pause, Resume, Toggle
    }

    fun pause(action: PauseAction): Boolean {
        scriptState.let { state ->
            if (state is ScriptState.Started) {
                if (state.paused && action != PauseAction.Pause) {
                    uiStateHolder.uiState = ScriptRunnerUIState.Running
                    state.entryPoint.exitManager.resume()

                    state.paused = false

                    return true
                } else if (!state.paused && action != PauseAction.Resume) {
                    state.entryPoint.exitManager.pause()
                    uiStateHolder.uiState = ScriptRunnerUIState.Paused(state.entryPoint.pausedStatus())

                    state.paused = true

                    return true
                }
            }
        }

        return false
    }

    /**
     * Sets [IPreferences.gameServer] from the Game Server setting.
     *
     * @return false if the setting is auto-detect and no FGO app has been detected,
     * in which case the server is left unchanged.
     */
    private fun updateGameServer(): Boolean {
        val server = prefsCore.gameServerRaw.get()

        if (server == PrefsCore.GAME_SERVER_AUTO_DETECT) {
            val detected = TapperService.instance?.detectedFgoServer
                ?: return false

            Timber.d("Using auto-detected Game Server: $detected")
            preferences.gameServer = detected

            return true
        }

        preferences.gameServer =
            try {
                GameServers.deserialize(server)?.also {
                    Timber.d("Using Game Server: $it")
                } ?: GameServers.default
            } catch (e: Exception) {
                Timber.e(e, "Game Server: Falling back to NA")

                GameServers.default
            }

        return true
    }

    // shortcut: the play button only resolves the game server now; S2 replaces this service
    // with CaptureService and the button with the mapper bubble
    fun startScript() {
        if (scriptState !is ScriptState.Stopped) {
            return
        }

        if (!updateGameServer()) {
            Timber.w("Game Server: auto-detect found no FGO app")
            return
        }

        Timber.i("No farming script to start in FGO Mapper")
    }

    fun stopScript() {
        scriptState.let { state ->
            if (state is ScriptState.Started) {
                uiStateHolder.isPlayButtonEnabled = false
                scriptState = ScriptState.Stopping(state)
                state.entryPoint.stop()
            }
        }
    }
}
