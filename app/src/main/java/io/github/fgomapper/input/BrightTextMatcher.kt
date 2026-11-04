package io.github.fgomapper.input

import io.github.lib_automata.ImageMatcher
import io.github.lib_automata.Match
import io.github.lib_automata.Pattern
import io.github.lib_automata.Region
import io.github.lib_automata.ScreenshotManager
import io.github.lib_automata.Transformer
import kotlin.time.Duration

/**
 * Matches near-white text only: the frame is thresholded before matching, and the templates are
 * stored already thresholded. Screen titles sit on the event backdrop, which drops the plain
 * grayscale match from 1.0 to 0.6 (docs/screen-detection.md §3).
 */
class BrightTextMatcher(
    private val screenshots: ScreenshotManager,
    private val transform: Transformer,
) : ImageMatcher {
    override fun findAll(region: Region, pattern: Pattern, similarity: Double?): List<Match> =
        screenshots.getScreenshot()
            .crop(transform.toImage(region))
            .use { it.threshold(WHITE) }
            .use { frame ->
                frame.findMatches(pattern, similarity ?: DEFAULT_SIMILARITY)
                    .map { Match(transform.fromImage(it.region) + region.location, it.score) }
                    // findMatches is lazy: drain it before the frame is released
                    .toList()
            }

    override fun exists(region: Region, image: Pattern, timeout: Duration, similarity: Double?) =
        findAll(region, image, similarity).isNotEmpty()

    override fun waitVanish(region: Region, image: Pattern, timeout: Duration, similarity: Double?) = unused()
    override fun isWhite(region: Region) = unused()
    override fun isBlack(region: Region) = unused()
    override fun exists(items: Map<Pattern, Region>, timeout: Duration, similarity: Double?, requireAll: Boolean) = unused()

    private fun unused(): Nothing = error("title checks only find and exist")

    private companion object {
        /** 220 of 255: the titles' white fill passes, their dark outline and most backdrops don't. */
        const val WHITE = 220 / 255.0
        const val DEFAULT_SIMILARITY = 0.8
    }
}
