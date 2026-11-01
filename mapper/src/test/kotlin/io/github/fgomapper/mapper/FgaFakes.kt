package io.github.fgomapper.mapper

import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fate_grand_automata.scripts.isWide
import io.github.fate_grand_automata.scripts.locations.IScriptAreaTransforms
import io.github.lib_automata.AutomataApi
import io.github.lib_automata.ImageMatcher
import io.github.lib_automata.Location
import io.github.lib_automata.Match
import io.github.lib_automata.Pattern
import io.github.lib_automata.Region
import io.github.lib_automata.Size
import java.io.OutputStream
import kotlin.time.Duration

/** A template that is only a name: fakes below match on [tag]. */
class FakePattern(override var tag: String) : Pattern {
    override val width = 10
    override val height = 10
    override fun resize(size: Size) = unused()
    override fun resize(target: Pattern, size: Size) = unused()
    override fun findMatches(template: Pattern, similarity: Double) = unused()
    override fun crop(region: Region) = unused()
    override fun save(stream: OutputStream) = unused()
    override fun copy() = unused()
    override fun threshold(value: Double) = unused()
    override fun isWhite() = unused()
    override fun isBlack() = unused()
    override fun floodFill(x: Double, y: Double, maxDiff: Double, newValue: Double) = unused()
    override fun fillText() = unused()
    override fun close() = Unit
}

object FakeImages : IImageLoader {
    override fun get(img: Images, gameServer: GameServer?): Pattern = FakePattern(img.path)
    override fun clearImageCache() = Unit
}

/** FGA's ScriptAreaTransforms math for a game area of [width]×1440 script px. */
class FakeTransforms(width: Int = 2560) : IScriptAreaTransforms {
    override val scriptArea = Region(0, 0, width, 1440)
    override val isWide = scriptArea.size.isWide()
    override val gameServer: GameServer = GameServers.default
    override val canLongSwipe = true
    override fun Location.xFromCenter() = this + Location(scriptArea.center.x, 0)
    override fun Region.xFromCenter() = this + Location(scriptArea.center.x, 0)
    override fun Location.xFromRight() = this + Location(scriptArea.right, 0)
    override fun Region.xFromRight() = this + Location(scriptArea.right, 0)
    override fun Location.yFromBottom() = this + Location(0, scriptArea.bottom)
    override fun Region.yFromBottom() = this + Location(0, scriptArea.bottom)
}

/** Templates on "screen": image path → (match score, where it was found). */
class FakeMatcher(var onScreen: Map<String, Pair<Double, Region>> = emptyMap()) : ImageMatcher {
    var calls = 0

    private fun find(image: Pattern, similarity: Double?): Match? {
        calls++
        val (score, at) = onScreen[image.tag] ?: return null
        return Match(at, score).takeIf { score >= (similarity ?: 0.8) }
    }

    override fun exists(region: Region, image: Pattern, timeout: Duration, similarity: Double?) = find(image, similarity) != null
    override fun findAll(region: Region, pattern: Pattern, similarity: Double?) = listOfNotNull(find(pattern, similarity))
    override fun waitVanish(region: Region, image: Pattern, timeout: Duration, similarity: Double?) = unused()
    override fun isWhite(region: Region) = unused()
    override fun isBlack(region: Region) = unused()
    override fun exists(items: Map<Pattern, Region>, timeout: Duration, similarity: Double?, requireAll: Boolean) = unused()
}

/** Only the image search MasterLocations uses; everything else must not be reached. */
class FakeApi(private val matcher: ImageMatcher) : AutomataApi {
    override fun Region.findAll(pattern: Pattern, similarity: Double?) = matcher.findAll(this, pattern, similarity)
    override fun Region.exists(image: Pattern, timeout: Duration, similarity: Double?) = matcher.exists(this, image, timeout, similarity)
    override fun Region.getPattern(tag: String) = unused()
    override fun <T> useSameSnapIn(block: () -> T) = block()
    override fun <T> useColor(block: () -> T) = block()
    override fun Duration.wait(applyMultiplier: Boolean) = unused()
    override fun Location.click(times: Int) = unused()
    override fun Region.waitVanish(image: Pattern, timeout: Duration, similarity: Double?) = unused()
    override fun Region.isWhite() = unused()
    override fun Region.isBlack() = unused()
    override fun Region.detectText(outlinedText: Boolean) = unused()
    override fun Map<Pattern, Region>.exists(timeout: Duration, similarity: Double?, requireAll: Boolean) = unused()
}

private fun unused(): Nothing = error("not used by the mapper")
