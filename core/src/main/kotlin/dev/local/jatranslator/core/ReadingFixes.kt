package dev.local.jatranslator.core

/** 分詞器把詞切開後讀錯的情況，整段指定讀音（Furigana 的修正表只能修單一分詞） */
internal object ReadingFixes {
    class Match(val range: IntRange, val parts: List<RubyPart>)

    private fun word(text: String, reading: String) = text to listOf(RubyPart(text, reading))

    private val fixes: List<Pair<String, List<RubyPart>>> =
        "月げつ 火か 水すい 木もく 金きん 土ど 日にち".split(" ").map {
            word("${it.first()}曜日", it.drop(1) + "ようび")
        } + listOf(
            word("生年月日", "せいねんがっぴ"),
            "何を" to listOf(RubyPart("何", "なに"), RubyPart("を")),
            // 長的排前面。只指定「何名」的話，剩下的「様」單獨分詞會讀成「よう」
            word("何名様", "なんめいさま"), word("何名", "なんめい"),
            // 百、千的音變。「八百屋」（やおや）在下面另外排除
            word("三百", "さんびゃく"), word("六百", "ろっぴゃく"), word("八百", "はっぴゃく"),
            word("三千", "さんぜん"), word("八千", "はっせん"),
        )

    private val counterPattern = Regex(
        "(?<![0-9０-９一二三四五六七八九十百千万.])([0-9０-９]+|[一二三四五六七八九十]+)(${CounterReading.COUNTERS})",
    )

    /** 第一個能確定讀音的「數字＋單位」 */
    private fun firstCounter(text: String): Match? {
        for (match in counterPattern.findAll(text)) {
            val whole = match.value
            val (number, counter) = match.destructured
            val rest = text.substring(match.range.last + 1)
            if (whole == "十分") continue // 多半是「じゅうぶん」，交給分詞器
            if (counter == "分" && rest.startsWith("の")) {
                // 「三分の一」是さんぶん；「5分の休憩」才是ふん
                if (rest.drop(1).firstOrNull()?.let { it.isDigit() || it in "一二三四五六七八九十" } == true) continue
            }
            if (counter == "人" && rest.startsWith("前")) continue // 「二人前」是ににんまえ
            val reading = CounterReading.value(number)?.let { CounterReading.reading(it, counter) } ?: continue
            val part = RubyPart(whole, reading)
            // 時間長度後面的「後」讀「ご」（3時間後、5分後）。「後ろ」除外
            if (counter in listOf("時間", "分間", "分") && rest.startsWith("後") && !rest.startsWith("後ろ")) {
                return Match(match.range.first..match.range.last + 1, listOf(part, RubyPart("後", "ご")))
            }
            return Match(match.range, listOf(part))
        }
        return null
    }

    /** 最前面出現的待修詞 */
    fun first(text: String): Match? {
        val words = fixes.mapNotNull { (word, parts) ->
            val start = text.indexOf(word)
            if (start < 0 || (word == "八百" && text.startsWith("八百屋", start))) {
                null
            } else {
                Match(start until start + word.length, parts)
            }
        }
        return (words + listOfNotNull(firstCounter(text))).minByOrNull { it.range.first }
    }
}
