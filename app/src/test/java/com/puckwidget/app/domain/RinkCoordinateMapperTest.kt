package com.puckwidget.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RinkCoordinateMapperTest {

    @Test
    fun homeShotsAttackRightNetAndAwayShotsAttackLeftNet() {
        val homeSlot = RinkCoordinateMapper.mapToNormalizedRink(
            locationX = 35f,
            locationY = -10f,
            isHomeTeam = true
        )
        assertTrue("Expected home slot near right net, got ${homeSlot.xFraction}", homeSlot.xFraction in 0.85f..0.92f)
        assertTrue("Expected home slot near vertical center, got ${homeSlot.yFraction}", homeSlot.yFraction in 0.44f..0.52f)

        val awaySlot = RinkCoordinateMapper.mapToNormalizedRink(
            locationX = 35f,
            locationY = -10f,
            isHomeTeam = false
        )
        assertTrue("Expected away slot near left net, got ${awaySlot.xFraction}", awaySlot.xFraction in 0.08f..0.15f)
        assertTrue("Expected away slot mirrored across center, got ${awaySlot.yFraction}", awaySlot.yFraction in 0.48f..0.56f)
    }

    @Test
    fun calibratedShlBlueLineAndBoardSideClampingMatchShotPlotSpec() {
        // 200 StatNet units * 0.925 = 185 dm -> 40 + 185 = 225 dm = exact calibrated blue line (0.375)
        val blueLineShot = RinkCoordinateMapper.mapToNormalizedRink(
            locationX = 200f,
            locationY = 0f,
            isHomeTeam = false
        )
        assertEquals(225f / 600f, blueLineShot.xFraction, 0.002f)

        // Behind-the-net negative X is preserved instead of clamped to 0
        val behindNet = RinkCoordinateMapper.mapToNormalizedRink(
            locationX = -10f,
            locationY = 0f,
            isHomeTeam = true
        )
        assertTrue("Expected behind-net shot past right goal line, got ${behindNet.xFraction}", behindNet.xFraction > 560f / 600f)

        val extreme = RinkCoordinateMapper.mapToNormalizedRink(
            locationX = 700f,
            locationY = 500f,
            isHomeTeam = true
        )
        assertTrue(extreme.xFraction in 0.015f..0.985f)
        assertTrue(extreme.yFraction in 0.015f..0.985f)
    }

    @Test
    fun nhlMapperInvertsYAxisAndRotates180WhenHomeDefendsRight() {
        // TBL@MTL ev724: homeTeamDefendingSide = left, away goal at (-77, +3) ft -> raw (23, 39.5) ft
        val pt = RinkCoordinateMapper.mapNhlPbpFeet(
            xCoordFt = -77f,
            yCoordFt = 3f,
            homeTeamDefendingSide = "left",
            isHomeTeam = false
        )
        assertEquals(23f / 200f, pt.xFraction, 0.002f)
        assertEquals(39.5f / 85f, pt.yFraction, 0.002f)

        // Same coordinate when home defends right rotates 180 deg around center ice
        val rotated = RinkCoordinateMapper.mapNhlPbpFeet(
            xCoordFt = -77f,
            yCoordFt = 3f,
            homeTeamDefendingSide = "right",
            isHomeTeam = true
        )
        assertEquals(177f / 200f, rotated.xFraction, 0.002f)
        assertEquals(45.5f / 85f, rotated.yFraction, 0.002f)
    }

    @Test
    fun liigaPixelClampAndEhlMetersNormalizeCleanly() {
        val liigaClamped = RinkCoordinateMapper.mapLiigaPixel(pxX = 1025f, pxY = 257f, rotate180 = false)
        assertEquals(0.99f, liigaClamped.xFraction, 0.005f)
        assertEquals(0.5f, liigaClamped.yFraction, 0.005f)

        val ehlHome = RinkCoordinateMapper.mapEhlMeters(xMeters = 24f, yMeters = 0f)
        assertEquals(0.9f, ehlHome.xFraction, 0.005f)
        assertEquals(0.5f, ehlHome.yFraction, 0.005f)
    }
}
