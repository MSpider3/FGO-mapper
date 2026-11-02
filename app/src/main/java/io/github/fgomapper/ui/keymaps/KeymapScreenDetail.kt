package io.github.fgomapper.ui.keymaps

import android.content.Context
import android.view.KeyEvent
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.ui.Heading
import io.github.fgomapper.input.chordOf
import io.github.fgomapper.keymap.KeymapServer
import io.github.fgomapper.mapper.Action
import io.github.fgomapper.mapper.Anchor
import io.github.fgomapper.mapper.KeyChord
import io.github.fgomapper.mapper.Keycaps
import io.github.fgomapper.mapper.Keymap
import io.github.fgomapper.mapper.KeymapCodec
import io.github.fgomapper.mapper.KeymapException
import io.github.fgomapper.mapper.MapperCommand
import io.github.fgomapper.mapper.Point
import io.github.fgomapper.mapper.RefResolver
import io.github.fgomapper.mapper.Screen
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fgomapper.overlay.KeycapBox
import io.github.fgomapper.overlay.OverlayState
import timber.log.Timber
import io.github.fgomapper.ui.readableWidth
import io.github.fgomapper.ui.theme.FgoMapperTheme

/** ui-design §3.3 screen detail: the screen's own bindings (global ones apply on top). */
@Composable
fun KeymapScreenDetail(vm: KeymapsViewModel, server: KeymapServer, screen: Screen, editInGame: () -> Unit) = FgoMapperTheme {
    val keymap by vm.keymap(server).collectAsState()
    val bindings = keymap.screens[screen].orEmpty()
    // null chord = a new binding.
    var sheet by remember { mutableStateOf<Pair<KeyChord?, Action?>?>(null) }
    val snackbar = remember { SnackbarHostState() }
    KeymapMessages(vm, snackbar)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { sheet = null to null },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.mapper_keymaps_add)) },
            )
        },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        LazyColumn(Modifier.padding(padding).readableWidth()) {
            item {
                Heading(
                    "${stringResource(screenTitle(screen))} · ${server.name}",
                    trailing = { OutlinedButton(onClick = editInGame) { Text(stringResource(R.string.mapper_keymaps_edit_in_game)) } },
                )
            }
            if (bindings.isEmpty()) {
                item { ListItem(headlineContent = { Text(stringResource(R.string.mapper_keymaps_empty)) }) }
            }
            items(bindings.entries.toList(), key = { it.key.toString() }) { (chord, action) ->
                var menu by remember { mutableStateOf(false) }
                ListItem(
                    leadingContent = { KeycapBox(Keycaps.label(chord, action)) },
                    headlineContent = { Text(actionText(action)) },
                    supportingContent = { Text(chord.toString()) },
                    trailingContent = {
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Filled.MoreVert, stringResource(R.string.mapper_keymaps_binding_menu))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.mapper_keymaps_edit)) }, onClick = {
                                    menu = false
                                    sheet = chord to action
                                })
                                DropdownMenuItem(text = { Text(stringResource(R.string.mapper_keymaps_delete)) }, onClick = {
                                    menu = false
                                    vm.delete(server, screen, chord)
                                })
                            }
                        }
                    },
                )
            }
        }
    }

    sheet?.let { (chord, action) ->
        BindingSheet(
            screen, chord, action,
            taken = bindings.keys,
            onSave = { newChord, newAction ->
                vm.save(server, screen, chord, newChord, newAction)
                sheet = null
            },
            onDismiss = { sheet = null },
        )
    }
}

/**
 * Launches FGO for [server]; the overlay opens edit mode on the screen detected once FGO is back
 * in front ([OverlayState.editRequested]).
 */
fun editInGame(context: Context, server: KeymapServer) {
    val launch = gameLaunchIntent(context, server)
    if (launch == null) {
        Toast.makeText(context, context.getString(R.string.mapper_keymaps_not_installed, server.name), Toast.LENGTH_SHORT).show()
        return
    }
    Timber.tag("FgoMapper/Edit").d("edit in game requested for %s", server.key)
    OverlayState.editRequested.value = true
    context.startActivity(launch)
}

/** The launch Intent of the installed FGO app for [server], or null. */
fun gameLaunchIntent(context: Context, server: KeymapServer) =
    GameServers.packageNames.filterValues { KeymapServer.of(it) == server }.keys
        .firstNotNullOfOrNull { context.packageManager.getLaunchIntentForPackage(it) }

@Composable
private fun actionText(action: Action): String = when (action) {
    is Action.Tap -> stringResource(R.string.mapper_action_tap, action.at.x, action.at.y) + anchorSuffix(action.anchor)
    is Action.Swipe -> stringResource(R.string.mapper_action_swipe, action.from.x, action.from.y, action.to.x, action.to.y) + anchorSuffix(action.anchor)
    is Action.Taps -> stringResource(R.string.mapper_action_sequence, action.steps.joinToString(" → ") { stepText(it) })
    is Action.Ref -> action.name
    is Action.Back -> stringResource(R.string.mapper_type_back)
    is Action.Mapper -> stringResource(R.string.mapper_action_mapper, action.command.key)
}

@Composable
private fun anchorSuffix(anchor: Anchor) = if (anchor == Anchor.LEFT) "" else " · ${stringResource(anchorName(anchor))}"

private fun stepText(step: Action) = when (step) {
    is Action.Tap -> "${step.at.x},${step.at.y}"
    is Action.Ref -> step.name
    else -> step.toString()
}

private fun anchorName(anchor: Anchor) = when (anchor) {
    Anchor.LEFT -> R.string.mapper_anchor_left
    Anchor.CENTER -> R.string.mapper_anchor_center
    Anchor.RIGHT -> R.string.mapper_anchor_right
}

private enum class Kind(@StringRes val label: Int) {
    TAP(R.string.mapper_type_tap),
    SWIPE(R.string.mapper_type_swipe),
    SEQUENCE(R.string.mapper_type_sequence),
    NAMED(R.string.mapper_type_named),
    BACK(R.string.mapper_type_back),
    MAPPER(R.string.mapper_type_mapper),
}

/** The sheet's fields; [build] turns them into an action or throws with a codec-style message. */
private class BindingForm(initial: Action?) {
    var kind by mutableStateOf(
        when (initial) {
            null, is Action.Tap -> Kind.TAP
            is Action.Swipe -> Kind.SWIPE
            is Action.Taps -> Kind.SEQUENCE
            is Action.Ref -> Kind.NAMED
            is Action.Back -> Kind.BACK
            is Action.Mapper -> Kind.MAPPER
        },
    )
    var anchor by mutableStateOf((initial as? Action.Tap)?.anchor ?: (initial as? Action.Swipe)?.anchor ?: Anchor.LEFT)

    /** x1, y1, x2, y2: a tap uses the first two. */
    val xy = mutableStateListOf(
        *when (initial) {
            is Action.Tap -> listOf(initial.at.x, initial.at.y, null, null)
            is Action.Swipe -> listOf(initial.from.x, initial.from.y, initial.to.x, initial.to.y)
            else -> listOf(null, null, null, null)
        }.map { it?.toString().orEmpty() }.toTypedArray(),
    )
    val steps = mutableStateListOf(*((initial as? Action.Taps)?.steps?.map(::stepText) ?: listOf("")).toTypedArray())
    var ref by mutableStateOf((initial as? Action.Ref)?.name ?: RefResolver.names.first())
    var command by mutableStateOf((initial as? Action.Mapper)?.command ?: MapperCommand.TOGGLE_LABELS)

    // Not editable here; kept so editing a binding doesn't drop its custom keycap text.
    private val label = initial?.label

    fun build(): Action = when (kind) {
        Kind.TAP -> Action.Tap(point(0), anchor, label)
        Kind.SWIPE -> Action.Swipe(point(0), point(2), anchor, label)
        Kind.SEQUENCE -> Action.Taps(steps.filter { it.isNotBlank() }.map(::step), label)
        Kind.NAMED -> Action.Ref(ref, label)
        Kind.BACK -> Action.Back(label)
        Kind.MAPPER -> Action.Mapper(command, label)
    }

    private fun point(i: Int): Point {
        val n = if (kind == Kind.TAP) "" else "${i / 2 + 1}"
        return Point(number(i, "x$n"), number(i + 1, "y$n"))
    }

    private fun number(i: Int, name: String) = xy[i].trim().toIntOrNull() ?: throw IllegalArgumentException("$name: expected an integer")

    // "x,y" is a left-anchored tap, anything else a ref name.
    // shortcut: steps take no anchor (an anchored step loses it when edited here); add one per step if needed.
    private fun step(text: String): Action {
        val m = Regex("""\s*(-?\d+)\s*,\s*(-?\d+)\s*""").matchEntire(text) ?: return Action.Ref(text.trim())
        return Action.Tap(Point(m.groupValues[1].toInt(), m.groupValues[2].toInt()))
    }
}

/** ui-design §3.3 binding sheet. The key field captures the next key press. */
@Composable
private fun BindingSheet(
    screen: Screen,
    initialChord: KeyChord?,
    initial: Action?,
    /** Keys already bound on [screen]; saving one of them replaces its binding. */
    taken: Set<KeyChord>,
    onSave: (KeyChord, Action) -> Unit,
    onDismiss: () -> Unit,
) {
    val form = remember { BindingForm(initial) }
    var chord by remember { mutableStateOf(initialChord) }
    var listening by remember { mutableStateOf(initialChord == null) }
    var error by remember { mutableStateOf<String?>(null) }
    val keyFocus = remember { FocusRequester() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
                // While listening every key is the binding's, including Esc (which would close the sheet).
                .onPreviewKeyEvent { e ->
                    if (!listening) return@onPreviewKeyEvent false
                    val native = e.nativeKeyEvent
                    if (native.action == KeyEvent.ACTION_DOWN && native.repeatCount == 0 && !KeyEvent.isModifierKey(native.keyCode)) {
                        chord = chordOf(native)
                        listening = false
                    }
                    true
                },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedCard(
                onClick = { listening = true },
                modifier = Modifier.fillMaxWidth().focusRequester(keyFocus).focusable(),
            ) {
                // Here, not above the sheet: the sheet composes in its own window, and a request
                // before the focus target is attached throws.
                LaunchedEffect(listening) { if (listening) keyFocus.requestFocus() }
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val current = chord
                    if (listening || current == null) {
                        Text(stringResource(R.string.mapper_keymaps_press_key), style = MaterialTheme.typography.bodyLarge)
                    } else {
                        KeycapBox(Keycaps.label(current, Action.Back()))
                        Text(current.toString(), style = MaterialTheme.typography.bodyLarge)
                        if (current != initialChord && current in taken) {
                            Text(
                                stringResource(R.string.mapper_keymaps_replaces),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            ConnectedChoice(Kind.entries, form.kind, { form.kind = it }) { stringResource(it.label) }

            when (form.kind) {
                Kind.TAP, Kind.SWIPE -> {
                    val names = if (form.kind == Kind.TAP) listOf("x", "y") else listOf("x1", "y1", "x2", "y2")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        names.forEachIndexed { i, name ->
                            OutlinedTextField(
                                form.xy[i], { form.xy[i] = it },
                                label = { Text(name) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    ConnectedChoice(Anchor.entries, form.anchor, { form.anchor = it }) { stringResource(anchorName(it)) }
                }
                Kind.SEQUENCE -> {
                    form.steps.forEachIndexed { i, step ->
                        OutlinedTextField(
                            step, { form.steps[i] = it },
                            label = { Text(stringResource(R.string.mapper_keymaps_step, i + 1)) },
                            supportingText = { Text(stringResource(R.string.mapper_keymaps_step_hint)) },
                            singleLine = true,
                            trailingIcon = {
                                if (form.steps.size > 1) {
                                    IconButton(onClick = { form.steps.removeAt(i) }) {
                                        Icon(Icons.Filled.Close, stringResource(R.string.mapper_keymaps_delete))
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    // ADR-007: at most 4 taps per key.
                    if (form.steps.size < 4) {
                        TextButton(onClick = { form.steps.add("") }) { Text(stringResource(R.string.mapper_keymaps_add_step)) }
                    }
                }
                Kind.NAMED -> Dropdown(RefResolver.names, form.ref, { form.ref = it }) { it }
                Kind.BACK -> Unit
                Kind.MAPPER -> Dropdown(MapperCommand.entries, form.command, { form.command = it }) { it.key }
            }

            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
                Button(
                    enabled = chord != null && !listening,
                    onClick = {
                        val key = chord ?: return@Button
                        error = try {
                            val action = form.build()
                            // Same rules as a keymap file (x range, 1-4 steps, ref names), with the path trimmed.
                            KeymapCodec.decode(KeymapCodec.encode(Keymap(mapOf(screen to mapOf(key to action)))))
                            onSave(key, action)
                            null
                        } catch (e: KeymapException) {
                            e.message?.removePrefix("screens.${screen.key}.$key")?.removePrefix(".")?.removePrefix(": ")
                        } catch (e: IllegalArgumentException) {
                            e.message
                        }
                    },
                ) { Text(stringResource(R.string.mapper_keymaps_save)) }
            }
        }
    }
}

@Composable
private fun <T> Dropdown(options: List<T>, selected: T, onSelect: (T) -> Unit, label: (T) -> String) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = label(selected),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, onClick = {
                    onSelect(option)
                    open = false
                })
            }
        }
    }
}
