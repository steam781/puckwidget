package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.AfterGameSummary
import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.GameInsightFact
import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.InsightCategory
import com.puckwidget.app.domain.model.PlayEventType
import com.puckwidget.app.domain.model.StandingRow
import kotlin.math.abs

/**
 * Generates an informative post-game summary (or pre-game / live matchup insights) using the
 * game's periods, play-by-play, team/goalie stats, and full-season schedule & standings context.
 */
object GameInsightsGenerator {

    fun generate(
        detail: GameDetail,
        allGames: List<HockeyGame>,
        standings: List<StandingRow>
    ): AfterGameSummary {
        val game = detail.game
        val homeCode = game.homeTeamCode
        val awayCode = game.awayTeamCode
        val homeName = game.homeTeamName
        val awayName = game.awayTeamName

        val facts = mutableListOf<GameInsightFact>()
        val standingsByCode = standings.associateBy { it.teamCode.uppercase() }
        val homeStanding = standingsByCode[homeCode.uppercase()]
        val awayStanding = standingsByCode[awayCode.uppercase()]

        // Completed games up to and including this game (for historical accuracy)
        val gamesUpToMatch = allGames
            .filter { it.status.isFinished && it.startTimeEpochMs <= game.startTimeEpochMs + 1_000L }
            .sortedBy { it.startTimeEpochMs }

        val homeForm = TeamFormCalculator.computeForm(gamesUpToMatch, homeCode, game.startTimeEpochMs, lastN = 5)
        val awayForm = TeamFormCalculator.computeForm(gamesUpToMatch, awayCode, game.startTimeEpochMs, lastN = 5)

        val homeScore = game.homeScore
        val awayScore = game.awayScore

        if (!game.status.isFinished || homeScore == null || awayScore == null) {
            // Pre-game or Live Matchup Preview Insights
            val headline = if (game.status.isLive) {
                "Live Matchup: $homeName vs $awayName"
            } else {
                "Matchup Preview: $homeName vs $awayName"
            }

            buildStreakFact(homeName, homeForm)?.let { facts += it }
            buildStreakFact(awayName, awayForm)?.let { facts += it }
            buildHeadToHeadFact(allGames, homeCode, homeName, awayCode, awayName)?.let { facts += it }
            buildHomeAwayRecordFact(allGames, homeCode, homeName, isHome = true, venue = game.venueName)?.let { facts += it }
            buildStandingsComparisonFact(homeName, homeStanding, awayName, awayStanding)?.let { facts += it }

            val recap = buildString {
                if (game.status.isLive && homeScore != null && awayScore != null) {
                    append("$homeName and $awayName are currently locked at $homeScore–$awayScore (${game.livePeriodLabel()}).")
                } else {
                    append("$homeName host $awayName")
                    if (!game.venueName.isNullOrBlank()) append(" at ${game.venueName}")
                    append(".")
                }
                if (homeStanding != null && awayStanding != null) {
                    append(" $homeName enter ranked #${homeStanding.rank} (${homeStanding.points} pts) while $awayName sit #${awayStanding.rank} (${awayStanding.points} pts).")
                }
            }

            return AfterGameSummary(
                headline = headline,
                recapParagraph = recap,
                facts = facts
            )
        }

        // Post-game summary & facts
        val homeWon = homeScore > awayScore
        val winnerCode = if (homeWon) homeCode else awayCode
        val winnerName = if (homeWon) homeName else awayName
        val loserName = if (homeWon) awayName else homeName
        val winScore = maxOf(homeScore, awayScore)
        val loseScore = minOf(homeScore, awayScore)
        val winnerForm = if (homeWon) homeForm else awayForm
        val loserForm = if (homeWon) awayForm else homeForm

        val isShutout = loseScore == 0
        val isOt = game.status == GameStatus.FINAL_OT || game.overtime
        val isSo = game.status == GameStatus.FINAL_SO || game.shootout

        // Check if winner trailed entering P3 (comeback) or had a dominant 3+ goal period
        var homeCum = 0
        var awayCum = 0
        var winnerTrailedEnteringP3 = false
        var biggestWinnerPeriod: Pair<String, Int>? = null
        for (p in detail.periods) {
            if (p.periodNumber == 3) {
                winnerTrailedEnteringP3 = if (homeWon) homeCum < awayCum else awayCum < homeCum
            }
            val wPeriodGoals = if (homeWon) p.homeGoals else p.awayGoals
            if (wPeriodGoals >= 3 && (biggestWinnerPeriod == null || wPeriodGoals > biggestWinnerPeriod.second)) {
                biggestWinnerPeriod = p.label to wPeriodGoals
            }
            homeCum += p.homeGoals
            awayCum += p.awayGoals
        }

        val headline = when {
            isShutout -> "$winnerName shut out $loserName $winScore–0"
            isSo -> "$winnerName edge $loserName $winScore–$loseScore in a shootout"
            isOt -> "$winnerName take a $winScore–$loseScore overtime thriller"
            winnerTrailedEnteringP3 -> "$winnerName rally in the 3rd to beat $loserName $winScore–$loseScore"
            winScore - loseScore >= 4 -> "$winnerName cruise past $loserName $winScore–$loseScore"
            else -> "$winnerName defeat $loserName $winScore–$loseScore"
        }

        val sogStat = detail.headToHeadStats.firstOrNull { it.key == "SOG" }
        val ppGoals = detail.playByPlay.filter { it.type == PlayEventType.GOAL && (it.detailLabel?.startsWith("PP") == true) }
        val winnerPpGoals = ppGoals.count { it.teamCode.equals(winnerCode, ignoreCase = true) }
        val topGoalie = detail.goalieStats
            .filter { it.shotsAgainst >= 15 }
            .maxByOrNull { it.savePercentage }

        val recap = buildString {
            append(
                when {
                    isSo -> "$winnerName earned the extra point with a $winScore–$loseScore shootout win over $loserName"
                    isOt -> "$winnerName secured a dramatic $winScore–$loseScore overtime victory against $loserName"
                    isShutout -> "$winnerName locked down $loserName for a clean $winScore–0 shutout"
                    winnerTrailedEnteringP3 -> "$winnerName overturned a third-period deficit to defeat $loserName $winScore–$loseScore"
                    else -> "$winnerName claimed a $winScore–$loseScore victory over $loserName"
                }
            )
            if (!game.venueName.isNullOrBlank()) {
                append(" at ${game.venueName}")
            }
            if (detail.attendance != null && detail.attendance > 0) {
                append(" in front of ${"%,d".format(detail.attendance)} fans")
            }
            append(".")

            if (biggestWinnerPeriod != null) {
                append(" A ${biggestWinnerPeriod.second}-goal burst in ${biggestWinnerPeriod.first} proved decisive.")
            } else if (winnerPpGoals >= 2) {
                append(" Special teams made the difference with $winnerPpGoals power-play goals for $winnerName.")
            }

            if (sogStat != null) {
                val hSog = sogStat.homeNumeric.toInt()
                val aSog = sogStat.awayNumeric.toInt()
                val diff = abs(hSog - aSog)
                if (diff >= 8) {
                    val shotLeader = if (hSog > aSog) homeName else awayName
                    append(" $shotLeader controlled shot volume ($hSog–$aSog SOG).")
                }
            }

            if (topGoalie != null && topGoalie.savePercentage >= 0.92f) {
                val pct = "%.1f%%".format(topGoalie.savePercentage * 100f)
                append(" ${topGoalie.playerName} stood tall in net with ${topGoalie.saves}/${topGoalie.shotsAgainst} saves ($pct).")
            }
        }

        // Build informative post-game facts
        buildStreakFact(winnerName, winnerForm, isPostGameWinner = true)?.let { facts += it }
        buildStreakFact(loserName, loserForm, isPostGameWinner = false)?.let { facts += it }
        buildRecentPointsFact(winnerName, winnerForm, game.leagueId.pointsSystem)?.let { facts += it }
        buildHomeAwayRecordFact(gamesUpToMatch, homeCode, homeName, isHome = true, venue = game.venueName)?.let { facts += it }
        buildHeadToHeadFact(gamesUpToMatch, homeCode, homeName, awayCode, awayName)?.let { facts += it }
        buildStandingsComparisonFact(homeName, homeStanding, awayName, awayStanding)?.let { facts += it }

        if (detail.topScorers.isNotEmpty()) {
            val star = detail.topScorers.first()
            facts += GameInsightFact(
                category = InsightCategory.KEY_STAT,
                title = "Top Performer",
                detail = "${star.fullName} (${star.teamCode}) led the game with ${star.points} point${if (star.points == 1) "" else "s"}."
            )
        }

        return AfterGameSummary(
            headline = headline,
            recapParagraph = recap,
            facts = facts
        )
    }

    private fun buildStreakFact(
        teamName: String,
        form: TeamFormSummary,
        isPostGameWinner: Boolean? = null
    ): GameInsightFact? {
        val entries = form.recentEntries
        if (entries.isEmpty()) return null

        val lastIsWin = entries.last().outcome.isWin
        var streak = 0
        for (i in entries.indices.reversed()) {
            if (entries[i].outcome.isWin == lastIsWin) streak++ else break
        }

        // Detect broken streak on post-game
        if (streak == 1 && entries.size >= 3) {
            val prevIsWin = entries[entries.size - 2].outcome.isWin
            var prevStreak = 0
            for (i in (entries.size - 2) downTo 0) {
                if (entries[i].outcome.isWin == prevIsWin) prevStreak++ else break
            }
            if (prevStreak >= 2 && lastIsWin && isPostGameWinner == true) {
                return GameInsightFact(
                    category = InsightCategory.STREAK,
                    title = "Skid Snapped",
                    detail = "$teamName snapped a $prevStreak-game losing streak."
                )
            }
            if (prevStreak >= 2 && !lastIsWin && isPostGameWinner == false) {
                return GameInsightFact(
                    category = InsightCategory.STREAK,
                    title = "Streak Ended",
                    detail = "$teamName saw their $prevStreak-game winning streak come to an end."
                )
            }
        }

        if (streak >= 2) {
            val label = if (lastIsWin) "Winning Streak" else "Cold Stretch"
            val verb = if (lastIsWin) "have won $streak straight games" else "have dropped $streak straight games"
            return GameInsightFact(
                category = InsightCategory.STREAK,
                title = "$teamName $label",
                detail = "$teamName $verb."
            )
        }
        return null
    }

    private fun buildRecentPointsFact(
        teamName: String,
        form: TeamFormSummary,
        pointsSystem: com.puckwidget.app.domain.model.PointsSystem
    ): GameInsightFact? {
        val entries = form.recentEntries
        if (entries.size < 3) return null
        val regWinPts = if (pointsSystem == com.puckwidget.app.domain.model.PointsSystem.NHL_TWO_ONE_ZERO) 2 else 3
        val pts = entries.fold(0) { acc, entry ->
            acc + when (entry.outcome) {
                FormOutcome.WIN -> regWinPts
                FormOutcome.OT_WIN -> 2
                FormOutcome.OT_LOSS -> 1
                FormOutcome.LOSS -> 0
            }
        }
        val maxPts = entries.size * regWinPts
        val wins = entries.count { it.outcome.isWin }
        return GameInsightFact(
            category = InsightCategory.FORM,
            title = "Last ${entries.size} Form",
            detail = "$teamName have $wins wins and $pts of $maxPts possible points over their last ${entries.size} games."
        )
    }

    private fun buildHomeAwayRecordFact(
        games: List<HockeyGame>,
        teamCode: String,
        teamName: String,
        isHome: Boolean,
        venue: String?
    ): GameInsightFact? {
        val matching = games.filter { g ->
            g.status.isFinished && g.homeScore != null && g.awayScore != null &&
                if (isHome) g.homeTeamCode.equals(teamCode, ignoreCase = true)
                else g.awayTeamCode.equals(teamCode, ignoreCase = true)
        }
        if (matching.size < 3) return null
        val wins = matching.count { g ->
            val hs = g.homeScore ?: 0
            val aScore = g.awayScore ?: 0
            if (isHome) hs > aScore else aScore > hs
        }
        val losses = matching.size - wins
        val place = if (isHome) (venue?.let { "at $it" } ?: "at home") else "on the road"
        return GameInsightFact(
            category = InsightCategory.HOME_AWAY,
            title = if (isHome) "Home Ice Record" else "Road Record",
            detail = "$teamName are $wins–$losses $place this season."
        )
    }

    private fun buildHeadToHeadFact(
        games: List<HockeyGame>,
        homeCode: String,
        homeName: String,
        awayCode: String,
        awayName: String
    ): GameInsightFact? {
        val h2h = games.filter { g ->
            g.status.isFinished && g.homeScore != null && g.awayScore != null &&
                g.involvesTeam(homeCode) && g.involvesTeam(awayCode)
        }
        if (h2h.size < 2) return null
        val homeWins = h2h.count { g ->
            val hs = g.homeScore ?: 0
            val aScore = g.awayScore ?: 0
            if (g.homeTeamCode.equals(homeCode, ignoreCase = true)) hs > aScore else aScore > hs
        }
        val awayWins = h2h.size - homeWins
        val text = when {
            homeWins > awayWins -> "$homeName lead the season series $homeWins–$awayWins over $awayName."
            awayWins > homeWins -> "$awayName lead the season series $awayWins–$homeWins over $homeName."
            else -> "$homeName and $awayName are tied $homeWins–$awayWins in their season series."
        }
        return GameInsightFact(
            category = InsightCategory.HEAD_TO_HEAD,
            title = "Season Series",
            detail = text
        )
    }

    private fun buildStandingsComparisonFact(
        homeName: String,
        homeStanding: StandingRow?,
        awayName: String,
        awayStanding: StandingRow?
    ): GameInsightFact? {
        if (homeStanding == null || awayStanding == null) return null
        return GameInsightFact(
            category = InsightCategory.STANDINGS,
            title = "Standings Context",
            detail = "$homeName: #${homeStanding.rank} (${homeStanding.points} pts, GD ${formatGd(homeStanding.goalDiff)}) • $awayName: #${awayStanding.rank} (${awayStanding.points} pts, GD ${formatGd(awayStanding.goalDiff)})."
        )
    }

    private fun formatGd(gd: Int): String = if (gd > 0) "+$gd" else "$gd"
}
