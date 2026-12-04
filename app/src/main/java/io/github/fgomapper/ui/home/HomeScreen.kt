package io.github.fgomapper.ui.home

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.accessibility.TapperService
import io.github.fate_grand_automata.ui.OnResume
import io.github.fgomapper.ui.readableWidth
import io.github.fgomapper.capture.CaptureService
import io.github.fgomapper.keymap.KeymapServer
import io.github.fgomapper.ui.keymaps.gameLaunchIntent
import io.github.fgomapper.ui.setup.setupRequired

/** ui-design §3.2: what is on, the one button that starts detection, and how to begin. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(openSetup: () -> Unit, openGuide: () -> Unit) {
    val context = LocalContext.current
    var resumes by remember { mutableIntStateOf(0) }
    OnResume {
        resumes++
        TapperService.refreshNotification()
    }
    val keys by TapperService.serviceStarted
    val mapperEnabled by TapperService.mapperEnabled
    val detection by CaptureService.running
    val recording by CaptureService.recording
    val missing = remember(resumes, keys) { setupRequired(context) }
    // Installed games only; re-read on resume in case one was installed meanwhile.
    val games = remember(resumes) { KeymapServer.entries.filter { gameLaunchIntent(context, it) != null } }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .readableWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (missing) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Default.Warning, contentDescription = null)
                    Text(stringResource(R.string.mapper_home_setup_missing), Modifier.weight(1f))
                    Button(onClick = openSetup) { Text(stringResource(R.string.mapper_home_setup_open)) }
                }
            }
        }

        Hero(keys, mapperEnabled, detection, recording, openSetup)

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ExtendedFloatingActionButton(
                onClick = {
                    if (keys && !mapperEnabled) TapperService.setMapperEnabled(true)
                    CaptureService.toggle(context)
                },
                icon = { Icon(if (detection) Icons.Default.Stop else Icons.Default.PlayArrow, contentDescription = null) },
                text = { Text(stringResource(if (detection) R.string.mapper_home_stop else R.string.mapper_home_start)) },
                expanded = true,
            )
            if (keys) {
                FilledTonalButton(onClick = { TapperService.setMapperEnabled(!mapperEnabled) }) {
                    Text(stringResource(if (mapperEnabled) R.string.mapper_home_turn_off else R.string.mapper_home_turn_on))
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.mapper_home_launch), style = MaterialTheme.typography.titleMedium)
            if (games.isEmpty()) {
                Text(stringResource(R.string.mapper_home_launch_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                    games.forEach { server ->
                        // Null only if it was uninstalled since the last resume.
                        FilledTonalButton(onClick = { gameLaunchIntent(context, server)?.let(context::startActivity) }) { Text(stringResource(R.string.mapper_home_game, server.name)) }
                    }
                }
            }
        }

        GettingStarted(openGuide)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Hero(keys: Boolean, mapperEnabled: Boolean, detection: Boolean, recording: Boolean, openSetup: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val active = keys && mapperEnabled
    ElevatedCard(
        colors = CardDefaults.elevatedCardColors(containerColor = colors.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Same shapes as the in-game bubble: round when idle, a flower once detection runs.
            AnimatedContent(active && detection, label = "hero") { on ->
                Box(
                    Modifier
                        .size(88.dp)
                        .background(
                            if (on) colors.primary else colors.surfaceContainerHighest,
                            (if (on) MaterialShapes.Cookie9Sided else MaterialShapes.Circle).toShape(),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (on) Icons.Default.Keyboard else Icons.Default.KeyboardHide,
                        contentDescription = null,
                        tint = if (on) colors.onPrimary else colors.onSurface,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.mapper_home_title), style = MaterialTheme.typography.headlineSmall)
                Status(
                    R.string.mapper_home_keys,
                    when {
                        !keys -> R.string.mapper_home_needs_setup
                        mapperEnabled -> R.string.mapper_home_on
                        else -> R.string.mapper_home_off
                    },
                    when {
                        !keys -> colors.error
                        mapperEnabled -> colors.primary
                        else -> colors.outline
                    },
                    onClick = openSetup.takeUnless { keys },
                )
                Status(R.string.mapper_home_detection, if (detection) R.string.mapper_home_on else R.string.mapper_home_off, if (detection) colors.primary else colors.outline)
                Status(R.string.mapper_home_recording, if (recording) R.string.mapper_home_on else R.string.mapper_home_off, if (recording) colors.error else colors.outline)
                Text(
                    stringResource(
                        when {
                            keys && !mapperEnabled -> R.string.mapper_home_turned_off_hint
                            detection -> R.string.mapper_home_ready_hint
                            else -> R.string.mapper_home_idle_hint
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

/** ui-design §3.2 status dot: primary on, outline off, error broken; a broken one opens setup. */
@Composable
private fun Status(@StringRes name: Int, @StringRes value: Int, dot: Color, onClick: (() -> Unit)? = null) {
    Row(
        (if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(shape = CircleShape, color = dot, modifier = Modifier.size(10.dp)) {}
        Text("${stringResource(name)}: ${stringResource(value)}", style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun GettingStarted(openGuide: () -> Unit) {
    val steps = listOf(R.string.mapper_home_start_1, R.string.mapper_home_start_2, R.string.mapper_home_start_3, R.string.mapper_home_start_4)
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.mapper_home_start_title), style = MaterialTheme.typography.titleMedium)
            steps.forEachIndexed { i, step ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(24.dp)) {
                        Box(contentAlignment = Alignment.Center) { Text("${i + 1}", style = MaterialTheme.typography.labelMedium) }
                    }
                    Text(stringResource(step), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
            }
            TextButton(onClick = openGuide) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                Text(stringResource(R.string.mapper_home_open_guide))
            }
        }
    }
}
