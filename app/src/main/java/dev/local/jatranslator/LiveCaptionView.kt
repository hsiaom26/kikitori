package dev.local.jatranslator

import android.content.Context
import android.widget.LinearLayout
import dev.local.jatranslator.core.CaptionLanguage
import dev.local.jatranslator.core.RubyPart
import java.util.Locale

/**
 * 還在變化中的字幕。高度固定，放不下時只顯示最後幾行，裡面怎麼改都不會推動上面的字幕。
 * 新的讀音算好之前保留舊內容，不先顯示沒標音的原文（那會讓字距和換行來回跳）
 */
class LiveCaptionView(context: Context) : LinearLayout(context) {
    private val japanese = FuriganaView(context)
    private val chinese = FuriganaView(context, hasRuby = false)
    private var source = ""
    private var requested = 0
    private var applied = 0

    var textColor: Int = japanese.textColor
        set(value) {
            field = value
            japanese.textColor = value
            chinese.textColor = value
        }

    /** 要在 textColor 之後指定，textColor 會把兩者設成同一色 */
    var chineseColor: Int
        get() = chinese.textColor
        set(value) {
            chinese.textColor = value
        }

    init {
        chinese.textColor = CaptionColors.chinese(context)
        orientation = VERTICAL
        addView(japanese, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(chinese, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun bind(
        japaneseText: String,
        chineseText: String,
        size: Float,
        japaneseLines: Int,
        chineseLines: Int = 2, // 0：不顯示中文
        fixedHeight: Boolean = true, // false：行數當上限，高度跟著內容
    ) {
        japanese.hasRuby = Session.language == CaptionLanguage.JAPANESE
        // japaneseLines = 0：只顯示中文
        japanese.visibility = if (japaneseLines > 0) VISIBLE else GONE
        japanese.fixedLines = if (fixedHeight) japaneseLines else 0
        japanese.maxLines = japaneseLines
        chinese.visibility = if (chineseLines > 0) VISIBLE else GONE
        chinese.fixedLines = if (fixedHeight) chineseLines else 0
        chinese.maxLines = chineseLines
        if (japanese.textSizeSp != size) japanese.textSizeSp = size
        if (chinese.textSizeSp != size * 0.85f) chinese.textSizeSp = size * 0.85f
        chinese.locale = Locale.TAIWAN // 漢字用台灣字形
        if (chinese.parts.joinToString("") { it.text } != chineseText) {
            chinese.parts = if (chineseText.isEmpty()) emptyList() else listOf(RubyPart(chineseText))
        }

        if (japaneseText == source) return
        source = japaneseText
        val order = ++requested
        if (japaneseText.isEmpty()) {
            applied = order
            japanese.parts = emptyList()
            return
        }
        Annotator.annotate(japaneseText) { parts ->
            // 較舊的結果晚到就丟掉；比畫面上新的就先顯示，辨識更新很快時也不會停住
            if (order > applied) {
                applied = order
                japanese.parts = parts
            }
        }
    }
}
