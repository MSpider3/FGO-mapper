package io.github.fgomapper.input

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.util.CutoutManager
import io.github.fate_grand_automata.util.DisplayHelper
import io.github.fgomapper.capture.CaptureService
import io.github.fgomapper.mapper.Anchor
import io.github.fgomapper.mapper.KeyChord
import io.github.fgomapper.mapper.KeyboardCursor
import io.github.fgomapper.mapper.KeyRouterCore
import io.github.fgomapper.mapper.withScreen
import io.github.fgomapper.keymap.KeymapRepository
import io.github.fgomapper.keymap.KeymapServer
import io.github.fgomapper.overlay.OverlayHost
import io.github.fgomapper.overlay.OverlayState
import io.github.lib_automata.Location
import timber.log.Timber

/** The keymap spelling of [event]'s key and held modifiers (lock states ignored). */
fun chordOf(event: KeyEvent) = KeyChord(
    KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_"),
    event.isCtrlPressed, event.isShiftPressed, event.isAltPressed, event.isMetaPressed,
)

/**
 * Android side of the key path, owned by TapperService: builds the chord, asks [KeyRouterCore],
 * and hands consumed presses to [MapperWorker]. Also owns the in-game overlay, which needs the
 * same foreground and pause state.
 */
class KeyRouter(private val service: AccessibilityService) {
    // TapperService is FGA's and not a Hilt entry point; this avoids touching its declaration.
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun preferences(): IPreferences
        fun cutoutManager(): CutoutManager
        fun images(): IImageLoader
        fun display(): DisplayHelper
        fun keymaps(): KeymapRepository
    }

    companion object {
        /** The live router, for the debug key hook (app/src/debug) only. Main thread. */
        var active: KeyRouter? = null
            private set
    }

    private val foreground = ForegroundTracker(service)
    private val ime = ImeWatcher(service)
    private val keymaps: KeymapRepository
    private val core: KeyRouterCore
    private val worker: MapperWorker
    private val state = OverlayState()
    private val overlay: OverlayHost
    private val gestures: GestureExecutor
    private val main = Handler(Looper.getMainLooper())
    private val editDowns = HashSet<Int>()

    init {
        val deps = EntryPointAccessors.fromApplication(service.applicationContext, Deps::class.java)
        keymaps = deps.keymaps()
        core = KeyRouterCore(keymap())
        gestures = GestureExecutor(service, deps.preferences(), deps.cutoutManager())
        worker = MapperWorker(
            ::keymap,
            gestures,
            ScreenDetector(deps.images(), deps.preferences()) { deps.cutoutManager().getCutoutAppliedRegion() },
            service.applicationContext,
            server = { state.server.value ?: foreground.server },
            isPaused = { core.paused },
            overlay = state,
            onEdit = { main.post { overlay.startEdit() } },
        )
        overlay = OverlayHost(
            service, state, deps.display(),
            togglePause = {
                core.togglePause()
                state.paused.value = core.paused
            },
            toggleRecord = { CaptureService.toggleRecording(service, server()) },
            requestEdit = {
                val server = server()
                worker.snapshotForEdit(server, keymaps.keymap(server).value) { start -> main.post { overlay.beginEdit(start) } }
            },
            save = { server, screen, section -> keymaps.update(server) { it.withScreen(screen, section) } },
            toScript = gestures::toScript,
        )
        refreshForeground() // FGO may already be in front when the service (re)binds
        overlay.setShown(foreground.fgoForeground)
        active = this
    }

    /** The toolbar's server, else the FGO package last in front; EN before any FGO was seen. */
    private fun server() = KeymapServer.of(state.server.value ?: foreground.server)

    private fun keymap() = keymaps.keymap(server()).value

    // The top app window decides, not the last event's package: OEM floating windows (Xiaomi's game
    // toolbar, Notes' assistant) send window-state events while FGO stays in front. Overlays, the IME
    // and the shade aren't TYPE_APPLICATION windows.
    private fun refreshForeground(event: AccessibilityEvent? = null) {
        val app = try {
            service.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.maxByOrNull { it.layer }
        } catch (e: RuntimeException) {
            null
        }
        app?.root?.packageName?.let { return foreground.onTopApp(it.toString()) }
        event?.packageName?.let { return foreground.onWindowStateChanged(it.toString(), event.className?.toString()) }
        service.rootInActiveWindow?.packageName?.let { foreground.onWindowStateChanged(it.toString()) }
    }

    /** Main thread, must return fast: keymap lookups only (ADR-005). */
    fun onKeyEvent(event: KeyEvent): Boolean {
        val down = when (event.action) {
            KeyEvent.ACTION_DOWN -> true
            KeyEvent.ACTION_UP -> false
            else -> return false
        }
        // Edit mode owns the keyboard: a press assigns the pending keycap, nothing reaches the game.
        if (overlay.editing) {
            if (down) {
                editDowns += event.keyCode
                if (event.repeatCount == 0 && !KeyEvent.isModifierKey(event.keyCode)) overlay.onEditKey(chordOf(event))
            } else {
                editDowns -= event.keyCode
            }
            return true
        }
        // A key pressed in edit mode and released after it: the game never saw its DOWN.
        if (!down && editDowns.remove(event.keyCode)) return true
        val chord = chordOf(event)
        val fgo = foreground.fgoForeground
        val imeVisible = ime.imeVisible
        val repeat = event.repeatCount > 0
        core.keymap = keymap() // edits and server switches apply from the next key on
        val verdict = core.onKey(chord, down, repeat, event.eventTime, fgo, imeVisible)
        if (verdict == KeyRouterCore.Verdict.ACT) {
            val log = core.mayLog(fgo, imeVisible)
            when {
                !core.cursor.on || !KeyboardCursor.handles(chord) -> worker.submit(KeyPress(chord, repeat, log))
                KeyboardCursor.isMove(chord) -> core.cursor.move(chord, scriptWidth())
                else -> worker.submit(KeyPress(chord, repeat, log, cursorTap = core.cursor.position(scriptWidth())))
            }
        }
        state.paused.value = core.paused // the pause key flips it in onKey
        state.cursor.value = if (core.cursor.on) gestures.toScreen(core.cursor.position(scriptWidth()), Anchor.LEFT) else null
        return verdict != KeyRouterCore.Verdict.PASS
    }

    // Plain math on the current game area: rotation and window changes apply on the next key.
    private fun scriptWidth() = gestures.toScript(Location()).second

    fun onAccessibilityEvent(event: AccessibilityEvent) {
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> refreshForeground(event)
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> refreshForeground()
        }
        overlay.setShown(foreground.fgoForeground)
        // IME state only matters while FGO is foreground; skip the binder calls otherwise.
        if (foreground.fgoForeground) ime.recheck()
    }

    fun close() {
        if (active === this) active = null
        overlay.close()
        worker.close()
    }
}
