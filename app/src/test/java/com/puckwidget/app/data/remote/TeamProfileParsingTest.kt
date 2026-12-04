package com.puckwidget.app.data.remote

import com.puckwidget.app.data.remote.liiga.LiigaTeamProfileParser
import com.puckwidget.app.data.remote.nhl.NhlTeamProfileParser
import com.puckwidget.app.data.remote.shl.SportalityTeamProfileParser
import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.HockeyGame
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.PlayerPositionGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamProfileParsingTest {

    private fun sampleGame(league: LeagueId, home: String, away: String) = HockeyGame(
        id = "g1",
        leagueId = league,
        roundNumber = 1,
        startTimeEpochMs = 1_796_000_000_000L,
        status = GameStatus.FINAL,
        homeTeamCode = home,
        homeTeamName = home,
        homeTeamLogoUrl = null,
        homeScore = 3,
        awayTeamCode = away,
        awayTeamName = away,
        awayTeamLogoUrl = null,
        awayScore = 2,
        period = 3,
        periodClock = "20:00",
        venueName = null,
        overtime = false,
        shootout = false
    )

    @Test
    fun shlSportality_parsesSkatersGoaliesSpecialTeamsAndOfficialBoxscoreLines() {
        val playersJson = """
            [{
              "stats": [
                {
                  "GP": 21, "TP": 26, "G": 9, "A": 17, "PIM": 22, "GWG": 1, "PPG": 7,
                  "SOG": 55, "Hits": 19, "BkS": 6, "PlusMinus": -3, "TOI_GP": "18:45", "TPPG": "1.24",
                  "info": {
                    "uuid": "p-oscar", "fullName": "Oscar Lindberg", "birthDate": "1991-10-29",
                    "nationality": "SE", "number": 24, "position": "CE", "shoots": "L",
                    "weight": {"value": 88}, "height": {"value": 183},
                    "team": {"code": "SKE"}, "teamCode": "SAIK"
                  }
                },
                {
                  "GP": 18, "TP": 12, "G": 5, "A": 7, "SOG": 30, "PlusMinus": 4, "TOI_GP": "16:10",
                  "info": {
                    "uuid": "p-other", "fullName": "Other Player", "position": "LW",
                    "team": {"code": "HV71"}, "teamCode": "HV71"
                  }
                }
              ]
            }]
        """.trimIndent()

        val gkJson = """
            [{
              "stats": [
                {
                  "GP": 20, "GPI": 14, "SVS": 349, "SVSPerc": "93.82", "GA": 23, "GAA": "1.62",
                  "W": 8, "L": 6, "SO": 3, "MIP": "849:33",
                  "info": {
                    "uuid": "g-linus", "fullName": "Linus Söderström", "number": 32,
                    "position": "GK", "nationality": "SE", "team": {"code": "SKE"}, "teamCode": "SAIK"
                  }
                }
              ]
            }]
        """.trimIndent()

        val ppJson = """
            [{
              "stats": [
                {
                  "PPG": 22, "PPOpp": 74, "PPPerc": "29.73", "STPerc": "112.54",
                  "info": {"teamCode": "SAIK", "teamNames": {"code": "SKE"}}
                },
                {
                  "PPG": 10, "PPOpp": 60, "PPPerc": "16.67", "STPerc": "95.00",
                  "info": {"teamCode": "HV71", "teamNames": {"code": "HV71"}}
                }
              ]
            }]
        """.trimIndent()

        val boxscoreJson = """
            {
              "players": {
                "homeTeamValue": {
                  "101": {"fullName": "Oscar Lindberg"},
                  "102": {"fullName": "Jonathan Pudas"}
                }
              },
              "stats": {
                "homeTeamValue": [
                  {"NR": 24, "POS": "CE", "LINE": 1, "G": 1, "A": 2, "SOG": 4, "+/-": 2, "TOI": "19:10", "Hits": 1, "info": {"period": 0, "playerId": 101}},
                  {"NR": 64, "POS": "RD", "LINE": 1, "G": 0, "A": 1, "SOG": 3, "+/-": 1, "TOI": "23:45", "Hits": 2, "info": {"period": 0, "playerId": 102}}
                ]
              },
              "goalkeepers": {
                "homeTeamValue": {"201": {"fullName": "Linus Söderström"}}
              },
              "gkStats": {
                "homeTeamValue": [{"SOGA": 28, "info": {"period": 0, "playerId": 201}}]
              }
            }
        """.trimIndent()

        val payload = SportalityTeamProfileParser.parseTeamProfile(
            teamCode = "SKE",
            playersSummaryJson = playersJson,
            goalkeepersSummaryJson = gkJson,
            teamsPowerplayJson = ppJson,
            latestBoxscoreJson = boxscoreJson,
            latestGame = sampleGame(LeagueId.SHL, home = "SKE", away = "HV71")
        )

        // Matches SKE via info.team.code (not filtered out by SAIK mismatch) and excludes HV71
        assertEquals(3, payload.players.size)
        val oscar = payload.players.first { it.fullName == "Oscar Lindberg" }
        assertEquals("C", oscar.positionCode)
        assertEquals(26, oscar.points)
        assertEquals(183, oscar.heightCm)
        assertEquals(1, oscar.latestGame?.lineNumber)

        val statsByKey = payload.teamStats.associateBy { it.key }
        assertEquals("29.7%", statsByKey["PP_PCT"]!!.value)
        assertEquals(1, statsByKey["PP_PCT"]!!.leagueRank)
        // Derived PK% = 112.54 - 29.73 = 82.81%
        assertEquals("82.8%", statsByKey["PK_PCT"]!!.value)

        val lineup = payload.lineup
        assertNotNull(lineup)
        assertTrue(lineup!!.isOfficialLines)
        assertEquals(1, lineup.forwardLines.size)
        assertEquals("Oscar Lindberg", lineup.forwardLines[0].slots[0].player.fullName)
        assertEquals(1, lineup.defensePairs.size)
        assertEquals("Jonathan Pudas", lineup.defensePairs[0].slots[0].player.fullName)
        assertEquals(1, lineup.goalies.size)
    }

    @Test
    fun nhl_mergesRosterBioClubStatsAndToiBoxscoreLineup() {
        val rosterJson = """
            {
              "forwards": [
                {"id": 8478402, "headshot": "https://assets.nhle.com/mugs/nhl/20262027/EDM/8478402.png", "firstName": {"default": "Connor"}, "lastName": {"default": "McDavid"}, "sweaterNumber": 97, "positionCode": "C", "shootsCatches": "L", "heightInCentimeters": 185, "weightInKilograms": 88, "birthDate": "1997-01-13", "birthCountry": "CAN"}
              ],
              "defensemen": [
                {"id": 8475218, "firstName": {"default": "Mattias"}, "lastName": {"default": "Ekholm"}, "sweaterNumber": 14, "positionCode": "D", "shootsCatches": "L", "heightInCentimeters": 193, "weightInKilograms": 98, "birthCountry": "SWE"}
              ],
              "goalies": [
                {"id": 8475883, "firstName": {"default": "Frederik"}, "lastName": {"default": "Andersen"}, "sweaterNumber": 30, "positionCode": "G", "shootsCatches": "L"}
              ]
            }
        """.trimIndent()

        val clubStatsJson = """
            {
              "skaters": [
                {"playerId": 8478402, "firstName": {"default": "Connor"}, "lastName": {"default": "McDavid"}, "positionCode": "C", "gamesPlayed": 30, "goals": 18, "assists": 34, "points": 52, "plusMinus": 15, "shots": 110, "shootingPctg": 0.1636, "avgTimeOnIcePerGame": 1345.0, "powerPlayGoals": 6},
                {"playerId": 8475218, "firstName": {"default": "Mattias"}, "lastName": {"default": "Ekholm"}, "positionCode": "D", "gamesPlayed": 29, "goals": 3, "assists": 11, "points": 14, "plusMinus": 24, "shots": 50, "avgTimeOnIcePerGame": 1290.0}
              ],
              "goalies": [
                {"playerId": 8475883, "firstName": {"default": "Frederik"}, "lastName": {"default": "Andersen"}, "gamesPlayed": 18, "gamesStarted": 18, "wins": 12, "losses": 5, "savePercentage": 0.918, "goalsAgainstAverage": 2.34, "saves": 480, "shotsAgainst": 523, "shutouts": 2}
              ]
            }
        """.trimIndent()

        val boxscoreJson = """
            {
              "playerByGameStats": {
                "homeTeam": {
                  "forwards": [{"playerId": 8478402, "sweaterNumber": 97, "name": {"default": "C. McDavid"}, "position": "C", "goals": 2, "assists": 1, "sog": 5, "toi": "22:30"}],
                  "defense": [{"playerId": 8475218, "sweaterNumber": 14, "name": {"default": "M. Ekholm"}, "position": "D", "goals": 0, "assists": 1, "sog": 2, "toi": "21:15"}],
                  "goalies": [{"playerId": 8475883, "sweaterNumber": 30, "name": {"default": "F. Andersen"}, "starter": true, "toi": "60:00"}]
                }
              }
            }
        """.trimIndent()

        val payload = NhlTeamProfileParser.parseTeamProfile(
            teamCode = "EDM",
            rosterJson = rosterJson,
            clubStatsJson = clubStatsJson,
            latestBoxscoreJson = boxscoreJson,
            latestGame = sampleGame(LeagueId.NHL, home = "EDM", away = "TOR")
        )

        assertEquals(3, payload.players.size)
        val mcdavid = payload.players.first { it.id == "8478402" }
        assertEquals("97", mcdavid.jerseyNumber)
        assertEquals(52, mcdavid.points)
        assertEquals("22:25", mcdavid.avgToi)
        assertEquals(185, mcdavid.heightCm)
        assertNotNull(mcdavid.headshotUrl)

        assertNotNull(payload.lineup)
        assertFalse(payload.lineup!!.isOfficialLines)
        assertTrue(payload.lineup!!.sourceLabel.contains("by TOI"))
        assertEquals(1, payload.lineup!!.forwardLines.size)
        assertEquals(1, payload.lineup!!.defensePairs.size)
        assertEquals(1, payload.lineup!!.goalies.size)
    }

    @Test
    fun liiga_parsesSummedStatsAndOfficialGameLineupWithCaptainAndBio() {
        val playersJson = """
            [
              {
                "playerId": 1001, "teamShortName": "TAP", "role": "H", "firstName": "Otto", "lastName": "Rauhala",
                "nationality": "FIN", "pictureUrl": "https://example.com/1001.png", "injured": false, "jersey": 42,
                "goalkeeper": false, "games": 20, "goals": 8, "assists": 10, "points": 18, "plusMinus": 7,
                "shots": 48, "expectedGoals": 6.2, "timeOnIceAvg": 1020.0
              },
              {
                "playerId": 9999, "teamShortName": "IFK", "role": "H", "firstName": "Other", "lastName": "Club",
                "goalkeeper": false, "games": 10, "goals": 1, "assists": 1, "points": 2
              }
            ]
        """.trimIndent()

        val gameDetailJson = """
            {
              "homeTeamPlayers": [
                {
                  "id": 1001, "firstName": "Otto", "lastName": "Rauhala", "line": 1, "role": "CENTER",
                  "handedness": "LEFT", "height": 188, "weight": 92, "dateOfBirth": "1995-04-12",
                  "nationality": "FIN", "captain": true, "alternateCaptain": false
                },
                {
                  "id": 1002, "firstName": "Juha", "lastName": "Metsola", "line": 0, "role": "STARTING_GOALIE",
                  "handedness": "LEFT", "height": 177, "weight": 69, "jersey": 77
                }
              ]
            }
        """.trimIndent()

        val payload = LiigaTeamProfileParser.parseTeamProfile(
            teamCode = "TAP",
            playersStatsJson = playersJson,
            latestGameDetailJson = gameDetailJson,
            latestGame = sampleGame(LeagueId.LIIGA, home = "TAP", away = "IFK")
        )

        assertEquals(2, payload.players.size)
        val rauhala = payload.players.first { it.id == "1001" }
        assertEquals("C", rauhala.captainRole)
        assertEquals("C", rauhala.positionCode)
        assertEquals(18, rauhala.points)
        assertEquals("17:00", rauhala.avgToi)
        assertEquals(188, rauhala.heightCm)

        val lineup = payload.lineup!!
        assertTrue(lineup.isOfficialLines)
        assertEquals("Line 1", lineup.forwardLines[0].unitLabel)
        assertEquals("Otto Rauhala", lineup.forwardLines[0].slots[0].player.fullName)
        assertEquals("Juha Metsola", lineup.goalies[0].fullName)
        assertEquals(PlayerPositionGroup.GOALIE, lineup.goalies[0].positionGroup)
    }

    @Test
    fun ehlSportality_parsesWisehockeySpeedShotDistanceAndDirectPkPct() {
        val ehlPlayers = """
            [{
              "stats": [
                {
                  "GP": 19, "G": 11, "TopSpeed": "34.6", "Distance": "81.6", "FastestShot": "131.6",
                  "TOI_GP": "18:15", "FOW_Perc": 54.2, "PlusMinus": 5,
                  "info": {"uuid": "ehl-1", "fullName": "Alexander Bjurström", "team": {"code": "NID"}}
                }
              ]
            }]
        """.trimIndent()
        val ehlPp = """
            [{
              "stats": [
                {"PPG": 20, "PP": 58, "PKGA": 17, "PK": 58, "PPPerc": "34.48", "PKPerc": "70.69", "info": {"teamCode": "NID"}}
              ]
            }]
        """.trimIndent()

        val payload = SportalityTeamProfileParser.parseTeamProfile(
            teamCode = "NID",
            playersSummaryJson = ehlPlayers,
            goalkeepersSummaryJson = null,
            teamsPowerplayJson = ehlPp,
            isEhl = true
        )

        assertEquals(1, payload.players.size)
        val p = payload.players[0]
        assertEquals(34.6f, p.topSpeedKmh!!, 0.01f)
        assertEquals(131.6f, p.fastestShotKmh!!, 0.01f)
        assertEquals(81.6f, p.skatedDistanceKm!!, 0.01f)

        val stats = payload.teamStats.associateBy { it.key }
        assertEquals("34.5%", stats["PP_PCT"]!!.value)
        assertEquals("70.7%", stats["PK_PCT"]!!.value)
    }
}
