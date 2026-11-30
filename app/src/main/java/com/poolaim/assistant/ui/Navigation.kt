package com.poolaim.assistant.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.poolaim.assistant.ui.screens.BankShotScreen
import com.poolaim.assistant.ui.screens.BeginnerModeScreen
import com.poolaim.assistant.ui.screens.CueBallControlScreen
import com.poolaim.assistant.ui.screens.HistoryScreen
import com.poolaim.assistant.ui.screens.HomeScreen
import com.poolaim.assistant.ui.screens.ImageImportScreen
import com.poolaim.assistant.ui.screens.MediumModeScreen
import com.poolaim.assistant.ui.screens.PositionPlayScreen
import com.poolaim.assistant.ui.screens.PracticeTableScreen
import com.poolaim.assistant.ui.screens.PrecisionAimScreen
import com.poolaim.assistant.ui.screens.ProfileScreen
import com.poolaim.assistant.ui.screens.SafetyListScreen
import com.poolaim.assistant.ui.screens.SafetyScenarioScreen
import com.poolaim.assistant.ui.screens.SavedShotsScreen
import com.poolaim.assistant.ui.screens.ScenarioScreen
import com.poolaim.assistant.ui.screens.SettingsScreen
import com.poolaim.assistant.ui.screens.ShotSelectionScreen

object Routes {
    const val HOME = "home"
    const val TABLE = "table"
    const val BEGINNER = "beginner"
    const val MEDIUM = "medium"
    const val PRECISION = "precision"
    const val BANK = "bank"
    const val CUE_BALL = "cueball"
    const val POSITION = "position"
    const val SELECTION = "selection"
    const val SAFETY = "safety"
    const val SAFETY_SCENARIO = "safety/{id}"
    const val SCENARIO = "scenario/{id}"
    const val SAVED = "saved"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val PROFILE = "profile"
    const val IMPORT = "import"
    fun scenario(id: String) = "scenario/$id"
    fun safety(id: String) = "safety/$id"
}

private data class TopLevel(val route: String, val label: String, val icon: ImageVector)

private val topLevel = listOf(
    TopLevel(Routes.HOME, "Home", Icons.Default.Home),
    TopLevel(Routes.TABLE, "Table", Icons.Default.PlayArrow),
    TopLevel(Routes.SAVED, "Library", Icons.Default.List),
    TopLevel(Routes.PROFILE, "Profile", Icons.Default.AccountCircle),
)

/** Shared flag so the practice table can request full-screen (hides the bottom bar). */
class FullscreenState { var enabled by mutableStateOf(false) }

@Composable
fun PoolAimRoot(vm: AppViewModel = viewModel()) {
    val nav = rememberNavController()
    val fullscreen = remember { FullscreenState() }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (!fullscreen.enabled) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                topLevel.forEach { item ->
                    val selected = route == item.route || (item.route == Routes.SAVED && route == Routes.HISTORY)
                    NavigationBarItem(
                        selected = selected,
                        onClick = { nav.navigateTopLevel(item.route) },
                        icon = { Icon(item.icon, contentDescription = null) },
                        label = { Text(item.label) },
                        modifier = Modifier.testTag("nav_${item.route}"),
                    )
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = Routes.HOME, modifier = Modifier.padding(padding)) {
            val back: () -> Unit = { nav.popBackStack() }
            composable(Routes.HOME) { HomeScreen(vm, onNavigate = { nav.navigate(it) }) }
            composable(Routes.TABLE) { PracticeTableScreen(vm, fullscreen, onBack = null, onNavigate = { nav.navigate(it) }) }
            composable(Routes.BEGINNER) { BeginnerModeScreen(vm, back, onNavigate = { nav.navigate(it) }) }
            composable(Routes.MEDIUM) { MediumModeScreen(vm, back, onNavigate = { nav.navigate(it) }) }
            composable(Routes.PRECISION) { PrecisionAimScreen(vm, back) }
            composable(Routes.BANK) { BankShotScreen(vm, back) }
            composable(Routes.CUE_BALL) { CueBallControlScreen(vm, back) }
            composable(Routes.POSITION) { PositionPlayScreen(vm, back) }
            composable(Routes.SELECTION) { ShotSelectionScreen(vm, back) }
            composable(Routes.SAFETY) { SafetyListScreen(vm, back, onOpen = { nav.navigate(Routes.safety(it)) }) }
            composable(Routes.SAFETY_SCENARIO) { e -> SafetyScenarioScreen(vm, e.arguments?.getString("id").orEmpty(), back) }
            composable(Routes.SCENARIO) { e -> ScenarioScreen(vm, e.arguments?.getString("id").orEmpty(), back) }
            composable(Routes.SAVED) {
                SavedShotsScreen(vm, onOpenHistory = { nav.navigate(Routes.HISTORY) }, onOpenTable = { nav.navigateTopLevel(Routes.TABLE) })
            }
            composable(Routes.HISTORY) { HistoryScreen(vm, back) }
            composable(Routes.SETTINGS) { SettingsScreen(vm, back) }
            composable(Routes.PROFILE) { ProfileScreen(vm, onOpenSettings = { nav.navigate(Routes.SETTINGS) }) }
            composable(Routes.IMPORT) { ImageImportScreen(vm, back, onApplied = { nav.navigateTopLevel(Routes.TABLE) }) }
        }
    }
}

fun NavHostController.navigateTopLevel(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
