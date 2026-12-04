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

        // Sorted chronologically: P3 18:59 -> OT 02:18 -> OT 02:27
        val penalty = parsed.events[0]
        assertEquals(PlayEventType.PENALTY, penalty.type)
        assertEquals("HOOK • 2 min", penalty.detailLabel)

        val shot = parsed.events[1]
        assertEquals(PlayEventType.SHOT, shot.type)
        assertTrue(shot.isHomeTeam)
        assertEquals(107f, shot.locationX)

        val goal = parsed.events[2]
        assertEquals(PlayEventType.GOAL, goal.type)
        assertFalse(goal.isHomeTeam)
        assertEquals("Lauri Pajuniemi", goal.playerName)
        assertEquals(listOf("Janne Kuokkanen", "Marek Langhamer"), goal.assists)
        assertEquals(57f, goal.locationX)
        assertEquals(-12f, goal.locationY)
        assertEquals("EQ", goal.detailLabel)
    }

    @Test
    fun parsePlayByPlay_placesTrailingPeriodEndMarkersInChronologicalOrder() {
        // Mirrors real SHL API output: gameplay events in reverse order, followed by period markers at the end.
        val realShlOrderJson = """
            [
              {"eventId": 134, "eventUuid": "gk-in", "type": "goalkeeper", "period": 3, "time": "18:29", "isEntering": true,
               "eventTeam": {"teamCode": "SKE", "place": "away"}, "player": {"firstName": "Linus", "familyName": "Söderström"}},
              {"eventId": 133, "eventUuid": "g-p3", "type": "goal", "period": 3, "time": "18:29", "goalStatus": "EQ",
               "eventTeam": {"teamCode": "HV71", "place": "home"}, "homeGoals": 2, "awayGoals": 2},
              {"eventId": 140, "eventUuid": "g-ot", "type": "goal", "period": 4, "time": "01:55", "goalStatus": "EQ",
               "eventTeam": {"teamCode": "SKE", "place": "away"}, "homeGoals": 2, "awayGoals": 3},
              {"eventId": 10, "eventUuid": "g-p1", "type": "goal", "period": 1, "time": "03:13", "goalStatus": "EQ",
               "eventTeam": {"teamCode": "SKE", "place": "away"}, "homeGoals": 0, "awayGoals": 1},
              {"type": "period", "period": 1, "started": true, "finished": true},
              {"type": "period", "period": 2, "started": true, "finished": true},
              {"type": "period", "period": 3, "started": true, "finished": true},
              {"type": "period", "period": 4, "started": true, "finished": true}
            ]
        """.trimIndent()

        val events = ShlParser.parsePlayByPlay(realShlOrderJson, homeTeamCode = "HV71").events
        assertEquals(8, events.size)

        // Exact chronological sequence:
        // P1 03:13 Goal -> End of Period 1 -> End of Period 2 -> P3 18:29 Goal -> P3 18:29 GK in -> End of Period 3 -> OT 01:55 Goal -> End of Overtime
        assertEquals("g-p1", events[0].id)
        assertEquals(PlayEventType.PERIOD, events[1].type)
        assertEquals("End of Period 1", events[1].detailLabel)
        assertEquals(PlayEventType.PERIOD, events[2].type)
        assertEquals("End of Period 2", events[2].detailLabel)
        assertEquals("g-p3", events[3].id)
        assertEquals("gk-in", events[4].id)
        assertEquals("Goalkeeper in", events[4].detailLabel)
        assertEquals(PlayEventType.PERIOD, events[5].type)
        assertEquals("End of Period 3", events[5].detailLabel)
        assertEquals("g-ot", events[6].id)
        assertEquals(PlayEventType.PERIOD, events[7].type)
        assertEquals("End of Overtime", events[7].detailLabel)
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

    @Test
    fun parsePlayByPlay_mapsGoalSectionOutcomesOnIcePopNepAndShootoutAttempts() {
        val enrichedJson = """
            [
              {
                "eventId": 10,
                "eventUuid": "shot-blocked",
                "type": "shot",
                "period": 1,
                "time": "05:10",
                "eventTeam": {"teamCode": "HV71", "place": "home"},
                "player": {"playerId": "4800", "firstName": "Hugo", "familyName": "Fransson", "jerseyToday": "44"},
                "locationX": 140,
                "locationY": -30,
                "goalSection": -3
              },
              {
                "eventId": 11,
                "eventUuid": "shot-post",
                "type": "shot",
                "period": 1,
                "time": "06:20",
                "eventTeam": {"teamCode": "HV71", "place": "home"},
                "locationX": 70,
                "locationY": 10,
                "goalSection": -1
              },
              {
                "eventId": 12,
                "eventUuid": "shot-wide",
                "type": "shot",
                "period": 1,
                "time": "07:30",
                "eventTeam": {"teamCode": "HV71", "place": "home"},
                "locationX": 85,
                "locationY": 22,
                "goalSection": 0
              },
              {
                "eventId": 13,
                "eventUuid": "shot-saved",
                "type": "shot",
                "period": 1,
                "time": "08:40",
                "eventTeam": {"teamCode": "HV71", "place": "home"},
                "locationX": 60,
                "locationY": -8,
                "goalSection": 8
              },
              {
                "eventId": 14,
                "eventUuid": "goal-pop-nep",
                "type": "goal",
                "period": 2,
                "time": "11:05",
                "eventTeam": {"teamCode": "HV71", "place": "home"},
                "player": {"playerId": "1001", "firstName": "André", "familyName": "Petersson", "jerseyToday": "20"},
                "locationX": 45,
                "locationY": 5,
                "goalSection": 3,
                "goalStatus": "EQ",
                "homeGoals": 1,
                "awayGoals": 0,
                "pop": [
                  {"playerId": "1001", "firstName": "André", "familyName": "Petersson", "jerseyToday": "20"},
                  {"playerId": "1002", "firstName": "Henrik", "familyName": "Borgström", "jerseyToday": "9"}
                ],
                "nep": [
                  {"playerId": "2001", "firstName": "Fredrik", "familyName": "Händemark", "jerseyToday": "63"}
                ]
              },
              {
                "eventId": 15,
                "eventUuid": "so-goal",
                "type": "shootout-penalty-shot",
                "period": 5,
                "time": "00:00",
                "eventTeam": {"teamCode": "MIF", "place": "away"},
                "player": {"playerId": "6119", "firstName": "Lauri", "familyName": "Pajuniemi", "jerseyToday": "48"},
                "isGoal": true,
                "goalSection": 2
              },
              {
                "eventId": 16,
                "eventUuid": "so-miss",
                "type": "shootout-penalty-shot",
                "period": 5,
                "time": "00:00",
                "eventTeam": {"teamCode": "HV71", "place": "home"},
                "player": {"playerId": "1001", "firstName": "André", "familyName": "Petersson", "jerseyToday": "20"},
                "isGoal": false,
                "goalSection": -1
              }
            ]
        """.trimIndent()

        val events = ShlParser.parsePlayByPlay(enrichedJson, homeTeamCode = "HV71").events
        assertEquals(7, events.size)

        assertEquals(com.puckwidget.app.domain.model.ShotOutcome.BLOCKED, events[0].shotOutcome)
        assertEquals(com.puckwidget.app.domain.model.ShotOutcome.POST, events[1].shotOutcome)
        assertEquals(com.puckwidget.app.domain.model.ShotOutcome.WIDE, events[2].shotOutcome)
        assertEquals(com.puckwidget.app.domain.model.ShotOutcome.SAVED, events[3].shotOutcome)
        // Must NOT fabricate a GoalCageTarget from SHL goalSection (StatNet gs=8 collapse)
        assertEquals(null, events[3].goalCageTarget)

        val goal = events[4]
        assertEquals(com.puckwidget.app.domain.model.ShotOutcome.GOAL, goal.shotOutcome)
        assertEquals(null, goal.goalCageTarget)
        assertEquals(2, goal.plusPlayersOnIce.size)
        assertEquals("André Petersson", goal.plusPlayersOnIce[0].fullName)
        assertEquals(1, goal.minusPlayersOnIce.size)
        assertEquals("Fredrik Händemark", goal.minusPlayersOnIce[0].fullName)

        val soGoal = events[5]
        assertEquals(PlayEventType.GOAL, soGoal.type)
        assertTrue(soGoal.isPenaltyShot)
        assertEquals(com.puckwidget.app.domain.model.ShotOutcome.GOAL, soGoal.shotOutcome)

        val soMiss = events[6]
        assertEquals(PlayEventType.SHOT, soMiss.type)
        assertTrue(soMiss.isPenaltyShot)
        assertEquals(com.puckwidget.app.domain.model.ShotOutcome.POST, soMiss.shotOutcome)
    }
}

