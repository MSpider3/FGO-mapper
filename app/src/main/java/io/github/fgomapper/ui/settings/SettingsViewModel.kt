package io.github.fgomapper.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fgomapper.keymap.KeymapRepository
import io.github.fgomapper.keymap.KeymapServer
import io.github.fgomapper.mapper.KeyChord
import io.github.fgomapper.mapper.Keymap
import io.github.fgomapper.mapper.MapperCommand
import io.github.fgomapper.mapper.hotkeyOf
import io.github.fgomapper.mapper.withHotkey
import io.github.fgomapper.settings.LabelSize
import io.github.fgomapper.settings.MapperPrefs
import io.github.fgomapper.settings.RecordFps
import io.github.fgomapper.settings.RecordResolution
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Backs [SettingsScreen]: live overlay, detection and recording prefs plus global hotkey rebinds. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    val prefs: MapperPrefs,
    private val keymaps: KeymapRepository,
) : ViewModel() {
    val enKeymap: StateFlow<Keymap> = keymaps.keymap(KeymapServer.EN)

    fun setBubbleSizeDp(dp: Int) = prefs.setBubbleSizeDp(dp)
    fun setBubbleOpacity(alpha: Float) = prefs.setBubbleOpacity(alpha)
    fun setLabelSize(size: LabelSize) = prefs.setLabelSize(size)
    fun setShowScreenPill(show: Boolean) = prefs.setShowScreenPill(show)
    fun setMinSimilarityPct(pct: Int) = prefs.setMinSimilarityPct(pct)
    fun setDebugHighlights(enabled: Boolean) = prefs.setDebugHighlights(enabled)
    fun setRecordResolution(res: RecordResolution) = prefs.setRecordResolution(res)
    fun setRecordFps(fps: RecordFps) = prefs.setRecordFps(fps)
    fun setRecordBitrateMbps(mbps: Int) = prefs.setRecordBitrateMbps(mbps)
    fun setRecordAudio(enabled: Boolean) = prefs.setRecordAudio(enabled)
    fun setServerOverride(server: GameServer?) = prefs.setServerOverride(server)

    fun hotkey(keymap: Keymap, command: MapperCommand): KeyChord? = keymap.hotkeyOf(command)

    /** Applies [chord] to [command] in both EN and JP global sections so hotkeys stay consistent. */
    fun setHotkey(command: MapperCommand, chord: KeyChord) {
        viewModelScope.launch {
            KeymapServer.entries.forEach { server ->
                keymaps.update(server) { it.withHotkey(command, chord) }
            }
        }
    }
}
