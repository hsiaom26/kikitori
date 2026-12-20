package dev.local.jatranslator

import android.content.Context
import android.content.Intent
import android.speech.ModelDownloadListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dev.local.jatranslator.core.CaptionLanguage

/**
 * 請系統下載日文或英文的裝置端語音辨識資料。下載由系統的辨識服務執行，App 只送出要求。
 * 所有呼叫都在主執行緒
 */
class SpeechModel(private val onStatus: (message: String, finished: Boolean) -> Unit) {
    private var recognizer: SpeechRecognizer? = null

    fun download(context: Context, language: CaptionLanguage) {
        if (recognizer != null) return // 已經在下載
        val name = "${language.title}語音資料"
        onStatus("正在要求下載$name…", false)
        try {
            val created = SpeechRecognizer.createOnDeviceSpeechRecognizer(context.applicationContext)
            recognizer = created
            created.triggerModelDownload(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag),
                context.mainExecutor,
                object : ModelDownloadListener {
                    override fun onProgress(completedPercent: Int) =
                        onStatus("下載$name $completedPercent%", false)

                    override fun onSuccess() = finish("${name}下載完成，按開始收聽")

                    override fun onScheduled() =
                        finish("系統已排定下載，可能要連上 Wi-Fi 等一段時間。之後再按開始試試")

                    override fun onError(error: Int) = finish(
                        if (error == SpeechRecognizer.ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS) {
                            "已送出下載要求，但系統不回報進度。請等一下再按開始試試"
                        } else {
                            "下載${name}失敗（錯誤 $error）。請確認網路後再試"
                        },
                    )
                },
            )
        } catch (e: Exception) {
            finish("無法下載$name（${e.javaClass.simpleName}）")
        }
    }

    private fun finish(message: String) {
        recognizer?.destroy()
        recognizer = null
        onStatus(message, true)
    }
}
