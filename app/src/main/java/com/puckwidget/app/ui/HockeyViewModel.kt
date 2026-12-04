package com.puckwidget.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.puckwidget.app.appContainer
import com.puckwidget.app.data.SyncResult
import com.puckwidget.app.data.prefs.UserPreferences
import com.puckwidget.app.domain.LiveStandingsCalculator
import com.puckwidget.app.domain.LiveStandingsResult
import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.HockeyTeam
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.StandingRow
import com.puckwidget.app.sync.SyncScheduler
import com.puckwidget.app.widget.WidgetUpdater
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class GamesFilter(val label: String) {
    MATCHDAY("Matchday"),
    UPCOMING("Upcoming"),
    RESULTS("Results"),
    MY_TEAM("My Team")
}

data class GameDetailUiState(
    val isLoading: Boolean = true,
    val detail: GameDetail? = null,
    val error: String? = null,
    val goalReplays: Map<String, com.puckwidget.app.domain.model.GoalTrackingReplay> = emptyMap(),
    val loadingReplayEventId: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class HockeyViewModel(application: Application) : AndroidViewModel(application) {

    private val container = application.appContainer
    private val repository = container.repository
    private val prefsRepo = container.preferencesRepository

    val preferences: StateFlow<UserPreferences> = repository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    val games: StateFlow<List<HockeyGame>> = preferences
        .flatMapLatest { repository.observeGames(it.selectedLeague) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val standings: StateFlow<List<StandingRow>> = preferences
        .flatMapLatest { repository.observeStandings(it.selectedLeague) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val liveStandings: StateFlow<LiveStandingsResult> = combine(standings, games) { table, matchList ->
        LiveStandingsCalculator.compute(table, matchList)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        LiveStandingsResult(emptyList(), isLiveActive = false, liveGamesCount = 0)
    )

    val teams: StateFlow<List<HockeyTeam>> = preferences
        .flatMapLatest { repository.observeTeams(it.selectedLeague) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selectedFilter = MutableStateFlow(GamesFilter.MATCHDAY)
    val selectedFilter: StateFlow<GamesFilter> = _selectedFilter.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    private val _gameDetailState = MutableStateFlow(GameDetailUiState())
    val gameDetailState: StateFlow<GameDetailUiState> = _gameDetailState.asStateFlow()

    private val _teamProfileState = MutableStateFlow(TeamProfileUiState())
    val teamProfileState: StateFlow<TeamProfileUiState> = _teamProfileState.asStateFlow()

    val availableLeagues: List<LeagueId> = repository.availableLeagues()

    init {
        viewModelScope.launch {
            val prefs = prefsRepo.getPreferences()
            val cachedGames = repository.getGamesSnapshot(prefs.selectedLeague)
            val stale = System.currentTimeMillis() - prefs.lastSyncEpochMs > 5 * 60_000L
            if (cachedGames.isEmpty() || stale) {
                syncNow()
            }
        }
    }

    fun selectFilter(filter: GamesFilter) {
        _selectedFilter.value = filter
    }

    fun syncNow() {
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            _syncError.value = null
            val prefs = prefsRepo.getPreferences()
            when (val result = repository.syncLeague(prefs.selectedLeague)) {
                is SyncResult.Success -> {
                    container.teamLogoCache.prefetchLogos(result.teams)
                    WidgetUpdater.updateAllWidgets(getApplication())
                    SyncScheduler.scheduleBasedOnDecision(getApplication(), result.refreshDecision)
                }
                is SyncResult.Failure -> {
                    _syncError.value = result.errorMessage
                }
            }
            _isRefreshing.value = false
        }
    }

    fun setFavoriteTeam(teamCode: String?) {
        setFavoriteTeam(preferences.value.selectedLeague, teamCode)
    }

    fun setFavoriteTeam(leagueId: LeagueId, teamCode: String?) {
        viewModelScope.launch {
            prefsRepo.setFavoriteTeam(leagueId, teamCode)
            WidgetUpdater.updateAllWidgets(getApplication())
        }
    }

    fun setSelectedLeague(leagueId: LeagueId) {
        viewModelScope.launch {
            val currentPrefs = prefsRepo.getPreferences()
            if (_selectedFilter.value == GamesFilter.MY_TEAM && currentPrefs.favoriteTeamFor(leagueId) == null) {
                _selectedFilter.value = GamesFilter.MATCHDAY
            }
            prefsRepo.setSelectedLeague(leagueId)
            syncNow()
        }
    }

    fun setSmartGamedayRefresh(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setSmartGamedayRefresh(enabled)
            val currentGames = games.value
            val decision = com.puckwidget.app.sync.SmartRefreshPolicy.evaluate(
                games = currentGames,
                nowEpochMs = System.currentTimeMillis(),
                smartRefreshEnabled = enabled
            )
            SyncScheduler.scheduleBasedOnDecision(getApplication(), decision)
        }
    }

    fun loadGameDetail(gameId: String, leagueId: LeagueId? = null) {
        viewModelScope.launch {
            _gameDetailState.value = GameDetailUiState(isLoading = true)
            val league = leagueId ?: prefsRepo.getPreferences().selectedLeague
            val detail = repository.loadGameDetail(gameId, league)
            if (detail != null) {
                _gameDetailState.value = GameDetailUiState(isLoading = false, detail = detail)
            } else {
                _gameDetailState.value = GameDetailUiState(
                    isLoading = false,
                    error = "Game details not found"
                )
            }
        }
    }

    fun loadTeamProfile(leagueId: LeagueId, teamCode: String) {
        viewModelScope.launch {
            _teamProfileState.value = TeamProfileUiState(isLoading = true)
            val profile = repository.loadTeamProfile(leagueId, teamCode)
            if (profile != null) {
                _teamProfileState.value = TeamProfileUiState(isLoading = false, profile = profile)
            } else {
                _teamProfileState.value = TeamProfileUiState(
                    isLoading = false,
                    error = "Unable to load profile for $teamCode"
                )
            }
        }
    }

    fun loadGoalReplay(event: com.puckwidget.app.domain.model.PlayByPlayEvent) {
        val current = _gameDetailState.value
        val game = current.detail?.game ?: return
        if (event.trackingReplayUrl.isNullOrBlank()) return
        if (event.id in current.goalReplays || current.loadingReplayEventId == event.id) return

        viewModelScope.launch {
            _gameDetailState.value = _gameDetailState.value.copy(loadingReplayEventId = event.id)
            val replay = repository.loadGoalReplay(game, event)
            val latest = _gameDetailState.value
            _gameDetailState.value = latest.copy(
                goalReplays = if (replay != null) latest.goalReplays + (event.id to replay) else latest.goalReplays,
                loadingReplayEventId = if (latest.loadingReplayEventId == event.id) null else latest.loadingReplayEventId
            )
        }
    }
}

data class TeamProfileUiState(
    val isLoading: Boolean = true,
    val profile: com.puckwidget.app.domain.model.TeamProfile? = null,
    val error: String? = null
)
