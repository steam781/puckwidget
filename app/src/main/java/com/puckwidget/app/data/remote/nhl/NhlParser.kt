package com.puckwidget.app.data.remote.nhl

import com.puckwidget.app.domain.LiveStandingsCalculator
import com.puckwidget.app.domain.NhlPassingReconstructor
import com.puckwidget.app.domain.RinkCoordinateMapper
import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.GameStatComparison
import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.GoalTrackingReplay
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
import com.puckwidget.app.domain.model.TopScorer
import com.puckwidget.app.domain.model.TrackingFrame
import kotlinx.serialization.json.Json
import java.time.Instant

object NhlParser {

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    fun parseStandings(rawJson: String): List<StandingRow> {
        val dto = json.decodeFromString<NhlStandingsResponse>(rawJson)
        val sorted = dto.standings.sortedWith(
            compareByDescending<NhlStandingRowDto> { it.points }
                .thenByDescending { it.regulationWins }
                .thenByDescending { it.wins }
                .thenByDescending { it.goalDifferential }
        )
        val total = sorted.size
        return sorted.mapIndexed { idx, row ->
            val rank = idx + 1
            val code = row.teamAbbrev.default.trim()
            val otWins = (row.wins - row.regulationWins).coerceAtLeast(0)
            StandingRow(
                leagueId = LeagueId.NHL,
                rank = rank,
                teamCode = code,
                teamName = row.teamName.default.ifBlank { code },
                shortName = row.teamCommonName.default.ifBlank { code },
                logoUrl = row.teamLogo,
                gamesPlayed = row.gamesPlayed,
                wins = row.regulationWins,
                otWins = otWins,
                otLosses = row.otLosses,
                losses = row.losses,
                goalsFor = row.goalFor,
                goalsAgainst = row.goalAgainst,
                goalDiff = row.goalDifferential,
                points = row.points,
                zone = LiveStandingsCalculator.classifyZone(LeagueId.NHL, rank, total)
            )
        }
    }

    fun parseSchedule(rawJson: String): List<HockeyGame> {
        val dto = json.decodeFromString<NhlScheduleResponse>(rawJson)
        return dto.gameWeek.flatMap { day ->
            day.games.map { g ->
                val status = mapGameState(g.gameState, g.gameOutcome?.lastPeriodType)
                val startMs = runCatching { Instant.parse(g.startTimeUTC).toEpochMilli() }
                    .getOrDefault(0L)
                HockeyGame(
                    id = g.id.toString(),
                    leagueId = LeagueId.NHL,
                    roundNumber = null,
                    startTimeEpochMs = startMs,
                    status = status,
                    homeTeamCode = g.homeTeam.abbrev.trim(),
                    homeTeamName = g.homeTeam.commonName.default.ifBlank { g.homeTeam.abbrev },
                    homeTeamLogoUrl = g.homeTeam.logo,
                    homeScore = g.homeTeam.score,
                    awayTeamCode = g.awayTeam.abbrev.trim(),
                    awayTeamName = g.awayTeam.commonName.default.ifBlank { g.awayTeam.abbrev },
                    awayTeamLogoUrl = g.awayTeam.logo,
                    awayScore = g.awayTeam.score,
                    period = g.periodDescriptor?.number?.takeIf { status.isLive },
                    periodClock = null,
                    venueName = g.venue?.default?.takeIf { it.isNotBlank() },
                    overtime = status == GameStatus.FINAL_OT,
                    shootout = status == GameStatus.FINAL_SO
                )
            }
        }
    }

    fun extractTeams(standings: List<StandingRow>, games: List<HockeyGame>): List<HockeyTeam> {
        val byCode = linkedMapOf<String, HockeyTeam>()
        for (s in standings) {
            byCode[s.teamCode] = HockeyTeam(
                id = s.teamCode,
                leagueId = LeagueId.NHL,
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
                    leagueId = LeagueId.NHL,
                    code = g.homeTeamCode,
                    shortName = g.homeTeamName,
                    fullName = g.homeTeamName,
                    logoUrl = g.homeTeamLogoUrl
                )
            }
            if (g.awayTeamCode !in byCode) {
                byCode[g.awayTeamCode] = HockeyTeam(
                    id = g.awayTeamCode,
                    leagueId = LeagueId.NHL,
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
        val dto = json.decodeFromString<NhlLandingResponse>(rawJson)
        val hs = dto.homeTeam.score ?: return null
        val ascore = dto.awayTeam.score ?: return null
        val status = when {
            dto.clock?.inIntermission == true && (dto.gameState == "LIVE" || dto.gameState == "CRIT") ->
                GameStatus.INTERMISSION
            else -> mapGameState(dto.gameState, null)
        }
        return LiveGameUpdate(
            gameId = dto.id.toString(),
            status = status,
            homeScore = hs,
            awayScore = ascore,
            period = dto.periodDescriptor?.number,
            periodClock = dto.clock?.timeRemaining?.takeIf { it.isNotBlank() }
        )
    }

    fun parseGameDetail(
        pbpRaw: String,
        landingRaw: String?,
        baseGame: HockeyGame
    ): GameDetail {
        val pbp = json.decodeFromString<NhlPlayByPlayResponse>(pbpRaw)
        val landing = landingRaw?.let { runCatching { json.decodeFromString<NhlLandingResponse>(it) }.getOrNull() }

        val replayByEventId = mutableMapOf<Int, String>()
        landing?.summary?.scoring?.forEach { period ->
            period.goals.forEach { g ->
                if (g.eventId != null && !g.pptReplayUrl.isNullOrBlank()) {
                    replayByEventId[g.eventId] = g.pptReplayUrl
                }
            }
        }

        val rosterById = pbp.rosterSpots.associateBy { it.playerId }
        val homeTeamId = pbp.homeTeam.id
        val homeCode = pbp.homeTeam.abbrev.ifBlank { baseGame.homeTeamCode }
        val awayCode = pbp.awayTeam.abbrev.ifBlank { baseGame.awayTeamCode }

        fun playerName(pid: Long?): String? {
            val r = pid?.let { rosterById[it] } ?: return null
            return listOf(r.firstName.default.trim(), r.lastName.default.trim())
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .takeIf { it.isNotBlank() }
        }

        val events = mutableListOf<PlayByPlayEvent>()
        val homeGoalsByPeriod = mutableMapOf<Int, Int>()
        val awayGoalsByPeriod = mutableMapOf<Int, Int>()
        val pointsByPlayer = mutableMapOf<Long, Pair<String, Int>>()
        var homeSog = 0
        var awaySog = 0
        var homeHits = 0
        var awayHits = 0
        var homeBlocks = 0
        var awayBlocks = 0
        var homePim = 0
        var awayPim = 0

        for (play in pbp.plays.sortedBy { it.sortOrder }) {
            val perNum = play.periodDescriptor?.number ?: 1
            val details = play.details
            val ownerTeamId = details?.eventOwnerTeamId
            val isHome = ownerTeamId == homeTeamId
            val teamCode = if (isHome) homeCode else awayCode

            when (play.typeDescKey) {
                "goal", "shot-on-goal", "missed-shot", "blocked-shot" -> {
                    val isGoal = play.typeDescKey == "goal"
                    val isShootout = play.periodDescriptor?.periodType == "SO"
                    if (isGoal && !isShootout) {
                        if (isHome) {
                            homeGoalsByPeriod[perNum] = (homeGoalsByPeriod[perNum] ?: 0) + 1
                            homeSog++
                        } else {
                            awayGoalsByPeriod[perNum] = (awayGoalsByPeriod[perNum] ?: 0) + 1
                            awaySog++
                        }
                    } else if (play.typeDescKey == "shot-on-goal" && !isShootout) {
                        if (isHome) homeSog++ else awaySog++
                    } else if (play.typeDescKey == "blocked-shot") {
                        // In NHL PBP, eventOwnerTeamId on blocked-shot is the blocking team
                        if (isHome) homeBlocks++ else awayBlocks++
                    }

                    // For blocked shots, the shooter is on the opposite team of eventOwnerTeamId
                    val shooterId = if (isGoal) details?.scoringPlayerId else details?.shootingPlayerId
                    val shooterSpot = shooterId?.let { rosterById[it] }
                    val shooterIsHome = if (shooterSpot != null) shooterSpot.teamId == homeTeamId else isHome
                    val shooterTeamCode = if (shooterIsHome) homeCode else awayCode

                    val outcome = when (play.typeDescKey) {
                        "goal" -> ShotOutcome.GOAL
                        "shot-on-goal" -> ShotOutcome.SAVED
                        "blocked-shot" -> ShotOutcome.BLOCKED
                        "missed-shot" -> {
                            val r = details?.reason?.lowercase().orEmpty()
                            if (r.contains("post") || r.contains("crossbar")) ShotOutcome.POST else ShotOutcome.WIDE
                        }
                        else -> ShotOutcome.UNKNOWN
                    }

                    val a1Id = details?.assist1PlayerId
                    val a2Id = details?.assist2PlayerId
                    val assists = listOfNotNull(playerName(a1Id), playerName(a2Id))

                    if (isGoal && !isShootout) {
                        listOfNotNull(shooterId, a1Id, a2Id).forEach { pid ->
                            val cur = pointsByPlayer[pid]
                            val tCode = if (rosterById[pid]?.teamId == homeTeamId) homeCode else awayCode
                            pointsByPlayer[pid] = tCode to ((cur?.second ?: 0) + 1)
                        }
                    }

                    val mappedPt = if (details?.xCoord != null && details.yCoord != null) {
                        RinkCoordinateMapper.mapNhlPbpFeet(
                            xCoordFt = details.xCoord,
                            yCoordFt = details.yCoord,
                            homeTeamDefendingSide = play.homeTeamDefendingSide,
                            isHomeTeam = shooterIsHome
                        )
                    } else {
                        null
                    }

                    val replayUrl = play.pptReplayUrl?.takeIf { it.isNotBlank() }
                        ?: details?.pptReplayUrl?.takeIf { it.isNotBlank() }
                        ?: replayByEventId[play.eventId]

                    val detailLabel = buildString {
                        if (isShootout) append("SO")
                        val st = details?.shotType?.replaceFirstChar { it.uppercase() }
                        if (!st.isNullOrBlank()) {
                            if (isNotEmpty()) append(" • ")
                            append(st)
                        }
                        if (!isGoal) {
                            if (isNotEmpty()) append(" • ")
                            append(outcome.label)
                        }
                    }.takeIf { it.isNotBlank() }

                    events += PlayByPlayEvent(
                        id = "nhl_${pbp.id}_${play.eventId}",
                        type = if (isGoal) PlayEventType.GOAL else PlayEventType.SHOT,
                        period = if (isShootout) 5 else perNum,
                        clock = play.timeInPeriod,
                        teamCode = shooterTeamCode,
                        isHomeTeam = shooterIsHome,
                        playerName = playerName(shooterId),
                        jerseyNumber = shooterSpot?.sweaterNumber?.toString(),
                        assists = assists,
                        detailLabel = detailLabel,
                        homeGoals = details?.homeScore,
                        awayGoals = details?.awayScore,
                        shotOutcome = outcome,
                        trackingReplayUrl = replayUrl,
                        shooterPlayerId = shooterId?.toString(),
                        primaryAssistPlayerId = a1Id?.toString(),
                        secondaryAssistPlayerId = a2Id?.toString(),
                        goaliePlayerId = details?.goalieInNetId?.toString(),
                        homeTeamDefendingSide = play.homeTeamDefendingSide,
                        normalizedXFrac = mappedPt?.xFraction,
                        normalizedYFrac = mappedPt?.yFraction
                    )
                }

                "penalty" -> {
                    val mins = details?.duration ?: 2
                    if (isHome) homePim += mins else awayPim += mins
                    val offenderId = details?.committedByPlayerId
                    val offenderSpot = offenderId?.let { rosterById[it] }
                    val offence = details?.descKey?.replace("-", " ")?.replaceFirstChar { it.uppercase() } ?: "Penalty"
                    events += PlayByPlayEvent(
                        id = "nhl_${pbp.id}_${play.eventId}",
                        type = PlayEventType.PENALTY,
                        period = perNum,
                        clock = play.timeInPeriod,
                        teamCode = teamCode,
                        isHomeTeam = isHome,
                        playerName = playerName(offenderId),
                        jerseyNumber = offenderSpot?.sweaterNumber?.toString(),
                        detailLabel = "$offence • $mins min"
                    )
                }

                "hit" -> {
                    if (isHome) homeHits++ else awayHits++
                }

                "period-end" -> {
                    val perLabel = when (perNum) {
                        4 -> "Overtime"
                        5 -> "Shootout"
                        else -> "Period $perNum"
                    }
                    events += PlayByPlayEvent(
                        id = "nhl_${pbp.id}_per_${play.eventId}",
                        type = PlayEventType.PERIOD,
                        period = perNum,
                        clock = "",
                        teamCode = "",
                        isHomeTeam = true,
                        playerName = null,
                        jerseyNumber = null,
                        detailLabel = "End of $perLabel"
                    )
                }
            }
        }

        val maxPeriod = maxOf(
            3,
            homeGoalsByPeriod.keys.maxOrNull() ?: 0,
            awayGoalsByPeriod.keys.maxOrNull() ?: 0
        )
        val periods = (1..maxPeriod).map { p ->
            PeriodScore(
                periodNumber = p,
                label = if (p <= 3) "P$p" else if (p == 4) "OT" else "SO",
                homeGoals = homeGoalsByPeriod[p] ?: 0,
                awayGoals = awayGoalsByPeriod[p] ?: 0
            )
        }

        val finalHomeSog = pbp.homeTeam.sog ?: homeSog
        val finalAwaySog = pbp.awayTeam.sog ?: awaySog
        val stats = buildList {
            if (finalHomeSog > 0 || finalAwaySog > 0) {
                add(GameStatComparison("SOG", "Shots on Goal", "$finalHomeSog", "$finalAwaySog", finalHomeSog.toFloat(), finalAwaySog.toFloat()))
            }
            if (homeHits > 0 || awayHits > 0) {
                add(GameStatComparison("Hits", "Hits", "$homeHits", "$awayHits", homeHits.toFloat(), awayHits.toFloat()))
            }
            if (homeBlocks > 0 || awayBlocks > 0) {
                add(GameStatComparison("BkS", "Blocked Shots", "$homeBlocks", "$awayBlocks", homeBlocks.toFloat(), awayBlocks.toFloat()))
            }
            if (homePim > 0 || awayPim > 0) {
                add(GameStatComparison("PIM", "Penalty Minutes", "$homePim min", "$awayPim min", homePim.toFloat(), awayPim.toFloat()))
            }
        }

        val topScorers = pointsByPlayer.entries
            .sortedByDescending { it.value.second }
            .take(5)
            .map { (pid, pair) ->
                TopScorer(
                    id = pid.toString(),
                    fullName = playerName(pid) ?: "#$pid",
                    teamCode = pair.first,
                    points = pair.second
                )
            }

        return GameDetail(
            game = baseGame.copy(
                homeScore = pbp.homeTeam.score ?: baseGame.homeScore,
                awayScore = pbp.awayTeam.score ?: baseGame.awayScore
            ),
            periods = periods,
            headToHeadStats = stats,
            topScorers = topScorers,
            playByPlay = events
        )
    }

    fun parseSpriteReplay(
        rawJson: String,
        event: PlayByPlayEvent,
        homeTeamCode: String
    ): GoalTrackingReplay? {
        val rawFrames = json.decodeFromString<List<NhlSpriteFrameDto>>(rawJson)
        if (rawFrames.isEmpty()) return null

        val rotate180 = event.homeTeamDefendingSide.equals("right", ignoreCase = true)
        val playerNames = mutableMapOf<String, String>()
        event.shooterPlayerId?.let { pid ->
            event.playerName?.let { playerNames[pid] = it }
        }
        event.primaryAssistPlayerId?.let { pid ->
            event.assists.getOrNull(0)?.let { playerNames[pid] = it }
        }
        event.secondaryAssistPlayerId?.let { pid ->
            event.assists.getOrNull(1)?.let { playerNames[pid] = it }
        }

        val goalieId = event.goaliePlayerId
        val frames = rawFrames.mapNotNull { frame ->
            val puck = frame.onIce["1"] ?: return@mapNotNull null
            val puckPt = RinkCoordinateMapper.mapNhlSpriteInches(puck.x, puck.y, rotate180)
            val players = frame.onIce.entries
                .filter { it.key != "1" }
                .map { (_, ent) ->
                    val pid = (ent.playerId ?: ent.id).toString()
                    val isHome = ent.teamAbbrev?.equals(homeTeamCode, ignoreCase = true) == true
                    val pt = RinkCoordinateMapper.mapNhlSpriteInches(ent.x, ent.y, rotate180)
                    OnIcePlayerPosition(
                        playerId = pid,
                        jerseyNumber = ent.sweaterNumber?.toString(),
                        fullName = playerNames[pid],
                        isHomeTeam = isHome,
                        isGoalie = pid == goalieId,
                        xFraction = pt.xFraction,
                        yFraction = pt.yFraction
                    )
                }
            TrackingFrame(
                timestampDs = frame.timeStamp,
                puckXFrac = puckPt.xFraction,
                puckYFrac = puckPt.yFraction,
                players = players
            )
        }

        if (frames.isEmpty()) return null

        return NhlPassingReconstructor.reconstruct(
            eventId = event.id,
            frames = frames,
            scoringPlayerId = event.shooterPlayerId,
            assist1PlayerId = event.primaryAssistPlayerId,
            assist2PlayerId = event.secondaryAssistPlayerId,
            goaliePlayerId = goalieId,
            isHomeGoal = event.isHomeTeam,
            playerNames = playerNames
        )
    }

    private fun mapGameState(state: String, lastPeriodType: String?): GameStatus = when (state.uppercase()) {
        "LIVE", "CRIT" -> GameStatus.LIVE
        "FINAL", "OFF" -> when (lastPeriodType?.uppercase()) {
            "SO" -> GameStatus.FINAL_SO
            "OT" -> GameStatus.FINAL_OT
            else -> GameStatus.FINAL
        }
        "PPD" -> GameStatus.POSTPONED
        else -> GameStatus.SCHEDULED
    }
}
