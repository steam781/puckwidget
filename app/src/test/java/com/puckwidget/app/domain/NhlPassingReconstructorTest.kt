package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.OnIcePlayerPosition
import com.puckwidget.app.domain.model.PassLinkKind
import com.puckwidget.app.domain.model.TrackingFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NhlPassingReconstructorTest {

    @Test
    fun reconstruct_buildsTwoPassChainAndExactGoalLineCrossing() {
        // Away team attacking LEFT goal line (x = 11/200 = 0.055)
        // A2 (#59) at f0-f2 releases at (0.35, 0.25) -> A1 (#49) catches at f5 (0.28, 0.65)
        // -> Scorer (#75) one-timer at f9 (0.12, 0.48) -> crosses left goal line at f11 (0.04, 0.51)
        val frames = (0..12).map { f ->
            val puck = when (f) {
                0, 1, 2 -> 0.35f to 0.25f
                3 -> 0.32f to 0.40f
                4 -> 0.30f to 0.52f
                5, 6 -> 0.28f to 0.65f
                7 -> 0.22f to 0.58f
                8 -> 0.16f to 0.52f
                9 -> 0.12f to 0.48f
                10 -> 0.08f to 0.495f
                11 -> 0.04f to 0.51f
                else -> 0.03f to 0.51f
            }
            TrackingFrame(
                timestampDs = 1000 + f,
                puckXFrac = puck.first,
                puckYFrac = puck.second,
                players = listOf(
                    OnIcePlayerPosition("59", "59", "Guentzel", isHomeTeam = false, xFraction = 0.35f, yFraction = 0.25f),
                    OnIcePlayerPosition("49", "49", "Sabourin", isHomeTeam = false, xFraction = 0.28f, yFraction = 0.65f),
                    OnIcePlayerPosition("75", "75", "Mercuri", isHomeTeam = false, xFraction = 0.12f, yFraction = 0.48f),
                    OnIcePlayerPosition("35", "35", "Goalie", isHomeTeam = true, isGoalie = true, xFraction = 0.07f, yFraction = 0.50f)
                )
            )
        }

        val replay = NhlPassingReconstructor.reconstruct(
            eventId = "ev724",
            frames = frames,
            scoringPlayerId = "75",
            assist1PlayerId = "49",
            assist2PlayerId = "59",
            goaliePlayerId = "35",
            isHomeGoal = false,
            playerNames = mapOf("59" to "Jake Guentzel", "49" to "Scott Sabourin", "75" to "Lucas Mercuri")
        )

        assertNotNull(replay.goalLineCrossingYFrac)
        assertTrue(replay.goalLineCrossingYFrac!! in 0.48f..0.54f)
        assertEquals(2, replay.passingChain.size)
        assertEquals("Jake Guentzel", replay.passingChain[0].fromPlayer)
        assertEquals("Scott Sabourin", replay.passingChain[0].toPlayer)
        assertEquals(PassLinkKind.CLEAN_PASS, replay.passingChain[0].kind)
        assertEquals("Scott Sabourin", replay.passingChain[1].fromPlayer)
        assertEquals("Lucas Mercuri", replay.passingChain[1].toPlayer)
    }

    @Test
    fun reconstruct_detectsGoaliePadReboundBetweenAssistAndScorer() {
        // Home team attacking RIGHT goal line (x = 189/200 = 0.945)
        // A1 shoots from (0.80, 0.50) -> bounces off goalie at (0.93, 0.50) -> Scorer bangs in rebound at (0.89, 0.42)
        val frames = listOf(
            0 to (0.80f to 0.50f),
            1 to (0.86f to 0.50f),
            2 to (0.925f to 0.50f), // hits goalie pads within 2.5 ft
            3 to (0.89f to 0.42f),  // scorer picks up rebound
            4 to (0.955f to 0.49f)  // goal!
        ).map { (f, puck) ->
            TrackingFrame(
                timestampDs = 2000 + f,
                puckXFrac = puck.first,
                puckYFrac = puck.second,
                players = listOf(
                    OnIcePlayerPosition("10", "10", "Shooter1", isHomeTeam = true, xFraction = 0.80f, yFraction = 0.50f),
                    OnIcePlayerPosition("20", "20", "Scorer", isHomeTeam = true, xFraction = 0.89f, yFraction = 0.42f),
                    OnIcePlayerPosition("31", "31", "Goalie", isHomeTeam = false, isGoalie = true, xFraction = 0.93f, yFraction = 0.50f)
                )
            )
        }

        val replay = NhlPassingReconstructor.reconstruct(
            eventId = "ev_reb",
            frames = frames,
            scoringPlayerId = "20",
            assist1PlayerId = "10",
            assist2PlayerId = null,
            goaliePlayerId = "31",
            isHomeGoal = true,
            playerNames = mapOf("10" to "A1", "20" to "Scorer")
        )

        assertEquals(1, replay.passingChain.size)
        assertEquals(PassLinkKind.GOALIE_REBOUND, replay.passingChain[0].kind)
    }
}
