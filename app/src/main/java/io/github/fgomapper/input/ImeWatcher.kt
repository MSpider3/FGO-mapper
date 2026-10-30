package io.github.fgomapper.input

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import timber.log.Timber

/**
 * "IME visible" = a keyboard window is on screen, or an editable field has input focus.
 *
 * The second signal exists because on Waydroid with a physical keyboard the soft keyboard view
 * stays hidden (`mIsInputViewShown=false`, so likely no `TYPE_INPUT_METHOD` window), while FGO's
 * Unity input strip (an EditText) holds focus during name entry (screen-catalog.md, name_entry).
 * Only window types and the focused node's `isEditable` are read, never text.
 */
class ImeWatcher(private val service: AccessibilityService) {
    @Volatile
    var imeVisible = false
        private set

    /** Call on window changes; it does binder calls, so never from `onKeyEvent`. */
    fun recheck() {
        val imeWindow = try {
            service.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        } catch (e: RuntimeException) {
            Timber.tag("FgoMapper/Ime").w(e, "windows unavailable")
            false
        }
        val editableFocus = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isEditable == true
        val visible = imeWindow || editableFocus
        if (visible != imeVisible) {
            // Device test reads this to learn which signal fires on Waydroid.
            Timber.tag("FgoMapper/Ime").i("visible=%s imeWindow=%s editableFocus=%s", visible, imeWindow, editableFocus)
        }
        imeVisible = visible
    }
}
