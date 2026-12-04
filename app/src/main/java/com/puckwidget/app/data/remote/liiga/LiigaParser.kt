package com.puckwidget.app.data.remote.liiga

import com.puckwidget.app.domain.LiveStandingsCalculator
import com.puckwidget.app.domain.RinkCoordinateMapper
import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.GameStatComparison
import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.HockeyTeam
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.LiveGameUpdate
import com.puckwidget.app.domain.model.OnIcePlayerPosition
import com.puckwidget.app.domain.model.PeriodScore
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.PlayEventType
import com.puckwidget.app.domain.model.ShotOutcome
import com.puckwidget.app.domain.model.StandingRow
import kotlinx.serialization.json.Json
import java.time.Instant

object LiigaParser {

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    fun shortCodeFor(teamName: String, teamId: String): String {
        val slug = teamId.substringAfter(':', "").lowercase()
        return when (slug) {
            "hifk" -> "HIFK"
            "hpk" -> "HPK"
            "ilves" -> "ILV"
            "jukurit" -> "JUK"
            "jyp" -> "JYP"
            "kalpa" -> "KAL"
            "kiekko-espoo", "kespoo" -> "KES"
            "kookoo" -> "KOO"
            "karpat", "kärpät" -> "KÄR"
            "lukko" -> "LUK"
            "pelicans" -> "PEL"
            "saipa" -> "SAI"
            "sport" -> "SPO"
            "tappara" -> "TAP"
            "tps" -> "TPS"
            "assat", "ässät" -> "ÄSS"
            "jokerit" -> "JOK"
            else -> teamName.trim().take(3).uppercase()
        }
    }

    fun parseTeamNumericId(teamId: String): Long? =
        teamId.substringBefore(':').toLongOrNull()

    fun parseStandings(rawJson: String): List<StandingRow> {
        val dto = json.decodeFromString<LiigaStandingsResponse>(rawJson)
        val sorted = dto.season.sortedBy { it.ranking }
        val total = sorted.size
        return sorted.mapIndexed { idx, row ->
            val rank = if (row.ranking > 0) row.ranking else idx + 1
            val code = shortCodeFor(row.teamName, row.teamId)
            StandingRow(
                leagueId = LeagueId.LIIGA,
                rank = rank,
                teamCode = code,
                teamName = row.teamName,
                shortName = row.teamName,
                logoUrl = row.teamLogos?.lightBg ?: row.teamLogos?.darkBg,
                gamesPlayed = row.games,
                wins = row.wins,
                otWins = row.overtimeWins,
                otLosses = row.overtimeLosses,
                losses = row.losses,
                goalsFor = row.goals,
                goalsAgainst = row.goalsAgainst,
                goalDiff = row.goals - row.goalsAgainst,
                points = row.points,
                zone = LiveStandingsCalculator.classifyZone(LeagueId.LIIGA, rank, total)
            )
        }
    }

    fun parseGames(rawJson: String): List<HockeyGame> {
        val list = json.decodeFromString<List<LiigaGameDto>>(rawJson)
        return list.map { g ->
            val startMs = runCatching { Instant.parse(g.start).toEpochMilli() }.getOrDefault(0L)
            val status = mapStatus(g)
            val homeCode = shortCodeFor(g.homeTeam.teamName, g.homeTeam.teamId)
            val awayCode = shortCodeFor(g.awayTeam.teamName, g.awayTeam.teamId)
            val showScore = g.started || g.ended
            HockeyGame(
                id = g.id.toString(),
                leagueId = LeagueId.LIIGA,
                roundNumber = null,
                startTimeEpochMs = startMs,
                status = status,
                homeTeamCode = homeCode,
                homeTeamName = g.homeTeam.teamName,
                homeTeamLogoUrl = g.homeTeam.logos?.lightBg ?: g.homeTeam.logos?.darkBg,
                homeScore = if (showScore) g.homeTeam.goals else null,
                awayTeamCode = awayCode,
                awayTeamName = g.awayTeam.teamName,
                awayTeamLogoUrl = g.awayTeam.logos?.lightBg ?: g.awayTeam.logos?.darkBg,
                awayScore = if (showScore) g.awayTeam.goals else null,
                period = if (status.isLive) ((g.gameTime / 1200) + 1).coerceIn(1, 5) else null,
                periodClock = if (status.isLive) formatPeriodClock(g.gameTime) else null,
                venueName = g.iceRink?.name?.takeIf { it.isNotBlank() },
                overtime = status == GameStatus.FINAL_OT,
                shootout = status == GameStatus.FINAL_SO
            )
        }
    }

    fun extractTeams(standings: List<StandingRow>, games: List<HockeyGame>): List<HockeyTeam> {
        val byCode = linkedMapOf<String, HockeyTeam>()
        for (s in standings) {
            byCode[s.teamCode] = HockeyTeam(
                id = s.teamCode,
                leagueId = LeagueId.LIIGA,
                code = s.teamCode,
                shortName = s.shortName,
                fullName = s.teamName,
                logoUrl = s.logoUrl
            )
        }
        for (g in games) {
            if (g.homeTeamCode !in byCode) {
                byCode[g.homeTeamCode] = HockeyTeam(
                    id = g.homeTeamCode,
                    leagueId = LeagueId.LIIGA,
                    code = g.homeTeamCode,
                    shortName = g.homeTeamName,
                    fullName = g.homeTeamName,
                    logoUrl = g.homeTeamLogoUrl
                )
            }
            if (g.awayTeamCode !in byCode) {
                byCode[g.awayTeamCode] = HockeyTeam(
                    id = g.awayTeamCode,
                    leagueId = LeagueId.LIIGA,
                    code = g.awayTeamCode,
                    shortName = g.awayTeamName,
                    fullName = g.awayTeamName,
                    logoUrl = g.awayTeamLogoUrl
                )
            }
        }
        return byCode.values.sortedBy { it.fullName }
    }

    fun parseLiveOverview(rawJson: String): LiveGameUpdate? {
        val resp = json.decodeFromString<LiigaGameDetailResponse>(rawJson)
        val g = resp.game ?: return null
        val status = mapStatus(g)
        return LiveGameUpdate(
            gameId = g.id.toString(),
            status = status,
            homeScore = g.homeTeam.goals,
            awayScore = g.awayTeam.goals,
            period = ((g.gameTime / 1200) + 1).coerceIn(1, 5),
            periodClock = formatPeriodClock(g.gameTime)
        )
    }

    /**
     * Parses Liiga game detail + shotmap (with 12-player `playerStartPositions`) + Wisehockey
     * period stats. Applies all 5 verified production safeguards:
     * 1. Deduplicates duplicate shot rows (e.g. game 2701497), preferring populated positions / non-null xG.
     * 2. Clamps pixel coords to [0..1024] x [0..514].
     * 3. Joins team rosters via `teamId.substringBefore(':')`.
     * 4. Handles variable on-ice counts (8..12+) safely.
     * 5. Rotates shot + all `playerStartPositions[]` together by 180° when homeTeam is on rightTeam.
     */
    fun parseGameDetail(
        detailRaw: String?,
        shotmapRaw: String?,
        statsRaw: String?,
        baseGame: HockeyGame
    ): GameDetail {
        val detailDto = detailRaw?.let { runCatching { json.decodeFromString<LiigaGameDetailResponse>(it) }.getOrNull() }
        val gameDto = detailDto?.game
        val homeNumId = gameDto?.homeTeam?.teamId?.let { parseTeamNumericId(it) }
        val awayNumId = gameDto?.awayTeam?.teamId?.let { parseTeamNumericId(it) }

        val playersById = mutableMapOf<Long, Pair<LiigaPlayerDto, Boolean>>() // player -> isHome
        detailDto?.homeTeamPlayers?.forEach { playersById[it.id] = it to true }
        detailDto?.awayTeamPlayers?.forEach { playersById[it.id] = it to false }

        fun playerName(id: Long?): String? {
            val p = id?.let { playersById[it]?.first } ?: return null
            return listOf(p.firstName.trim(), p.lastName.trim())
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .takeIf { it.isNotBlank() }
        }

        // Goal assists lookup by (period, gameTime, scorerId)
        val goalMetaMap = mutableMapOf<Triple<Int, Int, Long>, LiigaGoalEventDto>()
        gameDto?.homeTeam?.goalEvents?.forEach { ge ->
            ge.scorerPlayerId?.let { sid -> goalMetaMap[Triple(ge.period, ge.gameTime, sid)] = ge }
        }
        gameDto?.awayTeam?.goalEvents?.forEach { ge ->
            ge.scorerPlayerId?.let { sid -> goalMetaMap[Triple(ge.period, ge.gameTime, sid)] = ge }
        }

        val rawShots = shotmapRaw?.let {
            runCatching { json.decodeFromString<List<LiigaShotDto>>(it) }.getOrNull()
        }.orEmpty()

        // Safeguard 1: Deduplicate identical shots (e.g. game 2701497 double rows), preferring enriched row
        data class ShotDedupKey(
            val period: Int,
            val gameTime: Int,
            val shooterId: Long?,
            val shotX: Int,
            val shotY: Int,
            val eventType: String
        )
        val dedupedShots = linkedMapOf<ShotDedupKey, LiigaShotDto>()
        for (shot in rawShots) {
            val key = ShotDedupKey(
                shot.period,
                shot.gameTime,
                shot.shooterId,
                shot.shotX.toInt(),
                shot.shotY.toInt(),
                shot.eventType
            )
            val existing = dedupedShots[key]
            if (existing == null ||
                (shot.playerStartPositions.size > existing.playerStartPositions.size) ||
                (shot.xg != null && existing.xg == null)
            ) {
                dedupedShots[key] = shot
            }
        }

        val events = dedupedShots.values
            .sortedWith(compareBy<LiigaShotDto>({ it.period }, { it.gameTime }))
            .mapIndexed { idx, shot ->
                val isHome = when {
                    homeNumId != null -> shot.shootingTeamId == homeNumId
                    awayNumId != null -> shot.shootingTeamId != awayNumId
                    else -> shot.shooterId?.let { playersById[it]?.second } ?: true
                }
                val teamCode = if (isHome) baseGame.homeTeamCode else baseGame.awayTeamCode

                // In Liiga Konva coordinates, leftTeam attacks RIGHT (+X) and rightTeam attacks LEFT (-X).
                // To normalize so HOME always attacks RIGHT: rotate 180° when homeTeam == rightTeam.
                val rotate180 = when {
                    homeNumId != null -> shot.rightTeam == homeNumId
                    else -> if (isHome) shot.shotX < 512f else shot.shotX > 512f
                }

                val mappedShot = RinkCoordinateMapper.mapLiigaPixel(shot.shotX, shot.shotY, rotate180)
                val playerPositions = shot.playerStartPositions.map { pos ->
                    val meta = playersById[pos.playerId]
                    val pDto = meta?.first
                    val pIsHome = meta?.second ?: false
                    val isGoalie = pDto?.role?.contains("GOAL", ignoreCase = true) == true
                    val mapped = RinkCoordinateMapper.mapLiigaPixel(pos.x, pos.y, rotate180)
                    OnIcePlayerPosition(
                        playerId = pos.playerId.toString(),
                        jerseyNumber = pDto?.jersey?.toString(),
                        fullName = playerName(pos.playerId),
                        isHomeTeam = pIsHome,
                        isGoalie = isGoalie,
                        xFraction = mapped.xFraction,
                        yFraction = mapped.yFraction
                    )
                }

                val outcome = when (shot.eventType.uppercase()) {
                    "GOAL" -> ShotOutcome.GOAL
                    "GOALIE_BLOCKED" -> ShotOutcome.SAVED
                    "MISSED" -> ShotOutcome.WIDE
                    "PLAYER_BLOCKED" -> ShotOutcome.BLOCKED
                    else -> ShotOutcome.UNKNOWN
                }
                val isGoal = outcome == ShotOutcome.GOAL
                val ge = if (isGoal && shot.shooterId != null) {
                    goalMetaMap[Triple(shot.period, shot.gameTime, shot.shooterId)]
                } else {
                    null
                }

                val assists = ge?.assistantPlayerIds?.mapNotNull { playerName(it) }.orEmpty()
                val strength = when {
                    shot.type.contains("PowerPlay", ignoreCase = true) -> "PP"
                    shot.type.contains("ShortHanded", ignoreCase = true) -> "SH"
                    else -> "EQ"
                }
                val detailLabel = buildString {
                    append(if (isGoal) strength else outcome.label)
                    shot.xg?.let { xg ->
                        append(" • xG %.2f".format(xg))
                    }
                }

                PlayByPlayEvent(
                    id = "liiga_${baseGame.id}_${shot.period}_${shot.gameTime}_$idx",
                    type = if (isGoal) PlayEventType.GOAL else PlayEventType.SHOT,
                    period = shot.period,
                    clock = formatPeriodClock(shot.gameTime),
                    teamCode = teamCode,
                    isHomeTeam = isHome,
                    playerName = playerName(shot.shooterId),
                    jerseyNumber = shot.shooterId?.let { playersById[it]?.first?.jersey?.toString() },
                    assists = assists,
                    detailLabel = detailLabel,
                    homeGoals = ge?.homeTeamScore,
                    awayGoals = ge?.awayTeamScore,
                    shotOutcome = outcome,
                    expectedGoal = shot.xg,
                    shotPlayerPositions = playerPositions,
                    shooterPlayerId = shot.shooterId?.toString(),
                    normalizedXFrac = mappedShot.xFraction,
                    normalizedYFrac = mappedShot.yFraction
                )
            }

        val statsDto = statsRaw?.let {
            runCatching { json.decodeFromString<LiigaGameStatsResponse>(it) }.getOrNull()
        }

        val periods = buildList {
            if (statsDto != null && statsDto.homeTeam.isNotEmpty()) {
                val awayByPer = statsDto.awayTeam.associateBy { it.period }
                statsDto.homeTeam.sortedBy { it.period }.forEach { hp ->
                    val ap = awayByPer[hp.period]
                    add(
                        PeriodScore(
                            periodNumber = hp.period,
                            label = if (hp.period <= 3) "P${hp.period}" else if (hp.period == 4) "OT" else "SO",
                            homeGoals = hp.goals,
                            awayGoals = ap?.goals ?: 0
                        )
                    )
                }
            }
        }

        val comparisons = buildWisehockeyStats(statsDto)

        return GameDetail(
            game = baseGame.copy(
                homeScore = gameDto?.homeTeam?.goals ?: baseGame.homeScore,
                awayScore = gameDto?.awayTeam?.goals ?: baseGame.awayScore
            ),
            periods = periods,
            headToHeadStats = comparisons,
            topScorers = emptyList(),
            playByPlay = events
        )
    }

    private fun buildWisehockeyStats(stats: LiigaGameStatsResponse?): List<GameStatComparison> {
        if (stats == null || stats.homeTeam.isEmpty()) return emptyList()
        val result = mutableListOf<GameStatComparison>()

        val hSog = stats.homeTeam.sumOf { it.shots }
        val aSog = stats.awayTeam.sumOf { it.shots }
        if (hSog > 0 || aSog > 0) {
            result += GameStatComparison("SOG", "Shots on Goal", "$hSog", "$aSog", hSog.toFloat(), aSog.toFloat())
        }

        val hPlayers = stats.homeTeam.flatMap { it.periodPlayerStats }
        val aPlayers = stats.awayTeam.flatMap { it.periodPlayerStats }
        val hPassTot = hPlayers.sumOf { it.totalPasses ?: 0 }
        val hPassSucc = hPlayers.sumOf { it.successfulPasses ?: 0 }
        val aPassTot = aPlayers.sumOf { it.totalPasses ?: 0 }
        val aPassSucc = aPlayers.sumOf { it.successfulPasses ?: 0 }
        if (hPassTot > 0 || aPassTot > 0) {
            val hPct = if (hPassTot > 0) (hPassSucc * 100f / hPassTot) else 0f
            val aPct = if (aPassTot > 0) (aPassSucc * 100f / aPassTot) else 0f
            result += GameStatComparison(
                key = "PASS",
                label = "Passes Completed",
                homeValue = "$hPassSucc/$hPassTot (%.0f%%)".format(hPct),
                awayValue = "$aPassSucc/$aPassTot (%.0f%%)".format(aPct),
                homeNumeric = hPassSucc.toFloat(),
                awayNumeric = aPassSucc.toFloat()
            )
        }

        val hPresTot = hPlayers.sumOf { it.playerPassesUnderPressure ?: 0 }
        val hPresSucc = hPlayers.sumOf { it.playerSuccessfulPassesUnderPressure ?: 0 }
        val aPresTot = aPlayers.sumOf { it.playerPassesUnderPressure ?: 0 }
        val aPresSucc = aPlayers.sumOf { it.playerSuccessfulPassesUnderPressure ?: 0 }
        if (hPresTot > 0 || aPresTot > 0) {
            result += GameStatComparison(
                key = "PPASS",
                label = "Passes Under Pressure",
                homeValue = "$hPresSucc/$hPresTot",
                awayValue = "$aPresSucc/$aPresTot",
                homeNumeric = hPresSucc.toFloat(),
                awayNumeric = aPresSucc.toFloat()
            )
        }

        val hFow = stats.homeTeam.sumOf { it.faceOffWins }
        val aFow = stats.awayTeam.sumOf { it.faceOffWins }
        if (hFow > 0 || aFow > 0) {
            result += GameStatComparison("FOW", "Faceoffs Won", "$hFow", "$aFow", hFow.toFloat(), aFow.toFloat())
        }

        val hDistKm = stats.homeTeam.sumOf { it.totalDistanceTravelled.toDouble() }.toFloat() / 1000f
        val aDistKm = stats.awayTeam.sumOf { it.totalDistanceTravelled.toDouble() }.toFloat() / 1000f
        if (hDistKm > 0f || aDistKm > 0f) {
            result += GameStatComparison(
                key = "DIST",
                label = "Skating Distance",
                homeValue = "%.1f km".format(hDistKm),
                awayValue = "%.1f km".format(aDistKm),
                homeNumeric = hDistKm,
                awayNumeric = aDistKm
            )
        }

        val hPim = stats.homeTeam.sumOf { it.penaltyMinutes }
        val aPim = stats.awayTeam.sumOf { it.penaltyMinutes }
        result += GameStatComparison("PIM", "Penalty Minutes", "$hPim min", "$aPim min", hPim.toFloat(), aPim.toFloat())

        return result
    }

    private fun mapStatus(g: LiigaGameDto): GameStatus = when {
        g.ended -> when (g.finishedType?.uppercase()) {
            "ENDED_DURING_EXTENDED_GAME_TIME" -> GameStatus.FINAL_OT
            "ENDED_DURING_WINNING_SHOT_COMPETITION" -> GameStatus.FINAL_SO
            else -> GameStatus.FINAL
        }
        g.started -> GameStatus.LIVE
        else -> GameStatus.SCHEDULED
    }

    private fun formatPeriodClock(totalSeconds: Int): String {
        val inPeriod = (totalSeconds % 1200).coerceAtLeast(0)
        val m = inPeriod / 60
        val s = inPeriod % 60
        return "%02d:%02d".format(m, s)
    }
}
