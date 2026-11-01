package io.github.fgomapper.input

import android.accessibilityservice.AccessibilityService
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.util.CutoutManager
import io.github.fgomapper.mapper.KeyChord
import io.github.fgomapper.mapper.KeyRouterCore
import io.github.fgomapper.mapper.Keymap
import io.github.fgomapper.mapper.KeymapCodec
import timber.log.Timber

/**
 * Android side of the key path, owned by TapperService: builds the chord, asks [KeyRouterCore],
 * and hands consumed presses to [MapperWorker].
 */
class KeyRouter(private val service: AccessibilityService) {
    // TapperService is FGA's and not a Hilt entry point; this avoids touching its declaration.
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun preferences(): IPreferences
        fun cutoutManager(): CutoutManager
        fun images(): IImageLoader
    }

    companion object {
        /** The live router, for the debug key hook (app/src/debug) only. Main thread. */
        var active: KeyRouter? = null
            private set
    }

    private val foreground = ForegroundTracker(service)
    private val ime = ImeWatcher(service)
    private val core: KeyRouterCore
    private val worker: MapperWorker

    init {
        val deps = EntryPointAccessors.fromApplication(service.applicationContext, Deps::class.java)
        // TODO(S5): load filesDir/keymaps/{en,jp}.json; until then only the bundled default.
        val keymap = try {
            service.assets.open("keymaps/default.json").bufferedReader().use { KeymapCodec.decode(it.readText()) }
        } catch (e: Exception) {
            Timber.tag("FgoMapper/Keymap").e(e, "default keymap rejected, all keys pass through")
            Keymap.EMPTY
        }
        core = KeyRouterCore(keymap)
        worker = MapperWorker(
            keymap,
            GestureExecutor(service, deps.preferences(), deps.cutoutManager()),
            ScreenDetector(deps.images(), deps.preferences()) { deps.cutoutManager().getCutoutAppliedRegion() },
            service.applicationContext,
            server = { foreground.server },
            isPaused = { core.paused },
        )
        refreshForeground() // FGO may already be in front when the service (re)binds
        active = this
    }

    // Window-state events only fire on a change, so also read the active window's package.
    private fun refreshForeground() {
        service.rootInActiveWindow?.packageName?.let { foreground.onWindowStateChanged(it.toString()) }
    }

    /** Main thread, must return fast: keymap lookups only (ADR-005). */
    fun onKeyEvent(event: KeyEvent): Boolean {
        val down = when (event.action) {
            KeyEvent.ACTION_DOWN -> true
            KeyEvent.ACTION_UP -> false
            else -> return false
        }
        val chord = KeyChord(
            KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_"),
            event.isCtrlPressed, event.isShiftPressed, event.isAltPressed, event.isMetaPressed,
        )
        val fgo = foreground.fgoForeground
        val imeVisible = ime.imeVisible
        val repeat = event.repeatCount > 0
        val verdict = core.onKey(chord, down, repeat, event.eventTime, fgo, imeVisible)
        if (verdict == KeyRouterCore.Verdict.ACT) worker.submit(KeyPress(chord, repeat, core.mayLog(fgo, imeVisible)))
        return verdict != KeyRouterCore.Verdict.PASS
    }

    fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            event.packageName?.let { foreground.onWindowStateChanged(it.toString()) }
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) refreshForeground()
        // IME state only matters while FGO is foreground; skip the binder calls otherwise.
        if (foreground.fgoForeground) ime.recheck()
    }

    fun close() {
        if (active === this) active = null
        worker.close()
    }
}
