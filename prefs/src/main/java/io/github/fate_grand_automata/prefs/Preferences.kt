package io.github.fate_grand_automata.prefs

import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.prefs.core.map
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fate_grand_automata.scripts.prefs.IGesturesPreferences
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.lib_automata.PlatformPrefs
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

// fgomapper: farming prefs removed along with IPreferences' farming members
class PreferencesImpl @Inject constructor(
    val prefs: PrefsCore
) : IPreferences {
    override var gameServer = GameServers.default

    override val useRootForScreenshots by prefs.useRootForScreenshots

    override val recordScreen by prefs.recordScreen

    override var hidePlayButton by prefs.hidePlayButton

    override fun isOnboardingRequired(): Boolean =
        prefs.onboardingCompletedVersion.get() < PrefsCore.CURRENT_ONBOARDING_VERSION

    override fun completedOnboarding() =
        prefs.onboardingCompletedVersion.set(PrefsCore.CURRENT_ONBOARDING_VERSION)

    override val platformPrefs = object : PlatformPrefs {
        override val debugMode by prefs.debugMode

        override val minSimilarity by prefs.minSimilarity.map { it / 100.0 }

        override val waitMultiplier by prefs.waitMultiplier
            .map { it / 100.0 }

        override val swipeMultiplier by prefs.swipeMultiplier
            .map { it / 100.0 }
    }

    override val gestures = object :
        IGesturesPreferences {
        override val clickWaitTime by prefs.clickWaitTime
            .map { it.milliseconds }

        override val clickDuration by prefs.clickDuration
            .map { it.milliseconds }

        override val clickDelay by prefs.clickDelay.map { it.milliseconds }

        override val swipeWaitTime by prefs.swipeWaitTime
            .map { it.milliseconds }

        override val swipeDuration by prefs.swipeDuration
            .map { it.milliseconds }
    }
}
