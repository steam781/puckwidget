package com.puckwidget.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.SportsHockey
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.puckwidget.app.ui.games.GameDetailScreen
import com.puckwidget.app.ui.games.GamesScreen
import com.puckwidget.app.ui.standings.StandingsScreen
import com.puckwidget.app.ui.widgets.WidgetsSettingsScreen

private enum class TopDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    GAMES("games", "Games", Icons.Default.SportsHockey),
    STANDINGS("standings", "Standings", Icons.Default.FormatListNumbered),
    WIDGETS("widgets", "Widgets", Icons.Default.Widgets)
}

@Composable
fun HockeyApp(
    deepLinkRoute: String?,
    onDeepLinkConsumed: () -> Unit,
    viewModel: HockeyViewModel = viewModel()
) {
    val navController = rememberNavController()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val games by viewModel.games.collectAsStateWithLifecycle()
    val standings by viewModel.standings.collectAsStateWithLifecycle()
    val liveStandings by viewModel.liveStandings.collectAsStateWithLifecycle()
    val teams by viewModel.teams.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val syncError by viewModel.syncError.collectAsStateWithLifecycle()
    val gameDetailState by viewModel.gameDetailState.collectAsStateWithLifecycle()

    LaunchedEffect(deepLinkRoute) {
        if (!deepLinkRoute.isNullOrBlank()) {
            navController.navigate(deepLinkRoute) {
                launchSingleTop = true
            }
            onDeepLinkConsumed()
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = TopDestination.entries.any { it.route == currentRoute }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    TopDestination.entries.forEach { dest ->
                        NavigationBarItem(
                            selected = currentRoute == dest.route,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopDestination.GAMES.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(TopDestination.GAMES.route) {
                GamesScreen(
                    games = games,
                    preferences = preferences,
                    availableLeagues = viewModel.availableLeagues,
                    selectedFilter = selectedFilter,
                    isRefreshing = isRefreshing,
                    syncError = syncError,
                    onSelectLeague = viewModel::setSelectedLeague,
                    onSelectFilter = viewModel::selectFilter,
                    onRefresh = viewModel::syncNow,
                    onGameClick = { gameId ->
                        navController.navigate("game/$gameId")
                    }
                )
            }

            composable(TopDestination.STANDINGS.route) {
                StandingsScreen(
                    officialStandings = standings,
                    liveStandings = liveStandings,
                    preferences = preferences,
                    availableLeagues = viewModel.availableLeagues,
                    isRefreshing = isRefreshing,
                    onSelectLeague = viewModel::setSelectedLeague,
                    onRefresh = viewModel::syncNow,
                    onToggleFavoriteTeam = { code ->
                        val league = preferences.selectedLeague
                        val next = if (preferences.favoriteTeamFor(league).equals(code, ignoreCase = true)) {
                            null
                        } else {
                            code
                        }
                        viewModel.setFavoriteTeam(league, next)
                    }
                )
            }

            composable(TopDestination.WIDGETS.route) {
                WidgetsSettingsScreen(
                    games = games,
                    liveStandings = liveStandings,
                    teams = teams,
                    preferences = preferences,
                    availableLeagues = viewModel.availableLeagues,
                    isRefreshing = isRefreshing,
                    onSelectFavoriteTeam = { code ->
                        viewModel.setFavoriteTeam(preferences.selectedLeague, code)
                    },
                    onSelectLeague = viewModel::setSelectedLeague,
                    onToggleSmartRefresh = viewModel::setSmartGamedayRefresh,
                    onSyncNow = viewModel::syncNow
                )
            }

            composable(
                route = "game/{gameId}",
                arguments = listOf(navArgument("gameId") { type = NavType.StringType })
            ) { entry ->
                val gameId = entry.arguments?.getString("gameId").orEmpty()
                LaunchedEffect(gameId) {
                    if (gameId.isNotBlank()) {
                        viewModel.loadGameDetail(gameId)
                    }
                }
                GameDetailScreen(
                    state = gameDetailState,
                    onRequestGoalReplay = viewModel::loadGoalReplay,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
