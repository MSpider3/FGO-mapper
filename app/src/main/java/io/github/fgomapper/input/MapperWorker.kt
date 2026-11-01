package io.github.fgomapper.input

import android.content.Context
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fgomapper.capture.CaptureService
import io.github.fgomapper.mapper.Action
import io.github.fgomapper.mapper.Anchor
import io.github.fgomapper.mapper.FreshFrameGate
import io.github.fgomapper.mapper.KeyChord
import io.github.fgomapper.mapper.Keymap
import io.github.fgomapper.mapper.KeymapCodec
import io.github.fgomapper.mapper.MapperCommand
import io.github.fgomapper.mapper.Point
import io.github.fgomapper.mapper.RefTarget
import io.github.fgomapper.mapper.Screen
import io.github.lib_automata.Location
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.Executors

/** One consumed key press. [loggable] is the privacy verdict taken at key time. */
class KeyPress(val chord: KeyChord, val repeat: Boolean, val loggable: Boolean)

/**
 * Single thread, FIFO, at most [QUEUE_DEPTH] waiting presses. Each action runs to gesture
 * completion before the next one starts. One press → one bounded action (ADR-007).
 */
class MapperWorker(
    private val keymap: Keymap,
    private val gestures: GestureExecutor,
    private val detector: ScreenDetector,
    private val context: Context,
    private val server: () -> GameServer?,
    private val isPaused: () -> Boolean,
) {
    private val gate = FreshFrameGate()

    private val dispatcher = Executors.newSingleThreadExecutor { Thread(it, "MapperWorker") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val queue = Channel<KeyPress>(QUEUE_DEPTH)

    init {
        scope.launch {
            for (press in queue) {
                try {
                    run(press)
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "action failed")
                }
            }
        }
    }

    /** Main thread; never blocks. */
    fun submit(press: KeyPress) {
        if (queue.trySend(press).isFailure) {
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
        var detection: ScreenDetector.Detection? = null
        val screen = try {
            detect()?.also { detection = it }?.screen ?: Screen.GLOBAL
        } catch (e: Exception) {
            // Includes capture stopping mid-press. Architecture §9: log, treat as `other`.
            Timber.tag("FgoMapper/Classify").e(e, "classification failed, screen=other")
            Screen.OTHER
        }
        val action = keymap.resolve(screen, press.chord) ?: return
        if (press.repeat && action !is Action.Swipe) return
        if (press.loggable) {
            Timber.tag(TAG).i("%s → %s screen=%s", press.chord, KeymapCodec.encodeAction(action), screen.key)
        }
        execute(action, detection)
    }

    /** Null while detection is off (no capture, no frame yet, no FGO server): `global` only. */
    private fun detect(): ScreenDetector.Detection? {
        val frames = CaptureService.frames ?: return null
        val server = server() ?: return null
        // Stale-frame rule: don't read the pre-tap screen right after our own gesture.
        while (true) {
            frames.refresh()
            if (gate.ready(frames.frameNanos, System.nanoTime())) break
            Thread.sleep(FRAME_POLL_MS)
        }
        return if (frames.frameId == 0L) null else detector.detect(frames, frames.frameId, server)
    }

    private fun execute(action: Action, detection: ScreenDetector.Detection?) {
        when (action) {
            is Action.Tap -> gesture { gestures.tap(action.at, action.anchor) }
            is Action.Swipe -> gesture { gestures.swipe(action.from, action.to, action.anchor) }
            // Resolve every step on one frame first: all or nothing, so a half sequence never runs.
            is Action.Taps -> {
                val points = action.steps.map { step ->
                    when (step) {
                        is Action.Tap -> listOf(step.at to step.anchor)
                        is Action.Ref -> taps(step.name, detection) ?: return
                        else -> return
                    }
                }.flatten()
                if (tooManyTaps(points.size)) return
                // FGA's click already waits clickWaitTime (300 ms) after each tap.
                gesture { points.forEach { (at, anchor) -> gestures.tap(at, anchor) } }
            }
            is Action.Ref -> when (val target = resolve(action.name, detection)) {
                null -> Unit
                is RefTarget.Taps -> if (!tooManyTaps(target.at.size)) {
                    gesture { target.at.forEach { gestures.tap(it.toPoint(), Anchor.LEFT) } }
                }
                is RefTarget.Swipe -> gesture { gestures.swipe(target.from.toPoint(), target.to.toPoint(), Anchor.LEFT) }
            }
            is Action.Back -> gesture { gestures.back() }
            is Action.Mapper -> when (action.command) {
                // KeyRouterCore already toggled it on the main thread so the gate sees it at once.
                MapperCommand.PAUSE -> Timber.tag(TAG).i("paused=%s", isPaused())
                MapperCommand.TOGGLE_DETECTION -> CaptureService.toggle(context)
                MapperCommand.TOGGLE_LABELS -> Timber.tag(TAG).i("toggle_labels not built yet") // TODO(S3): overlay labels
                MapperCommand.TOGGLE_RECORD -> Timber.tag(TAG).i("toggle_record not built yet") // TODO(S6): recorder
                MapperCommand.EDIT -> Timber.tag(TAG).i("edit not built yet") // TODO(S5): edit mode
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

    /** ADR-007 caps one press at [MAX_TAPS]; a longer sequence runs not at all rather than cut short. */
    private fun tooManyTaps(count: Int) = (count > MAX_TAPS).also {
        if (it) Timber.tag(TAG).w("%d taps exceed the %d-tap limit, nothing done", count, MAX_TAPS)
    }

    private fun taps(ref: String, detection: ScreenDetector.Detection?) =
        (resolve(ref, detection) as? RefTarget.Taps)?.at?.map { it.toPoint() to Anchor.LEFT }

    /** Runs a gesture, then starts the stale-frame window: the screen animates after a tap. */
    private fun gesture(block: () -> Unit) {
        block()
        gate.gestureEnded(System.nanoTime())
    }

    private fun Location.toPoint() = Point(x, y)

    private companion object {
        const val TAG = "FgoMapper/Key"
        const val QUEUE_DEPTH = 4
        const val MAX_TAPS = 4 // ADR-007
        const val FRAME_POLL_MS = 20L
    }
}
