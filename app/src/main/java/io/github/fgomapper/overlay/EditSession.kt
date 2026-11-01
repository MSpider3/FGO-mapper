package io.github.fgomapper.overlay

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.fgomapper.keymap.KeymapServer
import io.github.fgomapper.mapper.Action
import io.github.fgomapper.mapper.EditPoints
import io.github.fgomapper.mapper.KeyChord
import io.github.fgomapper.mapper.KeymapCodec
import io.github.fgomapper.mapper.Keycaps
import io.github.fgomapper.mapper.Point
import io.github.fgomapper.mapper.Screen
import io.github.lib_automata.Location
import timber.log.Timber

/**
 * A keycap in edit mode: its binding and screen px ([points]: first tap, or a swipe's two ends).
 * [own] keys are bound on the edited screen itself; the others come from `global` and are shown
 * dimmed and left alone, since a screen section can't unbind a global key.
 */
data class EditCap(val chord: KeyChord, val action: Action, val points: List<Location>, val swipe: Boolean, val own: Boolean) {
    val text get() = Keycaps.label(chord, action)

    /** Taps and swipes move; a multi-tap sequence or `story.skip` has no single point to drag. */
    val movable get() = own && (swipe || points.size == 1)
}

/** What the worker hands edit mode: the screen classified when it opened, and its keycaps. */
class EditStart(val server: KeymapServer, val screen: Screen, val section: Map<KeyChord, Action>, val caps: List<EditCap>)

/**
 * Edit mode (ui-design §4.4) on one screen of one server's keymap. Edits change [section], the
 * screen's own bindings, in memory; Done saves it, Cancel drops it. Main thread only (Compose state).
 * [toScript] is GestureExecutor.toScript: screen px → absolute script point and script width.
 */
class EditSession(start: EditStart, private val toScript: (Location) -> Pair<Point, Int>) {
    val server = start.server
    val screen = start.screen
    private val initial = start.section

    var section by mutableStateOf(start.section)
        private set
    var caps by mutableStateOf(start.caps)
        private set

    /** + Add is armed: the next tap on empty space drops [pending]. */
    var adding by mutableStateOf(false)

    /** The "Press a key…" keycap waiting for its key, in screen px. */
    var pending by mutableStateOf<Location?>(null)
        private set

    /** Text of the Undo pill after a delete, or null. */
    var deleted by mutableStateOf<String?>(null)

    private val history = mutableStateListOf<Pair<Map<KeyChord, Action>, List<EditCap>>>()
    val canUndo get() = history.isNotEmpty()
    val changed get() = section != initial

    fun place(at: Location) {
        pending = at
        adding = false
        Timber.tag(TAG).d("add at px %s", at)
    }

    fun cancelAdd() {
        adding = false
        pending = null
    }

    /** The key pressed while a keycap is pending; other key presses in edit mode do nothing. */
    fun onKey(chord: KeyChord) {
        val at = pending ?: return
        val (abs, width) = toScript(at)
        val action = EditPoints.tap(abs, width)
        record()
        put(EditCap(chord, action, listOf(at), swipe = false, own = true))
        pending = null
        Timber.tag(TAG).d("assign %s → %s (px %s)", chord, KeymapCodec.encodeAction(action), at)
    }

    /** [cap] was dragged by ([dx], [dy]) px: a tap (or a ref, which becomes one) or a swipe moves. */
    fun move(cap: EditCap, dx: Int, dy: Int) {
        if (!cap.movable || (dx == 0 && dy == 0)) return
        val points = cap.points.map { Location(it.x + dx, it.y + dy) }
        val script = points.map(toScript)
        val action = EditPoints.moved(cap.action, script.map { it.first }, script[0].second)
        record()
        put(cap.copy(action = action, points = points))
        Timber.tag(TAG).d("move %s → %s", cap.chord, KeymapCodec.encodeAction(action))
    }

    fun delete(cap: EditCap) {
        if (!cap.own) return
        record()
        section = section - cap.chord
        caps = caps - cap
        deleted = cap.text
        Timber.tag(TAG).d("delete %s", cap.chord)
    }

    fun undo() {
        val (s, c) = history.removeLastOrNull() ?: return
        section = s
        caps = c
        deleted = null
        Timber.tag(TAG).d("undo, %d left", history.size)
    }

    private fun record() {
        history += section to caps
    }

    // A key bound again replaces its old binding here, and hides the global keycap it now overrides.
    private fun put(cap: EditCap) {
        section = section + (cap.chord to cap.action)
        caps = caps.filter { it.chord != cap.chord } + cap
    }

    private companion object {
        const val TAG = "FgoMapper/Edit"
    }
}
