package com.puckwidget.app.sync

import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SmartRefreshPolicyTest {

    private fun gameAt(iso: String, status: GameStatus) = HockeyGame(
        id = "g_$iso",
        leagueId = LeagueId.SHL,
        roundNumber = 20,
        startTimeEpochMs = Instant.parse(iso).toEpochMilli(),
        status = status,
        homeTeamCode = "FBK",
        homeTeamName = "Färjestad",
        homeTeamLogoUrl = null,
        homeScore = null,
        awayTeamCode = "FHC",
        awayTeamName = "Frölunda",
        awayTeamLogoUrl = null,
        awayScore = null,
        period = null,
        periodClock = null,
        venueName = null,
        overtime = false,
        shootout = false
    )

    @Test
    fun evaluate_entersLiveGamedayModeWithinPreGameWindow() {
        val now = Instant.parse("2026-12-03T17:50:00Z").toEpochMilli() // 10m before 18:00 start
        val games = listOf(gameAt("2026-12-03T18:00:00Z", GameStatus.SCHEDULED))

        val decision = SmartRefreshPolicy.evaluate(games, now, smartRefreshEnabled = true)
        assertEquals(RefreshMode.LIVE_GAMEDAY, decision.mode)
        assertEquals(SmartRefreshPolicy.LIVE_POLL_DELAY_MINUTES, decision.nextDelayMinutes)
        assertEquals(1, decision.activeLiveGameIds.size)
    }

    @Test
    fun evaluate_staysBaselineWhenGamesFinishedOrFarAway() {
        val now = Instant.parse("2026-12-03T12:00:00Z").toEpochMilli()
        val games = listOf(
            gameAt("2026-12-03T18:00:00Z", GameStatus.SCHEDULED),
            gameAt("2026-12-01T18:00:00Z", GameStatus.FINAL)
        )

        val decision = SmartRefreshPolicy.evaluate(games, now, smartRefreshEnabled = true)
        assertEquals(RefreshMode.BASELINE_IDLE, decision.mode)
        assertEquals(SmartRefreshPolicy.BASELINE_INTERVAL_MINUTES, decision.nextDelayMinutes)
        assertTrue(decision.activeLiveGameIds.isEmpty())
    }

    @Test
    fun evaluate_respectsDisabledSmartRefreshPreference() {
        val now = Instant.parse("2026-12-03T18:30:00Z").toEpochMilli()
        val games = listOf(gameAt("2026-12-03T18:00:00Z", GameStatus.LIVE))

        val decision = SmartRefreshPolicy.evaluate(games, now, smartRefreshEnabled = false)
        assertEquals(RefreshMode.BASELINE_IDLE, decision.mode)
        assertEquals(SmartRefreshPolicy.BASELINE_INTERVAL_MINUTES, decision.nextDelayMinutes)
    }
}
