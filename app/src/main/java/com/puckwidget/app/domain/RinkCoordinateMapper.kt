package com.puckwidget.app.domain

data class NormalizedRinkPoint(
    /** Normalized horizontal coordinate [0f..1f] across 60m IIHF rink length (left net=40/600, right net=560/600). */
    val xFraction: Float,
    /** Normalized vertical coordinate [0f..1f] across 30m IIHF rink width (top board=0, center=0.5, bottom=1). */
    val yFraction: Float
)

/**
 * Maps SHL / StatNet shot coordinates (decimeters relative to the target goal line) onto a
 * standard horizontal IIHF 60m x 30m (600 x 300 dm) hockey rink:
 * - Goal lines sit 4m (40 dm) inside each end board: left net at x = 40, right net at x = 560.
 * - Center red line at x = 300; blue lines at x = 215 and x = 385.
 * - Home team is plotted attacking RIGHT (toward x = 560); Away team attacking LEFT (toward x = 40).
 */
object RinkCoordinateMapper {

    const val RINK_LENGTH_DM = 600f
    const val RINK_WIDTH_DM = 300f
    const val GOAL_LINE_OFFSET_DM = 40f
    const val BLUE_LINE_OFFSET_DM = 215f // 40 dm goal line + 175 dm attacking zone

    fun mapToNormalizedRink(
        locationX: Float,
        locationY: Float,
        isHomeTeam: Boolean
    ): NormalizedRinkPoint {
        val rinkX = if (isHomeTeam) {
            (RINK_LENGTH_DM - GOAL_LINE_OFFSET_DM) - locationX
        } else {
            GOAL_LINE_OFFSET_DM + locationX
        }
        val rinkY = if (isHomeTeam) {
            (RINK_WIDTH_DM / 2f) + locationY
        } else {
            (RINK_WIDTH_DM / 2f) - locationY
        }

        return NormalizedRinkPoint(
            xFraction = (rinkX / RINK_LENGTH_DM).coerceIn(0.02f, 0.98f),
            yFraction = (rinkY / RINK_WIDTH_DM).coerceIn(0.04f, 0.96f)
        )
    }
}
