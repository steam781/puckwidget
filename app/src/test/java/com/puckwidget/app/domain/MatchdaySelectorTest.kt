package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class MatchdaySelectorTest {

    private val utc = ZoneOffset.UTC
    private val dec3Noon = Instant.parse("2026-12-03T12:00:00Z").toEpochMilli()

    private fun game(
        id: String,
        isoTime: String,
        status: GameStatus,
        home: String = "FBK",
        away: String = "FHC"
    ) = HockeyGame(
        id = id,
        leagueId = LeagueId.SHL,
        roundNumber = 21,
        startTimeEpochMs = Instant.parse(isoTime).toEpochMilli(),
        status = status,
        homeTeamCode = home,
        homeTeamName = home,
        homeTeamLogoUrl = null,
        homeScore = if (status == GameStatus.SCHEDULED) null else 2,
        awayTeamCode = away,
        awayTeamName = away,
        awayTeamLogoUrl = null,
        awayScore = if (status == GameStatus.SCHEDULED) null else 1,
        period = if (status.isLive) 2 else null,
        periodClock = if (status.isLive) "11:05" else null,
        venueName = "Löfbergs Arena",
        overtime = false,
        shootout = false
    )

    @Test
    fun selectWidgetGames_prioritizesLiveAndTodayGames() {
        val games = listOf(
            game("past", "2026-12-01T18:00:00Z", GameStatus.FINAL),
            game("today_sched", "2026-12-03T18:00:00Z", GameStatus.SCHEDULED, "RBK", "VLH"),
            game("today_live", "2026-12-03T17:30:00Z", GameStatus.LIVE, "FBK", "FHC"),
            game("future", "2026-12-05T14:15:00Z", GameStatus.SCHEDULED, "SKE", "LHF")
        )

        val selection = MatchdaySelector.selectWidgetGames(games, dec3Noon, utc)
        assertTrue(selection.hasLiveGames)
        assertEquals("Today • LIVE", selection.title)
        assertEquals(listOf("today_live", "today_sched"), selection.games.map { it.id })
    }

    @Test
    fun selectWidgetGames_fallsBackToTomorrowOrNextMatchdayWhenNoGamesToday() {
        val games = listOf(
            game("past", "2026-12-01T18:00:00Z", GameStatus.FINAL),
            game("tomorrow_1", "2026-12-04T18:00:00Z", GameStatus.SCHEDULED, "FBK", "HV71"),
            game("tomorrow_2", "2026-12-04T18:00:00Z", GameStatus.SCHEDULED, "RBK", "MIF"),
            game("later", "2026-12-06T14:00:00Z", GameStatus.SCHEDULED, "SKE", "LHC")
        )

        val selection = MatchdaySelector.selectWidgetGames(games, dec3Noon, utc)
        assertFalse(selection.hasLiveGames)
        assertEquals("Tomorrow", selection.title)
        assertEquals(2, selection.games.size)
    }

    @Test
    fun selectWidgetGames_fallsBackToLatestResultsWhenSeasonEnded() {
        val games = listOf(
            game("old", "2026-11-28T18:00:00Z", GameStatus.FINAL),
            game("latest", "2026-12-01T18:00:00Z", GameStatus.FINAL_OT)
        )

        val selection = MatchdaySelector.selectWidgetGames(games, dec3Noon, utc)
        assertFalse(selection.hasLiveGames)
        assertTrue(selection.title.startsWith("Latest"))
        assertEquals(listOf("latest"), selection.games.map { it.id })
    }

    @Test
    fun selectTeamSpotlightGame_picksLiveOverNextAndRecent() {
        val games = listOf(
            game("g1", "2026-12-01T18:00:00Z", GameStatus.FINAL, "FBK", "LHF"),
            game("g2", "2026-12-03T18:00:00Z", GameStatus.LIVE, "FHC", "FBK"),
            game("g3", "2026-12-06T15:00:00Z", GameStatus.SCHEDULED, "FBK", "SKE")
        )

        val spot = MatchdaySelector.selectTeamSpotlightGame(games, "FBK", dec3Noon, utc)
        assertEquals("LIVE NOW", spot.label)
        assertEquals("g2", spot.featuredGame?.id)
    }
}
