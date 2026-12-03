package com.example.superapp.ui

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout
import kotlin.math.roundToInt

/**
 * A home grid tile: a card [HEIGHT_RATIO] as tall as it is wide, so the sites fit on the home
 * screen without scrolling, but at least [MIN_HEIGHT_DP] tall so its glyph, name and account line
 * keep their room on narrow phones.
 */
class TileLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = maxOf((width * HEIGHT_RATIO).roundToInt(), context.dp(MIN_HEIGHT_DP))
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
    }

    private companion object {
        const val HEIGHT_RATIO = 0.6f
        const val MIN_HEIGHT_DP = 100
    }
}