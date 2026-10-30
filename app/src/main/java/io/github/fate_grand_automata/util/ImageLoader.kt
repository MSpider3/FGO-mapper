package io.github.fate_grand_automata.util

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.fate_grand_automata.imaging.DroidCvPattern
import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.lib_automata.ColorManager
import io.github.lib_automata.Pattern
import javax.inject.Inject

// fgomapper: support-image and material loading removed with the farming scripts
class ImageLoader @Inject constructor(
    val prefs: IPreferences,
    @param:ApplicationContext val context: Context,
    private val colorManager: ColorManager
) : IImageLoader {
    private fun createPattern(gameServer: GameServer, FileName: String): Pattern {
        val gameServerPath = gameServer.simple
        val filePath = "$gameServerPath/$FileName"

        val assets = context.assets

        // load image from En by default or from current game server if a custom image exists
        val gameServerWithImage = if (assets.list(gameServerPath)?.contains(FileName) == true) {
            gameServerPath
        } else GameServers.default.simple

        val inputStream = assets.open("$gameServerWithImage/${FileName}")

        inputStream.use {
            return DroidCvPattern(it, colorManager.isColor, filePath)
        }
    }

    private data class CacheKey(val name: String, val gameServer: GameServer?, val isColor: Boolean)

    private fun key(name: String, gameServer: GameServer? = null) = CacheKey(name, gameServer, colorManager.isColor)

    private var currentGameServer: GameServer = GameServers.default
    private var regionCachedPatterns = mutableMapOf<CacheKey, Pattern>()

    override operator fun get(img: Images, gameServer: GameServer?): Pattern = synchronized(regionCachedPatterns) {
        val path = img.path

        val server = prefs.gameServer

        // Reload Patterns on Server change
        if (currentGameServer != server) {
            clearImageCache()

            currentGameServer = server
        }

        return regionCachedPatterns.getOrPut(key(path, gameServer)) {
            loadPatternWithFallback(path, gameServer)
        }
    }

    /**
     * When image is not available for the current server, use the image from NA server.
     */
    private fun loadPatternWithFallback(path: String, gameServer: GameServer?): Pattern {
        return createPattern(gameServer ?: currentGameServer, path)
    }

    override fun clearImageCache() = synchronized(regionCachedPatterns) {
        for (pattern in regionCachedPatterns.values) {
            pattern.close()
        }

        regionCachedPatterns.clear()
    }
}
