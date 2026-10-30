package io.github.fate_grand_automata.util

import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.prefs.core.GameAreaMode
import io.github.fate_grand_automata.scripts.enums.GameServer

// fgomapper: string mappings for the deleted farming enums and the CN/TW/KR servers removed

val GameAreaMode.stringRes
    get() = when (this) {
        GameAreaMode.Default -> R.string.p_game_area_default
        GameAreaMode.Duo -> R.string.p_game_area_duo
        GameAreaMode.Custom -> R.string.p_game_area_custom
    }

val GameServer.stringRes
    get() = when (this) {
        is GameServer.En -> if (this.betterFgo) R.string.game_server_na_bfgo else R.string.game_server_na
        is GameServer.Jp -> if (this.betterFgo) R.string.game_server_jp_bfgo else R.string.game_server_jp
    }
