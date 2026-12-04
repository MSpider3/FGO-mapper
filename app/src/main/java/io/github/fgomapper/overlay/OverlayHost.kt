package io.github.fgomapper.overlay

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import androidx.compose.animation.core.animate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.core.content.edit
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fate_grand_automata.util.DisplayHelper
import io.github.fate_grand_automata.util.FakedComposeView
import io.github.fgomapper.capture.CaptureService
import io.github.fgomapper.keymap.KeymapServer
import io.github.fgomapper.mapper.Action
import io.github.fgomapper.mapper.KeyChord
import io.github.fgomapper.mapper.Keycaps
import io.github.fgomapper.mapper.Point
import io.github.fgomapper.mapper.Screen
import io.github.fgomapper.settings.MapperPrefs
import io.github.fgomapper.ui.theme.motionScheme
import io.github.lib_automata.Location
import io.github.lib_automata.Size
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.math.roundToInt

/**
 * The in-game overlay (ui-design §4): bubble, bubble toolbar and label layer, all
 * `TYPE_ACCESSIBILITY_OVERLAY` windows of [service] (ADR-003), shown only while FGO is in front.
 * Main thread only.
 */
class OverlayHost(
    private val service: AccessibilityService,
    private val state: OverlayState,
    private val mapperPrefs: MapperPrefs,
    private val display: DisplayHelper,
    private val togglePause: () -> Unit,
    /** Start or stop recording (F9's action). */
    private val toggleRecord: () -> Unit,
    /** Asks the worker for an [EditStart]; it comes back through [beginEdit]. */
    private val requestEdit: () -> Unit,
    /** Writes an edited screen section to the keymap file. */
    private val save: suspend (KeymapServer, Screen, Map<KeyChord, Action>) -> Unit,
    /** Screen px → absolute script point and script width (GestureExecutor.toScript). */
    private val toScript: (Location) -> Pair<Point, Int>,
) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val prefs = service.getSharedPreferences("fgomapper_overlay", Context.MODE_PRIVATE)

    // AndroidUiDispatcher carries a frame clock, which the bubble's snap animation needs.
    private val scope = CoroutineScope(SupervisorJob() + AndroidUiDispatcher.Main)
    private val handler = Handler(Looper.getMainLooper())
    private val closeToolbar = Runnable { setToolbar(false) }
    private var snap: Job? = null

    private val editParams = params(LayoutParams.MATCH_PARENT, LayoutParams.FLAG_LAYOUT_IN_SCREEN)
    private val labelParams = params(LayoutParams.MATCH_PARENT, LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN)
    private val bubbleParams = params(LayoutParams.WRAP_CONTENT, LayoutParams.FLAG_NOT_TOUCH_MODAL)
    private val toolbarParams = params(
        LayoutParams.WRAP_CONTENT,
        LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
    )

    private val labelLayer = FakedComposeView(service) { OverlayTheme { LabelLayer(state, mapperPrefs) } }
    private val bubble = FakedComposeView(service) {
        OverlayTheme {
            Bubble(state, mapperPrefs, onTap = ::onBubbleTap, onLongPress = { setToolbar(true) }, onDrag = ::drag, onDragEnd = ::snapToEdge)
        }
    }
    private val toolbar = FakedComposeView(service) {
        OverlayTheme {
            BubbleToolbar(
                state,
                onServerChange = mapperPrefs::setServerOverride,
                onTogglePause = togglePause,
                onEdit = ::startEdit,
                onRecord = toggleRecord,
                onDetection = { CaptureService.toggle(service) },
                onClose = { setToolbar(false) },
            )
        }
    }

    private var session by mutableStateOf<EditSession?>(null)
    private var saving = false
    private val editLayer = FakedComposeView(service) {
        OverlayTheme { session?.let { EditLayer(it, onDone = ::finishEdit, onCancel = { endEdit("cancelled", restore = true) }) } }
    }

    // Any touch keeps the toolbar open another 4 s; a touch outside it closes it (ui-design §4.3).
    private val toolbarRoot = object : FrameLayout(service) {
        @SuppressLint("ClickableViewAccessibility")
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                setToolbar(false)
                return false
            }
            restartToolbarTimer()
            return super.dispatchTouchEvent(event)
        }
    }.apply {
        // Compose reads the owners from the window's root view, which is this wrapper, not the ComposeView.
        setViewTreeLifecycleOwner(toolbar)
        setViewTreeViewModelStoreOwner(toolbar)
        setViewTreeSavedStateRegistryOwner(toolbar)
        addView(toolbar.view)
    }

    private var shown = false
    private var toolbarOpen = false

    init {
        state.labelsVisible.value = prefs.getBoolean(KEY_LABELS, false)
        // Migrate any earlier toolbar server choice into MapperPrefs once so Settings and Toolbar share it.
        prefs.getString(KEY_SERVER, null)?.let(GameServers::deserialize)?.let { legacy ->
            mapperPrefs.setServerOverride(legacy)
            prefs.edit { remove(KEY_SERVER) }
        }
        scope.launch { state.labelsVisible.drop(1).collect { prefs.edit { putBoolean(KEY_LABELS, it) } } }
        scope.launch { mapperPrefs.serverOverride.collect { state.server.value = it } }
    }

    /** Called on every accessibility event; cheap when nothing changed. */
    fun setShown(fgo: Boolean) {
        state.fgoForeground.value = fgo
        if (fgo == shown) return
        if (fgo) {
            val screen = screenSize()
            bubbleParams.x = prefs.getInt(KEY_X, 0)
            bubbleParams.y = prefs.getInt(KEY_Y, screen.height / 2)
            if (!add(labelLayer.view, labelParams)) return
            if (!add(bubble.view, bubbleParams)) {
                remove(labelLayer.view)
                return
            }
            // The app's "Edit in game". shortcut: a fixed wait for FGO's first frame after the switch;
            // wait for a frame newer than the switch if 700 ms proves too short.
            if (OverlayState.editRequested.value) {
                OverlayState.editRequested.value = false
                handler.postDelayed(::startEdit, EDIT_REQUEST_DELAY_MS)
            }
        } else {
            endEdit("FGO left the foreground, edits dropped", restore = false)
            setToolbar(false)
            snap?.cancel()
            remove(bubble.view)
            remove(labelLayer.view)
        }
        shown = fgo
        Timber.tag(TAG).i("shown=%s", fgo)
    }

    fun close() {
        setShown(false)
        scope.cancel()
        handler.removeCallbacksAndMessages(null)
        listOf(labelLayer, bubble, toolbar, editLayer).forEach { it.close() }
    }

    /** Edit mode owns the keyboard (KeyRouter routes every key to [onEditKey]). */
    val editing get() = session != null

    fun onEditKey(chord: KeyChord) {
        session?.onKey(chord)
    }

    /** The toolbar's Edit, the `edit` key, or the app's "Edit in game". */
    fun startEdit() {
        if (!shown || session != null) return
        setToolbar(false)
        requestEdit()
    }

    /** The worker's snapshot of the screen to edit; the edit layer replaces the labels and the bubble. */
    fun beginEdit(start: EditStart) {
        if (!shown || session != null) return
        session = EditSession(start, toScript)
        remove(bubble.view)
        remove(labelLayer.view)
        if (!add(editLayer.view, editParams)) return endEdit("no edit window", restore = true)
        state.editing.value = true
        Timber.tag(EDIT_TAG).i(
            "edit %s screen=%s own=%d shown=%d", start.server.key, start.screen.key, start.section.size, start.caps.size,
        )
    }

    private fun finishEdit() {
        val s = session ?: return
        if (!s.changed) return endEdit("done, nothing changed", restore = true)
        if (saving) return
        saving = true
        scope.launch {
            try {
                save(s.server, s.screen, s.section)
                endEdit("saved ${s.section.size} bindings on ${s.screen.key}", restore = true)
            } catch (e: Exception) {
                // Edit mode stays open, so nothing is lost: Done again retries, Cancel drops it.
                Timber.tag(EDIT_TAG).e(e, "save failed")
            } finally {
                saving = false
            }
        }
    }

    private fun endEdit(why: String, restore: Boolean) {
        if (session == null) return
        session = null
        state.editing.value = false
        remove(editLayer.view)
        if (restore && shown) {
            add(labelLayer.view, labelParams)
            add(bubble.view, bubbleParams)
        }
        Timber.tag(EDIT_TAG).i("edit ended: %s", why)
    }

    /** With detection off a tap starts it (consent) instead: labels without detection show `global` only. */
    private fun onBubbleTap() {
        if (CaptureService.running.value) state.labelsVisible.update { !it } else CaptureService.toggle(service)
    }

    private fun drag(dx: Float, dy: Float) {
        snap?.cancel()
        setToolbar(false)
        bubbleParams.x += dx.roundToInt()
        bubbleParams.y += dy.roundToInt()
        update(bubble.view, bubbleParams)
    }

    private fun snapToEdge() {
        val from = Location(bubbleParams.x, bubbleParams.y)
        val to = Keycaps.snapToEdge(from, Size(bubble.view.width, bubble.view.height), screenSize())
        snap?.cancel()
        snap = scope.launch {
            animate(0f, 1f, animationSpec = motionScheme(service).defaultSpatialSpec()) { t, _ ->
                bubbleParams.x = from.x + ((to.x - from.x) * t).roundToInt()
                bubbleParams.y = from.y + ((to.y - from.y) * t).roundToInt()
                update(bubble.view, bubbleParams)
            }
            prefs.edit {
                putInt(KEY_X, to.x)
                putInt(KEY_Y, to.y)
            }
        }
    }

    /** Next to the bubble, on the side away from its edge. */
    private fun setToolbar(open: Boolean) {
        if (open && !shown) return
        if (open == toolbarOpen) {
            if (open) restartToolbarTimer()
            return
        }
        if (open) {
            val screen = screenSize()
            val gap = dp(8)
            val onRight = bubbleParams.x + bubble.view.width / 2 < screen.width / 2
            toolbarParams.gravity = Gravity.TOP or if (onRight) Gravity.LEFT else Gravity.RIGHT
            toolbarParams.x = if (onRight) bubbleParams.x + bubble.view.width + gap else screen.width - bubbleParams.x + gap
            // The toolbar is 64 dp tall; centre it on the bubble.
            toolbarParams.y = maxOf(0, bubbleParams.y + bubble.view.height / 2 - dp(32))
            if (!add(toolbarRoot, toolbarParams)) return
            restartToolbarTimer()
        } else {
            handler.removeCallbacks(closeToolbar)
            remove(toolbarRoot)
        }
        toolbarOpen = open
    }

    private fun restartToolbarTimer() {
        handler.removeCallbacks(closeToolbar)
        handler.postDelayed(closeToolbar, TOOLBAR_IDLE_MS)
    }

    private fun screenSize() = display.metrics.let { Size(it.widthPixels, it.heightPixels) }

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).roundToInt()

    private fun add(view: View, params: LayoutParams) = try {
        windows.addView(view, params)
        true
    } catch (e: Exception) {
        // BadTokenException once the service is unbinding; an overlay isn't worth a crash.
        Timber.tag(TAG).w(e, "can't add an overlay window")
        false
    }

    private fun remove(view: View) {
        // parent, not isAttachedToWindow: addView sets it at once, attaching waits for the first
        // traversal, and a hide in between left the window added ("already added" on the next show).
        if (view.parent != null) runCatching { windows.removeView(view) }.onFailure { Timber.tag(TAG).w(it, "can't remove an overlay window") }
    }

    private fun update(view: View, params: LayoutParams) {
        if (view.parent != null) windows.updateViewLayout(view, params)
    }

    private fun params(size: Int, extraFlags: Int) = LayoutParams().apply {
        type = LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        format = PixelFormat.TRANSLUCENT
        flags = LayoutParams.FLAG_NOT_FOCUSABLE or extraFlags
        width = size
        height = size
        @SuppressLint("RtlHardcoded")
        gravity = Gravity.TOP or Gravity.LEFT
        // Same space as the game, so screen px from the Transformer land on its buttons.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private companion object {
        const val TAG = "FgoMapper/Overlay"
        const val EDIT_TAG = "FgoMapper/Edit"
        const val EDIT_REQUEST_DELAY_MS = 700L
        const val TOOLBAR_IDLE_MS = 4000L
        const val KEY_LABELS = "labels_visible"
        const val KEY_SERVER = "server"
        const val KEY_X = "bubble_x"
        const val KEY_Y = "bubble_y"
    }
}
