package io.github.fgomapper.input

import io.github.fgomapper.mapper.Action
import io.github.fgomapper.mapper.KeyChord
import io.github.fgomapper.mapper.Keymap
import io.github.fgomapper.mapper.KeymapCodec
import io.github.fgomapper.mapper.MapperCommand
import io.github.fgomapper.mapper.Screen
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
    private val isPaused: () -> Boolean,
) {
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
        dispatcher.close()
    }

    private fun run(press: KeyPress) {
        // S1 has no classifier: detection is always off, so only global bindings apply.
        val screen = Screen.GLOBAL
        val action = keymap.resolve(screen, press.chord) ?: return
        if (press.repeat && action !is Action.Swipe) return
        if (press.loggable) {
            Timber.tag(TAG).i("%s → %s screen=%s", press.chord, KeymapCodec.encodeAction(action), screen.key)
        }
        execute(action)
    }

    private fun execute(action: Action) {
        when (action) {
            is Action.Tap -> gestures.tap(action.at, action.anchor)
            is Action.Swipe -> gestures.swipe(action.from, action.to, action.anchor)
            // FGA's click already waits clickWaitTime (300 ms) after each tap.
            is Action.Taps -> action.steps.forEach(::execute)
            is Action.Back -> gestures.back()
            is Action.Ref -> Timber.tag(TAG).w("ref %s ignored: refs resolve from S2", action.name) // TODO(S2): RefResolver
            is Action.Mapper -> when (action.command) {
                // KeyRouterCore already toggled it on the main thread so the gate sees it at once.
                MapperCommand.PAUSE -> Timber.tag(TAG).i("paused=%s", isPaused())
                MapperCommand.TOGGLE_LABELS -> Timber.tag(TAG).i("toggle_labels not built yet") // TODO(S3): overlay labels
                MapperCommand.TOGGLE_RECORD -> Timber.tag(TAG).i("toggle_record not built yet") // TODO(S6): recorder
                MapperCommand.EDIT -> Timber.tag(TAG).i("edit not built yet") // TODO(S5): edit mode
                MapperCommand.TOGGLE_DETECTION -> Timber.tag(TAG).i("toggle_detection not built yet") // TODO(S2): capture + classifier
            }
        }
    }

    private companion object {
        const val TAG = "FgoMapper/Key"
        const val QUEUE_DEPTH = 4
    }
}
