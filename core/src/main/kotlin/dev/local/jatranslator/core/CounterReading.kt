package dev.local.jatranslator.core

/** 數字＋單位的讀音（1〜99）。分詞器在這裡常標錯，例如「四時」「2人」「一本」 */
object CounterReading {
    const val COUNTERS = "人|時間|分間|時|分|本|個|枚|つ|歳" // 長的要排前面

    private val tens = listOf(
        "", "じゅう", "にじゅう", "さんじゅう", "よんじゅう", "ごじゅう", "ろくじゅう", "ななじゅう", "はちじゅう", "きゅうじゅう",
    )
    private val ones = listOf("", "いち", "に", "さん", "よん", "ご", "ろく", "なな", "はち", "きゅう")
    private val kanjiDigits = "一二三四五六七八九"

    /** 「12」「１２」「十二」→ 12。超出範圍或寫法不認得回傳 null */
    fun value(text: String): Int? {
        val halfWidth = text.map { if (it in '０'..'９') '0' + (it - '０') else it }.joinToString("")
        halfWidth.toIntOrNull()?.let { return it.takeIf { n -> n in 1..99 } }
        fun digit(s: String): Int? =
            if (s.length == 1) (kanjiDigits.indexOf(s[0]) + 1).takeIf { it > 0 } else null
        val parts = text.split("十")
        if (parts.size == 1) return digit(parts[0])
        if (parts.size != 2) return null
        val high = (if (parts[0].isEmpty()) 1 else digit(parts[0])) ?: return null
        val low = (if (parts[1].isEmpty()) 0 else digit(parts[1])) ?: return null
        return high * 10 + low
    }

    fun reading(number: Int, counter: String): String? {
        if (number !in 1..99) return null
        val ten = number / 10
        val one = number % 10
        val regular = tens[ten] + ones[one]
        fun hour() = tens[ten] + (mapOf(4 to "よ", 7 to "しち", 9 to "く")[one] ?: ones[one])

        // 個位數會變音的單位：tail[個位] 是整段「個位＋單位」；tail[0] 用在整十
        fun changing(suffix: String, tail: Map<Int, String>): String =
            if (one == 0) {
                tens[ten].dropLast(3) + tail.getValue(0) // 去掉「じゅう」換成促音形
            } else {
                tens[ten] + (tail[one] ?: (ones[one] + suffix))
            }

        return when (counter) {
            // 「時間」可以超過 24 小時
            "時間" -> hour() + "じかん"
            "分間" -> reading(number, "分") + "かん"
            "人" -> when (number) {
                1 -> "ひとり"
                2 -> "ふたり"
                else -> (if (one == 4) tens[ten] + "よ" else regular) + "にん"
            }
            "時" -> if (number <= 24) hour() + "じ" else null
            "分" -> changing(
                "ふん",
                mapOf(0 to "じゅっぷん", 1 to "いっぷん", 3 to "さんぷん", 4 to "よんぷん", 6 to "ろっぷん", 8 to "はっぷん"),
            )
            "本" -> changing("ほん", mapOf(0 to "じゅっぽん", 1 to "いっぽん", 3 to "さんぼん", 6 to "ろっぽん", 8 to "はっぽん"))
            "個" -> changing("こ", mapOf(0 to "じゅっこ", 1 to "いっこ", 6 to "ろっこ", 8 to "はっこ"))
            "歳" -> if (number == 20) {
                "はたち"
            } else {
                changing("さい", mapOf(0 to "じゅっさい", 1 to "いっさい", 8 to "はっさい"))
            }
            "枚" -> regular + "まい"
            "つ" -> listOf("ひとつ", "ふたつ", "みっつ", "よっつ", "いつつ", "むっつ", "ななつ", "やっつ", "ここのつ")
                .getOrNull(number - 1)
            else -> null
        }
    }
}
