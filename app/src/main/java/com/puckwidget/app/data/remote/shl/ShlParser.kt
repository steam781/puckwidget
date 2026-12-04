package com.puckwidget.app.data.remote.shl

import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.GameStatComparison
import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.GoalieGameStat
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.HockeyTeam
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.LiveGameUpdate
import com.puckwidget.app.domain.model.PeriodScore
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.PlayEventType
import com.puckwidget.app.domain.model.StandingRow
import com.puckwidget.app.domain.model.StandingZone
import com.puckwidget.app.domain.model.TopScorer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object ShlParser {

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val stockholmZone = ZoneId.of("Europe/Stockholm")
    private val localDateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun parseSeasonFilter(rawJson: String): ShlSeasonFilterResponse =
        json.decodeFromString(rawJson)

    fun extractSeasonLabel(filter: ShlSeasonFilterResponse): String {
        val activeSeason = filter.season.firstOrNull { it.uuid == filter.defaultSsgtFilter.season }
        return activeSeason?.names?.firstOrNull()?.translation
            ?: activeSeason?.code
            ?: "SHL"
    }

    fun parseSchedule(rawJson: String): List<HockeyGame> {
        val dto = json.decodeFromString<ShlScheduleResponse>(rawJson)
        return dto.gameInfo.map { mapScheduleGame(it) }
    }

    fun parseStandings(rawJson: String): List<StandingRow> {
        val modules = json.decodeFromString<List<ShlStandingsModuleDto>>(rawJson)
        val rows = modules.firstOrNull()?.stats.orEmpty()
        return rows.mapIndexed { idx, row ->
            val rank = if (row.rank > 0) row.rank else idx + 1
            val info = row.info
            val code = (info?.code?.takeIf { it.isNotBlank() }
                ?: info?.teamCode?.takeIf { it.isNotBlank() }
                ?: info?.teamNames?.code?.takeIf { it.isNotBlank() }
                ?: "SHL").trim()
            val fullName = (info?.siteDisplayName?.takeIf { it.isNotBlank() }
                ?: info?.teamNames?.long?.takeIf { it.isNotBlank() }
                ?: code).trim()
            val shortName = (info?.teamNames?.short?.takeIf { it.isNotBlank() }
                ?: info?.teamNames?.shortSite?.takeIf { it.isNotBlank() }
                ?: fullName).trim()
            val logoUrl = info?.logo?.takeIf { it.isNotBlank() }
                ?: info?.teamMedia?.takeIf { it.isNotBlank() }

            StandingRow(
                leagueId = LeagueId.SHL,
                rank = rank,
                teamCode = code,
                teamName = fullName,
                shortName = shortName,
                logoUrl = logoUrl,
                gamesPlayed = row.gp,
                wins = row.w,
                otWins = row.otw,
                otLosses = row.otl,
                losses = row.l,
                goalsFor = row.g,
                goalsAgainst = row.ga,
                goalDiff = row.diff,
                points = row.points,
                zone = classifyShlZone(rank)
            )
        }.sortedBy { it.rank }
    }

    fun extractTeams(games: List<HockeyGame>, standings: List<StandingRow>): List<HockeyTeam> {
        val fromStandings = standings.associateBy({ it.teamCode }) { row ->
            HockeyTeam(
                id = row.teamCode,
                leagueId = LeagueId.SHL,
                code = row.teamCode,
                shortName = row.shortName,
                fullName = row.teamName,
                logoUrl = row.logoUrl
            )
        }.toMutableMap()

        for (game in games) {
            fromStandings.putIfAbsent(
                game.homeTeamCode,
                HockeyTeam(
                    id = game.homeTeamCode,
                    leagueId = LeagueId.SHL,
                    code = game.homeTeamCode,
                    shortName = game.homeTeamName,
                    fullName = game.homeTeamName,
                    logoUrl = game.homeTeamLogoUrl
                )
            )
            fromStandings.putIfAbsent(
                game.awayTeamCode,
                HockeyTeam(
                    id = game.awayTeamCode,
                    leagueId = LeagueId.SHL,
                    code = game.awayTeamCode,
                    shortName = game.awayTeamName,
                    fullName = game.awayTeamName,
                    logoUrl = game.awayTeamLogoUrl
                )
            )
        }
        return fromStandings.values.sortedBy { it.fullName }
    }

    fun parseGameOverview(rawJson: String): LiveGameUpdate? {
        if (rawJson.isBlank()) return null
        val dto = json.decodeFromString<ShlGameOverviewDto>(rawJson)
        val homeGoals = dto.homeGoals ?: return null
        val awayGoals = dto.awayGoals ?: return null
        val period = dto.time?.period
        val status = mapOverviewState(dto.state, period)
        return LiveGameUpdate(
            gameId = dto.gameUuid,
            status = status,
            homeScore = homeGoals,
            awayScore = awayGoals,
            period = period,
            periodClock = dto.time?.periodTime?.takeIf { it.isNotBlank() }
        )
    }

    fun parseGameDetail(rawJson: String, baseGame: HockeyGame): GameDetail? {
        if (rawJson.isBlank()) return null
        val dto = json.decodeFromString<ShlGameInfoResponse>(rawJson)

        val periods = dto.teamPeriod?.stats.orEmpty().map { p ->
            val label = when {
                p.periodName in 1..3 -> "P${p.periodName}"
                p.periodName == 4 && dto.teamPeriod?.shootout == true &&
                    dto.teamPeriod.stats.size == 4 -> "SO"
                p.periodName == 4 -> "OT"
                p.periodName == 5 -> "SO"
                else -> "P${p.periodName}"
            }
            PeriodScore(
                periodNumber = p.periodName,
                label = label,
                homeGoals = p.homeTeamValue,
                awayGoals = p.awayTeamValue
            )
        }

        val stats = mutableListOf<GameStatComparison>()
        for (row in dto.teamHead2Head) {
            val home = row.homeTeam ?: continue
            val away = row.awayTeam ?: continue
            when (home.sideTranslateKey.uppercase()) {
                "G" -> {
                    val hSog = home.right?.value.orEmpty()
                    val aSog = away.right?.value.orEmpty()
                    if (hSog.isNotBlank() && aSog.isNotBlank()) {
                        stats += GameStatComparison(
                            key = "SOG",
                            label = "Shots on Goal",
                            homeValue = hSog,
                            awayValue = aSog,
                            homeNumeric = hSog.toFloatOrNull() ?: 0f,
                            awayNumeric = aSog.toFloatOrNull() ?: 0f
                        )
                    }
                    val hEff = home.center?.value.orEmpty()
                    val aEff = away.center?.value.orEmpty()
                    if (hEff.isNotBlank() && aEff.isNotBlank()) {
                        stats += GameStatComparison(
                            key = "SEFF",
                            label = "Shooting %",
                            homeValue = "$hEff%",
                            awayValue = "$aEff%",
                            homeNumeric = hEff.toFloatOrNull() ?: 0f,
                            awayNumeric = aEff.toFloatOrNull() ?: 0f
                        )
                    }
                }
                "PPG" -> {
                    val hPpg = home.left?.value ?: "0"
                    val hOpp = home.right?.value ?: "0"
                    val aPpg = away.left?.value ?: "0"
                    val aOpp = away.right?.value ?: "0"
                    stats += GameStatComparison(
                        key = "PP",
                        label = "Power Play",
                        homeValue = "$hPpg/$hOpp",
                        awayValue = "$aPpg/$aOpp",
                        homeNumeric = home.center?.value?.toFloatOrNull() ?: 0f,
                        awayNumeric = away.center?.value?.toFloatOrNull() ?: 0f
                    )
                }
                "PIM" -> {
                    val hPim = home.left?.value ?: "0"
                    val aPim = away.left?.value ?: "0"
                    stats += GameStatComparison(
                        key = "PIM",
                        label = "Penalty Minutes",
                        homeValue = "$hPim min",
                        awayValue = "$aPim min",
                        homeNumeric = hPim.toFloatOrNull() ?: 0f,
                        awayNumeric = aPim.toFloatOrNull() ?: 0f
                    )
                }
            }
        }

        val scorers = dto.bestScorers
            .filter { it.fullName.isNotBlank() }
            .map {
                TopScorer(
                    id = it.uuid.ifBlank { "${it.teamCode}_${it.fullName}" },
                    fullName = it.fullName.trim(),
                    teamCode = it.teamCode.trim(),
                    points = it.totalPoints
                )
            }

        return GameDetail(
            game = baseGame,
            periods = periods,
            headToHeadStats = stats,
            topScorers = scorers
        )
    }

    data class ParsedPlayByPlay(
        val events: List<PlayByPlayEvent>,
        val attendance: Int?
    )

    fun parsePlayByPlay(rawJson: String, homeTeamCode: String): ParsedPlayByPlay {
        if (rawJson.isBlank()) return ParsedPlayByPlay(emptyList(), null)
        val rawEvents = json.decodeFromString<List<ShlPbpEventDto>>(rawJson)
        val attendance = rawEvents.firstNotNullOfOrNull { it.attendance?.takeIf { n -> n > 0 } }

        data class SortableEvent(
            val event: PlayByPlayEvent,
            val period: Int,
            val sortSeconds: Int,
            val eventId: Int,
            val originalIndex: Int
        )

        val mapped = rawEvents.mapIndexedNotNull { idx, dto ->
            val rawType = dto.type.lowercase().trim()
            val eventType = when (rawType) {
                "goal" -> PlayEventType.GOAL
                "shot" -> PlayEventType.SHOT
                "shootout-penalty-shot" -> if (dto.isGoal == true) PlayEventType.GOAL else PlayEventType.SHOT
                "penalty" -> PlayEventType.PENALTY
                "goalkeeper" -> PlayEventType.GOALKEEPER
                "period" -> PlayEventType.PERIOD
                else -> return@mapIndexedNotNull null
            }

            if (eventType == PlayEventType.PERIOD && dto.started == false && dto.finished != true) {
                return@mapIndexedNotNull null
            }

            val teamCode = (dto.eventTeam?.teamCode?.takeIf { it.isNotBlank() }
                ?: dto.eventTeam?.teamId?.takeIf { it.isNotBlank() }
                ?: "").trim()
            val isHome = when (dto.eventTeam?.place?.lowercase()?.trim()) {
                "home" -> true
                "away" -> false
                else -> teamCode.equals(homeTeamCode, ignoreCase = true)
            }

            val playerFullName = dto.player?.let { p ->
                listOf(p.firstName.trim(), p.familyName.trim())
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                    .takeIf { it.isNotBlank() }
            }

            val assists = listOfNotNull(dto.assists?.first, dto.assists?.second)
                .mapNotNull { a ->
                    listOf(a.firstName.trim(), a.familyName.trim())
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                        .takeIf { it.isNotBlank() }
                }

            val shotOutcome = when (eventType) {
                PlayEventType.GOAL -> com.puckwidget.app.domain.model.ShotOutcome.GOAL
                PlayEventType.SHOT -> classifyShlShotOutcome(dto.goalSection)
                else -> null
            }

            val periodDisplayName = when (dto.period) {
                4 -> "Overtime"
                5 -> "Shootout"
                else -> "Period ${dto.period}"
            }

            val detailLabel = when (eventType) {
                PlayEventType.GOAL -> buildString {
                    val status = dto.goalStatus?.trim().orEmpty()
                    if (status.isNotBlank()) append(status)
                    if (rawType == "shootout-penalty-shot") {
                        if (isNotEmpty()) append(" • ")
                        append("SO")
                    }
                    if (dto.isEmptyNetGoal) {
                        if (isNotEmpty()) append(" • ")
                        append("EN")
                    }
                    if (dto.isPenaltyShot) {
                        if (isNotEmpty()) append(" • ")
                        append("PS")
                    }
                }.takeIf { it.isNotBlank() }
                PlayEventType.SHOT -> buildString {
                    if (rawType == "shootout-penalty-shot") append("SO")
                    val outcomeLabel = shotOutcome?.takeIf { it != com.puckwidget.app.domain.model.ShotOutcome.UNKNOWN }?.label
                    if (outcomeLabel != null) {
                        if (isNotEmpty()) append(" • ")
                        append(outcomeLabel)
                    }
                }.takeIf { it.isNotBlank() }
                PlayEventType.PENALTY -> listOfNotNull(
                    dto.offence?.trim()?.takeIf { it.isNotBlank() },
                    dto.variant?.description?.trim()?.takeIf { it.isNotBlank() }
                ).joinToString(" • ").takeIf { it.isNotBlank() }
                PlayEventType.GOALKEEPER -> when (dto.isEntering) {
                    true -> "Goalkeeper in"
                    false -> "Goalkeeper out"
                    null -> null
                }
                PlayEventType.PERIOD -> when {
                    dto.finished == true -> "End of $periodDisplayName"
                    dto.started == true -> "Start of $periodDisplayName"
                    else -> periodDisplayName
                }
            }

            val clockText = dto.time.trim()
            val sortSeconds = when (eventType) {
                PlayEventType.PERIOD -> if (dto.finished == true) Int.MAX_VALUE else -1
                else -> parseClockSeconds(clockText)
            }

            val plusPlayers = dto.pop.mapNotNull { p ->
                val name = listOf(p.firstName.trim(), p.familyName.trim())
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                    .takeIf { it.isNotBlank() } ?: return@mapNotNull null
                com.puckwidget.app.domain.model.OnIcePlayerRef(
                    playerId = p.playerId,
                    fullName = name,
                    jerseyNumber = p.jerseyToday?.takeIf { it.isNotBlank() }
                )
            }
            val minusPlayers = dto.nep.mapNotNull { p ->
                val name = listOf(p.firstName.trim(), p.familyName.trim())
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                    .takeIf { it.isNotBlank() } ?: return@mapNotNull null
                com.puckwidget.app.domain.model.OnIcePlayerRef(
                    playerId = p.playerId,
                    fullName = name,
                    jerseyNumber = p.jerseyToday?.takeIf { it.isNotBlank() }
                )
            }

            val event = PlayByPlayEvent(
                id = dto.eventUuid.ifBlank { "ev_${dto.eventId ?: idx}" },
                type = eventType,
                period = dto.period,
                clock = clockText,
                teamCode = teamCode,
                isHomeTeam = isHome,
                playerName = playerFullName,
                jerseyNumber = dto.player?.jerseyToday?.takeIf { it.isNotBlank() },
                assists = assists,
                detailLabel = detailLabel,
                locationX = dto.locationX,
                locationY = dto.locationY,
                homeGoals = dto.homeGoals,
                awayGoals = dto.awayGoals,
                isEmptyNet = dto.isEmptyNetGoal,
                isPenaltyShot = dto.isPenaltyShot || rawType == "shootout-penalty-shot",
                shotOutcome = shotOutcome,
                goalSectionRaw = dto.goalSection,
                plusPlayersOnIce = plusPlayers,
                minusPlayersOnIce = minusPlayers,
                shooterPlayerId = dto.player?.playerId?.takeIf { it.isNotBlank() }
            )

            SortableEvent(
                event = event,
                period = dto.period,
                sortSeconds = sortSeconds,
                eventId = dto.eventId ?: Int.MAX_VALUE,
                originalIndex = idx
            )
        }
            .sortedWith(
                compareBy<SortableEvent>(
                    { it.period },
                    { it.sortSeconds },
                    { it.eventId },
                    { it.originalIndex }
                )
            )
            .map { it.event }

        return ParsedPlayByPlay(
            events = mapped,
            attendance = attendance
        )
    }

    /**
     * Maps verified SHL StatNet goalSection codes to [ShotOutcome]:
     * -3 = Blocked (SiBk), -1 = Post/Crossbar, 0 = Wide/Missed (SPG), >0 = Saved on Goal (SOG).
     */
    fun classifyShlShotOutcome(goalSection: Int?): com.puckwidget.app.domain.model.ShotOutcome = when {
        goalSection == null -> com.puckwidget.app.domain.model.ShotOutcome.SAVED
        goalSection == -3 -> com.puckwidget.app.domain.model.ShotOutcome.BLOCKED
        goalSection == -1 -> com.puckwidget.app.domain.model.ShotOutcome.POST
        goalSection == 0 || goalSection == -2 -> com.puckwidget.app.domain.model.ShotOutcome.WIDE
        goalSection > 0 -> com.puckwidget.app.domain.model.ShotOutcome.SAVED
        else -> com.puckwidget.app.domain.model.ShotOutcome.UNKNOWN
    }

    private fun parseClockSeconds(clock: String): Int {
        val parts = clock.split(":")
        if (parts.size != 2) return 0
        val minutes = parts[0].trim().toIntOrNull() ?: return 0
        val seconds = parts[1].trim().toIntOrNull() ?: return 0
        return minutes * 60 + seconds
    }

    fun parseExtendedTeamStats(rawJson: String): List<GameStatComparison> {
        if (rawJson.isBlank()) return emptyList()
        val dto = json.decodeFromString<ShlTeamStatsResponse>(rawJson)
        val homeMap = dto.home?.statistics
            ?.firstOrNull { it.period == 0 }
            ?.parsedTotalStatistics
            ?.associate { it.key to it.value }
            ?: return emptyList()
        val awayMap = dto.away?.statistics
            ?.firstOrNull { it.period == 0 }
            ?.parsedTotalStatistics
            ?.associate { it.key to it.value }
            ?: return emptyList()

        val result = mutableListOf<GameStatComparison>()

        fun addCountStat(key: String, label: String, suffix: String = "") {
            val hRaw = homeMap[key]?.toFloatOrNull() ?: return
            val aRaw = awayMap[key]?.toFloatOrNull() ?: return
            result += GameStatComparison(
                key = key,
                label = label,
                homeValue = "${hRaw.toInt()}$suffix",
                awayValue = "${aRaw.toInt()}$suffix",
                homeNumeric = hRaw,
                awayNumeric = aRaw
            )
        }

        addCountStat("SOG", "Shots on Goal")

        val hSog = homeMap["SOG"]?.toFloatOrNull() ?: 0f
        val aSog = awayMap["SOG"]?.toFloatOrNull() ?: 0f
        val hG = homeMap["G"]?.toFloatOrNull() ?: 0f
        val aG = awayMap["G"]?.toFloatOrNull() ?: 0f
        if (hSog > 0f || aSog > 0f) {
            val hEff = if (hSog > 0f) (hG / hSog) * 100f else 0f
            val aEff = if (aSog > 0f) (aG / aSog) * 100f else 0f
            result += GameStatComparison(
                key = "SEFF",
                label = "Shooting %",
                homeValue = "%.1f%%".format(hEff),
                awayValue = "%.1f%%".format(aEff),
                homeNumeric = hEff,
                awayNumeric = aEff
            )
        }

        val hFow = homeMap["FOW"]?.toFloatOrNull()
        val aFow = awayMap["FOW"]?.toFloatOrNull()
        if (hFow != null && aFow != null && (hFow + aFow) > 0f) {
            val totalFo = hFow + aFow
            val hPct = (hFow / totalFo) * 100f
            val aPct = (aFow / totalFo) * 100f
            result += GameStatComparison(
                key = "FOW",
                label = "Faceoffs Won",
                homeValue = "${hFow.toInt()} (%.0f%%)".format(hPct),
                awayValue = "${aFow.toInt()} (%.0f%%)".format(aPct),
                homeNumeric = hFow,
                awayNumeric = aFow
            )
        }

        val hPpg = homeMap["PPG"]?.toFloatOrNull()
        val hNumPp = homeMap["NumPP"]?.toFloatOrNull()
        val aPpg = awayMap["PPG"]?.toFloatOrNull()
        val aNumPp = awayMap["NumPP"]?.toFloatOrNull()
        if (hPpg != null && hNumPp != null && aPpg != null && aNumPp != null) {
            result += GameStatComparison(
                key = "PP",
                label = "Power Play",
                homeValue = "${hPpg.toInt()}/${hNumPp.toInt()}",
                awayValue = "${aPpg.toInt()}/${aNumPp.toInt()}",
                homeNumeric = homeMap["PP_perc"]?.toFloatOrNull() ?: hPpg,
                awayNumeric = awayMap["PP_perc"]?.toFloatOrNull() ?: aPpg
            )
        }

        addCountStat("Hits", "Hits")
        addCountStat("BkS", "Blocked Shots")
        addCountStat("Saves", "Saves")
        addCountStat("PIM", "Penalty Minutes", " min")

        return result
    }

    fun parseGoalieStats(rawJson: String, homeCode: String, awayCode: String): List<GoalieGameStat> {
        if (rawJson.isBlank()) return emptyList()
        val dto = json.decodeFromString<ShlBoxscoreResponse>(rawJson)
        val result = mutableListOf<GoalieGameStat>()

        fun collectSide(
            rows: List<ShlGoalieStatRowDto>,
            meta: Map<String, ShlBoxscorePlayerMetaDto>,
            fallbackTeamCode: String,
            isHome: Boolean
        ) {
            rows.filter { (it.info?.period ?: 0) == 0 && (it.soga > 0 || it.svs > 0 || it.ga > 0) }
                .forEach { row ->
                    val pid = row.info?.playerId.orEmpty()
                    val m = meta[pid]
                    val name = m?.fullName?.takeIf { it.isNotBlank() }
                        ?: listOf(m?.firstName.orEmpty(), m?.lastName.orEmpty())
                            .filter { it.isNotBlank() }
                            .joinToString(" ")
                            .ifBlank { "Goaltender" }
                    val rawPct = row.svsPct.toFloatOrNull() ?: 0f
                    val normalizedPct = when {
                        rawPct > 1f -> rawPct / 100f
                        rawPct > 0f -> rawPct
                        row.soga > 0 -> row.svs.toFloat() / row.soga.toFloat()
                        else -> 0f
                    }
                    result += GoalieGameStat(
                        playerName = name,
                        teamCode = row.info?.teamId?.takeIf { it.isNotBlank() } ?: fallbackTeamCode,
                        isHomeTeam = isHome,
                        saves = row.svs,
                        shotsAgainst = row.soga,
                        goalsAgainst = row.ga,
                        savePercentage = normalizedPct
                    )
                }
        }

        dto.gkStats?.let { gk ->
            collectSide(gk.homeTeamValue, dto.goalkeepers?.homeTeamValue.orEmpty(), homeCode, isHome = true)
            collectSide(gk.awayTeamValue, dto.goalkeepers?.awayTeamValue.orEmpty(), awayCode, isHome = false)
        }
        return result
    }

    fun classifyShlZone(rank: Int): StandingZone = when (rank) {
        in 1..6 -> StandingZone.PLAYOFF_DIRECT
        in 7..10 -> StandingZone.PLAY_IN
        in 11..12 -> StandingZone.SAFE
        else -> StandingZone.RELEGATION
    }

    private fun mapScheduleGame(dto: ShlScheduleGameDto): HockeyGame {
        val startMs = parseTimestampMs(dto.rawStartDateTime, dto.startDateTime)
        val status = mapScheduleState(dto.state, dto.overtime, dto.shootout)
        val homeCode = dto.homeTeamInfo.names?.code?.takeIf { it.isNotBlank() }
            ?: dto.homeTeamInfo.code
        val awayCode = dto.awayTeamInfo.names?.code?.takeIf { it.isNotBlank() }
            ?: dto.awayTeamInfo.code
        val homeName = (dto.homeTeamInfo.names?.short?.takeIf { it.isNotBlank() }
            ?: dto.homeTeamInfo.names?.long?.takeIf { it.isNotBlank() }
            ?: homeCode).trim()
        val awayName = (dto.awayTeamInfo.names?.short?.takeIf { it.isNotBlank() }
            ?: dto.awayTeamInfo.names?.long?.takeIf { it.isNotBlank() }
            ?: awayCode).trim()

        return HockeyGame(
            id = dto.uuid,
            leagueId = LeagueId.SHL,
            roundNumber = dto.roundNumber,
            startTimeEpochMs = startMs,
            status = status,
            homeTeamCode = homeCode.trim(),
            homeTeamName = homeName,
            homeTeamLogoUrl = dto.homeTeamInfo.icon?.takeIf { it.isNotBlank() },
            homeScore = dto.homeTeamInfo.score,
            awayTeamCode = awayCode.trim(),
            awayTeamName = awayName,
            awayTeamLogoUrl = dto.awayTeamInfo.icon?.takeIf { it.isNotBlank() },
            awayScore = dto.awayTeamInfo.score,
            period = null,
            periodClock = null,
            venueName = dto.venueInfo?.name?.takeIf { it.isNotBlank() },
            overtime = dto.overtime,
            shootout = dto.shootout
        )
    }

    private fun parseTimestampMs(rawIsoUtc: String?, localStockholm: String?): Long {
        if (!rawIsoUtc.isNullOrBlank()) {
            runCatching { return Instant.parse(rawIsoUtc).toEpochMilli() }
        }
        if (!localStockholm.isNullOrBlank()) {
            runCatching {
                return LocalDateTime.parse(localStockholm, localDateTimeFormatter)
                    .atZone(stockholmZone)
                    .toInstant()
                    .toEpochMilli()
            }
        }
        return 0L
    }

    private fun mapScheduleState(state: String, overtime: Boolean, shootout: Boolean): GameStatus {
        return when (state.lowercase().trim()) {
            "post-game", "post_game", "gameended", "ended", "final" -> when {
                shootout -> GameStatus.FINAL_SO
                overtime -> GameStatus.FINAL_OT
                else -> GameStatus.FINAL
            }
            "live", "ongoing", "in-progress", "in_progress", "playing" -> GameStatus.LIVE
            "intermission", "pause", "periodbreak" -> GameStatus.INTERMISSION
            "postponed", "cancelled", "canceled" -> GameStatus.POSTPONED
            else -> GameStatus.SCHEDULED
        }
    }

    private fun mapOverviewState(state: String, period: Int?): GameStatus {
        val normalized = state.lowercase().trim()
        return when {
            normalized.contains("end") || normalized.contains("final") || normalized == "post_game" -> when {
                period != null && period >= 5 -> GameStatus.FINAL_SO
                period != null && period == 4 -> GameStatus.FINAL_OT
                else -> GameStatus.FINAL
            }
            normalized.contains("pause") || normalized.contains("intermission") || normalized.contains("break") ->
                GameStatus.INTERMISSION
            normalized.contains("notstarted") || normalized.contains("pre") || normalized.contains("scheduled") ->
                GameStatus.SCHEDULED
            normalized.isNotBlank() -> GameStatus.LIVE
            else -> GameStatus.SCHEDULED
        }
    }
}
