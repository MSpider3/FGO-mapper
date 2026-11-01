package io.github.fate_grand_automata.ui.main

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** The destinations of the [FgaApp] navigation graph. */
sealed interface Route : NavKey {
    // fgomapper: battle config, card priority, preferred support and spam routes removed
    @Serializable
    data object Home : Route

    @Serializable
    data object Onboarding : Route

    @Serializable
    data object MoreOptions : Route

    @Serializable
    data object FineTune : Route

    // fgomapper: keymap editing (S5); keys are KeymapServer.key and Screen.key
    @Serializable
    data object Keymaps : Route

    @Serializable
    data class KeymapScreen(val server: String, val screen: String) : Route

    // fgomapper: recordings (S6)
    @Serializable
    data object Recordings : Route
}
