package dev.local.jatranslator

import android.content.Context
import dev.local.jatranslator.core.CaptionLanguage
import dev.local.jatranslator.core.CaptionPipeline
import dev.local.jatranslator.core.Segmenter
import kotlin.math.roundToInt

/** 浮動字幕的顯示模式。label 是控制列按鈕上顯示的目前模式 */
enum class FloatingMode {
    /** 只顯示原文 */
    ORIGINAL,
    CHINESE,
    BOTH,
    ;

    fun label(language: CaptionLanguage) = when (this) {
        ORIGINAL -> language.title
        CHINESE -> "中文"
        BOTH -> "${language.short}中"
    }

    fun description(language: CaptionLanguage) = when (this) {
        ORIGINAL -> "純${language.title}，不翻譯"
        CHINESE -> "只有中文"
        BOTH -> "${language.title}和中文"
    }
}

/** 只存偏好設定，不存任何聲音或文字內容 */
class Settings(context: Context) {
    private val store = context.getSharedPreferences("MainActivity", Context.MODE_PRIVATE)

    var textSize: Float
        get() = store.getFloat("textSize", 22f)
        set(value) = store.edit().putFloat("textSize", value.coerceIn(14f, 40f)).apply()

    var source: Int
        get() = store.getInt("source", 0)
        set(value) = store.edit().putInt("source", value).apply()

    var language: CaptionLanguage
        get() = CaptionLanguage.entries.getOrElse(store.getInt("language", 0)) { CaptionLanguage.JAPANESE }
        set(value) = store.edit().putInt("language", value.ordinal).apply()

    var askedPermissions: Boolean
        get() = store.getBoolean("askedPermissions", false)
        set(value) = store.edit().putBoolean("askedPermissions", value).apply()

    /** 預翻譯（話還沒說完就先翻）。只影響主畫面，浮動字幕不用 */
    var preTranslate: Boolean
        get() = store.getBoolean("preTranslate", false)
        set(value) = store.edit().putBoolean("preTranslate", value).apply()

    /** 斷句停頓秒數。存成 0.1 秒的整數倍，連續加減才不會有小數誤差 */
    var pauseSeconds: Double
        get() = store.getInt("pauseTenths", (Segmenter.DEFAULT_PAUSE * 10).roundToInt()) / 10.0
        set(value) = store.edit().putInt("pauseTenths", (value * 10).roundToInt().coerceIn(PAUSE_TENTHS)).apply()

    var floatingMode: FloatingMode
        get() = FloatingMode.entries.getOrElse(store.getInt("floatingMode", FloatingMode.BOTH.ordinal)) { FloatingMode.BOTH }
        set(value) = store.edit().putInt("floatingMode", value.ordinal).apply()

    /** 把設定套到字幕流程。floating：浮動字幕開著時是它的模式，沒開是 null */
    fun apply(pipeline: CaptionPipeline, floating: FloatingMode? = null) {
        pipeline.language = language
        pipeline.pauseSeconds = pauseSeconds
        pipeline.draftsEnabled = floating == null && preTranslate
        pipeline.translationEnabled = floating != FloatingMode.ORIGINAL
    }

    var floatingTextSize: Float
        get() = store.getFloat("floatingTextSize", 18f)
        set(value) = store.edit().putFloat("floatingTextSize", value.coerceIn(12f, 32f)).apply()

    /** 浮動字幕的寬度檔位，直向和橫向分開記。沒選過是 -1 */
    fun floatingWidth(landscape: Boolean) = store.getInt(widthKey(landscape), -1)

    fun setFloatingWidth(landscape: Boolean, level: Int) = store.edit().putInt(widthKey(landscape), level).apply()

    private fun widthKey(landscape: Boolean) = if (landscape) "floatingWidthLandscape" else "floatingWidthPortrait"

    var floatingX: Int
        get() = store.getInt("floatingX", 0)
        set(value) = store.edit().putInt("floatingX", value).apply()

    /** 浮動字幕底邊離畫面底部的距離 */
    var floatingBottom: Int
        get() = store.getInt("floatingBottom", -1)
        set(value) = store.edit().putInt("floatingBottom", value).apply()

    private companion object {
        val PAUSE_TENTHS = 2..20
    }
}
