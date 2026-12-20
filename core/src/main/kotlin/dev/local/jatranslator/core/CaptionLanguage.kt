package dev.local.jatranslator.core

/** 被聽的語言。翻譯結果一律是繁體中文 */
enum class CaptionLanguage(
    /** 語音辨識用的語言代碼 */
    val tag: String,
    /** 按鈕上的一個字 */
    val short: String,
    val title: String,
) {
    JAPANESE("ja-JP", "日", "日文"),
    ENGLISH("en-US", "英", "英文"),
    ;

    /** 接上兩段辨識文字。英文單字之間要有空格，日文直接相連 */
    fun join(first: String, second: String): String =
        if (this == ENGLISH && first.isNotEmpty() && second.isNotEmpty()) "$first $second" else first + second
}
