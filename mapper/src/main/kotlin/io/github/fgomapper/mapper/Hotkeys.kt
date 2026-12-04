package io.github.fgomapper.mapper

/** Returns the global key chord bound to [command], or null if unbound. */
fun Keymap.hotkeyOf(command: MapperCommand): KeyChord? =
    screens[Screen.GLOBAL]
        ?.entries
        ?.firstOrNull { (_, action) -> action is Action.Mapper && action.command == command }
        ?.key

/**
 * Replaces the [Screen.GLOBAL] binding for [command] with [newChord], removing any previous global
 * chord that triggered the same [command] while preserving any custom label on it.
 */
fun Keymap.withHotkey(command: MapperCommand, newChord: KeyChord): Keymap {
    val global = LinkedHashMap(screens[Screen.GLOBAL].orEmpty())
    val existing = global.entries.firstOrNull { (_, action) -> action is Action.Mapper && action.command == command }
    val label = existing?.value?.label
    global.entries.removeAll { (chord, action) ->
        action is Action.Mapper && action.command == command && chord != newChord
    }
    global[newChord] = Action.Mapper(command, label = label)
    return withScreen(Screen.GLOBAL, global)
}
