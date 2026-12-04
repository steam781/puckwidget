package com.puckwidget.app.data

import com.puckwidget.app.data.local.HockeyLocalStore
import com.puckwidget.app.data.prefs.PreferencesStore
import com.puckwidget.app.data.prefs.UserPreferences
import com.puckwidget.app.domain.LeagueDataSourceRegistry
import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.HockeyTeam
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.StandingRow
import com.puckwidget.app.sync.RefreshDecision
import com.puckwidget.app.sync.SmartRefreshPolicy
import kotlinx.coroutines.flow.Flow

sealed interface SyncResult {
    data class Success(
        val leagueId: LeagueId,
        val gamesCount: Int,
        val standingsCount: Int,
        val teams: List<HockeyTeam>,
        val refreshDecision: RefreshDecision
    ) : SyncResult

    data class Failure(
        val leagueId: LeagueId,
        val errorMessage: String
    ) : SyncResult
}

class HockeyRepository(
    private val dataSourceRegistry: LeagueDataSourceRegistry,
    private val localStore: HockeyLocalStore,
    val preferencesStore: PreferencesStore,
    private val clockMs: () -> Long = System::currentTimeMillis
) {

    val preferencesFlow: Flow<UserPreferences> = preferencesStore.preferencesFlow

    fun availableLeagues(): List<LeagueId> = dataSourceRegistry.availableLeagues()

    fun observeTeams(leagueId: LeagueId): Flow<List<HockeyTeam>> = localStore.observeTeams(leagueId)

    fun observeGames(leagueId: LeagueId): Flow<List<HockeyGame>> = localStore.observeGames(leagueId)

    fun observeStandings(leagueId: LeagueId): Flow<List<StandingRow>> =
        localStore.observeStandings(leagueId)

    suspend fun getGamesSnapshot(leagueId: LeagueId): List<HockeyGame> =
        localStore.getGames(leagueId)

    suspend fun getStandingsSnapshot(leagueId: LeagueId): List<StandingRow> =
        localStore.getStandings(leagueId)

    suspend fun getTeamsSnapshot(leagueId: LeagueId): List<HockeyTeam> =
        localStore.getTeams(leagueId)

    suspend fun getStandingForTeam(leagueId: LeagueId, teamCode: String): StandingRow? =
        localStore.getStandingForTeam(leagueId, teamCode)

    suspend fun getGameById(gameId: String): HockeyGame? = localStore.getGameById(gameId)

    /**
     * Fetches the latest season schedule + standings from the configured [LeagueDataSource],
     * enriches any games within the active gameday window with live period & clock data,
     * persists atomically to Room, and computes the next smart refresh cadence.
     * Existing cached Room data is preserved if the network request fails.
     */
    suspend fun syncLeague(leagueId: LeagueId): SyncResult {
        return try {
            val dataSource = dataSourceRegistry.get(leagueId)
            val snapshot = dataSource.fetchSeasonSnapshot()
            val nowMs = clockMs()

            val gamesNeedingLive = SmartRefreshPolicy.findGamesNeedingLiveOverview(
                games = snapshot.games,
                nowEpochMs = nowMs
            )

            val enrichedGames = if (gamesNeedingLive.isEmpty()) {
                snapshot.games
            } else {
                val liveById = gamesNeedingLive.mapNotNull { candidate ->
                    dataSource.fetchLiveOverview(candidate.id)?.let { candidate.id to it }
                }.toMap()

                snapshot.games.map { game ->
                    val update = liveById[game.id]
                    if (update != null) {
                        game.copy(
                            status = update.status,
                            homeScore = update.homeScore,
                            awayScore = update.awayScore,
                            period = update.period,
                            periodClock = update.periodClock
                        )
                    } else {
                        game
                    }
                }
            }

            localStore.replaceLeagueSnapshot(
                leagueId = leagueId,
                teams = snapshot.teams,
                games = enrichedGames,
                standings = snapshot.standings
            )

            preferencesStore.updateSyncMetadata(
                syncedAtEpochMs = nowMs,
                seasonLabel = snapshot.seasonLabel
            )

            val prefs = preferencesStore.getPreferences()
            val decision = SmartRefreshPolicy.evaluate(
                games = enrichedGames,
                nowEpochMs = nowMs,
                smartRefreshEnabled = prefs.smartGamedayRefresh
            )

            SyncResult.Success(
                leagueId = leagueId,
                gamesCount = enrichedGames.size,
                standingsCount = snapshot.standings.size,
                teams = snapshot.teams,
                refreshDecision = decision
            )
        } catch (e: Exception) {
            SyncResult.Failure(
                leagueId = leagueId,
                errorMessage = e.message ?: "Failed to sync ${leagueId.displayName}"
            )
        }
    }

    suspend fun loadGameDetail(gameId: String, leagueId: LeagueId? = null): GameDetail? {
        val game = if (leagueId != null) {
            localStore.getGameByLeagueAndId(leagueId, gameId)
        } else {
            localStore.getGameById(gameId)
        } ?: return null
        val source = dataSourceRegistry.get(game.leagueId)
        val rawDetail = source.fetchGameDetail(gameId, game) ?: GameDetail(
            game = game,
            periods = emptyList(),
            headToHeadStats = emptyList(),
            topScorers = emptyList(),
            rinkStandard = game.leagueId.rinkStandard,
            capabilities = source.capabilities
        )
        val allGames = localStore.getGames(game.leagueId)
        val standings = localStore.getStandings(game.leagueId)
        val summary = com.puckwidget.app.domain.GameInsightsGenerator.generate(
            detail = rawDetail,
            allGames = allGames,
            standings = standings
        )
        return rawDetail.copy(
            afterGameSummary = summary,
            rinkStandard = game.leagueId.rinkStandard,
            capabilities = source.capabilities
        )
    }

    suspend fun loadGoalReplay(
        game: HockeyGame,
        event: com.puckwidget.app.domain.model.PlayByPlayEvent
    ): com.puckwidget.app.domain.model.GoalTrackingReplay? {
        val source = dataSourceRegistry.get(game.leagueId)
        return runCatching { source.fetchGoalReplay(game.id, event, game) }.getOrNull()
    }

    suspend fun loadTeamProfile(
        leagueId: LeagueId,
        teamCode: String
    ): com.puckwidget.app.domain.model.TeamProfile? {
        val teams = localStore.getTeams(leagueId)
        val standings = localStore.getStandings(leagueId)
        val games = localStore.getGames(leagueId)
        val nowMs = clockMs()

        val liveStandings = com.puckwidget.app.domain.LiveStandingsCalculator.compute(standings, games)
        val standingRow = liveStandings.rows.firstOrNull {
            it.row.teamCode.equals(teamCode, ignoreCase = true)
        }
        val team = teams.firstOrNull { it.code.equals(teamCode, ignoreCase = true) }
            ?: standingRow?.row?.let { row ->
                HockeyTeam(
                    id = row.teamCode,
                    leagueId = leagueId,
                    code = row.teamCode,
                    shortName = row.shortName,
                    fullName = row.teamName,
                    logoUrl = row.logoUrl
                )
            }
            ?: games.firstOrNull { it.involvesTeam(teamCode) }?.let { g ->
                val isHome = g.homeTeamCode.equals(teamCode, ignoreCase = true)
                val code = if (isHome) g.homeTeamCode else g.awayTeamCode
                HockeyTeam(
                    id = code,
                    leagueId = leagueId,
                    code = code,
                    shortName = if (isHome) g.homeTeamName else g.awayTeamName,
                    fullName = if (isHome) g.homeTeamName else g.awayTeamName,
                    logoUrl = if (isHome) g.homeTeamLogoUrl else g.awayTeamLogoUrl
                )
            }
            ?: return null

        val teamGames = games.filter { it.involvesTeam(team.code) }
        val recentGames = teamGames
            .filter { it.status.isFinished }
            .sortedByDescending { it.startTimeEpochMs }
            .take(5)
        val upcomingGames = teamGames
            .filter { !it.status.isFinished }
            .sortedBy { it.startTimeEpochMs }
            .take(5)
        val latestGame = teamGames
            .filter { it.status.isLive || it.status.isFinished }
            .maxByOrNull { it.startTimeEpochMs }

        val form = com.puckwidget.app.domain.TeamFormCalculator.computeForm(
            games = games,
            teamCode = team.code,
            nowEpochMs = nowMs,
            lastN = 5,
            upcomingN = 3
        )

        val remote = runCatching {
            dataSourceRegistry.get(leagueId).fetchTeamProfile(
                teamCode = team.code,
                latestGame = latestGame,
                allStandings = standings
            )
        }.getOrNull()

        val scheduleMetrics = com.puckwidget.app.domain.TeamInsightsGenerator.buildScheduleMetrics(
            teamCode = team.code,
            allGames = games,
            allStandings = standings
        )
        val combinedMetrics = (scheduleMetrics + remote?.teamStats.orEmpty())
            .distinctBy { it.key }
        val players = remote?.players.orEmpty()
        val insights = com.puckwidget.app.domain.TeamInsightsGenerator.generate(
            team = team,
            standing = standingRow,
            allStandings = standings,
            allGames = games,
            form = form,
            teamStats = combinedMetrics,
            players = players
        )

        return com.puckwidget.app.domain.model.TeamProfile(
            team = team,
            standing = standingRow,
            leagueTeamCount = if (standings.isNotEmpty()) standings.size else teams.size.coerceAtLeast(1),
            teamStats = combinedMetrics,
            players = players,
            lineup = remote?.lineup,
            form = form,
            recentGames = recentGames,
            upcomingGames = upcomingGames,
            insights = insights
        )
    }
}
