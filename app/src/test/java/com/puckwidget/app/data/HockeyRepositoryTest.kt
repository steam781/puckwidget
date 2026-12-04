package com.puckwidget.app.data

import com.puckwidget.app.data.local.HockeyLocalStore
import com.puckwidget.app.data.prefs.PreferencesStore
import com.puckwidget.app.data.prefs.UserPreferences
import com.puckwidget.app.domain.LeagueDataSource
import com.puckwidget.app.domain.LeagueDataSourceRegistry
import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.HockeyTeam
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.LiveGameUpdate
import com.puckwidget.app.domain.model.SeasonSnapshot
import com.puckwidget.app.domain.model.StandingRow
import com.puckwidget.app.domain.model.StandingZone
import com.puckwidget.app.sync.RefreshMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.Instant

class HockeyRepositoryTest {

    private val nowMs = Instant.parse("2026-12-03T18:20:00Z").toEpochMilli()

    private class FakeLocalStore : HockeyLocalStore {
        private val teams = MutableStateFlow<List<HockeyTeam>>(emptyList())
        private val games = MutableStateFlow<List<HockeyGame>>(emptyList())
        private val standings = MutableStateFlow<List<StandingRow>>(emptyList())

        override fun observeTeams(leagueId: LeagueId): Flow<List<HockeyTeam>> = teams
        override fun observeGames(leagueId: LeagueId): Flow<List<HockeyGame>> = games
        override fun observeStandings(leagueId: LeagueId): Flow<List<StandingRow>> = standings
        override suspend fun getTeams(leagueId: LeagueId) = teams.value
        override suspend fun getGames(leagueId: LeagueId) = games.value
        override suspend fun getGameById(gameId: String) = games.value.firstOrNull { it.id == gameId }
        override suspend fun getStandings(leagueId: LeagueId) = standings.value
        override suspend fun getStandingForTeam(leagueId: LeagueId, teamCode: String) =
            standings.value.firstOrNull { it.teamCode == teamCode }

        override suspend fun replaceLeagueSnapshot(
            leagueId: LeagueId,
            teams: List<HockeyTeam>,
            games: List<HockeyGame>,
            standings: List<StandingRow>
        ) {
            this.teams.value = teams
            this.games.value = games
            this.standings.value = standings
        }
    }

    private class FakePrefsStore : PreferencesStore {
        private val state = MutableStateFlow(UserPreferences())
        private val widgetTeams = mutableMapOf<Int, String>()

        override val preferencesFlow: Flow<UserPreferences> = state
        override suspend fun getPreferences(): UserPreferences = state.value
        override suspend fun setSelectedLeague(leagueId: LeagueId) {
            state.value = state.value.copy(selectedLeague = leagueId)
        }
        override suspend fun setFavoriteTeam(teamCode: String?) {
            setFavoriteTeam(state.value.selectedLeague, teamCode)
        }
        override suspend fun setFavoriteTeam(leagueId: LeagueId, teamCode: String?) {
            val next = state.value.favoriteTeamsByLeague.toMutableMap()
            if (teamCode.isNullOrBlank()) next.remove(leagueId) else next[leagueId] = teamCode.uppercase()
            state.value = state.value.copy(favoriteTeamsByLeague = next)
        }
        override suspend fun setSmartGamedayRefresh(enabled: Boolean) {
            state.value = state.value.copy(smartGamedayRefresh = enabled)
        }
        override suspend fun updateSyncMetadata(syncedAtEpochMs: Long, seasonLabel: String) {
            state.value = state.value.copy(lastSyncEpochMs = syncedAtEpochMs, seasonLabel = seasonLabel)
        }
        override suspend fun getSpotlightTeamForWidget(appWidgetId: Int): String? = widgetTeams[appWidgetId]
        override suspend fun setSpotlightTeamForWidget(appWidgetId: Int, teamCode: String) {
            widgetTeams[appWidgetId] = teamCode
        }
        override suspend fun clearSpotlightTeamForWidget(appWidgetId: Int) {
            widgetTeams.remove(appWidgetId)
        }
        override suspend fun getDashboardTabForWidget(appWidgetId: Int): String = "overview"
        override suspend fun setDashboardTabForWidget(appWidgetId: Int, tab: String) {}
        override suspend fun getCutlineModeForWidget(appWidgetId: Int): String = "playoff"
        override suspend fun setCutlineModeForWidget(appWidgetId: Int, mode: String) {}
        override suspend fun getLeagueForWidget(appWidgetId: Int): LeagueId? = null
        override suspend fun setLeagueForWidget(appWidgetId: Int, leagueId: LeagueId) {}
        override suspend fun getPinnedWidgetLeagues(): Set<LeagueId> = emptySet()
        override suspend fun clearWidgetPrefs(appWidgetId: Int) {
            widgetTeams.remove(appWidgetId)
        }
    }

    private fun sampleSnapshot() = SeasonSnapshot(
        leagueId = LeagueId.SHL,
        seasonLabel = "2026/2027",
        teams = listOf(
            HockeyTeam("FBK", LeagueId.SHL, "FBK", "Färjestad", "Färjestad BK", null),
            HockeyTeam("FHC", LeagueId.SHL, "FHC", "Frölunda", "Frölunda HC", null)
        ),
        games = listOf(
            HockeyGame(
                id = "live1",
                leagueId = LeagueId.SHL,
                roundNumber = 21,
                startTimeEpochMs = Instant.parse("2026-12-03T18:00:00Z").toEpochMilli(),
                status = GameStatus.SCHEDULED,
                homeTeamCode = "FBK",
                homeTeamName = "Färjestad",
                homeTeamLogoUrl = null,
                homeScore = null,
                awayTeamCode = "FHC",
                awayTeamName = "Frölunda",
                awayTeamLogoUrl = null,
                awayScore = null,
                period = null,
                periodClock = null,
                venueName = "Löfbergs Arena",
                overtime = false,
                shootout = false
            )
        ),
        standings = listOf(
            StandingRow(
                leagueId = LeagueId.SHL,
                rank = 1,
                teamCode = "FBK",
                teamName = "Färjestad BK",
                shortName = "Färjestad",
                logoUrl = null,
                gamesPlayed = 20,
                wins = 15,
                otWins = 3,
                otLosses = 1,
                losses = 1,
                goalsFor = 78,
                goalsAgainst = 31,
                goalDiff = 47,
                points = 52,
                zone = StandingZone.PLAYOFF_DIRECT
            )
        ),
        syncedAtEpochMs = nowMs
    )

    @Test
    fun syncLeague_enrichesLiveGameOverviewAndPersistsSnapshot() = runTest {
        val local = FakeLocalStore()
        val prefs = FakePrefsStore()
        val source = object : LeagueDataSource {
            override val leagueId = LeagueId.SHL
            override suspend fun fetchSeasonSnapshot() = sampleSnapshot()
            override suspend fun fetchLiveOverview(gameId: String) = LiveGameUpdate(
                gameId = gameId,
                status = GameStatus.LIVE,
                homeScore = 2,
                awayScore = 1,
                period = 1,
                periodClock = "17:44"
            )
            override suspend fun fetchGameDetail(gameId: String, baseGame: HockeyGame): GameDetail? = null
        }

        val repo = HockeyRepository(
            dataSourceRegistry = LeagueDataSourceRegistry(listOf(source)),
            localStore = local,
            preferencesStore = prefs,
            clockMs = { nowMs }
        )

        val result = repo.syncLeague(LeagueId.SHL)
        assertTrue(result is SyncResult.Success)
        val success = result as SyncResult.Success
        assertEquals(RefreshMode.LIVE_GAMEDAY, success.refreshDecision.mode)

        val stored = repo.getGameById("live1")!!
        assertEquals(GameStatus.LIVE, stored.status)
        assertEquals(2, stored.homeScore)
        assertEquals(1, stored.awayScore)
        assertEquals("P1 17:44", stored.livePeriodLabel())
        assertEquals("2026/2027", prefs.getPreferences().seasonLabel)
    }

    @Test
    fun syncLeague_preservesCachedDataOnNetworkFailure() = runTest {
        val local = FakeLocalStore()
        val prefs = FakePrefsStore()
        var failNext = false

        val source = object : LeagueDataSource {
            override val leagueId = LeagueId.SHL
            override suspend fun fetchSeasonSnapshot(): SeasonSnapshot {
                if (failNext) throw IOException("No network")
                return sampleSnapshot()
            }
            override suspend fun fetchLiveOverview(gameId: String): LiveGameUpdate? = null
            override suspend fun fetchGameDetail(gameId: String, baseGame: HockeyGame): GameDetail? = null
        }

        val repo = HockeyRepository(
            dataSourceRegistry = LeagueDataSourceRegistry(listOf(source)),
            localStore = local,
            preferencesStore = prefs,
            clockMs = { nowMs }
        )

        assertTrue(repo.syncLeague(LeagueId.SHL) is SyncResult.Success)
        failNext = true
        val failure = repo.syncLeague(LeagueId.SHL)
        assertTrue(failure is SyncResult.Failure)

        // Cached games & standings remain intact
        assertEquals(1, repo.getGamesSnapshot(LeagueId.SHL).size)
        assertEquals(1, repo.getStandingsSnapshot(LeagueId.SHL).size)
    }
}
