package com.puckwidget.app.data.remote.shl

import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.GameStatComparison
import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.HockeyTeam
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.LiveGameUpdate
import com.puckwidget.app.domain.model.PeriodScore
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
