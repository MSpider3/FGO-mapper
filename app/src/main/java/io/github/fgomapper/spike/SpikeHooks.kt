package io.github.fgomapper.spike

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.os.Build
import android.view.KeyEvent
import io.github.fate_grand_automata.BuildConfig
import timber.log.Timber

/**
 * Throwaway S0 spike hooks (debug builds only). Deleted in S1 when KeyRouter replaces them.
 *
 * - S0-1: logs which keys reach `onKeyEvent`. Only non-text keys are logged, so nothing typed
 *   (letters, digits) ever lands in logcat.
 * - S0-2: `adb shell am broadcast -a io.github.fgomapper.SPIKE_TAP --ei x 960 --ei y 520`
 *   taps that screen point with `dispatchGesture`.
 */
object SpikeHooks {
    private const val TAG = "FgoMapper/Spike"
    private const val ACTION_TAP = "io.github.fgomapper.SPIKE_TAP"

    private val loggableKeys = setOf(
        KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_ESCAPE,
        KeyEvent.KEYCODE_F1, KeyEvent.KEYCODE_F9, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN,
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
    )

    private const val ACTION_GL = "io.github.fgomapper.SPIKE_GL"
    private var receiver: BroadcastReceiver? = null
    private var glReceiver: BroadcastReceiver? = null

    fun onKeyEvent(event: KeyEvent) {
        if (!BuildConfig.DEBUG || event.keyCode !in loggableKeys) return
        Timber.tag(TAG).i(
            "key %s action=%d source=0x%x device=%s",
            KeyEvent.keyCodeToString(event.keyCode), event.action, event.source, event.device?.name
        )
    }

    fun attach(service: AccessibilityService) {
        if (!BuildConfig.DEBUG || receiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val x = intent.getIntExtra("x", -1).toFloat()
                val y = intent.getIntExtra("y", -1).toFloat()
                if (x < 0 || y < 0) return
                val stroke = GestureDescription.StrokeDescription(Path().apply { moveTo(x, y) }, 0, 50)
                val ok = service.dispatchGesture(
                    GestureDescription.Builder().addStroke(stroke).build(),
                    object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(d: GestureDescription?) = Timber.tag(TAG).i("tap (%s,%s) completed", x, y)
                        override fun onCancelled(d: GestureDescription?) = Timber.tag(TAG).w("tap (%s,%s) cancelled", x, y)
                    },
                    null
                )
                Timber.tag(TAG).i("tap (%s,%s) dispatched=%s", x, y, ok)
            }
        }
        val gl = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = GlSpike.run()
        }
        if (Build.VERSION.SDK_INT >= 33) service.registerReceiver(gl, IntentFilter(ACTION_GL), Context.RECEIVER_EXPORTED)
        else service.registerReceiver(gl, IntentFilter(ACTION_GL))
        glReceiver = gl
        val filter = IntentFilter(ACTION_TAP)
        if (Build.VERSION.SDK_INT >= 33) service.registerReceiver(r, filter, Context.RECEIVER_EXPORTED)
        else service.registerReceiver(r, filter)
        receiver = r
    }

    fun detach(service: AccessibilityService) {
        receiver?.let { service.unregisterReceiver(it) }
        glReceiver?.let { service.unregisterReceiver(it) }
        receiver = null
        glReceiver = null
    }
}
