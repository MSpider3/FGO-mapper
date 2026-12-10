package io.github.fgomapper.input

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.fate_grand_automata.accessibility.TapperService
import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.util.CutoutManager
import io.github.fate_grand_automata.util.DisplayHelper
import io.github.fgomapper.capture.CaptureService
import io.github.fgomapper.mapper.Anchor
import io.github.fgomapper.mapper.ForegroundRecheckGate
import io.github.fgomapper.mapper.KeyChord
import io.github.fgomapper.mapper.KeyboardCursor
import io.github.fgomapper.mapper.KeyRouterCore
import io.github.fgomapper.mapper.MouseTouchTracker
import io.github.fgomapper.mapper.withScreen
import io.github.fgomapper.keymap.KeymapRepository
import io.github.fgomapper.keymap.KeymapServer
import io.github.fgomapper.overlay.OverlayHost
import io.github.fgomapper.overlay.OverlayState
import io.github.fgomapper.settings.MapperPrefs
import io.github.lib_automata.Location
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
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
        fun mapperPrefs(): MapperPrefs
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
    private val mouseTracker = MouseTouchTracker()
    private val notification: MapperNotification
    private val main = Handler(Looper.getMainLooper())
    private val foregroundRecheckGate = ForegroundRecheckGate()
    private var lastMouseFallbackActive = false
    private var mouseFallbackSyncPending = false
    private val foregroundRecheckRunnable = Runnable {
        foregroundRecheckGate.completed(SystemClock.uptimeMillis())
        if (!core.enabled || foreground.fgoForeground) return@Runnable
        refreshForeground()
        if (foreground.fgoForeground) {
            overlay.setShown(true)
            ime.recheck()
            syncMouseFallback()
        }
    }
    private val mouseFallbackSyncRunnable = Runnable {
        mouseFallbackSyncPending = false
        syncMouseFallback()
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val editDowns = HashSet<Int>()

    init {
        val deps = EntryPointAccessors.fromApplication(service.applicationContext, Deps::class.java)
        keymaps = deps.keymaps()
        core = KeyRouterCore(keymap())
        gestures = GestureExecutor(service, deps.preferences(), deps.cutoutManager())
        worker = MapperWorker(
            ::keymap,
            gestures,
            ScreenDetector(
                deps.images(),
                deps.preferences(),
                window = { deps.cutoutManager().getCutoutAppliedRegion() },
                onHighlights = { state.debugHighlights.value = it },
            ),
            service.applicationContext,
            server = { state.server.value ?: foreground.server },
            isPaused = { core.paused },
            overlay = state,
            onEdit = { main.post { overlay.startEdit() } },
        )
        overlay = OverlayHost(
            service, state, deps.mapperPrefs(), deps.display(),
            togglePause = {
                core.togglePause()
                state.paused.value = core.paused
                syncMouseFallback()
            },
            toggleRecord = { CaptureService.toggleRecording(service, server()) },
            requestEdit = {
                val server = server()
                worker.snapshotForEdit(server, keymaps.keymap(server).value) { start -> main.post { overlay.beginEdit(start) } }
            },
            save = { server, screen, section -> keymaps.update(server) { it.withScreen(screen, section) } },
            toScript = gestures::toScript,
        )
        notification = MapperNotification(service) { enabled -> setEnabled(enabled) }
        refreshForeground() // FGO may already be in front when the service (re)binds
        TapperService.updateMapperEnabled(core.enabled)
        overlay.setShown(core.enabled && foreground.fgoForeground)
        syncMouseFallback()
        scope.launch { state.editing.drop(1).collect { syncMouseFallback() } }
        notification.show(core.enabled)
        active = this
    }

    fun refreshNotification() {
        notification.show(core.enabled)
    }

    /** Turn off (hide overlay, pass keys through, stop capture) or turn back on. Main thread. */
    fun setEnabled(enabled: Boolean) {
        if (core.enabled == enabled) return
        core.setEnabled(enabled)
        TapperService.updateMapperEnabled(enabled)
        if (!enabled) {
            state.cursor.value = null
            mouseTracker.reset()
            overlay.setShown(false)
            if (CaptureService.running.value) main.post { CaptureService.stop(service) }
        } else {
            refreshForeground()
            overlay.setShown(foreground.fgoForeground)
        }
        syncMouseFallback()
        notification.show(enabled)
        Timber.tag("FgoMapper/Service").i("mapper enabled=%s", enabled)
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
        if (core.enabled && overlay.editing) {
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
        // Refocus race: the first key after switching back to FGO can arrive before
        // onAccessibilityEvent sees the window change, so schedule an async recheck off onKeyEvent
        // instead of stalling the input dispatcher on Binder IPC.
        if (core.enabled && down && !foreground.fgoForeground && foregroundRecheckGate.request(SystemClock.uptimeMillis())) {
            main.post(foregroundRecheckRunnable)
        }
        val chord = chordOf(event)
        val fgo = foreground.fgoForeground
        val imeVisible = ime.imeVisible
        val repeat = event.repeatCount > 0
        core.keymap = keymap() // edits and server switches apply from the next key on
        val verdict = core.onKey(chord, down, repeat, event.eventTime, fgo, imeVisible)
        if (verdict == KeyRouterCore.Verdict.ACT) {
            val log = core.mayLog(fgo, imeVisible)
            val now = System.nanoTime()
            when {
                !core.cursor.on || !KeyboardCursor.handles(chord) -> worker.submit(KeyPress(chord, repeat, log, submittedNanos = now))
                KeyboardCursor.isMove(chord) -> core.cursor.move(chord, scriptWidth())
                else -> worker.submit(KeyPress(chord, repeat, log, cursorTap = core.cursor.position(scriptWidth()), submittedNanos = now))
            }
        }
        state.paused.value = core.paused // the pause key flips it in onKey
        state.cursor.value = if (core.cursor.on) gestures.toScreen(core.cursor.position(scriptWidth()), Anchor.LEFT) else null
        scheduleMouseFallbackSync()
        return verdict != KeyRouterCore.Verdict.PASS
    }

    // Plain math on the current game area: rotation and window changes apply on the next key.
    private fun scriptWidth() = gestures.toScript(Location()).second

    private fun mouseFallbackActive() = MouseTouchTracker.shouldIntercept(
        enabled = core.enabled,
        fgoForeground = foreground.fgoForeground,
        paused = core.paused,
        editing = overlay.editing,
        imeVisible = ime.imeVisible,
        waydroidCovers = WaydroidMouse.coversPackage(foreground.foregroundPackage),
    )

    private fun syncMouseFallback() {
        val active = mouseFallbackActive()
        lastMouseFallbackActive = active
        mouseFallbackSyncPending = false
        if (!active) mouseTracker.reset()
        (service as? TapperService)?.setMouseFallbackEnabled(active)
    }

    private fun scheduleMouseFallbackSync() {
        if (mouseFallbackSyncPending || mouseFallbackActive() == lastMouseFallbackActive) return
        mouseFallbackSyncPending = true
        main.post(mouseFallbackSyncRunnable)
    }

    /**
     * API 34+ mouse-to-touch fallback: when Unity runs on a device without Waydroid's `fake_touch`,
     * translate primary mouse clicks, drags, and wheel scrolls into touchscreen gestures while FGO is active.
     */
    fun onMotionEvent(event: MotionEvent) {
        if (!event.isFromSource(InputDevice.SOURCE_MOUSE)) return
        val active = mouseFallbackActive()
        if (event.actionMasked == MotionEvent.ACTION_SCROLL) {
            val bounds = gestures.screenRegion()
            val maxX = (bounds.right - 1).coerceAtLeast(bounds.x).toFloat()
            val swipe = mouseTracker.onScroll(
                x = event.rawX.coerceIn(bounds.x.toFloat(), maxX),
                y = event.rawY,
                vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL),
                timeMs = event.eventTime,
                minY = bounds.y.toFloat(),
                maxY = bounds.bottom.toFloat(),
                active = active,
            )
            if (swipe != null) gestures.dispatchScreenSwipe(swipe.x1, swipe.y1, swipe.x2, swipe.y2, swipe.durationMs)
            return
        }
        val pointerAction = when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if ((event.buttonState and MotionEvent.BUTTON_PRIMARY) == 0 && event.buttonState != 0) return
                MouseTouchTracker.PointerAction.DOWN
            }
            MotionEvent.ACTION_MOVE -> {
                if ((event.buttonState and MotionEvent.BUTTON_PRIMARY) == 0) return
                MouseTouchTracker.PointerAction.MOVE
            }
            MotionEvent.ACTION_UP -> MouseTouchTracker.PointerAction.UP
            MotionEvent.ACTION_CANCEL -> MouseTouchTracker.PointerAction.CANCEL
            else -> return
        }
        when (val gesture = mouseTracker.onPointer(pointerAction, event.rawX, event.rawY, event.eventTime, active)) {
            is MouseTouchTracker.MouseGesture.Tap -> gestures.dispatchScreenTap(gesture.x, gesture.y)
            is MouseTouchTracker.MouseGesture.Swipe ->
                gestures.dispatchScreenSwipe(gesture.x1, gesture.y1, gesture.x2, gesture.y2, gesture.durationMs)
            null -> {}
        }
    }

    fun onAccessibilityEvent(event: AccessibilityEvent) {
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> refreshForeground(event)
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> refreshForeground()
        }
        overlay.setShown(core.enabled && foreground.fgoForeground)
        // IME state only matters while FGO is foreground; skip the binder calls otherwise.
        if (core.enabled && foreground.fgoForeground) ime.recheck()
        syncMouseFallback()
    }

    fun close() {
        if (active === this) active = null
        main.removeCallbacksAndMessages(null)
        foregroundRecheckGate.reset()
        mouseFallbackSyncPending = false
        (service as? TapperService)?.setMouseFallbackEnabled(false)
        scope.cancel()
        notification.close()
        overlay.close()
        worker.close()
    }
}
