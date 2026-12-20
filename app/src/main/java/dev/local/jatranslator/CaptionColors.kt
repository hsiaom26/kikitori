package dev.local.jatranslator

import android.content.Context
import android.content.res.Configuration

/** 中文用不同顏色，和日文、平假名混在一起時比較好找 */
object CaptionColors {
    /** 深色底用的淡黃色 */
    val CHINESE_ON_DARK = 0xFFFFD966.toInt()

    /** 淺色底上淡黃色看不清楚，改用深琥珀色 */
    private val CHINESE_ON_LIGHT = 0xFF8A5A00.toInt()

    /** 主畫面跟著系統的深淺色 */
    fun chinese(context: Context): Int {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return if (night == Configuration.UI_MODE_NIGHT_YES) CHINESE_ON_DARK else CHINESE_ON_LIGHT
    }
}
