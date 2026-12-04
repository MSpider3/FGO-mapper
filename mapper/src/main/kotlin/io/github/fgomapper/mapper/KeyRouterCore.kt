package io.github.fgomapper.mapper

/**
 * The consume/pass decision for `onKeyEvent` (docs/input-and-keymap.md §2). Pure and allocation-light
 * so the main thread answers in well under 1 ms; acting happens later on the worker (ADR-005).
 * Not thread-safe: call it from the main thread only.
 */
class KeyRouterCore(
    /** Swapped by the adapter when the keymap is edited or the server changes; held keys keep their verdict. */
    var keymap: Keymap,
) {
    enum class Verdict {
        /** Let the app see the key. */
        PASS,
        /** Swallow it, do nothing. */
        CONSUME,
        /** Swallow it and hand the chord to the worker. */
        ACT,
    }

    var enabled = true
        private set

    var paused = false
        private set

    /** Flipped here, on the main thread, so the very next key already sees it (like pause). */
    val cursor = KeyboardCursor()

    /** The notification panel's Turn off / Turn on toggle. */
    fun setEnabled(value: Boolean) {
        if (enabled == value) return
        enabled = value
        if (!value) cursor.off()
    }

    /** The pause key, or the overlay toolbar's Pause. */
    fun togglePause() {
        paused = !paused
    }

    // Keyed by key name, not chord: modifiers are often released before the key itself.
    private val consumedDowns = HashSet<String>()
    private val lastFired = HashMap<String, Long>()

    /** Key names may be logged only while they can't be text typed into another app or a text field. */
    fun mayLog(fgoForeground: Boolean, imeVisible: Boolean) = fgoForeground && !imeVisible

    /** The §2 gate for a first press (not a repeat). */
    fun shouldConsume(chord: KeyChord, fgoForeground: Boolean, imeVisible: Boolean): Boolean = when {
        !enabled -> false
        chord == keymap.pauseChord -> true
        !fgoForeground -> false
        imeVisible -> false
        paused -> false
        cursor.on && KeyboardCursor.handles(chord) -> true
        else -> keymap.isBoundAnywhere(chord)
    }

    /**
     * Repeats and UPs follow their first DOWN's verdict, so the game never sees a lone DOWN or UP.
     * Repeats of repeatable (swipe) keys act at most once per [REPEAT_INTERVAL_MS]; other repeats are swallowed.
     */
    fun onKey(
        chord: KeyChord,
        down: Boolean,
        repeat: Boolean,
        nowMs: Long,
        fgoForeground: Boolean,
        imeVisible: Boolean,
    ): Verdict {
        val key = chord.key
        if (!down) return if (consumedDowns.remove(key)) Verdict.CONSUME else Verdict.PASS

        if (repeat) {
            if (key !in consumedDowns) return Verdict.PASS
            // A held arrow keeps moving the cursor; that's no game action, so no repeat limit.
            if (cursor.on && !paused && KeyboardCursor.isMove(chord)) return Verdict.ACT
            if (!keymap.isRepeatable(chord) || paused) return Verdict.CONSUME
            val last = lastFired[key]
            if (last != null && nowMs - last < REPEAT_INTERVAL_MS) return Verdict.CONSUME
            lastFired[key] = nowMs
            return Verdict.ACT
        }

        if (!shouldConsume(chord, fgoForeground, imeVisible)) {
            consumedDowns.remove(key)
            return Verdict.PASS
        }
        consumedDowns += key
        lastFired[key] = nowMs
        if (chord == keymap.pauseChord) togglePause()
        if (chord == keymap.cursorChord) cursor.toggle()
        return Verdict.ACT
    }

    companion object {
        const val REPEAT_INTERVAL_MS = 400L
    }
}
