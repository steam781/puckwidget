package com.puckwidget.app.data.remote.shl

import com.puckwidget.app.domain.LeagueDataSource
import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.LiveGameUpdate
import com.puckwidget.app.domain.model.SeasonSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

class ShlLeagueDataSource(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val clockMs: () -> Long = System::currentTimeMillis
) : LeagueDataSource {

    override val leagueId: LeagueId = LeagueId.SHL

    override suspend fun fetchSeasonSnapshot(): SeasonSnapshot = withContext(Dispatchers.IO) {
        val filterRaw = get("$baseUrl/api/sports-v2/season-series-game-types-filter")
        val filter = ShlParser.parseSeasonFilter(filterRaw)
        val active = filter.defaultSsgtFilter
        val ssgtUuid = filter.ssgtUuid

        val scheduleUrl = "$baseUrl/api/sports-v2/game-schedule".toHttpUrl().newBuilder()
            .addQueryParameter("seasonUuid", active.season)
            .addQueryParameter("seriesUuid", active.series)
            .addQueryParameter("gameTypeUuid", active.gameType)
            .addQueryParameter("gamePlace", "all")
            .addQueryParameter("played", "all")
            .build()
            .toString()

        val standingsUrl = "$baseUrl/api/statistics-v2/stats-info/standings_standings".toHttpUrl().newBuilder()
            .addQueryParameter("ssgtUuid", ssgtUuid)
            .addQueryParameter("count", "25")
            .build()
            .toString()

        val scheduleRaw = get(scheduleUrl)
        val standingsRaw = get(standingsUrl)

        val games = ShlParser.parseSchedule(scheduleRaw)
        val standings = ShlParser.parseStandings(standingsRaw)
        val teams = ShlParser.extractTeams(games, standings)

        SeasonSnapshot(
            leagueId = LeagueId.SHL,
            seasonLabel = ShlParser.extractSeasonLabel(filter),
            teams = teams,
            games = games,
            standings = standings,
            syncedAtEpochMs = clockMs()
        )
    }

    override suspend fun fetchLiveOverview(gameId: String): LiveGameUpdate? = withContext(Dispatchers.IO) {
        val body = runCatching { get("$baseUrl/api/gameday/game-overview/$gameId") }.getOrNull()
            ?: return@withContext null
        runCatching { ShlParser.parseGameOverview(body) }.getOrNull()
    }

    override suspend fun fetchGameDetail(gameId: String, baseGame: HockeyGame): GameDetail? =
        withContext(Dispatchers.IO) {
            val body = runCatching { get("$baseUrl/api/gameday/game-info/$gameId") }.getOrNull()
                ?: return@withContext null
            runCatching { ShlParser.parseGameDetail(body, baseGame) }.getOrNull()
        }

    private fun get(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("SHL API HTTP ${response.code} for $url")
            }
            return response.body?.string().orEmpty()
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://www.shl.se"
        private const val USER_AGENT = "PuckWidget-Android/1.0"
    }
}
