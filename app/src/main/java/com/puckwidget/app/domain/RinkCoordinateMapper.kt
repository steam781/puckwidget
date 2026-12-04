package com.puckwidget.app.domain

import com.puckwidget.app.domain.model.PlayByPlayEvent
import com.puckwidget.app.domain.model.RinkStandard

data class NormalizedRinkPoint(
    /** Normalized horizontal coordinate [0f..1f] across rink length (Home shoots right, Away shoots left). */
    val xFraction: Float,
    /** Normalized vertical coordinate [0f..1f] across rink width (top board=0, center=0.5, bottom=1). */
    val yFraction: Float
)

data class RinkGeometry(
    val standard: RinkStandard,
    val aspectRatio: Float,
    val goalLineFrac: Float,
    val blueLineFrac: Float,
    val cornerRadiusFrac: Float,
    val faceoffCircleRadiusFrac: Float,
    val faceoffDotXFrac: Float,
    val faceoffDotYFrac: Float,
    val creaseRadiusFrac: Float,
    val netDepthFrac: Float,
    val netHalfHeightFrac: Float
) {
    val leftGoalXFrac: Float get() = goalLineFrac
    val rightGoalXFrac: Float get() = 1f - goalLineFrac
    val leftBlueXFrac: Float get() = blueLineFrac
    val rightBlueXFrac: Float get() = 1f - blueLineFrac

    companion object {
        /** Regulation IIHF 60m x 30m (2.0:1), blue lines at 22.5m / 37.5m (SHL ShotPlot spec). */
        val IIHF = RinkGeometry(
            standard = RinkStandard.IIHF,
            aspectRatio = 2.0f,
            goalLineFrac = 40f / 600f,
            blueLineFrac = 225f / 600f,
            cornerRadiusFrac = 0.28f,
            faceoffCircleRadiusFrac = 0.15f,
            faceoffDotXFrac = 100f / 600f,
            faceoffDotYFrac = 0.27f,
            creaseRadiusFrac = 0.08f,
            netDepthFrac = 0.022f,
            netHalfHeightFrac = 0.055f
        )

        /** Regulation NHL 200ft x 85ft (~2.353:1), goal lines at 11ft/189ft, blue lines at 75ft/125ft. */
        val NHL = RinkGeometry(
            standard = RinkStandard.NHL,
            aspectRatio = 200f / 85f,
            goalLineFrac = 11f / 200f,
            blueLineFrac = 75f / 200f,
            cornerRadiusFrac = 28f / 85f,
            faceoffCircleRadiusFrac = 15f / 85f,
            faceoffDotXFrac = 31f / 200f,
            faceoffDotYFrac = 20.5f / 85f,
            creaseRadiusFrac = 6f / 85f,
            netDepthFrac = 4f / 200f,
            netHalfHeightFrac = 3f / 85f
        )

        fun forStandard(standard: RinkStandard): RinkGeometry = when (standard) {
            RinkStandard.IIHF -> IIHF
            RinkStandard.NHL -> NHL
        }
    }
}

/**
 * Multi-league coordinate normalizer into the unified horizontal rink frame:
 * - Home team always attacks RIGHT (toward x = 1 - goalLineFrac)
 * - Away team always attacks LEFT (toward x = goalLineFrac)
 *
 * SHL calibration (verified against SHL ShotPlot-DdMkRMXf.js on 15,064 shots):
 * - 18.5 m offensive zone = 200 StatNet units -> 0.925 dm/unit
 * - Blue lines at 225 dm / 375 dm (22.5 m / 37.5 m)
 * - Preserves negative locationX behind the goal line and widens Y clamp to [0.015, 0.985].
 */
object RinkCoordinateMapper {

    const val RINK_LENGTH_DM = 600f
    const val RINK_WIDTH_DM = 300f
    const val GOAL_LINE_OFFSET_DM = 40f
    const val BLUE_LINE_OFFSET_DM = 225f
    const val SHL_X_DM_PER_UNIT = 0.925f

    const val LIIGA_CANVAS_W = 1024f
    const val LIIGA_CANVAS_H = 514f

    const val NHL_RINK_LENGTH_FT = 200f
    const val NHL_RINK_WIDTH_FT = 85f
    const val NHL_SPRITE_MAX_X_IN = 2400f
    const val NHL_SPRITE_MAX_Y_IN = 1020f

    /** SHL / StatNet coordinate mapper calibrated to official 0.925 dm/unit scale. */
    fun mapToNormalizedRink(
        locationX: Float,
        locationY: Float,
        isHomeTeam: Boolean
    ): NormalizedRinkPoint {
        val scaledX = locationX * SHL_X_DM_PER_UNIT
        val rinkX = if (isHomeTeam) {
            (RINK_LENGTH_DM - GOAL_LINE_OFFSET_DM) - scaledX
        } else {
            GOAL_LINE_OFFSET_DM + scaledX
        }
        val rinkY = if (isHomeTeam) {
            (RINK_WIDTH_DM / 2f) + locationY
        } else {
            (RINK_WIDTH_DM / 2f) - locationY
        }

        return NormalizedRinkPoint(
            xFraction = (rinkX / RINK_LENGTH_DM).coerceIn(0.015f, 0.985f),
            yFraction = (rinkY / RINK_WIDTH_DM).coerceIn(0.015f, 0.985f)
        )
    }

    /**
     * Finnish Liiga Konva 1024x514 pixel mapper.
     * When [rotate180] is true (e.g., home team on rightTeam side attacking left), both X and Y
     * are rotated 180° around center ice so Home always attacks right and Away attacks left
     * without inverting left/right-wing chirality.
     */
    fun mapLiigaPixel(
        pxX: Float,
        pxY: Float,
        rotate180: Boolean
    ): NormalizedRinkPoint {
        val clampedX = pxX.coerceIn(0f, LIIGA_CANVAS_W)
        val clampedY = pxY.coerceIn(0f, LIIGA_CANVAS_H)
        val rx = if (rotate180) LIIGA_CANVAS_W - clampedX else clampedX
        val ry = if (rotate180) LIIGA_CANVAS_H - clampedY else clampedY
        return NormalizedRinkPoint(
            xFraction = (rx / LIIGA_CANVAS_W).coerceIn(0.01f, 0.99f),
            yFraction = (ry / LIIGA_CANVAS_H).coerceIn(0.01f, 0.99f)
        )
    }

    /**
     * Norwegian EHL NIHF Wisehockey meter mapper ([-30..+30] m x [-15..+15] m).
     * Home shots already have positive X (attacking right); Away shots have negative X (attacking left).
     */
    fun mapEhlMeters(
        xMeters: Float,
        yMeters: Float
    ): NormalizedRinkPoint {
        val xFrac = ((xMeters + 30f) / 60f).coerceIn(0.015f, 0.985f)
        val yFrac = ((15f - yMeters) / 30f).coerceIn(0.015f, 0.985f)
        return NormalizedRinkPoint(xFraction = xFrac, yFraction = yFrac)
    }

    /**
     * NHL Play-by-Play coordinate mapper (xCoord in [-100..100] ft, yCoord in [-42.5..42.5] ft).
     * Applies verified Y inversion (42.5 - y_pbp) to match 10Hz sprite frame, and rotates 180°
     * whenever [homeTeamDefendingSide] == "right" so Home always attacks RIGHT.
     */
    fun mapNhlPbpFeet(
        xCoordFt: Float,
        yCoordFt: Float,
        homeTeamDefendingSide: String?,
        isHomeTeam: Boolean
    ): NormalizedRinkPoint {
        val rawXFt = 100f + xCoordFt
        val rawYFt = 42.5f - yCoordFt
        val shouldRotate180 = when (homeTeamDefendingSide?.lowercase()) {
            "right" -> true
            "left" -> false
            else -> if (isHomeTeam) xCoordFt < 0f else xCoordFt > 0f
        }
        val finalXFt = if (shouldRotate180) NHL_RINK_LENGTH_FT - rawXFt else rawXFt
        val finalYFt = if (shouldRotate180) NHL_RINK_WIDTH_FT - rawYFt else rawYFt
        return NormalizedRinkPoint(
            xFraction = (finalXFt / NHL_RINK_LENGTH_FT).coerceIn(0.01f, 0.99f),
            yFraction = (finalYFt / NHL_RINK_WIDTH_FT).coerceIn(0.01f, 0.99f)
        )
    }

    /**
     * NHL 10Hz Sprite coordinate mapper (inches in [0..2400] x [0..1020]).
     * Rotates 180° when [rotate180] is true (i.e., homeTeamDefendingSide == "right").
     */
    fun mapNhlSpriteInches(
        xInches: Float,
        yInches: Float,
        rotate180: Boolean
    ): NormalizedRinkPoint {
        val rx = if (rotate180) NHL_SPRITE_MAX_X_IN - xInches else xInches
        val ry = if (rotate180) NHL_SPRITE_MAX_Y_IN - yInches else yInches
        return NormalizedRinkPoint(
            xFraction = (rx / NHL_SPRITE_MAX_X_IN).coerceIn(0.005f, 0.995f),
            yFraction = (ry / NHL_SPRITE_MAX_Y_IN).coerceIn(0.005f, 0.995f)
        )
    }

    /** Resolves any [PlayByPlayEvent] to normalized [0..1] rink coordinates. */
    fun resolveEventPoint(event: PlayByPlayEvent): NormalizedRinkPoint? {
        val nx = event.normalizedXFrac
        val ny = event.normalizedYFrac
        if (nx != null && ny != null) {
            return NormalizedRinkPoint(nx, ny)
        }
        val lx = event.locationX ?: return null
        val ly = event.locationY ?: return null
        return mapToNormalizedRink(lx, ly, event.isHomeTeam)
    }
}
