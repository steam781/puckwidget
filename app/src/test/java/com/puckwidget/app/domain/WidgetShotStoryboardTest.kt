package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.GoalCageTarget
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.PlayEventType
import com.puckwidget.app.domain.model.ShotOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetShotStoryboardTest {

    private fun baseShot(cageTarget: GoalCageTarget? = null) = PlayByPlayEvent(
        id = "ev_1",
        type = PlayEventType.GOAL,
        period = 3,
        clock = "18:42",
        teamCode = "VIF",
        isHomeTeam = true,
        playerName = "Tobias Lindström",
        jerseyNumber = "41",
        locationX = 75f,
        locationY = -20f,
        shotOutcome = ShotOutcome.GOAL,
        goalCageTarget = cageTarget
    )

    @Test
    fun `buildStoryboard emits verified Goal-Cage frames ONLY when goalCageTarget is present`() {
        val ehlShot = baseShot(
            cageTarget = GoalCageTarget(
                hMin = 0.33f,
                hMax = 1.0f,
                vMin = 0.5f,
                vMax = 1.0f,
                isOnNet = true,
                zoneLabel = "Top-Right"
            )
        )
        val ehlFrames = WidgetShotStoryboard.buildStoryboard(ehlShot)
        assertEquals(6, ehlFrames.size)
        assertFalse(ehlFrames[0].isGoalCageView)
        assertFalse(ehlFrames[3].isGoalCageView)
        assertTrue(ehlFrames[4].isGoalCageView)
        assertTrue(ehlFrames[5].isGoalCageView)
        assertEquals(StoryboardFrameKind.GOAL_CAGE_REVEAL, ehlFrames[4].kind)
        assertEquals(StoryboardFrameKind.GOAL_CAGE_HOLD, ehlFrames[5].kind)

        // Anti-fabrication: SHL/NHL/Liiga shots without verified 2D GoalCageTarget NEVER emit Goal-Cage frames
        val shlShot = baseShot(cageTarget = null)
        val shlFrames = WidgetShotStoryboard.buildStoryboard(shlShot)
        assertEquals(6, shlFrames.size)
        assertTrue(shlFrames.none { it.isGoalCageView })
        assertEquals(StoryboardFrameKind.CREASE_OUTCOME_REVEAL, shlFrames[4].kind)
        assertEquals(StoryboardFrameKind.FULL_RINK_RECAP, shlFrames[5].kind)
        assertTrue(shlFrames[0].showFullTrajectoryLine)
        assertTrue(shlFrames[5].showFullTrajectoryLine)
    }

    @Test
    fun `camera zoom and puck progress advance monotonically across rink frames`() {
        val frames = WidgetShotStoryboard.buildStoryboard(baseShot(null))
        for (i in 1 until 4) {
            assertTrue(
                "Camera zoom should increase from frame ${i - 1} to $i",
                frames[i].cameraZoom >= frames[i - 1].cameraZoom
            )
            assertTrue(
                "Puck progress should increase from frame ${i - 1} to $i",
                frames[i].puckProgress > frames[i - 1].puckProgress
            )
        }
        assertEquals(1.0f, frames[0].cameraZoom, 0.001f)
        assertEquals(1.0f, frames[3].puckProgress, 0.001f)
    }

    @Test
    fun `safeFrameDimensions keeps RemoteViews RGB_565 payload strictly under Binder safety ceiling`() {
        val (w1, h1) = WidgetShotStoryboard.safeFrameDimensions(
            requestedWidthPx = 320,
            requestedHeightPx = 180,
            frameCount = 6,
            auxWidthPx = 140,
            auxHeightPx = 100
        )
        val totalBytes = WidgetShotStoryboard.estimatePayloadBytes(
            frameWidthPx = w1,
            frameHeightPx = h1,
            frameCount = 6,
            auxWidthPx = 140,
            auxHeightPx = 100
        )
        assertTrue(
            "Expected payload ($totalBytes bytes) <= ${WidgetShotStoryboard.MAX_SAFE_BINDER_BYTES}",
            totalBytes <= WidgetShotStoryboard.MAX_SAFE_BINDER_BYTES
        )
    }
}
