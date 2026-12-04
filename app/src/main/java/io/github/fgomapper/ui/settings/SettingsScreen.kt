package io.github.fgomapper.ui.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import io.github.fate_grand_automata.BuildConfig
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.ui.Heading
import io.github.fgomapper.input.chordOf
import io.github.fgomapper.mapper.Action
import io.github.fgomapper.mapper.KeyChord
import io.github.fgomapper.mapper.Keycaps
import io.github.fgomapper.mapper.MapperCommand
import io.github.fgomapper.overlay.KeycapBox
import io.github.fgomapper.settings.LabelSize
import io.github.fgomapper.settings.MapperPrefs
import io.github.fgomapper.settings.RecordFps
import io.github.fgomapper.settings.RecordResolution
import io.github.fgomapper.ui.keymaps.ConnectedChoice
import io.github.fgomapper.ui.readableWidth
import kotlin.math.roundToInt

private const val SOURCE_URL = "https://github.com/MSpider3/FGO-mapper"
private const val FGA_URL = "https://github.com/Fate-Grand-Automata/FGA"
private const val APACHE_URL = "https://www.apache.org/licenses/LICENSE-2.0"

private enum class HotkeyItem(val command: MapperCommand, @StringRes val label: Int) {
    LABELS(MapperCommand.TOGGLE_LABELS, R.string.mapper_settings_hotkey_labels),
    RECORD(MapperCommand.TOGGLE_RECORD, R.string.mapper_settings_hotkey_record),
    PAUSE(MapperCommand.PAUSE, R.string.mapper_settings_hotkey_pause),
    DETECTION(MapperCommand.TOGGLE_DETECTION, R.string.mapper_settings_hotkey_detection),
}

private enum class ServerChoice(@StringRes val label: Int?, val text: String?, val value: GameServer?) {
    AUTO(R.string.mapper_settings_server_auto, null, null),
    EN(null, "EN", GameServer.En.Original),
    JP(null, "JP", GameServer.Jp.Original);

    companion object {
        fun of(server: GameServer?) = when (server) {
            is GameServer.En -> EN
            is GameServer.Jp -> JP
            null -> AUTO
        }
    }
}

/** ui-design §3.5: Overlay, Hotkeys, Detection, Recording, Server, and About. */
@Composable
fun SettingsScreen(
    vm: SettingsViewModel,
    openSetup: () -> Unit,
    openTiming: () -> Unit,
    openLicenses: () -> Unit,
) {
    val context = LocalContext.current
    val enKeymap by vm.enKeymap.collectAsState()
    val bubbleSizeDp by vm.prefs.bubbleSizeDp.collectAsState()
    val bubbleOpacity by vm.prefs.bubbleOpacity.collectAsState()
    val labelSize by vm.prefs.labelSize.collectAsState()
    val showScreenPill by vm.prefs.showScreenPill.collectAsState()
    val minSimilarityPct by vm.prefs.minSimilarityPct.collectAsState()
    val debugHighlights by vm.prefs.debugHighlights.collectAsState()
    val resolution by vm.prefs.recordResolution.collectAsState()
    val fps by vm.prefs.recordFps.collectAsState()
    val bitrateMbps by vm.prefs.recordBitrateMbps.collectAsState()
    val audioOn by vm.prefs.recordAudio.collectAsState()
    val serverOverride by vm.prefs.serverOverride.collectAsState()

    var capturing by remember { mutableStateOf<HotkeyItem?>(null) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.setRecordAudio(granted)
    }

    capturing?.let { item ->
        HotkeyCaptureDialog(
            title = stringResource(item.label),
            onCaptured = { chord ->
                vm.setHotkey(item.command, chord)
                capturing = null
            },
            onDismiss = { capturing = null },
        )
    }

    LazyColumn(
        Modifier.readableWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
    ) {
        item { Heading(stringResource(R.string.mapper_settings_title)) }
        item {
            Row(Icons.Default.Checklist, R.string.mapper_settings_setup, stringResource(R.string.mapper_settings_setup_summary), openSetup)
            Row(Icons.Default.Timer, R.string.mapper_settings_timing, stringResource(R.string.mapper_settings_timing_summary), openTiming)
        }

        item { SectionHeader(R.string.mapper_settings_overlay) }
        item {
            SliderItem(
                title = stringResource(R.string.mapper_settings_bubble_size),
                valueLabel = stringResource(R.string.mapper_settings_bubble_size_value, bubbleSizeDp),
                value = bubbleSizeDp.toFloat(),
                range = MapperPrefs.MIN_BUBBLE_SIZE_DP.toFloat()..MapperPrefs.MAX_BUBBLE_SIZE_DP.toFloat(),
                onValueChange = { vm.setBubbleSizeDp(it.roundToInt()) },
            )
            SliderItem(
                title = stringResource(R.string.mapper_settings_bubble_opacity),
                valueLabel = stringResource(R.string.mapper_settings_bubble_opacity_value, (bubbleOpacity * 100).roundToInt()),
                value = bubbleOpacity,
                range = MapperPrefs.MIN_BUBBLE_OPACITY..1f,
                onValueChange = { vm.setBubbleOpacity(it) },
            )
            ChoiceItem(
                title = stringResource(R.string.mapper_settings_label_size),
                options = LabelSize.entries,
                selected = labelSize,
                onSelect = vm::setLabelSize,
                label = { it.key },
            )
            SwitchItem(
                title = stringResource(R.string.mapper_settings_screen_pill),
                checked = showScreenPill,
                onCheckedChange = vm::setShowScreenPill,
            )
        }

        item { SectionHeader(R.string.mapper_settings_hotkeys) }
        item {
            HotkeyItem.entries.forEach { item ->
                val chord = vm.hotkey(enKeymap, item.command)
                val chipText = chord?.let { Keycaps.label(it, Action.Mapper(item.command)) }
                    ?: stringResource(R.string.mapper_settings_hotkey_unbound)
                ListItem(
                    headlineContent = { Text(stringResource(item.label)) },
                    supportingContent = chord?.let { { Text(it.toString()) } },
                    trailingContent = { KeycapBox(chipText) },
                    modifier = Modifier.clickable { capturing = item },
                )
            }
        }

        item { SectionHeader(R.string.mapper_settings_detection) }
        item {
            SliderItem(
                title = stringResource(R.string.mapper_settings_match_threshold),
                valueLabel = "%.2f".format(minSimilarityPct / 100f),
                value = minSimilarityPct.toFloat(),
                range = MapperPrefs.MIN_SIMILARITY_PCT.toFloat()..MapperPrefs.MAX_SIMILARITY_PCT.toFloat(),
                onValueChange = { vm.setMinSimilarityPct(it.roundToInt()) },
            )
            SwitchItem(
                title = stringResource(R.string.mapper_settings_debug_highlights),
                summary = stringResource(R.string.mapper_settings_debug_highlights_summary),
                checked = debugHighlights,
                onCheckedChange = vm::setDebugHighlights,
            )
        }

        item { SectionHeader(R.string.mapper_settings_recording) }
        item {
            ChoiceItem(
                title = stringResource(R.string.mapper_settings_resolution),
                options = RecordResolution.entries,
                selected = resolution,
                onSelect = vm::setRecordResolution,
                label = { if (it == RecordResolution.NATIVE) stringResource(R.string.mapper_settings_res_native) else it.key },
            )
            ChoiceItem(
                title = stringResource(R.string.mapper_settings_fps),
                options = RecordFps.entries,
                selected = fps,
                onSelect = vm::setRecordFps,
                label = { stringResource(R.string.mapper_settings_fps_value, it.fps) },
            )
            SliderItem(
                title = stringResource(R.string.mapper_settings_bitrate),
                valueLabel = stringResource(R.string.mapper_settings_bitrate_value, bitrateMbps),
                value = bitrateMbps.toFloat(),
                range = MapperPrefs.MIN_BITRATE_MBPS.toFloat()..MapperPrefs.MAX_BITRATE_MBPS.toFloat(),
                onValueChange = { vm.setRecordBitrateMbps(it.roundToInt()) },
            )
            SwitchItem(
                title = stringResource(R.string.mapper_settings_game_audio),
                summary = stringResource(R.string.mapper_settings_game_audio_summary),
                checked = audioOn,
                onCheckedChange = { enable ->
                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                    ) {
                        micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    } else {
                        vm.setRecordAudio(enable)
                    }
                },
            )
        }

        item { SectionHeader(R.string.mapper_settings_server) }
        item {
            ChoiceItem(
                title = stringResource(R.string.mapper_settings_server),
                summary = stringResource(R.string.mapper_settings_server_summary),
                options = ServerChoice.entries,
                selected = ServerChoice.of(serverOverride),
                onSelect = { vm.setServerOverride(it.value) },
                label = { choice -> choice.text ?: stringResource(choice.label!!) },
            )
        }

        item { SectionHeader(R.string.mapper_settings_about) }
        item {
            Row(Icons.Default.Info, R.string.mapper_settings_version, "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            Row(Icons.Default.Code, R.string.mapper_settings_source, SOURCE_URL, { open(context, SOURCE_URL) }, external = true)
            Row(Icons.Default.Code, R.string.mapper_settings_fga, FGA_URL, { open(context, FGA_URL) }, external = true)
            Row(Icons.Default.Gavel, R.string.mapper_settings_licenses, null, openLicenses)
            Text(
                stringResource(R.string.mapper_settings_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun SectionHeader(@StringRes title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun SliderItem(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    ListItem(
        headlineContent = { Text(title) },
        trailingContent = { Text(valueLabel, style = MaterialTheme.typography.labelLarge) },
        supportingContent = {
            Slider(value = value, onValueChange = onValueChange, valueRange = range)
        },
    )
}

@Composable
private fun <T> ChoiceItem(
    title: String,
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    summary: String? = null,
    label: @Composable (T) -> String,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                summary?.let { Text(it) }
                ConnectedChoice(options, selected, onSelect, Modifier.fillMaxWidth().padding(top = 4.dp), label = label)
            }
        },
    )
}

@Composable
private fun SwitchItem(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    summary: String? = null,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = onCheckedChange) },
        modifier = Modifier.clickable { onCheckedChange(!checked) },
    )
}

@Composable
private fun HotkeyCaptureDialog(
    title: String,
    onCaptured: (KeyChord) -> Unit,
    onDismiss: () -> Unit,
) {
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { requester.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.mapper_settings_hotkey_capture_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.mapper_settings_hotkey_capture_body, title))
                OutlinedCard(
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(requester)
                        .focusable()
                        .onPreviewKeyEvent { ev ->
                            val native = ev.nativeKeyEvent
                            if (native.action == KeyEvent.ACTION_DOWN && native.repeatCount == 0 && !KeyEvent.isModifierKey(native.keyCode)) {
                                onCaptured(chordOf(native))
                                true
                            } else {
                                false
                            }
                        },
                ) {
                    Box(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.mapper_settings_hotkey_waiting), color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
private fun Row(icon: ImageVector, @StringRes title: Int, summary: String?, onClick: (() -> Unit)? = null, external: Boolean = false) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(stringResource(title)) },
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = onClick?.let {
            { Icon(if (external) Icons.AutoMirrored.Filled.OpenInNew else Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) }
        },
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
}

/** Rule 7: FGA's MIT notice ships in the app, read from a copy of the repo's LICENSE. */
@Composable
fun LicensesScreen() {
    val context = LocalContext.current
    val resources = LocalResources.current
    val mit = remember { resources.openRawResource(R.raw.license).bufferedReader().use { it.readText() } }
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .readableWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Heading(stringResource(R.string.mapper_settings_licenses))
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.mapper_licenses_fga), style = MaterialTheme.typography.titleMedium)
                Text(mit, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.mapper_licenses_apache), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.mapper_licenses_apache_body), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { open(context, APACHE_URL) }) { Text(stringResource(R.string.mapper_licenses_apache_open)) }
            }
        }
    }
}

private fun open(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (e: ActivityNotFoundException) {
        // No browser (bare Waydroid image): nothing to open it with.
    }
}
