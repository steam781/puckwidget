package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.StandingRow
import com.puckwidget.app.domain.model.StandingZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveStandingsCalculatorTest {

    private fun standing(
        rank: Int,
        code: String,
        gp: Int,
        pts: Int,
        gf: Int,
        ga: Int,
        w: Int = 10
    ) = StandingRow(
        leagueId = LeagueId.SHL,
        rank = rank,
        teamCode = code,
        teamName = code,
        shortName = code,
        logoUrl = null,
        gamesPlayed = gp,
        wins = w,
        otWins = 0,
        otLosses = 0,
        losses = (gp - w).coerceAtLeast(0),
        goalsFor = gf,
        goalsAgainst = ga,
        goalDiff = gf - ga,
        points = pts,
        zone = when (rank) {
            in 1..6 -> StandingZone.PLAYOFF_DIRECT
            in 7..10 -> StandingZone.PLAY_IN
            in 11..12 -> StandingZone.SAFE
            else -> StandingZone.RELEGATION
        }
    )

    private fun liveGame(
        id: String,
        home: String,
        away: String,
        homeScore: Int,
        awayScore: Int,
        period: Int = 2,
        status: GameStatus = GameStatus.LIVE
    ) = HockeyGame(
        id = id,
        leagueId = LeagueId.SHL,
        roundNumber = 21,
        startTimeEpochMs = 1_796_320_000_000L,
        status = status,
        homeTeamCode = home,
        homeTeamName = home,
        homeTeamLogoUrl = null,
        homeScore = homeScore,
        awayTeamCode = away,
        awayTeamName = away,
        awayTeamLogoUrl = null,
        awayScore = awayScore,
        period = period,
        periodClock = "12:00",
        venueName = null,
        overtime = period >= 4,
        shootout = period >= 5
    )

    @Test
    fun compute_appliesRegulationPointsReordersTableAndSetsRankDeltas() {
        val official = listOf(
            standing(rank = 1, code = "FBK", gp = 20, pts = 42, gf = 60, ga = 40),
            standing(rank = 2, code = "FHC", gp = 20, pts = 40, gf = 58, ga = 42),
            standing(rank = 3, code = "SKE", gp = 20, pts = 39, gf = 55, ga = 45)
        )
        // FHC leads FBK 3-1 in Period 2 -> FHC gets +3 (43 pts, climbs #2 -> #1), FBK gets +0 (42 pts, drops #1 -> #2)
        val games = listOf(
            liveGame("g1", home = "FHC", away = "FBK", homeScore = 3, awayScore = 1, period = 2)
        )

        val result = LiveStandingsCalculator.compute(official, games)
        assertTrue(result.isLiveActive)
        assertEquals(1, result.liveGamesCount)

        val first = result.rows[0]
        assertEquals("FHC", first.row.teamCode)
        assertEquals(1, first.row.rank)
        assertEquals(43, first.row.points)
        assertEquals(21, first.row.gamesPlayed)
        assertEquals(+1, first.rankDelta)
        assertEquals(3, first.pointsDelta)
        assertTrue(first.isPlayingLive)

        val second = result.rows[1]
        assertEquals("FBK", second.row.teamCode)
        assertEquals(2, second.row.rank)
        assertEquals(42, second.row.points)
        assertEquals(-1, second.rankDelta)
        assertEquals(0, second.pointsDelta)

        val third = result.rows[2]
        assertEquals("SKE", third.row.teamCode)
        assertEquals(0, third.rankDelta)
        assertFalse(third.isPlayingLive)
    }

    @Test
    fun compute_awardsOnePointEachForTiedRegulationAndTwoOneForOvertime() {
        val official = listOf(
            standing(rank = 1, code = "RBK", gp = 20, pts = 30, gf = 50, ga = 50),
            standing(rank = 2, code = "VLH", gp = 20, pts = 30, gf = 49, ga = 50),
            standing(rank = 3, code = "LHF", gp = 20, pts = 30, gf = 48, ga = 50),
            standing(rank = 4, code = "MIF", gp = 20, pts = 30, gf = 47, ga = 50)
        )
        val games = listOf(
            // Tied in P3 -> +1 pt each
            liveGame("g_tie", home = "RBK", away = "VLH", homeScore = 2, awayScore = 2, period = 3),
            // Leading in OT (P4) -> +2 pts winner, +1 pt loser
            liveGame("g_ot", home = "LHF", away = "MIF", homeScore = 3, awayScore = 2, period = 4)
        )

        val result = LiveStandingsCalculator.compute(official, games)
        val byCode = result.rows.associateBy { it.row.teamCode }

        assertEquals(31, byCode["RBK"]!!.row.points)
        assertEquals(1, byCode["RBK"]!!.pointsDelta)
        assertEquals(31, byCode["VLH"]!!.row.points)
        assertEquals(1, byCode["VLH"]!!.pointsDelta)

        assertEquals(32, byCode["LHF"]!!.row.points)
        assertEquals(2, byCode["LHF"]!!.pointsDelta)
        assertEquals(1, byCode["LHF"]!!.row.rank) // Climbed to #1!
        assertEquals(31, byCode["MIF"]!!.row.points)
        assertEquals(1, byCode["MIF"]!!.pointsDelta)
    }

    @Test
    fun compute_avoidsDoubleCountingWhenApiAlreadyIncludedGameInGp() {
        val official = listOf(
            standing(rank = 1, code = "FBK", gp = 2, pts = 6, gf = 8, ga = 3),
            standing(rank = 2, code = "FHC", gp = 2, pts = 3, gf = 4, ga = 5)
        )
        // Only 1 finished game in schedule, yet official GP is already 2 -> API already counted the live game
        val games = listOf(
            liveGame("fin1", home = "FBK", away = "FHC", homeScore = 4, awayScore = 2, period = 3, status = GameStatus.FINAL),
            liveGame("live1", home = "FBK", away = "FHC", homeScore = 4, awayScore = 1, period = 3, status = GameStatus.LIVE)
        )

        val result = LiveStandingsCalculator.compute(official, games)
        assertTrue(result.isLiveActive)
        assertEquals(2, result.rows[0].row.gamesPlayed)
        assertEquals(6, result.rows[0].row.points)
    }

    @Test
    fun compute_reclassifiesZoneWhenTeamClimbsIntoTopSix() {
        val official = (1..7).map { rank ->
            standing(
                rank = rank,
                code = "T$rank",
                gp = 20,
                pts = 50 - rank * 2, // T6=38, T7=36
                gf = 50,
                ga = 45
            )
        }
        // T7 leads T6 -> T7 goes 36+3=39 (#6 PLAYOFF_DIRECT), T6 stays 38 (#7 PLAY_IN)
        val games = listOf(
            liveGame("g_cut", home = "T7", away = "T6", homeScore = 2, awayScore = 0, period = 2)
        )

        val result = LiveStandingsCalculator.compute(official, games)
        val t7 = result.rows.first { it.row.teamCode == "T7" }
        val t6 = result.rows.first { it.row.teamCode == "T6" }

        assertEquals(6, t7.row.rank)
        assertEquals(StandingZone.PLAYOFF_DIRECT, t7.row.zone)
        assertEquals(+1, t7.rankDelta)

        assertEquals(7, t6.row.rank)
        assertEquals(StandingZone.PLAY_IN, t6.row.zone)
        assertEquals(-1, t6.rankDelta)
    }

    @Test
    fun compute_usesNhlTwoTwoOneZeroPointsSystemForNhlStandings() {
        val official = listOf(
            standing(rank = 1, code = "EDM", gp = 50, pts = 68, gf = 160, ga = 135).copy(leagueId = LeagueId.NHL),
            standing(rank = 2, code = "TOR", gp = 50, pts = 67, gf = 155, ga = 138).copy(leagueId = LeagueId.NHL),
            standing(rank = 3, code = "CAR", gp = 50, pts = 66, gf = 150, ga = 140).copy(leagueId = LeagueId.NHL),
            standing(rank = 4, code = "NYR", gp = 50, pts = 66, gf = 148, ga = 141).copy(leagueId = LeagueId.NHL)
        )
        val games = listOf(
            // TOR leads EDM in regulation -> TOR gets +2 (69), EDM gets +0 (68)
            liveGame("nhl1", home = "TOR", away = "EDM", homeScore = 3, awayScore = 1, period = 2)
                .copy(leagueId = LeagueId.NHL),
            // CAR leads NYR in OT -> CAR gets +2 (68), NYR gets +1 (67)
            liveGame("nhl2", home = "CAR", away = "NYR", homeScore = 4, awayScore = 3, period = 4)
                .copy(leagueId = LeagueId.NHL)
        )

        val result = LiveStandingsCalculator.compute(official, games)
        val byCode = result.rows.associateBy { it.row.teamCode }

        assertEquals(69, byCode["TOR"]!!.row.points)
        assertEquals(2, byCode["TOR"]!!.pointsDelta)
        assertEquals(1, byCode["TOR"]!!.row.rank)

        assertEquals(68, byCode["EDM"]!!.row.points)
        assertEquals(0, byCode["EDM"]!!.pointsDelta)

        assertEquals(68, byCode["CAR"]!!.row.points)
        assertEquals(2, byCode["CAR"]!!.pointsDelta)

        assertEquals(67, byCode["NYR"]!!.row.points)
        assertEquals(1, byCode["NYR"]!!.pointsDelta)
    }
}

