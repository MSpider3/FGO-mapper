package io.github.fgomapper.capture

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.scripts.FgoGameAreaManager
import io.github.fate_grand_automata.util.makeLandscape
import io.github.fgomapper.input.ForegroundTracker
import io.github.fgomapper.keymap.KeymapServer
import io.github.fgomapper.record.Recording
import io.github.fgomapper.settings.MapperPrefs
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.lib_automata.Location
import io.github.lib_automata.RealScale
import io.github.lib_automata.Size
import timber.log.Timber
import java.util.concurrent.Executors

/**
 * Owns the one MediaProjection and its one VirtualDisplay (ADR-004, capture doc §4). Started by
 * [CaptureConsentActivity] with a fresh consent result; the result is used once and dropped.
 */
class CaptureService : Service() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun mapperPrefs(): MapperPrefs
    }

    companion object {
        private const val TAG = "FgoMapper/Capture"
        private const val RECORD_TAG = "FgoMapper/Record"
        private const val EXTRA_CONSENT = "consent"
        private const val ACTION_STOP = "io.github.fgomapper.capture.STOP"
        private const val ACTION_RECORD = "io.github.fgomapper.capture.RECORD"

        /** A KeymapServer key or ""; present = record once capture runs. */
        const val EXTRA_RECORD = "record"
        private const val CHANNEL = "capture"
        private const val NOTIFICATION_ID = 10

        private val mRunning = mutableStateOf(false)
        val running: State<Boolean> = mRunning

        private val mRecording = mutableStateOf(false)
        val recording: State<Boolean> = mRecording

        /** Detection frames while capture runs, else null. Read by the mapper worker. */
        @Volatile
        var frames: CaptureFrames? = null
            private set

        /** [record]: a KeymapServer key or "", to start recording once capture runs. */
        fun start(context: Context, consent: Intent, record: String? = null) = ContextCompat.startForegroundService(
            context, Intent(context, CaptureService::class.java).putExtra(EXTRA_CONSENT, consent).putExtra(EXTRA_RECORD, record),
        )

        fun stop(context: Context) = context.stopService(Intent(context, CaptureService::class.java))

        /** Stop if running, else ask consent (a new session needs a new consent on 14+). */
        fun toggle(context: Context) {
            if (running.value) stop(context) else context.startActivity(consentIntent(context))
        }

        /**
         * F9, the toolbar and the app: stop the recording, or start one. With capture off it asks
         * consent first, then records on the one new projection (never a second display).
         * [server] names the file; null = the FGO server last in front.
         */
        fun toggleRecording(context: Context, server: KeymapServer?) {
            if (running.value) {
                // The service is in the foreground, so a start from the background is allowed.
                context.startService(Intent(context, CaptureService::class.java).setAction(ACTION_RECORD).putExtra(EXTRA_RECORD, server?.key))
            } else {
                context.startActivity(consentIntent(context).putExtra(EXTRA_RECORD, server?.key.orEmpty()))
            }
        }

        private fun consentIntent(context: Context) =
            Intent(context, CaptureConsentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var fanout: GlFanout? = null
    private var source: Size? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    // Recording start and stop block (codec setup, drain); off the main thread, one at a time.
    private val recorder = Executors.newSingleThreadExecutor { Thread(it, "Recorder") }

    /** [recorder] thread only. */
    private var recording: Recording? = null

    private val callback = object : MediaProjection.Callback() {
        override fun onStop() {
            Timber.tag(TAG).i("projection stopped")
            stopSelf()
        }

        override fun onCapturedContentResize(width: Int, height: Int) {
            val metrics = metrics()
            Timber.tag(TAG).i("content resized to %dx%d", width, height)
            try {
                display?.resize(width, height, metrics.densityDpi)
                fanout?.resize(Size(width, height), detectionSize(Size(width, height)))
                source = Size(width, height)
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "resize failed, stopping capture")
                stopSelf()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_RECORD) {
            // Capture stopped just before: this start made a new, empty instance.
            if (projection == null) stopSelf() else toggleRecording(intent.getStringExtra(EXTRA_RECORD))
            return START_NOT_STICKY
        }
        if (projection != null) return START_NOT_STICKY
        val consent = intent?.let { IntentCompat.getParcelableExtra(it, EXTRA_CONSENT, Intent::class.java) }
        try {
            if (consent == null) error("started without a consent result")
            // 14+: the mediaProjection FGS type must be active before getMediaProjection().
            goForeground()
            startCapture(consent)
            intent.getStringExtra(EXTRA_RECORD)?.let { toggleRecording(it) }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "capture failed to start")
            stopSelf()
        }
        // Never restart on our own: the consent can't be reused (capture doc §4.1).
        return START_NOT_STICKY
    }

    private fun startCapture(consent: Intent) {
        val manager = getSystemService(MediaProjectionManager::class.java)
        val projection = checkNotNull(manager.getMediaProjection(Activity.RESULT_OK, consent)) { "no projection" }
        this.projection = projection
        // 14+: the callback must be registered before createVirtualDisplay().
        projection.registerCallback(callback, mainHandler)

        val metrics = metrics()
        val source = Size(metrics.widthPixels, metrics.heightPixels)
        val fanout = GlFanout(source, detectionSize(source)) { e ->
            Timber.tag(TAG).e(e, "GL thread failed, stopping capture")
            mainHandler.post { stopSelf() }
        }.also { this.fanout = it }
        // The one and only display for this projection: resize it, never recreate it.
        display = projection.createVirtualDisplay(
            "FgoMapper", source.width, source.height, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, fanout.inputSurface, null, null,
        )
        frames = CaptureFrames(fanout)
        this.source = source
        mRunning.value = true
        Timber.tag(TAG).i("capture started %dx%d → detection %s", source.width, source.height, detectionSize(source))
    }

    /** Main thread. [serverKey]: a KeymapServer key; null or unknown = the FGO server last in front. */
    private fun toggleRecording(serverKey: String?) {
        val projection = projection ?: return
        val fanout = fanout ?: return
        val source = source ?: return
        val server = KeymapServer.entries.firstOrNull { it.key == serverKey } ?: KeymapServer.of(ForegroundTracker.lastServer)
        recorder.execute {
            if (recording != null) return@execute stopRecording()
            try {
                val settings = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java)
                    .mapperPrefs()
                    .recordingConfig()
                val started = Recording.start(this, projection, fanout, source, server, settings) { e ->
                    // Rejected once onDestroy shut the executor down; it stops the recording itself.
                    runCatching { recorder.execute { if (recording != null) stopRecording() } }
                    toast(getString(R.string.mapper_record_failed, e.message ?: e.javaClass.simpleName))
                }
                recording = started
                mainHandler.post { mRecording.value = true }
                started.noAudioReason?.let { toast(getString(R.string.mapper_record_no_audio, it)) }
            } catch (e: Exception) {
                Timber.tag(RECORD_TAG).e(e, "recording failed to start")
                toast(getString(R.string.mapper_record_failed, e.message ?: e.javaClass.simpleName))
            }
        }
    }

    /** [recorder] thread. */
    private fun stopRecording() {
        val current = recording ?: return
        recording = null
        try {
            val result = current.stop()
            toast(if (result.name != null) getString(R.string.mapper_record_saved, result.name) else getString(R.string.mapper_record_nothing))
        } catch (e: Exception) {
            Timber.tag(RECORD_TAG).e(e, "recording failed to finish")
            toast(getString(R.string.mapper_record_failed, e.message ?: e.javaClass.simpleName))
        } finally {
            mainHandler.post { mRecording.value = false }
        }
    }

    private fun toast(text: String) = mainHandler.post { Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show() }

    /**
     * FGA image space: the screen scaled so the game area is 720 high (or 1280 wide), the size
     * FGA's ScreenshotServiceHolder gave its ImageReader.
     */
    private fun detectionSize(screen: Size): Size {
        val scale = RealScale(FgoGameAreaManager(screen, offset = { Location() })).screenToImage ?: 1.0
        return screen * scale
    }

    // shortcut: landscape size taken at start like FGA; rotation only follows on 14+ via onCapturedContentResize.
    // Upgrade if a portrait-started capture ever shows up on a phone.
    @Suppress("DEPRECATION")
    private fun metrics() = DisplayMetrics().also {
        getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(it)
    }.makeLandscape()

    private fun goForeground() {
        val notifications = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.mapper_capture_channel), NotificationManager.IMPORTANCE_LOW),
            )
        }
        val stop = PendingIntent.getService(
            this, 0, Intent(this, CaptureService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setOngoing(true)
            .setGroup(CHANNEL)
            .setSmallIcon(R.mipmap.notification_icon)
            .setContentTitle(getString(R.string.mapper_capture_title))
            .addAction(R.drawable.ic_close, getString(R.string.notification_stop), stop)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        // Finish the file while the projection and GL still run (capture doc §3 Stop): after any
        // queued start. shortcut: blocks the main thread for the drain (≤ ~4 s worst case, usually
        // well under 1 s); make it async if it ever shows up as jank or an ANR.
        recorder.submit { stopRecording() }.get()
        recorder.shutdown()
        // Worker first, so no classification starts on a released pipeline.
        val frames = frames
        Companion.frames = null
        mRunning.value = false
        display?.release()
        projection?.run {
            unregisterCallback(callback)
            stop()
        }
        // Frames first: close() waits for an in-flight refresh, which reads the reader fanout frees.
        frames?.close()
        fanout?.close()
        // A resize callback already posted to mainHandler must find nothing to touch.
        display = null
        fanout = null
        projection = null
        Timber.tag(TAG).i("capture stopped")
        super.onDestroy()
    }
}
