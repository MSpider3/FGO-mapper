package io.github.fgomapper.input

import android.os.Build
import io.github.fate_grand_automata.imaging.DroidCvPattern
import io.github.fate_grand_automata.scripts.FgoGameAreaManager
import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.locations.ScriptAreaTransforms
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fgomapper.mapper.RefResolver
import io.github.fgomapper.mapper.RefTarget
import io.github.fgomapper.mapper.Screen
import io.github.fgomapper.mapper.ScreenClassifier
import io.github.fgomapper.mapper.fgaLocations
import io.github.fgomapper.overlay.DebugHighlight
import io.github.lib_automata.Clicker
import io.github.lib_automata.ColorManager
import io.github.lib_automata.ExitManager
import io.github.lib_automata.HighlightColor
import io.github.lib_automata.Highlighter
import io.github.lib_automata.Location
import io.github.lib_automata.OcrService
import io.github.lib_automata.Pattern
import io.github.lib_automata.PlatformImpl
import io.github.lib_automata.RealImageMatcher
import io.github.lib_automata.RealScale
import io.github.lib_automata.RealTransformer
import io.github.lib_automata.Region
import io.github.lib_automata.ScreenshotManager
import io.github.lib_automata.ScreenshotService
import io.github.lib_automata.StandardAutomataApi
import io.github.lib_automata.Waiter
import timber.log.Timber
import kotlin.time.Duration

/**
 * Classifies the current capture frame and resolves refs against it. Builds by hand the FGA
 * object graph a ScriptComponent would (ScreenshotManager → ImageMatcher → Locations), once per
 * capture session, game-area size and server. Worker thread only.
 */
class ScreenDetector(
    private val images: IImageLoader,
    private val prefs: IPreferences,
    private val onHighlights: (List<DebugHighlight>) -> Unit = {},
    /** The game window on screen, as FGA's PlatformImpl.windowRegion (CutoutManager). */
    private val window: () -> Region,
) {
    /** One frame's screen; [resolve] reads that same frame. */
    inner class Detection(val screen: Screen, private val graph: Graph) {
        fun resolve(ref: String): RefTarget? = graph.onSameFrame { graph.resolver.resolve(ref) }
    }

    private var graph: Graph? = null

    /** [frames] yields screen-sized frames scaled to FGA image space; [frameId] changes with the frame. */
    fun detect(frames: ScreenshotService, frameId: Long, server: GameServer): Detection {
        val window = window()
        val g = graph?.takeIf { it.frames === frames && it.window == window && it.server == server }
            ?: Graph(frames, window, server).also {
                // Its cached snapshot is a submat that keeps the old session's frame alive.
                close()
                graph = it
            }
        val start = System.nanoTime()
        // FGA's useSameSnapIn, split so the snapshot (gray conversion + crop) is timed on its own.
        g.screenshots.snapshot()
        val snapped = System.nanoTime()
        g.collectedHighlights.clear()
        val screen = try {
            g.classifier.classify(frameId)
        } finally {
            g.screenshots.usePreviousSnap = false
        }
        if (!prefs.platformPrefs.debugMode) {
            onHighlights(emptyList())
        } else if (g.classifier.lastSplit != "cached") {
            onHighlights(g.collectedHighlights.toList())
        }
        val end = System.nanoTime()
        Timber.tag("FgoMapper/Classify").i("screen=%s %dms", screen.key, (end - start) / 1_000_000)
        Timber.tag("FgoMapper/Classify").d("split snap=%.1fms %s", (snapped - start) / 1e6, g.classifier.lastSplit)
        return Detection(screen, g)
    }

    /** Worker thread, like [detect]. */
    fun close() {
        graph?.screenshots?.close()
        graph = null
    }

    inner class Graph(val frames: ScreenshotService, val window: Region, val server: GameServer) {
        private val gameArea = FgoGameAreaManager(window.size, offset = { window.location })
        private val scale = RealScale(gameArea)
        private val transformer = RealTransformer(gameArea, scale)
        val collectedHighlights = mutableListOf<DebugHighlight>()
        private val platform = object : PlatformImpl {
            override val windowRegion = window
            override val canLongSwipe = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            override val prefs = this@ScreenDetector.prefs.platformPrefs
            override fun getResizableBlankPattern(): Pattern = DroidCvPattern()
            override fun highlight(region: Region, duration: Duration, color: HighlightColor) = Unit
        }
        private val debugHighlight = object : Highlighter {
            override fun invoke(region: Region, color: HighlightColor, duration: Duration) {
                if (!prefs.platformPrefs.debugMode) return
                val topLeft = transformer.toScreen(region.location)
                val bottomRight = transformer.toScreen(Location(region.right, region.bottom))
                collectedHighlights += DebugHighlight(
                    Region(topLeft.x, topLeft.y, (bottomRight.x - topLeft.x).coerceAtLeast(1), (bottomRight.y - topLeft.y).coerceAtLeast(1)),
                    success = color == HighlightColor.Success,
                )
            }
        }
        private val sleep = object : Waiter {
            override fun invoke(duration: Duration, applyMultiplier: Boolean) = Thread.sleep(duration.inWholeMilliseconds)
        }

        // FGA's ImageLoader picks the server from prefs, which only a script run sets; pin it here.
        private val serverImages = object : IImageLoader {
            override fun get(img: Images, gameServer: GameServer?) = images[img, gameServer ?: server]
            override fun clearImageCache() = images.clearImageCache()
        }

        val screenshots = ScreenshotManager(gameArea, frames, scale)
        private val matcher = RealImageMatcher(ExitManager(), screenshots, platform, sleep, debugHighlight, transformer)
        private val api = StandardAutomataApi(
            screenshots,
            debugHighlight,
            object : Clicker {
                override fun invoke(location: Location, times: Int) = error("detection never taps")
            },
            imageMatcher = matcher, transform = transformer, colorManager = ColorManager(), wait = sleep,
            ocrService = object : OcrService {
                override fun detectText(pattern: Pattern) = error("no OCR in FGO Mapper")
                override fun close() = Unit
            },
        )
        private val locations = fgaLocations(ScriptAreaTransforms(prefs, scale, gameArea, platform), serverImages, api)
        val classifier = ScreenClassifier(matcher, serverImages, locations, BrightTextMatcher(screenshots, transformer))
        val resolver = RefResolver(locations, serverImages, api)

        /** Reuses the snapshot taken by the last [detect] instead of pulling a newer frame. */
        fun <T> onSameFrame(block: () -> T): T {
            screenshots.usePreviousSnap = true
            try {
                return block()
            } finally {
                screenshots.usePreviousSnap = false
            }
        }
    }
}
