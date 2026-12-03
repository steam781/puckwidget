package com.puckwidget.app.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetSizeClassTest {

    @Test
    fun classifiesStripCompactMediumAndExpandedTiersAccurately() {
        val strip = WidgetSizeClass.from(120f, 52f)
        assertEquals(WidthTier.COMPACT, strip.widthTier)
        assertEquals(HeightTier.STRIP, strip.heightTier)
        assertTrue(strip.isStrip)

        val compact = WidgetSizeClass.from(130f, 130f)
        assertEquals(WidthTier.COMPACT, compact.widthTier)
        assertEquals(HeightTier.COMPACT, compact.heightTier)
        assertFalse(compact.isWide)

        val wide = WidgetSizeClass.from(250f, 130f)
        assertEquals(WidthTier.MEDIUM, wide.widthTier)
        assertEquals(HeightTier.COMPACT, wide.heightTier)
        assertTrue(wide.isWide)
        assertFalse(wide.isTall)

        val large = WidgetSizeClass.from(310f, 280f)
        assertEquals(WidthTier.EXPANDED, large.widthTier)
        assertEquals(HeightTier.TALL, large.heightTier)
        assertTrue(large.isExpandedWidth)
        assertTrue(large.isTall)
    }
}
