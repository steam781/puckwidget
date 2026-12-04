package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.PlayByPlayEvent

enum class StoryboardFrameKind {
    FULL_RINK_CONTEXT,
    ZOOM_RELEASE,
    MID_FLIGHT,
    CREASE_IMPACT,
    GOAL_CAGE_REVEAL,
    GOAL_CAGE_HOLD,
    CREASE_OUTCOME_REVEAL,
    FULL_RINK_RECAP
}

data class StoryboardFrameSpec(
    val index: Int,
    val kind: StoryboardFrameKind,
    val cameraZoom: Float,
    val puckProgress: Float,
    val impactPulse: Float,
    val showOutcomeBanner: Boolean,
    val isGoalCageView: Boolean,
    val showFullTrajectoryLine: Boolean = false
)

/**
 * Pure Kotlin 6-frame storyboard planner and RemoteViews Binder byte-budget guard
 * for [com.puckwidget.app.widget.LiveShotWidget].
 */
object WidgetShotStoryboard {

    const val FRAME_COUNT = 6
    const val MAX_SAFE_BINDER_BYTES = 450_000
    const val RGB_565_BYTES_PER_PIXEL = 2

    /**
     * Builds the 6-keyframe storyboard for [featuredShot].
     * Every frame advances visibly (release -> glide -> mid-flight -> impact -> reveal -> recap/hold)
     * and strictly enforces anti-fabrication: Goal-Cage frames are emitted ONLY when
     * [featuredShot.goalCageTarget] != null (e.g., Norwegian EHL).
     */
    fun buildStoryboard(featuredShot: PlayByPlayEvent): List<StoryboardFrameSpec> {
        val hasVerifiedGoalCage = featuredShot.goalCageTarget != null
        return listOf(
            StoryboardFrameSpec(
                index = 0,
                kind = StoryboardFrameKind.FULL_RINK_CONTEXT,
                cameraZoom = 1.00f,
                puckProgress = 0.00f,
                impactPulse = 0.0f,
                showOutcomeBanner = false,
                isGoalCageView = false,
                showFullTrajectoryLine = true
            ),
            StoryboardFrameSpec(
                index = 1,
                kind = StoryboardFrameKind.ZOOM_RELEASE,
                cameraZoom = 1.30f,
                puckProgress = 0.28f,
                impactPulse = 0.0f,
                showOutcomeBanner = false,
                isGoalCageView = false
            ),
            StoryboardFrameSpec(
                index = 2,
                kind = StoryboardFrameKind.MID_FLIGHT,
                cameraZoom = 1.62f,
                puckProgress = 0.62f,
                impactPulse = 0.0f,
                showOutcomeBanner = false,
                isGoalCageView = false
            ),
            StoryboardFrameSpec(
                index = 3,
                kind = StoryboardFrameKind.CREASE_IMPACT,
                cameraZoom = 1.95f,
                puckProgress = 1.00f,
                impactPulse = 0.90f,
                showOutcomeBanner = false,
                isGoalCageView = false
            ),
            StoryboardFrameSpec(
                index = 4,
                kind = if (hasVerifiedGoalCage) StoryboardFrameKind.GOAL_CAGE_REVEAL else StoryboardFrameKind.CREASE_OUTCOME_REVEAL,
                cameraZoom = 1.95f,
                puckProgress = 1.00f,
                impactPulse = if (hasVerifiedGoalCage) 0.55f else 0.75f,
                showOutcomeBanner = true,
                isGoalCageView = hasVerifiedGoalCage
            ),
            StoryboardFrameSpec(
                index = 5,
                kind = if (hasVerifiedGoalCage) StoryboardFrameKind.GOAL_CAGE_HOLD else StoryboardFrameKind.FULL_RINK_RECAP,
                cameraZoom = 1.00f,
                puckProgress = 1.00f,
                impactPulse = if (hasVerifiedGoalCage) 1.00f else 0.50f,
                showOutcomeBanner = true,
                isGoalCageView = hasVerifiedGoalCage,
                showFullTrajectoryLine = !hasVerifiedGoalCage
            )
        )
    }

    /**
     * Estimates total RGB_565 pixel bytes across [frameCount] animated frames plus an optional
     * auxiliary static bitmap (side-by-side Goal-Cage landing or heatmap panel).
     */
    fun estimatePayloadBytes(
        frameWidthPx: Int,
        frameHeightPx: Int,
        frameCount: Int = FRAME_COUNT,
        auxWidthPx: Int = 0,
        auxHeightPx: Int = 0
    ): Int {
        val mainBytes = frameWidthPx.coerceAtLeast(1) *
            frameHeightPx.coerceAtLeast(1) *
            RGB_565_BYTES_PER_PIXEL *
            frameCount.coerceAtLeast(1)
        val auxBytes = if (auxWidthPx > 0 && auxHeightPx > 0) {
            auxWidthPx * auxHeightPx * RGB_565_BYTES_PER_PIXEL
        } else {
            0
        }
        return mainBytes + auxBytes
    }

    /**
     * Clamps requested bitmap dimensions down proportionally if needed so the total
     * RemoteViews payload stays strictly below [MAX_SAFE_BINDER_BYTES].
     */
    fun safeFrameDimensions(
        requestedWidthPx: Int,
        requestedHeightPx: Int,
        frameCount: Int = FRAME_COUNT,
        auxWidthPx: Int = 0,
        auxHeightPx: Int = 0
    ): Pair<Int, Int> {
        var w = requestedWidthPx.coerceIn(140, 260)
        var h = requestedHeightPx.coerceIn(70, 140)
        val auxBytes = if (auxWidthPx > 0 && auxHeightPx > 0) {
            auxWidthPx * auxHeightPx * RGB_565_BYTES_PER_PIXEL
        } else {
            0
        }
        val budgetForFrames = (MAX_SAFE_BINDER_BYTES - auxBytes).coerceAtLeast(160_000)
        val currentBytes = w * h * RGB_565_BYTES_PER_PIXEL * frameCount.coerceAtLeast(1)
        if (currentBytes > budgetForFrames) {
            val scale = kotlin.math.sqrt(budgetForFrames.toFloat() / currentBytes.toFloat())
            w = (w * scale).toInt().coerceAtLeast(140)
            h = (h * scale).toInt().coerceAtLeast(70)
        }
        return w to h
    }
}
