package com.puckwidget.app.data.remote.shl

import com.puckwidget.app.domain.model.GameStatus
import com.puckwidget.app.domain.model.LeagueId
import com.puckwidget.app.domain.model.StandingZone
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShlJsonParsingTest {

    private val seasonFilterFixture = """
        {
          "series": [{"uuid": "qQ9-bb0bzEWUk", "code": "SHL", "names": [{"language": "sv", "translation": "SHL"}]}],
          "season": [
            {"uuid": "ndcf81nlb3", "code": "2026", "names": [{"language": "sv", "translation": "2026/2027"}]},
            {"uuid": "xs4m9qupsi", "code": "2025", "names": [{"language": "sv", "translation": "2025/2026"}]}
          ],
          "gameType": [{"uuid": "qQ9-af37Ti40B", "code": "regular"}],
          "defaultSsgtFilter": {"season": "ndcf81nlb3", "series": "qQ9-bb0bzEWUk", "gameType": "qQ9-af37Ti40B"},
          "ssgtUuid": "qa98unlbd6"
        }
    """.trimIndent()

    private val scheduleFixture = """
        {
          "gameInfo": [
            {
              "uuid": "yfdggwdkd6",
              "rawStartDateTime": "2026-09-19T13:15:00.000Z",
              "startDateTime": "2026-09-19 15:15:00",
              "state": "post-game",
              "overtime": true,
              "shootout": false,
              "homeTeamInfo": {
                "uuid": "3db0-3db09jXTE",
                "code": "HV71",
                "names": {"code": "HV71", "short": "HV71", "long": "HV71"},
                "score": 4,
                "icon": "https://sportality.cdn.s8y.se/team-logos/hv711_hv71.svg"
              },
              "awayTeamInfo": {
                "uuid": "8e6f-8e6fUXJvi",
                "code": "MIF",
                "names": {"code": "MIF", "short": "Malmö", "long": "Malmö Redhawks"},
                "score": 5,
                "icon": "https://sportality.cdn.s8y.se/team-logos/mif1_mif.svg"
              },
              "venueInfo": {"uuid": "qQ9-d64cI7adL", "name": "Husqvarna Garden"},
              "roundNumber": 1
            },
            {
              "uuid": "zyfculzbn9",
              "rawStartDateTime": "2026-12-03T18:00:00.000Z",
              "startDateTime": "2026-12-03 19:00:00",
              "state": "pre-game",
              "overtime": false,
              "shootout": false,
              "homeTeamInfo": {
                "uuid": "ee93-ee93uy4oW",
                "code": "RBK",
                "names": {"code": "RBK", "short": "Rögle", "long": "Rögle BK"},
                "score": "N/A",
                "icon": "https://sportality.cdn.s8y.se/team-logos/rbk1_rbk.svg"
              },
              "awayTeamInfo": {
                "uuid": "fe02-fe02mf1FN",
                "code": "VLH",
                "names": {"code": "VLH", "short": "Växjö", "long": "Växjö Lakers"},
                "score": "N/A",
                "icon": "https://sportality.cdn.s8y.se/team-logos/vlh1_vlh.svg"
              },
              "venueInfo": {"uuid": "qQ9-ccfcY1w4Q", "name": "Catena Arena"},
              "roundNumber": 21
            }
          ],
          "ssgtUuid": "qa98unlbd6"
        }
    """.trimIndent()

    private val standingsFixture = """
        [
          {
            "stats": [
              {
                "Rank": 1, "GP": 20, "W": 15, "OTW": 3, "L": 1, "OTL": 1,
                "G": 78, "GA": 31, "Diff": 47, "Points": 52,
                "info": {
                  "uuid": "752c-752c12zB7Z", "code": "FBK", "siteDisplayName": "Färjestad BK",
                  "logo": "https://sportality.cdn.s8y.se/team-logos/fbk1_fbk.svg",
                  "teamNames": {"code": "FBK", "short": "Färjestad", "long": "Färjestad BK"}
                }
              },
              {
                "Rank": 8, "GP": 21, "W": 9, "OTW": 2, "L": 8, "OTL": 2,
                "G": 55, "GA": 54, "Diff": 1, "Points": 33,
                "info": {
                  "uuid": "ee93-ee93uy4oW", "code": "RBK", "siteDisplayName": "Rögle BK",
                  "logo": "https://sportality.cdn.s8y.se/team-logos/rbk1_rbk.svg",
                  "teamNames": {"code": "RBK", "short": "Rögle", "long": "Rögle BK"}
                }
              },
              {
                "Rank": 14, "GP": 22, "W": 4, "OTW": 1, "L": 15, "OTL": 2,
                "G": 41, "GA": 77, "Diff": -36, "Points": 16,
                "info": {
                  "uuid": "3db0-3db09jXTE", "code": "HV71", "siteDisplayName": "HV71",
                  "logo": "https://sportality.cdn.s8y.se/team-logos/hv711_hv71.svg",
                  "teamNames": {"code": "HV71", "short": "HV71", "long": "HV71"}
                }
              }
            ]
          }
        ]
    """.trimIndent()

    private val gameOverviewFixture = """
        {
          "gameUuid": "zyfculzbn9",
          "homeGoals": 2,
          "awayGoals": 1,
          "state": "InProgress",
          "time": {"period": 2, "periodTime": "14:22"}
        }
    """.trimIndent()

    private val gameInfoFixture = """
        {
          "teamHead2Head": [
            {
              "homeTeam": {"sideTranslateKey": "G", "left": {"type": "G", "value": 4}, "right": {"type": "SOG", "value": 28}, "center": {"type": "SEff", "value": "14.29"}},
              "awayTeam": {"sideTranslateKey": "G", "left": {"type": "G", "value": 5}, "right": {"type": "SOG", "value": 36}, "center": {"type": "SEff", "value": "13.89"}}
            },
            {
              "homeTeam": {"sideTranslateKey": "PPG", "left": {"type": "PPG", "value": 0}, "right": {"type": "PPOpp", "value": 1}, "center": {"type": "PPPerc", "value": 0}},
              "awayTeam": {"sideTranslateKey": "PPG", "left": {"type": "PPG", "value": 2}, "right": {"type": "PPOpp", "value": 2}, "center": {"type": "PPPerc", "value": "100.00"}}
            },
            {
              "homeTeam": {"sideTranslateKey": "PIM", "left": {"type": "PIM", "value": 8}, "right": {"type": "PIM", "value": 8}, "center": {"type": "PIM", "value": 8}},
              "awayTeam": {"sideTranslateKey": "PIM", "left": {"type": "PIM", "value": 6}, "right": {"type": "PIM", "value": 6}, "center": {"type": "PIM", "value": 6}}
            }
          ],
          "teamPeriod": {
            "caption": "G",
            "overtime": true,
            "shootout": false,
            "stats": [
              {"periodName": 1, "homeTeamValue": 2, "awayTeamValue": 0},
              {"periodName": 2, "homeTeamValue": 1, "awayTeamValue": 3},
              {"periodName": 3, "homeTeamValue": 1, "awayTeamValue": 1},
              {"periodName": 4, "homeTeamValue": 0, "awayTeamValue": 1}
            ]
          },
          "bestScorers": [
            {"uuid": "qcw-3QbWrnwAD", "fullName": "Janne Kuokkanen", "teamCode": "MIF", "totalPoints": 3}
          ]
        }
    """.trimIndent()

    @Test
    fun parseSeasonFilter_extractsActiveSsgtAndSeasonLabel() {
        val filter = ShlParser.parseSeasonFilter(seasonFilterFixture)
        assertEquals("qa98unlbd6", filter.ssgtUuid)
        assertEquals("ndcf81nlb3", filter.defaultSsgtFilter.season)
        assertEquals("2026/2027", ShlParser.extractSeasonLabel(filter))
    }

    @Test
    fun parseSchedule_handlesIntegerScoresAndNaPreGameScores() {
        val games = ShlParser.parseSchedule(scheduleFixture)
        assertEquals(2, games.size)

        val finished = games[0]
        assertEquals("yfdggwdkd6", finished.id)
        assertEquals(GameStatus.FINAL_OT, finished.status)
        assertEquals(4, finished.homeScore)
        assertEquals(5, finished.awayScore)
        assertEquals("HV71", finished.homeTeamCode)
        assertEquals("MIF", finished.awayTeamCode)
        assertEquals("Husqvarna Garden", finished.venueName)

        val upcoming = games[1]
        assertEquals("zyfculzbn9", upcoming.id)
        assertEquals(GameStatus.SCHEDULED, upcoming.status)
        assertNull(upcoming.homeScore)
        assertNull(upcoming.awayScore)
        assertEquals(21, upcoming.roundNumber)
    }

    @Test
    fun parseStandings_classifiesShlZonesCorrectly() {
        val rows = ShlParser.parseStandings(standingsFixture)
        assertEquals(3, rows.size)

        assertEquals("FBK", rows[0].teamCode)
        assertEquals(52, rows[0].points)
        assertEquals(47, rows[0].goalDiff)
        assertEquals(StandingZone.PLAYOFF_DIRECT, rows[0].zone)

        assertEquals(StandingZone.PLAY_IN, rows[1].zone)
        assertEquals(StandingZone.RELEGATION, rows[2].zone)
    }

    @Test
    fun parseGameOverview_parsesLivePeriodAndClock() {
        val live = ShlParser.parseGameOverview(gameOverviewFixture)
        assertNotNull(live)
        assertEquals(GameStatus.LIVE, live!!.status)
        assertEquals(2, live.homeScore)
        assertEquals(1, live.awayScore)
        assertEquals(2, live.period)
        assertEquals("14:22", live.periodClock)
    }

    @Test
    fun parseGameDetail_extractsPeriodsStatsAndScorers() {
        val baseGame = ShlParser.parseSchedule(scheduleFixture).first()
        val detail = ShlParser.parseGameDetail(gameInfoFixture, baseGame)
        assertNotNull(detail)
        assertEquals(4, detail!!.periods.size)
        assertEquals("OT", detail.periods[3].label)
        assertEquals(1, detail.periods[3].awayGoals)

        val sog = detail.headToHeadStats.first { it.key == "SOG" }
        assertEquals("28", sog.homeValue)
        assertEquals("36", sog.awayValue)

        val pp = detail.headToHeadStats.first { it.key == "PP" }
        assertEquals("0/1", pp.homeValue)
        assertEquals("2/2", pp.awayValue)

        assertEquals(1, detail.topScorers.size)
        assertEquals("Janne Kuokkanen", detail.topScorers[0].fullName)
        assertEquals(3, detail.topScorers[0].points)
    }

    @Test
    fun shlDataSource_fetchesSnapshotEndToEndViaMockWebServer() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody(seasonFilterFixture))
        server.enqueue(MockResponse().setResponseCode(200).setBody(scheduleFixture))
        server.enqueue(MockResponse().setResponseCode(200).setBody(standingsFixture))
        server.start()

        try {
            val baseUrl = server.url("/").toString().trimEnd('/')
            val source = ShlLeagueDataSource(
                httpClient = OkHttpClient(),
                baseUrl = baseUrl,
                clockMs = { 1_796_320_000_000L }
            )
            val snapshot = source.fetchSeasonSnapshot()
            assertEquals(LeagueId.SHL, snapshot.leagueId)
            assertEquals("2026/2027", snapshot.seasonLabel)
            assertEquals(2, snapshot.games.size)
            assertEquals(3, snapshot.standings.size)
            assertTrue(snapshot.teams.any { it.code == "FBK" })
            assertTrue(snapshot.teams.any { it.code == "VLH" })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun parseStandingsAndSchedule_unifyBroadcastTeamCodesWithoutDuplicates() {
        val standingsJson = """
            [{
              "stats": [
                {
                  "Rank": 1, "GP": 20, "W": 14, "OTW": 1, "L": 4, "OTL": 1, "G": 60, "GA": 40, "Diff": 20, "Points": 45,
                  "info": {"code": "SAIK", "teamCode": "SAIK", "siteDisplayName": "Skellefteå AIK", "teamNames": {"code": "SKE", "short": "Skellefteå", "long": "Skellefteå AIK"}}
                },
                {
                  "Rank": 9, "GP": 20, "W": 8, "OTW": 2, "L": 9, "OTL": 1, "G": 50, "GA": 52, "Diff": -2, "Points": 29,
                  "info": {"code": "OHK", "teamCode": "OHK", "siteDisplayName": "Örebro Hockey", "teamNames": {"code": "ÖRE", "short": "Örebro", "long": "Örebro Hockey"}}
                }
              ]
            }]
        """.trimIndent()
        val schedJson = """
            {
              "gameInfo": [{
                "uuid": "g-saik-ohk",
                "rawStartDateTime": "2026-12-03T18:00:00.000Z",
                "state": "post-game",
                "overtime": false, "shootout": false,
                "homeTeamInfo": {"code": "SAIK", "names": {"code": "SKE", "short": "Skellefteå", "long": "Skellefteå AIK"}, "score": 4},
                "awayTeamInfo": {"code": "OHK", "names": {"code": "ÖRE", "short": "Örebro", "long": "Örebro Hockey"}, "score": 2}
              }]
            }
        """.trimIndent()

        val standings = ShlParser.parseStandings(standingsJson)
        val games = ShlParser.parseSchedule(schedJson)
        val teams = ShlParser.extractTeams(games, standings)

        assertEquals(listOf("SKE", "ÖRE"), standings.map { it.teamCode })
        assertEquals("SKE", games[0].homeTeamCode)
        assertEquals("ÖRE", games[0].awayTeamCode)
        assertEquals(2, teams.size)
    }
}

