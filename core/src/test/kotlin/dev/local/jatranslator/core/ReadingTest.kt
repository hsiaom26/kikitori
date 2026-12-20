package dev.local.jatranslator.core

import kotlin.test.Test
import kotlin.test.assertEquals

class ReadingTest {
    private val furigana = Furigana(KuromojiTokenizer())

    /** 照標音唸出來的結果，全部轉平假名 */
    private fun spoken(text: String) =
        furigana.annotate(text).joinToString("") { Kana.toHiragana(it.reading ?: it.text) }

    private fun check(cases: List<Pair<String, String>>) {
        val failures = cases.mapNotNull { (text, expected) ->
            val actual = spoken(text)
            if (actual == Kana.toHiragana(expected)) null else "$text：預期 $expected，實際 $actual"
        }
        assertEquals(emptyList(), failures, failures.joinToString("\n", "\n"))
    }

    /** 沿用 iPad 版的案例 */
    @Test
    fun counters() = check(
        listOf(
            "一人です" to "ひとりです", "二人です" to "ふたりです", "2人です" to "ふたりです", "１人" to "ひとり",
            "三人" to "さんにん", "四人" to "よにん", "十一人" to "じゅういちにん", "十四人" to "じゅうよにん",
            "四時" to "よじ", "七時" to "しちじ", "九時" to "くじ", "4時" to "よじ", "14時" to "じゅうよじ",
            "三十分" to "さんじゅっぷん", "10分" to "じゅっぷん", "三分" to "さんぷん", "五分" to "ごふん",
            "一本" to "いっぽん", "三本" to "さんぼん", "二本" to "にほん",
            "一個" to "いっこ", "三個" to "さんこ", "一枚" to "いちまい", "四枚" to "よんまい",
            "一つ" to "ひとつ", "二つ" to "ふたつ", "三つ" to "みっつ", "二十歳" to "はたち",
            "3時間後" to "さんじかんご", "四時間" to "よじかん", "9時間" to "くじかん", "48時間" to "よんじゅうはちじかん",
            "10分間" to "じゅっぷんかん", "五分間" to "ごふんかん", "2時半" to "にじはん", "5分後" to "ごふんご",
            "3時の後" to "さんじのあと", "土曜日" to "どようび", "生年月日" to "せいねんがっぴ",
        ),
    )

    @Test
    fun androidFixes() = check(
        listOf(
            "何名様ですか。" to "なんめいさまですか。",
            "三百円です。" to "さんびゃくえんです。",
            "八百屋" to "やおや",
            "三分の一" to "さんぶんのいち",
            "二人前" to "ににんまえ",
            "地震の後、止まりました。" to "じしんのあと、とまりました。",
            "後ろ" to "うしろ",
        ),
    )

    /** 「何」依後面的詞讀なに或なん */
    @Test
    fun nani() = check(
        listOf(
            "何ですか。" to "なんですか。",
            "何だろう。" to "なんだろう。",
            "何の本ですか。" to "なんのほんですか。",
            "何時ですか。" to "なんじですか。",
            "何人ですか。" to "なんにんですか。",
            "何が好きですか。" to "なにがすきですか。",
            "何を食べますか。" to "なにをたべますか。",
        ),
    )

    @Test
    fun sentences() = check(
        listOf(
            "今日はいい天気ですね。" to "きょうはいいてんきですね。",
            "私は日本語を勉強しています。" to "わたしはにほんごをべんきょうしています。",
            "明日は何をしますか。" to "あしたはなにをしますか。",
            "土曜日と日曜日は休みです。" to "どようびとにちようびはやすみです。",
            "お名前と生年月日をお願いします。" to "おなまえとせいねんがっぴをおねがいします。",
            "大学に通っています。" to "だいがくにかよっています。",
            "チャンネル登録と高評価をお願いします。" to "ちゃんねるとうろくとこうひょうかをおねがいします。",
            "冷蔵庫に残っている野菜で料理を作りました。" to "れいぞうこにのこっているやさいでりょうりをつくりました。",
            "大人二枚と子供一枚ください。" to "おとなにまいとこどもいちまいください。",
            "最後まで見てくれてありがとうございました。" to "さいごまでみてくれてありがとうございました。",
        ),
    )

    @Test
    fun rubyOnlyOnKanji() {
        assertEquals(
            listOf(RubyPart("食", "た"), RubyPart("べ"), RubyPart("物", "もの")),
            Furigana.split("食べ物", "タベモノ"),
        )
        assertEquals(listOf(RubyPart("今日", "きょう")), Furigana.split("今日", "キョウ"))
    }

    @Test
    fun keepsOriginalText() {
        val text = "ABC 123、 テスト！\n今日は　晴れ。𠮟る"
        assertEquals(text, furigana.annotate(text).joinToString("") { it.text })
    }
}
