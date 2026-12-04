package io.github.fgomapper.overlay

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fgomapper.capture.CaptureService
import io.github.fgomapper.mapper.KeyChord
import io.github.fgomapper.mapper.Keycaps
import io.github.fgomapper.mapper.Screen
import io.github.fgomapper.settings.LabelSize
import io.github.fgomapper.settings.MapperPrefs
import io.github.fgomapper.ui.theme.FgoMapperTheme
import io.github.lib_automata.Region
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** The app theme, with text capped at 1.3× so keycaps don't cover the game (ui-design §5). */
@Composable
fun OverlayTheme(content: @Composable () -> Unit) = FgoMapperTheme {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f)),
        content = content,
    )
}

/** ui-design §4.1. State priority: paused, then detection off, then labels shown, then ready. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Bubble(
    state: OverlayState,
    mapperPrefs: MapperPrefs,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val detection by CaptureService.running
    val recording by CaptureService.recording
    val labels by state.labelsVisible.collectAsState()
    val paused by state.paused.collectAsState()
    val sizeDp by mapperPrefs.bubbleSizeDp.collectAsState()
    val idleAlpha by mapperPrefs.bubbleOpacity.collectAsState()
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val cookie = !paused && detection && labels

    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val progress by animateFloatAsState(if (cookie) 1f else 0f, motion.defaultSpatialSpec())
    val container by animateColorAsState(
        when {
            paused -> colors.surfaceVariant.copy(alpha = 0.4f)
            !detection -> colors.surfaceContainerHigh
            labels -> colors.primary
            else -> colors.primaryContainer
        },
        motion.defaultEffectsSpec(),
    )
    val content by animateColorAsState(
        when {
            paused -> colors.onSurfaceVariant
            !detection -> colors.onSurface
            labels -> colors.onPrimary
            else -> colors.onPrimaryContainer
        },
        motion.defaultEffectsSpec(),
    )
    var pressed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val shape = MorphShape(morph, progress)
    val description = stringResource(R.string.mapper_overlay_bubble)

    // Recording: a 10 dp error dot, pulsing (ui-design §4.1). Only animates while recording, and
    // is read in the draw phase only.
    val pulse = if (recording) {
        rememberInfiniteTransition(label = "recording").animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(tween(PULSE_MS), RepeatMode.Reverse),
            label = "recording",
        )
    } else {
        null
    }

    Box(
        Modifier
            .defaultMinSize(48.dp, 48.dp)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { onTap() },
                    onLongPress = { onLongPress() },
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = {
                        dragging = false
                        onDragEnd()
                    },
                    onDragCancel = {
                        dragging = false
                        onDragEnd()
                    },
                ) { change, amount ->
                    change.consume()
                    onDrag(amount.x, amount.y)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(sizeDp.dp)
                // Before the alpha and the clip: the dot sits on the shape's corner at full strength.
                .drawWithContent {
                    drawContent()
                    if (pulse != null) {
                        val r = 5.dp.toPx()
                        drawCircle(colors.error, r, Offset(size.width - r, r), alpha = pulse.value)
                    }
                }
                .graphicsLayer { alpha = if (pressed || dragging) 1f else idleAlpha }
                .clip(shape)
                .background(container, shape)
                .then(if (!paused && !detection) Modifier.border(1.dp, colors.outline, shape) else Modifier)
                .semantics {
                    contentDescription = description
                    role = Role.Button
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                when {
                    paused -> Icons.Filled.Pause
                    cookie -> Icons.Filled.Keyboard
                    else -> Icons.Outlined.Keyboard
                },
                contentDescription = null,
                tint = content,
                // Detection off: the keyboard, struck through.
                modifier = if (!paused && !detection) {
                    Modifier.drawWithContent {
                        drawContent()
                        drawLine(content, Offset.Zero, Offset(size.width, size.height), 2.dp.toPx())
                    }
                } else {
                    Modifier
                },
            )
        }
    }
}

private const val PULSE_MS = 700

/** A [Morph] at [progress], scaled from MaterialShapes' unit square to the component. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = morph.toPath(progress)
        path.transform(Matrix().apply { scale(size.width, size.height) })
        return Outline.Generic(path)
    }
}

/** ui-design §4.3. */
@Composable
fun BubbleToolbar(
    state: OverlayState,
    onServerChange: (GameServer?) -> Unit,
    onTogglePause: () -> Unit,
    onEdit: () -> Unit,
    onRecord: () -> Unit,
    onDetection: () -> Unit,
    onClose: () -> Unit,
) {
    val labels by state.labelsVisible.collectAsState()
    val paused by state.paused.collectAsState()
    val server by state.server.collectAsState()
    val detection by CaptureService.running
    val recording by CaptureService.recording

    HorizontalFloatingToolbar(expanded = true, colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()) {
        // shortcut: no tooltips (contentDescription only), since a tooltip is a Popup window off an
        // accessibility overlay and that's untested; add them in S8 polish if they behave there.
        IconToggleButton(checked = labels, onCheckedChange = { state.labelsVisible.value = it }) {
            Icon(Icons.Filled.Keyboard, stringResource(R.string.mapper_overlay_labels))
        }
        IconButton(onClick = onEdit) {
            Icon(Icons.Filled.Edit, stringResource(R.string.mapper_overlay_edit))
        }
        // With capture off this asks consent first, then records.
        ToggleButton(checked = recording, onCheckedChange = { onRecord() }) {
            Icon(Icons.Filled.FiberManualRecord, stringResource(R.string.mapper_overlay_record))
        }
        IconToggleButton(checked = paused, onCheckedChange = { onTogglePause() }) {
            Icon(Icons.Filled.Pause, stringResource(R.string.mapper_overlay_pause))
        }
        // Auto → EN → JP → Auto.
        val serverDescription = stringResource(R.string.mapper_overlay_server)
        TextButton(
            onClick = {
                onServerChange(
                    when (server) {
                        null -> GameServer.En.Original
                        is GameServer.En -> GameServer.Jp.Original
                        is GameServer.Jp -> null
                    },
                )
            },
            modifier = Modifier.semantics { contentDescription = serverDescription },
        ) {
            Text(
                when (server) {
                    null -> stringResource(R.string.mapper_overlay_server_auto)
                    is GameServer.En -> "EN"
                    is GameServer.Jp -> "JP"
                },
            )
        }
        IconToggleButton(checked = detection, onCheckedChange = { onDetection() }) {
            Icon(Icons.Filled.PowerSettingsNew, stringResource(R.string.mapper_overlay_detection))
        }
        IconButton(onClick = onClose) {
            Icon(Icons.Filled.Close, stringResource(R.string.mapper_overlay_close))
        }
    }
}

/** ui-design §4.2: full-screen, untouchable; keycaps on their buttons plus the screen-name pill. */
@Composable
fun LabelLayer(state: OverlayState, mapperPrefs: MapperPrefs) {
    val live by state.labelsLive.collectAsState(false)
    val labels by state.labels.collectAsState()
    val labelSize by mapperPrefs.labelSize.collectAsState()
    val showPill by mapperPrefs.showScreenPill.collectAsState()
    val highlights by state.debugHighlights.collectAsState()
    val debugOn by mapperPrefs.debugHighlights.collectAsState()
    val fgo by state.fgoForeground.collectAsState()
    val paused by state.paused.collectAsState()
    val editing by state.editing.collectAsState()
    val motion = MaterialTheme.motionScheme
    // Keycap points are screen px; the window may not start at the screen's corner.
    var origin by remember { mutableStateOf(Offset.Zero) }

    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionOnScreen() }) {
        AnimatedVisibility(
            live,
            enter = fadeIn(motion.fastEffectsSpec()) + scaleIn(motion.fastEffectsSpec(), initialScale = 0.9f),
            exit = fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastEffectsSpec(), targetScale = 0.9f),
        ) {
            Crossfade(labels, animationSpec = motion.defaultEffectsSpec(), label = "labels") { shown ->
                Box(Modifier.fillMaxSize()) {
                    KeycapLayer(shown.keycaps, origin, state.acted, labelSize)
                    if (showPill) ScreenPill(shown.screen, Modifier.align(Alignment.TopCenter).padding(top = 8.dp))
                }
            }
        }
        if (debugOn && fgo && !editing && highlights.isNotEmpty()) {
            DebugHighlightCanvas(highlights, origin)
        }
        // The keyboard cursor shows whether or not the labels do.
        val cursor by state.cursor.collectAsState()
        cursor?.takeIf { fgo && !paused && !editing }?.let { CursorRing(Offset(it.x - origin.x, it.y - origin.y)) }
    }
}

@Composable
private fun DebugHighlightCanvas(highlights: List<DebugHighlight>, origin: Offset) {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxSize()) {
        val stroke = 2.dp.toPx()
        highlights.forEach { box ->
            val tint = if (box.success) colors.tertiary else colors.error
            // Draw the border just outside the sampled box so it doesn't alter the next frame's match.
            drawRect(
                color = tint,
                topLeft = Offset(box.region.x - origin.x - stroke, box.region.y - origin.y - stroke),
                size = Size(box.region.width + stroke * 2f, box.region.height + stroke * 2f),
                style = Stroke(stroke),
            )
        }
    }
}

/** The keyboard cursor: a ring with a dot where Enter taps, outlined so it shows on light and dark art. */
@Composable
private fun CursorRing(at: Offset) {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxSize()) {
        val radius = 18.dp.toPx()
        drawCircle(colors.surface, radius, at, style = Stroke(6.dp.toPx()))
        drawCircle(colors.primary, radius, at, style = Stroke(3.dp.toPx()))
        drawCircle(colors.surface, 5.dp.toPx(), at)
        drawCircle(colors.primary, 3.dp.toPx(), at)
    }
}

@Composable
private fun KeycapLayer(keycaps: List<ShownKeycap>, origin: Offset, acted: Flow<KeyChord>, labelSize: LabelSize) {
    val colors = MaterialTheme.colorScheme
    val points = keycaps.map { cap -> cap.points.map { Offset(it.x - origin.x, it.y - origin.y) } }

    // Swipes: a dashed arrow from start to end, under the keycaps.
    Canvas(Modifier.fillMaxSize()) {
        val stroke = 2.dp.toPx()
        val dash = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
        val head = 12.dp.toPx()
        keycaps.forEachIndexed { i, cap ->
            if (!cap.swipe) return@forEachIndexed
            val (from, to) = points[i]
            drawLine(colors.primary, from, to, stroke, pathEffect = dash)
            val angle = atan2(to.y - from.y, to.x - from.x)
            for (side in listOf(-0.5f, 0.5f)) {
                val a = angle + Math.PI.toFloat() + side
                drawLine(colors.primary, to, Offset(to.x + head * cos(a), to.y + head * sin(a)), stroke)
            }
        }
    }

    // Later taps of a sequence: numbered dots.
    val dots = keycaps.indices.filter { !keycaps[it].swipe }.flatMap { i -> points[i].drop(1).withIndex().map { it.index + 1 to it.value } }
    Layout(content = { dots.forEach { (n, _) -> TapDot(n) } }) { measurables, constraints ->
        val placeables = measurables.map { it.measure(Constraints()) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables.forEachIndexed { i, p ->
                val at = dots[i].second
                p.place(at.x.roundToInt() - p.width / 2, at.y.roundToInt() - p.height / 2)
            }
        }
    }

    Layout(content = { keycaps.forEach { KeycapChip(it, acted, labelSize) } }) { measurables, constraints ->
        val placeables = measurables.map { it.measure(Constraints()) }
        val boxes = Keycaps.nudge(
            placeables.mapIndexed { i, p ->
                val at = points[i][0]
                Region(at.x.roundToInt() - p.width / 2, at.y.roundToInt() - p.height / 2, p.width, p.height)
            },
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables.forEachIndexed { i, p -> p.place(boxes[i].x, boxes[i].y) }
        }
    }
}

@Composable
private fun KeycapChip(keycap: ShownKeycap, acted: Flow<KeyChord>, labelSize: LabelSize) {
    val scale = remember { Animatable(1f) }
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    // ui-design §4.5: the key that just acted pulses.
    LaunchedEffect(keycap.chord) {
        acted.filter { it == keycap.chord }.collect {
            scale.animateTo(1.15f, spec)
            scale.animateTo(1f, spec)
        }
    }
    val description = stringResource(R.string.mapper_overlay_key, keycap.text)
    KeycapBox(
        keycap.text,
        Modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .semantics { contentDescription = description },
        labelSize = labelSize,
    )
}

/** ui-design §4.2 keycap; also the leading chip in the app's binding list. [edit]: the §4.4 edit-mode colours. */
@Composable
internal fun KeycapBox(
    text: String,
    modifier: Modifier = Modifier,
    edit: Boolean = false,
    labelSize: LabelSize = LabelSize.M,
    content: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    val minSize = when (labelSize) {
        LabelSize.S -> 24.dp
        LabelSize.M -> 28.dp
        LabelSize.L -> 34.dp
    }
    val hPad = when (labelSize) {
        LabelSize.S -> 4.dp
        LabelSize.M -> 6.dp
        LabelSize.L -> 8.dp
    }
    val vPad = when (labelSize) {
        LabelSize.S -> 2.dp
        LabelSize.M -> 4.dp
        LabelSize.L -> 6.dp
    }
    val textStyle = when (labelSize) {
        LabelSize.S -> MaterialTheme.typography.labelMedium
        LabelSize.M -> MaterialTheme.typography.labelLarge
        LabelSize.L -> MaterialTheme.typography.titleSmall
    }
    Row(
        modifier
            .defaultMinSize(minSize, minSize)
            .background(if (edit) colors.primaryContainer else colors.surfaceContainerHighest.copy(alpha = 0.85f), shape)
            .border(1.dp, colors.outline, shape)
            .padding(horizontal = hPad, vertical = vPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text,
            style = textStyle,
            fontWeight = FontWeight.Bold,
            color = if (edit) colors.onPrimaryContainer else colors.onSurface,
        )
        content()
    }
}

@Composable
private fun TapDot(n: Int) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(20.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Text("$n", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun ScreenPill(screen: Screen, modifier: Modifier) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier,
    ) {
        Text(
            stringResource(screenName(screen)),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

@StringRes
internal fun screenName(screen: Screen) = when (screen) {
    Screen.GLOBAL -> R.string.mapper_screen_global
    Screen.BATTLE -> R.string.mapper_screen_battle
    Screen.CARDS -> R.string.mapper_screen_cards
    Screen.SERVANT_TARGET -> R.string.mapper_screen_servant_target
    Screen.SKILL_CONFIRM -> R.string.mapper_screen_skill_confirm
    Screen.STORY -> R.string.mapper_screen_story
    Screen.RESULT -> R.string.mapper_screen_result
    Screen.SUPPORT -> R.string.mapper_screen_support
    Screen.PARTY -> R.string.mapper_screen_party
    Screen.QUEST_MENU -> R.string.mapper_screen_quest_menu
    Screen.MENU_BAR -> R.string.mapper_screen_menu_bar
    Screen.MENU_LIST -> R.string.mapper_screen_menu_list
    Screen.SUPPORT_SETUP -> R.string.mapper_screen_support_setup
    Screen.GAME_OPTIONS -> R.string.mapper_screen_game_options
    Screen.OTHER -> R.string.mapper_screen_other
}
