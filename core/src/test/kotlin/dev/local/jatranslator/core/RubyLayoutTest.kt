package dev.local.jatranslator.core

import kotlin.test.Test
import kotlin.test.assertEquals

class RubyLayoutTest {
    private fun layout(vararg parts: RubyPart) =
        RubyLayout.units(parts.toList()).map { unit -> unit.pieces.joinToString("") { it.text } }

    @Test
    fun punctuationStaysOffLineStart() =
        assertEquals(listOf("駅。", "で", "す。」"), layout(RubyPart("駅", "えき"), RubyPart("。です。」")))

    @Test
    fun openingBracketStaysWithNext() =
        assertEquals(listOf("は", "「駅」"), layout(RubyPart("は「"), RubyPart("駅", "えき"), RubyPart("」")))

    @Test
    fun wordsAndNumbersStayTogether() =
        assertEquals(listOf("YouTube", "の", "300", "円"), layout(RubyPart("YouTubeの300"), RubyPart("円", "えん")))

    @Test
    fun smallKanaStaysOffLineStart() =
        assertEquals(listOf("ちょっ", "と"), layout(RubyPart("ちょっと")))

    @Test
    fun readingStaysOnItsKanji() {
        val unit = RubyLayout.units(listOf(RubyPart("駅", "えき"), RubyPart("。"))).single()
        assertEquals(listOf(RubyPart("駅", "えき"), RubyPart("。")), unit.pieces)
    }
}
