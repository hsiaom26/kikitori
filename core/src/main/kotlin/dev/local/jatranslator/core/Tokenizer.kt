package dev.local.jatranslator.core

/** 分詞結果。reading 是片假名；分詞器不知道讀音時是 null */
data class Token(val surface: String, val reading: String?)

/** 之後要換分詞器時，實作這個介面並重跑讀音測試 */
fun interface Tokenizer {
    fun tokenize(text: String): List<Token>
}

/** Kuromoji（IPADIC 字典）。建立時要載入字典，不要在主執行緒做 */
class KuromojiTokenizer : Tokenizer {
    private val kuromoji = com.atilika.kuromoji.ipadic.Tokenizer()

    override fun tokenize(text: String): List<Token> =
        kuromoji.tokenize(text).map { token ->
            Token(token.surface, token.reading?.takeUnless { it == "*" || it.isEmpty() })
        }
}
