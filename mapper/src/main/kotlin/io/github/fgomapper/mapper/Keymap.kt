package io.github.fgomapper.mapper

/**
 * A key plus held modifiers. [key] is Android's `KeyEvent.keyCodeToString` without `KEYCODE_`
 * (e.g. `SPACE`, `1`, `PAGE_DOWN`), so this module never needs Android key codes.
 */
data class KeyChord(
    val key: String,
    val ctrl: Boolean = false,
    val shift: Boolean = false,
    val alt: Boolean = false,
    val meta: Boolean = false,
) {
    /** `[CTRL+][SHIFT+][ALT+][META+]<KEY>`, the keymap file spelling. */
    override fun toString() = buildString {
        if (ctrl) append("CTRL+")
        if (shift) append("SHIFT+")
        if (alt) append("ALT+")
        if (meta) append("META+")
        append(key)
    }

    companion object {
        private val keyName = Regex("[A-Z0-9_]+")
        private val modifiers = setOf("CTRL", "SHIFT", "ALT", "META")

        /** Case-insensitive; returns null for anything that isn't a well-formed chord. */
        fun parse(text: String): KeyChord? {
            val parts = text.trim().uppercase().split('+')
            val key = parts.last()
            val mods = parts.dropLast(1)
            if (!keyName.matches(key) || key in modifiers) return null
            if (mods.toSet().size != mods.size || !modifiers.containsAll(mods)) return null
            return KeyChord(key, "CTRL" in mods, "SHIFT" in mods, "ALT" in mods, "META" in mods)
        }
    }
}

enum class Screen(val key: String) {
    GLOBAL("global"),
    BATTLE("battle"),
    CARDS("cards"),
    SERVANT_TARGET("servant_target"),
    SKILL_CONFIRM("skill_confirm"),
    STORY("story"),
    RESULT("result"),
    SUPPORT("support"),
    PARTY("party"),
    QUEST_MENU("quest_menu"),
    MENU_BAR("menu_bar"),
    MENU_LIST("menu_list"),
    SUPPORT_SETUP("support_setup"),
    GAME_OPTIONS("game_options"),
    OTHER("other");

    companion object {
        fun fromKey(key: String) = entries.firstOrNull { it.key == key }
    }
}

/** How a script-space x is measured, mirroring FGA's `xFromCenter` / `xFromRight`. */
enum class Anchor(val key: String) {
    LEFT("left"), CENTER("center"), RIGHT("right");

    companion object {
        fun fromKey(key: String) = entries.firstOrNull { it.key == key }
    }
}

enum class MapperCommand(val key: String) {
    TOGGLE_LABELS("toggle_labels"),
    TOGGLE_RECORD("toggle_record"),
    PAUSE("pause"),
    EDIT("edit"),
    TOGGLE_CURSOR("toggle_cursor"),
    TOGGLE_DETECTION("toggle_detection");

    companion object {
        fun fromKey(key: String) = entries.firstOrNull { it.key == key }
    }
}

/** Script-space point (FGA 2560×1440 game area). */
data class Point(val x: Int, val y: Int)

/** One bounded action per key press (ADR-007). */
sealed interface Action {
    val label: String?

    data class Tap(val at: Point, val anchor: Anchor = Anchor.LEFT, override val label: String? = null) : Action
    data class Swipe(val from: Point, val to: Point, val anchor: Anchor = Anchor.LEFT, override val label: String? = null) : Action
    /** 1–4 items, each a [Tap] or [Ref]. */
    data class Taps(val steps: List<Action>, override val label: String? = null) : Action
    data class Ref(val name: String, override val label: String? = null) : Action
    data class Back(override val label: String? = null) : Action
    data class Mapper(val command: MapperCommand, override val label: String? = null) : Action
}

/** A swipe, or a ref that always resolves to one: the only actions a held key repeats (input-and-keymap §2). */
val Action.isSwipe get() = this is Action.Swipe || (this is Action.Ref && name in RefResolver.swipeRefs)

class Keymap(val screens: Map<Screen, Map<KeyChord, Action>>) {
    private val bound = screens.values.flatMapTo(HashSet()) { it.keys }
    private val repeatable = screens.values.flatMapTo(HashSet()) { m -> m.filterValues { it.isSwipe }.keys }

    /** The chord bound to `mapper: pause` in `global`; it is handled even outside FGO. */
    val pauseChord: KeyChord? =
        screens[Screen.GLOBAL]?.entries?.firstOrNull { (it.value as? Action.Mapper)?.command == MapperCommand.PAUSE }?.key

    /** The chord bound to `mapper: toggle_cursor` in `global`; the key gate flips the cursor on it. */
    val cursorChord: KeyChord? =
        screens[Screen.GLOBAL]?.entries?.firstOrNull { (it.value as? Action.Mapper)?.command == MapperCommand.TOGGLE_CURSOR }?.key

    /** The screen's own binding first, then `global`. */
    fun resolve(screen: Screen, chord: KeyChord): Action? =
        screens[screen]?.get(chord) ?: screens[Screen.GLOBAL]?.get(chord)

    fun isBoundAnywhere(chord: KeyChord) = chord in bound

    /** Only swipes (or swipe refs) repeat while a key is held; screen isn't known at gate time, so any screen counts. */
    fun isRepeatable(chord: KeyChord) = chord in repeatable

    override fun equals(other: Any?) = other is Keymap && other.screens == screens
    override fun hashCode() = screens.hashCode()

    companion object {
        val EMPTY = Keymap(emptyMap())
    }
}
