package com.puckwidget.app.data.remote.nhl

import com.puckwidget.app.data.cache.TrackingDiskCache
import com.puckwidget.app.domain.LeagueDataSource
import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.GoalTrackingReplay
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.LeagueTrackingCapabilities
import com.puckwidget.app.domain.model.LiveGameUpdate
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.SeasonSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class NhlLeagueDataSource(
    private val httpClient: OkHttpClient,
    private val trackingCache: TrackingDiskCache? = null,
    private val baseUrl: String = "https://api-web.nhle.com",
    private val clockMs: () -> Long = System::currentTimeMillis
) : LeagueDataSource {

    override val leagueId: LeagueId = LeagueId.NHL

    override val capabilities = LeagueTrackingCapabilities(
        supportsShotOutcomes = true,
        supportsAnimatedGoalReplay = true,
        supportsDerivedGoalPassing = true
    )

    override suspend fun fetchSeasonSnapshot(): SeasonSnapshot = withContext(Dispatchers.IO) {
        coroutineScope {
            val today = LocalDate.now()
            val prevWeek = today.minusDays(7).format(DateTimeFormatter.ISO_LOCAL_DATE)
            val thisWeek = today.format(DateTimeFormatter.ISO_LOCAL_DATE)

            val standingsDeferred = async { get("$baseUrl/v1/standings/now") }
            val prevSchedDeferred = async { runCatching { get("$baseUrl/v1/schedule/$prevWeek") }.getOrNull() }
            val curSchedDeferred = async { get("$baseUrl/v1/schedule/$thisWeek") }

            val standings = NhlParser.parseStandings(standingsDeferred.await())
            val prevGames = prevSchedDeferred.await()?.let { NhlParser.parseSchedule(it) }.orEmpty()
            val curGames = NhlParser.parseSchedule(curSchedDeferred.await())

            val mergedGames = (prevGames + curGames)
                .associateBy { it.id }
                .values
                .sortedBy { it.startTimeEpochMs }
            val teams = NhlParser.extractTeams(standings, mergedGames)

            val seasonYear = if (today.monthValue >= 9) today.year else today.year - 1
            SeasonSnapshot(
                leagueId = LeagueId.NHL,
                seasonLabel = "$seasonYear/${(seasonYear + 1).toString().takeLast(2)}",
                teams = teams,
                games = mergedGames,
                standings = standings,
                syncedAtEpochMs = clockMs()
            )
        }
    }

    override suspend fun fetchLiveOverview(gameId: String): LiveGameUpdate? = withContext(Dispatchers.IO) {
        val body = runCatching { get("$baseUrl/v1/gamecenter/$gameId/landing") }.getOrNull()
            ?: return@withContext null
        runCatching { NhlParser.parseLiveOverview(body) }.getOrNull()
    }

    override suspend fun fetchGameDetail(gameId: String, baseGame: HockeyGame): GameDetail? =
        withContext(Dispatchers.IO) {
            coroutineScope {
                val pbpDeferred = async {
                    runCatching { get("$baseUrl/v1/gamecenter/$gameId/play-by-play") }.getOrNull()
                }
                val landingDeferred = async {
                    runCatching { get("$baseUrl/v1/gamecenter/$gameId/landing") }.getOrNull()
                }
                val pbpRaw = pbpDeferred.await() ?: return@coroutineScope null
                val landingRaw = landingDeferred.await()
                runCatching { NhlParser.parseGameDetail(pbpRaw, landingRaw, baseGame) }.getOrNull()
            }
        }

    override suspend fun fetchGoalReplay(
        gameId: String,
        event: PlayByPlayEvent,
        baseGame: HockeyGame
    ): GoalTrackingReplay? = withContext(Dispatchers.IO) {
        val url = event.trackingReplayUrl?.takeIf { it.isNotBlank() } ?: return@withContext null
        val cacheKey = "nhl_sprite_${gameId}_${event.id}"
        val cached = trackingCache?.get(cacheKey)
        val rawJson = cached ?: runCatching {
            // Mandatory NHL Cloudflare WAF headers verified empirically:
            // exact Referer: https://www.nhl.com/ + non-curl User-Agent (OkHttp handles gzip automatically).
            get(url, referer = "https://www.nhl.com/")
        }.getOrNull()?.also { fetched ->
            trackingCache?.put(cacheKey, fetched)
        } ?: return@withContext null

        runCatching {
            NhlParser.parseSpriteReplay(rawJson, event, baseGame.homeTeamCode)
        }.getOrNull()
    }

    override suspend fun fetchTeamProfile(
        teamCode: String,
        latestGame: HockeyGame?,
        allStandings: List<com.puckwidget.app.domain.model.StandingRow>
    ): com.puckwidget.app.domain.model.RemoteTeamProfilePayload? = withContext(Dispatchers.IO) {
        val code = teamCode.trim().uppercase()
        coroutineScope {
            val rosterD = async {
                runCatching { get("$baseUrl/v1/roster/$code/current") }.getOrNull()
            }
            val statsD = async {
                runCatching { get("$baseUrl/v1/club-stats/$code/now") }.getOrNull()
            }
            val boxscoreD = async {
                latestGame?.id?.takeIf { it.isNotBlank() }?.let { gid ->
                    runCatching { get("$baseUrl/v1/gamecenter/$gid/boxscore") }.getOrNull()
                }
            }
            val rosterRaw = rosterD.await()
            val statsRaw = statsD.await()
            val boxscoreRaw = boxscoreD.await()
            if (rosterRaw == null && statsRaw == null && boxscoreRaw == null) {
                return@coroutineScope null
            }
            NhlTeamProfileParser.parseTeamProfile(
                teamCode = code,
                rosterJson = rosterRaw,
                clubStatsJson = statsRaw,
                latestBoxscoreJson = boxscoreRaw,
                latestGame = latestGame
            )
        }
    }

    private fun get(url: String, referer: String? = null): String {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "PuckWidget-Android/2.0")
        if (!referer.isNullOrBlank()) {
            builder.header("Referer", referer)
        }
        httpClient.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} for $url")
            }
            return response.body?.string() ?: throw IOException("Empty response for $url")
        }
    }
}
