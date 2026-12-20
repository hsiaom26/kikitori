package dev.local.jatranslator.core

/**
 * 暫譯的時機。日文的動詞和否定常在句尾，句尾又是辨識最常修改的部分，一出字就翻會一直改。
 * 時間單位是秒
 */
data class DraftPolicy(
    /** 文字要這麼久沒有再改，才算穩定、可以拿去翻 */
    val settle: Double,
    /** 兩次暫譯至少隔多久 */
    val interval: Double,
    /** 穩定的部分至少幾個字才翻 */
    val minLength: Int,
    /** 說話還沒停時，穩定部分要比上次多這麼多字才重翻 */
    val minGrowth: Int,
) {
    companion object {
        val IMMEDIATE = DraftPolicy(settle = 0.0, interval = 0.5, minLength = 4, minGrowth = 1)
        val HALF_SECOND = DraftPolicy(settle = 0.5, interval = 1.0, minLength = 7, minGrowth = 3)
        val ONE_SECOND = DraftPolicy(settle = 1.0, interval = 2.0, minLength = 10, minGrowth = 6)
        val SLOWEST = DraftPolicy(settle = 1.5, interval = 3.0, minLength = 15, minGrowth = 10)
    }
}

/** 記住最近一段時間的文字，找出這段時間內都沒改過的開頭部分 */
internal class StableText {
    private val history = ArrayDeque<Pair<Double, String>>()

    fun clear() = history.clear()

    fun add(text: String, now: Double) {
        if (history.lastOrNull()?.second != text) history.addLast(now to text)
    }

    /** 從 now - settle 到現在都沒變的開頭。歷史還不夠久時回傳空字串 */
    fun prefix(now: Double, settle: Double): String {
        val since = now - settle
        // 只需要保留「since 當下的版本」和之後的版本
        while (history.size > 1 && history[1].first <= since) history.removeFirst()
        val first = history.firstOrNull() ?: return ""
        if (first.first > since) return ""
        var length = first.second.length
        for ((_, text) in history) length = minOf(length, first.second.commonPrefixWith(text).length)
        return first.second.substring(0, length)
    }
}
