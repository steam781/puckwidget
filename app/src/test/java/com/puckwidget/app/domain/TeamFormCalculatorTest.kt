package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.StandingRow
import com.puckwidget.app.domain.model.StandingZone
import org.junit.Assert.assertEquals
import org.junit.Test

class TeamFormCalculatorTest {

    private fun game(
        id: String,
        timeMs: Long,
        home: String,
        away: String,
        homeScore: Int?,
        awayScore: Int?,
        status: GameStatus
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
        venueName = null,
        overtime = status == GameStatus.FINAL_OT,
        shootout = status == GameStatus.FINAL_SO
    )

    private fun liveRow(rank: Int, pts: Int) = LiveStandingRow(
        row = StandingRow(
            leagueId = LeagueId.SHL,
            rank = rank,
            teamCode = "T$rank",
            teamName = "Team $rank",
            shortName = "T$rank",
            logoUrl = null,
            gamesPlayed = 20,
            wins = 10,
            otWins = 0,
            otLosses = 0,
            losses = 10,
            goalsFor = 50,
            goalsAgainst = 50,
            goalDiff = 0,
            points = pts,
            zone = when (rank) {
                in 1..6 -> StandingZone.PLAYOFF_DIRECT
                in 7..10 -> StandingZone.PLAY_IN
                in 11..12 -> StandingZone.SAFE
                else -> StandingZone.RELEGATION
            }
        ),
        officialRank = rank,
        rankDelta = 0,
        pointsDelta = 0,
        isPlayingLive = false,
        liveGameSnippet = null
    )

    @Test
    fun computeForm_returnsLastFiveOutcomesStreakAndUpcoming() {
        val now = 10_000_000L
        val games = listOf(
            game("g1", 1_000L, "FBK", "HV71", 1, 3, GameStatus.FINAL),       // L
            game("g2", 2_000L, "FHC", "FBK", 3, 2, GameStatus.FINAL_OT),     // OTL
            game("g3", 3_000L, "FBK", "SKE", 4, 2, GameStatus.FINAL),        // W
            game("g4", 4_000L, "RBK", "FBK", 2, 3, GameStatus.FINAL_SO),     // OTW
            game("g5", 5_000L, "FBK", "MIF", 5, 1, GameStatus.FINAL),        // W
            game("g6", now + 86_400_000L, "VLH", "FBK", null, null, GameStatus.SCHEDULED),
            game("g7", now + 172_800_000L, "FBK", "LHF", null, null, GameStatus.SCHEDULED)
        )

        val summary = TeamFormCalculator.computeForm(games, "FBK", nowEpochMs = now)
        assertEquals(
            listOf(FormOutcome.LOSS, FormOutcome.OT_LOSS, FormOutcome.WIN, FormOutcome.OT_WIN, FormOutcome.WIN),
            summary.recentEntries.map { it.outcome }
        )
        assertEquals("3W", summary.streakLabel)
        assertEquals(listOf("g6", "g7"), summary.upcomingGames.map { it.id })
    }

    @Test
    fun extractNeighborhood_clampsAtTopMiddleAndBottom() {
        val rows = (1..14).map { liveRow(it, 60 - it * 2) }

        assertEquals(listOf("T1", "T2", "T3"), TeamFormCalculator.extractNeighborhood(rows, "T1", 1).map { it.row.teamCode })
        assertEquals(listOf("T6", "T7", "T8"), TeamFormCalculator.extractNeighborhood(rows, "T7", 1).map { it.row.teamCode })
        assertEquals(listOf("T12", "T13", "T14"), TeamFormCalculator.extractNeighborhood(rows, "T14", 1).map { it.row.teamCode })
    }

    @Test
    fun extractCutlineGroups_separatesPlayoffAndRelegationBattles() {
        val rows = (1..14).map { liveRow(it, 60 - it * 2) }
        val groups = TeamFormCalculator.extractCutlineGroups(rows)

        assertEquals((5..11).toList(), groups.playoffBubble.map { it.row.rank })
        assertEquals((11..14).toList(), groups.relegationBattle.map { it.row.rank })
        assertEquals(48, groups.sixthPlacePoints)
        assertEquals(40, groups.tenthPlacePoints)
        assertEquals(36, groups.twelfthPlacePoints)
    }

    @Test
    fun extractCutlineGroups_adaptsToNhlLiigaAndEhlCutlines() {
        val nhlRows = (1..32).map { liveRow(it, 110 - it * 2) }
        val nhl = TeamFormCalculator.extractCutlineGroups(nhlRows, LeagueId.NHL)
        assertEquals((13..20).toList(), nhl.playoffBubble.map { it.row.rank })
        assertEquals(16, nhl.primaryCutlineRank)

        val liigaRows = (1..16).map { liveRow(it, 80 - it * 2) }
        val liiga = TeamFormCalculator.extractCutlineGroups(liigaRows, LeagueId.LIIGA)
        assertEquals((3..8).toList(), liiga.playoffBubble.map { it.row.rank })
        assertEquals(4, liiga.primaryCutlineRank)
        assertEquals(12, liiga.secondaryCutlineRank)

        val ehlRows = (1..9).map { liveRow(it, 50 - it * 2) }
        val ehl = TeamFormCalculator.extractCutlineGroups(ehlRows, LeagueId.EHL)
        assertEquals((5..9).toList(), ehl.playoffBubble.map { it.row.rank })
        assertEquals(8, ehl.primaryCutlineRank)
    }
}

