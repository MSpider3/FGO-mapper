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
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.core.content.edit
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fate_grand_automata.util.DisplayHelper
import io.github.fate_grand_automata.util.FakedComposeView
import io.github.fgomapper.capture.CaptureService
import io.github.fgomapper.mapper.Keycaps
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
    private val display: DisplayHelper,
    private val togglePause: () -> Unit,
) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val prefs = service.getSharedPreferences("fgomapper_overlay", Context.MODE_PRIVATE)

    // AndroidUiDispatcher carries a frame clock, which the bubble's snap animation needs.
    private val scope = CoroutineScope(SupervisorJob() + AndroidUiDispatcher.Main)
    private val handler = Handler(Looper.getMainLooper())
    private val closeToolbar = Runnable { setToolbar(false) }
    private var snap: Job? = null

    private val labelParams = params(LayoutParams.MATCH_PARENT, LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN)
    private val bubbleParams = params(LayoutParams.WRAP_CONTENT, LayoutParams.FLAG_NOT_TOUCH_MODAL)
    private val toolbarParams = params(
        LayoutParams.WRAP_CONTENT,
        LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
    )

    private val labelLayer = FakedComposeView(service) { OverlayTheme { LabelLayer(state) } }
    private val bubble = FakedComposeView(service) {
        OverlayTheme {
            Bubble(state, onTap = ::onBubbleTap, onLongPress = { setToolbar(true) }, onDrag = ::drag, onDragEnd = ::snapToEdge)
        }
    }
    private val toolbar = FakedComposeView(service) {
        OverlayTheme {
            BubbleToolbar(
                state,
                onTogglePause = togglePause,
                onDetection = { CaptureService.toggle(service) },
                onClose = { setToolbar(false) },
            )
        }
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
    }.apply { addView(toolbar.view) }

    private var shown = false
    private var toolbarOpen = false

    init {
        state.labelsVisible.value = prefs.getBoolean(KEY_LABELS, false)
        state.server.value = prefs.getString(KEY_SERVER, null)?.let(GameServers::deserialize)
        scope.launch { state.labelsVisible.drop(1).collect { prefs.edit { putBoolean(KEY_LABELS, it) } } }
        scope.launch { state.server.drop(1).collect { prefs.edit { putString(KEY_SERVER, it?.serialize()) } } }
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
        } else {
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
        handler.removeCallbacks(closeToolbar)
        listOf(labelLayer, bubble, toolbar).forEach { it.close() }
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
        if (view.isAttachedToWindow) runCatching { windows.removeView(view) }.onFailure { Timber.tag(TAG).w(it, "can't remove an overlay window") }
    }

    private fun update(view: View, params: LayoutParams) {
        if (view.isAttachedToWindow) windows.updateViewLayout(view, params)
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
        const val TOOLBAR_IDLE_MS = 4000L
        const val KEY_LABELS = "labels_visible"
        const val KEY_SERVER = "server"
        const val KEY_X = "bubble_x"
        const val KEY_Y = "bubble_y"
    }
}
