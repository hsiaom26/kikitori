package dev.local.jatranslator.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SegmenterTest {
    /** 依序餵入文字快照，每格 0.25 秒，最後停 5 秒讓尾句送出（沒說完的結尾要等比較久） */
    private fun Segmenter.run(frames: List<String>): List<String> {
        val out = mutableListOf<String>()
        var t = 0.0
        for (frame in frames + List(20) { frames.lastOrNull() ?: "" }) {
            out += update(frame, t).committed
            t += 0.25
        }
        return out
    }

    /** 模擬逐字出現，畫面最多顯示 window 個字 */
    private fun typing(text: String, window: Int = 1000, step: Int = 3) =
        (step until text.length + step step step).map { text.take(it).takeLast(window) }

    private val three = listOf("今日はいい天気ですね。", "散歩に行こうと思います。", "一緒にどうですか？")

    @Test
    fun splitsAtPunctuation() = assertEquals(three, Segmenter().run(typing(three.joinToString(""))))

    @Test
    fun splitsAfterPauseWithoutPunctuation() {
        val segmenter = Segmenter()
        assertEquals(listOf("今日はいい天気ですね"), segmenter.run(typing("今日はいい天気ですね")))
        assertEquals(
            listOf("散歩に行きましょう"),
            segmenter.run(typing("今日はいい天気ですね散歩に行きましょう").filter { it.length > 10 }),
        )
    }

    @Test
    fun latePeriodAddsNothing() {
        val segmenter = Segmenter()
        segmenter.run(listOf("今日はいい天気ですね"))
        assertEquals(emptyList(), segmenter.run(listOf("今日はいい天気ですね。")))
    }

    @Test
    fun revisedTailIsNotTranslatedAgain() {
        val segmenter = Segmenter()
        segmenter.run(listOf("私は東京の大学で勉強しています"))
        assertEquals(listOf("それから"), segmenter.run(listOf("私は東京の大学で勉強していました。それから")))
    }

    /** 新聞句：停在「疑いで」時多等，接上後半才成為一句 */
    @Test
    fun pauseAfterOpenEndingDoesNotSplit() {
        val segmenter = Segmenter(skipRepeats = false)
        val first = "母親を殺害しようとした疑いで"
        val whole = first + "男が現行犯逮捕されました。"
        // 文字停住約 2 秒
        val frames = List(9) { first } + whole
        assertEquals(listOf(whole), segmenter.run(frames))
    }

    @Test
    fun openEndingIsStillSentAfterLongPause() =
        assertEquals(listOf("逮捕されたのは"), Segmenter().run(listOf("逮捕されたのは") + List(16) { "逮捕されたのは" }))

    @Test
    fun punctuationAddedLaterDoesNotRepeatText() {
        val segmenter = Segmenter(skipRepeats = false)
        assertEquals(
            listOf("去年専用列車で中国を訪問した際厳戒体制が敷かれました"),
            segmenter.run(listOf("去年専用列車で中国を訪問した際厳戒体制が敷かれました")),
        )
        // 定稿時整段回頭加了標點，後面接新的內容
        assertEquals(
            listOf("続いてのニュースです。"),
            segmenter.run(listOf("去年、専用列車で中国を訪問した際、厳戒体制が敷かれました。続いてのニュースです。")),
        )
    }

    @Test
    fun longSentenceWithoutPunctuationBreaksAtClause() {
        val head = "政府は今回の地震を受けて被災した地域への支援を急ぐ考えを示していますが"
        val tail = "現地では道路の寸断が続き物資の輸送に時間がかかる状況となっていて住民からは早期の復旧を求める声が上がっていると地元の自治体が明らかにしました"
        val out = Segmenter(skipRepeats = false).run(typing(head + tail))
        assertEquals(head, out.first())
        assertEquals(head + tail, out.joinToString(""))
    }

    @Test
    fun audioPauseSplitsWithoutWaitingForTextIdle() {
        val segmenter = Segmenter(skipRepeats = false)
        val text = "警察が詳しい状況を調べていて"
        segmenter.update(text, 0.0, audioPause = false)
        // 辨識還在出字時不切
        assertEquals(emptyList(), segmenter.update(text, 0.25, audioPause = true).committed)
        val out = segmenter.update(text, 0.5, audioPause = true)
        assertEquals(listOf(text), out.committed)
        assertEquals(listOf(Segmenter.Reason.AUDIO_PAUSE), out.reasons)
        // 後面的話是新的一句
        assertEquals("容疑を認めています", segmenter.update(text + "容疑を認めています", 1.5).pending)
    }

    @Test
    fun audioPauseDoesNotSplitUnfinishedOrTinyText() {
        for (text in listOf("逮捕されたのは", "母親の首を", "えーと")) {
            val segmenter = Segmenter(skipRepeats = false)
            segmenter.update(text, 0.0)
            assertEquals(emptyList(), segmenter.update(text, 0.8, audioPause = true).committed, text)
        }
    }

    @Test
    fun pauseDetectorFollowsSpeechLevel() {
        val detector = PauseDetector()
        repeat(20) { detector.add(0.5f) }
        assertEquals(0.0, detector.quietSeconds)
        // 停頓時還有一點背景聲
        repeat(6) { detector.add(0.04f) }
        assertTrue(detector.quietSeconds >= 0.5)
        detector.add(0.4f)
        assertEquals(0.0, detector.quietSeconds)
        // 一直很大聲（例如背景音樂）就不算停頓
        repeat(30) { detector.add(0.3f) }
        assertEquals(0.0, detector.quietSeconds)
    }

    /** 錄影看到的情況：停頓定稿後，引擎重新整理格式（500M → 500 M），中途送回較短的版本 */
    @Test
    fun reformattedAndShorterRevisionsDoNotReplay() {
        val segmenter = Segmenter(skipRepeats = false)
        val first = "パトカーがおよそ500M追跡した後、乗用車は貨物車と衝突しました"
        assertEquals(listOf(first), segmenter.run(listOf(first)))
        val revised = "パトカーがおよそ500 M追跡した後、乗用車は貨物車と衝突しました。"
        val frames = listOf(
            "パトカーがおよそ500 M追跡", "パトカーがおよそ500 M追跡した後、乗用車は", revised,
        )
        assertEquals(emptyList(), segmenter.run(frames))
        assertEquals(listOf("運転手は逃走しました。"), segmenter.run(listOf(revised + "運転手は逃走しました。")))
    }

    /** 第二次錄影的情況：分兩句定稿後，引擎從頭重送整段（一開始只有幾個字），並補上標點 */
    @Test
    fun restreamFromTheStartDoesNotReplay() {
        val segmenter = Segmenter(skipRepeats = false)
        val first = "冬は道路などに降り積もった"
        val second = "雪を流す用水路となるため鯉は近くの池へ引っ越します"
        assertEquals(listOf(first), segmenter.run(listOf(first)))
        assertEquals(listOf(second), segmenter.run(listOf(first + second)))
        val revised = "冬は道路などに降り、積もった雪を流す用水路となるため、鯉は近くの池へ引っ越します。"
        // 重送時從很短的版本開始變長
        assertEquals(emptyList(), segmenter.run((2..revised.length step 3).map(revised::take) + revised))
    }

    /** 停在數字上多半還沒說完（1000匹 不能切成 10 和 00匹） */
    @Test
    fun pauseDoesNotSplitNumbers() {
        val segmenter = Segmenter(skipRepeats = false)
        segmenter.update("春から秋にかけておよそ10", 0.0)
        assertEquals(emptyList(), segmenter.update("春から秋にかけておよそ10", 0.8, audioPause = true).committed)
    }

    @Test
    fun primedTextIsSkipped() {
        val segmenter = Segmenter()
        segmenter.prime("これは前の字幕です。")
        assertEquals(listOf("新しい文章です。"), segmenter.run(listOf("これは前の字幕です。新しい文章です。")))
    }

    @Test
    fun longTextIsForcedApartWithoutLoss() {
        val segmenter = Segmenter()
        val long = (0 until 200).joinToString("") { (0x4E00 + it).toChar().toString() }
        val out = segmenter.run(typing(long))
        assertEquals(long, out.joinToString(""))
        assertTrue(out.all { it.length <= segmenter.maxLength })
    }
}
