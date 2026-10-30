package io.github.fate_grand_automata.scripts

import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.lib_automata.Pattern

// fgomapper: support-image and material loaders removed with the farming scripts
interface IImageLoader {
    operator fun get(img: Images, gameServer: GameServer? = null): Pattern

    fun clearImageCache()
}
