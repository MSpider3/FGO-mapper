package io.github.fgomapper.overlay

import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fgomapper.mapper.KeyChord
import io.github.fgomapper.mapper.Screen
import io.github.lib_automata.Location
import io.github.lib_automata.Region
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** A keycap in screen px: [points] are the first tap (where the keycap sits), then later taps or a swipe's end. */
data class ShownKeycap(val chord: KeyChord, val text: String, val points: List<Location>, val swipe: Boolean)

/** A matcher debug box in screen px ([success] = green, false = red). */
data class DebugHighlight(val region: Region, val success: Boolean)

/** What the label layer draws: the detected screen and its keycaps. */
data class Labels(val screen: Screen, val keycaps: List<ShownKeycap>)

/** Shared by the main thread (overlay windows, key gate) and the worker (labels). All thread-safe flows. */
class OverlayState {
    val labelsVisible = MutableStateFlow(false)
    val fgoForeground = MutableStateFlow(false)
    val paused = MutableStateFlow(false)

    /** Server picked in the toolbar; null = auto, from the FGO package in front. */
    val server = MutableStateFlow<GameServer?>(null)

    val labels = MutableStateFlow(Labels(Screen.GLOBAL, emptyList()))

    /** The keyboard cursor's screen px while it is on (ADR-012), else null. */
    val cursor = MutableStateFlow<Location?>(null)

    /** Edit mode is open: its layer replaces the labels, so the classify loop stops (the screen stays put). */
    val editing = MutableStateFlow(false)

    /** Template-match regions in screen px when debug highlights are enabled. */
    val debugHighlights = MutableStateFlow<List<DebugHighlight>>(emptyList())

    /** Keys whose press just tapped or swiped, so their keycap pulses (ui-design §4.5). */
    val acted = MutableSharedFlow<KeyChord>(extraBufferCapacity = 4)

    /** Labels are on screen, so the 330 ms classify loop runs (screen-detection.md §2). */
    companion object {
        /** The app's "Edit in game": open edit mode once FGO is in front. Process-wide, like CaptureService.running. */
        val editRequested = MutableStateFlow(false)
    }

    val labelsLive = combine(labelsVisible, fgoForeground, paused, editing) { visible, fgo, paused, editing ->
        visible && fgo && !paused && !editing
    }
        .distinctUntilChanged()
}
