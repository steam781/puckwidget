package com.puckwidget.app.data.remote.liiga

import com.puckwidget.app.data.cache.TrackingDiskCache
import com.puckwidget.app.domain.LeagueDataSource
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
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.LocalDate

/**
 * Finnish Liiga v2 public API data source (strictly GET-only per AWS API Gateway behavior).
 * Unlocks 12-player `playerStartPositions` on EVERY shot (goals, saves, misses, blocks)
 * plus Wisehockey per-period passing & skating stats.
 */
class LiigaLeagueDataSource(
    private val httpClient: OkHttpClient,
    private val trackingCache: TrackingDiskCache? = null,
    private val baseUrl: String = "https://liiga.fi/api/v2",
    private val clockMs: () -> Long = System::currentTimeMillis
) : LeagueDataSource {

    override val leagueId: LeagueId = LeagueId.LIIGA

    override val capabilities = LeagueTrackingCapabilities(
        supportsShotOutcomes = true,
        supportsShotMomentPositions = true
    )

    private fun currentSeasonEndYear(): Int {
        val today = LocalDate.now()
        return if (today.monthValue >= 8) today.year + 1 else today.year
    }

    override suspend fun fetchSeasonSnapshot(): SeasonSnapshot = withContext(Dispatchers.IO) {
        coroutineScope {
            val season = currentSeasonEndYear()
            val standingsDeferred = async { get("$baseUrl/standings") }
            val gamesDeferred = async { get("$baseUrl/games?tournament=runkosarja&season=$season") }

            val standings = LiigaParser.parseStandings(standingsDeferred.await())
            val games = LiigaParser.parseGames(gamesDeferred.await())
            val teams = LiigaParser.extractTeams(standings, games)

            SeasonSnapshot(
                leagueId = LeagueId.LIIGA,
                seasonLabel = "${season - 1}/${season.toString().takeLast(2)}",
                teams = teams,
                games = games,
                standings = standings,
                syncedAtEpochMs = clockMs()
            )
        }
    }

    override suspend fun fetchLiveOverview(gameId: String): LiveGameUpdate? = withContext(Dispatchers.IO) {
        val season = currentSeasonEndYear()
        val body = runCatching { get("$baseUrl/games/$season/$gameId") }.getOrNull()
            ?: return@withContext null
        runCatching { LiigaParser.parseLiveOverview(body) }.getOrNull()
    }

    override suspend fun fetchGameDetail(gameId: String, baseGame: HockeyGame): GameDetail? =
        withContext(Dispatchers.IO) {
            coroutineScope {
                val season = currentSeasonEndYear()
                val detailDeferred = async {
                    runCatching { get("$baseUrl/games/$season/$gameId") }.getOrNull()
                }
                val shotmapDeferred = async {
                    val key = "liiga_shotmap_${season}_$gameId"
                    val cached = if (baseGame.status.isFinished) trackingCache?.get(key) else null
                    cached ?: runCatching { get("$baseUrl/shotmap/$season/$gameId") }.getOrNull()?.also {
                        if (baseGame.status.isFinished) trackingCache?.put(key, it)
                    }
                }
                val statsDeferred = async {
                    runCatching { get("$baseUrl/games/stats/$season/$gameId") }.getOrNull()
                }

                val detailRaw = detailDeferred.await()
                val shotmapRaw = shotmapDeferred.await()
                val statsRaw = statsDeferred.await()

                LiigaParser.parseGameDetail(detailRaw, shotmapRaw, statsRaw, baseGame)
            }
        }

    @Volatile
    private var cachedPlayersJson: Pair<Long, String>? = null

    override suspend fun fetchTeamProfile(
        teamCode: String,
        latestGame: HockeyGame?,
        allStandings: List<com.puckwidget.app.domain.model.StandingRow>
    ): com.puckwidget.app.domain.model.RemoteTeamProfilePayload? = withContext(Dispatchers.IO) {
        val season = currentSeasonEndYear()
        val now = clockMs()
        val cached = cachedPlayersJson?.takeIf { now - it.first < 10 * 60_000L }?.second

        coroutineScope {
            val playersD = async {
                cached ?: runCatching {
                    get("$baseUrl/players/stats/summed/$season/$season/runkosarja/false?dataType=basicStats&splitTeams=true")
                }.getOrNull()?.also { fetched ->
                    cachedPlayersJson = now to fetched
                }
            }
            val latestGameD = async {
                latestGame?.id?.takeIf { it.isNotBlank() }?.let { gid ->
                    runCatching { get("$baseUrl/games/$season/$gid") }.getOrNull()
                }
            }
            val playersRaw = playersD.await()
            val latestGameRaw = latestGameD.await()
            if (playersRaw == null && latestGameRaw == null) {
                return@coroutineScope null
            }
            LiigaTeamProfileParser.parseTeamProfile(
                teamCode = teamCode,
                playersStatsJson = playersRaw,
                latestGameDetailJson = latestGameRaw,
                latestGame = latestGame
            )
        }
    }

    private fun get(url: String): String {
        val request = Request.Builder()
            .url(url)
            .get()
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
