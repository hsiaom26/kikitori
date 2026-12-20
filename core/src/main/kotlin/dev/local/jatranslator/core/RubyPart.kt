package dev.local.jatranslator.core

/** 一段文字；reading 不是 null 時代表要在上方標讀音（平假名） */
data class RubyPart(val text: String, val reading: String? = null)

object Kana {
    fun toHiragana(text: String): String = shift(text, 'ァ'..'ヶ', -0x60)

    fun toKatakana(text: String): String = shift(text, 'ぁ'..'ゖ', 0x60)

    private fun shift(text: String, range: CharRange, offset: Int) =
        buildString(text.length) { text.forEach { append(if (it in range) it + offset else it) } }

    fun isKanji(codePoint: Int): Boolean =
        codePoint in 0x3400..0x9FFF || codePoint in 0xF900..0xFAFF ||
            codePoint == 0x3005 /* 々 */ || codePoint in 0x20000..0x3FFFF

    fun hasKanji(text: String): Boolean = text.codePoints().anyMatch(::isKanji)
}
