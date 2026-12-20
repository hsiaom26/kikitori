package dev.local.jatranslator.core

/**
 * 從音量找說話的停頓。每段聲音（固定長度）給一次最大音量。
 * 門檻跟著最近的說話音量走，有些微背景聲也找得到停頓；背景音樂很大聲時找不到，改由文字規則斷句
 */
class PauseDetector(private val chunkSeconds: Double = 0.1) {
    private var speechLevel = 0f // 最近的說話音量，慢慢往下掉
    private var quietChunks = 0

    /** 目前已經連續安靜幾秒 */
    val quietSeconds get() = quietChunks * chunkSeconds

    fun add(peak: Float) {
        speechLevel = maxOf(peak, speechLevel * DECAY)
        val threshold = maxOf(FLOOR, speechLevel * RATIO)
        quietChunks = if (peak < threshold) quietChunks + 1 else 0
    }

    private companion object {
        const val DECAY = 0.98f // 每 0.1 秒；約 3.5 秒減半
        const val RATIO = 0.15f
        const val FLOOR = 0.01f
    }
}
