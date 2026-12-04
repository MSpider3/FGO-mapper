package io.github.fgomapper.ui

import androidx.annotation.StringRes
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.ui.LocalNavigateBack
import io.github.fate_grand_automata.ui.fine_tune.FineTuneScreen
import io.github.fgomapper.keymap.KeymapServer
import io.github.fgomapper.mapper.Screen
import io.github.fgomapper.ui.guide.GuideScreen
import io.github.fgomapper.ui.home.HomeScreen
import io.github.fgomapper.ui.keymaps.KeymapScreenDetail
import io.github.fgomapper.ui.keymaps.KeymapsScreen
import io.github.fgomapper.ui.keymaps.editInGame
import io.github.fgomapper.ui.recordings.RecordingsScreen
import io.github.fgomapper.ui.settings.LicensesScreen
import io.github.fgomapper.ui.settings.SettingsScreen
import io.github.fgomapper.ui.settings.SettingsViewModel
import io.github.fgomapper.ui.setup.SetupScreen
import io.github.fgomapper.ui.setup.setupRequired
import io.github.fgomapper.ui.theme.FgoMapperTheme
import kotlinx.serialization.Serializable

/** Content column: full width on phones, a centred 720 dp column on wide screens. */
fun Modifier.readableWidth() = fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 720.dp)

sealed interface MapperRoute : NavKey {
    @Serializable data object Setup : MapperRoute
    @Serializable data object Home : MapperRoute
    @Serializable data object Keymaps : MapperRoute
    @Serializable data class KeymapScreen(val server: String, val screen: String) : MapperRoute
    @Serializable data object Recordings : MapperRoute
    @Serializable data object Guide : MapperRoute
    @Serializable data object Settings : MapperRoute
    @Serializable data object Licenses : MapperRoute
    @Serializable data object Timing : MapperRoute
}

private enum class Tab(val route: MapperRoute, @StringRes val label: Int, val icon: ImageVector) {
    HOME(MapperRoute.Home, R.string.mapper_nav_home, Icons.Default.Home),
    KEYMAPS(MapperRoute.Keymaps, R.string.mapper_nav_keymaps, Icons.Default.Keyboard),
    RECORDINGS(MapperRoute.Recordings, R.string.mapper_nav_recordings, Icons.Default.VideoLibrary),
    GUIDE(MapperRoute.Guide, R.string.mapper_nav_guide, Icons.AutoMirrored.Filled.MenuBook),
    SETTINGS(MapperRoute.Settings, R.string.mapper_nav_settings, Icons.Default.Settings),
}

/**
 * ui-design §3: setup runs full screen until the required permissions are in place; after it a
 * bar (portrait) or rail (landscape, Waydroid) switches between the five top-level pages.
 */
@Composable
fun MapperApp() = FgoMapperTheme {
    val context = LocalContext.current
    val backStack = rememberNavBackStack(if (setupRequired(context)) MapperRoute.Setup else MapperRoute.Home)
    val tab = Tab.entries.firstOrNull { it.route == backStack.firstOrNull() }
    val select: (Tab) -> Unit = {
        backStack.clear()
        backStack.add(it.route)
    }
    val navigateBack: (() -> Unit)? = if (backStack.size > 1) {
        { backStack.removeLastOrNull() }
    } else {
        null
    }

    val content = @Composable { modifier: Modifier ->
        Box(modifier) {
            CompositionLocalProvider(LocalNavigateBack provides navigateBack) {
                NavDisplay(
                    backStack = backStack,
                    onBack = { backStack.removeLastOrNull() },
                    entryDecorators = listOf(
                        rememberSaveableStateHolderNavEntryDecorator(),
                        rememberViewModelStoreNavEntryDecorator(),
                    ),
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    popTransitionSpec = { fadeIn() togetherWith fadeOut() },
                    entryProvider = entryProvider {
                        entry<MapperRoute.Setup> {
                            SetupScreen(onDone = { select(Tab.HOME) })
                        }
                        entry<MapperRoute.Home> {
                            HomeScreen(
                                openSetup = { backStack.add(MapperRoute.Setup) },
                                openGuide = { select(Tab.GUIDE) },
                            )
                        }
                        entry<MapperRoute.Keymaps> {
                            KeymapsScreen(
                                vm = hiltViewModel(),
                                openScreen = { server, screen -> backStack.add(MapperRoute.KeymapScreen(server.key, screen.key)) },
                            )
                        }
                        entry<MapperRoute.KeymapScreen> { route ->
                            val server = KeymapServer.entries.first { it.key == route.server }
                            KeymapScreenDetail(
                                vm = hiltViewModel(),
                                server = server,
                                screen = Screen.fromKey(route.screen)!!,
                                editInGame = { editInGame(context, server) },
                            )
                        }
                        entry<MapperRoute.Recordings> { RecordingsScreen(vm = hiltViewModel()) }
                        entry<MapperRoute.Guide> { GuideScreen() }
                        entry<MapperRoute.Settings> {
                            SettingsScreen(
                                vm = hiltViewModel<SettingsViewModel>(),
                                openSetup = { backStack.add(MapperRoute.Setup) },
                                openTiming = { backStack.add(MapperRoute.Timing) },
                                openLicenses = { backStack.add(MapperRoute.Licenses) },
                            )
                        }
                        entry<MapperRoute.Licenses> { LicensesScreen() }
                        // FGA's screen: gesture durations, read by GestureExecutor through IPreferences.
                        entry<MapperRoute.Timing> { FineTuneScreen(vm = hiltViewModel()) }
                    },
                )
            }
        }
    }

    val wide = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 600.dp
    // A Surface, not a background: text outside cards needs its content colour.
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding()) {
        when {
            tab == null -> content(Modifier.fillMaxSize())
            wide -> Row {
                Rail(tab, select)
                content(Modifier.weight(1f))
            }
            else -> Column {
                content(Modifier.weight(1f))
                Bar(tab, select)
            }
        }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Rail(selected: Tab, select: (Tab) -> Unit) {
    // safeDrawingPadding above already keeps it off the system bars.
    WideNavigationRail(windowInsets = WindowInsets(0)) {
        Tab.entries.forEach {
            WideNavigationRailItem(
                selected = it == selected,
                onClick = { select(it) },
                icon = { Icon(it.icon, contentDescription = null) },
                label = { Text(stringResource(it.label)) },
                railExpanded = false,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Bar(selected: Tab, select: (Tab) -> Unit) {
    ShortNavigationBar(windowInsets = WindowInsets(0)) {
        Tab.entries.forEach {
            ShortNavigationBarItem(
                selected = it == selected,
                onClick = { select(it) },
                icon = { Icon(it.icon, contentDescription = null) },
                label = { Text(stringResource(it.label)) },
            )
        }
    }
}
