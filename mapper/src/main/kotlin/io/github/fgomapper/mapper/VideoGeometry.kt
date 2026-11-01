package io.github.fgomapper.mapper

import io.github.lib_automata.Region
import io.github.lib_automata.Size
import kotlin.math.roundToInt

/** Recording sizes in px (capture doc §2–§3). */
object VideoGeometry {
    /**
     * [source] scaled down (never up) to fit a [shortSide]p frame (1080 → 1920×1080, 720 → 1280×720)
     * in either orientation, keeping its aspect, then rounded down to the encoder's alignment
     * (at least even, which AVC needs).
     */
    fun fit(source: Size, shortSide: Int, alignWidth: Int = 2, alignHeight: Int = 2): Size {
        val longSide = shortSide * 16 / 9
        val landscape = source.width >= source.height
        val (maxW, maxH) = if (landscape) longSide to shortSide else shortSide to longSide
        val scale = minOf(1.0, maxW.toDouble() / source.width, maxH.toDouble() / source.height)
        fun round(value: Int, align: Int) = value / lcm(align, 2) * lcm(align, 2)
        return Size(
            round((source.width * scale).roundToInt().coerceAtMost(maxW), alignWidth),
            round((source.height * scale).roundToInt().coerceAtMost(maxH), alignHeight),
        )
    }

    /** Where [source] goes inside [frame], centred with its aspect kept: a resize mid-recording letterboxes. */
    fun letterbox(source: Size, frame: Size): Region {
        val scale = minOf(frame.width.toDouble() / source.width, frame.height.toDouble() / source.height)
        val w = (source.width * scale).roundToInt().coerceIn(1, frame.width)
        val h = (source.height * scale).roundToInt().coerceIn(1, frame.height)
        return Region((frame.width - w) / 2, (frame.height - h) / 2, w, h)
    }

    private fun lcm(a: Int, b: Int): Int {
        tailrec fun gcd(x: Int, y: Int): Int = if (y == 0) x else gcd(y, x % y)
        return a / gcd(a, b) * b
    }
}
