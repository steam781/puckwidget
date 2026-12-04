package com.puckwidget.app.data.remote.ehl

import com.puckwidget.app.data.cache.TrackingDiskCache
import com.puckwidget.app.data.remote.shl.ShlParser
import com.puckwidget.app.domain.LeagueDataSource
import com.puckwidget.app.domain.LiveStandingsCalculator
import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.LeagueTrackingCapabilities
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

/**
 * Norwegian EliteHockey Ligaen (EHL) data source combining:
 * - Sportality (`www.ehl.no/api`) for schedule & standings
 * - NIHF public Wisehockey Azure proxy (`originId=448981`) for real 2D `(horizontal, vertical)`
 *   Goal-Cage Zone Heatmaps (`shotDirection`), shot speed (km/h), screeners, and lateral passes.
 */
class EhlLeagueDataSource(
    private val httpClient: OkHttpClient,
    private val trackingCache: TrackingDiskCache? = null,
    private val sportalityBaseUrl: String = "https://www.ehl.no",
    private val nihfBaseUrl: String = "https://sf34-terminlister-prod-app.azurewebsites.net",
    private val nihfOriginId: String = "448981",
    private val clockMs: () -> Long = System::currentTimeMillis
) : LeagueDataSource {

    override val leagueId: LeagueId = LeagueId.EHL

    override val capabilities = LeagueTrackingCapabilities(
        supportsShotOutcomes = true,
        supportsGoalCageHeatmap = true
    )

    @Volatile
    private var cachedSsgtUuid: String? = null

    override suspend fun fetchSeasonSnapshot(): SeasonSnapshot = withContext(Dispatchers.IO) {
        val filterRaw = get("$sportalityBaseUrl/api/sports-v2/season-series-game-types-filter")
        val filter = ShlParser.parseSeasonFilter(filterRaw)
        val active = filter.defaultSsgtFilter
        val ssgtUuid = filter.ssgtUuid
        cachedSsgtUuid = ssgtUuid

        val scheduleUrl = "$sportalityBaseUrl/api/sports-v2/game-schedule".toHttpUrl().newBuilder()
            .addQueryParameter("seasonUuid", active.season)
            .addQueryParameter("seriesUuid", active.series)
            .addQueryParameter("gameTypeUuid", active.gameType)
            .addQueryParameter("gamePlace", "all")
            .addQueryParameter("played", "all")
            .build()
            .toString()

        val standingsUrl = "$sportalityBaseUrl/api/statistics-v2/stats-info/standings_standings".toHttpUrl().newBuilder()
            .addQueryParameter("ssgtUuid", ssgtUuid)
            .addQueryParameter("count", "25")
            .build()
            .toString()

        val scheduleRaw = get(scheduleUrl)
        val standingsRaw = get(standingsUrl)

        val games = ShlParser.parseSchedule(scheduleRaw).map { it.copy(leagueId = LeagueId.EHL) }
        val rawStandings = ShlParser.parseStandings(standingsRaw)
        val total = rawStandings.size
        val standings = rawStandings.map { row ->
            row.copy(
                leagueId = LeagueId.EHL,
                zone = LiveStandingsCalculator.classifyZone(LeagueId.EHL, row.rank, total)
            )
        }
        val teams = ShlParser.extractTeams(games, standings).map { it.copy(leagueId = LeagueId.EHL) }

        SeasonSnapshot(
            leagueId = LeagueId.EHL,
            seasonLabel = ShlParser.extractSeasonLabel(filter),
            teams = teams,
            games = games,
            standings = standings,
            syncedAtEpochMs = clockMs()
        )
    }

    override suspend fun fetchLiveOverview(gameId: String): LiveGameUpdate? = null

    override suspend fun fetchGameDetail(gameId: String, baseGame: HockeyGame): GameDetail? =
        withContext(Dispatchers.IO) {
            val ssgt = cachedSsgtUuid ?: runCatching {
                val f = ShlParser.parseSeasonFilter(get("$sportalityBaseUrl/api/sports-v2/season-series-game-types-filter"))
                f.ssgtUuid.also { cachedSsgtUuid = it }
            }.getOrNull() ?: return@withContext null

            val gamesTableRaw = runCatching {
                get("$sportalityBaseUrl/api/statistics-v2/stats-info/games_games?ssgtUuid=$ssgt&count=250")
            }.getOrNull() ?: return@withContext null

            val nihfMatchId = EhlParser.findNihfGameId(gamesTableRaw, baseGame) ?: return@withContext null

            coroutineScope {
                val shotsDeferred = async {
                    val key = "ehl_shots_${nihfOriginId}_$nihfMatchId"
                    val cached = if (baseGame.status.isFinished) trackingCache?.get(key) else null
                    cached ?: runCatching {
                        get("$nihfBaseUrl/wise/tournaments/$nihfOriginId/matches/$nihfMatchId/shots")
                    }.getOrNull()?.also {
                        if (baseGame.status.isFinished) trackingCache?.put(key, it)
                    }
                }
                val playersDeferred = async {
                    runCatching {
                        get("$nihfBaseUrl/wise/tournaments/$nihfOriginId/matches/$nihfMatchId/players/statistics")
                    }.getOrNull()
                }
                val goaliesDeferred = async {
                    runCatching {
                        get("$nihfBaseUrl/wise/tournaments/$nihfOriginId/matches/$nihfMatchId/goalies/statistics")
                    }.getOrNull()
                }

                val shotsRaw = shotsDeferred.await() ?: return@coroutineScope null
                val playersRaw = playersDeferred.await()
                val goaliesRaw = goaliesDeferred.await()

                runCatching {
                    EhlParser.parseMatchDetail(shotsRaw, playersRaw, goaliesRaw, baseGame)
                }.getOrNull()
            }
        }

    private data class CachedEhlStats(
        val fetchedAtMs: Long,
        val playersSummary: String?,
        val goalkeepersSummary: String?,
        val teamsPowerplay: String?
    )

    @Volatile
    private var cachedEhlStats: CachedEhlStats? = null

    override suspend fun fetchTeamProfile(
        teamCode: String,
        latestGame: HockeyGame?,
        allStandings: List<com.puckwidget.app.domain.model.StandingRow>
    ): com.puckwidget.app.domain.model.RemoteTeamProfilePayload? = withContext(Dispatchers.IO) {
        val ssgt = cachedSsgtUuid ?: runCatching {
            ShlParser.parseSeasonFilter(get("$sportalityBaseUrl/api/sports-v2/season-series-game-types-filter")).ssgtUuid
                .also { cachedSsgtUuid = it }
        }.getOrNull() ?: return@withContext null

        val now = clockMs()
        val cached = cachedEhlStats?.takeIf { now - it.fetchedAtMs < 10 * 60_000L }

        val stats = cached ?: coroutineScope {
            val playersD = async {
                runCatching { get("$sportalityBaseUrl/api/statistics-v2/stats-info/players_summary?ssgtUuid=$ssgt&count=400") }.getOrNull()
            }
            val gkD = async {
                runCatching { get("$sportalityBaseUrl/api/statistics-v2/stats-info/goalkeepers_summary?ssgtUuid=$ssgt&count=80") }.getOrNull()
            }
            val ppD = async {
                runCatching { get("$sportalityBaseUrl/api/statistics-v2/stats-info/teams_powerplay?ssgtUuid=$ssgt&count=20") }.getOrNull()
            }
            CachedEhlStats(
                fetchedAtMs = now,
                playersSummary = playersD.await(),
                goalkeepersSummary = gkD.await(),
                teamsPowerplay = ppD.await()
            ).also { cachedEhlStats = it }
        }

        com.puckwidget.app.data.remote.shl.SportalityTeamProfileParser.parseTeamProfile(
            teamCode = teamCode,
            playersSummaryJson = stats.playersSummary,
            goalkeepersSummaryJson = stats.goalkeepersSummary,
            teamsPowerplayJson = stats.teamsPowerplay,
            latestGame = latestGame,
            isEhl = true
        )
    }

    private fun get(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "PuckWidget-Android/2.0")
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} for $url")
            }
            return response.body?.string() ?: throw IOException("Empty response for $url")
        }
    }
}
