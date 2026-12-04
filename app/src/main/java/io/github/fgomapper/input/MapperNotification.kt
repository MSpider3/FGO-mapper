package io.github.fgomapper.input

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.ui.main.MainActivity

/**
 * Persistent notification owned by the active [KeyRouter] so the user can turn off the floating
 * overlay and key mapping from the notification panel (removing the roaming bubble) and turn it
 * back on in one tap.
 */
class MapperNotification(
    private val context: Context,
    private val onSetEnabled: (Boolean) -> Unit,
) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action != ACTION_SET_ENABLED) return
            onSetEnabled(intent.getBooleanExtra(EXTRA_ENABLED, true))
        }
    }

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.mapper_notif_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    enableVibration(false)
                },
            )
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(ACTION_SET_ENABLED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    fun show(enabled: Boolean) {
        val title = context.getString(if (enabled) R.string.mapper_notif_on_title else R.string.mapper_notif_off_title)
        val text = context.getString(if (enabled) R.string.mapper_notif_on_text else R.string.mapper_notif_off_text)
        val actionLabel = context.getString(if (enabled) R.string.mapper_notif_turn_off else R.string.mapper_notif_turn_on)
        val actionIcon = if (enabled) R.drawable.ic_stop else R.drawable.ic_play

        val toggleIntent = Intent(ACTION_SET_ENABLED)
            .setPackage(context.packageName)
            .putExtra(EXTRA_ENABLED, !enabled)
        val togglePending = PendingIntent.getBroadcast(
            context,
            if (enabled) 1 else 2,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setGroup(CHANNEL)
            .setSmallIcon(R.mipmap.notification_icon)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp)
            .addAction(actionIcon, actionLabel, togglePending)
            .build()

        manager.notify(NOTIFICATION_ID, notification)
    }

    fun close() {
        runCatching { context.unregisterReceiver(receiver) }
        manager.cancel(NOTIFICATION_ID)
    }

    private companion object {
        const val CHANNEL = "mapper_toggle"
        const val NOTIFICATION_ID = 11
        const val ACTION_SET_ENABLED = "io.github.fgomapper.action.SET_MAPPER_ENABLED"
        const val EXTRA_ENABLED = "enabled"
    }
}
