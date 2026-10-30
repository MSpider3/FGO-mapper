package io.github.fate_grand_automata.util

import android.content.Context
import androidx.annotation.StringRes
import io.github.fate_grand_automata.R

class KnownException(val reason: Reason) : Exception("${reason::class.simpleName}(${reason.args.joinToString()})") {
    sealed class Reason(@param:StringRes val resId: Int, vararg val args: Any) {
        class CouldNotCreateDirectory(name: String) : Reason(R.string.error_could_not_create_directory, name)
        class CouldNotCreateFile(name: String) : Reason(R.string.error_could_not_create_file, name)
        object CouldNotOpenFileForRecording : Reason(R.string.error_could_not_open_file_for_recording)
        // fgomapper: support-image and drop-screenshot reasons removed with the farming scripts

        class FailedRootPermission(e: Exception) : Reason(R.string.error_failed_root_permission, e.message.toString())

        object NoVirtualDisplay : Reason(R.string.error_no_virtual_display)
        object NoScreenshotReceived : Reason(R.string.error_no_screenshot_received)
        object ScreenCaptureStopped : Reason(R.string.error_screen_capture_stopped)

        fun msg(context: Context): String = context.getString(resId, *args)
    }
}
