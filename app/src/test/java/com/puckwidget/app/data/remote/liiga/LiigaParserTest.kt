package com.puckwidget.app.data.remote.liiga

import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.ShotOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiigaParserTest {

    private val baseGame = HockeyGame(
        id = "2701497",
        leagueId = LeagueId.LIIGA,
        roundNumber = null,
        startTimeEpochMs = 0L,
        status = GameStatus.FINAL,
        homeTeamCode = "ILV",
        homeTeamName = "Ilves",
        homeTeamLogoUrl = null,
        homeScore = 3,
        awayTeamCode = "KÄR",
        awayTeamName = "Kärpät",
        awayTeamLogoUrl = null,
        awayScore = 2,
        period = null,
        periodClock = null,
        venueName = "Nokia Arena",
        overtime = false,
        shootout = false
    )

    @Test
    fun parseGameDetail_deduplicatesDoubleRowsClamps1025AndRotatesPeriod2() {
        val detailJson = """
            {
              "game": {
                "id": 2701497,
                "homeTeam": {"teamId": "111:ilves", "teamName": "Ilves", "goals": 3},
                "awayTeam": {"teamId": "222:karpat", "teamName": "Kärpät", "goals": 2}
              },
              "homeTeamPlayers": [
                {"id": 1001, "teamId": "111:ilves", "firstName": "Eemeli", "lastName": "Suomi", "jersey": 10, "role": "LEFT_WING"}
              ],
              "awayTeamPlayers": [
                {"id": 2001, "teamId": "222:karpat", "firstName": "Niklas", "lastName": "Westerholm", "jersey": 53, "role": "GOALIE"}
              ]
            }
        """.trimIndent()

        // Mirrors game 2701497 bug: one unenriched duplicate row (xg: null, empty positions) + one enriched row
        val shotmapJson = """
            [
              {
                "type": "EvenStrengthShot", "shootingTeamId": 111, "leftTeam": 222, "rightTeam": 111,
                "gameTime": 1400, "period": 2, "shotX": 140, "shotY": 250,
                "shooterId": 1001, "eventType": "GOAL", "xg": null, "playerStartPositions": []
              },
              {
                "type": "EvenStrengthShot", "shootingTeamId": 111, "leftTeam": 222, "rightTeam": 111,
                "gameTime": 1400, "period": 2, "shotX": 140, "shotY": 250,
                "shooterId": 1001, "eventType": "GOAL", "xg": 0.24,
                "playerStartPositions": [
                  {"playerId": 1001, "x": 140, "y": 250},
                  {"playerId": 2001, "x": 1025, "y": 257}
                ]
              }
            ]
        """.trimIndent()

        val detail = LiigaParser.parseGameDetail(detailJson, shotmapJson, null, baseGame)
        assertEquals(1, detail.playByPlay.size)
        val goal = detail.playByPlay[0]
        assertEquals(ShotOutcome.GOAL, goal.shotOutcome)
        assertEquals(0.24f, goal.expectedGoal!!, 0.001f)
        assertEquals("Eemeli Suomi", goal.playerName)
        assertEquals(2, goal.shotPlayerPositions.size)
        // Because homeTeam (111) was rightTeam in P2, shot at x=140 rotates 180 deg to (1024-140)/1024 ≈ 0.863 (right net!)
        assertTrue("Expected rotated home shot near right net, got ${goal.normalizedXFrac}", goal.normalizedXFrac!! > 0.80f)
        // Goalie at x=1025 clamped to 1024 then rotated -> x=0 -> clamped to 0.01
        val goalie = goal.shotPlayerPositions.first { it.isGoalie }
        assertTrue(goalie.xFraction in 0.01f..0.05f)
    }
}
