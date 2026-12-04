package com.puckwidget.app.data.cache

import android.content.Context
import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.GoalCageTarget
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.OnIcePlayerPosition
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.PlayEventType
import com.puckwidget.app.domain.model.RinkStandard
import com.puckwidget.app.domain.model.ShotOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

@Serializable
data class CachedGoalCageTarget(
    val hMin: Float,
    val hMax: Float,
    val vMin: Float,
    val vMax: Float,
    val isOnNet: Boolean,
    val zoneLabel: String
)

@Serializable
data class CachedPlayerPos(
    val playerId: String,
    val jerseyNumber: String? = null,
    val isHomeTeam: Boolean,
    val isGoalie: Boolean = false,
    val xFraction: Float,
    val yFraction: Float
)

@Serializable
data class CachedShotEvent(
    val id: String,
    val type: String,
    val period: Int,
    val clock: String,
    val teamCode: String,
    val isHomeTeam: Boolean,
    val playerName: String? = null,
    val jerseyNumber: String? = null,
    val detailLabel: String? = null,
    val locationX: Float? = null,
    val locationY: Float? = null,
    val normalizedXFrac: Float? = null,
    val normalizedYFrac: Float? = null,
    val shotOutcome: String? = null,
    val expectedGoal: Float? = null,
    val shotSpeedKmh: Float? = null,
    val screeningPlayerCount: Int = 0,
    val goalCageTarget: CachedGoalCageTarget? = null,
    val shotPlayerPositions: List<CachedPlayerPos> = emptyList()
)

@Serializable
data class CachedLiveShotSnapshot(
    val leagueCode: String,
    val gameId: String,
    val rinkStandard: String,
    val fetchedAtEpochMs: Long,
    val isFinished: Boolean,
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    val period: Int? = null,
    val periodClock: String? = null,
    val shots: List<CachedShotEvent> = emptyList()
) {
    fun toPlayByPlayEvents(): List<PlayByPlayEvent> = shots.map { s ->
        PlayByPlayEvent(
            id = s.id,
            type = runCatching { PlayEventType.valueOf(s.type) }.getOrDefault(PlayEventType.SHOT),
            period = s.period,
            clock = s.clock,
            teamCode = s.teamCode,
            isHomeTeam = s.isHomeTeam,
            playerName = s.playerName,
            jerseyNumber = s.jerseyNumber,
            detailLabel = s.detailLabel,
            locationX = s.locationX,
            locationY = s.locationY,
            normalizedXFrac = s.normalizedXFrac,
            normalizedYFrac = s.normalizedYFrac,
            shotOutcome = s.shotOutcome?.let { raw ->
                runCatching { ShotOutcome.valueOf(raw) }.getOrNull()
            },
            expectedGoal = s.expectedGoal,
            shotSpeedKmh = s.shotSpeedKmh,
            screeningPlayerCount = s.screeningPlayerCount,
            goalCageTarget = s.goalCageTarget?.let { c ->
                GoalCageTarget(
                    hMin = c.hMin,
                    hMax = c.hMax,
                    vMin = c.vMin,
                    vMax = c.vMax,
                    isOnNet = c.isOnNet,
                    zoneLabel = c.zoneLabel
                )
            },
            shotPlayerPositions = s.shotPlayerPositions.map { p ->
                OnIcePlayerPosition(
                    playerId = p.playerId,
                    jerseyNumber = p.jerseyNumber,
                    isHomeTeam = p.isHomeTeam,
                    isGoalie = p.isGoalie,
                    xFraction = p.xFraction,
                    yFraction = p.yFraction
                )
            }
        )
    }

    fun resolveRinkStandard(): RinkStandard =
        runCatching { RinkStandard.valueOf(rinkStandard) }.getOrDefault(RinkStandard.IIHF)
}

/**
 * Lightweight disk cache for shot & goal-cage snapshots rendered by [com.puckwidget.app.widget.LiveShotWidget].
 * Keeps interactive stepping, filtering, pausing, and resizing instant with zero network latency.
 */
class LiveShotCacheStore(
    context: Context,
    private val maxFiles: Int = 24
) {
    private val cacheDir: File = File(context.cacheDir, "live_shot_widgets").apply { mkdirs() }
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }
    private val memorySnapshots = ConcurrentHashMap<String, CachedLiveShotSnapshot>()
    private val memoryLeagueGames = ConcurrentHashMap<LeagueId, List<com.puckwidget.app.domain.model.HockeyGame>>()
    private val versionCounter = AtomicLong(0L)
    private val _updatesFlow = MutableStateFlow(0L)
    val updatesFlow: StateFlow<Long> = _updatesFlow.asStateFlow()

    fun notifyUpdated() {
        _updatesFlow.value = versionCounter.incrementAndGet()
    }

    fun putLeagueGames(leagueId: LeagueId, games: List<com.puckwidget.app.domain.model.HockeyGame>) {
        memoryLeagueGames[leagueId] = games
    }

    fun getLeagueGamesInMemory(leagueId: LeagueId): List<com.puckwidget.app.domain.model.HockeyGame> =
        memoryLeagueGames[leagueId].orEmpty()

    fun getInMemory(leagueId: LeagueId, gameId: String): CachedLiveShotSnapshot? =
        memorySnapshots[memoryKey(leagueId, gameId)]

    fun cachedGameIdsInMemory(leagueId: LeagueId): Set<String> {
        val prefix = "${leagueId.code.lowercase()}:"
        return memorySnapshots.entries
            .filter { it.key.startsWith(prefix) && it.value.shots.isNotEmpty() }
            .map { it.value.gameId }
            .toSet()
    }

    suspend fun get(leagueId: LeagueId, gameId: String): CachedLiveShotSnapshot? {
        memorySnapshots[memoryKey(leagueId, gameId)]?.let { return it }
        return withContext(Dispatchers.IO) {
            val file = fileFor(leagueId, gameId)
            if (!file.exists() || file.length() == 0L) return@withContext null
            runCatching {
                file.setLastModified(System.currentTimeMillis())
                json.decodeFromString<CachedLiveShotSnapshot>(file.readText(Charsets.UTF_8))
            }.getOrNull()?.also { snap ->
                memorySnapshots[memoryKey(leagueId, gameId)] = snap
            }
        }
    }

    suspend fun putFromDetail(detail: GameDetail, fetchedAtEpochMs: Long = System.currentTimeMillis()): CachedLiveShotSnapshot =
        withContext(Dispatchers.IO) {
            val shotEvents = detail.playByPlay
                .filter { (it.type == PlayEventType.GOAL || it.type == PlayEventType.SHOT) && it.hasCoordinates }
                .map { ev ->
                    CachedShotEvent(
                        id = ev.id,
                        type = ev.type.name,
                        period = ev.period,
                        clock = ev.clock,
                        teamCode = ev.teamCode,
                        isHomeTeam = ev.isHomeTeam,
                        playerName = ev.playerName,
                        jerseyNumber = ev.jerseyNumber,
                        detailLabel = ev.detailLabel,
                        locationX = ev.locationX,
                        locationY = ev.locationY,
                        normalizedXFrac = ev.normalizedXFrac,
                        normalizedYFrac = ev.normalizedYFrac,
                        shotOutcome = ev.shotOutcome?.name,
                        expectedGoal = ev.expectedGoal,
                        shotSpeedKmh = ev.shotSpeedKmh,
                        screeningPlayerCount = ev.screeningPlayerCount,
                        goalCageTarget = ev.goalCageTarget?.let { c ->
                            CachedGoalCageTarget(
                                hMin = c.hMin,
                                hMax = c.hMax,
                                vMin = c.vMin,
                                vMax = c.vMax,
                                isOnNet = c.isOnNet,
                                zoneLabel = c.zoneLabel
                            )
                        },
                        shotPlayerPositions = ev.shotPlayerPositions.map { p ->
                            CachedPlayerPos(
                                playerId = p.playerId,
                                jerseyNumber = p.jerseyNumber,
                                isHomeTeam = p.isHomeTeam,
                                isGoalie = p.isGoalie,
                                xFraction = p.xFraction,
                                yFraction = p.yFraction
                            )
                        }
                    )
                }

            val snapshot = CachedLiveShotSnapshot(
                leagueCode = detail.game.leagueId.code,
                gameId = detail.game.id,
                rinkStandard = detail.rinkStandard.name,
                fetchedAtEpochMs = fetchedAtEpochMs,
                isFinished = detail.game.status.isFinished,
                homeScore = detail.game.homeScore,
                awayScore = detail.game.awayScore,
                period = detail.game.period,
                periodClock = detail.game.periodClock,
                shots = shotEvents
            )
            memorySnapshots[memoryKey(detail.game.leagueId, detail.game.id)] = snapshot
            runCatching {
                val file = fileFor(detail.game.leagueId, detail.game.id)
                file.writeText(json.encodeToString(snapshot), Charsets.UTF_8)
                evictIfNeeded()
            }
            notifyUpdated()
            snapshot
        }

    suspend fun cachedGameIdsWithShots(leagueId: LeagueId): Set<String> = withContext(Dispatchers.IO) {
        val prefix = "${leagueId.code.lowercase()}_"
        val files = cacheDir.listFiles()?.filter { it.name.startsWith(prefix) && it.name.endsWith(".json") }
            .orEmpty()
        buildSet {
            addAll(cachedGameIdsInMemory(leagueId))
            for (file in files) {
                val snap = runCatching {
                    json.decodeFromString<CachedLiveShotSnapshot>(file.readText(Charsets.UTF_8))
                }.getOrNull()
                if (snap != null && snap.shots.isNotEmpty()) {
                    memorySnapshots[memoryKey(leagueId, snap.gameId)] = snap
                    add(snap.gameId)
                }
            }
        }
    }

    private fun memoryKey(leagueId: LeagueId, gameId: String): String =
        "${leagueId.code.lowercase()}:$gameId"

    private fun evictIfNeeded() {
        val files = cacheDir.listFiles()?.toList().orEmpty()
        if (files.size <= maxFiles) return
        files.sortedBy { it.lastModified() }
            .take(files.size - maxFiles)
            .forEach { runCatching { it.delete() } }
    }

    private fun fileFor(leagueId: LeagueId, gameId: String): File {
        val safeId = gameId.lowercase().replace(Regex("[^a-z0-9._-]"), "_")
        return File(cacheDir, "${leagueId.code.lowercase()}_$safeId.json")
    }
}
