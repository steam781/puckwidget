package com.puckwidget.app.data.remote.ehl

import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.ShotOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EhlParserTest {

    private val baseGame = HockeyGame(
        id = "ehl_test_1",
        leagueId = LeagueId.EHL,
        roundNumber = 20,
        startTimeEpochMs = 1796320800000L, // 2026-12-03T18:00:00Z
        status = GameStatus.FINAL,
        homeTeamCode = "FRI",
        homeTeamName = "Frisk Asker",
        homeTeamLogoUrl = null,
        homeScore = 3,
        awayTeamCode = "STO",
        awayTeamName = "Storhamar",
        awayTeamLogoUrl = null,
        awayScore = 1,
        period = null,
        periodClock = null,
        venueName = "Varner Arena",
        overtime = false,
        shootout = false
    )

    @Test
    fun parseMatchDetail_mapsOnNet3x2ReclassifiesOffTargetSavedToWideAndConvertsSpeed() {
        val shotsJson = """
            {
              "shots": [
                {
                  "team": "Home", "period": 1, "secondsFromPeriodStart": 95,
                  "startXPosition": 21.5, "startYPosition": -2.0, "speed": 30.0,
                  "result": "Goal", "shooter": "101", "screeningPlayers": ["201"],
                  "fromLateralPass": true,
                  "shotDirection": {"horizontal": [0.33, 1], "vertical": [0.5, 1], "goalHorizontalLimits": [-1, 1], "goalVerticalLimits": [0, 1]}
                },
                {
                  "team": "Away", "period": 1, "secondsFromPeriodStart": 140,
                  "startXPosition": -18.0, "startYPosition": 3.0, "speed": 25.0,
                  "result": "Saved", "shooter": "102", "screeningPlayers": [],
                  "fromLateralPass": false,
                  "shotDirection": {"horizontal": [-2, -1], "vertical": [0, 2], "goalHorizontalLimits": [-1, 1], "goalVerticalLimits": [0, 1]}
                },
                {
                  "team": "Home", "period": 2, "secondsFromPeriodStart": 30,
                  "startXPosition": 25.0, "startYPosition": 0.0, "speed": 0,
                  "result": "Goal", "shooter": "101", "screeningPlayers": [],
                  "fromLateralPass": false, "shotDirection": null
                }
              ]
            }
        """.trimIndent()

        val playersJson = """
            [
              {"personId": 101, "firstName": "Anton", "lastName": "Björkman", "shirtNo": "2", "teamShortName": "FRI", "pts": 2},
              {"personId": 102, "firstName": "Andreas", "lastName": "Martinsen", "shirtNo": "27", "teamShortName": "STO", "pts": 0}
            ]
        """.trimIndent()

        val detail = EhlParser.parseMatchDetail(shotsJson, playersJson, null, baseGame)
        assertEquals(3, detail.playByPlay.size)

        val g1 = detail.playByPlay[0]
        assertEquals(ShotOutcome.GOAL, g1.shotOutcome)
        assertEquals("Top Right", g1.goalCageTarget?.zoneLabel)
        assertTrue(g1.goalCageTarget!!.isOnNet)
        assertEquals(108f, g1.shotSpeedKmh!!, 0.5f)
        assertTrue(g1.fromLateralPass)
        assertEquals(1, g1.screeningPlayerCount)

        // Off-target "Saved" shot outside [-1,1] MUST be reclassified to WIDE
        val wide = detail.playByPlay[1]
        assertEquals(ShotOutcome.WIDE, wide.shotOutcome)
        assertEquals("Wide Left", wide.goalCageTarget?.zoneLabel)
        assertFalse(wide.goalCageTarget!!.isOnNet)

        // Null shotDirection crease goal keeps goalCageTarget == null
        val g2 = detail.playByPlay[2]
        assertEquals(ShotOutcome.GOAL, g2.shotOutcome)
        assertNull(g2.goalCageTarget)
    }

    @Test
    fun findNihfGameId_matchesByTimestampVenueAndScore() {
        val gamesTable = """
            [{"stats": [
              {"DateTime": "2026-12-03T18:00:00+00:00", "Venue": "Varner Arena", "GameScore": {"homeScore": 3, "awayScore": 1}, "info": {"gameId": "8393682"}}
            ]}]
        """.trimIndent()
        assertEquals("8393682", EhlParser.findNihfGameId(gamesTable, baseGame))
    }
}
