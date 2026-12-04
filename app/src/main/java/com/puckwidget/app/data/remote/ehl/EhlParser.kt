package com.puckwidget.app.data.remote.ehl

import com.puckwidget.app.domain.RinkCoordinateMapper
import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.GameStatComparison
import com.puckwidget.app.domain.model.GoalCageTarget
import com.puckwidget.app.domain.model.GoalieGameStat
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.PeriodScore
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.PlayEventType
import com.puckwidget.app.domain.model.ShotOutcome
import com.puckwidget.app.domain.model.TopScorer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.abs

object EhlParser {

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    /**
     * Resolves the numeric NIHF match ID (e.g., "8393682") from EHL's `games_games` module
     * by matching start timestamp (±15 min) + venue / score.
     */
    fun findNihfGameId(gamesGamesRaw: String, targetGame: HockeyGame): String? {
        if (gamesGamesRaw.isBlank()) return null
        val blocks = runCatching { json.decodeFromString<List<EhlGamesTableBlockDto>>(gamesGamesRaw) }
            .getOrNull() ?: return null
        val rows = blocks.flatMap { it.stats }
        if (rows.isEmpty()) return null

        val targetVenue = targetGame.venueName?.trim().orEmpty()
        var bestId: String? = null
        var bestScore = -1

        for (row in rows) {
            val gid = row.info?.gameId?.trim().orEmpty()
            if (gid.isBlank()) continue
            val rowEpochMs = runCatching {
                OffsetDateTime.parse(row.DateTime).toInstant().toEpochMilli()
            }.recoverCatching {
                Instant.parse(row.DateTime).toEpochMilli()
            }.getOrNull() ?: continue

            val dtMs = abs(rowEpochMs - targetGame.startTimeEpochMs)
            if (dtMs > 18L * 60L * 60L * 1000L) continue // must be same matchday

            var matchScore = 0
            if (dtMs <= 15L * 60L * 1000L) matchScore += 5
            if (targetVenue.isNotBlank() && row.Venue.equals(targetVenue, ignoreCase = true)) {
                matchScore += 6
            }
            if (targetGame.homeScore != null && targetGame.awayScore != null &&
                row.GameScore?.homeScore == targetGame.homeScore &&
                row.GameScore?.awayScore == targetGame.awayScore
            ) {
                matchScore += 4
            }
            if (matchScore > bestScore && matchScore >= 6) {
                bestScore = matchScore
                bestId = gid
            }
        }
        return bestId
    }

    /**
     * Maps NIHF Wisehockey `shotDirection` intervals onto a verified 2D [GoalCageTarget]:
     * - On-net 3x2 grid: horizontal in [-1, 1], vertical in [0, 1]
     * - Off-target surround: wide-left [-2,-1], wide-right [1,2], high/over-crossbar vertical [1,2]
     */
    fun mapGoalCageTarget(dir: NihfShotDirectionDto?): GoalCageTarget? {
        if (dir == null || dir.horizontal.size < 2 || dir.vertical.size < 2) return null
        val hMin = dir.horizontal[0]
        val hMax = dir.horizontal[1]
        val vMin = dir.vertical[0]
        val vMax = dir.vertical[1]
        val hLimMin = dir.goalHorizontalLimits.getOrElse(0) { -1f }
        val hLimMax = dir.goalHorizontalLimits.getOrElse(1) { 1f }
        val vLimMin = dir.goalVerticalLimits.getOrElse(0) { 0f }
        val vLimMax = dir.goalVerticalLimits.getOrElse(1) { 1f }

        val isOnNet = hMin >= hLimMin - 0.01f &&
            hMax <= hLimMax + 0.01f &&
            vMin >= vLimMin - 0.01f &&
            vMax <= vLimMax + 0.01f

        val label = when {
            !isOnNet && hMax <= hLimMin + 0.01f -> "Wide Left"
            !isOnNet && hMin >= hLimMax - 0.01f -> "Wide Right"
            !isOnNet && vMin >= vLimMax - 0.01f -> "Over Crossbar"
            !isOnNet -> "Off Target"
            else -> {
                val row = if (vMin >= 0.45f) "Top" else "Low"
                val col = when {
                    hMax <= -0.25f -> "Left"
                    hMin >= 0.25f -> "Right"
                    else -> "Center"
                }
                "$row $col"
            }
        }

        return GoalCageTarget(
            hMin = hMin,
            hMax = hMax,
            vMin = vMin,
            vMax = vMax,
            isOnNet = isOnNet,
            zoneLabel = label
        )
    }

    fun parseMatchDetail(
        shotsRaw: String,
        playersRaw: String?,
        goaliesRaw: String?,
        baseGame: HockeyGame
    ): GameDetail {
        val shotsResp = json.decodeFromString<NihfShotsResponse>(shotsRaw)
        val players = playersRaw?.let {
            runCatching { json.decodeFromString<List<NihfPlayerStatDto>>(it) }.getOrNull()
        }.orEmpty()
        val goaliesDto = goaliesRaw?.let {
            runCatching { json.decodeFromString<List<NihfGoalieStatDto>>(it) }.getOrNull()
        }.orEmpty()

        val playerById = players.associateBy { it.personId.toString() }

        var homeRunning = 0
        var awayRunning = 0
        val homeGoalsPerPeriod = mutableMapOf<Int, Int>()
        val awayGoalsPerPeriod = mutableMapOf<Int, Int>()
        var homeSog = 0
        var awaySog = 0
        var homeOffTarget = 0
        var awayOffTarget = 0
        var homeLateral = 0
        var awayLateral = 0
        var homeScreened = 0
        var awayScreened = 0
        var homeMaxKmh = 0f
        var awayMaxKmh = 0f

        val sortedShots = shotsResp.shots.sortedWith(
            compareBy<NihfShotDto>({ it.period }, { it.secondsFromPeriodStart })
        )

        val events = sortedShots.mapIndexed { idx, shot ->
            val isHome = shot.team.equals("Home", ignoreCase = true)
            val teamCode = if (isHome) baseGame.homeTeamCode else baseGame.awayTeamCode
            val cageTarget = mapGoalCageTarget(shot.shotDirection)
            val isGoal = shot.result.equals("Goal", ignoreCase = true)

            // Mandatory EHL safeguard: off-target intervals outside [-1,1]x[0,1] are labeled "Saved" by API -> reclassify as WIDE
            val outcome = when {
                isGoal -> ShotOutcome.GOAL
                cageTarget != null && !cageTarget.isOnNet -> ShotOutcome.WIDE
                else -> ShotOutcome.SAVED
            }

            if (isGoal) {
                if (isHome) {
                    homeRunning++
                    homeGoalsPerPeriod[shot.period] = (homeGoalsPerPeriod[shot.period] ?: 0) + 1
                    homeSog++
                } else {
                    awayRunning++
                    awayGoalsPerPeriod[shot.period] = (awayGoalsPerPeriod[shot.period] ?: 0) + 1
                    awaySog++
                }
            } else if (outcome == ShotOutcome.WIDE) {
                if (isHome) homeOffTarget++ else awayOffTarget++
            } else {
                if (isHome) homeSog++ else awaySog++
            }

            if (shot.fromLateralPass) {
                if (isHome) homeLateral++ else awayLateral++
            }
            if (shot.screeningPlayers.isNotEmpty()) {
                if (isHome) homeScreened++ else awayScreened++
            }

            val speedKmh = shot.speed.takeIf { it > 1f }?.let { it * 3.6f }
            if (speedKmh != null) {
                if (isHome && speedKmh > homeMaxKmh) homeMaxKmh = speedKmh
                if (!isHome && speedKmh > awayMaxKmh) awayMaxKmh = speedKmh
            }

            val pMeta = playerById[shot.shooter]
            val pName = pMeta?.let {
                listOf(it.firstName.trim(), it.lastName.trim())
                    .filter { s -> s.isNotBlank() }
                    .joinToString(" ")
                    .takeIf { s -> s.isNotBlank() }
            }

            val pt = RinkCoordinateMapper.mapEhlMeters(shot.startXPosition, shot.startYPosition)
            val detail = buildString {
                if (cageTarget != null) append(cageTarget.zoneLabel) else append(outcome.label)
                if (speedKmh != null) append(" • %.0f km/h".format(speedKmh))
                if (shot.fromLateralPass) append(" • Lateral pass")
                if (shot.screeningPlayers.isNotEmpty()) append(" • Screened")
            }

            PlayByPlayEvent(
                id = "ehl_${baseGame.id}_${shot.period}_${shot.secondsFromPeriodStart}_$idx",
                type = if (isGoal) PlayEventType.GOAL else PlayEventType.SHOT,
                period = shot.period,
                clock = formatClock(shot.secondsFromPeriodStart),
                teamCode = teamCode,
                isHomeTeam = isHome,
                playerName = pName,
                jerseyNumber = pMeta?.shirtNo?.takeIf { it.isNotBlank() },
                detailLabel = detail,
                homeGoals = if (isGoal) homeRunning else null,
                awayGoals = if (isGoal) awayRunning else null,
                shotOutcome = outcome,
                shotSpeedKmh = speedKmh,
                fromLateralPass = shot.fromLateralPass,
                screeningPlayerCount = shot.screeningPlayers.size,
                goalCageTarget = cageTarget,
                shooterPlayerId = shot.shooter.takeIf { it.isNotBlank() },
                normalizedXFrac = pt.xFraction,
                normalizedYFrac = pt.yFraction
            )
        }

        val maxPeriod = maxOf(
            3,
            homeGoalsPerPeriod.keys.maxOrNull() ?: 0,
            awayGoalsPerPeriod.keys.maxOrNull() ?: 0
        )
        val periods = (1..maxPeriod).map { p ->
            PeriodScore(
                periodNumber = p,
                label = if (p <= 3) "P$p" else if (p == 4) "OT" else "SO",
                homeGoals = homeGoalsPerPeriod[p] ?: 0,
                awayGoals = awayGoalsPerPeriod[p] ?: 0
            )
        }

        val stats = buildList {
            if (homeSog > 0 || awaySog > 0) {
                add(GameStatComparison("SOG", "Shots on Goal", "$homeSog", "$awaySog", homeSog.toFloat(), awaySog.toFloat()))
            }
            if (homeOffTarget > 0 || awayOffTarget > 0) {
                add(GameStatComparison("MISS", "Off-Target Shots", "$homeOffTarget", "$awayOffTarget", homeOffTarget.toFloat(), awayOffTarget.toFloat()))
            }
            if (homeMaxKmh > 0f || awayMaxKmh > 0f) {
                add(GameStatComparison("SPD", "Hardest Shot", "%.0f km/h".format(homeMaxKmh), "%.0f km/h".format(awayMaxKmh), homeMaxKmh, awayMaxKmh))
            }
            if (homeLateral > 0 || awayLateral > 0) {
                add(GameStatComparison("LAT", "Shots Off Lateral Pass", "$homeLateral", "$awayLateral", homeLateral.toFloat(), awayLateral.toFloat()))
            }
            if (homeScreened > 0 || awayScreened > 0) {
                add(GameStatComparison("SCR", "Screened Shots", "$homeScreened", "$awayScreened", homeScreened.toFloat(), awayScreened.toFloat()))
            }
        }

        val goalies = goaliesDto
            .filter { it.shots > 0 || it.sv > 0 || it.ga > 0 }
            .map { gk ->
                val pct = if (gk.svPct > 1f) gk.svPct / 100f
                else if (gk.svPct > 0f) gk.svPct
                else if (gk.shots > 0) gk.sv.toFloat() / gk.shots.toFloat()
                else 0f
                GoalieGameStat(
                    playerName = "${gk.firstName.trim()} ${gk.lastName.trim()}".trim().ifBlank { "Goaltender" },
                    teamCode = gk.teamShortName.ifBlank { baseGame.homeTeamCode },
                    isHomeTeam = gk.teamShortName.equals(baseGame.homeTeamCode, ignoreCase = true),
                    saves = gk.sv,
                    shotsAgainst = gk.shots,
                    goalsAgainst = gk.ga,
                    savePercentage = pct
                )
            }

        val topScorers = players
            .filter { it.pts > 0 }
            .sortedByDescending { it.pts }
            .take(5)
            .map { p ->
                TopScorer(
                    id = p.personId.toString(),
                    fullName = "${p.firstName.trim()} ${p.lastName.trim()}".trim(),
                    teamCode = p.teamShortName,
                    points = p.pts
                )
            }

        return GameDetail(
            game = baseGame,
            periods = periods,
            headToHeadStats = stats,
            topScorers = topScorers,
            playByPlay = events,
            goalieStats = goalies
        )
    }

    private fun formatClock(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        return "%02d:%02d".format(s / 60, s % 60)
    }
}
