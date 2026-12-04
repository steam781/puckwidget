package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.HockeyTeam
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.PlayerPositionGroup
import com.puckwidget.app.domain.model.PlayerProfile
import com.puckwidget.app.domain.model.StandingRow
import com.puckwidget.app.domain.model.StandingZone
import com.puckwidget.app.domain.model.TeamStatMetric
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamInsightsGeneratorTest {

    private fun standing(rank: Int, code: String, gp: Int, gf: Int, ga: Int, pts: Int) = StandingRow(
        leagueId = LeagueId.SHL,
        rank = rank,
        teamCode = code,
        teamName = code,
        shortName = code,
        logoUrl = null,
        gamesPlayed = gp,
        wins = pts / 3,
        otWins = 0,
        otLosses = 0,
        losses = (gp - pts / 3).coerceAtLeast(0),
        goalsFor = gf,
        goalsAgainst = ga,
        goalDiff = gf - ga,
        points = pts,
        zone = StandingZone.PLAYOFF_DIRECT
    )

    private fun finishedGame(
        id: String,
        home: String,
        away: String,
        hs: Int,
        asScore: Int,
        ot: Boolean = false
    ) = HockeyGame(
        id = id,
        leagueId = LeagueId.SHL,
        roundNumber = 1,
        startTimeEpochMs = 1_796_000_000_000L + id.hashCode(),
        status = GameStatus.FINAL,
        homeTeamCode = home,
        homeTeamName = home,
        homeTeamLogoUrl = null,
        homeScore = hs,
        awayTeamCode = away,
        awayTeamName = away,
        awayTeamLogoUrl = null,
        awayScore = asScore,
        period = if (ot) 4 else 3,
        periodClock = "20:00",
        venueName = null,
        overtime = ot,
        shootout = false
    )

    @Test
    fun buildScheduleMetrics_computesGfGaRanksHomeAwayAndCloseGames() {
        val standings = listOf(
            standing(1, "SKE", gp = 10, gf = 40, ga = 20, pts = 24),
            standing(2, "FBK", gp = 10, gf = 30, ga = 25, pts = 18),
            standing(3, "HV71", gp = 10, gf = 22, ga = 35, pts = 9)
        )
        val games = listOf(
            finishedGame("g1", "SKE", "FBK", 4, 3),
            finishedGame("g2", "SKE", "HV71", 5, 1),
            finishedGame("g3", "SKE", "FBK", 3, 2, ot = true),
            finishedGame("g4", "HV71", "SKE", 2, 1),
            finishedGame("g5", "FBK", "SKE", 4, 2),
            finishedGame("g6", "HV71", "SKE", 3, 4)
        )

        val metrics = TeamInsightsGenerator.buildScheduleMetrics("SKE", games, standings).associateBy { it.key }

        assertEquals("4.00", metrics["GF_GP"]!!.value)
        assertEquals(1, metrics["GF_GP"]!!.leagueRank)
        assertEquals("2.00", metrics["GA_GP"]!!.value)
        assertEquals(1, metrics["GA_GP"]!!.leagueRank)
        assertEquals("3-0", metrics["HOME_SPLIT"]!!.value)
        assertEquals("1-2", metrics["AWAY_SPLIT"]!!.value)
        assertEquals("3-1", metrics["ONE_GOAL"]!!.value)
        assertEquals("1-0", metrics["OT_SO"]!!.value)
    }

    @Test
    fun generate_producesOffenseSpecialTeamsHomeFortressAndPlayerInsights() {
        val team = HockeyTeam(
            id = "SKE",
            leagueId = LeagueId.SHL,
            code = "SKE",
            shortName = "Skellefteå",
            fullName = "Skellefteå AIK",
            logoUrl = null
        )
        val standings = listOf(
            standing(1, "SKE", gp = 20, gf = 72, ga = 42, pts = 45),
            standing(2, "FBK", gp = 20, gf = 58, ga = 48, pts = 38),
            standing(3, "HV71", gp = 20, gf = 46, ga = 64, pts = 22)
        )
        val games = listOf(
            finishedGame("h1", "SKE", "FBK", 4, 1),
            finishedGame("h2", "SKE", "HV71", 5, 2),
            finishedGame("h3", "SKE", "FBK", 3, 1),
            finishedGame("a1", "FBK", "SKE", 4, 2),
            finishedGame("a2", "HV71", "SKE", 3, 2),
            finishedGame("a3", "FBK", "SKE", 2, 1)
        )
        val liveRow = LiveStandingRow(standings[0], 1, 0, 0, false, null)
        val form = TeamFormCalculator.computeForm(games, "SKE", nowEpochMs = Long.MAX_VALUE)
        val extraStats = listOf(
            TeamStatMetric("PP_PCT", "Power Play %", "29.7%"),
            TeamStatMetric("PK_PCT", "Penalty Kill %", "82.8%")
        )
        val players = listOf(
            PlayerProfile("p1", "Oscar Lindberg", "24", "C", PlayerPositionGroup.FORWARD, gamesPlayed = 20, goals = 10, assists = 18, points = 28),
            PlayerProfile("g1", "Linus Söderström", "32", "G", PlayerPositionGroup.GOALIE, gamesPlayed = 15, savePct = 0.931f, gaa = 1.85f, shutouts = 3)
        )

        val insights = TeamInsightsGenerator.generate(
            team = team,
            standing = liveRow,
            allStandings = standings,
            allGames = games,
            form = form,
            teamStats = extraStats,
            players = players
        )

        assertTrue(insights.any { it.category == "Team Identity" && it.headline.contains("Two-Way") })
        assertTrue(insights.any { it.category == "Venue Splits" && it.headline.contains("Home Ice Fortress") })
        assertTrue(insights.any { it.category == "Special Teams" && it.headline.contains("Elite Special Teams") })
        assertTrue(insights.any { it.category == "Key Skater" && it.headline.contains("Oscar Lindberg") })
        assertTrue(insights.any { it.category == "Between the Pipes" && it.headline.contains("93.1%") })
    }
}
