package dev.local.jatranslator.core

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** 一句字幕。japanese 是辨識出的原文（英文模式下是英文）；chinese 是翻譯器的原始輸出（簡體），要顯示繁體時由畫面轉換 */
data class CaptionLine(
    val id: Int,
    val japanese: String,
    val chinese: String,
    val isFinal: Boolean = false,
    val failed: Boolean = false,
    /** 翻譯關閉時出現的句子，不會翻譯 */
    val skipped: Boolean = false,
)

/**
 * 辨識文字 → 斷句 → 草稿翻譯 → 整句翻譯。不依賴畫面，可以在電腦上測試。字幕只放在記憶體。
 * 所有方法和 scope 都要在同一個執行緒（App 裡是主執行緒）
 */
class CaptionPipeline(
    private val scope: CoroutineScope,
    private val translate: suspend (String) -> String,
) {
    var lines: List<CaptionLine> = emptyList()
        private set
    var pending = "" // 還在變化中的日文
        private set
    var draft = "" // pending 的草稿翻譯
        private set
    var translationFailed = false
        private set

    /** 各種斷句原因的次數，調整斷句用。只有數字 */
    val cutCounts = mutableMapOf<Segmenter.Reason, Int>()
    var maxLines = 200
    var draftPolicy = DraftPolicy.HALF_SECOND
    private val stableText = StableText()

    /** 暫譯會把還沒說完的整句一再重翻，前面的字跟著改。關掉後中文只出現定稿 */
    var draftsEnabled = true
        set(value) {
            field = value
            if (!value) {
                liveGeneration++ // 還沒回來的暫譯也丟掉
                clearDraft()
                onChange()
            }
        }
    /** 關掉後完全不呼叫翻譯器（含暫譯）。關閉期間的句子和還在排隊的句子之後也不補翻 */
    var translationEnabled = true
        set(value) {
            if (field == value) return
            field = value
            if (!value) {
                queue.forEach { job -> update(job.id) { it.copy(chinese = "", skipped = true) } }
                queue.clear()
                liveGeneration++
                clearDraft()
            }
            onChange()
        }
    var onChange: () -> Unit = {}

    // 語音辨識不會重複捲動，真的重講要照翻
    private val segmenter = Segmenter(skipRepeats = false)
    var pauseSeconds by segmenter::pauseSeconds

    /** 被聽的語言。換語言時清掉字幕：舊句子不能用新語言重翻 */
    var language: CaptionLanguage
        get() = segmenter.language
        set(value) {
            if (segmenter.language == value) return
            segmenter.language = value
            clear()
        }
    private var nextId = 0
    private val queue = ArrayDeque<CaptionLine>()
    private var finalRunning = false
    private var draftRunning = false
    private var draftSource = ""
    private var lastDraft = Double.NEGATIVE_INFINITY
    private var liveGeneration = 0 // 每確定一句就加一，丟掉過期的草稿
    private var epoch = 0 // 清除就加一，丟掉清除前還沒回來的結果

    /** 上一段停在話沒說完的地方，留著和下一段接起來 */
    private var carry = ""

    /**
     * partial：目前這個辨識段落的暫定文字。要定期呼叫（文字沒變也要），停頓斷句靠它觸發
     */
    fun feed(partial: String, now: Double, audioPause: Boolean = false, shortPause: Boolean = false) {
        val output = segmenter.update(language.join(carry, partial), now, audioPause, shortPause)
        output.reasons.forEach { cutCounts[it] = (cutCounts[it] ?: 0) + 1 }
        output.committed.forEach(::commit)
        var changed = output.committed.isNotEmpty()
        if (output.pending != pending) {
            pending = output.pending
            if (pending.isEmpty()) clearDraft()
            changed = true
        }
        if (changed) onChange()
        if (pending.isNotEmpty()) stableText.add(pending, now)
        requestDraft(now)
    }

    /**
     * 辨識段落定稿。定稿裡還沒切出去的部分成為一句，除非停在明顯沒說完的地方（留著和下一段接）。
     * 定稿只涵蓋一部分時（見 Segmenter.endSegment），後面已經處理過的文字不會重送，還沒切的部分繼續等
     */
    fun endSegment(text: String) {
        val rest = segmenter.endSegment(language.join(carry, text))
        if (rest == null) {
            carry = ""
            return
        }
        clearDraft()
        val sentence = rest.trim()
        if (sentence.isNotEmpty() && Clauses.isOpen(sentence, language)) {
            carry = sentence
            pending = sentence
        } else {
            if (sentence.count { it.isLetterOrDigit() } >= 2) commit(sentence)
            carry = ""
            pending = ""
        }
        onChange()
    }

    /** 辨識中斷、重新開始：還沒定稿的文字（partial）當作定稿，下一次辨識從空的開始 */
    fun interrupt(partial: String) {
        if (partial.isNotEmpty()) endSegment(partial)
        segmenter.reset()
    }

    /** 暫停或停止時：還沒斷句的內容直接成為一句，才不會不見 */
    fun flush() {
        val rest = pending.trim()
        if (rest.count { it.isLetterOrDigit() } >= 2) commit(rest)
        pending = ""
        carry = ""
        segmenter.reset()
        clearDraft()
        onChange()
    }

    /** 開始新的一次辨識（辨識文字從空的開始），保留畫面上的字幕 */
    fun newSource() {
        carry = ""
        segmenter.reset()
    }

    fun clear(keepingPosition: String = "") {
        carry = ""
        epoch++
        liveGeneration++
        lines = emptyList()
        queue.clear()
        pending = ""
        clearDraft()
        translationFailed = false
        // 收聽中清除：已經辨識過的文字不要又冒出來
        if (keepingPosition.isEmpty()) segmenter.reset() else segmenter.prime(keepingPosition)
        onChange()
    }

    /** 重新翻譯失敗的句子（例如下載完翻譯模型之後） */
    fun retryFailed() {
        if (!translationEnabled) return
        translationFailed = false
        lines.filter { it.failed }.forEach { line ->
            update(line.id) { it.copy(failed = false, isFinal = false) }
            queue.addLast(line)
        }
        onChange()
        runFinal()
    }

    private fun clearDraft() {
        stableText.clear()
        draft = ""
        draftSource = ""
    }

    private fun update(id: Int, change: (CaptionLine) -> CaptionLine) {
        lines = lines.map { if (it.id == id) change(it) else it }
    }

    private fun commit(sentence: String) {
        // 草稿翻的若是這句的前段，先沿用，畫面才不會閃成空白
        // 定稿常多了或移了標點，比對時忽略
        val shown = Segmenter.bare(draftSource)
        val reuse = shown.isNotEmpty() && Segmenter.bare(sentence).startsWith(shown.take(6))
        val line = CaptionLine(++nextId, sentence, if (reuse) draft else "", skipped = !translationEnabled)
        lines = (lines + line).takeLast(maxLines)
        if (translationEnabled) queue.addLast(line)
        liveGeneration++
        clearDraft()
        runFinal()
    }

    private fun requestDraft(now: Double) {
        if (!translationEnabled || !draftsEnabled || draftRunning || pending.isEmpty()) return
        val policy = draftPolicy
        if (now - lastDraft < policy.interval) return
        val source = stableText.prefix(now, policy.settle)
        if (source.length < policy.minLength || source == draftSource) return
        // 整段都穩定了（說話停頓）就翻；還在說的話，多累積一些字再重翻
        val settled = source == pending
        val grown = source.length - draftSource.length >= policy.minGrowth
        if (!settled && !grown) return
        draftRunning = true
        lastDraft = now
        val generation = liveGeneration
        scope.launch {
            try {
                val result = translate(source)
                if (generation == liveGeneration && pending.isNotEmpty()) {
                    draft = result
                    draftSource = source
                    onChange()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (generation == liveGeneration) draftSource = source // 同一段文字不重試
            } finally {
                draftRunning = false
            }
        }
    }

    private fun runFinal() {
        if (finalRunning) return
        val job = queue.removeFirstOrNull() ?: return
        finalRunning = true
        val startEpoch = epoch
        scope.launch {
            val result = try {
                Result.success(translate(job.japanese))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            if (startEpoch == epoch) {
                publish(job.id, result)
            }
            finalRunning = false
            runFinal()
        }
    }

    private fun publish(id: Int, result: Result<String>) {
        if (lines.none { it.id == id }) return
        update(id) { it.copy(chinese = result.getOrDefault(""), isFinal = true, failed = result.isFailure) }
        translationFailed = lines.any { it.failed }
        onChange()
    }
}
