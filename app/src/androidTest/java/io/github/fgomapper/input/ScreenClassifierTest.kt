package io.github.fgomapper.input

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import io.github.fate_grand_automata.imaging.DroidCvPattern
import io.github.fate_grand_automata.scripts.FgoGameAreaManager
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.lib_automata.Location
import io.github.lib_automata.Pattern
import io.github.lib_automata.RealScale
import io.github.lib_automata.Region
import io.github.lib_automata.ScreenshotService
import io.github.lib_automata.size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import timber.log.Timber

/**
 * Runs the production classifier (ScreenDetector, FGA templates from the app's assets) over
 * reference screenshots packaged as `screens/<En|Jp>/<expected screen id>/<image>.png`
 * (app/build.gradle.kts, copyClassifierImages), each with its server's templates. Each screenshot stands in for the full screen, scaled to FGA image space
 * the way CaptureService sizes its ImageReader.
 */
@RunWith(AndroidJUnit4::class)
class ScreenClassifierTest {
    private class StillFrame(private val frame: Pattern) : ScreenshotService {
        override fun takeScreenshot() = frame
        override fun startRecording(): AutoCloseable? = null
        override fun close() = frame.close()
    }

    @Test
    fun referenceScreenshotsClassify() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deps = EntryPointAccessors.fromApplication(instrumentation.targetContext, KeyRouter.Deps::class.java)
        val assets = instrumentation.context.assets
        var window = Region(0, 0, 1, 1) // replaced per image; Region rejects a zero size
        val detector = ScreenDetector(deps.images(), deps.preferences()) { window }

        val failures = mutableListOf<String>()
        var checked = 0
        var frameId = 0L
        val servers = mapOf("En" to GameServer.En.Original, "Jp" to GameServer.Jp.Original)
        for ((folder, server) in servers) for (expected in assets.list("screens/$folder").orEmpty()) {
            for (file in assets.list("screens/$folder/$expected").orEmpty()) {
                val full = assets.open("screens/$folder/$expected/$file").use { DroidCvPattern(it, isColor = false) }
                window = Region(Location(), full.size)
                val scale = RealScale(FgoGameAreaManager(full.size, offset = { Location() })).screenToImage ?: 1.0
                val frame = full.resize(full.size * scale).also { full.close() }
                StillFrame(frame).use { shot ->
                    val start = System.nanoTime()
                    val screen = detector.detect(shot, ++frameId, server).screen
                    val ms = (System.nanoTime() - start) / 1_000_000
                    if (screen.key != expected) failures += "$folder/$expected/$file → ${screen.key}"
                    Timber.tag("FgoMapper/ClassifyTest").i("%s/%s/%s → %s %dms", folder, expected, file, screen.key, ms)
                }
                checked++
            }
        }
        assertTrue("no reference images packaged", checked > 20)
        assertEquals("misclassified:\n" + failures.joinToString("\n"), emptyList<String>(), failures)
    }
}
