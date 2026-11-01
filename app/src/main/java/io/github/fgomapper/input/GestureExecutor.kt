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
 * Runs one gesture through FGA's [AccessibilityGestures] and blocks until it completes.
 * Call from the worker thread only.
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
        val window = cutoutManager.getCutoutAppliedRegion()
        val gameArea = FgoGameAreaManager(gameSizeWithBorders = window.size, offset = { window.location })
        val scale = RealScale(gameArea)
        // Same as FGA ScriptAreaTransforms.scriptArea / xFromCenter / xFromRight (that class needs a script run).
        val scriptArea = Region(Location(), gameArea.gameArea.size * (1 / scale.scriptToScreen))
        val x = when (anchor) {
            Anchor.LEFT -> p.x
            Anchor.CENTER -> p.x + scriptArea.center.x
            Anchor.RIGHT -> p.x + scriptArea.right
        }
        return RealTransformer(gameArea, scale).toScreen(Location(x, p.y))
    }
}
