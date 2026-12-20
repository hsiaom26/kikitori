package dev.local.jatranslator.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EnglishTest {
    private fun segmenter() = Segmenter(skipRepeats = false).apply { language = CaptionLanguage.ENGLISH }

    private fun Segmenter.run(frames: List<String>): List<String> {
        val out = mutableListOf<String>()
        var t = 0.0
        for (frame in frames + List(20) { frames.lastOrNull() ?: "" }) {
            out += update(frame, t).committed
            t += 0.25
        }
        return out
    }

    private fun typing(text: String, step: Int = 4) = (step until text.length + step step step).map { text.take(it) }

    @Test
    fun splitsAtPeriods() = assertEquals(
        listOf("The weather is nice today.", "Shall we take a walk?"),
        segmenter().run(typing("The weather is nice today. Shall we take a walk?")),
    )

    @Test
    fun decimalsAndAbbreviationsStayTogether() {
        val text = "Mr. Smith paid 3.5 dollars in the U.S. last week."
        assertEquals(listOf(text), segmenter().run(listOf(text)))
    }

    @Test
    fun longSpeechIsCutBetweenWords() {
        val words = List(80) { "word$it" }
        val sentences = segmenter().run(typing(words.joinToString(" "), step = 7))
        assertTrue(sentences.size > 1)
        assertEquals(words, sentences.flatMap { it.split(" ") })
    }

    @Test
    fun extendedWordLeavesNoFragment() {
        val segmenter = segmenter()
        assertEquals(listOf("I really like work"), segmenter.run(listOf("I really like work")))
        assertEquals(listOf("every day"), segmenter.run(listOf("I really like working every day")))
    }

    @Test
    fun capitalizationChangeIsNotRepeated() {
        val segmenter = segmenter()
        segmenter.run(listOf("we went to tokyo yesterday"))
        assertEquals(emptyList(), segmenter.run(listOf("We went to Tokyo yesterday.")))
    }

    @Test
    fun openEndingCarriesIntoNextSegmentWithSpace() {
        assertTrue(Clauses.isOpen("I want to", CaptionLanguage.ENGLISH))
        assertEquals("I want to go", CaptionLanguage.ENGLISH.join("I want to", "go"))
        assertEquals("東京へ行く", CaptionLanguage.JAPANESE.join("東京へ", "行く"))
    }

    @Test
    fun contractionsAreOneWord() {
        val units = RubyLayout.units(listOf(RubyPart("I don't")))
        assertEquals(listOf("I", " ", "don't"), units.map { unit -> unit.pieces.joinToString("") { it.text } })
    }
}
