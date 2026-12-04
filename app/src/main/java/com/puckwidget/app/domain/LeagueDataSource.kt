package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.LiveGameUpdate
import com.puckwidget.app.domain.model.SeasonSnapshot

import com.puckwidget.app.domain.model.GoalTrackingReplay
import com.puckwidget.app.domain.model.LeagueTrackingCapabilities
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.RemoteTeamProfilePayload
import com.puckwidget.app.domain.model.StandingRow

/**
 * Pluggable data source contract for a hockey league.
 * Implement this interface and register it in [LeagueDataSourceRegistry] to support additional
 * leagues (SHL, NHL, Liiga, EHL, etc.) cleanly.
 */
interface LeagueDataSource {
    val leagueId: LeagueId

    val capabilities: LeagueTrackingCapabilities
        get() = LeagueTrackingCapabilities()

    suspend fun fetchSeasonSnapshot(): SeasonSnapshot

    suspend fun fetchLiveOverview(gameId: String): LiveGameUpdate?

    suspend fun fetchGameDetail(gameId: String, baseGame: HockeyGame): GameDetail?

    /**
     * Optionally lazy-fetches high-frequency (e.g. 10Hz) player+puck tracking replay & passing
     * chains for a specific goal event (used by NHL sprites without bloating initial game load).
     */
    suspend fun fetchGoalReplay(
        gameId: String,
        event: PlayByPlayEvent,
        baseGame: HockeyGame
    ): GoalTrackingReplay? = null

    /**
     * Fetches roster, player-specific season stats, league-ranked team total stats, and latest
     * official/TOI-grouped lineup for a club's Team Profile screen.
     */
    suspend fun fetchTeamProfile(
        teamCode: String,
        latestGame: HockeyGame?,
        allStandings: List<StandingRow>
    ): RemoteTeamProfilePayload? = null
}

class LeagueDataSourceRegistry(
    sources: List<LeagueDataSource>
) {
    private val byLeague: Map<LeagueId, LeagueDataSource> = sources.associateBy { it.leagueId }

    fun get(leagueId: LeagueId): LeagueDataSource =
        byLeague[leagueId] ?: error("No LeagueDataSource registered for $leagueId")

    fun availableLeagues(): List<LeagueId> = byLeague.keys.toList()
}
