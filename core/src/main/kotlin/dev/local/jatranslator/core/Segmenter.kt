package dev.local.jatranslator.core

/**
 * 把「目前這個辨識段落的文字」切成一句一句。時間單位是秒。
 *
 * 辨識引擎會不斷修正同一段（改漢字、加標點和空格，有時暫時送回較短的版本），所以不能只用字數記進度。
 * 做法是記住已經送出的文字，每次用相似度找出它在新版本裡對到哪裡，後面的才是還沒處理的。
 * 只會往後走：找位置不順利時寧可少送，也不把送過的句子再送一次。段落定稿時呼叫 endSegment，換辨識工作時呼叫 reset。
 * 文字沒變也要每 0.25 秒呼叫，停頓斷句靠它觸發
 */
class Segmenter(
    /** 略過和最近幾句完全相同的句子（讀畫面時防重複）。語音辨識來源要設 false */
    private val skipRepeats: Boolean = true,
    private val punctuationDelay: Double = 0.7, // 以句號結尾時，等多久確認不再修改
    val maxLength: Int = 90, // 一直沒有句號時的強制斷句長度。新聞的句子很長
    private val pauseMinLength: Int = 6, // 停頓斷句最少幾個字，免得切得太碎
) {
    /** 這一句為什麼在這裡切 */
    enum class Reason { PUNCTUATION, ENDING, AUDIO_PAUSE, TEXT_IDLE, TOO_LONG }

    data class Output(val committed: List<String>, val pending: String, val reasons: List<Reason> = emptyList())

    /** 換語言要接著呼叫 reset */
    var language = CaptionLanguage.JAPANESE

    private val english get() = language == CaptionLanguage.ENGLISH

    /** 同樣的內容英文需要的字元數多很多 */
    private val lengthLimit get() = if (english) maxLength * 5 / 2 else maxLength
    private val pauseLimit get() = if (english) pauseMinLength * 2 else pauseMinLength

    /** 使用者設定的停頓秒數：調長句子比較不碎，調短句子比較短。下面幾個等待時間跟著它增減 */
    var pauseSeconds = DEFAULT_PAUSE

    /** 文字停止變化多久後，視為一句結束 */
    private val idleDelay get() = pauseSeconds + 1.1

    /** 停在明顯沒說完的地方（…を、…のは）時多等一下 */
    private val openIdleDelay get() = pauseSeconds + 2.0

    /** 聽到停頓後，文字也要這麼久沒變（等辨識跟上） */
    private val pauseSettle get() = minOf(0.4, pauseSeconds)

    private var consumed = "" // 這一段裡已經送出的文字（不含標點）
    private val recent = ArrayDeque<String>()
    private var lastPending = ""
    private var lastChange = 0.0

    /** 這一段裡已經有的文字不再處理 */
    fun prime(snapshot: String) {
        consumed = bare(normalize(snapshot, language))
        lastPending = ""
    }

    /** 新的辨識段落（文字從空的開始） */
    fun reset() {
        consumed = ""
        recent.clear()
        lastPending = ""
    }

    /**
     * 段落定稿。實機看到的行為：定稿常常只涵蓋暫定文字的前半段，後半段留在下一個暫定結果裡，
     * 例如暫定 107 字 → 定稿 65 字 → 下一個暫定 42 字。
     *
     * 已送出的文字超出定稿範圍時：只扣掉定稿涵蓋的部分，超出的繼續記著，回傳 null。
     * 否則回傳定稿裡還沒送出的部分（呼叫端處理），下一段從頭開始
     */
    fun endSegment(finalText: String): String? {
        val final = bare(normalize(finalText, language))
        if (consumed.isNotEmpty() && final.isNotEmpty()) {
            // 已送出的文字裡，前多少字最像這個定稿
            val covered = closestPrefix(final, consumed).first
            if (consumed.length - covered >= MIN_CARRIED) {
                consumed = consumed.substring(covered)
                return null
            }
        }
        val rest = unprocessed(normalize(finalText, language))
        consumed = ""
        lastPending = ""
        return rest
    }

    /** audioPause：聲音停頓達到設定秒數；shortPause：聲音剛安靜下來（SHORT_PAUSE），只用在日文句尾 */
    fun update(snapshot: String, now: Double, audioPause: Boolean = false, shortPause: Boolean = false): Output {
        val whole = normalize(snapshot, language)
        var pending = unprocessed(whole)
        if (pending != lastPending) {
            lastPending = pending
            lastChange = now
        }
        val stableFor = now - lastChange
        val committed = mutableListOf<String>()
        val reasons = mutableListOf<Reason>()

        while (pending.isNotEmpty()) {
            var cut: Int? = null
            var reason = Reason.PUNCTUATION
            val first = pending.indices.firstOrNull { endsSentence(pending, it) } ?: -1
            if (first >= 0) {
                var end = first + 1
                while (end < pending.length && endsSentence(pending, end)) end++
                // 句號後面已經有新內容，或停了一小段時間
                if (pending.length - end >= 2 || (end == pending.length && stableFor >= punctuationDelay)) cut = end
            }
            // 日文敬體句尾後面已經接了下一句
            if (cut == null && !english) {
                cut = Clauses.sentenceBreak(pending, ENDING_MIN_LENGTH)?.takeIf { it <= lengthLimit }
                if (cut != null) reason = Reason.ENDING
            }
            if (cut == null && pending.length > lengthLimit) {
                val head = pending.substring(0, lengthLimit)
                // 英文優先切在逗號後面，其次才是單字之間的空格
                val comma = if (english) head.lastIndexOf(", ") else -1
                val soft = if (comma >= lengthLimit / 3) comma else head.indexOfLast { it in SOFT_BREAKS }
                reason = Reason.TOO_LONG
                var forced = if (soft >= 20) soft + 1 else Clauses.lastBreak(head, 20) ?: (lengthLimit - 10)
                if (pending[forced - 1].isHighSurrogate()) forced--
                cut = forced
            }
            // 停在日文敬體句尾：不用等設定的停頓秒數
            val spoken = pending.trimEnd { it in TERMINATORS }
            val wait = if (shortPause) ENDING_PAUSED_SETTLE else ENDING_SETTLE
            if (cut == null && !english && spoken.length >= ENDING_MIN_LENGTH &&
                Clauses.endsSentence(spoken) && stableFor >= wait
            ) {
                cut = pending.length
                reason = Reason.ENDING
            }
            val open = Clauses.isOpen(pending, language)
            if (cut == null && audioPause && !open && stableFor >= pauseSettle && pending.length >= pauseLimit) {
                cut = pending.length
                reason = Reason.AUDIO_PAUSE
            }
            if (cut == null && stableFor >= (if (open) openIdleDelay else idleDelay) && pending.length >= 2) {
                cut = pending.length
                reason = Reason.TEXT_IDLE
            }
            val end = cut ?: break

            val sentence = pending.substring(0, end)
            val trimmed = sentence.trim()
            // 只剩一個字的碎片（多半是修正殘留）不送翻譯
            if (trimmed.count { it.isLetterOrDigit() } >= 2 && !(skipRepeats && trimmed in recent)) {
                committed += trimmed
                reasons += reason
                recent.addLast(trimmed)
                if (recent.size > 6) recent.removeFirst()
            }
            val rest = pending.substring(end)
            pending = stripLeading(rest)
            // 用目前這個版本更新「已送出」的內容（pending 一定是 whole 的結尾）
            consumed = bare(whole.dropLast(pending.length))
        }
        lastPending = pending
        return Output(committed, pending, reasons)
    }

    /** 回傳 snapshot 中尚未送出的部分。比對時忽略標點和空格 */
    private fun unprocessed(snapshot: String): String {
        if (consumed.isEmpty()) return stripLeading(snapshot)
        // plain 是去掉標點的 snapshot；origin[i] 是 plain 第 i 個字在 snapshot 的位置
        val origin = snapshot.indices.filter { snapshot[it] !in PUNCTUATION }
        val plain = origin.joinToString("") { snapshot[it].toString() }

        val (end, distance) = closestPrefix(consumed, plain)

        if (end == 0) return ""
        var from = origin[end - 1] + 1
        // 英文不從單字中間接下去（送出 work 之後辨識改成 working，不能剩下 ing）
        if (english && snapshot[from - 1].isLetterOrDigit()) {
            while (from < snapshot.length && (snapshot[from].isLetterOrDigit() || snapshot[from] in APOSTROPHES)) from++
        }
        val rest = snapshot.substring(from)
        // 句尾被改過時，緊接著的句號之前都算舊內容
        if (distance > 0) {
            val period = (0 until minOf(rest.length, REVISED_TAIL)).lastOrNull { endsSentence(rest, it) } ?: -1
            if (period >= 0) return stripLeading(rest.substring(period + 1))
        }
        return stripLeading(rest)
    }

    /** text 的哪個開頭最像 query：回傳（字數, 編輯距離）。一樣像時取長度最接近的 */
    private fun closestPrefix(query: String, text: String): Pair<Int, Int> {
        // distance[j]：query 和 text 前 j 個字的編輯距離
        var distance = IntArray(text.length + 1) { it }
        for (i in 1..query.length) {
            val next = IntArray(text.length + 1)
            next[0] = i
            for (j in 1..text.length) {
                // 英文定稿常改大小寫
                val replace = distance[j - 1] + if (query[i - 1].equals(text[j - 1], ignoreCase = true)) 0 else 1
                next[j] = minOf(replace, distance[j] + 1, next[j - 1] + 1)
            }
            distance = next
        }
        val end = distance.indices.minWith(
            compareBy<Int> { distance[it] }.thenBy { kotlin.math.abs(it - query.length) },
        )
        return end to distance[end]
    }

    /** text[index] 是不是句尾標點。英文的「.」還要排除小數和常見縮寫 */
    private fun endsSentence(text: String, index: Int): Boolean {
        val c = text[index]
        if (c in TERMINATORS) return true
        if (!english || c != '.') return false
        val next = text.getOrNull(index + 1)
        if (next != null && !next.isWhitespace() && next !in "\"'”’).!?") return false
        val word = text.substring(0, index).takeLastWhile { it.isLetter() || it == '.' }
        // 單一字母（J. K.）和中間有點的（U.S、e.g）也當縮寫
        return !(word.length == 1 && word != "I" || '.' in word.trim('.') || word.lowercase() in ABBREVIATIONS)
    }

    companion object {
        private const val APOSTROPHES = "'’"
        private val ABBREVIATIONS = setOf("mr", "mrs", "ms", "dr", "prof", "st", "vs", "jr", "sr", "mt")

        const val DEFAULT_PAUSE = 0.5

        /** 聲音安靜這麼久就算 shortPause */
        const val SHORT_PAUSE = 0.2
        private const val ENDING_PAUSED_SETTLE = 0.2 // 句尾＋聲音安靜時，文字要多久沒變
        private const val ENDING_SETTLE = 0.4 // 句尾但聽不出停頓時
        private const val ENDING_MIN_LENGTH = 4
        private const val REVISED_TAIL = 4
        private const val MIN_CARRIED = 2
        const val TERMINATORS = "。！？!?｡"
        private const val SOFT_BREAKS = "、､,， "
        private const val LEADING_JUNK = TERMINATORS + SOFT_BREAKS + "."

        private const val PUNCTUATION = TERMINATORS + SOFT_BREAKS + ".．「」『』"

        internal fun bare(text: String) = text.filterNot { it in PUNCTUATION }

        /** 換行接起來（英文補空格，日文不補），連續空白縮成一個 */
        fun normalize(text: String, language: CaptionLanguage = CaptionLanguage.JAPANESE): String =
            text.split('\n', '\r').map { it.trim() }.filter { it.isNotEmpty() }
                .joinToString(if (language == CaptionLanguage.ENGLISH) " " else "")
                .replace(Regex(" {2,}"), " ")

        private fun stripLeading(text: String) = text.dropWhile { it in LEADING_JUNK }
    }
}
