package io.github.fgomapper.mapper

/**
 * The keyboard cursor (ADR-012): while it is on, the arrows move a pointer and Enter taps once
 * under it, so every FGO button can be reached without a mouse. Script space, left-anchored.
 * Main thread only, like [KeyRouterCore] which owns it.
 */
class KeyboardCursor {
    var on = false
        private set

    // Null until first used: the start point depends on the script width (wide screens).
    private var at: Point? = null

    fun toggle() {
        on = !on
    }

    fun off() {
        on = false
    }

    /** Where Enter taps; the centre of a [width]×1440 script area until it first moves. */
    fun position(width: Int): Point = clamp(at ?: Point(width / 2, HEIGHT / 2), width).also { at = it }

    /** Moves for an arrow (Shift = [BIG_STEP]); false for any other key. */
    fun move(chord: KeyChord, width: Int): Boolean {
        val step = if (chord.shift) BIG_STEP else STEP
        val (dx, dy) = when (chord.key) {
            "DPAD_LEFT" -> -step to 0
            "DPAD_RIGHT" -> step to 0
            "DPAD_UP" -> 0 to -step
            "DPAD_DOWN" -> 0 to step
            else -> return false
        }
        val from = position(width)
        at = clamp(Point(from.x + dx, from.y + dy), width)
        return true
    }

    private fun clamp(p: Point, width: Int) = Point(p.x.coerceIn(0, width - 1), p.y.coerceIn(0, HEIGHT - 1))

    companion object {
        const val HEIGHT = 1440

        // About a third of a small button; Shift crosses a list row or a menu icon in one press.
        const val STEP = 40
        const val BIG_STEP = 200

        const val TAP_KEY = "ENTER"
        private val MOVE_KEYS = setOf("DPAD_LEFT", "DPAD_RIGHT", "DPAD_UP", "DPAD_DOWN")

        /** Keys the cursor takes over while it is on: arrows (plain or Shift) and plain Enter. */
        fun handles(chord: KeyChord) =
            !chord.ctrl && !chord.alt && !chord.meta && (chord.key in MOVE_KEYS || (chord.key == TAP_KEY && !chord.shift))

        fun isMove(chord: KeyChord) = handles(chord) && chord.key in MOVE_KEYS
    }
}
