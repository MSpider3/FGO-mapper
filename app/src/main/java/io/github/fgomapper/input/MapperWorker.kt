package io.github.fgomapper.input

import android.content.Context
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fgomapper.capture.CaptureService
import io.github.fgomapper.keymap.KeymapServer
import io.github.fgomapper.mapper.FreshFrameGate
import io.github.fgomapper.mapper.Anchor
import io.github.fgomapper.mapper.Point
import io.github.fgomapper.mapper.KeyChord
import io.github.fgomapper.mapper.Keycaps
import io.github.fgomapper.mapper.Keymap
import io.github.fgomapper.mapper.KeymapCodec
import io.github.fgomapper.mapper.MapperCommand
import io.github.fgomapper.mapper.Plan
import io.github.fgomapper.mapper.RefTarget
import io.github.fgomapper.mapper.Screen
import io.github.fgomapper.mapper.isSwipe
import io.github.fgomapper.overlay.EditCap
import io.github.fgomapper.overlay.EditStart
import io.github.fgomapper.overlay.Labels
import io.github.fgomapper.overlay.OverlayState
import io.github.fgomapper.overlay.ShownKeycap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * One consumed key press. [loggable] is the privacy verdict taken at key time. [cursorTap] is set
 * for Enter while the keyboard cursor is on: one tap there instead of the keymap's action.
 */
class KeyPress(
    val chord: KeyChord,
    val repeat: Boolean,
    val loggable: Boolean,
    val cursorTap: Point? = null,
    val submittedNanos: Long = System.nanoTime(),
)

/**
 * Single thread, FIFO, at most [QUEUE_DEPTH] waiting presses. Each action runs to gesture
 * completion before the next one starts. One press → one bounded action (ADR-007).
 * While labels show, the same thread also classifies every [LABEL_REFRESH_MS] to place keycaps;
 * that loop never acts.
 */
class MapperWorker(
    /** The live keymap, read once per press or label refresh. */
    private val keymap: () -> Keymap,
    private val gestures: GestureExecutor,
    private val detector: ScreenDetector,
    private val context: Context,
    private val server: () -> GameServer?,
    private val isPaused: () -> Boolean,
    private val overlay: OverlayState,
    /** The `mapper: edit` key; called on this thread. */
    private val onEdit: () -> Unit,
) {
    private val gate = FreshFrameGate()

    private val dispatcher = Executors.newSingleThreadExecutor { Thread(it, "MapperWorker") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val queue = Channel<KeyPress>(QUEUE_DEPTH)

    /** Presses queued or running. A swipe takes ~1 s, longer than the 400 ms repeat interval. */
    private val pending = AtomicInteger()

    init {
        scope.launch {
            for (press in queue) {
                try {
                    run(press)
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "action failed")
                } finally {
                    pending.decrementAndGet()
                }
            }
        }
        // Between presses on the same thread: ScreenDetector is single-threaded (ADR-005).
        scope.launch {
            overlay.labelsLive.collectLatest { live ->
                while (live) {
                    try {
                        refreshLabels()
                    } catch (e: Exception) {
                        Timber.tag(OVERLAY_TAG).e(e, "label refresh failed")
                    }
                    delay(LABEL_REFRESH_MS)
                }
            }
        }
    }

    /** Main thread; never blocks. */
    fun submit(press: KeyPress) {
        // A held key repeats only into an idle worker, so swipes never pile up and keep
        // scrolling after the key is released.
        if (press.repeat && pending.get() > 0) return
        pending.incrementAndGet()
        if (queue.trySend(press).isFailure) {
            pending.decrementAndGet()
            Timber.tag(TAG).w("queue full, dropped %s", if (press.loggable) press.chord else "a key")
        }
    }

    fun close() {
        queue.close()
        scope.cancel()
        // On the worker thread, after any press still running; shutdown still runs queued tasks.
        dispatcher.executor.execute { detector.close() }
        dispatcher.close()
    }

    private fun run(press: KeyPress) {
        press.cursorTap?.let { at ->
            if (press.loggable) Timber.tag(TAG).i("%s → cursor tap %d,%d", press.chord, at.x, at.y)
            return execute(Plan.Taps(listOf(at to Anchor.LEFT)))
        }
        val (screen, detection) = classify(waitFresh = true)
        val action = keymap().resolve(screen, press.chord) ?: return
        // Repeats only scroll (input-and-keymap §2).
        if (press.repeat && !action.isSwipe) return
        if (press.loggable) {
            Timber.tag(TAG).i("%s → %s screen=%s", press.chord, KeymapCodec.encodeAction(action), screen.key)
        }
        // Refs log their own failure in resolve(); a null plan with none logged is over the tap limit.
        val plan = Plan.of(action) { resolve(it, detection) }
            ?: return Timber.tag(TAG).w("nothing done: a ref didn't resolve, or over %d taps", Plan.MAX_TAPS)
        val beforeGesture = System.nanoTime()
        execute(plan)
        val afterGesture = System.nanoTime()
        if (press.loggable) {
            Timber.tag(LATENCY_TAG).d(
                "%s pre=%dms total=%dms",
                press.chord,
                (beforeGesture - press.submittedNanos) / 1_000_000,
                (afterGesture - press.submittedNanos) / 1_000_000,
            )
        }
        if (plan is Plan.Taps || plan is Plan.Swipe) overlay.acted.tryEmit(press.chord)
    }

    /** Detection off → `global`; a failed classification → `other` (architecture §9). */
    private fun classify(waitFresh: Boolean): Pair<Screen, ScreenDetector.Detection?> = try {
        val detection = detect(waitFresh)
        (detection?.screen ?: Screen.GLOBAL) to detection
    } catch (e: Exception) {
        // Includes capture stopping mid-press.
        Timber.tag("FgoMapper/Classify").e(e, "classification failed, screen=other")
        Screen.OTHER to null
    }

    /**
     * Keycaps for the current screen, placed by the same resolve and transform a press uses.
     * shortcut: re-resolves every tick (each `master.*` key re-runs its battle_menu match, ~7 small
     * matches on battle); cache per screen if the refresh shows up in the classify timings.
     */
    private fun refreshLabels() {
        val (screen, detection) = classify(waitFresh = false)
        val labels = Labels(screen, shown(keymap(), screen, detection).map { (cap, points) -> ShownKeycap(cap.chord, cap.text, points, cap.plan is Plan.Swipe) })
        if (labels == overlay.labels.value) return
        overlay.labels.value = labels
        // Device check: compare these px with a screenshot.
        Timber.tag(OVERLAY_TAG).d(
            "labels screen=%s keycaps=%d %s", screen.key, labels.keycaps.size,
            labels.keycaps.take(4).joinToString { "${it.text}@${it.points[0].x},${it.points[0].y}" },
        )
    }

    /**
     * Edit mode (ui-design §4.4): classify once and hand [keymap]'s keycaps for that screen to
     * [onReady], on this thread. Runs between presses like the label loop.
     */
    fun snapshotForEdit(server: KeymapServer, keymap: Keymap, onReady: (EditStart) -> Unit) {
        scope.launch {
            try {
                val (screen, detection) = classify(waitFresh = true)
                val section = keymap.screens[screen].orEmpty()
                val caps = shown(keymap, screen, detection).map { (cap, points) ->
                    EditCap(cap.chord, keymap.resolve(screen, cap.chord)!!, points, cap.plan is Plan.Swipe, cap.chord in section)
                }
                onReady(EditStart(server, screen, section, caps))
            } catch (e: Exception) {
                Timber.tag("FgoMapper/Edit").e(e, "can't open edit mode")
            }
        }
    }

    /** Each keycap with its screen px, placed by the same resolve and transform a press uses. */
    private fun shown(keymap: Keymap, screen: Screen, detection: ScreenDetector.Detection?) =
        Keycaps.of(keymap, screen) { ref -> runCatching { detection?.resolve(ref) }.getOrNull() }.map { cap ->
            cap to when (val plan = cap.plan) {
                is Plan.Taps -> plan.at.map { (at, anchor) -> gestures.toScreen(at, anchor) }
                is Plan.Swipe -> listOf(gestures.toScreen(plan.from, plan.anchor), gestures.toScreen(plan.to, plan.anchor))
                else -> error("Keycaps only holds taps and swipes")
            }
        }

    /** Null while detection is off (no capture, no frame yet, no FGO server): `global` only. */
    private fun detect(waitFresh: Boolean): ScreenDetector.Detection? {
        val frames = CaptureService.frames ?: return null
        val server = server() ?: return null
        // Stale-frame rule: don't read the pre-tap screen right after our own gesture. Labels
        // don't wait; the next tick corrects them.
        while (true) {
            frames.refresh()
            if (!waitFresh || gate.ready(frames.frameNanos, System.nanoTime())) break
            Thread.sleep(FRAME_POLL_MS)
        }
        return if (frames.frameId == 0L) null else detector.detect(frames, frames.frameId, server)
    }

    private fun execute(plan: Plan) {
        when (plan) {
            // FGA's click already waits clickWaitTime (300 ms) after each tap.
            is Plan.Taps -> gesture { plan.at.forEach { (at, anchor) -> gestures.tap(at, anchor) } }
            is Plan.Swipe -> gesture { gestures.swipe(plan.from, plan.to, plan.anchor) }
            Plan.Back -> gesture { gestures.back() }
            is Plan.Command -> when (plan.command) {
                // KeyRouterCore already toggled it on the main thread so the gate sees it at once.
                MapperCommand.PAUSE -> Timber.tag(TAG).i("paused=%s", isPaused())
                MapperCommand.TOGGLE_DETECTION -> CaptureService.toggle(context)
                MapperCommand.TOGGLE_LABELS -> overlay.labelsVisible.update { !it }
                MapperCommand.TOGGLE_RECORD -> CaptureService.toggleRecording(context, KeymapServer.of(server()))
                MapperCommand.EDIT -> onEdit()
                // KeyRouterCore flipped it on the main thread; KeyRouter shows or hides the pointer.
                MapperCommand.TOGGLE_CURSOR -> Timber.tag(TAG).i("cursor toggled")
            }
        }
    }

    private fun resolve(ref: String, detection: ScreenDetector.Detection?): RefTarget? {
        val target = try {
            detection?.resolve(ref)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "ref %s failed", ref)
            null
        }
        when {
            detection == null -> Timber.tag(TAG).w("ref %s needs a detected screen (capture off, or classification failed)", ref)
            target == null -> Timber.tag(TAG).w("ref %s not resolved (no battle_menu match, or unknown ref)", ref)
        }
        return target
    }

    /** Runs a gesture, then starts the stale-frame window: the screen animates after a tap. */
    private fun gesture(block: () -> Unit) {
        block()
        gate.gestureEnded(System.nanoTime())
    }

    private companion object {
        const val TAG = "FgoMapper/Key"
        const val LATENCY_TAG = "FgoMapper/Latency"
        const val OVERLAY_TAG = "FgoMapper/Overlay"
        const val QUEUE_DEPTH = 4
        const val FRAME_POLL_MS = 20L
        const val LABEL_REFRESH_MS = 330L
    }
}
