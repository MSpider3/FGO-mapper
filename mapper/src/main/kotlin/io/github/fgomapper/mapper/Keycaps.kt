package io.github.fgomapper.mapper

import io.github.lib_automata.Location
import io.github.lib_automata.Region
import io.github.lib_automata.Size

/** One keycap: [text] sits on the plan's first point; later taps and a swipe's end come from [plan]. */
data class Keycap(val chord: KeyChord, val text: String, val plan: Plan)

object Keycaps {
    /**
     * The keys that would tap or swipe on [screen], each resolved exactly as a press is (the
     * screen's binding, else `global`'s, through [Plan.of]). Keys whose refs don't resolve here,
     * and `back` / `mapper` keys (no point), are left out. Screen bindings come first.
     */
    fun of(keymap: Keymap, screen: Screen, ref: (String) -> RefTarget?): List<Keycap> {
        val chords = keymap.screens[screen].orEmpty().keys + keymap.screens[Screen.GLOBAL].orEmpty().keys
        return chords.mapNotNull { chord ->
            val action = keymap.resolve(screen, chord) ?: return@mapNotNull null
            when (val plan = Plan.of(action, ref)) {
                is Plan.Taps, is Plan.Swipe -> Keycap(chord, label(chord, action), plan)
                else -> null
            }
        }
    }

    private val names = mapOf(
        "SPACE" to "␣", "ENTER" to "⏎", "ESCAPE" to "Esc", "TAB" to "Tab",
        "PAGE_UP" to "PgUp", "PAGE_DOWN" to "PgDn", "DPAD_UP" to "↑", "DPAD_DOWN" to "↓", "DPAD_LEFT" to "←", "DPAD_RIGHT" to "→",
    )

    /** docs/input-and-keymap.md §7: the binding's `label`, else a short form of the chord. */
    fun label(chord: KeyChord, action: Action): String = action.label ?: buildString {
        if (chord.ctrl) append('⌃')
        if (chord.shift) append('⇧')
        if (chord.alt) append('⌥')
        if (chord.meta) append('⌘')
        append(names[chord.key] ?: chord.key)
    }

    /**
     * ui-design §4.2: a box overlapping an earlier one by more than half its own area moves down
     * by its height, again until it's clear. Boxes keep their order; earlier ones never move.
     */
    fun nudge(boxes: List<Region>): List<Region> {
        val placed = ArrayList<Region>(boxes.size)
        for (box in boxes) {
            var b = box
            // Every step down passes at least part of a placed box, so this many steps always clear.
            var steps = 0
            while (steps++ <= placed.size * 2 && placed.any { 2L * overlap(b, it) > b.width.toLong() * b.height }) {
                b = b.copy(y = b.y + b.height)
            }
            placed += b
        }
        return placed
    }

    private fun overlap(a: Region, b: Region): Long {
        val w = minOf(a.right, b.right) - maxOf(a.x, b.x)
        val h = minOf(a.bottom, b.bottom) - maxOf(a.y, b.y)
        return if (w <= 0 || h <= 0) 0 else w.toLong() * h
    }

    /** ui-design §4.1: the bubble's top-left after release, on the nearest edge of [screen] and fully on it. */
    fun snapToEdge(at: Location, bubble: Size, screen: Size): Location {
        val maxX = maxOf(0, screen.width - bubble.width)
        val maxY = maxOf(0, screen.height - bubble.height)
        val x = at.x.coerceIn(0, maxX)
        val y = at.y.coerceIn(0, maxY)
        return when (minOf(x, maxX - x, y, maxY - y)) {
            x -> Location(0, y)
            maxX - x -> Location(maxX, y)
            y -> Location(x, 0)
            else -> Location(x, maxY)
        }
    }
}
