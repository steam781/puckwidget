package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.GameDetail
import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.InsightCategory
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.PeriodScore
import com.puckwidget.app.domain.model.StandingRow
import com.puckwidget.app.domain.model.StandingZone
import org.junit.Assert.assertTrue
import org.junit.Test

class GameInsightsGeneratorTest {

    private fun finishedGame(
        id: String,
        timeMs: Long,
        home: String,
        away: String,
        homeScore: Int,
        awayScore: Int,
        status: GameStatus = GameStatus.FINAL
    ) = HockeyGame(
        id = id,
        leagueId = LeagueId.SHL,
        roundNumber = 10,
        startTimeEpochMs = timeMs,
        status = status,
        homeTeamCode = home,
        homeTeamName = home,
        homeTeamLogoUrl = null,
        homeScore = homeScore,
        awayTeamCode = away,
        awayTeamName = away,
        awayTeamLogoUrl = null,
        awayScore = awayScore,
        period = null,
        periodClock = null,
        venueName = "Löfbergs Arena",
        overtime = status == GameStatus.FINAL_OT,
        shootout = status == GameStatus.FINAL_SO
    )

    private fun standing(rank: Int, code: String, pts: Int) = StandingRow(
        leagueId = LeagueId.SHL,
        rank = rank,
        teamCode = code,
        teamName = code,
        shortName = code,
        logoUrl = null,
        gamesPlayed = 20,
        wins = 12,
        otWins = 2,
        otLosses = 1,
        losses = 5,
        goalsFor = 60,
        goalsAgainst = 40,
        goalDiff = 20,
        points = pts,
        zone = StandingZone.PLAYOFF_DIRECT
    )

    @Test
    fun generate_detectsOvertimeThrillerWinningStreakAndSeasonSeries() {
        val currentGame = finishedGame(
            id = "g4",
            timeMs = 40_000L,
            home = "FBK",
            away = "FHC",
            homeScore = 4,
            awayScore = 3,
            status = GameStatus.FINAL_OT
        )
        val seasonGames = listOf(
            finishedGame("g1", 10_000L, "FBK", "HV71", 3, 1),
            finishedGame("g2", 20_000L, "FHC", "FBK", 1, 2),
            finishedGame("g3", 30_000L, "FBK", "SKE", 5, 2),
            currentGame
        )
        val detail = GameDetail(
            game = currentGame,
            periods = listOf(
                PeriodScore(1, "P1", 1, 1),
                PeriodScore(2, "P2", 1, 1),
                PeriodScore(3, "P3", 1, 1),
                PeriodScore(4, "OT", 1, 0)
            ),
            headToHeadStats = emptyList(),
            topScorers = emptyList(),
            attendance = 8250
        )

        val summary = GameInsightsGenerator.generate(
            detail = detail,
            allGames = seasonGames,
            standings = listOf(standing(1, "FBK", 52), standing(2, "FHC", 45))
        )

        assertTrue("Expected OT headline, got: ${summary.headline}", summary.headline.contains("overtime", ignoreCase = true))
        assertTrue("Expected attendance in recap, got: ${summary.recapParagraph}", summary.recapParagraph.contains("8,250"))
        assertTrue("Expected winning streak fact", summary.facts.any { it.category == InsightCategory.STREAK && it.detail.contains("4 straight") })
        assertTrue("Expected season series H2H fact", summary.facts.any { it.category == InsightCategory.HEAD_TO_HEAD && it.detail.contains("2–0") })
    }

    @Test
    fun generate_detectsShutoutWin() {
        val shutout = finishedGame("s1", 10_000L, "SKE", "LHC", 3, 0)
        val detail = GameDetail(shutout, emptyList(), emptyList(), emptyList())
        val summary = GameInsightsGenerator.generate(detail, listOf(shutout), emptyList())

        assertTrue(summary.headline.contains("shut out", ignoreCase = true))
    }
}
