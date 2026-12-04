package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.HockeyTeam
import com.puckwidget.app.domain.model.PlayerProfile
import com.puckwidget.app.domain.model.StandingRow
import com.puckwidget.app.domain.model.TeamInsight
import com.puckwidget.app.domain.model.TeamStatMetric
import java.util.Locale
import kotlin.math.abs

/**
 * Computes schedule-derived team total stats (GF/G, GA/G, Home/Away splits, 1-Goal & OT/SO records)
 * and generates factual, data-backed Team Profile insights across all supported leagues.
 */
object TeamInsightsGenerator {

    fun buildScheduleMetrics(
        teamCode: String,
        allGames: List<HockeyGame>,
        allStandings: List<StandingRow>
    ): List<TeamStatMetric> {
        val metrics = mutableListOf<TeamStatMetric>()
        val row = allStandings.firstOrNull { it.teamCode.equals(teamCode, ignoreCase = true) }
        val teamCount = allStandings.size.coerceAtLeast(1)

        if (row != null && row.gamesPlayed > 0) {
            val gfPerGame = row.goalsFor.toFloat() / row.gamesPlayed
            val gaPerGame = row.goalsAgainst.toFloat() / row.gamesPlayed
            val gfRank = allStandings
                .filter { it.gamesPlayed > 0 }
                .sortedByDescending { it.goalsFor.toFloat() / it.gamesPlayed }
                .indexOfFirst { it.teamCode.equals(teamCode, ignoreCase = true) }
                .takeIf { it >= 0 }?.plus(1)
            val gaRank = allStandings
                .filter { it.gamesPlayed > 0 }
                .sortedBy { it.goalsAgainst.toFloat() / it.gamesPlayed }
                .indexOfFirst { it.teamCode.equals(teamCode, ignoreCase = true) }
                .takeIf { it >= 0 }?.plus(1)

            metrics += TeamStatMetric(
                key = "GF_GP",
                label = "Goals For / GP",
                value = String.format(Locale.US, "%.2f", gfPerGame),
                subtitle = "${row.goalsFor} GF in ${row.gamesPlayed} GP",
                leagueRank = gfRank,
                leagueTeamCount = teamCount,
                progressFraction = (gfPerGame / 4.5f).coerceIn(0.05f, 1f)
            )
            metrics += TeamStatMetric(
                key = "GA_GP",
                label = "Goals Against / GP",
                value = String.format(Locale.US, "%.2f", gaPerGame),
                subtitle = "${row.goalsAgainst} GA in ${row.gamesPlayed} GP",
                leagueRank = gaRank,
                leagueTeamCount = teamCount,
                progressFraction = (1f - (gaPerGame / 5.0f)).coerceIn(0.05f, 1f)
            )
        }

        val finished = allGames
            .filter { it.status.isFinished && it.involvesTeam(teamCode) }
            .sortedBy { it.startTimeEpochMs }

        if (finished.isNotEmpty()) {
            val homeGames = finished.filter { it.homeTeamCode.equals(teamCode, ignoreCase = true) }
            val awayGames = finished.filter { it.awayTeamCode.equals(teamCode, ignoreCase = true) }

            if (homeGames.isNotEmpty()) {
                val hWins = homeGames.count { (it.homeScore ?: 0) > (it.awayScore ?: 0) }
                val hLosses = homeGames.size - hWins
                val hGd = homeGames.sumOf { (it.homeScore ?: 0) - (it.awayScore ?: 0) }
                metrics += TeamStatMetric(
                    key = "HOME_SPLIT",
                    label = "Home Record",
                    value = "$hWins-$hLosses",
                    subtitle = "GD ${if (hGd >= 0) "+$hGd" else "$hGd"} (${homeGames.size} GP)",
                    progressFraction = hWins.toFloat() / homeGames.size
                )
            }

            if (awayGames.isNotEmpty()) {
                val aWins = awayGames.count { (it.awayScore ?: 0) > (it.homeScore ?: 0) }
                val aLosses = awayGames.size - aWins
                val aGd = awayGames.sumOf { (it.awayScore ?: 0) - (it.homeScore ?: 0) }
                metrics += TeamStatMetric(
                    key = "AWAY_SPLIT",
                    label = "Away Record",
                    value = "$aWins-$aLosses",
                    subtitle = "GD ${if (aGd >= 0) "+$aGd" else "$aGd"} (${awayGames.size} GP)",
                    progressFraction = aWins.toFloat() / awayGames.size
                )
            }

            val oneGoal = finished.filter { abs((it.homeScore ?: 0) - (it.awayScore ?: 0)) == 1 }
            if (oneGoal.isNotEmpty()) {
                val ogWins = oneGoal.count { didWin(it, teamCode) }
                val ogLosses = oneGoal.size - ogWins
                metrics += TeamStatMetric(
                    key = "ONE_GOAL",
                    label = "1-Goal Games",
                    value = "$ogWins-$ogLosses",
                    subtitle = "${(ogWins * 100 / oneGoal.size)}% win rate",
                    progressFraction = ogWins.toFloat() / oneGoal.size
                )
            }

            val otSo = finished.filter { it.overtime || it.shootout }
            if (otSo.isNotEmpty()) {
                val otWins = otSo.count { didWin(it, teamCode) }
                val otLosses = otSo.size - otWins
                metrics += TeamStatMetric(
                    key = "OT_SO",
                    label = "OT / Shootout",
                    value = "$otWins-$otLosses",
                    subtitle = "${otSo.size} extra-time games",
                    progressFraction = otWins.toFloat() / otSo.size
                )
            }
        }

        return metrics
    }

    fun generate(
        team: HockeyTeam,
        standing: LiveStandingRow?,
        allStandings: List<StandingRow>,
        allGames: List<HockeyGame>,
        form: TeamFormSummary,
        teamStats: List<TeamStatMetric>,
        players: List<PlayerProfile>
    ): List<TeamInsight> {
        val insights = mutableListOf<TeamInsight>()
        val leagueName = team.leagueId.displayName
        val row = standing?.row
        val teamCount = allStandings.size.coerceAtLeast(1)

        // 1. Active Streak & Form Pace
        val streak = form.streakLabel
        if (!streak.isNullOrBlank() && form.recentEntries.isNotEmpty()) {
            val isWinStreak = streak.startsWith("W")
            val last5Wins = form.recentEntries.count { it.outcome.isWin }
            val detail = "${team.shortName} is $last5Wins-${form.recentEntries.size - last5Wins} over its last ${form.recentEntries.size} games" +
                if (row != null) " and sits #${row.rank} in $leagueName (${row.points} pts)." else "."
            insights += TeamInsight(
                category = "Form & Streak",
                headline = if (isWinStreak) "Hot Stretch ($streak)" else "Recent Form ($streak)",
                detail = detail,
                isPositive = if (streak.length >= 2 && streak.drop(1).toIntOrNull()?.let { it >= 2 } == true) isWinStreak else null
            )
        }

        // 2. Offense / Defense Identity (with League Rank)
        if (row != null && row.gamesPlayed >= 3) {
            val gfPerGame = row.goalsFor.toFloat() / row.gamesPlayed
            val gaPerGame = row.goalsAgainst.toFloat() / row.gamesPlayed
            val rankedOff = allStandings
                .filter { it.gamesPlayed > 0 }
                .sortedByDescending { it.goalsFor.toFloat() / it.gamesPlayed }
            val rankedDef = allStandings
                .filter { it.gamesPlayed > 0 }
                .sortedBy { it.goalsAgainst.toFloat() / it.gamesPlayed }
            val offRank = rankedOff.indexOfFirst { it.teamCode.equals(team.code, ignoreCase = true) } + 1
            val defRank = rankedDef.indexOfFirst { it.teamCode.equals(team.code, ignoreCase = true) } + 1

            val headline = when {
                offRank in 1..3 && defRank in 1..4 -> "Two-Way Powerhouse (#$offRank Off / #$defRank Def)"
                offRank in 1..3 -> "High-Octane Offense (#$offRank in $leagueName)"
                defRank in 1..3 -> "Lockdown Defense (#$defRank in $leagueName)"
                offRank >= teamCount - 2 -> "Scoring Struggles (#$offRank Offense)"
                defRank >= teamCount - 2 -> "Defensive Vulnerability (#$defRank Defense)"
                else -> "Balanced Profile (#$offRank Off • #$defRank Def)"
            }
            insights += TeamInsight(
                category = "Team Identity",
                headline = headline,
                detail = String.format(
                    Locale.US,
                    "Averaging %.2f goals for and %.2f goals against per game (%s%d goal differential).",
                    gfPerGame,
                    gaPerGame,
                    if (row.goalDiff >= 0) "+" else "",
                    row.goalDiff
                ),
                isPositive = (offRank in 1..4 || defRank in 1..4) && row.goalDiff >= 0
            )
        }

        // 3. Home vs Away Split
        val finished = allGames.filter { it.status.isFinished && it.involvesTeam(team.code) }
        val homeGames = finished.filter { it.homeTeamCode.equals(team.code, ignoreCase = true) }
        val awayGames = finished.filter { it.awayTeamCode.equals(team.code, ignoreCase = true) }
        if (homeGames.size >= 3 && awayGames.size >= 3) {
            val hW = homeGames.count { (it.homeScore ?: 0) > (it.awayScore ?: 0) }
            val aW = awayGames.count { (it.awayScore ?: 0) > (it.homeScore ?: 0) }
            val hWinPct = hW.toFloat() / homeGames.size
            val aWinPct = aW.toFloat() / awayGames.size
            val hGd = homeGames.sumOf { (it.homeScore ?: 0) - (it.awayScore ?: 0) }
            val aGd = awayGames.sumOf { (it.awayScore ?: 0) - (it.homeScore ?: 0) }

            val headline = when {
                hWinPct - aWinPct >= 0.20f -> "Home Ice Fortress"
                aWinPct - hWinPct >= 0.15f -> "Dangerous Road Team"
                hWinPct >= 0.60f && aWinPct >= 0.55f -> "Strong Home & Away"
                else -> "Home vs. Road Split"
            }
            insights += TeamInsight(
                category = "Venue Splits",
                headline = headline,
                detail = "Home $hW-${homeGames.size - hW} (${formatSigned(hGd)} GD) vs. Away $aW-${awayGames.size - aW} (${formatSigned(aGd)} GD).",
                isPositive = (hWinPct >= 0.60f || aWinPct >= 0.60f)
            )
        }

        // 4. Special Teams Power Index (PP% + PK%)
        val ppMetric = teamStats.firstOrNull { it.key == "PP_PCT" }
        val pkMetric = teamStats.firstOrNull { it.key == "PK_PCT" }
        val ppVal = ppMetric?.value?.replace("%", "")?.toFloatOrNull()
        val pkVal = pkMetric?.value?.replace("%", "")?.toFloatOrNull()
        if (ppVal != null && pkVal != null) {
            val index = ppVal + pkVal
            val label = when {
                index >= 105f -> "Elite Special Teams (${String.format(Locale.US, "%.1f", index)} Index)"
                index >= 100f -> "Positive Special Teams (${String.format(Locale.US, "%.1f", index)} Index)"
                else -> "Special Teams Below Par (${String.format(Locale.US, "%.1f", index)} Index)"
            }
            insights += TeamInsight(
                category = "Special Teams",
                headline = label,
                detail = "Power play clicks at ${ppMetric.value} while penalty kill stands at ${pkMetric.value} (100+ combined index is the league benchmark).",
                isPositive = index >= 102f
            )
        } else if (ppVal != null) {
            insights += TeamInsight(
                category = "Special Teams",
                headline = "Power Play at ${ppMetric.value}",
                detail = ppMetric.subtitle ?: "Special teams efficiency for ${team.shortName}.",
                isPositive = ppVal >= 22f
            )
        }

        // 5. Clutch 1-Goal Games
        val oneGoal = finished.filter { abs((it.homeScore ?: 0) - (it.awayScore ?: 0)) == 1 }
        if (oneGoal.size >= 4) {
            val wins = oneGoal.count { didWin(it, team.code) }
            val losses = oneGoal.size - wins
            val pct = wins.toFloat() / oneGoal.size
            insights += TeamInsight(
                category = "Clutch Factor",
                headline = if (pct >= 0.60f) "Clutch in Tight Games ($wins-$losses)" else "1-Goal Game Record ($wins-$losses)",
                detail = "${team.shortName} has won ${(pct * 100).toInt()}% of its ${oneGoal.size} one-goal decisions this season.",
                isPositive = if (pct >= 0.60f) true else if (pct <= 0.35f) false else null
            )
        }

        // 6. Scoring Leader & Goaltending Backbone
        val topSkater = players
            .filter { !it.isGoalie && it.gamesPlayed > 0 }
            .sortedWith(compareByDescending<PlayerProfile> { it.points }.thenByDescending { it.goals })
            .firstOrNull()
        val topGoalie = players
            .filter { it.isGoalie && it.gamesPlayed > 0 && (it.savePct ?: 0f) > 0f }
            .sortedWith(compareByDescending<PlayerProfile> { it.gamesPlayed }.thenByDescending { it.savePct ?: 0f })
            .firstOrNull()

        if (topSkater != null) {
            val ppg = if (topSkater.gamesPlayed > 0) topSkater.points.toFloat() / topSkater.gamesPlayed else 0f
            val teamGf = row?.goalsFor ?: 0
            val shareText = if (teamGf > 0 && topSkater.points > 0) {
                val pct = ((topSkater.points * 100f) / teamGf).toInt().coerceAtMost(100)
                " — factoring in $pct% of team goals"
            } else {
                ""
            }
            val speedBonus = topSkater.fastestShotKmh?.let {
                String.format(Locale.US, " • top shot %.1f km/h", it)
            }.orEmpty()
            insights += TeamInsight(
                category = "Key Skater",
                headline = "${topSkater.fullName} Leads the Attack",
                detail = String.format(
                    Locale.US,
                    "%d pts (%dG, %dA) in %d GP (%.2f P/G)%s%s.",
                    topSkater.points,
                    topSkater.goals,
                    topSkater.assists,
                    topSkater.gamesPlayed,
                    ppg,
                    shareText,
                    speedBonus
                ),
                isPositive = true
            )
        }

        if (topGoalie != null && topGoalie.savePct != null) {
            val svPctText = String.format(Locale.US, "%.1f%%", topGoalie.savePct * 100f)
            val gaaText = topGoalie.gaa?.let { String.format(Locale.US, " • %.2f GAA", it) }.orEmpty()
            val soText = topGoalie.shutouts?.takeIf { it > 0 }?.let { " • $it SO" }.orEmpty()
            insights += TeamInsight(
                category = "Between the Pipes",
                headline = "${topGoalie.fullName} ($svPctText SV%)",
                detail = "Primary netminder across ${topGoalie.gamesPlayed} appearances$gaaText$soText.",
                isPositive = topGoalie.savePct >= 0.91f
            )
        }

        return insights
    }

    private fun didWin(game: HockeyGame, teamCode: String): Boolean {
        val h = game.homeScore ?: 0
        val a = game.awayScore ?: 0
        return if (game.homeTeamCode.equals(teamCode, ignoreCase = true)) h > a else a > h
    }

    private fun formatSigned(value: Int): String = if (value >= 0) "+$value" else "$value"
}
