package dev.local.jatranslator

import android.app.Activity
import android.os.Bundle
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 用 App 實際使用的 CaptionTranslator 翻譯 files/mt-in.txt 的測試句，結果寫到 files/sys-out.txt 後結束。
 * 每句註明用的是系統翻譯還是備援。--ez hidden true：先退到背景再翻。只用自己準備的句子
 */
class SystemTranslateTestActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val output = File(filesDir, "sys-out.txt")
        output.delete()
        val translator = CaptionTranslator(this) {}
        val hidden = intent.getBooleanExtra("hidden", false)
        CoroutineScope(Dispatchers.Main).launch {
            if (hidden) {
                moveTaskToBack(true)
                delay(3000)
            }
            val result = StringBuilder(if (hidden) "（App 在背景，沒有前景服務）\n" else "（App 在畫面上）\n")
            try {
                for (sentence in File(filesDir, "mt-in.txt").readLines().filter { it.isNotBlank() }) {
                    val start = System.nanoTime()
                    val chinese = translator.translate(sentence)
                    val engine = if (translator.usingBackup) "備援" else "系統"
                    result.appendLine("$sentence\n  → $chinese（$engine，${(System.nanoTime() - start) / 1_000_000} 毫秒）")
                }
            } catch (e: Exception) {
                result.appendLine("失敗 ${e.javaClass.simpleName}")
            }
            val partial = File(filesDir, "sys-out.tmp")
            partial.writeText(result.toString())
            partial.renameTo(output)
            finish()
        }
    }
}
