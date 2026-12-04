package com.puckwidget.app.data.remote.shl

import com.puckwidget.app.domain.LeagueDataSource
import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.LiveGameUpdate
import com.puckwidget.app.domain.model.SeasonSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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

    override val capabilities = com.puckwidget.app.domain.model.LeagueTrackingCapabilities(
        supportsShotOutcomes = true,
        supportsOnIceGoalRosters = true
    )

    override suspend fun fetchSeasonSnapshot(): SeasonSnapshot = withContext(Dispatchers.IO) {
        val filterRaw = get("$baseUrl/api/sports-v2/season-series-game-types-filter")
        val filter = ShlParser.parseSeasonFilter(filterRaw)
        val active = filter.defaultSsgtFilter
        val ssgtUuid = filter.ssgtUuid
        cachedSsgtUuid = ssgtUuid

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
            coroutineScope {
                val infoDeferred = async {
                    runCatching { get("$baseUrl/api/gameday/game-info/$gameId") }.getOrNull()
                }
                val pbpDeferred = async {
                    runCatching { get("$baseUrl/api/gameday/play-by-play/$gameId") }.getOrNull()
                }
                val teamStatsDeferred = async {
                    runCatching { get("$baseUrl/api/gameday/team-stats/$gameId") }.getOrNull()
                }
                val boxscoreDeferred = async {
                    runCatching { get("$baseUrl/api/gameday/boxscore/$gameId") }.getOrNull()
                }

                val infoRaw = infoDeferred.await()
                val pbpRaw = pbpDeferred.await()
                val teamStatsRaw = teamStatsDeferred.await()
                val boxscoreRaw = boxscoreDeferred.await()

                val baseDetail = infoRaw?.let { runCatching { ShlParser.parseGameDetail(it, baseGame) }.getOrNull() }
                    ?: GameDetail(
                        game = baseGame,
                        periods = emptyList(),
                        headToHeadStats = emptyList(),
                        topScorers = emptyList()
                    )

                val parsedPbp = pbpRaw?.let {
                    runCatching { ShlParser.parsePlayByPlay(it, baseGame.homeTeamCode) }.getOrNull()
                }
                val extendedStats = teamStatsRaw?.let {
                    runCatching { ShlParser.parseExtendedTeamStats(it) }.getOrNull()
                }.orEmpty()
                val goalies = boxscoreRaw?.let {
                    runCatching {
                        ShlParser.parseGoalieStats(it, baseGame.homeTeamCode, baseGame.awayTeamCode)
                    }.getOrNull()
                }.orEmpty()

                baseDetail.copy(
                    headToHeadStats = if (extendedStats.isNotEmpty()) extendedStats else baseDetail.headToHeadStats,
                    attendance = parsedPbp?.attendance,
                    playByPlay = parsedPbp?.events.orEmpty(),
                    goalieStats = goalies
                )
            }
        }

    @Volatile
    private var cachedSsgtUuid: String? = null

    private data class CachedLeagueStats(
        val fetchedAtMs: Long,
        val playersSummary: String?,
        val goalkeepersSummary: String?,
        val teamsPowerplay: String?,
        val teamsFaceoff: String?,
        val teamsAttendance: String?
    )

    @Volatile
    private var cachedLeagueStats: CachedLeagueStats? = null

    override suspend fun fetchTeamProfile(
        teamCode: String,
        latestGame: HockeyGame?,
        allStandings: List<com.puckwidget.app.domain.model.StandingRow>
    ): com.puckwidget.app.domain.model.RemoteTeamProfilePayload? = withContext(Dispatchers.IO) {
        val ssgt = cachedSsgtUuid ?: runCatching {
            ShlParser.parseSeasonFilter(get("$baseUrl/api/sports-v2/season-series-game-types-filter")).ssgtUuid
                .also { cachedSsgtUuid = it }
        }.getOrNull() ?: return@withContext null

        val now = clockMs()
        val cached = cachedLeagueStats?.takeIf { now - it.fetchedAtMs < STATS_CACHE_TTL_MS }

        coroutineScope {
            val statsDeferred = async {
                cached ?: coroutineScope {
                    val playersD = async {
                        runCatching { get("$baseUrl/api/statistics-v2/stats-info/players_summary?ssgtUuid=$ssgt&count=600") }.getOrNull()
                    }
                    val gkD = async {
                        runCatching { get("$baseUrl/api/statistics-v2/stats-info/goalkeepers_summary?ssgtUuid=$ssgt&count=120") }.getOrNull()
                    }
                    val ppD = async {
                        runCatching { get("$baseUrl/api/statistics-v2/stats-info/teams_powerplay?ssgtUuid=$ssgt&count=25") }.getOrNull()
                    }
                    val foD = async {
                        runCatching { get("$baseUrl/api/statistics-v2/stats-info/teams_faceoff?ssgtUuid=$ssgt&count=25") }.getOrNull()
                    }
                    val attD = async {
                        runCatching { get("$baseUrl/api/statistics-v2/stats-info/teams_attendance?ssgtUuid=$ssgt&count=25") }.getOrNull()
                    }
                    CachedLeagueStats(
                        fetchedAtMs = now,
                        playersSummary = playersD.await(),
                        goalkeepersSummary = gkD.await(),
                        teamsPowerplay = ppD.await(),
                        teamsFaceoff = foD.await(),
                        teamsAttendance = attD.await()
                    ).also { cachedLeagueStats = it }
                }
            }

            val boxscoreDeferred = async {
                latestGame?.id?.takeIf { it.isNotBlank() }?.let { gid ->
                    runCatching { get("$baseUrl/api/gameday/boxscore/$gid") }.getOrNull()
                }
            }

            val stats = statsDeferred.await()
            val boxscoreRaw = boxscoreDeferred.await()

            SportalityTeamProfileParser.parseTeamProfile(
                teamCode = teamCode,
                playersSummaryJson = stats.playersSummary,
                goalkeepersSummaryJson = stats.goalkeepersSummary,
                teamsPowerplayJson = stats.teamsPowerplay,
                teamsFaceoffJson = stats.teamsFaceoff,
                teamsAttendanceJson = stats.teamsAttendance,
                latestBoxscoreJson = boxscoreRaw,
                latestGame = latestGame,
                isEhl = false
            )
        }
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
        private const val USER_AGENT = "PuckWidget-Android/2.0"
        private const val STATS_CACHE_TTL_MS = 10 * 60_000L
    }
}
