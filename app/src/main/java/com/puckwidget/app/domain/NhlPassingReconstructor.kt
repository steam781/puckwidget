package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.GoalTrackingReplay
import com.puckwidget.app.domain.model.PassLinkKind
import com.puckwidget.app.domain.model.PassingLink
import com.puckwidget.app.domain.model.TrackingFrame
import kotlin.math.acos
import kotlin.math.hypot

/**
 * Algorithm B — PBP-Anchored Joint Chronological Sequence Optimizer for NHL 10Hz PPT Sprites.
 *
 * Reconstructs directed pre-goal passing chains (A2 -> A1 -> Scorer -> GoalLine_Y) directly from
 * 10Hz puck + player kinematics:
 * 1. Uses a 7.5 ft stick-reach touch tolerance (compensating for shoulder-pad transponders).
 * 2. Applies Voronoi nearest-owner tie-breaking when passer & receiver overlap inside 7.5 ft.
 * 3. Enforces global chronological ordering A2 <= A1 <= Scorer <= GoalCrossing.
 * 4. Runs a strict in-flight goalie-rebound detector inside (releaseFrame, catchFrame) using
 *    dist(puck, goalie) <= 3.5 ft + velocity deflection >= 35 deg (or <= 2.5 ft) so pad-rebound
 *    assists render cleanly as Shot -> Goalie Bounce -> Rebound rather than false pass arrows.
 */
object NhlPassingReconstructor {

    private const val RINK_LENGTH_FT = 200f
    private const val RINK_WIDTH_FT = 85f
    private const val FEET_TO_METERS = 0.3048f
    private const val STICK_REACH_FT = 7.5f
    private const val GOALIE_REBOUND_DIST_FT = 3.5f
    private const val GOALIE_CLOSE_REBOUND_FT = 2.5f
    private const val GOALIE_DEFLECT_MIN_DEG = 35f
    private const val SHORT_HANDOFF_FT = 3.0f
    private const val GOAL_LINE_LEFT_FRAC = 11f / 200f
    private const val GOAL_LINE_RIGHT_FRAC = 189f / 200f

    private data class TouchEpisode(
        val playerId: String,
        val startFrame: Int,
        val endFrame: Int
    )

    fun reconstruct(
        eventId: String,
        frames: List<TrackingFrame>,
        scoringPlayerId: String?,
        assist1PlayerId: String?,
        assist2PlayerId: String?,
        goaliePlayerId: String?,
        isHomeGoal: Boolean,
        playerNames: Map<String, String> = emptyMap()
    ): GoalTrackingReplay {
        if (frames.isEmpty()) {
            return GoalTrackingReplay(
                eventId = eventId,
                frames = emptyList(),
                passingChain = emptyList()
            )
        }

        val targetGoalXFrac = if (isHomeGoal) GOAL_LINE_RIGHT_FRAC else GOAL_LINE_LEFT_FRAC
        val crossing = findGoalLineCrossing(frames, targetGoalXFrac, isHomeGoal)
        val goalCrossFrame = crossing?.first ?: (frames.size - 1)
        val goalCrossYFrac = crossing?.second

        val participants = listOfNotNull(assist2PlayerId, assist1PlayerId, scoringPlayerId).distinct()
        if (scoringPlayerId == null || participants.isEmpty()) {
            return GoalTrackingReplay(
                eventId = eventId,
                frames = frames,
                passingChain = emptyList(),
                goalLineCrossingYFrac = goalCrossYFrac,
                shooterId = scoringPlayerId,
                primaryAssistId = assist1PlayerId,
                secondaryAssistId = assist2PlayerId
            )
        }

        // Step 1 & 2: Voronoi nearest-owner touch assignment within 7.5 ft up to goal crossing
        val ownerByFrame = arrayOfNulls<String>(goalCrossFrame + 1)
        for (f in 0..goalCrossFrame) {
            val frame = frames[f]
            var bestPid: String? = null
            var bestDist = STICK_REACH_FT
            for (pid in participants) {
                val player = frame.players.firstOrNull { it.playerId == pid } ?: continue
                val d = distFeet(frame.puckXFrac, frame.puckYFrac, player.xFraction, player.yFraction)
                if (d <= bestDist) {
                    bestDist = d
                    bestPid = pid
                }
            }
            ownerByFrame[f] = bestPid
        }

        // Merge contiguous (or 1-frame-gap) touches into episodes per player
        val episodesByPlayer = mutableMapOf<String, MutableList<TouchEpisode>>()
        for (pid in participants) {
            val list = mutableListOf<TouchEpisode>()
            var f = 0
            while (f <= goalCrossFrame) {
                if (ownerByFrame[f] == pid) {
                    val start = f
                    var end = f
                    while (end + 1 <= goalCrossFrame &&
                        (ownerByFrame[end + 1] == pid ||
                            (end + 2 <= goalCrossFrame && ownerByFrame[end + 1] == null && ownerByFrame[end + 2] == pid))
                    ) {
                        end++
                    }
                    list += TouchEpisode(pid, start, end)
                    f = end + 1
                } else {
                    f++
                }
            }
            episodesByPlayer[pid] = list
        }

        // Step 3: Pick chronologically ordered episodes A2 <= A1 <= Scorer closest to goal crossing
        val scorerEp = episodesByPlayer[scoringPlayerId]?.lastOrNull()
        val a1Ep = if (assist1PlayerId != null && scorerEp != null) {
            episodesByPlayer[assist1PlayerId]
                ?.filter { it.startFrame <= scorerEp.endFrame }
                ?.lastOrNull()
        } else {
            null
        }
        val a2Ep = if (assist2PlayerId != null && a1Ep != null) {
            episodesByPlayer[assist2PlayerId]
                ?.filter { it.startFrame <= a1Ep.endFrame }
                ?.lastOrNull()
        } else {
            null
        }

        val links = mutableListOf<PassingLink>()

        fun buildLink(fromEp: TouchEpisode, toEp: TouchEpisode) {
            val rf = fromEp.endFrame.coerceAtMost(toEp.startFrame)
            val cf = toEp.startFrame.coerceAtLeast(rf)
            val fromFrame = frames[rf]
            val toFrame = frames[cf]
            val distFt = distFeet(fromFrame.puckXFrac, fromFrame.puckYFrac, toFrame.puckXFrac, toFrame.puckYFrac)
            val dtSec = ((cf - rf).coerceAtLeast(0)) / 10f
            val holdSec = (toEp.endFrame - toEp.startFrame) / 10f

            val isRebound = goaliePlayerId != null &&
                detectGoalieRebound(frames, rf, cf, goaliePlayerId)

            val kind = when {
                isRebound -> PassLinkKind.GOALIE_REBOUND
                distFt < SHORT_HANDOFF_FT && dtSec <= 0.25f -> PassLinkKind.SHORT_HANDOFF
                toEp.playerId == scoringPlayerId && holdSec <= 0.3f && distFt >= SHORT_HANDOFF_FT -> PassLinkKind.DEFLECTION
                else -> PassLinkKind.CLEAN_PASS
            }

            links += PassingLink(
                kind = kind,
                fromPlayer = playerNames[fromEp.playerId] ?: "#${fromEp.playerId}",
                toPlayer = playerNames[toEp.playerId] ?: "#${toEp.playerId}",
                fromXFrac = fromFrame.puckXFrac,
                fromYFrac = fromFrame.puckYFrac,
                toXFrac = toFrame.puckXFrac,
                toYFrac = toFrame.puckYFrac,
                distanceMeters = distFt * FEET_TO_METERS,
                durationSeconds = dtSec
            )
        }

        if (a2Ep != null && a1Ep != null) buildLink(a2Ep, a1Ep)
        if (a1Ep != null && scorerEp != null) buildLink(a1Ep, scorerEp)

        return GoalTrackingReplay(
            eventId = eventId,
            frames = frames,
            passingChain = links,
            goalLineCrossingYFrac = goalCrossYFrac,
            shooterId = scoringPlayerId,
            primaryAssistId = assist1PlayerId,
            secondaryAssistId = assist2PlayerId
        )
    }

    private fun findGoalLineCrossing(
        frames: List<TrackingFrame>,
        goalXFrac: Float,
        isHomeGoal: Boolean
    ): Pair<Int, Float>? {
        for (i in 1 until frames.size) {
            val prev = frames[i - 1]
            val cur = frames[i]
            val crossed = if (isHomeGoal) {
                prev.puckXFrac < goalXFrac && cur.puckXFrac >= goalXFrac
            } else {
                prev.puckXFrac > goalXFrac && cur.puckXFrac <= goalXFrac
            }
            if (crossed) {
                val denom = (cur.puckXFrac - prev.puckXFrac).takeIf { it != 0f } ?: continue
                val t = ((goalXFrac - prev.puckXFrac) / denom).coerceIn(0f, 1f)
                val crossY = prev.puckYFrac + t * (cur.puckYFrac - prev.puckYFrac)
                // Validate inside 6-ft goal mouth [39.5, 45.5] ft (generous [38.5, 46.5] ft)
                val crossYFt = crossY * RINK_WIDTH_FT
                if (crossYFt in 38.0f..47.0f) {
                    return i to crossY
                }
            }
        }
        return null
    }

    private fun detectGoalieRebound(
        frames: List<TrackingFrame>,
        releaseFrame: Int,
        catchFrame: Int,
        goalieId: String
    ): Boolean {
        if (catchFrame <= releaseFrame + 1) return false
        for (f in (releaseFrame + 1) until catchFrame) {
            val cur = frames[f]
            val gk = cur.players.firstOrNull { it.playerId == goalieId } ?: continue
            val d = distFeet(cur.puckXFrac, cur.puckYFrac, gk.xFraction, gk.yFraction)
            if (d <= GOALIE_CLOSE_REBOUND_FT) return true
            if (d <= GOALIE_REBOUND_DIST_FT && f - 1 >= 0 && f + 1 < frames.size) {
                val prev = frames[f - 1]
                val next = frames[f + 1]
                val v1x = (cur.puckXFrac - prev.puckXFrac) * RINK_LENGTH_FT
                val v1y = (cur.puckYFrac - prev.puckYFrac) * RINK_WIDTH_FT
                val v2x = (next.puckXFrac - cur.puckXFrac) * RINK_LENGTH_FT
                val v2y = (next.puckYFrac - cur.puckYFrac) * RINK_WIDTH_FT
                val m1 = hypot(v1x, v1y)
                val m2 = hypot(v2x, v2y)
                if (m1 > 0.2f && m2 > 0.2f) {
                    val cos = ((v1x * v2x + v1y * v2y) / (m1 * m2)).coerceIn(-1f, 1f)
                    val angleDeg = Math.toDegrees(acos(cos.toDouble())).toFloat()
                    if (angleDeg >= GOALIE_DEFLECT_MIN_DEG) return true
                }
            }
        }
        return false
    }

    private fun distFeet(x1: Float, y1: Float, x2: Float, y2: Float): Float =
        hypot((x1 - x2) * RINK_LENGTH_FT, (y1 - y2) * RINK_WIDTH_FT)
}
