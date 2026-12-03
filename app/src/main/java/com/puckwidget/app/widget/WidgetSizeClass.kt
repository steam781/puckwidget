package com.puckwidget.app.widget

import androidx.compose.ui.unit.DpSize

enum class WidthTier {
    /** ~2 cells wide (< 180dp) */
    COMPACT,
    /** ~3–4 cells wide (180dp..289dp) */
    MEDIUM,
    /** ~4–5+ cells wide (>= 290dp) */
    EXPANDED
}

enum class HeightTier {
    /** 1 cell tall (< 100dp) */
    STRIP,
    /** 2 cells tall (100dp..179dp) */
    COMPACT,
    /** 3 cells tall (180dp..259dp) */
    MEDIUM,
    /** 4+ cells tall (>= 260dp) */
    TALL
}

data class WidgetSizeClass(
    val widthTier: WidthTier,
    val heightTier: HeightTier
) {
    val isStrip: Boolean get() = heightTier == HeightTier.STRIP
    val isCompactWidth: Boolean get() = widthTier == WidthTier.COMPACT
    val isWide: Boolean get() = widthTier != WidthTier.COMPACT
    val isExpandedWidth: Boolean get() = widthTier == WidthTier.EXPANDED
    val isTall: Boolean get() = heightTier == HeightTier.TALL
    val isMediumOrTaller: Boolean get() = heightTier == HeightTier.MEDIUM || heightTier == HeightTier.TALL

    companion object {
        fun from(widthDp: Float, heightDp: Float): WidgetSizeClass {
            val w = when {
                widthDp < 180f -> WidthTier.COMPACT
                widthDp < 290f -> WidthTier.MEDIUM
                else -> WidthTier.EXPANDED
            }
            val h = when {
                heightDp < 100f -> HeightTier.STRIP
                heightDp < 180f -> HeightTier.COMPACT
                heightDp < 260f -> HeightTier.MEDIUM
                else -> HeightTier.TALL
            }
            return WidgetSizeClass(widthTier = w, heightTier = h)
        }

        fun from(size: DpSize): WidgetSizeClass = from(size.width.value, size.height.value)
    }
}
