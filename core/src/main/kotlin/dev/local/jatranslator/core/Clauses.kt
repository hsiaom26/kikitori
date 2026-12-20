package dev.local.jatranslator.core

/**
 * 從句尾的形式猜「話還沒說完」。只是粗略判斷：看最後幾個假名（英文看最後一個字），不做文法分析
 */
internal object Clauses {
    /**
     * 停在這些結尾時，話幾乎確定還沒說完。只列很有把握的：「て、で、が、けど」之類是子句交界，
     * 說話停在那裡就切開翻，不然句子會一直黏下去
     */
    private val OPEN_ENDINGS = listOf("を", "の", "は", "に", "と", "も", "疑いで")

    /** 沒有標點的長句要硬切時，優先切在這些子句結尾的後面 */
    private val BREAK_AFTER = listOf(
        "けれども", "けれど", "ですが", "ますが", "したが", "ところ", "一方で", "ており", "まして",
        "ましたが", "ので", "ため", "として", "について", "けど", "疑いで",
    )

    /** 英文停在這些字上，後面幾乎一定還有話 */
    private val OPEN_WORDS = setOf(
        "a", "an", "the", "and", "or", "but", "because", "if", "of", "to", "with", "for", "from",
        "my", "your", "our", "their",
    )

    /** 敬體裡幾乎一定是句尾的形式。常體（だ、た、る）太容易誤判，不列 */
    private val SENTENCE_ENDINGS = listOf("ます", "ました", "ません", "ましょう", "です", "でした", "でしょう", "ください")

    /** 句尾後面接這些，話還沒完（行きますが、そうですね、なりましたら、ますます、くださいませ） */
    private val CONTINUATIONS = listOf(
        "が", "け", "の", "か", "ね", "よ", "し", "と", "な", "ら", "り", "ぞ", "っ", "わね", "わよ", "もの", "もん",
        "まし", "ませ", "ます", "まで", "でしょ", "ため", "場合", "方々", "お客",
    )

    /** 開頭和上面一樣，但其實是下一句 */
    private val NEW_SENTENCES = listOf("しかし", "かなり", "なお", "よろしく", "ところで")

    fun endsSentence(text: String): Boolean = SENTENCE_ENDINGS.any(text::endsWith)

    /**
     * 句尾後面已經接了下一句的話，回傳切開的位置（切在回傳值之前），沒有回傳 null。
     * atLeast：切出來的句子至少幾個字
     */
    fun sentenceBreak(text: String, atLeast: Int): Int? =
        (atLeast..text.length - 2).firstOrNull { at ->
            val head = text.substring(0, at)
            val ending = SENTENCE_ENDINGS.firstOrNull(head::endsWith) ?: return@firstOrNull false
            val rest = text.substring(at).trimStart()
            when {
                // 標點交給標點規則
                rest.length < 2 || rest[0] in "、､,，" || rest[0] in Segmenter.TERMINATORS -> false
                head.endsWith("ますます") -> false
                ending == "ません" && rest.startsWith("で") -> false // ませんでした
                else -> NEW_SENTENCES.any(rest::startsWith) || CONTINUATIONS.none(rest::startsWith)
            }
        }

    fun isOpen(text: String, language: CaptionLanguage = CaptionLanguage.JAPANESE): Boolean {
        if (language == CaptionLanguage.ENGLISH) {
            val spoken = text.trimEnd()
            val last = spoken.takeLastWhile { it.isLetter() }.lowercase()
            return spoken.endsWith(',') || spoken.lastOrNull()?.isDigit() == true || last in OPEN_WORDS
        }
        val trimmed = text.trimEnd('、', '､', '，', ',', ' ')
        // 停在數字上多半還沒說完（「1000匹」不能切成 10 和 00匹）
        val endsWithNumber = trimmed.lastOrNull()?.isDigit() == true
        return trimmed.length < text.length || endsWithNumber || OPEN_ENDINGS.any(trimmed::endsWith)
    }

    /** head 裡最後一個適合切開的位置（切在回傳值之前）；找不到或太前面回傳 null */
    fun lastBreak(head: String, atLeast: Int): Int? =
        BREAK_AFTER.mapNotNull { word ->
            val at = head.lastIndexOf(word)
            if (at < 0) null else at + word.length
        }.filter { it >= atLeast }.maxOrNull()
}
