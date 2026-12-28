package com.example.runtracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.runtracker.ui.screens.AlarmsScreen
import com.example.runtracker.ui.screens.HistoryScreen
import com.example.runtracker.ui.screens.HomeScreen
import com.example.runtracker.ui.screens.RunDetailScreen
import com.example.runtracker.ui.screens.RunScreen
import com.example.runtracker.ui.screens.SettingsScreen
import com.example.runtracker.ui.screens.ToolsScreen
import com.example.runtracker.ui.theme.LocalAccent
import com.example.runtracker.ui.theme.RtColors

private const val HOME = "home"
private const val RUN = "run"
private const val HISTORY = "history"
private const val TOOLS = "tools"
private const val ALARMS = "alarms"
private const val SETTINGS = "settings"
private const val DETAIL = "run/{runId}"

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(HOME, "Home", Icons.Filled.Home),
    Tab(RUN, "Run", Icons.Filled.DirectionsRun),
    Tab(HISTORY, "History", Icons.Filled.History),
    Tab(TOOLS, "Tools", Icons.Filled.Build),
    Tab(ALARMS, "Alarms", Icons.Filled.Alarm),
)

@Composable
fun AppRoot(vm: AppVm) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val settings by vm.settings.collectAsStateWithLifecycle()
    val accent = LocalAccent.current
    val showBar = tabs.any { it.route == route }

    fun goTab(target: String) {
        nav.navigate(target) {
            popUpTo(HOME) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = RtColors.Background,
        bottomBar = {
            if (showBar) {
                NavigationBar(containerColor = RtColors.Card) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = { goTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = RtColors.Background,
                                selectedTextColor = accent,
                                indicatorColor = accent,
                                unselectedIconColor = RtColors.TextMuted,
                                unselectedTextColor = RtColors.TextMuted,
                            ),
                        )
                    }
                }
            }
        },
    ) { inner ->
        NavHost(
            navController = nav,
            startDestination = HOME,
            modifier = Modifier.padding(inner).background(RtColors.Background),
        ) {
            composable(HOME) {
                HomeScreen(
                    vm = vm,
                    onStartRun = { goTab(RUN) },
                    onOpenSettings = { nav.navigate(SETTINGS) },
                    onOpenRun = { nav.navigate("run/$it") },
                    onOpenHistory = { goTab(HISTORY) },
                )
            }
            composable(RUN) {
                RunScreen(vm = vm, onOpenRun = { nav.navigate("run/$it") })
            }
            composable(HISTORY) {
                HistoryScreen(vm = vm, onOpenRun = { nav.navigate("run/$it") })
            }
            composable(TOOLS) { ToolsScreen(vm = vm) }
            composable(ALARMS) { AlarmsScreen() }
            composable(SETTINGS) {
                SettingsScreen(vm = vm, onBack = { nav.popBackStack() })
            }
            composable(DETAIL, arguments = listOf(navArgument("runId") { type = NavType.LongType })) { backStack ->
                RunDetailScreen(
                    runId = backStack.arguments?.getLong("runId") ?: 0L,
                    vm = vm,
                    onBack = { nav.popBackStack() },
                )
            }
        }
    }
}
