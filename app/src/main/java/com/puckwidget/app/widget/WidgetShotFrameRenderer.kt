package com.puckwidget.app.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.puckwidget.app.domain.NormalizedRinkPoint
import com.puckwidget.app.domain.RinkCoordinateMapper
import com.puckwidget.app.domain.RinkGeometry
import com.puckwidget.app.domain.StoryboardFrameSpec
import com.puckwidget.app.domain.WidgetShotStoryboard
import com.puckwidget.app.domain.model.GoalCageTarget
import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.PlayEventType
import com.puckwidget.app.domain.model.RinkStandard
import com.puckwidget.app.domain.model.ShotOutcome
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure Android [Canvas] renderer that produces lightweight [Bitmap.Config.RGB_565] bitmaps
 * for [LiveShotWidget]'s native ViewFlipper animations, static shot maps, and verified
 * 2D Goal-Cage landing & zone heatmap panels.
 */
object WidgetShotFrameRenderer {

    private val ICE_BG_DARK = Color.parseColor("#0D1826")
    private val ICE_SURFACE_DARK = Color.parseColor("#132336")
    private val ICE_BOARD_DARK = Color.parseColor("#3B5570")
    private val ICE_BG_LIGHT = Color.parseColor("#E8F2FC")
    private val ICE_SURFACE_LIGHT = Color.parseColor("#F5FAFF")
    private val ICE_BOARD_LIGHT = Color.parseColor("#64748B")

    private val RED_LINE = Color.parseColor("#DC2626")
    private val BLUE_LINE = Color.parseColor("#2563EB")
    private val CREASE_FILL_DARK = Color.parseColor("#381D4ED8")
    private val CREASE_FILL_LIGHT = Color.parseColor("#353B82F6")

    private val COLOR_GOAL = Color.parseColor("#FACC15")
    private val COLOR_SAVED = Color.parseColor("#38BDF8")
    private val COLOR_POST = Color.parseColor("#F59E0B")
    private val COLOR_BLOCKED = Color.parseColor("#FB923C")
    private val COLOR_WIDE = Color.parseColor("#94A3B8")

    private val COLOR_HOME = Color.parseColor("#38BDF8")
    private val COLOR_AWAY = Color.parseColor("#F43F5E")

    /**
     * Renders all 6 storyboard keyframes for [featuredShot] into compact RGB_565 bitmaps.
     */
    fun renderAnimatedShotFrames(
        featuredShot: PlayByPlayEvent,
        allShots: List<PlayByPlayEvent>,
        rinkStandard: RinkStandard,
        homeTeamCode: String,
        awayTeamCode: String,
        widthPx: Int,
        heightPx: Int,
        isDark: Boolean = true,
        auxWidthPx: Int = 0,
        auxHeightPx: Int = 0
    ): List<Bitmap> {
        val (safeW, safeH) = WidgetShotStoryboard.safeFrameDimensions(
            requestedWidthPx = widthPx,
            requestedHeightPx = heightPx,
            frameCount = WidgetShotStoryboard.FRAME_COUNT,
            auxWidthPx = auxWidthPx,
            auxHeightPx = auxHeightPx
        )
        val specs = WidgetShotStoryboard.buildStoryboard(featuredShot)
        return specs.map { spec ->
            if (spec.isGoalCageView && featuredShot.goalCageTarget != null) {
                renderGoalCageLandingBitmap(
                    event = featuredShot,
                    widthPx = safeW,
                    heightPx = safeH,
                    impactPulse = spec.impactPulse,
                    isDark = isDark
                )
            } else {
                renderRinkFrame(
                    featuredShot = featuredShot,
                    allShots = allShots,
                    rinkStandard = rinkStandard,
                    homeTeamCode = homeTeamCode,
                    awayTeamCode = awayTeamCode,
                    spec = spec,
                    widthPx = safeW,
                    heightPx = safeH,
                    isDark = isDark
                )
            }
        }
    }

    /**
     * Renders a crisp paused static Full Shot Map showing all shots color-coded by outcome
     * with [featuredShot] highlighted.
     */
    fun renderStaticShotMapBitmap(
        featuredShot: PlayByPlayEvent?,
        allShots: List<PlayByPlayEvent>,
        rinkStandard: RinkStandard,
        homeTeamCode: String,
        awayTeamCode: String,
        widthPx: Int,
        heightPx: Int,
        isDark: Boolean = true
    ): Bitmap {
        val w = widthPx.coerceIn(140, 360)
        val h = heightPx.coerceIn(70, 200)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        val geometry = RinkGeometry.forStandard(rinkStandard)

        canvas.drawColor(if (isDark) ICE_BG_DARK else ICE_BG_LIGHT)
        val rinkRect = computeRinkRect(w.toFloat(), h.toFloat(), geometry.aspectRatio, pad = 4f)
        drawRinkSurface(canvas, rinkRect, geometry, homeTeamCode, awayTeamCode, isDark)

        // Draw all shots
        for (shot in allShots) {
            val pt = RinkCoordinateMapper.resolveEventPoint(shot) ?: continue
            val isSelected = featuredShot != null && shot.id == featuredShot.id
            drawShotMarker(
                canvas = canvas,
                rinkRect = rinkRect,
                pt = pt,
                event = shot,
                radius = if (isSelected) 5.5f else 3.2f,
                alpha = if (isSelected) 255 else 185,
                highlightRing = isSelected
            )
        }

        // Draw trajectory line for featured shot
        if (featuredShot != null) {
            val startPt = RinkCoordinateMapper.resolveEventPoint(featuredShot)
            if (startPt != null) {
                val endPt = targetNetPoint(featuredShot, geometry)
                val sx = rinkRect.left + startPt.xFraction * rinkRect.width()
                val sy = rinkRect.top + startPt.yFraction * rinkRect.height()
                val ex = rinkRect.left + endPt.xFraction * rinkRect.width()
                val ey = rinkRect.top + endPt.yFraction * rinkRect.height()
                val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = outcomeColor(featuredShot)
                    strokeWidth = 2.2f
                    style = Paint.Style.STROKE
                    pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
                }
                canvas.drawLine(sx, sy, ex, ey, linePaint)
            }
        }
        return bitmap
    }

    /**
     * Renders an empty/preview rink (used for upcoming game countdown or zero-shot states).
     */
    fun renderEmptyRinkBitmap(
        rinkStandard: RinkStandard,
        homeTeamCode: String,
        awayTeamCode: String,
        statusBanner: String,
        widthPx: Int,
        heightPx: Int,
        isDark: Boolean = true
    ): Bitmap {
        val w = widthPx.coerceIn(140, 320)
        val h = heightPx.coerceIn(70, 170)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        val geometry = RinkGeometry.forStandard(rinkStandard)

        canvas.drawColor(if (isDark) ICE_BG_DARK else ICE_BG_LIGHT)
        val rinkRect = computeRinkRect(w.toFloat(), h.toFloat(), geometry.aspectRatio, pad = 4f)
        drawRinkSurface(canvas, rinkRect, geometry, homeTeamCode, awayTeamCode, isDark)
        drawCenterPillBanner(canvas, w.toFloat(), h.toFloat(), statusBanner, Color.parseColor("#38BDF8"), isDark)
        return bitmap
    }

    /**
     * Renders the front-facing 1.5:1 Goal Cage with verified 2D [GoalCageTarget] strike point.
     * ONLY call when [event.goalCageTarget] != null.
     */
    fun renderGoalCageLandingBitmap(
        event: PlayByPlayEvent,
        widthPx: Int,
        heightPx: Int,
        impactPulse: Float = 0.9f,
        isDark: Boolean = true
    ): Bitmap {
        val w = widthPx.coerceIn(110, 320)
        val h = heightPx.coerceIn(70, 180)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        val wf = w.toFloat()
        val hf = h.toFloat()

        // Background arena wall + ice floor
        canvas.drawColor(if (isDark) ICE_BG_DARK else ICE_BG_LIGHT)
        val iceTop = hf * 0.78f
        val icePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) Color.parseColor("#1B2D42") else Color.parseColor("#D5E7FA")
        }
        canvas.drawRect(0f, iceTop, wf, hf, icePaint)

        // Goal cage bounds leaving space on left/right/top for off-target shots
        val cageLeft = wf * 0.17f
        val cageRight = wf * 0.83f
        val cageTop = hf * 0.24f
        val cageBottom = iceTop
        val cageW = cageRight - cageLeft
        val cageH = cageBottom - cageTop

        drawGoalCageFrame(canvas, cageLeft, cageTop, cageW, cageH, isDark)

        val target = event.goalCageTarget
        val accent = outcomeColor(event)
        if (target != null) {
            val cellRect = mapCageIntervalToRect(target, cageLeft, cageTop, cageW, cageH, wf, hf)

            // Highlight target zone
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent
                alpha = (60 + (impactPulse * 75)).toInt().coerceIn(40, 145)
            }
            canvas.drawRoundRect(cellRect, 5f, 5f, fillPaint)

            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            canvas.drawRoundRect(cellRect, 5f, 5f, strokePaint)

            val cx = cellRect.centerX()
            val cy = cellRect.centerY()

            // Expanding impact ripple
            val rippleRadius = min(cageW, cageH) * (0.14f + impactPulse * 0.14f)
            val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent
                style = Paint.Style.STROKE
                strokeWidth = 2.2f
                alpha = (220 - impactPulse * 95).toInt().coerceIn(70, 220)
            }
            canvas.drawCircle(cx, cy, rippleRadius, ripplePaint)

            // Puck marker
            val puckRadius = (min(wf, hf) * 0.055f).coerceIn(4.5f, 8.5f)
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent
                alpha = 180
            }
            canvas.drawCircle(cx, cy, puckRadius * 1.45f, glowPaint)

            val puckPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
            }
            canvas.drawCircle(cx, cy, puckRadius, puckPaint)

            val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = 1.4f
            }
            canvas.drawCircle(cx, cy, puckRadius, rimPaint)

            // Top header bar: landing zone + optional speed
            val topLabel = buildString {
                append(outcomeShortBadge(event))
                append(" • ")
                append(target.zoneLabel.uppercase())
                event.shotSpeedKmh?.let { append(" • %.0f km/h".format(it)) }
            }
            drawTopStripLabel(canvas, wf, topLabel, accent, isDark)

            // Bottom shooter caption on ice floor
            val shooterCaption = buildShooterLabel(event)
            if (shooterCaption.isNotBlank()) {
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (isDark) Color.parseColor("#E2E8F0") else Color.parseColor("#0F172A")
                    textSize = (hf * 0.095f).coerceIn(9f, 13f)
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(shooterCaption, wf / 2f, iceTop + (hf - iceTop) * 0.68f, textPaint)
            }
        }
        return bitmap
    }

    /**
     * Renders a compact 3×2 + off-target Goal-Cage Zone Heatmap for Tier 4 (4×4 / 5×5) widgets
     * when the game has verified [GoalCageTarget] shots (e.g., Norwegian EHL).
     */
    fun renderGoalCageHeatmapBitmap(
        shots: List<PlayByPlayEvent>,
        widthPx: Int,
        heightPx: Int,
        isDark: Boolean = true
    ): Bitmap {
        val w = widthPx.coerceIn(110, 200)
        val h = heightPx.coerceIn(70, 120)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        val wf = w.toFloat()
        val hf = h.toFloat()

        canvas.drawColor(if (isDark) ICE_BG_DARK else ICE_BG_LIGHT)
        val iceTop = hf * 0.80f
        val cageLeft = wf * 0.14f
        val cageRight = wf * 0.86f
        val cageTop = hf * 0.22f
        val cageH = iceTop - cageTop
        val cageW = cageRight - cageLeft

        drawGoalCageFrame(canvas, cageLeft, cageTop, cageW, cageH, isDark)

        val cageShots = shots.filter { it.goalCageTarget != null }
        val zoneCounts = mutableMapOf<String, Pair<Int, Int>>() // label -> (total, goals)
        for (shot in cageShots) {
            val label = shot.goalCageTarget?.zoneLabel ?: continue
            val (t, g) = zoneCounts[label] ?: (0 to 0)
            val isGoal = shot.type == PlayEventType.GOAL || shot.effectiveOutcome == ShotOutcome.GOAL
            zoneCounts[label] = (t + 1) to (g + if (isGoal) 1 else 0)
        }
        val maxCount = (zoneCounts.values.maxOfOrNull { it.first } ?: 1).coerceAtLeast(1)

        // Draw 3x2 on-net cells
        val colW = cageW / 3f
        val rowH = cageH / 2f
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) Color.WHITE else Color.parseColor("#0F172A")
            textSize = (hf * 0.105f).coerceIn(8.5f, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        // Group shots into 3x2 grid by centerH and centerV
        val gridCounts = Array(2) { IntArray(3) }
        val gridGoals = Array(2) { IntArray(3) }
        var offNetCount = 0
        for (shot in cageShots) {
            val target = shot.goalCageTarget ?: continue
            if (!target.isOnNet) {
                offNetCount++
                continue
            }
            val col = when {
                target.centerH < -0.33f -> 0
                target.centerH > 0.33f -> 2
                else -> 1
            }
            val row = if (target.centerV >= 0.5f) 0 else 1
            gridCounts[row][col]++
            if (shot.type == PlayEventType.GOAL || shot.effectiveOutcome == ShotOutcome.GOAL) {
                gridGoals[row][col]++
            }
        }
        val gridMax = gridCounts.maxOf { it.maxOrNull() ?: 0 }.coerceAtLeast(1)

        for (r in 0..1) {
            for (c in 0..2) {
                val count = gridCounts[r][c]
                if (count > 0) {
                    val intensity = (count.toFloat() / gridMax.toFloat()).coerceIn(0.2f, 1f)
                    val hasGoal = gridGoals[r][c] > 0
                    val cellColor = if (hasGoal) COLOR_GOAL else COLOR_SAVED
                    val rect = RectF(
                        cageLeft + c * colW + 2f,
                        cageTop + r * rowH + 2f,
                        cageLeft + (c + 1) * colW - 2f,
                        cageTop + (r + 1) * rowH - 2f
                    )
                    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = cellColor
                        alpha = (55 + intensity * 140).toInt().coerceIn(55, 200)
                    }
                    canvas.drawRoundRect(rect, 3f, 3f, fill)
                    val txt = if (hasGoal) "$count (${gridGoals[r][c]}G)" else "$count"
                    canvas.drawText(txt, rect.centerX(), rect.centerY() + labelPaint.textSize * 0.35f, labelPaint)
                }
            }
        }

        val header = if (offNetCount > 0) "NET ZONES • $offNetCount MISS" else "GOAL CAGE ZONES"
        drawTopStripLabel(canvas, wf, header, COLOR_SAVED, isDark)
        return bitmap
    }

    private fun renderRinkFrame(
        featuredShot: PlayByPlayEvent,
        allShots: List<PlayByPlayEvent>,
        rinkStandard: RinkStandard,
        homeTeamCode: String,
        awayTeamCode: String,
        spec: StoryboardFrameSpec,
        widthPx: Int,
        heightPx: Int,
        isDark: Boolean
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        val wf = widthPx.toFloat()
        val hf = heightPx.toFloat()
        val geometry = RinkGeometry.forStandard(rinkStandard)

        canvas.drawColor(if (isDark) ICE_BG_DARK else ICE_BG_LIGHT)
        val rinkRect = computeRinkRect(wf, hf, geometry.aspectRatio, pad = 4f)

        val startPt = RinkCoordinateMapper.resolveEventPoint(featuredShot)
            ?: NormalizedRinkPoint(if (featuredShot.isHomeTeam) 0.72f else 0.28f, 0.5f)
        val endPt = targetNetPoint(featuredShot, geometry)

        // Camera pivot zooms smoothly toward the attacking goal crease
        val focusXFrac = lerp(0.5f, if (featuredShot.isHomeTeam) 0.87f else 0.13f, ((spec.cameraZoom - 1f) / 1.35f).coerceIn(0f, 1f))
        val focusYFrac = lerp(0.5f, endPt.yFraction * 0.65f + startPt.yFraction * 0.35f, ((spec.cameraZoom - 1f) / 1.35f).coerceIn(0f, 1f))
        val pivotX = rinkRect.left + focusXFrac * rinkRect.width()
        val pivotY = rinkRect.top + focusYFrac * rinkRect.height()

        canvas.save()
        if (spec.cameraZoom > 1.01f) {
            // Translate pivot toward center while zooming
            val cx = wf / 2f
            val cy = hf / 2f
            canvas.translate(cx - pivotX * spec.cameraZoom, cy - pivotY * spec.cameraZoom)
            canvas.scale(spec.cameraZoom, spec.cameraZoom)
        }

        drawRinkSurface(canvas, rinkRect, geometry, homeTeamCode, awayTeamCode, isDark)

        // Muted background shots for context (faded further as camera zooms in)
        val bgAlpha = (140 - ((spec.cameraZoom - 1f) * 60f)).toInt().coerceIn(45, 140)
        for (shot in allShots) {
            if (shot.id == featuredShot.id) continue
            val pt = RinkCoordinateMapper.resolveEventPoint(shot) ?: continue
            drawShotMarker(
                canvas = canvas,
                rinkRect = rinkRect,
                pt = pt,
                event = shot,
                radius = 2.6f,
                alpha = bgAlpha,
                highlightRing = false
            )
        }

        // Optional 12-player shot-moment tracking positions (Liiga / NHL)
        if (featuredShot.shotPlayerPositions.isNotEmpty()) {
            for (pos in featuredShot.shotPlayerPositions) {
                val px = rinkRect.left + pos.xFraction * rinkRect.width()
                val py = rinkRect.top + pos.yFraction * rinkRect.height()
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (pos.isHomeTeam) COLOR_HOME else COLOR_AWAY
                    alpha = if (pos.isGoalie) 235 else 175
                }
                canvas.drawCircle(px, py, if (pos.isGoalie) 3.4f else 2.5f, dotPaint)
            }
        }

        val sx = rinkRect.left + startPt.xFraction * rinkRect.width()
        val sy = rinkRect.top + startPt.yFraction * rinkRect.height()
        val ex = rinkRect.left + endPt.xFraction * rinkRect.width()
        val ey = rinkRect.top + endPt.yFraction * rinkRect.height()
        val accent = outcomeColor(featuredShot)

        // Release point marker
        val originRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.STROKE
            strokeWidth = if (spec.index == 0) 2.4f else 1.5f
            alpha = if (spec.index == 0) 255 else 185
        }
        canvas.drawCircle(sx, sy, if (spec.index == 0) 9.5f else 4.5f, originRing)
        val originDot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            alpha = 240
        }
        canvas.drawCircle(sx, sy, if (spec.index == 0) 4.2f else 3.2f, originDot)

        // Dashed trajectory preview (Frame 0) or full-rink recap line (Frame 5)
        if (spec.showFullTrajectoryLine) {
            val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent
                alpha = if (spec.index == 0) 150 else 225
                strokeWidth = if (spec.index == 0) 1.6f else 2.4f
                style = Paint.Style.STROKE
                if (spec.index == 0) {
                    pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
                }
            }
            canvas.drawLine(sx, sy, ex, ey, guidePaint)
        }

        // Puck flight trail + glowing puck
        val curX = lerp(sx, ex, spec.puckProgress)
        val curY = lerp(sy, ey, spec.puckProgress)
        if (spec.puckProgress > 0.02f) {
            val trailStartT = (spec.puckProgress - 0.45f).coerceAtLeast(0f)
            val tx = lerp(sx, ex, trailStartT)
            val ty = lerp(sy, ey, trailStartT)
            val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                strokeWidth = 3.2f
                strokeCap = Paint.Cap.ROUND
                shader = LinearGradient(
                    tx, ty, curX, curY,
                    Color.argb(40, Color.red(accent), Color.green(accent), Color.blue(accent)),
                    accent,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawLine(tx, ty, curX, curY, trailPaint)

            // Glowing puck
            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent
                alpha = 200
            }
            canvas.drawCircle(curX, curY, 5.0f, haloPaint)

            val puckCore = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0B1117")
            }
            canvas.drawCircle(curX, curY, 3.0f, puckCore)

            val puckRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = 1.0f
            }
            canvas.drawCircle(curX, curY, 3.0f, puckRim)
        }

        // Crease impact starburst / shockwave
        if (spec.impactPulse > 0.05f) {
            drawImpactEffect(canvas, ex, ey, featuredShot.effectiveOutcome, accent, spec.impactPulse)
        }

        canvas.restore()

        // Overlay HUD pills (drawn in screen space after camera restore so text is always crisp)
        if (spec.showOutcomeBanner) {
            val badgeText = buildString {
                append(outcomeShortBadge(featuredShot))
                val shooter = buildShooterLabel(featuredShot)
                if (shooter.isNotBlank()) {
                    append(" • ")
                    append(shooter)
                }
            }
            drawTopStripLabel(canvas, wf, badgeText, accent, isDark)
        } else if (spec.index == 0) {
            val releaseTag = buildString {
                append(featuredShot.periodLabel())
                if (featuredShot.clock.isNotBlank()) append(" ${featuredShot.clock}")
                featuredShot.jerseyNumber?.takeIf { it.isNotBlank() }?.let { append(" • #$it") }
            }
            if (releaseTag.isNotBlank()) {
                drawTopStripLabel(canvas, wf, releaseTag, accent, isDark)
            }
        }

        return bitmap
    }

    private fun drawRinkSurface(
        canvas: Canvas,
        rink: RectF,
        geometry: RinkGeometry,
        homeTeamCode: String,
        awayTeamCode: String,
        isDark: Boolean
    ) {
        val cornerR = rink.height() * geometry.cornerRadiusFrac

        // Ice fill
        val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) ICE_SURFACE_DARK else ICE_SURFACE_LIGHT
        }
        canvas.drawRoundRect(rink, cornerR, cornerR, surfacePaint)

        // Clip interior markings to rink boards
        canvas.save()
        val clipPath = Path().apply {
            addRoundRect(rink, cornerR, cornerR, Path.Direction.CW)
        }
        canvas.clipPath(clipPath)

        val leftGoalX = rink.left + geometry.leftGoalXFrac * rink.width()
        val rightGoalX = rink.left + geometry.rightGoalXFrac * rink.width()
        val leftBlueX = rink.left + geometry.leftBlueXFrac * rink.width()
        val rightBlueX = rink.left + geometry.rightBlueXFrac * rink.width()
        val centerX = rink.centerX()
        val centerY = rink.centerY()

        // Goal lines
        val goalLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = RED_LINE
            alpha = 155
            strokeWidth = 1.2f
        }
        canvas.drawLine(leftGoalX, rink.top, leftGoalX, rink.bottom, goalLinePaint)
        canvas.drawLine(rightGoalX, rink.top, rightGoalX, rink.bottom, goalLinePaint)

        // Blue lines
        val blueLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BLUE_LINE
            alpha = 185
            strokeWidth = 2.2f
        }
        canvas.drawLine(leftBlueX, rink.top, leftBlueX, rink.bottom, blueLinePaint)
        canvas.drawLine(rightBlueX, rink.top, rightBlueX, rink.bottom, blueLinePaint)

        // Center red line
        val centerLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = RED_LINE
            alpha = 175
            strokeWidth = 2.0f
        }
        canvas.drawLine(centerX, rink.top, centerX, rink.bottom, centerLinePaint)

        // Center faceoff circle
        val circleR = rink.height() * geometry.faceoffCircleRadiusFrac
        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BLUE_LINE
            alpha = 125
            style = Paint.Style.STROKE
            strokeWidth = 1.1f
        }
        canvas.drawCircle(centerX, centerY, circleR, circlePaint)

        // End-zone faceoff circles
        val endCirclePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = RED_LINE
            alpha = 115
            style = Paint.Style.STROKE
            strokeWidth = 1.0f
        }
        val dotDx = geometry.faceoffDotXFrac * rink.width()
        val dotDy = geometry.faceoffDotYFrac * rink.height()
        val dots = listOf(
            (rink.left + dotDx) to (rink.top + dotDy),
            (rink.left + dotDx) to (rink.bottom - dotDy),
            (rink.right - dotDx) to (rink.top + dotDy),
            (rink.right - dotDx) to (rink.bottom - dotDy)
        )
        for ((dx, dy) in dots) {
            canvas.drawCircle(dx, dy, circleR * 0.92f, endCirclePaint)
        }

        // Goal creases
        val creaseR = rink.height() * geometry.creaseRadiusFrac
        val creaseFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) CREASE_FILL_DARK else CREASE_FILL_LIGHT
        }
        val creaseStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = RED_LINE
            alpha = 160
            style = Paint.Style.STROKE
            strokeWidth = 1.0f
        }
        val leftCrease = RectF(leftGoalX - creaseR, centerY - creaseR, leftGoalX + creaseR, centerY + creaseR)
        canvas.drawArc(leftCrease, -90f, 180f, true, creaseFill)
        canvas.drawArc(leftCrease, -90f, 180f, false, creaseStroke)

        val rightCrease = RectF(rightGoalX - creaseR, centerY - creaseR, rightGoalX + creaseR, centerY + creaseR)
        canvas.drawArc(rightCrease, 90f, 180f, true, creaseFill)
        canvas.drawArc(rightCrease, 90f, 180f, false, creaseStroke)

        // Goal nets
        val netW = rink.width() * geometry.netDepthFrac
        val netHalfH = rink.height() * geometry.netHalfHeightFrac
        val netPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = RED_LINE
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
        }
        canvas.drawRect(leftGoalX - netW, centerY - netHalfH, leftGoalX, centerY + netHalfH, netPaint)
        canvas.drawRect(rightGoalX, centerY - netHalfH, rightGoalX + netW, centerY + netHalfH, netPaint)

        // Subtle team direction labels near neutral zone
        val teamLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) Color.parseColor("#6694A3B8") else Color.parseColor("#66475569")
            textSize = (rink.height() * 0.085f).coerceIn(7.5f, 11f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "← ${awayTeamCode.take(3)}",
            rink.left + rink.width() * 0.22f,
            rink.bottom - 5f,
            teamLabelPaint
        )
        canvas.drawText(
            "${homeTeamCode.take(3)} →",
            rink.left + rink.width() * 0.78f,
            rink.bottom - 5f,
            teamLabelPaint
        )

        canvas.restore()

        // Outer boards stroke
        val boardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) ICE_BOARD_DARK else ICE_BOARD_LIGHT
            style = Paint.Style.STROKE
            strokeWidth = 2.0f
        }
        canvas.drawRoundRect(rink, cornerR, cornerR, boardPaint)
    }

    private fun drawGoalCageFrame(
        canvas: Canvas,
        cageLeft: Float,
        cageTop: Float,
        cageW: Float,
        cageH: Float,
        isDark: Boolean
    ) {
        val cageRight = cageLeft + cageW
        val cageBottom = cageTop + cageH

        // Net interior shading
        val interiorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) Color.parseColor("#16263A") else Color.parseColor("#FFFFFF")
        }
        canvas.drawRect(cageLeft, cageTop, cageRight, cageBottom, interiorPaint)

        // Subtle goalie silhouette in center
        val goaliePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) Color.parseColor("#33475569") else Color.parseColor("#2664748B")
        }
        canvas.drawCircle(cageLeft + cageW * 0.5f, cageTop + cageH * 0.38f, cageH * 0.13f, goaliePaint)
        canvas.drawRoundRect(
            RectF(
                cageLeft + cageW * 0.34f,
                cageTop + cageH * 0.50f,
                cageLeft + cageW * 0.66f,
                cageBottom
            ),
            6f,
            6f,
            goaliePaint
        )

        // Net mesh grid
        val meshPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) Color.parseColor("#3894A3B8") else Color.parseColor("#3364748B")
            strokeWidth = 0.8f
        }
        val cols = 9
        for (i in 1 until cols) {
            val x = cageLeft + cageW * (i.toFloat() / cols)
            canvas.drawLine(x, cageTop, x, cageBottom, meshPaint)
        }
        val rows = 5
        for (j in 1 until rows) {
            val y = cageTop + cageH * (j.toFloat() / rows)
            canvas.drawLine(cageLeft, y, cageRight, y, meshPaint)
        }

        // 3x2 zone dividers
        val zoneGridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) Color.parseColor("#6694A3B8") else Color.parseColor("#5564748B")
            strokeWidth = 1.0f
            pathEffect = DashPathEffect(floatArrayOf(3f, 3f), 0f)
        }
        canvas.drawLine(cageLeft + cageW / 3f, cageTop, cageLeft + cageW / 3f, cageBottom, zoneGridPaint)
        canvas.drawLine(cageLeft + cageW * 2f / 3f, cageTop, cageLeft + cageW * 2f / 3f, cageBottom, zoneGridPaint)
        canvas.drawLine(cageLeft, cageTop + cageH / 2f, cageRight, cageTop + cageH / 2f, zoneGridPaint)

        // Iron red goal posts + crossbar
        val postPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = RED_LINE
            style = Paint.Style.STROKE
            strokeWidth = 3.2f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(cageLeft, cageBottom, cageLeft, cageTop, postPaint)
        canvas.drawLine(cageLeft, cageTop, cageRight, cageTop, postPaint)
        canvas.drawLine(cageRight, cageTop, cageRight, cageBottom, postPaint)
    }

    private fun drawShotMarker(
        canvas: Canvas,
        rinkRect: RectF,
        pt: NormalizedRinkPoint,
        event: PlayByPlayEvent,
        radius: Float,
        alpha: Int,
        highlightRing: Boolean
    ) {
        val x = rinkRect.left + pt.xFraction * rinkRect.width()
        val y = rinkRect.top + pt.yFraction * rinkRect.height()
        val color = outcomeColor(event)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.alpha = alpha
        }
        canvas.drawCircle(x, y, radius, fill)
        if (highlightRing) {
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = 1.6f
            }
            canvas.drawCircle(x, y, radius + 2.2f, ring)
        }
    }

    private fun drawImpactEffect(
        canvas: Canvas,
        x: Float,
        y: Float,
        outcome: ShotOutcome,
        accent: Int,
        pulse: Float
    ) {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.STROKE
            strokeWidth = 2.0f
            alpha = (230 * pulse).toInt().coerceIn(70, 240)
        }
        when (outcome) {
            ShotOutcome.GOAL -> {
                val r = 6.5f + pulse * 6.0f
                canvas.drawCircle(x, y, r, stroke)
                for (i in 0 until 8) {
                    val angle = i * (Math.PI / 4.0)
                    val x1 = x + (cos(angle) * (r * 0.55f)).toFloat()
                    val y1 = y + (sin(angle) * (r * 0.55f)).toFloat()
                    val x2 = x + (cos(angle) * (r * 1.25f)).toFloat()
                    val y2 = y + (sin(angle) * (r * 1.25f)).toFloat()
                    canvas.drawLine(x1, y1, x2, y2, stroke)
                }
            }
            ShotOutcome.BLOCKED -> {
                val d = 5.0f + pulse * 3.0f
                canvas.drawLine(x - d, y - d, x + d, y + d, stroke)
                canvas.drawLine(x + d, y - d, x - d, y + d, stroke)
            }
            else -> {
                canvas.drawCircle(x, y, 5.5f + pulse * 5.0f, stroke)
            }
        }
    }

    private fun drawTopStripLabel(
        canvas: Canvas,
        canvasW: Float,
        text: String,
        accent: Int,
        isDark: Boolean
    ) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (canvasW * 0.036f).coerceIn(8.5f, 11.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val textW = textPaint.measureText(text).coerceAtMost(canvasW - 18f)
        val pillH = textPaint.textSize + 7f
        val pillW = (textW + 14f).coerceAtMost(canvasW - 8f)
        val rect = RectF(
            (canvasW - pillW) / 2f,
            3f,
            (canvasW + pillW) / 2f,
            3f + pillH
        )
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) Color.parseColor("#D90F172A") else Color.parseColor("#E61E293B")
        }
        canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, bgPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
        }
        canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, borderPaint)

        canvas.drawText(
            truncateText(text, textPaint, pillW - 10f),
            rect.centerX(),
            rect.centerY() + textPaint.textSize * 0.34f,
            textPaint
        )
    }

    private fun drawCenterPillBanner(
        canvas: Canvas,
        canvasW: Float,
        canvasH: Float,
        text: String,
        accent: Int,
        isDark: Boolean
    ) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (canvasW * 0.042f).coerceIn(9.5f, 12.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val pillW = (textPaint.measureText(text) + 18f).coerceAtMost(canvasW - 14f)
        val pillH = textPaint.textSize + 10f
        val rect = RectF(
            (canvasW - pillW) / 2f,
            (canvasH - pillH) / 2f,
            (canvasW + pillW) / 2f,
            (canvasH + pillH) / 2f
        )
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) Color.parseColor("#E60F172A") else Color.parseColor("#E61E293B")
        }
        canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, bg)
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
        }
        canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, border)
        canvas.drawText(
            truncateText(text, textPaint, pillW - 12f),
            rect.centerX(),
            rect.centerY() + textPaint.textSize * 0.35f,
            textPaint
        )
    }

    private fun mapCageIntervalToRect(
        target: GoalCageTarget,
        cageLeft: Float,
        cageTop: Float,
        cageW: Float,
        cageH: Float,
        canvasW: Float,
        canvasH: Float
    ): RectF {
        val x1 = mapCageH(target.hMin, cageLeft, cageW, canvasW)
        val x2 = mapCageH(target.hMax, cageLeft, cageW, canvasW)
        val yTop = mapCageV(target.vMax, cageTop, cageH, canvasH)
        val yBottom = mapCageV(target.vMin, cageTop, cageH, canvasH)
        return RectF(
            min(x1, x2).coerceIn(3f, canvasW - 6f),
            min(yTop, yBottom).coerceIn(18f, canvasH - 12f),
            maxOf(x1, x2).coerceIn(8f, canvasW - 3f),
            maxOf(yTop, yBottom).coerceIn(24f, canvasH - 4f)
        )
    }

    private fun mapCageH(h: Float, cageLeft: Float, cageW: Float, canvasW: Float): Float = when {
        h < -1f -> (cageLeft * (1f + (h + 1f))).coerceAtLeast(3f)
        h > 1f -> {
            val rightEdge = cageLeft + cageW
            val rightSpace = (canvasW - rightEdge - 3f).coerceAtLeast(4f)
            (rightEdge + rightSpace * (h - 1f)).coerceAtMost(canvasW - 3f)
        }
        else -> cageLeft + ((h + 1f) / 2f) * cageW
    }

    private fun mapCageV(v: Float, cageTop: Float, cageH: Float, canvasH: Float): Float = when {
        v > 1f -> (cageTop - (cageTop - 18f) * (v - 1f)).coerceAtLeast(18f)
        else -> (cageTop + (1f - v.coerceIn(0f, 1f)) * cageH).coerceAtMost(canvasH - 4f)
    }

    private fun computeRinkRect(w: Float, h: Float, aspect: Float, pad: Float): RectF {
        val availW = (w - pad * 2f).coerceAtLeast(10f)
        val availH = (h - pad * 2f).coerceAtLeast(10f)
        val targetW: Float
        val targetH: Float
        if (availW / availH > aspect) {
            targetH = availH
            targetW = targetH * aspect
        } else {
            targetW = availW
            targetH = targetW / aspect
        }
        val left = (w - targetW) / 2f
        val top = (h - targetH) / 2f
        return RectF(left, top, left + targetW, top + targetH)
    }

    private fun targetNetPoint(event: PlayByPlayEvent, geometry: RinkGeometry): NormalizedRinkPoint {
        val goalX = if (event.isHomeTeam) geometry.rightGoalXFrac else geometry.leftGoalXFrac
        val goalY = when (event.effectiveOutcome) {
            ShotOutcome.WIDE -> if ((event.locationY ?: 0f) >= 0f) 0.36f else 0.64f
            ShotOutcome.POST -> 0.45f
            else -> 0.50f
        }
        return NormalizedRinkPoint(goalX, goalY)
    }

    fun outcomeColor(event: PlayByPlayEvent): Int = when (event.effectiveOutcome) {
        ShotOutcome.GOAL -> COLOR_GOAL
        ShotOutcome.SAVED, ShotOutcome.UNKNOWN -> COLOR_SAVED
        ShotOutcome.POST -> COLOR_POST
        ShotOutcome.BLOCKED -> COLOR_BLOCKED
        ShotOutcome.WIDE -> COLOR_WIDE
    }

    fun outcomeShortBadge(event: PlayByPlayEvent): String = when (event.effectiveOutcome) {
        ShotOutcome.GOAL -> "GOAL"
        ShotOutcome.SAVED, ShotOutcome.UNKNOWN -> "SAVED"
        ShotOutcome.POST -> "POST"
        ShotOutcome.BLOCKED -> "BLOCKED"
        ShotOutcome.WIDE -> "WIDE"
    }

    fun buildShooterLabel(event: PlayByPlayEvent): String {
        val num = event.jerseyNumber?.takeIf { it.isNotBlank() }?.let { "#$it" }
        val name = event.playerName?.trim()?.takeIf { it.isNotBlank() }?.let { full ->
            val parts = full.split(" ")
            if (parts.size >= 2) parts.last() else full
        }
        return listOfNotNull(num, name).joinToString(" ").ifBlank { event.teamCode }
    }

    private fun truncateText(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 3 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)
}
