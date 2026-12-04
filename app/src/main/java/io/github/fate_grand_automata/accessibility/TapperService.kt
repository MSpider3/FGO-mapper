package io.github.fate_grand_automata.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Build
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fgomapper.input.KeyRouter
import timber.log.Timber

class TapperService : AccessibilityService() {
    companion object {
        private val mServiceStarted = mutableStateOf(false)
        val serviceStarted: State<Boolean> = mServiceStarted

        // fgomapper: notification / app Turn off ↔ Turn on state
        private val mMapperEnabled = mutableStateOf(true)
        val mapperEnabled: State<Boolean> = mMapperEnabled

        internal fun updateMapperEnabled(enabled: Boolean) {
            mMapperEnabled.value = enabled
        }

        fun setMapperEnabled(enabled: Boolean) {
            instance?.keyRouter?.setEnabled(enabled)
        }

        fun refreshNotification() {
            instance?.keyRouter?.refreshNotification()
        }

        var instance: TapperService? = null
            private set(value) {
                field = value
                mServiceStarted.value = value != null
            }
    }

    override fun onServiceConnected() {
        Timber.i("Accessibility Service bound to system")

        // fgomapper: no packageNames filter — the mapper must see other apps come forward to stop
        // consuming keys there. Only package names are read (see ForegroundTracker).

        instance = this
        super.onServiceConnected()
        keyRouter = KeyRouter(this) // fgomapper: key mapping
    }

    // fgomapper: claim SOURCE_MOUSE only while active in FGO so other apps keep mouse clicks (API 34+)
    fun setMouseFallbackEnabled(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val info = serviceInfo ?: return
        val current = (info.motionEventSources and InputDevice.SOURCE_MOUSE) != 0
        if (current == enabled) return
        info.flags = if (enabled) {
            info.flags or AccessibilityServiceInfo.FLAG_SEND_MOTION_EVENTS
        } else {
            info.flags and AccessibilityServiceInfo.FLAG_SEND_MOTION_EVENTS.inv()
        }
        info.motionEventSources = if (enabled) {
            info.motionEventSources or InputDevice.SOURCE_MOUSE
        } else {
            info.motionEventSources and InputDevice.SOURCE_MOUSE.inv()
        }
        serviceInfo = info
        Timber.tag("FgoMapper/Mouse").i("api34+ mouse fallback=%s sources=0x%x", enabled, info.motionEventSources)
    }

    // fgomapper: key mapping
    private var keyRouter: KeyRouter? = null

    // fgomapper: key mapping
    override fun onKeyEvent(event: KeyEvent): Boolean = keyRouter?.onKeyEvent(event) ?: false

    // fgomapper: mouse-to-touch fallback (API 34+)
    override fun onMotionEvent(event: MotionEvent) {
        keyRouter?.onMotionEvent(event)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        keyRouter?.close() // fgomapper: key mapping
        keyRouter = null
        mMapperEnabled.value = true // fgomapper: reset toggle state on unbind
        Timber.i("Accessibility Service unbind")
        Toast.makeText(this, "FGA Accessibility stopped", Toast.LENGTH_SHORT).show()
        instance = null

        return super.onUnbind(intent)
    }

    /**
     * The server of the last FGO app seen in the foreground, or null if none has been seen yet.
     * Only packages in [GameServers.packageNames] are detected, so unlisted FGO versions and FGO
     * running inside an app cloner leave this null.
     */
    var detectedFgoServer: GameServer? = null
        private set

    /**
     * This method is called on any subscribed [AccessibilityEvent] in tapper_service.xml.
     *
     * When the app in the foreground changes, this method will check if the foreground app is one
     * of the FGO APKs.
     */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.let { keyRouter?.onAccessibilityEvent(it) } // fgomapper: foreground + IME tracking
        when (event?.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val foregroundAppName = event.packageName?.toString()
                    ?: return

                GameServers.fromPackageName(foregroundAppName)?.let { server ->
                    Timber.d("Detected FGO: $server")

                    detectedFgoServer = server
                }
            }

            else -> {}
        }
    }

    override fun onInterrupt() {}
}