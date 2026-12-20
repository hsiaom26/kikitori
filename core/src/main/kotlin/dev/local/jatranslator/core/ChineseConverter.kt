package dev.local.jatranslator.core

/**
 * 簡體轉繁體（台灣字形），用 OpenCC 的字典做最長詞優先比對。只轉字形，不改用詞。
 * 這是簡化的實作：沒有用到 OpenCC s2tw 的全部字典。建立時要讀字典，不要在主執行緒做
 */
class ChineseConverter {
    private val toTraditional = Dictionary("STPhrases", "STCharacters")
    private val toTaiwan = Dictionary("TWVariants")

    fun toTaiwanTraditional(text: String): String = toTaiwan.convert(toTraditional.convert(text))

    private class Dictionary(vararg names: String) {
        private val entries = HashMap<String, String>(60_000)
        private val longest: Int

        init {
            for (name in names) {
                val stream = requireNotNull(ChineseConverter::class.java.getResourceAsStream("/opencc/$name.txt")) {
                    "缺少字典 $name"
                }
                stream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        val tab = line.indexOf('\t')
                        if (tab <= 0 || line.startsWith("#")) continue
                        // 有多個候選時用第一個
                        entries.putIfAbsent(line.substring(0, tab), line.substring(tab + 1).substringBefore(' '))
                    }
                }
            }
            longest = entries.keys.maxOf { it.length }
        }

        fun convert(text: String): String = buildString(text.length) {
            var i = 0
            while (i < text.length) {
                var length = minOf(longest, text.length - i)
                var hit: String? = null
                while (length > 0) {
                    hit = entries[text.substring(i, i + length)]
                    if (hit != null) break
                    length--
                }
                if (hit == null) {
                    append(text[i])
                    i++
                } else {
                    append(hit)
                    i += length
                }
            }
        }
    }
}
