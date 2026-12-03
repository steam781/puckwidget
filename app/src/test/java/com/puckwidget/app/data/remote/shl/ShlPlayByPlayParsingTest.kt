package com.puckwidget.app.data.remote.shl

import com.puckwidget.app.domain.model.PlayEventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShlPlayByPlayParsingTest {

    private val pbpFixture = """
        [
          {
            "eventId": 115,
            "eventUuid": "goal-1",
            "type": "goal",
            "period": 4,
            "time": "02:27",
            "attendance": 6800,
            "eventTeam": {"teamId": "MIF", "place": "away", "teamCode": "MIF"},
            "player": {"playerId": "6119", "firstName": "Lauri", "familyName": "Pajuniemi", "jerseyToday": "48"},
            "assists": {
              "first": {"firstName": "Janne", "familyName": "Kuokkanen"},
              "second": {"firstName": "Marek", "familyName": "Langhamer"}
            },
            "locationX": 57,
            "locationY": -12,
            "homeGoals": 4,
            "awayGoals": 5,
            "goalStatus": "EQ",
            "isEmptyNetGoal": false,
            "isPenaltyShot": false
          },
          {
            "eventId": 113,
            "eventUuid": "shot-1",
            "type": "shot",
            "period": 4,
            "time": "02:18",
            "eventTeam": {"teamId": "HV71", "place": "home", "teamCode": "HV71"},
            "player": {"playerId": "4800", "firstName": "Hugo", "familyName": "Fransson", "jerseyToday": "44"},
            "locationX": 107,
            "locationY": -57
          },
          {
            "eventId": 108,
            "eventUuid": "pen-1",
            "type": "penalty",
            "period": 3,
            "time": "18:59",
            "eventTeam": {"teamId": "HV71", "place": "home", "teamCode": "HV71"},
            "player": {"firstName": "Lukas", "familyName": "Rousek", "jerseyToday": "70"},
            "offence": "HOOK",
            "variant": {"shortName": "Minor", "description": "2 min"}
          }
        ]
    """.trimIndent()

    private val teamStatsFixture = """
        {
          "home": {
            "teamCode": "HV71",
            "statistics": [{
              "period": 0,
              "parsedTotalStatistics": [
                {"key": "G", "value": 4}, {"key": "SOG", "value": 28}, {"key": "FOW", "value": 24},
                {"key": "PPG", "value": 0}, {"key": "NumPP", "value": 1}, {"key": "PP_perc", "value": 0},
                {"key": "Hits", "value": 15}, {"key": "BkS", "value": 6}, {"key": "Saves", "value": 31}, {"key": "PIM", "value": 8}
              ]
            }]
          },
          "away": {
            "teamCode": "MIF",
            "statistics": [{
              "period": 0,
              "parsedTotalStatistics": [
                {"key": "G", "value": 5}, {"key": "SOG", "value": 36}, {"key": "FOW", "value": 30},
                {"key": "PPG", "value": 2}, {"key": "NumPP", "value": 2}, {"key": "PP_perc", "value": "100.0"},
                {"key": "Hits", "value": 12}, {"key": "BkS", "value": 9}, {"key": "Saves", "value": 24}, {"key": "PIM", "value": 6}
              ]
            }]
          }
        }
    """.trimIndent()

    private val boxscoreFixture = """
        {
          "gkStats": {
            "homeTeamValue": [
              {"GA": 5, "SOGA": 36, "SVS": 31, "SVS%": "0.8611111111", "info": {"period": 0, "playerId": 2694, "teamId": "HV71", "team": "home"}},
              {"GA": 0, "SOGA": 0, "SVS": 0, "SVS%": 0, "info": {"period": 0, "playerId": 6266, "teamId": "HV71", "team": "home"}}
            ],
            "awayTeamValue": [
              {"GA": 4, "SOGA": 28, "SVS": 24, "SVS%": "0.8571428571", "info": {"period": 0, "playerId": 6108, "teamId": "MIF", "team": "away"}}
            ]
          },
          "goalkeepers": {
            "homeTeamValue": {"2694": {"fullName": "Felix Sandström"}, "6266": {"fullName": "Herman Liv"}},
            "awayTeamValue": {"6108": {"fullName": "Marek Langhamer"}}
          }
        }
    """.trimIndent()

    @Test
    fun parsePlayByPlay_parsesGoalsShotsPenaltiesCoordinatesAndAttendance() {
        val parsed = ShlParser.parsePlayByPlay(pbpFixture, homeTeamCode = "HV71")
        assertEquals(6800, parsed.attendance)
        assertEquals(3, parsed.events.size)

        val goal = parsed.events[0]
        assertEquals(PlayEventType.GOAL, goal.type)
        assertFalse(goal.isHomeTeam)
        assertEquals("Lauri Pajuniemi", goal.playerName)
        assertEquals(listOf("Janne Kuokkanen", "Marek Langhamer"), goal.assists)
        assertEquals(57f, goal.locationX)
        assertEquals(-12f, goal.locationY)
        assertEquals("EQ", goal.detailLabel)

        val shot = parsed.events[1]
        assertEquals(PlayEventType.SHOT, shot.type)
        assertTrue(shot.isHomeTeam)
        assertEquals(107f, shot.locationX)

        val penalty = parsed.events[2]
        assertEquals(PlayEventType.PENALTY, penalty.type)
        assertEquals("HOOK • 2 min", penalty.detailLabel)
    }

    @Test
    fun parseExtendedTeamStats_extractsSogFowPpHitsBlocksAndPim() {
        val stats = ShlParser.parseExtendedTeamStats(teamStatsFixture)
        val byKey = stats.associateBy { it.key }

        assertEquals("28", byKey["SOG"]!!.homeValue)
        assertEquals("36", byKey["SOG"]!!.awayValue)
        assertEquals("0/1", byKey["PP"]!!.homeValue)
        assertEquals("2/2", byKey["PP"]!!.awayValue)
        assertEquals("15", byKey["Hits"]!!.homeValue)
        assertEquals("9", byKey["BkS"]!!.awayValue)
        assertTrue(byKey["FOW"]!!.homeValue.contains("24"))
    }

    @Test
    fun parseGoalieStats_skipsUnusedBackupAndNormalizesSavePercentage() {
        val goalies = ShlParser.parseGoalieStats(boxscoreFixture, homeCode = "HV71", awayCode = "MIF")
        assertEquals(2, goalies.size)
        assertEquals("Felix Sandström", goalies[0].playerName)
        assertEquals(31, goalies[0].saves)
        assertEquals(0.8611f, goalies[0].savePercentage, 0.001f)
        assertEquals("Marek Langhamer", goalies[1].playerName)
        assertEquals(24, goalies[1].saves)
    }
}
