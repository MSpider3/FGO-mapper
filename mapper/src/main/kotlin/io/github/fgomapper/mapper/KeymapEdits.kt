package io.github.fgomapper.mapper

/** A copy with [screen]'s section replaced by [bindings]; other screens and their order are kept. */
fun Keymap.withScreen(screen: Screen, bindings: Map<KeyChord, Action>): Keymap =
    Keymap(LinkedHashMap(screens).apply { put(screen, bindings) })

/** A copy with [chord] bound to [action] on [screen], or unbound when [action] is null. */
fun Keymap.with(screen: Screen, chord: KeyChord, action: Action?): Keymap {
    val bindings = LinkedHashMap(screens[screen].orEmpty())
    if (action == null) bindings.remove(chord) else bindings[chord] = action
    return withScreen(screen, bindings)
}

/** In-game edits (docs/input-and-keymap.md §8): absolute script points → keymap points. */
object EditPoints {
    /**
     * The anchor that keeps [xs] on the same buttons on other aspect ratios: left third → left,
     * right third → right, otherwise centre. Left only when every x is in the left third, so a
     * left-anchored x never exceeds 2560 (the codec's limit) even on a wide [scriptWidth].
     */
    fun anchorFor(xs: List<Int>, scriptWidth: Int): Anchor = when {
        xs.all { it < scriptWidth / 3 } -> Anchor.LEFT
        xs.all { it > scriptWidth * 2 / 3 } -> Anchor.RIGHT
        else -> Anchor.CENTER
    }

    /** Inverse of GestureExecutor.toScreen's anchor step: centre and right x are offsets. */
    fun anchored(abs: Point, anchor: Anchor, scriptWidth: Int) = when (anchor) {
        Anchor.LEFT -> abs
        Anchor.CENTER -> Point(abs.x - scriptWidth / 2, abs.y)
        Anchor.RIGHT -> Point(abs.x - scriptWidth, abs.y)
    }

    /** A new tap at [abs]. */
    fun tap(abs: Point, scriptWidth: Int) = moved(Action.Tap(abs), listOf(abs), scriptWidth)

    /**
     * [action] after its keycap was dragged to [abs]: one point → a tap (a ref becomes a plain tap
     * here), two → a swipe. Points are clamped to the script area; the label is kept.
     */
    fun moved(action: Action, abs: List<Point>, scriptWidth: Int): Action {
        val label = action.label
        val points = abs.map { Point(it.x.coerceIn(0, scriptWidth), it.y.coerceIn(0, SCRIPT_HEIGHT)) }
        val anchor = anchorFor(points.map { it.x }, scriptWidth)
        val p = points.map { anchored(it, anchor, scriptWidth) }
        return when (p.size) {
            1 -> Action.Tap(p[0], anchor, label)
            2 -> Action.Swipe(p[0], p[1], anchor, label)
            else -> throw IllegalArgumentException("only taps and swipes move, got ${p.size} points")
        }
    }

    private const val SCRIPT_HEIGHT = 1440
}
