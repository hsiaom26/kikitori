package dev.local.jatranslator

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.TypedValue
import android.widget.LinearLayout
import android.widget.TextView
import dev.local.jatranslator.core.CaptionLanguage
import java.util.Locale

/** 一則字幕：上面是原文（日文附平假名），下面是中文。長按複製原文 */
class CaptionView(context: Context) : LinearLayout(context) {
    private val japanese = FuriganaView(context)
    private val chinese = TextView(context)
    private var source: String? = null
    private var requested = 0
    private var applied = 0

    init {
        // 指定地區，漢字才用台灣字形
        chinese.textLocale = Locale.TAIWAN
        chinese.setTextColor(CaptionColors.chinese(context))
        orientation = VERTICAL
        val pad = (6 * resources.displayMetrics.density).toInt()
        setPadding(0, pad, 0, pad)
        addView(japanese, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(chinese)

        // 按住時變色，才知道會複製哪一句
        val highlight = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, highlight, true)
        setBackgroundResource(highlight.resourceId)
        setOnLongClickListener { copyJapanese() }
    }

    /** 只複製原文，不含平假名和中文。複製後的提示由系統顯示 */
    private fun copyJapanese(): Boolean {
        val text = source ?: return false
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("字幕原文", text))
        return true
    }

    fun bind(japaneseText: String, chineseText: String, size: Float, showChinese: Boolean = true) {
        chinese.visibility = if (showChinese) VISIBLE else GONE
        if (japanese.textSizeSp != size) japanese.textSizeSp = size
        chinese.setTextSize(TypedValue.COMPLEX_UNIT_SP, size * 0.85f)
        if (chinese.text.toString() != chineseText) chinese.text = chineseText

        japanese.hasRuby = Session.language == CaptionLanguage.JAPANESE
        if (japaneseText == source) return
        source = japaneseText
        showJapanese(japanese, japaneseText)
    }

    private fun showJapanese(view: FuriganaView, text: String) {
        val order = ++requested
        val cached = Annotator.cached(text)
        if (cached != null) {
            applied = order
            view.parts = cached
            return
        }
        // 日文一律附平假名：讀音算好之前保留舊內容，不顯示沒標音的原文
        Annotator.annotate(text) { parts ->
            if (order > applied && source == text) {
                applied = order
                view.parts = parts
            }
        }
    }
}
