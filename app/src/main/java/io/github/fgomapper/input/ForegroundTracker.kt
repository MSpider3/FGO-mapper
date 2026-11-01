package io.github.fgomapper.input

import android.content.Context
import android.view.inputmethod.InputMethodManager
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.ui.main.MainActivity
import io.github.fate_grand_automata.scripts.enums.GameServers
import timber.log.Timber

/**
 * FGO is foreground when the last `TYPE_WINDOW_STATE_CHANGED` came from an FGO package.
 * Only the event's package name is read, never window content.
 */
class ForegroundTracker(context: Context) {
    // Windows that sit on top of FGO without replacing it (keyboard, shade, our own overlays) would
    // otherwise flip the state to "not FGO" and nothing re-flips it when they close.
    private val overlayPackages = buildSet {
        add("com.android.systemui")
        add(context.packageName)
        context.getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.forEach { add(it.packageName) }
    }

    @Volatile
    var fgoForeground = false
        private set

    /** Server of the last FGO package seen in front; picks EN or JP templates. */
    @Volatile
    var server: GameServer? = null
        private set

    companion object {
        /** [server] for code outside the key router: names a recording started from the app. */
        @Volatile
        var lastServer: GameServer? = null
            private set
    }

    /** [className] is the window's class; only our own app's main activity is told apart by it. */
    fun onWindowStateChanged(packageName: String, className: String? = null) {
        // Our overlays and the consent activity sit on FGO, but the app itself replaces it: without
        // this the gate kept eating bound keys in the app's own screens (the binding sheet's key field).
        if (packageName in overlayPackages && className != MainActivity::class.java.name) return
        val server = GameServers.fromPackageName(packageName)
        val fgo = server != null
        if (fgo != fgoForeground) Timber.tag("FgoMapper/Foreground").i("fgo=%s", fgo)
        fgoForeground = fgo
        if (server != null) {
            this.server = server
            lastServer = server
        }
    }
}
