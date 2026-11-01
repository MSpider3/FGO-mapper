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
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.scripts.FgoGameAreaManager
import io.github.fate_grand_automata.util.makeLandscape
import io.github.lib_automata.Location
import io.github.lib_automata.RealScale
import io.github.lib_automata.Size
import timber.log.Timber

/**
 * Owns the one MediaProjection and its one VirtualDisplay (ADR-004, capture doc §4). Started by
 * [CaptureConsentActivity] with a fresh consent result; the result is used once and dropped.
 */
class CaptureService : Service() {
    companion object {
        private const val TAG = "FgoMapper/Capture"
        private const val EXTRA_CONSENT = "consent"
        private const val ACTION_STOP = "io.github.fgomapper.capture.STOP"
        private const val CHANNEL = "capture"
        private const val NOTIFICATION_ID = 10

        private val mRunning = mutableStateOf(false)
        val running: State<Boolean> = mRunning

        /** Detection frames while capture runs, else null. Read by the mapper worker. */
        @Volatile
        var frames: CaptureFrames? = null
            private set

        fun start(context: Context, consent: Intent) = ContextCompat.startForegroundService(
            context, Intent(context, CaptureService::class.java).putExtra(EXTRA_CONSENT, consent),
        )

        fun stop(context: Context) = context.stopService(Intent(context, CaptureService::class.java))

        /** Stop if running, else ask consent (a new session needs a new consent on 14+). */
        fun toggle(context: Context) {
            if (running.value) {
                stop(context)
            } else {
                context.startActivity(
                    Intent(context, CaptureConsentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var fanout: GlFanout? = null
    private val mainHandler = Handler(Looper.getMainLooper())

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
        if (projection != null) return START_NOT_STICKY
        val consent = intent?.let { IntentCompat.getParcelableExtra(it, EXTRA_CONSENT, Intent::class.java) }
        try {
            if (consent == null) error("started without a consent result")
            // 14+: the mediaProjection FGS type must be active before getMediaProjection().
            goForeground()
            startCapture(consent)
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
        mRunning.value = true
        Timber.tag(TAG).i("capture started %dx%d → detection %s", source.width, source.height, detectionSize(source))
    }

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
