package io.github.fate_grand_automata.ui.main

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.ui.FgaScreen
import io.github.fate_grand_automata.ui.LocalNavigateBack
import io.github.fate_grand_automata.ui.fine_tune.FineTuneScreen
import io.github.fate_grand_automata.ui.more.MoreOptionsScreen
import io.github.fate_grand_automata.ui.onboarding.OnboardingScreen
import io.github.fate_grand_automata.ui.openLinkIntent
import androidx.core.net.toUri
import io.github.fgomapper.keymap.KeymapServer
import io.github.fgomapper.mapper.Screen
import io.github.fgomapper.ui.keymaps.KeymapScreenDetail
import io.github.fgomapper.ui.keymaps.KeymapsScreen
import io.github.fgomapper.ui.keymaps.editInGame
import io.github.fgomapper.ui.recordings.RecordingsScreen

// fgomapper: farming screens (battle configs, card priority, support, spam, skill maker) removed
@Composable
fun FgaApp(
    vm: MainScreenViewModel
) {
    val context = LocalContext.current
    val backStack = rememberNavBackStack(
        if (vm.prefs.isOnboardingRequired()) {
            Route.Onboarding
        } else {
            Route.Home
        }
    )

    /*
     * Anything above the start destination can be popped, so every Heading below gets a back
     * arrow; the root (Home, or Onboarding on first run) gets none.
     */
    val navigateBack: (() -> Unit)? =
        if (backStack.size > 1) {
            { backStack.removeLastOrNull() }
        } else null

    FgaScreen {
        CompositionLocalProvider(LocalNavigateBack provides navigateBack) {
            NavDisplay(
                backStack = backStack,
                onBack = { backStack.removeLastOrNull() },
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator()
                ),
                transitionSpec = {
                    // slide in from right
                    slideInHorizontally(initialOffsetX = { it }) togetherWith
                        slideOutHorizontally(targetOffsetX = { -it })
                },
                popTransitionSpec = {
                    // slide out to right
                    slideInHorizontally(initialOffsetX = { -it }) togetherWith
                        slideOutHorizontally(targetOffsetX = { it })
                },
                predictivePopTransitionSpec = {
                    // slide out to right
                    slideInHorizontally(initialOffsetX = { -it }) togetherWith
                        slideOutHorizontally(targetOffsetX = { it })
                },
                entryProvider = entryProvider {
                    entry<Route.Home> {
                        MainScreen(
                            vm = vm,
                            navigate = {
                                when (it) {
                                    MainScreenDestinations.AccessibilitySettings -> {
                                        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                        context.startActivity(intent)
                                    }

                                    MainScreenDestinations.MoreOptions -> {
                                        backStack.add(Route.MoreOptions)
                                    }

                                    // fgomapper: keymap editing
                                    MainScreenDestinations.Keymaps -> {
                                        backStack.add(Route.Keymaps)
                                    }

                                    // fgomapper: recordings (S6)
                                    MainScreenDestinations.Recordings -> {
                                        backStack.add(Route.Recordings)
                                    }

                                    MainScreenDestinations.OverlaySettings -> {
                                        val intent = Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            "package:${context.packageName}".toUri()
                                        )

                                        context.startActivity(intent)
                                    }

                                    MainScreenDestinations.Releases -> {
                                        context.openLinkIntent(R.string.link_releases)
                                    }

                                    MainScreenDestinations.TroubleshootingGuide -> {
                                        context.openLinkIntent(R.string.link_troubleshoot)
                                    }

                                    MainScreenDestinations.Discord -> {
                                        context.openLinkIntent(R.string.link_discord)
                                    }

                                    MainScreenDestinations.Donate -> {
                                        context.openLinkIntent(R.string.link_donate)
                                    }
                                }
                            }
                        )
                    }
                    entry<Route.Onboarding> {
                        OnboardingScreen(
                            vm = hiltViewModel(),
                            navigateToHome = {
                                // disables going back to onboarding from home screen
                                backStack.clear()
                                backStack.add(Route.Home)
                            }
                        )
                    }
                    entry<Route.MoreOptions> {
                        MoreOptionsScreen(
                            vm = hiltViewModel(),
                            navigateToFineTune = { backStack.add(Route.FineTune) }
                        )
                    }
                    entry<Route.FineTune> {
                        FineTuneScreen(
                            vm = hiltViewModel()
                        )
                    }
                    // fgomapper: keymap editing (S5)
                    entry<Route.Keymaps> {
                        KeymapsScreen(
                            vm = hiltViewModel(),
                            openScreen = { server, screen -> backStack.add(Route.KeymapScreen(server.key, screen.key)) }
                        )
                    }
                    // fgomapper: recordings (S6)
                    entry<Route.Recordings> {
                        RecordingsScreen(vm = hiltViewModel())
                    }
                    entry<Route.KeymapScreen> { route ->
                        val server = KeymapServer.entries.first { it.key == route.server }
                        KeymapScreenDetail(
                            vm = hiltViewModel(),
                            server = server,
                            screen = Screen.fromKey(route.screen)!!,
                            editInGame = { editInGame(context, server) }
                        )
                    }
                }
            )
        }
    }
}
