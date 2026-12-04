package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.GoalCageTarget
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.PlayEventType
import com.puckwidget.app.domain.model.ShotOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveShotSelectorTest {

    private fun game(
        id: String,
        home: String,
        away: String,
        status: GameStatus,
        startMs: Long
    ) = HockeyGame(
        id = id,
        leagueId = LeagueId.SHL,
        roundNumber = 40,
        startTimeEpochMs = startMs,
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
        periodClock = if (status.isLive) "10:00" else null,
        venueName = null,
        overtime = false,
        shootout = false
    )

    private fun shot(
        id: String,
        isHome: Boolean = true,
        outcome: ShotOutcome = ShotOutcome.SAVED,
        hasCoords: Boolean = true,
        cageTarget: GoalCageTarget? = null
    ) = PlayByPlayEvent(
        id = id,
        type = if (outcome == ShotOutcome.GOAL) PlayEventType.GOAL else PlayEventType.SHOT,
        period = 2,
        clock = "12:34",
        teamCode = if (isHome) "HV71" else "MIF",
        isHomeTeam = isHome,
        playerName = "André Petersson",
        jerseyNumber = "20",
        locationX = if (hasCoords) 85f else null,
        locationY = if (hasCoords) 15f else null,
        shotOutcome = outcome,
        goalCageTarget = cageTarget
    )

    @Test
    fun `selectTargetGame prioritizes pinned team live game over other live and finished games`() {
        val now = 1_000_000L
        val games = listOf(
            game("fin", "HV71", "FHC", GameStatus.FINAL, now - 86_400_000L),
            game("live_other", "FBK", "LHF", GameStatus.LIVE, now - 1_800_000L),
            game("live_fav", "HV71", "MIF", GameStatus.LIVE, now - 1_200_000L)
        )

        val pick = LiveShotSelector.selectTargetGame(
            games = games,
            pinnedTeamCode = "HV71",
            favoriteTeamCode = "FBK",
            nowEpochMs = now
        )

        assertNotNull(pick)
        assertEquals("live_fav", pick!!.game.id)
        assertEquals(LiveShotGameReason.LIVE_PINNED_TEAM, pick.reason)
    }

    @Test
    fun `selectTargetGame falls back to any live game then recent finished game with cached shots`() {
        val now = 1_000_000L
        val finishedOld = game("fin_old", "HV71", "FHC", GameStatus.FINAL, now - 200_000L)
        val finishedNew = game("fin_new", "HV71", "MIF", GameStatus.FINAL, now - 100_000L)
        val upcoming = game("up", "HV71", "FBK", GameStatus.SCHEDULED, now + 500_000L)

        val pickCached = LiveShotSelector.selectTargetGame(
            games = listOf(finishedOld, finishedNew, upcoming),
            pinnedTeamCode = null,
            favoriteTeamCode = "HV71",
            nowEpochMs = now,
            cachedGameIdsWithShots = setOf("fin_old")
        )

        assertNotNull(pickCached)
        assertEquals("fin_old", pickCached!!.game.id)
        assertEquals(LiveShotGameReason.RECENT_FINISHED, pickCached.reason)
    }

    @Test
    fun `resolveShotState auto-snaps to newest shot when live shot count increases`() {
        val events = listOf(
            shot("s1", isHome = true, outcome = ShotOutcome.SAVED),
            shot("s2", isHome = false, outcome = ShotOutcome.BLOCKED),
            shot("s3", isHome = true, outcome = ShotOutcome.GOAL),
            shot("no_coords", isHome = true, outcome = ShotOutcome.SAVED, hasCoords = false)
        )

        // User was viewing s1, then s3 arrived live (lastSeenShotCount was 2, now 3)
        val state = LiveShotSelector.resolveShotState(
            events = events,
            filterMode = ShotFilterMode.ALL,
            selectedEventId = "s1",
            lastSeenShotCount = 2,
            isLive = true
        )

        assertEquals(3, state.allShots.size)
        assertEquals("s3", state.selectedShot?.id)
        assertEquals(2, state.homeSog) // s1 saved + s3 goal
        assertEquals(0, state.awaySog) // s2 blocked doesn't count as SOG
        assertEquals(1, state.outcomeCounts.goals)
        assertEquals(1, state.outcomeCounts.saved)
        assertEquals(1, state.outcomeCounts.blocked)
        assertFalse(state.hasGoalCageData)
    }

    @Test
    fun `resolveShotState preserves user selection when no new live shots arrived and supports Goals filter`() {
        val ehlCage = GoalCageTarget(-0.33f, 0.33f, 0.5f, 1.0f, true, "Top-Center")
        val events = listOf(
            shot("s1", isHome = true, outcome = ShotOutcome.GOAL, cageTarget = ehlCage),
            shot("s2", isHome = false, outcome = ShotOutcome.SAVED, cageTarget = ehlCage),
            shot("s3", isHome = true, outcome = ShotOutcome.WIDE)
        )

        val preserved = LiveShotSelector.resolveShotState(
            events = events,
            filterMode = ShotFilterMode.ALL,
            selectedEventId = "s2",
            lastSeenShotCount = 3,
            isLive = true
        )
        assertEquals("s2", preserved.selectedShot?.id)
        assertTrue(preserved.hasGoalCageData)

        val goalsOnly = LiveShotSelector.resolveShotState(
            events = events,
            filterMode = ShotFilterMode.GOALS_ONLY,
            selectedEventId = "s2",
            lastSeenShotCount = 3,
            isLive = false
        )
        assertEquals(1, goalsOnly.visibleShots.size)
        assertEquals("s1", goalsOnly.selectedShot?.id)
    }

    @Test
    fun `stepShotEventId wraps around cleanly in both directions`() {
        val shots = listOf(shot("s1"), shot("s2"), shot("s3"))
        assertEquals("s1", LiveShotSelector.stepShotEventId(shots, "s3", +1))
        assertEquals("s3", LiveShotSelector.stepShotEventId(shots, "s1", -1))
        assertEquals("s2", LiveShotSelector.stepShotEventId(shots, "s1", +1))
        assertNull(LiveShotSelector.stepShotEventId(emptyList(), null, +1))
    }
}
