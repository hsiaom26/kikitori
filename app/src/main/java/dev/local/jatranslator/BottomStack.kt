package dev.local.jatranslator

import android.content.Context
import android.view.View
import android.view.ViewGroup

/**
 * 子元件由下往上排：最後一個貼著底部，新的加進來時舊的往上推，超出頂端的部分看不到。
 * 自己的高度由外面指定，不隨內容改變。不處理觸控，拖曳事件留給外層
 */
class BottomStack(context: Context) : ViewGroup(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        // 每個子元件都量完整高度，不因為放不下而被壓扁
        val childWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
        val unlimited = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        for (i in 0 until childCount) getChildAt(i).measure(childWidth, unlimited)
        setMeasuredDimension(width, MeasureSpec.getSize(heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        var y = bottom - top
        for (i in childCount - 1 downTo 0) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            child.layout(0, y - child.measuredHeight, child.measuredWidth, y)
            y -= child.measuredHeight
        }
    }
}
