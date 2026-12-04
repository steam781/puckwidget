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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.puckwidget.app.domain.model.GoalCageTarget
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.PlayEventType
import com.puckwidget.app.domain.model.ShotOutcome

/**
 * Stage 3 Cinematic Front-View Goal Cage Impact Animation.
 * Smoothly flies the puck from foreground perspective straight into the verified 2D [GoalCageTarget]
 * cell (3x2 on-net or wide-left/wide-right/over-crossbar miss surround) with net-ripple & goal-light
 * effects. Only shown for shots that carry real 2D goal-cage coordinates (e.g., Norwegian EHL).
 */
@Composable
fun GoalCageImpactCanvas(
    event: PlayByPlayEvent,
    puckProgress: Float,
    impactPulse: Float,
    modifier: Modifier = Modifier
) {
    val target = event.goalCageTarget ?: return
    val isDark = isSystemInDarkTheme()
    val iceBg = if (isDark) Color(0xFF0F1B29) else Color(0xFFEFF6FF)
    val postRed = if (isDark) Color(0xFFEF4444) else Color(0xFFDC2626)
    val meshColor = if (isDark) Color(0xFF94A3B8).copy(alpha = 0.28f) else Color(0xFF64748B).copy(alpha = 0.25f)
    val goalieSilhouette = if (isDark) Color(0xFF334155).copy(alpha = 0.45f) else Color(0xFF94A3B8).copy(alpha = 0.30f)
    val isGoal = event.type == PlayEventType.GOAL || event.effectiveOutcome == ShotOutcome.GOAL
    val accent = when {
        isGoal -> Color(0xFFFACC15)
        !target.isOnNet -> Color(0xFFFB923C)
        else -> if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "GOAL CAGE IMPACT • ${target.zoneLabel.uppercase()}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.ExtraBold,
                color = if (isGoal) Color(0xFFD97706) else MaterialTheme.colorScheme.primary
            )
            val meta = buildString {
                event.shotSpeedKmh?.let { append("%.0f km/h".format(it)) }
                if (event.screeningPlayerCount > 0) {
                    if (isNotEmpty()) append(" • ")
                    append("Screened")
                }
            }
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.65f)
                .clip(RoundedCornerShape(16.dp))
        ) {
            val w = size.width
            val h = size.height

            // Background rink wall + ice surface
            drawRect(color = iceBg, size = size)
            val iceTop = h * 0.78f
            drawRect(
                color = if (isDark) Color(0xFF1E293B) else Color(0xFFDBEAFE),
                topLeft = Offset(0f, iceTop),
                size = Size(w, h - iceTop)
            )

            // Goal cage frame bounds (leaving margins on left, right, and top for off-target surround)
            val cageLeft = w * 0.16f
            val cageRight = w * 0.84f
            val cageTop = h * 0.22f
            val cageBottom = iceTop
            val cageW = cageRight - cageLeft
            val cageH = cageBottom - cageTop

            drawGoalCageFrame(
                cageLeft = cageLeft,
                cageTop = cageTop,
                cageW = cageW,
                cageH = cageH,
                postRed = postRed,
                meshColor = meshColor,
                goalieColor = goalieSilhouette,
                isDark = isDark
            )

            // Highlight exact target zone box
            val targetRect = mapCageIntervalToRect(target, cageLeft, cageTop, cageW, cageH, w, h)
            val highlightAlpha = (0.18f + impactPulse * 0.28f).coerceIn(0f, 0.55f)
            drawRoundRect(
                color = accent.copy(alpha = highlightAlpha),
                topLeft = targetRect.first,
                size = targetRect.second,
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            )
            drawRoundRect(
                color = accent.copy(alpha = 0.85f),
                topLeft = targetRect.first,
                size = targetRect.second,
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                style = Stroke(width = 2.dp.toPx())
            )

            // Puck flying from foreground perspective (bottom-center) into exact target center
            val impactCenter = Offset(
                targetRect.first.x + targetRect.second.width / 2f,
                targetRect.first.y + targetRect.second.height / 2f
            )
            val startPos = Offset(w * 0.5f, h * 0.94f)
            val t = puckProgress.coerceIn(0f, 1f)
            val curPos = Offset(
                startPos.x + (impactCenter.x - startPos.x) * t,
                startPos.y + (impactCenter.y - startPos.y) * t
            )

            // Motion trail
            if (t > 0.05f) {
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, accent.copy(alpha = 0.8f)),
                        start = startPos,
                        end = curPos
                    ),
                    start = startPos,
                    end = curPos,
                    strokeWidth = (4.dp.toPx() * (1.2f - 0.5f * t)),
                    cap = StrokeCap.Round
                )
            }

            // Impact burst rings when puck hits zone
            if (impactPulse > 0.01f) {
                val maxR = if (isGoal) 30.dp.toPx() else 22.dp.toPx()
                drawCircle(
                    color = accent.copy(alpha = (1f - impactPulse) * 0.7f),
                    radius = 8.dp.toPx() + maxR * impactPulse,
                    center = impactCenter,
                    style = Stroke(width = 2.5.dp.toPx())
                )
                if (isGoal) {
                    // Goal lamp glow above crossbar
                    val lampCenter = Offset(w * 0.5f, cageTop * 0.45f)
                    drawCircle(
                        color = Color(0xFFEF4444).copy(alpha = 0.45f * impactPulse),
                        radius = 18.dp.toPx(),
                        center = lampCenter
                    )
                    drawCircle(
                        color = Color(0xFFEF4444),
                        radius = 7.dp.toPx(),
                        center = lampCenter
                    )
                }
            }

            // Perspective-scaled hockey puck
            val puckRadius = (11.dp.toPx() * (1.55f - 0.7f * t)).coerceAtLeast(6.dp.toPx())
            drawCircle(
                color = Color(0xFF0F172A),
                radius = puckRadius,
                center = curPos
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.9f),
                radius = puckRadius,
                center = curPos,
                style = Stroke(width = 1.6.dp.toPx())
            )
        }
    }
}

/**
 * Game-Wide 3x2 On-Net + 3 Off-Target Goal-Cage Zone Heatmap (Norwegian EHL).
 * Tapping any zone filters or highlights shots in that zone.
 */
@Composable
fun GoalCageHeatmapCanvas(
    events: List<PlayByPlayEvent>,
    selectedZoneLabel: String?,
    onSelectZone: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val iceBg = if (isDark) Color(0xFF0F1B29) else Color(0xFFEFF6FF)
    val postRed = if (isDark) Color(0xFFEF4444) else Color(0xFFDC2626)
    val meshColor = if (isDark) Color(0xFF94A3B8).copy(alpha = 0.22f) else Color(0xFF64748B).copy(alpha = 0.22f)
    val goalieSilhouette = if (isDark) Color(0xFF334155).copy(alpha = 0.35f) else Color(0xFF94A3B8).copy(alpha = 0.22f)

    data class CellStat(val label: String, val goals: Int, val total: Int, val isOnNet: Boolean)

    val byZone = events
        .filter { it.goalCageTarget != null }
        .groupBy { it.goalCageTarget!!.zoneLabel }
        .mapValues { (label, list) ->
            CellStat(
                label = label,
                goals = list.count { it.type == PlayEventType.GOAL || it.effectiveOutcome == ShotOutcome.GOAL },
                total = list.size,
                isOnNet = list.first().goalCageTarget!!.isOnNet
            )
        }
    val unclassifiedGoals = events.count {
        (it.type == PlayEventType.GOAL || it.effectiveOutcome == ShotOutcome.GOAL) && it.goalCageTarget == null
    }
    val maxCellTotal = (byZone.values.maxOfOrNull { it.total } ?: 1).coerceAtLeast(1)

    val onNetCells = listOf(
        Triple("Top Left", 0, 0), Triple("Top Center", 1, 0), Triple("Top Right", 2, 0),
        Triple("Low Left", 0, 1), Triple("Low Center", 1, 1), Triple("Low Right", 2, 1)
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "GOAL-CAGE ZONE HEATMAP (3×2 + MISSES)",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            if (unclassifiedGoals > 0) {
                Text(
                    text = "$unclassifiedGoals crease/unclassified G",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.65f)
                .clip(RoundedCornerShape(16.dp))
                .pointerInput(selectedZoneLabel) {
                    detectTapGestures { tap ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val cageLeft = w * 0.16f
                        val cageRight = w * 0.84f
                        val cageTop = h * 0.22f
                        val cageBottom = h * 0.80f
                        val tapped = when {
                            tap.y < cageTop -> "Over Crossbar"
                            tap.x < cageLeft -> "Wide Left"
                            tap.x > cageRight -> "Wide Right"
                            tap.y <= cageBottom -> {
                                val col = (((tap.x - cageLeft) / (cageRight - cageLeft)) * 3f).toInt().coerceIn(0, 2)
                                val row = if (tap.y < (cageTop + cageBottom) / 2f) 0 else 1
                                onNetCells.firstOrNull { it.second == col && it.third == row }?.first
                            }
                            else -> null
                        }
                        onSelectZone(if (tapped == selectedZoneLabel) null else tapped)
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val cageLeft = w * 0.16f
            val cageRight = w * 0.84f
            val cageTop = h * 0.22f
            val cageBottom = h * 0.80f
            val cageW = cageRight - cageLeft
            val cageH = cageBottom - cageTop

            drawRect(color = iceBg, size = size)
            drawRect(
                color = if (isDark) Color(0xFF1E293B) else Color(0xFFDBEAFE),
                topLeft = Offset(0f, cageBottom),
                size = Size(w, h - cageBottom)
            )

            // Draw 3 Off-Target Surround Zones (Wide Left, Wide Right, Over Crossbar)
            val missZones = listOf(
                Triple("Wide Left", Offset(4.dp.toPx(), cageTop), Size(cageLeft - 8.dp.toPx(), cageH)),
                Triple("Wide Right", Offset(cageRight + 4.dp.toPx(), cageTop), Size(w - cageRight - 8.dp.toPx(), cageH)),
                Triple("Over Crossbar", Offset(cageLeft, 4.dp.toPx()), Size(cageW, cageTop - 8.dp.toPx()))
            )
            val textPaint = android.graphics.Paint().apply {
                isAntiAlias = true
                textAlign = android.graphics.Paint.Align.CENTER
                textSize = 11.dp.toPx()
                isFakeBoldText = true
                color = if (isDark) android.graphics.Color.WHITE else android.graphics.Color.parseColor("#0F172A")
            }
            val subPaint = android.graphics.Paint().apply {
                isAntiAlias = true
                textAlign = android.graphics.Paint.Align.CENTER
                textSize = 9.5.dp.toPx()
                color = if (isDark) android.graphics.Color.parseColor("#CBD5E1") else android.graphics.Color.parseColor("#475569")
            }

            missZones.forEach { (label, topLeft, sz) ->
                val stat = byZone[label]
                val intensity = ((stat?.total ?: 0).toFloat() / maxCellTotal).coerceIn(0f, 1f)
                val isSelected = selectedZoneLabel == label
                drawRoundRect(
                    color = Color(0xFFFB923C).copy(alpha = if (stat != null && stat.total > 0) 0.12f + intensity * 0.28f else 0.04f),
                    topLeft = topLeft,
                    size = sz,
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
                if (isSelected) {
                    drawRoundRect(
                        color = Color(0xFFFACC15),
                        topLeft = topLeft,
                        size = sz,
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
                val cx = topLeft.x + sz.width / 2f
                val cy = topLeft.y + sz.height / 2f
                drawContext.canvas.nativeCanvas.drawText(
                    "${stat?.total ?: 0}",
                    cx,
                    cy + 2.dp.toPx(),
                    textPaint
                )
                drawContext.canvas.nativeCanvas.drawText(
                    if (label == "Over Crossbar") "High" else "Wide",
                    cx,
                    cy + 13.dp.toPx(),
                    subPaint
                )
            }

            drawGoalCageFrame(
                cageLeft = cageLeft,
                cageTop = cageTop,
                cageW = cageW,
                cageH = cageH,
                postRed = postRed,
                meshColor = meshColor,
                goalieColor = goalieSilhouette,
                isDark = isDark
            )

            // Draw 3x2 On-Net Heatmap Cells
            val cellW = cageW / 3f
            val cellH = cageH / 2f
            onNetCells.forEach { (label, col, row) ->
                val stat = byZone[label]
                val left = cageLeft + col * cellW
                val top = cageTop + row * cellH
                val intensity = ((stat?.total ?: 0).toFloat() / maxCellTotal).coerceIn(0f, 1f)
                val hasGoals = (stat?.goals ?: 0) > 0
                val fillColor = if (hasGoals) Color(0xFF22C55E) else Color(0xFF38BDF8)
                val isSelected = selectedZoneLabel == label

                drawRect(
                    color = fillColor.copy(alpha = if ((stat?.total ?: 0) > 0) 0.14f + intensity * 0.42f else 0.04f),
                    topLeft = Offset(left + 2f, top + 2f),
                    size = Size(cellW - 4f, cellH - 4f)
                )
                drawRect(
                    color = if (isSelected) Color(0xFFFACC15) else Color.White.copy(alpha = 0.25f),
                    topLeft = Offset(left + 2f, top + 2f),
                    size = Size(cellW - 4f, cellH - 4f),
                    style = Stroke(width = if (isSelected) 2.5.dp.toPx() else 1.dp.toPx())
                )

                val cx = left + cellW / 2f
                val cy = top + cellH / 2f
                val g = stat?.goals ?: 0
                val tot = stat?.total ?: 0
                val pct = if (tot > 0) (g * 100 / tot) else 0
                drawContext.canvas.nativeCanvas.drawText(
                    "${g}G / ${tot}S",
                    cx,
                    cy,
                    textPaint
                )
                drawContext.canvas.nativeCanvas.drawText(
                    if (tot > 0) "$pct%" else "—",
                    cx,
                    cy + 13.dp.toPx(),
                    subPaint
                )
            }
        }

        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF22C55E)))
                Spacer(Modifier.width(4.dp))
                Text("Goals scored", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF38BDF8)))
                Spacer(Modifier.width(4.dp))
                Text("Saves only", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = if (selectedZoneLabel != null) "Tap to clear filter" else "Tap a zone to filter",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun DrawScope.drawGoalCageFrame(
    cageLeft: Float,
    cageTop: Float,
    cageW: Float,
    cageH: Float,
    postRed: Color,
    meshColor: Color,
    goalieColor: Color,
    isDark: Boolean
) {
    // Subtle inner net depth backdrop
    drawRect(
        color = if (isDark) Color(0xFF0B1320).copy(alpha = 0.65f) else Color.White.copy(alpha = 0.72f),
        topLeft = Offset(cageLeft, cageTop),
        size = Size(cageW, cageH)
    )

    // Cross-hatched net mesh lines
    val step = 12.dp.toPx()
    var x = cageLeft + step
    while (x < cageLeft + cageW) {
        drawLine(meshColor, Offset(x, cageTop), Offset(x, cageTop + cageH), strokeWidth = 1f)
        x += step
    }
    var y = cageTop + step
    while (y < cageTop + cageH) {
        drawLine(meshColor, Offset(cageLeft, y), Offset(cageLeft + cageW, y), strokeWidth = 1f)
        y += step
    }

    // Subtle goalie stance silhouette in center
    val cx = cageLeft + cageW / 2f
    val bottom = cageTop + cageH
    drawCircle(goalieColor, radius = cageH * 0.14f, center = Offset(cx, cageTop + cageH * 0.34f))
    val torsoPath = Path().apply {
        moveTo(cx - cageW * 0.14f, cageTop + cageH * 0.48f)
        lineTo(cx + cageW * 0.14f, cageTop + cageH * 0.48f)
        lineTo(cx + cageW * 0.20f, bottom)
        lineTo(cx - cageW * 0.20f, bottom)
        close()
    }
    drawPath(torsoPath, color = goalieColor)

    // Red steel goal posts & crossbar
    val postWidth = 4.5.dp.toPx()
    drawLine(postRed, Offset(cageLeft, bottom), Offset(cageLeft, cageTop), strokeWidth = postWidth, cap = StrokeCap.Round)
    drawLine(postRed, Offset(cageLeft + cageW, bottom), Offset(cageLeft + cageW, cageTop), strokeWidth = postWidth, cap = StrokeCap.Round)
    drawLine(postRed, Offset(cageLeft, cageTop), Offset(cageLeft + cageW, cageTop), strokeWidth = postWidth, cap = StrokeCap.Round)
}

private fun mapCageIntervalToRect(
    target: GoalCageTarget,
    cageLeft: Float,
    cageTop: Float,
    cageW: Float,
    cageH: Float,
    canvasW: Float,
    canvasH: Float
): Pair<Offset, Size> {
    if (!target.isOnNet) {
        return when (target.zoneLabel) {
            "Wide Left" -> Offset(6f, cageTop) to Size((cageLeft - 12f).coerceAtLeast(16f), cageH)
            "Wide Right" -> Offset(cageLeft + cageW + 6f, cageTop) to Size((canvasW - cageLeft - cageW - 12f).coerceAtLeast(16f), cageH)
            else -> Offset(cageLeft, 6f) to Size(cageW, (cageTop - 12f).coerceAtLeast(16f))
        }
    }
    // Map horizontal [-1, 1] -> [cageLeft, cageLeft + cageW], vertical [0, 1] -> [bottom, top]
    val x0 = cageLeft + ((target.hMin + 1f) / 2f).coerceIn(0f, 1f) * cageW
    val x1 = cageLeft + ((target.hMax + 1f) / 2f).coerceIn(0f, 1f) * cageW
    val yBottom = cageTop + (1f - target.vMin.coerceIn(0f, 1f)) * cageH
    val yTop = cageTop + (1f - target.vMax.coerceIn(0f, 1f)) * cageH
    return Offset(x0, yTop) to Size((x1 - x0).coerceAtLeast(16f), (yBottom - yTop).coerceAtLeast(16f))
}
