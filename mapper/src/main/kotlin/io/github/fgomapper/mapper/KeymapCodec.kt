package io.github.fgomapper.mapper

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Message is `<json path>: <problem>`, e.g. `screens.battle.SHIFT+1: exactly one of … required`. */
class KeymapException(message: String) : Exception(message)

/**
 * Keymap JSON (docs/input-and-keymap.md §4). Decoding is all-or-nothing: the first problem
 * throws [KeymapException] and nothing is returned.
 */
object KeymapCodec {
    const val VERSION = 1
    private const val SCRIPT_WIDTH = 2560
    private const val SCRIPT_HEIGHT = 1440
    private val actionKinds = listOf("tap", "swipe", "taps", "ref", "back", "mapper")
    private val refName = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*")
    private val pretty = Json { prettyPrint = true }

    fun decode(text: String): Keymap {
        val root = try {
            Json.parseToJsonElement(text)
        } catch (e: SerializationException) {
            // The parser's own message carries the character offset and path.
            throw KeymapException(e.message ?: "invalid JSON")
        }.obj("")
        (root.keys - setOf("version", "screens")).firstOrNull()?.let { fail(it, "unknown field") }
        val version = root["version"]?.int("version") ?: fail("version", "required")
        if (version != VERSION) fail("version", "unsupported version $version (expected $VERSION)")
        val screensJson = root["screens"]?.obj("screens") ?: fail("screens", "required")

        val screens = LinkedHashMap<Screen, Map<KeyChord, Action>>()
        for ((screenKey, bindingsJson) in screensJson) {
            val path = "screens.$screenKey"
            val screen = Screen.fromKey(screenKey) ?: fail(path, "unknown screen")
            val bindings = LinkedHashMap<KeyChord, Action>()
            for ((chordText, actionJson) in bindingsJson.obj(path)) {
                val chordPath = "$path.$chordText"
                val chord = KeyChord.parse(chordText) ?: fail(chordPath, "bad key chord")
                if (chord in bindings) fail(chordPath, "duplicate of $chord")
                bindings[chord] = action(chordPath, actionJson, inTaps = false)
            }
            screens[screen] = bindings
        }
        return Keymap(screens)
    }

    fun encode(keymap: Keymap): String = pretty.encodeToString(JsonObject.serializer(), buildJsonObject {
        put("version", VERSION)
        putJsonObject("screens") {
            for ((screen, bindings) in keymap.screens) putJsonObject(screen.key) {
                for ((chord, action) in bindings) put(chord.toString(), encodeAction(action))
            }
        }
    })

    /** One action as compact JSON, e.g. `{"tap":[0,720],"anchor":"center"}` (also used in logs). */
    fun encodeAction(action: Action): JsonObject = buildJsonObject {
        when (action) {
            is Action.Tap -> {
                put("tap", point(action.at))
                if (action.anchor != Anchor.LEFT) put("anchor", action.anchor.key)
            }
            is Action.Swipe -> {
                put("swipe", buildJsonArray { add(point(action.from)); add(point(action.to)) })
                if (action.anchor != Anchor.LEFT) put("anchor", action.anchor.key)
            }
            is Action.Taps -> put("taps", JsonArray(action.steps.map(::encodeAction)))
            is Action.Ref -> put("ref", action.name)
            is Action.Back -> put("back", true)
            is Action.Mapper -> put("mapper", action.command.key)
        }
        action.label?.let { put("label", it) }
    }

    private fun point(p: Point) = buildJsonArray { add(JsonPrimitive(p.x)); add(JsonPrimitive(p.y)) }

    private fun action(path: String, json: JsonElement, inTaps: Boolean): Action {
        val o = json.obj(path)
        val kind = o.keys.filter { it in actionKinds }.singleOrNull()
            ?: fail(path, "exactly one of ${actionKinds.joinToString()} required")
        if (inTaps && kind != "tap" && kind != "ref") fail(path, "taps items must be tap or ref")
        val allowed = buildSet {
            add(kind)
            if (kind == "tap" || kind == "swipe") add("anchor")
            if (!inTaps) add("label")
        }
        (o.keys - allowed).firstOrNull()?.let { fail("$path.$it", "not allowed here") }

        val anchor = o["anchor"]?.let { Anchor.fromKey(it.str("$path.anchor")) ?: fail("$path.anchor", "expected left, center or right") }
            ?: Anchor.LEFT
        val label = o["label"]?.str("$path.label")
        val value = o.getValue(kind)
        val p = "$path.$kind"
        return when (kind) {
            "tap" -> Action.Tap(point(p, value, anchor), anchor, label)
            "swipe" -> {
                val ends = value.array(p, 2)
                Action.Swipe(point("$p[0]", ends[0], anchor), point("$p[1]", ends[1], anchor), anchor, label)
            }
            "taps" -> {
                val items = value as? JsonArray ?: fail(p, "expected an array")
                if (items.size !in 1..4) fail(p, "1 to 4 items required")
                Action.Taps(items.mapIndexed { i, item -> action("$p[$i]", item, inTaps = true) }, label)
            }
            "ref" -> Action.Ref(value.str(p).also { if (!refName.matches(it)) fail(p, "bad ref name") }, label)
            "back" -> {
                if (value !is JsonPrimitive || value.isString || value.booleanOrNull != true) fail(p, "must be true")
                Action.Back(label)
            }
            else -> Action.Mapper(MapperCommand.fromKey(value.str(p)) ?: fail(p, "unknown command"), label)
        }
    }

    private fun point(path: String, json: JsonElement, anchor: Anchor): Point {
        val xy = json.array(path, 2)
        val x = xy[0].int("$path[0]")
        val y = xy[1].int("$path[1]")
        if (anchor == Anchor.LEFT && x !in 0..SCRIPT_WIDTH) fail("$path[0]", "x must be 0..$SCRIPT_WIDTH without a center/right anchor")
        if (y !in 0..SCRIPT_HEIGHT) fail("$path[1]", "y must be 0..$SCRIPT_HEIGHT")
        return Point(x, y)
    }

    private fun fail(path: String, message: String): Nothing =
        throw KeymapException(if (path.isEmpty()) message else "$path: $message")

    private fun JsonElement.obj(path: String) = this as? JsonObject ?: fail(path, "expected an object")

    private fun JsonElement.array(path: String, size: Int): JsonArray =
        (this as? JsonArray)?.takeIf { it.size == size } ?: fail(path, "expected an array of $size")

    private fun JsonElement.int(path: String): Int =
        (this as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: fail(path, "expected an integer")

    private fun JsonElement.str(path: String): String =
        (this as? JsonPrimitive)?.takeIf { it.isString }?.content ?: fail(path, "expected a string")
}
