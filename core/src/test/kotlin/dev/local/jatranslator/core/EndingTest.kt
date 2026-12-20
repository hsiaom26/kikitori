package dev.local.jatranslator.core

import kotlin.test.Test
import kotlin.test.assertEquals

class EndingTest {
    private fun segmenter() = Segmenter(skipRepeats = false)

    private fun Segmenter.first(text: String, after: Double, shortPause: Boolean = false): List<String> {
        update(text, 0.0, shortPause = shortPause)
        return update(text, after, shortPause = shortPause).committed
    }

    @Test
    fun endingWithQuietIsSentAfterShortWait() =
        assertEquals(listOf("明日は東京へ行きます"), segmenter().first("明日は東京へ行きます", 0.25, shortPause = true))

    @Test
    fun endingWithoutQuietWaitsABitLonger() {
        assertEquals(emptyList(), segmenter().first("明日は東京へ行きます", 0.25))
        assertEquals(listOf("明日は東京へ行きます"), segmenter().first("明日は東京へ行きます", 0.5))
    }

    @Test
    fun endingFollowedByPeriodIsNotDelayed() =
        assertEquals(listOf("そうでした。"), segmenter().first("そうでした。", 0.5))

    @Test
    fun otherEndingsStillWaitForIdle() = assertEquals(emptyList(), segmenter().first("明日は東京へ行くから", 0.5))

    @Test
    fun nextSentenceCutsImmediately() = assertEquals(
        listOf("雨が降りました", "電車は止まっています"),
        segmenter().run {
            val all = update("雨が降りました電車は止まっています", 0.0).committed
            all + update("雨が降りました電車は止まっています", 0.5).committed
        },
    )

    @Test
    fun continuationsAreNotCut() {
        listOf(
            "明日は行きますが雨なら", "本当にそうですね", "雨が降っていますので", "もし分かりましたら教えて",
            "人がますます増えて", "まだ分かりませんでした", "ご利用になりますお客様", "お待ちくださいませ",
            "よろしいでしょうか", "ありますでしょうか",
        ).forEach { assertEquals(null, Clauses.sentenceBreak(it, 4), it) }
    }

    @Test
    fun sentenceStartingLikeContinuationIsStillCut() =
        assertEquals("雨が降りました".length, Clauses.sentenceBreak("雨が降りましたしかし試合は", 4))

    @Test
    fun englishIsNotAffected() {
        val segmenter = segmenter().apply { language = CaptionLanguage.ENGLISH }
        assertEquals(emptyList(), segmenter.first("we visited です", 0.5, shortPause = true))
    }
}
