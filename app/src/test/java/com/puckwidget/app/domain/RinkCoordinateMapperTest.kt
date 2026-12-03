package com.puckwidget.app.domain

import org.junit.Assert.assertTrue
import org.junit.Test

class RinkCoordinateMapperTest {

    @Test
    fun homeShotsAttackRightNetAndAwayShotsAttackLeftNet() {
        // Home slot goal 35 dm from right goal line (x=560) -> ~525/600 = 0.875
        val homeSlot = RinkCoordinateMapper.mapToNormalizedRink(
            locationX = 35f,
            locationY = -10f,
            isHomeTeam = true
        )
        assertTrue("Expected home slot near right net, got ${homeSlot.xFraction}", homeSlot.xFraction in 0.85f..0.92f)
        assertTrue("Expected home slot near vertical center, got ${homeSlot.yFraction}", homeSlot.yFraction in 0.44f..0.52f)

        // Away slot goal 35 dm from left goal line (x=40) -> ~75/600 = 0.125
        val awaySlot = RinkCoordinateMapper.mapToNormalizedRink(
            locationX = 35f,
            locationY = -10f,
            isHomeTeam = false
        )
        assertTrue("Expected away slot near left net, got ${awaySlot.xFraction}", awaySlot.xFraction in 0.08f..0.15f)
        assertTrue("Expected away slot mirrored across center, got ${awaySlot.yFraction}", awaySlot.yFraction in 0.48f..0.56f)
    }

    @Test
    fun blueLineAndExtremeCoordinatesClampCleanlyInsideBoards() {
        val blueLineShot = RinkCoordinateMapper.mapToNormalizedRink(
            locationX = 165f,
            locationY = 0f,
            isHomeTeam = false
        )
        // Left blue line is at 215/600 (~0.358), shot at 40+165=205 (~0.342)
        assertTrue("Expected blue-line shot near 0.34, got ${blueLineShot.xFraction}", blueLineShot.xFraction in 0.32f..0.37f)

        val extreme = RinkCoordinateMapper.mapToNormalizedRink(
            locationX = 700f,
            locationY = 500f,
            isHomeTeam = true
        )
        assertTrue(extreme.xFraction in 0.02f..0.98f)
        assertTrue(extreme.yFraction in 0.04f..0.96f)
    }
}
