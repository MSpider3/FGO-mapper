package io.github.fate_grand_automata.prefs.core

import android.content.Context
import com.fredporciuncula.flow.preferences.Serializer
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lib_automata.Location
import javax.inject.Inject
import javax.inject.Singleton

// fgomapper: farming prefs (battle configs, support, refills, launchers) removed
@Singleton
class PrefsCore @Inject constructor(
    maker: PrefMaker,
    @param:ApplicationContext val context: Context
) {
    companion object {
        const val GAME_SERVER_AUTO_DETECT = "auto_detect"

        // increase for each changed Onboarding screen
        const val CURRENT_ONBOARDING_VERSION = 2
    }

    val onboardingCompletedVersion = maker.int("onboarding_completed_version")

    val gameServerRaw = maker.string(
        "game_server",
        GAME_SERVER_AUTO_DETECT
    )

    val useRootForScreenshots = maker.bool("use_root_screenshot")
    val recordScreen = maker.bool("record_screen")
    val hidePlayButton = maker.bool("hide_play_button")
    val debugMode = maker.bool("debug_mode")
    val autoStartService = maker.bool("auto_start_service")
    val checkForUpdates = maker.bool("check_for_updates", true)

    val minSimilarity = maker.int("min_similarity", 80)

    val waitMultiplier = maker.int("wait_multiplier", 100)

    val clickWaitTime = maker.int("click_wait_time", 300)
    val clickDuration = maker.int("click_duration", 50)
    val clickDelay = maker.int("click_delay", 10)

    val swipeWaitTime = maker.int("swipe_wait_time", 700)
    val swipeDuration = maker.int("swipe_duration", 300)
    val swipeMultiplier = maker.int("swipe_multiplier", 100)

    val playBtnLocation = maker.serialized(
        "play_btn_location",
        serializer = object : Serializer<Location> {
            override fun deserialize(serialized: String) =
                try {
                    val split = serialized.split(',')

                    Location(split[0].toInt(), split[1].toInt())
                } catch (e: Exception) {
                    Location()
                }

            override fun serialize(value: Location) =
                "${value.x},${value.y}"
        },
        default = Location()
    )

    val gameAreaMode = maker.enum("game_area_mode", GameAreaMode.Default)
    val gameOffsetLeft = maker.int("game_offset_left", 0)
    val gameOffsetTop = maker.int("game_offset_top", 0)
    val gameOffsetRight = maker.int("game_offset_right", 0)
    val gameOffsetBottom = maker.int("game_offset_bottom", 0)

    val dirRoot = maker.string("dir_root")
}
