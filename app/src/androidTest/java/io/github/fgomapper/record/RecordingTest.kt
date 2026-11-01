package io.github.fgomapper.record

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.fgomapper.capture.CaptureService
import io.github.fgomapper.keymap.KeymapServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import timber.log.Timber

/**
 * capture doc §7: real recordings through the running app's one projection. The consent dialog
 * needs a tap, so [startCapture] skips the test unless capture comes up within 20 s: run
 * `adb shell appops set io.github.fgomapper.debug PROJECT_MEDIA allow` first (Android then grants
 * consent without the dialog), or tap "Start now" yourself. Audio is checked only when
 * RECORD_AUDIO is granted (`adb shell pm grant io.github.fgomapper.debug android.permission.RECORD_AUDIO`).
 * Each test deletes the file it made.
 */
@RunWith(AndroidJUnit4::class)
class RecordingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private val audioOn
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    @Before
    fun startCapture() {
        if (!CaptureService.running.value) {
            instrumentation.runOnMainSync { CaptureService.toggle(context) }
            waitFor(20_000) { CaptureService.running.value }
        }
        assumeTrue(
            "capture not running: run `adb shell appops set ${context.packageName} PROJECT_MEDIA allow`, or tap Start now",
            CaptureService.running.value,
        )
        assumeTrue("a recording is already running", !CaptureService.recording.value)
    }

    @Test
    fun tenSecondRecordingIsSaved() {
        val before = names()
        record()
        SystemClock.sleep(10_000)
        record()
        assertTrue("recording didn't stop", waitFor(10_000) { !CaptureService.recording.value })
        checkNewFile(before, minMs = 9_500)
    }

    /** The notification's Stop / the status-bar chip: capture ends mid-recording, the file must still play. */
    @Test
    fun stoppingCaptureMidRecordingKeepsTheFile() {
        val before = names()
        record()
        SystemClock.sleep(4_000)
        instrumentation.runOnMainSync { CaptureService.stop(context) }
        assertTrue("capture didn't stop", waitFor(10_000) { !CaptureService.running.value })
        checkNewFile(before, minMs = 3_500)
    }

    /** Toggles recording, and waits for it to start when it was off. */
    private fun record() {
        val wasRecording = CaptureService.recording.value
        CaptureService.toggleRecording(context, KeymapServer.EN)
        if (!wasRecording) assertTrue("recording didn't start (see FgoMapper/Record)", waitFor(5_000) { CaptureService.recording.value })
    }

    private fun names() = savedRecordings(context).map { it.name }.toSet()

    private fun checkNewFile(before: Set<String>, minMs: Long) {
        // The list updates once the file is published, just after the state flips.
        var saved: SavedRecording? = null
        waitFor(5_000) { savedRecordings(context).firstOrNull { it.name !in before }.also { saved = it } != null }
        val file = checkNotNull(saved) { "no new file in Movies/FGO Mapper" }
        val meta = MediaMetadataRetriever()
        try {
            assertTrue(file.name, Regex("""FGO_EN_\d{8}_\d{6}\.mp4""").matches(file.name))
            meta.setDataSource(context, file.uri)
            val duration = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            val video = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            val audio = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
            Timber.tag("FgoMapper/RecordTest").i("%s duration=%dms video=%s audio=%s (audio expected=%s)", file.name, duration, video, audio, audioOn)
            assertTrue("duration $duration ms < $minMs", duration >= minMs)
            assertEquals("yes", video)
            if (audioOn) assertEquals("yes", audio)
        } finally {
            meta.release()
            context.contentResolver.delete(file.uri, null, null)
        }
    }

    private fun waitFor(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (condition()) return true
            SystemClock.sleep(100)
        }
        return condition()
    }
}
