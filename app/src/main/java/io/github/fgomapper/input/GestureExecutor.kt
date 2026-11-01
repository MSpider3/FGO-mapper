package io.github.fgomapper.input

import android.accessibilityservice.AccessibilityService
import io.github.fate_grand_automata.accessibility.AccessibilityGestures
import io.github.fate_grand_automata.scripts.FgoGameAreaManager
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.util.CutoutManager
import io.github.fgomapper.mapper.Anchor
import io.github.fgomapper.mapper.Point
import io.github.lib_automata.Location
import io.github.lib_automata.RealScale
import io.github.lib_automata.RealTransformer
import io.github.lib_automata.Region
import io.github.lib_automata.Waiter
import timber.log.Timber
import kotlin.time.Duration

/**
 * Runs one gesture through FGA's [AccessibilityGestures] and blocks until it completes: call
 * [tap], [swipe] and [back] from the worker thread only. [toScreen] / [toScript] are plain math.
 */
class GestureExecutor(
    private val service: AccessibilityService,
    prefs: IPreferences,
    private val cutoutManager: CutoutManager,
) {
    // FGA's RealWaiter needs a script run (ExitManager); a plain sleep is the same outside one.
    private val gestures = AccessibilityGestures(prefs.gestures, object : Waiter {
        override fun invoke(duration: Duration, applyMultiplier: Boolean) = Thread.sleep(duration.inWholeMilliseconds)
    })

    fun tap(at: Point, anchor: Anchor) = gestures.click(px(at, anchor))

    fun swipe(from: Point, to: Point, anchor: Anchor) = gestures.swipe(px(from, anchor), px(to, anchor))

    fun back() = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)

    private fun px(p: Point, anchor: Anchor) =
        toScreen(p, anchor).also { Timber.tag("FgoMapper/Gesture").d("%s %s → px %s", p, anchor, it) }

    /**
     * Script space → screen px with the same pieces ScriptsModule/LibAutomataModule wire for a
     * script run, rebuilt per call so rotation and game-area prefs are always current. The label
     * layer places keycaps with this too, so a keycap sits exactly where its key taps.
     */
    fun toScreen(p: Point, anchor: Anchor): Location {
        val g = geometry()
        // Same as FGA ScriptAreaTransforms.scriptArea / xFromCenter / xFromRight (that class needs a script run).
        val x = when (anchor) {
            Anchor.LEFT -> p.x
            Anchor.CENTER -> p.x + g.scriptArea.center.x
            Anchor.RIGHT -> p.x + g.scriptArea.right
        }
        return RealTransformer(g.gameArea, g.scale).toScreen(Location(x, p.y))
    }

    /**
     * Screen px → absolute (left-anchored) script point, the inverse of [toScreen], plus the script
     * area's width for re-anchoring (EditPoints). Edit mode stores dragged keycaps with it.
     */
    fun toScript(px: Location): Pair<Point, Int> {
        val g = geometry()
        val p = (px - g.gameArea.gameArea.location) * (1 / g.scale.scriptToScreen)
        return Point(p.x, p.y) to g.scriptArea.width
    }

    private class Geometry(val gameArea: FgoGameAreaManager, val scale: RealScale, val scriptArea: Region)

    private fun geometry(): Geometry {
        val window = cutoutManager.getCutoutAppliedRegion()
        val gameArea = FgoGameAreaManager(gameSizeWithBorders = window.size, offset = { window.location })
        val scale = RealScale(gameArea)
        return Geometry(gameArea, scale, Region(Location(), gameArea.gameArea.size * (1 / scale.scriptToScreen)))
    }
}
