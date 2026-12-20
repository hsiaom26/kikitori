package dev.local.jatranslator.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class CaptionPipelineTest {
    private var delayMillis = 0L
    private var broken = false
    private var time = 0.0

    private fun TestScope.make() = CaptionPipeline(this) { text ->
        delay(delayMillis)
        if (broken) error("測試用失敗")
        "譯($text)"
    }

    /** 模擬收聽：同一段文字持續餵 seconds 秒 */
    private fun TestScope.hold(pipeline: CaptionPipeline, text: String, seconds: Double = 3.0) {
        val end = time + seconds
        while (time < end) {
            pipeline.feed(text, time)
            time += 0.25
            runCurrent()
        }
    }

    private val CaptionPipeline.japanese get() = lines.map { it.japanese }

    @Test
    fun draftThenFinal() = runTest {
        val p = make()
        p.draftPolicy = DraftPolicy.IMMEDIATE
        p.feed("今日はいい天気", 0.0)
        runCurrent()
        assertEquals("譯(今日はいい天気)", p.draft)
        hold(p, "今日はいい天気ですね。")
        assertEquals(listOf("今日はいい天気ですね。"), p.japanese)
        assertEquals("譯(今日はいい天気ですね。)", p.lines.single().chinese)
        assertEquals("", p.pending + p.draft)
    }

    @Test
    fun flushKeepsUnfinishedSentence() = runTest {
        val p = make()
        p.feed("お名前を教えて", 0.0)
        p.flush()
        runCurrent()
        assertEquals(listOf("お名前を教えて"), p.japanese)
        // 繼續時重開辨識，文字從空的開始
        p.newSource()
        hold(p, "ありがとうございます。")
        assertEquals(listOf("お名前を教えて", "ありがとうございます。"), p.japanese)
    }

    @Test
    fun clearDropsLateResultsAndOldText() = runTest {
        val p = make()
        hold(p, "一つ目の文章です。")
        delayMillis = 80
        hold(p, "一つ目の文章です。二つ目の文章です。", seconds = 1.0)
        p.clear("一つ目の文章です。二つ目の文章です。")
        advanceTimeBy(200)
        runCurrent()
        assertEquals(0, p.lines.size)
        delayMillis = 0
        hold(p, "一つ目の文章です。二つ目の文章です。")
        advanceTimeBy(200)
        assertEquals(0, p.lines.size)
    }

    @Test
    fun newSourceKeepsLinesAndAllowsRepeats() = runTest {
        val p = make()
        hold(p, "よろしくお願いします。")
        p.newSource()
        hold(p, "よろしくお願いします。")
        assertEquals(2, p.lines.size)
    }

    @Test
    fun failureCanBeRetried() = runTest {
        val p = make()
        broken = true
        hold(p, "駅はどこですか。")
        assertTrue(p.lines.single().failed)
        assertTrue(p.translationFailed)
        broken = false
        p.retryFailed()
        runCurrent()
        assertEquals("譯(駅はどこですか。)", p.lines.single().chinese)
        assertFalse(p.lines.single().failed)
        assertFalse(p.translationFailed)
    }

    @Test
    fun oldestLinesAreDropped() = runTest {
        val p = make()
        p.maxLines = 3
        var text = ""
        for (word in listOf("一番目", "二番目", "三番目", "四番目", "五番目")) {
            text += "これは${word}です。"
            hold(p, text)
        }
        assertEquals(listOf("これは三番目です。", "これは四番目です。", "これは五番目です。"), p.japanese)
    }

    /** 分段辨識：每段各自重新開始，不遺漏、不重複，真的重講照樣出現 */
    @Test
    fun segmentedRecognition() = runTest {
        val p = make()
        fun speak(sentence: String) {
            for (end in 3..sentence.length + 2 step 3) {
                p.feed(sentence.take(end), time)
                time += 0.25
                runCurrent()
            }
            p.endSegment(sentence)
            hold(p, "", seconds = 0.25)
        }
        speak("今日はいい天気ですね")
        speak("散歩に行きましょう")
        speak("散歩に行きましょう")
        assertEquals(listOf("今日はいい天気ですね", "散歩に行きましょう", "散歩に行きましょう"), p.japanese)
    }

    /** 已經定稿過的段落，之後不管下一段怎麼改都不能再出現 */
    @Test
    fun earlierSegmentsAreNeverReplayed() = runTest {
        val p = make()
        for (sentence in listOf("参加者は写真を楽しみました。", "警察によりますと午前10時過ぎでした。")) {
            hold(p, sentence, seconds = 1.0)
            p.endSegment(sentence)
        }
        val chase = "パトカーがおよそ500M追跡しました"
        hold(p, chase)
        for (revision in listOf("パトカー", "パトカーがおよそ500 M", "全然ちがう", "パトカーがおよそ500 M追跡しました。")) {
            hold(p, revision, seconds = 0.5)
        }
        p.endSegment("パトカーがおよそ500 M追跡しました。")
        runCurrent()
        assertEquals(1, p.japanese.count { it.startsWith("参加者") })
        assertEquals(1, p.japanese.count { it.startsWith("警察") })
    }

    @Test
    fun segmentEndingMidSentenceJoinsTheNextOne() = runTest {
        val p = make()
        p.endSegment("殺害しようとした疑いで")
        assertEquals(0, p.lines.size)
        assertEquals("殺害しようとした疑いで", p.pending)
        p.endSegment("男が逮捕されました")
        runCurrent()
        assertEquals(listOf("殺害しようとした疑いで男が逮捕されました"), p.japanese)
    }

    /** 定稿多了標點，仍沿用畫面上的暫譯，定稿翻譯回來前不會變空白 */
    @Test
    fun committedLineKeepsDraftEvenIfPunctuationChanges() = runTest {
        val p = make()
        p.draftPolicy = DraftPolicy.IMMEDIATE
        p.feed("そうですね今日は", 0.0)
        runCurrent()
        assertEquals("譯(そうですね今日は)", p.draft)
        delayMillis = 1_000 // 定稿翻譯還沒回來
        p.feed("そうですね、今日は暑いです。次の話", 0.25)
        runCurrent()
        assertEquals("譯(そうですね今日は)", p.lines.single().chinese)
        assertFalse(p.lines.single().isFinal)
    }

    /** 一直有新字進來時：只翻穩定的開頭，不含剛出現的句尾，而且不頻繁重翻 */
    @Test
    fun draftWaitsForStableTextWhileSpeaking() = runTest {
        val sources = mutableListOf<Pair<Double, String>>()
        val p = CaptionPipeline(this) { sources += time to it; "譯" }
        p.draftPolicy = DraftPolicy.ONE_SECOND
        val speech = "昨日は友達と一緒に新しいレストランへ行ってみたんですがあまりおいしくなかったです"
        // 每 0.25 秒多一個字
        for (length in 1..speech.length) {
            p.feed(speech.take(length), time)
            time += 0.25
            runCurrent()
        }
        assertTrue(sources.isNotEmpty())
        assertTrue(sources.first().first >= 3.0, "第一次暫譯在 ${sources.first().first} 秒")
        for ((at, source) in sources) {
            // 出現不到 1 秒的字（最後 4 個）不送
            val shown = (at / 0.25).toInt() + 1
            assertTrue(source.length <= shown - 4, "$at 秒送出了還沒穩定的字：$source")
        }
        sources.zipWithNext { a, b -> assertTrue(b.first - a.first >= 2.0) }
    }

    @Test
    fun revisedTailIsLeftOutOfDraft() {
        val stable = StableText()
        stable.add("明日は雨が降ると思い", 0.0)
        stable.add("明日は雨が降るとは思わない", 0.8)
        assertEquals("明日は雨が降ると", stable.prefix(1.0, 1.0))
        // 改過的版本也放久了，就整段算穩定
        assertEquals("明日は雨が降るとは思わない", stable.prefix(2.0, 1.0))
    }

    @Test
    fun noStableTextBeforeEnoughHistory() {
        val stable = StableText()
        stable.add("こんにちは", 5.0)
        assertEquals("", stable.prefix(5.5, 1.0))
        assertEquals("こんにちは", stable.prefix(6.0, 1.0))
    }

    @Test
    fun noDraftWhenDisabled() = runTest {
        val p = make()
        p.draftsEnabled = false
        p.feed("今日はいい天気", 0.0)
        runCurrent()
        assertEquals("", p.draft)
        hold(p, "今日はいい天気ですね。")
        assertEquals("譯(今日はいい天気ですね。)", p.lines.single().chinese)
    }

    /**
     * Fold 上實際看到的事件順序：定稿只涵蓋暫定文字的前半段，
     * 後半段（已經顯示、翻譯過）留在下一個暫定結果裡
     */
    @Test
    fun textBeyondTheSegmentFinalIsNotRepeated() = runTest {
        val p = make()
        val first = "警察によりますと午前三時半ごろ住宅で煙が上がりました。"
        val second = "この火事で木造の住宅がほぼ全焼しました。"
        hold(p, first)
        hold(p, first + second)
        assertEquals(listOf(first, second), p.japanese)
        p.endSegment(first)
        hold(p, "", seconds = 0.25)
        hold(p, second)
        assertEquals(listOf(first, second), p.japanese)
        // 後面接著說，只多出新的一句；下一次定稿也一樣
        val third = "焼け跡から一人が見つかりました。"
        hold(p, second + third)
        p.endSegment(second)
        hold(p, third)
        p.endSegment(third)
        runCurrent()
        assertEquals(listOf(first, second, third), p.japanese)
    }

    /** 定稿到達時，後半段還沒定稿：之後只出現一次 */
    @Test
    fun unfinishedTextBeyondTheSegmentFinalAppearsOnce() = runTest {
        val p = make()
        val first = "最初のニュースをお伝えしました。"
        hold(p, first)
        p.feed(first + "続いては天気", time)
        p.endSegment("最初のニュースをお伝えしました")
        // 下一個暫定結果緊接著到（實機約 10 毫秒），含著定稿沒涵蓋的部分
        hold(p, "続いては天気の情報です。")
        assertEquals(listOf(first, "続いては天気の情報です。"), p.japanese)
    }

    @Test
    fun noTranslatorCallsWhileTranslationIsOff() = runTest {
        val sources = mutableListOf<String>()
        val p = CaptionPipeline(this) { sources += it; "譯" }
        p.draftPolicy = DraftPolicy.IMMEDIATE
        p.translationEnabled = false
        hold(p, "今日はいい天気ですね。")
        assertTrue(sources.isEmpty())
        assertTrue(p.lines.single().skipped)
        // 重新打開：只翻之後的句子
        p.translationEnabled = true
        p.draftsEnabled = false
        hold(p, "今日はいい天気ですね。散歩に行きましょう。")
        assertEquals(listOf("散歩に行きましょう。"), sources)
        assertEquals(listOf("", "譯"), p.lines.map { it.chinese })
    }

    @Test
    fun turningTranslationOffDropsQueuedSentences() = runTest {
        delayMillis = 1_000
        val p = make()
        for (sentence in listOf("一つ目の文章です", "二つ目の文章です")) p.endSegment(sentence)
        runCurrent()
        p.translationEnabled = false
        advanceTimeBy(3_000)
        runCurrent()
        // 已經送出的那句照常回來，排隊的不再送
        assertEquals(listOf("譯(一つ目の文章です)", ""), p.lines.map { it.chinese })
        assertEquals(listOf(false, true), p.lines.map { it.skipped })
    }

    @Test
    fun longerPauseSettingKeepsSentenceTogether() = runTest {
        val p = make()
        p.pauseSeconds = 1.5 // 文字停住要 2.6 秒才斷
        hold(p, "今日はいい天気", seconds = 2.25)
        assertEquals(emptyList(), p.japanese)
        hold(p, "今日はいい天気", seconds = 1.0)
        assertEquals(listOf("今日はいい天気"), p.japanese)
    }

    @Test
    fun shorterPauseSettingCutsSooner() = runTest {
        val p = make()
        p.pauseSeconds = 0.2 // 文字停住 1.3 秒就斷
        hold(p, "今日はいい天気", seconds = 1.75)
        assertEquals(listOf("今日はいい天気"), p.japanese)
    }

    @Test
    fun signalStates() {
        val m = SignalMonitor()
        m.reset(0.0)
        assertEquals(SignalMonitor.State.HEARING, m.update(true, 0.2f, true, 1.0))
        assertEquals(SignalMonitor.State.NO_DATA, m.update(false, 0f, false, 5.0))
        assertEquals(SignalMonitor.State.SILENT, m.update(true, 0f, false, 6.0))
        var state = SignalMonitor.State.HEARING
        for (i in 0 until 30) state = m.update(true, 0.2f, false, 7 + i * 0.5)
        assertEquals(SignalMonitor.State.UNRECOGNIZED, state)
        assertEquals(SignalMonitor.State.HEARING, m.update(true, 0.2f, true, 22.0))
        m.reset(100.0)
        assertEquals(SignalMonitor.State.HEARING, m.update(true, 0.2f, false, 101.0))
    }
}
