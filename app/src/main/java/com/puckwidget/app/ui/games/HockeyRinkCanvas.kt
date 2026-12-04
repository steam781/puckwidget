package com.puckwidget.app.ui.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.puckwidget.app.domain.RinkCoordinateMapper
import com.puckwidget.app.domain.RinkGeometry
import com.puckwidget.app.domain.model.GoalTrackingReplay
import com.puckwidget.app.domain.model.OnIcePlayerPosition
import com.puckwidget.app.domain.model.PassLinkKind
import com.puckwidget.app.domain.model.PassingLink
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.PlayEventType
import com.puckwidget.app.domain.model.RinkStandard
import com.puckwidget.app.domain.model.ShotOutcome
import com.puckwidget.app.domain.model.TrackingFrame
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

val HomeRinkColorLight = Color(0xFF0284C7)
val HomeRinkColorDark = Color(0xFF38BDF8)
val AwayRinkColorLight = Color(0xFFEA580C)
val AwayRinkColorDark = Color(0xFFFB923C)
val GoalHighlightRing = Color(0xFFFACC15)
val PostSparkColor = Color(0xFFF59E0B)

@Composable
fun HockeyRinkCanvas(
    homeTeamCode: String,
    awayTeamCode: String,
    events: List<PlayByPlayEvent>,
    selectedEventId: String?,
    onSelectEvent: (PlayByPlayEvent?) -> Unit,
    modifier: Modifier = Modifier,
    rinkStandard: RinkStandard = RinkStandard.IIHF,
    cameraScale: Float = 1f,
    cameraFocusX: Float = 0.5f,
    cameraFocusY: Float = 0.5f,
    puckFlightProgress: Float = 0f,
    impactPulse: Float = 0f,
    activeNhlReplay: GoalTrackingReplay? = null,
    activeNhlFrame: TrackingFrame? = null,
    activeNhlTrail: List<Pair<Float, Float>> = emptyList()
) {
    val geometry = RinkGeometry.forStandard(rinkStandard)
    val isDark = isSystemInDarkTheme()
    val iceSurface = if (isDark) Color(0xFF132030) else Color(0xFFF0F7FF)
    val boardStroke = if (isDark) Color(0xFF64748B) else Color(0xFF334155)
    val redLine = if (isDark) Color(0xFFEF4444).copy(alpha = 0.55f) else Color(0xFFDC2626).copy(alpha = 0.6f)
    val blueLine = if (isDark) Color(0xFF3B82F6).copy(alpha = 0.55f) else Color(0xFF2563EB).copy(alpha = 0.6f)
    val creaseFill = if (isDark) Color(0xFF1D4ED8).copy(alpha = 0.35f) else Color(0xFF93C5FD).copy(alpha = 0.55f)
    val homeColor = if (isDark) HomeRinkColorDark else HomeRinkColorLight
    val awayColor = if (isDark) AwayRinkColorDark else AwayRinkColorLight
    val netStroke = if (isDark) Color(0xFFCBD5E1) else Color(0xFF475569)

    val plottedEvents = events.filter {
        (it.type == PlayEventType.GOAL || it.type == PlayEventType.SHOT) && it.hasCoordinates
    }
    val selectedEvent = plottedEvents.firstOrNull { it.id == selectedEventId }

    Column(modifier = modifier.fillMaxWidth()) {
        // Directional header showing which net each team attacks
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(awayColor)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "← $awayTeamCode shoots left",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = awayColor
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "$homeTeamCode shoots right →",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = homeColor
                )
                Spacer(Modifier.width(5.dp))
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(homeColor)
                )
            }
        }

        // Authentic IIHF (2:1) or NHL (200x85) Hockey Rink Canvas with Smooth Camera Zoom/Pan
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(geometry.aspectRatio)
                .clip(RoundedCornerShape(16.dp))
                .pointerInput(plottedEvents, cameraScale, cameraFocusX, cameraFocusY) {
                    detectTapGestures { tapOffset ->
                        val pad = 4.dp.toPx()
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val rinkW = w - pad * 2f
                        val rinkH = h - pad * 2f

                        // Invert camera zoom & pan transform so taps stay exact while zoomed in
                        val pivotX = pad + cameraFocusX * rinkW
                        val pivotY = pad + cameraFocusY * rinkH
                        val tx = w * 0.5f - pivotX * cameraScale
                        val ty = h * 0.5f - pivotY * cameraScale
                        val worldX = (tapOffset.x - tx) / cameraScale.coerceAtLeast(0.5f)
                        val worldY = (tapOffset.y - ty) / cameraScale.coerceAtLeast(0.5f)

                        val touchRadiusPx = 30.dp.toPx() / cameraScale.coerceAtLeast(1f)
                        var nearest: PlayByPlayEvent? = null
                        var bestDist = Float.MAX_VALUE
                        for (ev in plottedEvents) {
                            val pt = RinkCoordinateMapper.resolveEventPoint(ev) ?: continue
                            val cx = pad + pt.xFraction * rinkW
                            val cy = pad + pt.yFraction * rinkH
                            val d = hypot(worldX - cx, worldY - cy)
                            val weighted = if (ev.type == PlayEventType.GOAL) d * 0.78f else d
                            if (d <= touchRadiusPx && weighted < bestDist) {
                                bestDist = weighted
                                nearest = ev
                            }
                        }
                        onSelectEvent(nearest)
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val pad = 4.dp.toPx()
            val rinkW = w - pad * 2f
            val rinkH = h - pad * 2f
            val cornerR = rinkH * geometry.cornerRadiusFrac

            val pivotX = pad + cameraFocusX * rinkW
            val pivotY = pad + cameraFocusY * rinkH
            val tx = w * 0.5f - pivotX * cameraScale
            val ty = h * 0.5f - pivotY * cameraScale

            drawRect(color = iceSurface.copy(alpha = 0.5f), size = size)

            withTransform({
                translate(left = tx, top = ty)
                scale(scaleX = cameraScale, scaleY = cameraScale, pivot = Offset.Zero)
            }) {
                val rinkPath = Path().apply {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            left = pad,
                            top = pad,
                            right = pad + rinkW,
                            bottom = pad + rinkH,
                            cornerRadius = CornerRadius(cornerR, cornerR)
                        )
                    )
                }

                clipPath(rinkPath) {
                    drawRect(
                        color = iceSurface,
                        topLeft = Offset(pad, pad),
                        size = Size(rinkW, rinkH)
                    )

                    val leftGoalX = pad + rinkW * geometry.leftGoalXFrac
                    val rightGoalX = pad + rinkW * geometry.rightGoalXFrac
                    val leftBlueX = pad + rinkW * geometry.leftBlueXFrac
                    val rightBlueX = pad + rinkW * geometry.rightBlueXFrac
                    val centerX = pad + rinkW * 0.5f
                    val centerY = pad + rinkH * 0.5f

                    // Goal lines
                    drawLine(redLine, Offset(leftGoalX, pad), Offset(leftGoalX, pad + rinkH), strokeWidth = 1.5.dp.toPx())
                    drawLine(redLine, Offset(rightGoalX, pad), Offset(rightGoalX, pad + rinkH), strokeWidth = 1.5.dp.toPx())

                    // Blue lines
                    drawLine(blueLine, Offset(leftBlueX, pad), Offset(leftBlueX, pad + rinkH), strokeWidth = 2.6.dp.toPx())
                    drawLine(blueLine, Offset(rightBlueX, pad), Offset(rightBlueX, pad + rinkH), strokeWidth = 2.6.dp.toPx())

                    // Center red line
                    drawLine(redLine, Offset(centerX, pad), Offset(centerX, pad + rinkH), strokeWidth = 2.6.dp.toPx())

                    // Center circle
                    val circleR = rinkH * geometry.faceoffCircleRadiusFrac
                    drawCircle(blueLine, radius = circleR, center = Offset(centerX, centerY), style = Stroke(width = 1.4.dp.toPx()))
                    drawCircle(blueLine, radius = 2.8.dp.toPx(), center = Offset(centerX, centerY))

                    // End-zone faceoff circles
                    val dotXLeft = pad + rinkW * geometry.faceoffDotXFrac
                    val dotXRight = pad + rinkW * (1f - geometry.faceoffDotXFrac)
                    val dotYTop = pad + rinkH * geometry.faceoffDotYFrac
                    val dotYBot = pad + rinkH * (1f - geometry.faceoffDotYFrac)
                    listOf(
                        Offset(dotXLeft, dotYTop),
                        Offset(dotXLeft, dotYBot),
                        Offset(dotXRight, dotYTop),
                        Offset(dotXRight, dotYBot)
                    ).forEach { pos ->
                        drawCircle(redLine, radius = circleR, center = pos, style = Stroke(width = 1.1.dp.toPx()))
                        drawCircle(redLine, radius = 2.2.dp.toPx(), center = pos)
                    }

                    // Creases
                    val creaseR = rinkH * geometry.creaseRadiusFrac
                    drawArc(creaseFill, -90f, 180f, true, Offset(leftGoalX - creaseR, centerY - creaseR), Size(creaseR * 2f, creaseR * 2f))
                    drawArc(redLine, -90f, 180f, false, Offset(leftGoalX - creaseR, centerY - creaseR), Size(creaseR * 2f, creaseR * 2f), style = Stroke(width = 1.2.dp.toPx()))
                    drawArc(creaseFill, 90f, 180f, true, Offset(rightGoalX - creaseR, centerY - creaseR), Size(creaseR * 2f, creaseR * 2f))
                    drawArc(redLine, 90f, 180f, false, Offset(rightGoalX - creaseR, centerY - creaseR), Size(creaseR * 2f, creaseR * 2f), style = Stroke(width = 1.2.dp.toPx()))

                    // Nets
                    val netDepth = rinkW * geometry.netDepthFrac
                    val netHalfH = rinkH * geometry.netHalfHeightFrac
                    drawRect(netStroke, Offset(leftGoalX - netDepth, centerY - netHalfH), Size(netDepth, netHalfH * 2f), style = Stroke(width = 1.5.dp.toPx()))
                    drawRect(netStroke, Offset(rightGoalX, centerY - netHalfH), Size(netDepth, netHalfH * 2f), style = Stroke(width = 1.5.dp.toPx()))

                    val invScale = (1f / cameraScale).coerceIn(0.45f, 1f)

                    // Mode 1: Active NHL 10Hz -> 60fps Animated Goal Replay (12 Players + Passing Lines + Puck Trail)
                    if (activeNhlReplay != null && activeNhlFrame != null) {
                        // Draw reconstructed pre-goal passing chain arrows
                        for (link in activeNhlReplay.passingChain) {
                            drawPassingArrow(
                                link = link,
                                pad = pad,
                                rinkW = rinkW,
                                rinkH = rinkH,
                                invScale = invScale
                            )
                        }

                        // Draw fading puck trail
                        if (activeNhlTrail.size >= 2) {
                            for (i in 1 until activeNhlTrail.size) {
                                val alpha = (i.toFloat() / activeNhlTrail.size).coerceIn(0.15f, 0.9f)
                                val p0 = Offset(pad + activeNhlTrail[i - 1].first * rinkW, pad + activeNhlTrail[i - 1].second * rinkH)
                                val p1 = Offset(pad + activeNhlTrail[i].first * rinkW, pad + activeNhlTrail[i].second * rinkH)
                                drawLine(
                                    color = GoalHighlightRing.copy(alpha = alpha),
                                    start = p0,
                                    end = p1,
                                    strokeWidth = 2.6.dp.toPx() * invScale,
                                    cap = StrokeCap.Round
                                )
                            }
                        }

                        // Draw all 12 animated players
                        drawOnIcePlayers(
                            players = activeNhlFrame.players,
                            pad = pad,
                            rinkW = rinkW,
                            rinkH = rinkH,
                            homeColor = homeColor,
                            awayColor = awayColor,
                            highlightIds = setOfNotNull(
                                activeNhlReplay.shooterId,
                                activeNhlReplay.primaryAssistId,
                                activeNhlReplay.secondaryAssistId
                            ),
                            invScale = invScale
                        )

                        // Draw animated puck
                        val puckPos = Offset(
                            pad + activeNhlFrame.puckXFrac * rinkW,
                            pad + activeNhlFrame.puckYFrac * rinkH
                        )
                        drawCircle(Color(0xFF0F172A), radius = 4.2.dp.toPx() * invScale, center = puckPos)
                        drawCircle(GoalHighlightRing, radius = 4.2.dp.toPx() * invScale, center = puckPos, style = Stroke(width = 1.6.dp.toPx() * invScale))
                    } else {
                        // Mode 2: Standard Shot Map + Optional Liiga 12-Player Snapshot + Choreographed Shot Flight
                        val dimOthers = selectedEvent != null && (puckFlightProgress > 0.01f || selectedEvent.shotPlayerPositions.isNotEmpty())
                        val shotsOnly = plottedEvents.filter { it.type == PlayEventType.SHOT }
                        val goalsOnly = plottedEvents.filter { it.type == PlayEventType.GOAL }

                        for (ev in shotsOnly) {
                            val pt = RinkCoordinateMapper.resolveEventPoint(ev) ?: continue
                            val center = Offset(pad + pt.xFraction * rinkW, pad + pt.yFraction * rinkH)
                            val selected = ev.id == selectedEventId
                            val alpha = if (selected) 1f else if (dimOthers) 0.20f else 0.78f
                            drawShotMarker(
                                center = center,
                                outcome = ev.effectiveOutcome,
                                color = (if (ev.isHomeTeam) homeColor else awayColor).copy(alpha = alpha),
                                selected = selected,
                                invScale = invScale
                            )
                        }

                        for (ev in goalsOnly) {
                            val pt = RinkCoordinateMapper.resolveEventPoint(ev) ?: continue
                            val center = Offset(pad + pt.xFraction * rinkW, pad + pt.yFraction * rinkH)
                            val selected = ev.id == selectedEventId
                            val alpha = if (selected) 1f else if (dimOthers) 0.30f else 1f
                            drawGoalMarker(
                                center = center,
                                color = (if (ev.isHomeTeam) homeColor else awayColor).copy(alpha = alpha),
                                selected = selected,
                                invScale = invScale
                            )
                        }

                        // If selected event has 12-player shot-moment positions (Finnish Liiga), plot all 12 players!
                        if (selectedEvent != null && selectedEvent.shotPlayerPositions.isNotEmpty()) {
                            drawOnIcePlayers(
                                players = selectedEvent.shotPlayerPositions,
                                pad = pad,
                                rinkW = rinkW,
                                rinkH = rinkH,
                                homeColor = homeColor,
                                awayColor = awayColor,
                                highlightIds = setOfNotNull(selectedEvent.shooterPlayerId),
                                invScale = invScale
                            )
                        }

                        // Choreographed Shot-to-Goal Flight Animation for selected event
                        if (selectedEvent != null) {
                            val originPt = RinkCoordinateMapper.resolveEventPoint(selectedEvent)
                            if (originPt != null) {
                                val start = Offset(pad + originPt.xFraction * rinkW, pad + originPt.yFraction * rinkH)
                                val targetGoalX = if (selectedEvent.isHomeTeam) rightGoalX else leftGoalX
                                val end = computeIceTargetOffset(
                                    event = selectedEvent,
                                    start = start,
                                    goalX = targetGoalX,
                                    centerY = centerY,
                                    netHalfH = netHalfH
                                )
                                drawShotFlightOverlay(
                                    start = start,
                                    end = end,
                                    outcome = selectedEvent.effectiveOutcome,
                                    flightProgress = puckFlightProgress,
                                    impactPulse = impactPulse,
                                    teamColor = if (selectedEvent.isHomeTeam) homeColor else awayColor,
                                    invScale = invScale
                                )
                            }
                        }
                    }
                }

                // Outer boards stroke
                drawPath(
                    path = rinkPath,
                    color = boardStroke,
                    style = Stroke(width = 2.2.dp.toPx())
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Compact Outcome Legend
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LegendDot(color = homeColor, innerGold = true, label = "Goal")
                LegendDot(color = homeColor.copy(alpha = 0.75f), label = "Saved")
                Text("◇ Post", style = MaterialTheme.typography.labelSmall, color = PostSparkColor)
                Text("○ Wide", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("× Blk", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String, innerGold: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(if (innerGold) 11.dp else 8.dp)
                .clip(CircleShape)
                .background(color),
            contentAlignment = Alignment.Center
        ) {
            if (innerGold) {
                Box(
                    modifier = Modifier
                        .size(4.5.dp)
                        .clip(CircleShape)
                        .background(GoalHighlightRing)
                )
            }
        }
        Spacer(Modifier.width(3.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun DrawScope.drawShotMarker(
    center: Offset,
    outcome: ShotOutcome,
    color: Color,
    selected: Boolean,
    invScale: Float
) {
    val r = (if (selected) 6.5.dp.toPx() else 4.8.dp.toPx()) * invScale
    if (selected) {
        drawCircle(GoalHighlightRing.copy(alpha = 0.45f), radius = 11.5.dp.toPx() * invScale, center = center)
    }
    when (outcome) {
        ShotOutcome.BLOCKED -> {
            val d = r * 0.85f
            val sw = (if (selected) 2.2.dp.toPx() else 1.5.dp.toPx()) * invScale
            drawLine(color, Offset(center.x - d, center.y - d), Offset(center.x + d, center.y + d), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(color, Offset(center.x + d, center.y - d), Offset(center.x - d, center.y + d), strokeWidth = sw, cap = StrokeCap.Round)
        }
        ShotOutcome.WIDE -> {
            drawCircle(color, radius = r, center = center, style = Stroke(width = (if (selected) 2.dp.toPx() else 1.4.dp.toPx()) * invScale))
        }
        ShotOutcome.POST -> {
            val path = Path().apply {
                moveTo(center.x, center.y - r * 1.15f)
                lineTo(center.x + r * 1.15f, center.y)
                lineTo(center.x, center.y + r * 1.15f)
                lineTo(center.x - r * 1.15f, center.y)
                close()
            }
            drawPath(path, color = PostSparkColor.copy(alpha = 0.85f))
            drawPath(path, color = Color.White, style = Stroke(width = 1.2.dp.toPx() * invScale))
        }
        else -> {
            drawCircle(color, radius = r, center = center)
            drawCircle(Color.White.copy(alpha = 0.85f), radius = r, center = center, style = Stroke(width = (if (selected) 1.8.dp.toPx() else 1.dp.toPx()) * invScale))
        }
    }
}

private fun DrawScope.drawGoalMarker(
    center: Offset,
    color: Color,
    selected: Boolean,
    invScale: Float
) {
    val r = 7.2.dp.toPx() * invScale
    drawCircle(
        color = (if (selected) GoalHighlightRing else color).copy(alpha = 0.35f),
        radius = (if (selected) 13.5.dp.toPx() else 10.5.dp.toPx()) * invScale,
        center = center
    )
    drawCircle(color = color, radius = r, center = center)
    drawCircle(color = Color.White, radius = r, center = center, style = Stroke(width = 1.8.dp.toPx() * invScale))
    drawCircle(color = GoalHighlightRing, radius = 2.6.dp.toPx() * invScale, center = center)
}

private fun computeIceTargetOffset(
    event: PlayByPlayEvent,
    start: Offset,
    goalX: Float,
    centerY: Float,
    netHalfH: Float
): Offset {
    val cageOffsetY = event.goalCageTarget?.let { target ->
        // Map horizontal [-1..1] gently across the net mouth width on top-down rink
        (target.centerH.coerceIn(-1.4f, 1.4f) * netHalfH * 0.85f)
    } ?: 0f

    return when (event.effectiveOutcome) {
        ShotOutcome.BLOCKED -> Offset(
            x = start.x + (goalX - start.x) * 0.42f,
            y = start.y + (centerY - start.y) * 0.42f
        )
        ShotOutcome.WIDE -> {
            val wideSign = if (start.y >= centerY) 1f else -1f
            Offset(goalX, centerY + wideSign * netHalfH * 1.95f)
        }
        ShotOutcome.POST -> {
            val postSign = if (start.y >= centerY) 1f else -1f
            Offset(goalX, centerY + postSign * netHalfH * 0.95f)
        }
        ShotOutcome.GOAL -> {
            val netPush = if (event.isHomeTeam) netHalfH * 0.45f else -netHalfH * 0.45f
            Offset(goalX + netPush, centerY + cageOffsetY)
        }
        else -> Offset(goalX, centerY + cageOffsetY)
    }
}

private fun DrawScope.drawShotFlightOverlay(
    start: Offset,
    end: Offset,
    outcome: ShotOutcome,
    flightProgress: Float,
    impactPulse: Float,
    teamColor: Color,
    invScale: Float
) {
    // Dashed trajectory preview line
    drawLine(
        color = teamColor.copy(alpha = 0.45f),
        start = start,
        end = end,
        strokeWidth = 1.8.dp.toPx() * invScale,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f * invScale, 6f * invScale))
    )

    val t = flightProgress.coerceIn(0f, 1f)
    if (t > 0.01f) {
        val cur = Offset(start.x + (end.x - start.x) * t, start.y + (end.y - start.y) * t)
        val trailColor = when (outcome) {
            ShotOutcome.GOAL -> GoalHighlightRing
            ShotOutcome.POST -> PostSparkColor
            ShotOutcome.BLOCKED -> Color(0xFFEF4444)
            else -> teamColor
        }
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, trailColor.copy(alpha = 0.9f)),
                start = start,
                end = cur
            ),
            start = start,
            end = cur,
            strokeWidth = 3.dp.toPx() * invScale,
            cap = StrokeCap.Round
        )

        // Flying puck
        drawCircle(Color(0xFF0F172A), radius = 4.2.dp.toPx() * invScale, center = cur)
        drawCircle(Color.White, radius = 4.2.dp.toPx() * invScale, center = cur, style = Stroke(width = 1.4.dp.toPx() * invScale))
    }

    // Impact ring burst at target endpoint
    if (impactPulse > 0.01f) {
        val ringColor = when (outcome) {
            ShotOutcome.GOAL -> GoalHighlightRing
            ShotOutcome.POST -> PostSparkColor
            ShotOutcome.BLOCKED -> Color(0xFFEF4444)
            else -> teamColor
        }
        drawCircle(
            color = ringColor.copy(alpha = (1f - impactPulse) * 0.85f),
            radius = (5.dp.toPx() + 14.dp.toPx() * impactPulse) * invScale,
            center = end,
            style = Stroke(width = 2.2.dp.toPx() * invScale)
        )
    }
}

private fun DrawScope.drawOnIcePlayers(
    players: List<OnIcePlayerPosition>,
    pad: Float,
    rinkW: Float,
    rinkH: Float,
    homeColor: Color,
    awayColor: Color,
    highlightIds: Set<String>,
    invScale: Float
) {
    val labelPaint = android.graphics.Paint().apply {
        isAntiAlias = true
        textAlign = android.graphics.Paint.Align.CENTER
        textSize = 7.2.dp.toPx() * invScale
        isFakeBoldText = true
        color = android.graphics.Color.WHITE
    }

    for (p in players) {
        val center = Offset(pad + p.xFraction * rinkW, pad + p.yFraction * rinkH)
        val color = if (p.isHomeTeam) homeColor else awayColor
        val isHighlighted = p.playerId in highlightIds
        val r = (if (p.isGoalie) 7.5.dp.toPx() else if (isHighlighted) 7.5.dp.toPx() else 6.2.dp.toPx()) * invScale

        if (isHighlighted) {
            drawCircle(GoalHighlightRing.copy(alpha = 0.45f), radius = r * 1.55f, center = center)
        }
        if (p.isGoalie) {
            drawRoundRect(
                color = color,
                topLeft = Offset(center.x - r, center.y - r),
                size = Size(r * 2f, r * 2f),
                cornerRadius = CornerRadius(2.dp.toPx() * invScale, 2.dp.toPx() * invScale)
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(center.x - r, center.y - r),
                size = Size(r * 2f, r * 2f),
                cornerRadius = CornerRadius(2.dp.toPx() * invScale, 2.dp.toPx() * invScale),
                style = Stroke(width = 1.4.dp.toPx() * invScale)
            )
        } else {
            drawCircle(color = color, radius = r, center = center)
            drawCircle(
                color = if (isHighlighted) GoalHighlightRing else Color.White,
                radius = r,
                center = center,
                style = Stroke(width = (if (isHighlighted) 2.dp.toPx() else 1.2.dp.toPx()) * invScale)
            )
        }

        val num = p.jerseyNumber ?: if (p.isGoalie) "G" else ""
        if (num.isNotBlank()) {
            drawContext.canvas.nativeCanvas.drawText(
                num,
                center.x,
                center.y + 2.5.dp.toPx() * invScale,
                labelPaint
            )
        }
    }
}

private fun DrawScope.drawPassingArrow(
    link: PassingLink,
    pad: Float,
    rinkW: Float,
    rinkH: Float,
    invScale: Float
) {
    val start = Offset(pad + link.fromXFrac * rinkW, pad + link.fromYFrac * rinkH)
    val end = Offset(pad + link.toXFrac * rinkW, pad + link.toYFrac * rinkH)
    val color = when (link.kind) {
        PassLinkKind.CLEAN_PASS -> Color(0xFF22C55E)
        PassLinkKind.DEFLECTION -> Color(0xFFFACC15)
        PassLinkKind.GOALIE_REBOUND -> Color(0xFFFB923C)
        PassLinkKind.SHORT_HANDOFF -> Color(0xFF38BDF8)
    }
    val dash = when (link.kind) {
        PassLinkKind.CLEAN_PASS -> null
        else -> PathEffect.dashPathEffect(floatArrayOf(6f * invScale, 4f * invScale))
    }

    drawLine(
        color = color.copy(alpha = 0.9f),
        start = start,
        end = end,
        strokeWidth = 2.2.dp.toPx() * invScale,
        pathEffect = dash,
        cap = StrokeCap.Round
    )

    // Arrowhead at destination
    val dx = end.x - start.x
    val dy = end.y - start.y
    val dist = hypot(dx, dy)
    if (dist > 6f * invScale) {
        val angle = atan2(dy, dx)
        val arrowLen = 6.5.dp.toPx() * invScale
        val spread = 0.45f
        val p1 = Offset(
            end.x - arrowLen * cos(angle - spread),
            end.y - arrowLen * sin(angle - spread)
        )
        val p2 = Offset(
            end.x - arrowLen * cos(angle + spread),
            end.y - arrowLen * sin(angle + spread)
        )
        drawLine(color, end, p1, strokeWidth = 2.dp.toPx() * invScale, cap = StrokeCap.Round)
        drawLine(color, end, p2, strokeWidth = 2.dp.toPx() * invScale, cap = StrokeCap.Round)
    }
}
