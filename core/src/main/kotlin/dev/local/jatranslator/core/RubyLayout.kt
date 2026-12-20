package dev.local.jatranslator.core

/** 排版時不可拆開換行的一組。pieces 裡每段各自標讀音 */
data class RubyUnit(val pieces: List<RubyPart>, val newline: Boolean = false)

/**
 * 決定哪裡可以換行：漢字和它的讀音不拆開；英文單字和數字不拆開；
 * 句讀點、結尾括號、小假名不放在行首；開頭括號不放在行尾
 */
object RubyLayout {
    private const val NOT_AT_START = "、。，．,.！？!?」』）)】〉》〕｝}…‥・ー～〜ぁぃぅぇぉっゃゅょゎァィゥェォッャュョヮ々：；:;％%"
    private const val NOT_AT_END = "「『（(【〈《〔｛{"

    private const val APOSTROPHES = "'’" // don't 不能從中間換行

    fun units(parts: List<RubyPart>): List<RubyUnit> {
        val units = mutableListOf<RubyUnit>()
        var glueNext = false

        fun add(piece: RubyPart) {
            val last = units.lastOrNull()?.takeUnless { it.newline }
            val previous = last?.pieces?.last()
            val first = piece.text.first()
            val glue = last != null && previous != null && (
                glueNext ||
                    (piece.reading == null && first in NOT_AT_START) ||
                    (piece.reading == null && previous.reading == null &&
                        (isWord(previous.text.last()) && (isWord(first) || first in APOSTROPHES) ||
                            previous.text.last() in APOSTROPHES && isWord(first)))
                )
            if (glue) {
                val pieces = last!!.pieces.toMutableList()
                // 相鄰的無讀音文字併成一段，量寬度和繪製比較單純
                if (piece.reading == null && previous!!.reading == null) {
                    pieces[pieces.lastIndex] = RubyPart(previous.text + piece.text)
                } else {
                    pieces += piece
                }
                units[units.lastIndex] = RubyUnit(pieces)
            } else {
                units += RubyUnit(listOf(piece))
            }
            glueNext = piece.reading == null && piece.text.last() in NOT_AT_END
        }

        for (part in parts) {
            if (part.reading != null) {
                add(part)
                continue
            }
            var i = 0
            while (i < part.text.length) {
                val length = Character.charCount(part.text.codePointAt(i))
                val character = part.text.substring(i, i + length)
                if (character == "\n") {
                    units += RubyUnit(emptyList(), newline = true)
                    glueNext = false
                } else {
                    add(RubyPart(character))
                }
                i += length
            }
        }
        return units
    }

    private fun isWord(c: Char) = c.code < 0x80 && c.isLetterOrDigit() || c in '０'..'９' || c in 'Ａ'..'ｚ'
}
