package com.puckwidget.app.ui.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.puckwidget.app.domain.RinkCoordinateMapper
import com.puckwidget.app.domain.RinkGeometry
import com.puckwidget.app.domain.model.GoalTrackingReplay
import com.puckwidget.app.domain.model.OnIcePlayerPosition
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.TrackingFrame
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

enum class ShotReplayPhase {
    IDLE,
    GLIDING_TO_GOAL,
    PUCK_IN_FLIGHT,
    MORPHING_TO_CAGE,
    IMPACT_HOLD
}

/**
 * Choreographs the 3-stage cinematic Shot-to-Goal animation:
 * 1. GLIDING_TO_GOAL (0 -> 550ms): smoothly zooms & pans the rink camera toward the target goal.
 * 2. PUCK_IN_FLIGHT (550 -> 1100ms): animates the puck + trail from exact shot origin to goal mouth/outcome.
 * 3. MORPHING_TO_CAGE (1100 -> 1850ms): when verified 2D GoalCageTarget exists (e.g. Norwegian EHL),
 *    tilts down into the front-facing Goal Cage and strikes the exact 3x2 or off-target miss zone.
 */
@Stable
class ShotReplayController {
    var phase by mutableStateOf(ShotReplayPhase.IDLE)
        private set

    val cameraScale = Animatable(1f)
    val cameraFocusX = Animatable(0.5f)
    val cameraFocusY = Animatable(0.5f)
    val puckFlightProgress = Animatable(0f)
    val cageMorphProgress = Animatable(0f) // 0 = ice rink view, 1 = front-facing goal cage view
    val cagePuckProgress = Animatable(0f)  // 0 = incoming foreground, 1 = hit exact zone
    val impactPulse = Animatable(0f)

    var replayTrigger by mutableIntStateOf(0)
        private set

    // NHL 10Hz -> 60fps interpolated replay controls
    var nhlReplayPlaying by mutableStateOf(true)
    var nhlPlaybackSpeed by mutableFloatStateOf(1f)
    var nhlProgress by mutableFloatStateOf(0f)

    fun triggerReplay() {
        replayTrigger++
    }

    suspend fun resetToFullRink() {
        phase = ShotReplayPhase.IDLE
        nhlProgress = 0f
        coroutineScope {
            launch { cageMorphProgress.animateTo(0f, tween(320, easing = FastOutSlowInEasing)) }
            launch { cameraScale.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) }
            launch { cameraFocusX.animateTo(0.5f, tween(380, easing = FastOutSlowInEasing)) }
            launch { cameraFocusY.animateTo(0.5f, tween(380, easing = FastOutSlowInEasing)) }
            launch { puckFlightProgress.snapTo(0f) }
            launch { cagePuckProgress.snapTo(0f) }
            launch { impactPulse.snapTo(0f) }
        }
    }

    suspend fun playShotAnimation(
        event: PlayByPlayEvent,
        geometry: RinkGeometry
    ) {
        val origin = RinkCoordinateMapper.resolveEventPoint(event) ?: return
        val targetGoalX = if (event.isHomeTeam) geometry.rightGoalXFrac else geometry.leftGoalXFrac
        // Focus point weighted toward the attacking goal so both shooter and crease stay framed
        val focusX = ((origin.xFraction * 0.45f) + (targetGoalX * 0.55f)).coerceIn(0.18f, 0.82f)
        val focusY = ((origin.yFraction * 0.55f) + (0.5f * 0.45f)).coerceIn(0.24f, 0.76f)
        val dx = kotlin.math.abs(origin.xFraction - targetGoalX)
        val targetZoom = when {
            dx < 0.16f -> 2.45f
            dx < 0.30f -> 2.10f
            else -> 1.75f
        }

        // Reset flight/cage state before starting
        puckFlightProgress.snapTo(0f)
        cagePuckProgress.snapTo(0f)
        impactPulse.snapTo(0f)
        if (cageMorphProgress.value > 0.01f) {
            cageMorphProgress.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
        }

        // Stage 1: Smooth Camera Glide down toward the attacking goal
        phase = ShotReplayPhase.GLIDING_TO_GOAL
        coroutineScope {
            launch { cameraScale.animateTo(targetZoom, tween(520, easing = FastOutSlowInEasing)) }
            launch { cameraFocusX.animateTo(focusX, tween(520, easing = FastOutSlowInEasing)) }
            launch { cameraFocusY.animateTo(focusY, tween(520, easing = FastOutSlowInEasing)) }
        }

        // Stage 2: Puck Flight from shot release -> target goal mouth / outcome
        phase = ShotReplayPhase.PUCK_IN_FLIGHT
        val flightDurationMs = event.shotSpeedKmh?.let { kmh ->
            // Scale duration slightly by real shot speed (fast slapshot ~380ms, wrister ~580ms)
            (720f - (kmh.coerceIn(50f, 160f) - 50f) * 3f).toInt().coerceIn(360, 620)
        } ?: 520
        puckFlightProgress.animateTo(1f, tween(flightDurationMs, easing = LinearOutSlowInEasing))

        // Stage 3: Smooth Tilt-Down Morph into Front-Facing Goal-Cage View ONLY when verified 2D cage target exists
        if (event.goalCageTarget != null) {
            phase = ShotReplayPhase.MORPHING_TO_CAGE
            cageMorphProgress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            cagePuckProgress.animateTo(1f, tween(420, easing = LinearOutSlowInEasing))
            phase = ShotReplayPhase.IMPACT_HOLD
            impactPulse.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
        } else {
            phase = ShotReplayPhase.IMPACT_HOLD
            impactPulse.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
        }
    }

    suspend fun focusCameraForNhlReplay(isHomeGoal: Boolean, geometry: RinkGeometry) {
        if (cageMorphProgress.value > 0.01f) {
            cageMorphProgress.snapTo(0f)
        }
        val focusX = if (isHomeGoal) (geometry.rightBlueXFrac + geometry.rightGoalXFrac) / 2f
        else (geometry.leftBlueXFrac + geometry.leftGoalXFrac) / 2f
        coroutineScope {
            launch { cameraScale.animateTo(1.75f, tween(480, easing = FastOutSlowInEasing)) }
            launch { cameraFocusX.animateTo(focusX.coerceIn(0.22f, 0.78f), tween(480, easing = FastOutSlowInEasing)) }
            launch { cameraFocusY.animateTo(0.5f, tween(480, easing = FastOutSlowInEasing)) }
        }
    }

    companion object {
        /**
         * Linearly interpolates an NHL 10Hz [GoalTrackingReplay] at normalized [progress] in [0f..1f]
         * to produce smooth 60–120fps player & puck motion.
         */
        fun interpolateFrame(replay: GoalTrackingReplay, progress: Float): TrackingFrame? {
            val frames = replay.frames
            if (frames.isEmpty()) return null
            if (frames.size == 1) return frames[0]
            val clamped = progress.coerceIn(0f, 1f)
            val exactIdx = clamped * (frames.size - 1)
            val i0 = exactIdx.toInt().coerceIn(0, frames.size - 2)
            val i1 = (i0 + 1).coerceAtMost(frames.size - 1)
            val frac = (exactIdx - i0).coerceIn(0f, 1f)
            val f0 = frames[i0]
            val f1 = frames[i1]

            val f1ById = f1.players.associateBy { it.playerId }
            val interpPlayers = f0.players.map { p0 ->
                val p1 = f1ById[p0.playerId]
                if (p1 != null) {
                    p0.copy(
                        xFraction = p0.xFraction + (p1.xFraction - p0.xFraction) * frac,
                        yFraction = p0.yFraction + (p1.yFraction - p0.yFraction) * frac
                    )
                } else {
                    p0
                }
            }
            return TrackingFrame(
                timestampDs = f0.timestampDs,
                puckXFrac = f0.puckXFrac + (f1.puckXFrac - f0.puckXFrac) * frac,
                puckYFrac = f0.puckYFrac + (f1.puckYFrac - f0.puckYFrac) * frac,
                players = interpPlayers
            )
        }

        /** Returns the last ~15 frames (1.5s) of puck trail leading up to [progress]. */
        fun puckTrail(replay: GoalTrackingReplay, progress: Float, maxTrailFrames: Int = 16): List<Pair<Float, Float>> {
            val frames = replay.frames
            if (frames.isEmpty()) return emptyList()
            val curIdx = (progress.coerceIn(0f, 1f) * (frames.size - 1)).toInt()
            val startIdx = (curIdx - maxTrailFrames).coerceAtLeast(0)
            return (startIdx..curIdx).map { frames[it].puckXFrac to frames[it].puckYFrac }
        }
    }
}

@Composable
fun rememberShotReplayController(): ShotReplayController = remember { ShotReplayController() }
