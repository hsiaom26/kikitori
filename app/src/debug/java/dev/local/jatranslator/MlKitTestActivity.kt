package dev.local.jatranslator

import android.app.Activity
import android.os.Bundle
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * 讀 files/mt-in.txt（一行一句測試句），把日→中、日→英、（該英文）→中寫到 files/mt-out.txt，然後結束。
 * 只用來測自己準備的句子，不要拿實際字幕
 */
class MlKitTestActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val output = File(filesDir, "mt-out.txt")
        output.delete()
        thread {
            val text = try {
                val sentences = File(filesDir, "mt-in.txt").readLines().filter { it.isNotBlank() }
                val jaZh = client(TranslateLanguage.JAPANESE, TranslateLanguage.CHINESE)
                val jaEn = client(TranslateLanguage.JAPANESE, TranslateLanguage.ENGLISH)
                val enZh = client(TranslateLanguage.ENGLISH, TranslateLanguage.CHINESE)
                val all = listOf(jaZh, jaEn, enZh)
                all.forEach { Tasks.await(it.downloadModelIfNeeded(), 120, TimeUnit.SECONDS) }
                val result = sentences.joinToString("\n") { sentence ->
                    val english = Tasks.await(jaEn.translate(sentence))
                    "日　　　$sentence\n日→中　 ${Tasks.await(jaZh.translate(sentence))}\n" +
                        "日→英　 $english\n該英→中 ${Tasks.await(enZh.translate(english))}\n"
                }
                all.forEach { it.close() }
                result
            } catch (e: Exception) {
                "失敗 ${e.javaClass.simpleName}\n"
            }
            // 寫完才改名，電腦端看到檔案就代表完成
            val partial = File(filesDir, "mt-out.tmp")
            partial.writeText(text)
            partial.renameTo(output)
            runOnUiThread { finish() }
        }
    }

    private fun client(from: String, to: String) =
        Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(to).build())
}
