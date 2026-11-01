package io.github.fgomapper.input

import android.content.Context
import android.view.inputmethod.InputMethodManager
import io.github.fate_grand_automata.scripts.enums.GameServer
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

    fun onWindowStateChanged(packageName: String) {
        if (packageName in overlayPackages) return
        val server = GameServers.fromPackageName(packageName)
        val fgo = server != null
        if (fgo != fgoForeground) Timber.tag("FgoMapper/Foreground").i("fgo=%s", fgo)
        fgoForeground = fgo
        if (server != null) this.server = server
    }
}
