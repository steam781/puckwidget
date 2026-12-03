package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.LiveGameUpdate
import com.puckwidget.app.domain.model.SeasonSnapshot

/**
 * Pluggable data source contract for a hockey league.
 * Implement this interface and register it in [LeagueDataSourceRegistry] to support additional
 * leagues (e.g., HockeyAllsvenskan, SDHL, NHL, Liiga) without modifying UI or widget code.
 */
interface LeagueDataSource {
    val leagueId: LeagueId

    suspend fun fetchSeasonSnapshot(): SeasonSnapshot

    suspend fun fetchLiveOverview(gameId: String): LiveGameUpdate?

    suspend fun fetchGameDetail(gameId: String, baseGame: HockeyGame): GameDetail?
}

class LeagueDataSourceRegistry(
    sources: List<LeagueDataSource>
) {
    private val byLeague: Map<LeagueId, LeagueDataSource> = sources.associateBy { it.leagueId }

    fun get(leagueId: LeagueId): LeagueDataSource =
        byLeague[leagueId] ?: error("No LeagueDataSource registered for $leagueId")

    fun availableLeagues(): List<LeagueId> = byLeague.keys.toList()
}
