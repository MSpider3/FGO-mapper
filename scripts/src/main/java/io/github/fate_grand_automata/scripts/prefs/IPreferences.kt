package io.github.fate_grand_automata.scripts.prefs

import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.lib_automata.PlatformPrefs

// fgomapper: battle config, support, refill and other farming prefs removed
interface IPreferences {
    var gameServer: GameServer

    val useRootForScreenshots: Boolean
    val recordScreen: Boolean
    var hidePlayButton: Boolean

    val platformPrefs: PlatformPrefs
    val gestures: IGesturesPreferences

    fun isOnboardingRequired(): Boolean
    fun completedOnboarding()
}

val IPreferences.wantsMediaProjectionToken get() = !useRootForScreenshots
