package com.puckwidget.app.domain

import com.puckwidget.app.data.remote.shl.ShlParser
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.StandingRow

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
 * Computes an SHL Live Standings table during ongoing games using official 3-2-1-0 point rules:
 * - Regulation (periods 1-3): leading = +3 pts (W+1), tied = +1 pt each, trailing = +0 pts (L+1).
 * - Overtime / Shootout (period >= 4): tied = +1 pt each, leading = +2 pts (OTW+1), trailing = +1 pt (OTL+1).
 *
 * Includes double-count protection by comparing each club's official `gamesPlayed` against the
 * number of finished games in the schedule before applying a live delta.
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

    fun compute(
        officialStandings: List<StandingRow>,
        games: List<HockeyGame>
    ): LiveStandingsResult {
        if (officialStandings.isEmpty()) {
            return LiveStandingsResult(emptyList(), isLiveActive = false, liveGamesCount = 0)
        }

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
                isOtOrSo = isOtOrSo
            )
            adjustments[game.awayTeamCode.uppercase()] = buildAdjustment(
                myGoals = awayGoals,
                oppGoals = homeGoals,
                opponentCode = game.homeTeamCode,
                isOtOrSo = isOtOrSo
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
            // Avoid double-counting if the upstream standings table already includes this live game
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

        // Official SHL tiebreakers: Points -> Goal Diff -> Goals For -> Regulation Wins -> Team Name
        val sorted = updated.sortedWith(
            compareByDescending<WorkingRow> { it.row.points }
                .thenByDescending { it.row.goalDiff }
                .thenByDescending { it.row.goalsFor }
                .thenByDescending { it.row.wins }
                .thenBy { it.row.teamName }
        )

        val finalRows = sorted.mapIndexed { idx, working ->
            val liveRank = idx + 1
            val rankedRow = working.row.copy(
                rank = liveRank,
                zone = ShlParser.classifyShlZone(liveRank)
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
        isOtOrSo: Boolean
    ): TeamLiveAdjustment {
        val snippet = "$myGoals–$oppGoals vs $opponentCode"
        return when {
            myGoals > oppGoals && !isOtOrSo -> TeamLiveAdjustment(
                goalsForDelta = myGoals,
                goalsAgainstDelta = oppGoals,
                pointsDelta = 3,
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
