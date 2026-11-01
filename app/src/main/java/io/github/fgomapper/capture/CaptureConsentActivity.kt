package io.github.fgomapper.capture

import android.os.Bundle
import androidx.activity.ComponentActivity
import io.github.fate_grand_automata.ui.StartMediaProjection
import timber.log.Timber

/**
 * Transparent trampoline: shows the system capture-consent dialog and hands a fresh result to
 * [CaptureService]. A new consent every session; the result is never stored (capture doc §4.1).
 */
class CaptureConsentActivity : ComponentActivity() {
    private val consent = registerForActivityResult(StartMediaProjection()) { result ->
        if (result == null) {
            Timber.tag("FgoMapper/Capture").i("consent denied: detection off, global keys only")
        } else {
            // F9 or Record with capture off: record as soon as capture runs.
            CaptureService.start(this, result, intent.getStringExtra(CaptureService.EXTRA_RECORD))
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A recreated activity already has the dialog pending; don't ask twice.
        if (savedInstanceState == null) consent.launch(Unit)
    }
}
