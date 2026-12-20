package dev.local.jatranslator

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import dev.local.jatranslator.core.RubyLayout
import dev.local.jatranslator.core.RubyPart
import dev.local.jatranslator.core.RubyUnit
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

/**
 * 漢字上方標平假名的文字。讀音比漢字寬時，漢字兩側會留空。
 * hasRuby = false 時不留讀音的空間（用來顯示中文）
 */
class FuriganaView(context: Context, hasRuby: Boolean = true) : View(context) {
    /** 要不要留讀音的空間 */
    var hasRuby = hasRuby
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
            invalidate()
        }

    private val base = paint()
    private val ruby = paint()
    private var units: List<RubyUnit> = emptyList()
    private var lines: List<List<Placed>> = emptyList()

    private class Placed(val unit: RubyUnit, val x: Float, val widths: List<Float>)

    var parts: List<RubyPart> = emptyList()
        set(value) {
            field = value
            units = RubyLayout.units(value)
            // 螢幕報讀只念原文
            contentDescription = value.joinToString("") { it.text }
            requestLayout()
            invalidate()
        }

    var textSizeSp = 22f
        set(value) {
            field = value
            applySize()
            requestLayout()
            invalidate()
        }

    /** 大於 0 時高度固定為這麼多行，放不下時只顯示最後幾行 */
    var fixedLines = 0
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    /** 預設跟著主題；浮動字幕的深色底要指定淺色字 */
    var textColor: Int = base.color
        set(value) {
            field = value
            base.color = value
            ruby.color = value
            invalidate()
        }

    /** 大於 0 時最多顯示這麼多行（放不下留最後幾行），高度跟著內容，不補空行 */
    var maxLines = 0
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    var locale: Locale = Locale.JAPAN
        set(value) {
            if (field == value) return
            field = value
            base.textLocale = value
            requestLayout()
            invalidate()
        }

    init {
        applySize()
    }

    private fun paint() = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        // 指定日文，漢字才不會用中文字形顯示
        textLocale = Locale.JAPAN
        val value = TypedValue()
        context.theme.resolveAttribute(android.R.attr.textColorPrimary, value, true)
        color = context.getColorStateList(value.resourceId).defaultColor
    }

    private fun applySize() {
        base.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, textSizeSp, resources.displayMetrics)
        ruby.textSize = base.textSize * 0.5f
    }

    private val rubyHeight get() = if (hasRuby) ruby.fontMetrics.run { descent - ascent } else 0f
    private val baseHeight get() = base.fontMetrics.run { descent - ascent }
    private val lineHeight get() = rubyHeight + baseHeight + base.textSize * 0.15f

    /** 讀音左右至少留一點空，相鄰漢字的讀音才不會黏成一串 */
    private fun width(piece: RubyPart) =
        max(base.measureText(piece.text), piece.reading?.let { ruby.measureText(it) + ruby.textSize * 0.35f } ?: 0f)

    private fun arrange(maxWidth: Float): List<List<Placed>> {
        val result = mutableListOf<List<Placed>>()
        var line = mutableListOf<Placed>()
        var x = 0f
        fun wrap() {
            result += line
            line = mutableListOf()
            x = 0f
        }
        for (unit in units) {
            if (unit.newline) {
                wrap()
                continue
            }
            val widths = unit.pieces.map(::width)
            val total = widths.sum()
            if (line.isNotEmpty() && x + total > maxWidth) wrap()
            // 英文換行後，行首不留空格
            if (line.isEmpty() && result.isNotEmpty() && unit.pieces.all { it.text.isBlank() }) continue
            line += Placed(unit, x, widths)
            x += total
        }
        if (line.isNotEmpty()) wrap()
        return result
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val unlimited = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
        val available = if (unlimited) {
            Float.MAX_VALUE
        } else {
            (MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight).toFloat()
        }
        val all = arrange(available)
        val limit = if (fixedLines > 0) fixedLines else maxLines
        lines = if (limit > 0) all.takeLast(limit) else all
        val lineCount = if (fixedLines > 0) fixedLines else lines.size
        val widest = lines.maxOfOrNull { line -> line.lastOrNull()?.let { it.x + it.widths.sum() } ?: 0f } ?: 0f
        setMeasuredDimension(
            resolveSize(ceil(widest).toInt() + paddingLeft + paddingRight, widthMeasureSpec),
            resolveSize(ceil(lineCount * lineHeight).toInt() + paddingTop + paddingBottom, heightMeasureSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        lines.forEachIndexed { index, line ->
            val top = paddingTop + index * lineHeight
            val rubyBaseline = top - ruby.fontMetrics.ascent
            val textBaseline = top + rubyHeight - base.fontMetrics.ascent
            for (placed in line) {
                var x = paddingLeft + placed.x
                placed.unit.pieces.forEachIndexed { i, piece ->
                    val width = placed.widths[i]
                    canvas.drawText(piece.text, x + (width - base.measureText(piece.text)) / 2, textBaseline, base)
                    piece.reading?.let {
                        canvas.drawText(it, x + (width - ruby.measureText(it)) / 2, rubyBaseline, ruby)
                    }
                    x += width
                }
            }
        }
    }
}
