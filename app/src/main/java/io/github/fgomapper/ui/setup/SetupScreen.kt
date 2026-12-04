package io.github.fgomapper.ui.setup

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.accessibility.TapperService
import io.github.fate_grand_automata.ui.OnResume
import io.github.fgomapper.input.WaydroidMouse
import io.github.fgomapper.ui.readableWidth

const val WAYDROID_MOUSE_FIX = "waydroid prop set persist.waydroid.fake_touch \"com.aniplex.fategrandorder*\""

fun accessibilityOn() = TapperService.serviceStarted.value

fun notificationsOn(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled()

fun micOn(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

fun batteryUnrestricted(context: Context) =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

/** The steps Done waits for: keys can't work without them (ui-design §3.1). */
fun setupRequired(context: Context) = !accessibilityOn() || !notificationsOn(context)

fun isWaydroid() = WaydroidMouse.isWaydroid()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SetupScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    // System settings change behind our back; re-read them whenever we come back.
    var resumes by remember { mutableIntStateOf(0) }
    OnResume { resumes++ }
    val accessibility = accessibilityOn()
    val notifications = remember(resumes) { notificationsOn(context) }
    var mic by remember(resumes) { mutableStateOf(micOn(context)) }
    val battery = remember(resumes) { batteryUnrestricted(context) }

    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Denied twice, Android stops asking: send the user to the switch instead.
        if (!granted) context.startActivity(notificationSettings(context))
        resumes++
    }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { mic = it }

    val done = listOf(accessibility, notifications).count { it }
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .readableWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.mapper_setup_title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.mapper_setup_intro), style = MaterialTheme.typography.bodyLarge)
        LinearWavyProgressIndicator(progress = { done / 2f }, modifier = Modifier.fillMaxWidth())
        Text(
            stringResource(R.string.mapper_setup_progress, done, 2),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Step(1, R.string.mapper_setup_accessibility, R.string.mapper_setup_accessibility_body, accessibility) {
            Button(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                Text(stringResource(R.string.mapper_setup_accessibility_action))
            }
            Expandable(R.string.mapper_setup_restricted) {
                Text(stringResource(R.string.mapper_setup_restricted_body), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()),
                    )
                }) { Text(stringResource(R.string.mapper_setup_app_info)) }
            }
        }
        Step(2, R.string.mapper_setup_notifications, R.string.mapper_setup_notifications_body, notifications) {
            Button(onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    context.startActivity(notificationSettings(context))
                }
            }) { Text(stringResource(R.string.mapper_setup_notifications_action)) }
        }
        val waydroidMouse = remember(resumes) { WaydroidMouse.coversFgo() }
        var number = 3
        if (isWaydroid()) {
            Step(number++, R.string.mapper_setup_waydroid, R.string.mapper_setup_waydroid_body, done = waydroidMouse) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.small) {
                    Text(WAYDROID_MOUSE_FIX, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(8.dp))
                }
                OutlinedButton(onClick = { copy(context, WAYDROID_MOUSE_FIX) }) { Text(stringResource(R.string.mapper_setup_copy)) }
            }
        }
        Step(number++, R.string.mapper_setup_battery, R.string.mapper_setup_battery_body, battery) {
            OutlinedButton(onClick = {
                // The manifest holds REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, so this is a one-tap dialog.
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri()),
                )
            }) { Text(stringResource(R.string.mapper_setup_battery_action)) }
        }
        Step(number, R.string.mapper_setup_mic, R.string.mapper_setup_mic_body, mic) {
            OutlinedButton(onClick = { askMic.launch(Manifest.permission.RECORD_AUDIO) }) {
                Text(stringResource(R.string.mapper_setup_mic_action))
            }
        }

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Button(onClick = onDone, enabled = accessibility && notifications) { Text(stringResource(R.string.mapper_setup_done)) }
        }
    }
}

/** [done] null: a step the app can't check (the Waydroid command runs on the host). */
@Composable
private fun Step(
    number: Int,
    @StringRes title: Int,
    @StringRes body: Int,
    done: Boolean?,
    actions: @Composable () -> Unit,
) {
    val container by animateColorAsState(
        if (done == true) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
    ElevatedCard(colors = CardDefaults.elevatedCardColors(containerColor = container), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Surface(
                shape = CircleShape,
                color = if (done == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.size(32.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (done == true) {
                        Icon(Icons.Default.Check, contentDescription = stringResource(R.string.mapper_setup_step_done))
                    } else {
                        Text("$number", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
                if (done != true) actions()
            }
        }
    }
}

@Composable
private fun Expandable(@StringRes title: Int, content: @Composable () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.animateContentSize()) {
        FilledTonalButton(onClick = { open = !open }) {
            Text(stringResource(title))
            Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, contentDescription = null)
        }
        if (open) content()
    }
}

/** The app's notification switch; Android 7 has no such page, only App info. */
private fun notificationSettings(context: Context) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
} else {
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("command", text))
    Toast.makeText(context, R.string.mapper_setup_copied, Toast.LENGTH_SHORT).show()
}
