package com.joylink.android.ui

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout

class SquareCoverFrame @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val height = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY) {
            MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY)
        } else heightMeasureSpec
        super.onMeasure(widthMeasureSpec, height)
    }
}
