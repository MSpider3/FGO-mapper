package io.github.fgomapper.ui.keymaps

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.ui.Heading
import io.github.fgomapper.keymap.KeymapServer
import io.github.fgomapper.mapper.Screen
import io.github.fgomapper.overlay.screenName
import io.github.fgomapper.ui.readableWidth
import io.github.fgomapper.ui.theme.FgoMapperTheme

/** ui-design §3.3: one row per screen of the EN or JP keymap, with export, import and reset. */
@Composable
fun KeymapsScreen(vm: KeymapsViewModel, openScreen: (KeymapServer, Screen) -> Unit) = FgoMapperTheme {
    var server by rememberSaveable { mutableStateOf(KeymapServer.EN) }
    val keymap by vm.keymap(server).collectAsState()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { vm.export(server, it) }
    }
    // Some pickers type .json as text or octet-stream; the codec decides what's valid.
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.import(server, it) }
    }
    var confirmReset by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    KeymapMessages(vm, snackbar)

    // MapperApp already pads for the system bars.
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, contentWindowInsets = WindowInsets(0)) { padding ->
        LazyColumn(Modifier.padding(padding).readableWidth()) {
            item {
                Heading(
                    stringResource(R.string.mapper_keymaps),
                    trailing = {
                        ExportSplitButton(
                            onExport = { export.launch("fgo-mapper-${server.key}.json") },
                            onImport = { import.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                            onReset = { confirmReset = true },
                        )
                    },
                )
            }
            item {
                ConnectedChoice(KeymapServer.entries, server, { server = it }, Modifier.padding(horizontal = 16.dp)) { it.name }
            }
            items(Screen.entries) { screen ->
                val count = keymap.screens[screen].orEmpty().size
                ListItem(
                    headlineContent = { Text(stringResource(screenTitle(screen))) },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(pluralStringResource(R.plurals.mapper_keymaps_keys, count, count))
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                        }
                    },
                    modifier = Modifier.clickable { openScreen(server, screen) },
                )
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.mapper_keymaps_reset_title, server.name)) },
            text = { Text(stringResource(R.string.mapper_keymaps_reset_message, server.name)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    vm.reset(server)
                }) { Text(stringResource(R.string.mapper_keymaps_reset)) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

/** `Export ▾`: the leading half exports, the trailing half opens Import and Reset. */
@Composable
private fun ExportSplitButton(onExport: () -> Unit, onImport: () -> Unit, onReset: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val more = stringResource(R.string.mapper_keymaps_more)
    Box {
        SplitButtonLayout(
            leadingButton = {
                SplitButtonDefaults.TonalLeadingButton(onClick = onExport) { Text(stringResource(R.string.mapper_keymaps_export)) }
            },
            trailingButton = {
                SplitButtonDefaults.TonalTrailingButton(
                    checked = open,
                    onCheckedChange = { open = it },
                    modifier = Modifier.semantics { contentDescription = more },
                ) {
                    val rotation by animateFloatAsState(if (open) 180f else 0f)
                    Icon(
                        Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(SplitButtonDefaults.TrailingIconSize).graphicsLayer { rotationZ = rotation },
                    )
                }
            },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.mapper_keymaps_import)) }, onClick = {
                open = false
                onImport()
            })
            DropdownMenuItem(text = { Text(stringResource(R.string.mapper_keymaps_reset)) }, onClick = {
                open = false
                onReset()
            })
        }
    }
}

/** A single-select connected button group (ui-design: `ButtonGroup`). */
@Composable
fun <T> ConnectedChoice(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (T) -> String,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { i, option ->
            ToggleButton(
                checked = option == selected,
                onCheckedChange = { onSelect(option) },
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
            ) { Text(label(option), maxLines = 1) }
        }
    }
}

/** The screen's name in the app; `global` is a keymap section here, not "Detection off" as in the pill. */
@StringRes
fun screenTitle(screen: Screen) = if (screen == Screen.GLOBAL) R.string.mapper_keymaps_global else screenName(screen)

/** Shows [KeymapsViewModel.messages] in [snackbar]; errors stay until dismissed. */
@Composable
fun KeymapMessages(vm: KeymapsViewModel, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    LaunchedEffect(vm) {
        vm.messages.collect { m ->
            val text = when (m) {
                is KeymapsMessage.Exported -> context.getString(R.string.mapper_keymaps_exported, m.server.name)
                is KeymapsMessage.Imported -> context.getString(R.string.mapper_keymaps_imported, m.server.name)
                is KeymapsMessage.Reset -> context.getString(R.string.mapper_keymaps_reset_done, m.server.name)
                is KeymapsMessage.Failed -> context.getString(R.string.mapper_keymaps_failed, m.error)
            }
            val error = m is KeymapsMessage.Failed
            snackbar.showSnackbar(
                text,
                actionLabel = if (error) context.getString(android.R.string.ok) else null,
                duration = if (error) SnackbarDuration.Indefinite else SnackbarDuration.Short,
            )
        }
    }
}
