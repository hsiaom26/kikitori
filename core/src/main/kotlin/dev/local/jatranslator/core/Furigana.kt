package dev.local.jatranslator.core

/** 把日文切成一段一段，漢字附上平假名讀音。只用在日文；中文不要送進來 */
class Furigana(private val tokenizer: Tokenizer) {
    fun annotate(text: String): List<RubyPart> {
        if (text.isEmpty()) return emptyList()
        // 先處理要整段指定讀音的詞，前後分開處理
        val fix = ReadingFixes.first(text) ?: return merge(tokenize(text))
        return merge(
            annotate(text.substring(0, fix.range.first)) + fix.parts +
                annotate(text.substring(fix.range.last + 1)),
        )
    }

    private fun tokenize(text: String): List<RubyPart> {
        val parts = mutableListOf<RubyPart>()
        var consumed = 0
        val tokens = tokenizer.tokenize(text)
        for ((index, token) in tokens.withIndex()) {
            // 分詞器可能略過空白等字元，照原文補回來
            val start = text.indexOf(token.surface, consumed)
            if (start < 0) continue
            if (start > consumed) parts += RubyPart(text.substring(consumed, start))
            consumed = start + token.surface.length

            // 「何」在「で、だ、の」前面讀なん（何ですか、何の本）
            val nan = token.surface == "何" &&
                tokens.getOrNull(index + 1)?.surface?.firstOrNull()?.let { it in "でだの" } == true
            val reading = if (nan) "ナン" else overrides[token.surface] ?: token.reading
            if (reading == null || !Kana.hasKanji(token.surface)) {
                parts += RubyPart(token.surface)
            } else {
                parts += split(token.surface, reading)
            }
        }
        if (consumed < text.length) parts += RubyPart(text.substring(consumed))
        return parts
    }

    /** 相鄰的無讀音段落併在一起 */
    private fun merge(parts: List<RubyPart>): List<RubyPart> {
        val merged = mutableListOf<RubyPart>()
        for (part in parts) {
            val last = merged.lastOrNull()
            if (part.reading == null && last != null && last.reading == null) {
                merged[merged.lastIndex] = RubyPart(last.text + part.text)
            } else {
                merged += part
            }
        }
        return merged
    }

    companion object {
        /** 修正分詞器偏書面或常錯的讀音 */
        private val overrides = mapOf(
            "私" to "ワタシ",
            "明日" to "アシタ",
            "日本" to "ニホン",
            "後" to "アト",
        )

        /** 把讀音只分配到漢字上：食べ物＋タベモノ → 食(た) べ 物(もの) */
        fun split(word: String, reading: String): List<RubyPart> {
            // 依「漢字／非漢字」分段
            val runs = mutableListOf<Pair<StringBuilder, Boolean>>()
            word.codePoints().forEach { codePoint ->
                val kanji = Kana.isKanji(codePoint)
                if (runs.lastOrNull()?.second != kanji) runs += StringBuilder() to kanji
                runs.last().first.appendCodePoint(codePoint)
            }
            // 假名段必須原樣出現在讀音裡，漢字段對應中間剩下的部分
            val pattern = runs.joinToString("") { (text, kanji) ->
                if (kanji) "(.+?)" else Regex.escape(Kana.toKatakana(text.toString()))
            }
            val match = Regex(pattern).matchEntire(Kana.toKatakana(reading))
                ?: return listOf(RubyPart(word, Kana.toHiragana(reading))) // 對不起來就整個詞一起標
            var group = 0
            return runs.map { (text, kanji) ->
                if (kanji) {
                    RubyPart(text.toString(), Kana.toHiragana(match.groupValues[++group]))
                } else {
                    RubyPart(text.toString())
                }
            }
        }
    }
}
