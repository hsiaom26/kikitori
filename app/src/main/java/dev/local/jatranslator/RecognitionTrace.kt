package dev.local.jatranslator

import android.os.SystemClock

/**
 * 診斷用：辨識引擎送了什麼事件。只輸出事件種類、時間、字數和相似度，不輸出任何文字。
 * 只放在記憶體（最多 600 筆），不寫檔、不寫 log。讀取：
 * adb shell dumpsys activity service dev.local.jatranslator/.ListenService
 * 只在主執行緒使用
 */
object RecognitionTrace {
    private val events = ArrayDeque<String>()
    private var lastSegment = "" // 只用來算相似度，不輸出
    private var start = SystemClock.elapsedRealtime()

    fun reset() {
        events.clear()
        lastSegment = ""
        recentLines.clear()
        start = SystemClock.elapsedRealtime()
    }

    fun event(kind: String) = add(kind)

    fun partial(text: String) = add("P    ${describe(text)}")

    fun segment(kind: String, text: String) {
        add("$kind ${describe(text)}")
        lastSegment = bare(text)
    }

    private val recentLines = ArrayDeque<String>() // 只用來比對重複，不輸出

    fun line(japanese: String) {
        val now = bare(japanese)
        // 和最近幾句的最大相似度；很高代表重複送出
        val same = recentLines.maxOfOrNull { similarity(now, it) } ?: 0
        recentLines.addLast(now)
        if (recentLines.size > 8) recentLines.removeFirst()
        add("  → 清單新增一句，${japanese.length} 字，和最近的句子最多相同 $same%")
    }

    fun dump(): List<String> = events.toList()

    private fun add(value: String) {
        events.addLast("%7.2f  %s".format((SystemClock.elapsedRealtime() - start) / 1000.0, value))
        while (events.size > 600) events.removeFirst()
    }

    private fun bare(text: String) = text.filter { it.isLetterOrDigit() }

    /** 字數；以及和上一段開頭有幾個百分比相同（高代表引擎又送了上一段） */
    private fun describe(text: String): String {
        val now = bare(text)
        if (lastSegment.isEmpty() || now.isEmpty()) return "字數 ${now.length}"
        val same = prefixSimilarity(now, lastSegment)
        return "字數 ${now.length}，和上一段開頭相同 $same%（上一段 ${lastSegment.length} 字）"
    }

    /** 整句對整句的相似度 */
    private fun similarity(a: String, b: String): Int {
        val longest = maxOf(a.length, b.length, 1)
        return 100 * (longest - distances(a, b)[b.length]) / longest
    }

    /** now 和 other 最像的開頭有多像 */
    private fun prefixSimilarity(now: String, other: String): Int =
        (100 * (now.length - distances(now, other).min()) / maxOf(now.length, 1)).coerceAtLeast(0)

    private fun distances(a: String, b: String): IntArray {
        var distance = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            for (j in 1..b.length) {
                val replace = distance[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                next[j] = minOf(replace, distance[j] + 1, next[j - 1] + 1)
            }
            distance = next
        }
        return distance
    }
}
