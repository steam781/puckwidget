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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.puckwidget.app.domain.RinkCoordinateMapper
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.PlayEventType
import kotlin.math.hypot

val HomeRinkColorLight = Color(0xFF0284C7)
val HomeRinkColorDark = Color(0xFF38BDF8)
val AwayRinkColorLight = Color(0xFFEA580C)
val AwayRinkColorDark = Color(0xFFFB923C)
val GoalHighlightRing = Color(0xFFFACC15)

@Composable
fun HockeyRinkCanvas(
    homeTeamCode: String,
    awayTeamCode: String,
    events: List<PlayByPlayEvent>,
    selectedEventId: String?,
    onSelectEvent: (PlayByPlayEvent?) -> Unit,
    modifier: Modifier = Modifier
) {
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

        // Authentic 2:1 (60m x 30m) IIHF Hockey Rink Canvas
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f)
                .clip(RoundedCornerShape(16.dp))
                .pointerInput(plottedEvents) {
                    detectTapGestures { tapOffset ->
                        val touchRadiusPx = 30.dp.toPx()
                        var nearest: PlayByPlayEvent? = null
                        var bestDist = Float.MAX_VALUE
                        for (ev in plottedEvents) {
                            val pt = RinkCoordinateMapper.mapToNormalizedRink(
                                locationX = ev.locationX ?: continue,
                                locationY = ev.locationY ?: continue,
                                isHomeTeam = ev.isHomeTeam
                            )
                            val cx = pt.xFraction * size.width
                            val cy = pt.yFraction * size.height
                            val d = hypot(tapOffset.x - cx, tapOffset.y - cy)
                            // Prefer goals slightly if overlapping with a shot
                            val weighted = if (ev.type == PlayEventType.GOAL) d * 0.8f else d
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
            val cornerR = rinkH * 0.28f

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

            // Ice background clipped inside rounded boards
            clipPath(rinkPath) {
                drawRect(
                    color = iceSurface,
                    topLeft = Offset(pad, pad),
                    size = Size(rinkW, rinkH)
                )

                val leftGoalX = pad + rinkW * (RinkCoordinateMapper.GOAL_LINE_OFFSET_DM / RinkCoordinateMapper.RINK_LENGTH_DM)
                val rightGoalX = pad + rinkW * ((RinkCoordinateMapper.RINK_LENGTH_DM - RinkCoordinateMapper.GOAL_LINE_OFFSET_DM) / RinkCoordinateMapper.RINK_LENGTH_DM)
                val leftBlueX = pad + rinkW * (RinkCoordinateMapper.BLUE_LINE_OFFSET_DM / RinkCoordinateMapper.RINK_LENGTH_DM)
                val rightBlueX = pad + rinkW * ((RinkCoordinateMapper.RINK_LENGTH_DM - RinkCoordinateMapper.BLUE_LINE_OFFSET_DM) / RinkCoordinateMapper.RINK_LENGTH_DM)
                val centerX = pad + rinkW * 0.5f
                val centerY = pad + rinkH * 0.5f

                // Goal lines (red)
                drawLine(redLine, Offset(leftGoalX, pad), Offset(leftGoalX, pad + rinkH), strokeWidth = 1.5.dp.toPx())
                drawLine(redLine, Offset(rightGoalX, pad), Offset(rightGoalX, pad + rinkH), strokeWidth = 1.5.dp.toPx())

                // Blue lines
                drawLine(blueLine, Offset(leftBlueX, pad), Offset(leftBlueX, pad + rinkH), strokeWidth = 3.dp.toPx())
                drawLine(blueLine, Offset(rightBlueX, pad), Offset(rightBlueX, pad + rinkH), strokeWidth = 3.dp.toPx())

                // Center red line
                drawLine(redLine, Offset(centerX, pad), Offset(centerX, pad + rinkH), strokeWidth = 3.dp.toPx())

                // Center faceoff circle & dot
                val circleR = rinkH * 0.15f
                drawCircle(blueLine, radius = circleR, center = Offset(centerX, centerY), style = Stroke(width = 1.5.dp.toPx()))
                drawCircle(blueLine, radius = 3.dp.toPx(), center = Offset(centerX, centerY))

                // 4 End-zone faceoff circles & dots
                val zoneCirclePositions = listOf(
                    Offset(pad + rinkW * 0.17f, pad + rinkH * 0.27f),
                    Offset(pad + rinkW * 0.17f, pad + rinkH * 0.73f),
                    Offset(pad + rinkW * 0.83f, pad + rinkH * 0.27f),
                    Offset(pad + rinkW * 0.83f, pad + rinkH * 0.73f)
                )
                zoneCirclePositions.forEach { pos ->
                    drawCircle(redLine, radius = circleR, center = pos, style = Stroke(width = 1.2.dp.toPx()))
                    drawCircle(redLine, radius = 2.5.dp.toPx(), center = pos)
                }

                // Goal creases (semi-circles)
                val creaseR = rinkH * 0.08f
                drawArc(
                    color = creaseFill,
                    startAngle = -90f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(leftGoalX - creaseR, centerY - creaseR),
                    size = Size(creaseR * 2f, creaseR * 2f)
                )
                drawArc(
                    color = redLine,
                    startAngle = -90f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(leftGoalX - creaseR, centerY - creaseR),
                    size = Size(creaseR * 2f, creaseR * 2f),
                    style = Stroke(width = 1.2.dp.toPx())
                )
                drawArc(
                    color = creaseFill,
                    startAngle = 90f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(rightGoalX - creaseR, centerY - creaseR),
                    size = Size(creaseR * 2f, creaseR * 2f)
                )
                drawArc(
                    color = redLine,
                    startAngle = 90f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(rightGoalX - creaseR, centerY - creaseR),
                    size = Size(creaseR * 2f, creaseR * 2f),
                    style = Stroke(width = 1.2.dp.toPx())
                )

                // Goal cages (nets behind goal line)
                val netDepth = rinkW * 0.022f
                val netHalfH = rinkH * 0.055f
                drawRect(
                    color = netStroke,
                    topLeft = Offset(leftGoalX - netDepth, centerY - netHalfH),
                    size = Size(netDepth, netHalfH * 2f),
                    style = Stroke(width = 1.5.dp.toPx())
                )
                drawRect(
                    color = netStroke,
                    topLeft = Offset(rightGoalX, centerY - netHalfH),
                    size = Size(netDepth, netHalfH * 2f),
                    style = Stroke(width = 1.5.dp.toPx())
                )

                // Plot Shots first, then Goals on top so goals are always cleanly visible
                val shotsOnly = plottedEvents.filter { it.type == PlayEventType.SHOT }
                val goalsOnly = plottedEvents.filter { it.type == PlayEventType.GOAL }

                for (ev in shotsOnly) {
                    val pt = RinkCoordinateMapper.mapToNormalizedRink(
                        locationX = ev.locationX ?: continue,
                        locationY = ev.locationY ?: continue,
                        isHomeTeam = ev.isHomeTeam
                    )
                    val center = Offset(pad + pt.xFraction * rinkW, pad + pt.yFraction * rinkH)
                    val color = if (ev.isHomeTeam) homeColor else awayColor
                    val selected = ev.id == selectedEventId

                    if (selected) {
                        drawCircle(
                            color = GoalHighlightRing.copy(alpha = 0.45f),
                            radius = 12.dp.toPx(),
                            center = center
                        )
                    }
                    drawCircle(
                        color = color.copy(alpha = if (selected) 1f else 0.72f),
                        radius = if (selected) 6.5.dp.toPx() else 5.dp.toPx(),
                        center = center
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.85f),
                        radius = if (selected) 6.5.dp.toPx() else 5.dp.toPx(),
                        center = center,
                        style = Stroke(width = if (selected) 2.dp.toPx() else 1.dp.toPx())
                    )
                }

                for (ev in goalsOnly) {
                    val pt = RinkCoordinateMapper.mapToNormalizedRink(
                        locationX = ev.locationX ?: continue,
                        locationY = ev.locationY ?: continue,
                        isHomeTeam = ev.isHomeTeam
                    )
                    val center = Offset(pad + pt.xFraction * rinkW, pad + pt.yFraction * rinkH)
                    val color = if (ev.isHomeTeam) homeColor else awayColor
                    val selected = ev.id == selectedEventId

                    // Outer goal halo
                    drawCircle(
                        color = (if (selected) GoalHighlightRing else color).copy(alpha = 0.35f),
                        radius = if (selected) 14.dp.toPx() else 11.dp.toPx(),
                        center = center
                    )
                    // Main goal dot
                    drawCircle(
                        color = color,
                        radius = 7.5.dp.toPx(),
                        center = center
                    )
                    // Crisp white border
                    drawCircle(
                        color = Color.White,
                        radius = 7.5.dp.toPx(),
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                    // Gold bullseye dot for goals
                    drawCircle(
                        color = GoalHighlightRing,
                        radius = 2.8.dp.toPx(),
                        center = center
                    )
                }
            }

            // Outer rink boards stroke
            drawPath(
                path = rinkPath,
                color = boardStroke,
                style = Stroke(width = 2.2.dp.toPx())
            )
        }

        Spacer(Modifier.height(6.dp))

        // Legend row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(homeColor),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(GoalHighlightRing)
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text("Goal", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(homeColor.copy(alpha = 0.72f))
                )
                Spacer(Modifier.width(4.dp))
                Text("Shot", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = "Tap any dot for details",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
