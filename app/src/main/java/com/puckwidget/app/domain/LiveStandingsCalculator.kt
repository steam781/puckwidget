package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.PointsSystem
import com.puckwidget.app.domain.model.StandingRow
import com.puckwidget.app.domain.model.StandingZone

data class LiveStandingRow(
    val row: StandingRow,
    val officialRank: Int,
    val rankDelta: Int,
    val pointsDelta: Int,
    val isPlayingLive: Boolean,
    val liveGameSnippet: String?
)

data class LiveStandingsResult(
    val rows: List<LiveStandingRow>,
    val isLiveActive: Boolean,
    val liveGamesCount: Int
)

/**
 * Computes a Live Standings table during ongoing games using each league's point rules:
 * - SHL / Liiga / EHL (3-2-1-0): Reg lead = +3, tied = +1, OT lead = +2, OT trail = +1, Reg trail = 0.
 * - NHL (2-2-1-0): Reg/OT lead = +2, tied/OT trail = +1, Reg trail = 0.
 */
object LiveStandingsCalculator {

    private data class TeamLiveAdjustment(
        val goalsForDelta: Int,
        val goalsAgainstDelta: Int,
        val pointsDelta: Int,
        val winsDelta: Int,
        val otWinsDelta: Int,
        val otLossesDelta: Int,
        val lossesDelta: Int,
        val snippet: String
    )

    fun classifyZone(leagueId: LeagueId, rank: Int, totalTeams: Int = 14): StandingZone =
        when (leagueId) {
            LeagueId.SHL -> when (rank) {
                in 1..6 -> StandingZone.PLAYOFF_DIRECT
                in 7..10 -> StandingZone.PLAY_IN
                in 11..12 -> StandingZone.SAFE
                else -> StandingZone.RELEGATION
            }
            LeagueId.NHL -> when {
                rank <= 12 -> StandingZone.PLAYOFF_DIRECT
                rank <= 16 -> StandingZone.PLAY_IN
                else -> StandingZone.SAFE
            }
            LeagueId.LIIGA -> when (rank) {
                in 1..4 -> StandingZone.PLAYOFF_DIRECT
                in 5..12 -> StandingZone.PLAY_IN
                in 13..15 -> StandingZone.SAFE
                else -> StandingZone.RELEGATION
            }
            LeagueId.EHL -> when {
                rank <= 8 -> StandingZone.PLAYOFF_DIRECT
                rank < totalTeams -> StandingZone.SAFE
                else -> StandingZone.RELEGATION
            }
        }

    fun compute(
        officialStandings: List<StandingRow>,
        games: List<HockeyGame>
    ): LiveStandingsResult {
        if (officialStandings.isEmpty()) {
            return LiveStandingsResult(emptyList(), isLiveActive = false, liveGamesCount = 0)
        }

        val leagueId = officialStandings.first().leagueId
        val pointsSystem = leagueId.pointsSystem
        val liveGames = games.filter {
            it.status.isLive && it.homeScore != null && it.awayScore != null
        }

        if (liveGames.isEmpty()) {
            val staticRows = officialStandings
                .sortedBy { it.rank }
                .map { row ->
                    LiveStandingRow(
                        row = row,
                        officialRank = row.rank,
                        rankDelta = 0,
                        pointsDelta = 0,
                        isPlayingLive = false,
                        liveGameSnippet = null
                    )
                }
            return LiveStandingsResult(staticRows, isLiveActive = false, liveGamesCount = 0)
        }

        val finishedCountByTeam = mutableMapOf<String, Int>()
        for (game in games) {
            if (game.status.isFinished) {
                val h = game.homeTeamCode.uppercase()
                val a = game.awayTeamCode.uppercase()
                finishedCountByTeam[h] = (finishedCountByTeam[h] ?: 0) + 1
                finishedCountByTeam[a] = (finishedCountByTeam[a] ?: 0) + 1
            }
        }

        val adjustments = mutableMapOf<String, TeamLiveAdjustment>()
        for (game in liveGames) {
            val homeGoals = game.homeScore ?: continue
            val awayGoals = game.awayScore ?: continue
            val isOtOrSo = (game.period ?: 1) >= 4

            adjustments[game.homeTeamCode.uppercase()] = buildAdjustment(
                myGoals = homeGoals,
                oppGoals = awayGoals,
                opponentCode = game.awayTeamCode,
                isOtOrSo = isOtOrSo,
                pointsSystem = pointsSystem
            )
            adjustments[game.awayTeamCode.uppercase()] = buildAdjustment(
                myGoals = awayGoals,
                oppGoals = homeGoals,
                opponentCode = game.homeTeamCode,
                isOtOrSo = isOtOrSo,
                pointsSystem = pointsSystem
            )
        }

        data class WorkingRow(
            val row: StandingRow,
            val officialRank: Int,
            val pointsDelta: Int,
            val isPlayingLive: Boolean,
            val liveSnippet: String?
        )

        val updated = officialStandings.map { official ->
            val key = official.teamCode.uppercase()
            val adj = adjustments[key]
            val finishedCount = finishedCountByTeam[key]
            val alreadyCountedInApi = finishedCount != null && official.gamesPlayed > finishedCount

            if (adj != null && !alreadyCountedInApi) {
                val newGf = official.goalsFor + adj.goalsForDelta
                val newGa = official.goalsAgainst + adj.goalsAgainstDelta
                val projected = official.copy(
                    gamesPlayed = official.gamesPlayed + 1,
                    wins = official.wins + adj.winsDelta,
                    otWins = official.otWins + adj.otWinsDelta,
                    otLosses = official.otLosses + adj.otLossesDelta,
                    losses = official.losses + adj.lossesDelta,
                    goalsFor = newGf,
                    goalsAgainst = newGa,
                    goalDiff = newGf - newGa,
                    points = official.points + adj.pointsDelta
                )
                WorkingRow(
                    row = projected,
                    officialRank = official.rank,
                    pointsDelta = adj.pointsDelta,
                    isPlayingLive = true,
                    liveSnippet = adj.snippet
                )
            } else if (adj != null) {
                WorkingRow(
                    row = official,
                    officialRank = official.rank,
                    pointsDelta = adj.pointsDelta,
                    isPlayingLive = true,
                    liveSnippet = adj.snippet
                )
            } else {
                WorkingRow(
                    row = official,
                    officialRank = official.rank,
                    pointsDelta = 0,
                    isPlayingLive = false,
                    liveSnippet = null
                )
            }
        }

        val sorted = updated.sortedWith(
            compareByDescending<WorkingRow> { it.row.points }
                .thenByDescending { it.row.goalDiff }
                .thenByDescending { it.row.goalsFor }
                .thenByDescending { it.row.wins }
                .thenBy { it.row.teamName }
        )

        val totalTeams = sorted.size
        val finalRows = sorted.mapIndexed { idx, working ->
            val liveRank = idx + 1
            val rankedRow = working.row.copy(
                rank = liveRank,
                zone = classifyZone(leagueId, liveRank, totalTeams)
            )
            LiveStandingRow(
                row = rankedRow,
                officialRank = working.officialRank,
                rankDelta = working.officialRank - liveRank,
                pointsDelta = working.pointsDelta,
                isPlayingLive = working.isPlayingLive,
                liveGameSnippet = working.liveSnippet
            )
        }

        return LiveStandingsResult(
            rows = finalRows,
            isLiveActive = true,
            liveGamesCount = liveGames.size
        )
    }

    private fun buildAdjustment(
        myGoals: Int,
        oppGoals: Int,
        opponentCode: String,
        isOtOrSo: Boolean,
        pointsSystem: PointsSystem
    ): TeamLiveAdjustment {
        val snippet = "$myGoals–$oppGoals vs $opponentCode"
        val regWinPts = if (pointsSystem == PointsSystem.NHL_TWO_ONE_ZERO) 2 else 3
        return when {
            myGoals > oppGoals && !isOtOrSo -> TeamLiveAdjustment(
                goalsForDelta = myGoals,
                goalsAgainstDelta = oppGoals,
                pointsDelta = regWinPts,
                winsDelta = 1,
                otWinsDelta = 0,
                otLossesDelta = 0,
                lossesDelta = 0,
                snippet = snippet
            )
            myGoals > oppGoals && isOtOrSo -> TeamLiveAdjustment(
                goalsForDelta = myGoals,
                goalsAgainstDelta = oppGoals,
                pointsDelta = 2,
                winsDelta = 0,
                otWinsDelta = 1,
                otLossesDelta = 0,
                lossesDelta = 0,
                snippet = snippet
            )
            myGoals == oppGoals -> TeamLiveAdjustment(
                goalsForDelta = myGoals,
                goalsAgainstDelta = oppGoals,
                pointsDelta = 1,
                winsDelta = 0,
                otWinsDelta = 0,
                otLossesDelta = 1,
                lossesDelta = 0,
                snippet = snippet
            )
            isOtOrSo -> TeamLiveAdjustment(
                goalsForDelta = myGoals,
                goalsAgainstDelta = oppGoals,
                pointsDelta = 1,
                winsDelta = 0,
                otWinsDelta = 0,
                otLossesDelta = 1,
                lossesDelta = 0,
                snippet = snippet
            )
            else -> TeamLiveAdjustment(
                goalsForDelta = myGoals,
                goalsAgainstDelta = oppGoals,
                pointsDelta = 0,
                winsDelta = 0,
                otWinsDelta = 0,
                otLossesDelta = 0,
                lossesDelta = 1,
                snippet = snippet
            )
        }
    }
}
