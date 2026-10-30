package io.github.fate_grand_automata.scripts.enums

private const val betterFgoSuffix = " BFGO"

sealed class GameServer constructor(val simple: String, val betterFgo: Boolean = false) {
    sealed class En constructor(betterFgo: Boolean = false) : GameServer("En", betterFgo) {
        object Original : En()
        object BetterFGO : En(true)
    }

    sealed class Jp constructor(betterFgo: Boolean = false) : GameServer("Jp", betterFgo) {
        object Original : Jp()
        object BetterFGO : Jp(true)
    }

    // fgomapper: CN, TW and KR removed, FGO Mapper is EN + JP only

    fun serialize(): String = simple + (if (betterFgo) betterFgoSuffix else "")

    override fun toString(): String = serialize()
}

/**
 * The servers the app knows about, in the order they are offered to the user.
 *
 * Kept out of [GameServer] itself: naming a subclass from that class's own initializer reads it
 * while it is still being created, whenever a subclass is what triggered the initializer.
 */
object GameServers {
    // Widened on purpose - inference would pin this to the type of the one object it holds
    val default: GameServer = GameServer.En.Original

    val values = listOf(
        GameServer.En.Original,
        GameServer.En.BetterFGO,
        GameServer.Jp.Original,
        GameServer.Jp.BetterFGO
    )

    private val packagesByServer = mapOf(
        GameServer.En.Original to listOf("com.aniplex.fategrandorder.en"),
        GameServer.En.BetterFGO to listOf("io.rayshift.betterfgo.en"),
        GameServer.Jp.Original to listOf("com.aniplex.fategrandorder"),
        GameServer.Jp.BetterFGO to listOf("io.rayshift.betterfgo")
    )

    val packageNames = packagesByServer
        .flatMap { (server, packages) -> packages.map { it to server } }
        .toMap()

    private val serializedValues = values.associateBy { it.serialize() }

    /**
     * Maps an APK package name to the corresponding [GameServer].
     */
    fun fromPackageName(packageName: String): GameServer? = packageNames[packageName]

    fun deserialize(value: String): GameServer? = serializedValues[value]
}
