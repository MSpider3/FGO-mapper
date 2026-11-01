package io.github.fgomapper.overlay

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fgomapper.mapper.Keycaps
import io.github.lib_automata.Location
import io.github.lib_automata.Region
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * ui-design §4.4: full-screen and touchable, so taps never reach the game while editing.
 * Keycaps sit where the label layer would put them; own ones drag and long-press to delete.
 */
@Composable
fun EditLayer(session: EditSession, onDone: () -> Unit, onCancel: () -> Unit) {
    // Keycap points are screen px; the window may not start at the screen's corner.
    var origin by remember { mutableStateOf(Offset.Zero) }
    fun local(at: Location) = Offset(at.x - origin.x, at.y - origin.y)

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionOnScreen() }
            .pointerInput(session) {
                detectTapGestures { tap ->
                    if (session.adding) session.place(Location((tap.x + origin.x).roundToInt(), (tap.y + origin.y).roundToInt()))
                }
            },
    ) {
        val caps = session.caps
        Layout(content = { caps.forEach { EditKeycap(session, it) } }) { measurables, constraints ->
            val placeables = measurables.map { it.measure(Constraints()) }
            val boxes = Keycaps.nudge(
                placeables.mapIndexed { i, p ->
                    val at = local(caps[i].points[0])
                    Region(at.x.roundToInt() - p.width / 2, at.y.roundToInt() - p.height / 2, p.width, p.height)
                },
            )
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeables.forEachIndexed { i, p -> p.place(boxes[i].x, boxes[i].y) }
            }
        }

        session.pending?.let { at ->
            Layout(content = { PendingKeycap() }) { measurables, constraints ->
                val p = measurables.single().measure(Constraints())
                val o = local(at)
                layout(constraints.maxWidth, constraints.maxHeight) {
                    p.place(o.x.roundToInt() - p.width / 2, o.y.roundToInt() - p.height / 2)
                }
            }
        }

        Column(
            Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Edits apply to this screen: the pill is always on in edit mode.
            ScreenPill(session.screen, Modifier)
            if (session.adding) Hint(stringResource(R.string.mapper_edit_tap_hint))
            session.deleted?.let { text ->
                LaunchedEffect(text) {
                    delay(UNDO_PILL_MS)
                    session.deleted = null
                }
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.inverseSurface) {
                    Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.mapper_edit_deleted, text), style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = session::undo) {
                            Text(stringResource(R.string.mapper_edit_undo), color = MaterialTheme.colorScheme.inversePrimary)
                        }
                    }
                }
            }
        }

        HorizontalFloatingToolbar(
            expanded = true,
            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
        ) {
            IconToggleButton(checked = session.adding || session.pending != null, onCheckedChange = {
                if (it) session.adding = true else session.cancelAdd()
            }) {
                Icon(Icons.Filled.Add, stringResource(R.string.mapper_edit_add))
            }
            IconButton(onClick = session::undo, enabled = session.canUndo) {
                Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.mapper_edit_undo))
            }
            IconButton(onClick = onDone) {
                Icon(Icons.Filled.Check, stringResource(R.string.mapper_edit_done))
            }
            IconButton(onClick = onCancel) {
                Icon(Icons.Filled.Close, stringResource(R.string.mapper_edit_cancel))
            }
        }
    }
}

@Composable
private fun EditKeycap(session: EditSession, cap: EditCap) {
    var drag by remember(cap) { mutableStateOf(Offset.Zero) }
    val description = stringResource(R.string.mapper_overlay_key, cap.text)
    val modifier = Modifier
        .semantics { contentDescription = description }
        .then(
            if (!cap.own) {
                Modifier.alpha(0.6f)
            } else {
                Modifier
                    // Drawn where it's dragged to; the binding changes on release.
                    .offset { IntOffset(drag.x.roundToInt(), drag.y.roundToInt()) }
                    .pointerInput(cap) { detectTapGestures(onLongPress = { session.delete(cap) }) }
                    .pointerInput(cap) {
                        if (!cap.movable) return@pointerInput
                        detectDragGestures(
                            onDragEnd = {
                                session.move(cap, drag.x.roundToInt(), drag.y.roundToInt())
                                drag = Offset.Zero
                            },
                            onDragCancel = { drag = Offset.Zero },
                        ) { change, amount ->
                            change.consume()
                            drag += amount
                        }
                    }
            },
        )
    KeycapBox(cap.text, modifier, edit = cap.own) {
        if (cap.movable) Icon(Icons.Filled.DragIndicator, contentDescription = null, modifier = Modifier.size(16.dp))
    }
}

/** "Press a key…" with a pulsing outline until the next key press assigns it. */
@Composable
private fun PendingKeycap() {
    val pulse by rememberInfiniteTransition(label = "pending").animateFloat(
        0.3f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "outline",
    )
    val colors = MaterialTheme.colorScheme
    KeycapBox(
        stringResource(R.string.mapper_keymaps_press_key),
        Modifier.border(2.dp, colors.primary.copy(alpha = pulse), RoundedCornerShape(8.dp)),
        edit = true,
    )
}

@Composable
private fun Hint(text: String) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
    }
}

private const val UNDO_PILL_MS = 4000L
