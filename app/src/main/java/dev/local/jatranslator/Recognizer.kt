package dev.local.jatranslator

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dev.local.jatranslator.core.CaptionLanguage

/**
 * Android 裝置端語音辨識，聲音由 AudioCapture 經 pipe 傳入。
 * 一次辨識結束就重新開始，直到 stop。所有呼叫都在主執行緒
 */
class Recognizer(
    private val context: Context,
    private val capture: AudioCapture,
    private val language: CaptionLanguage,
    private val listener: Listener,
) {
    interface Listener {
        fun onPartial(text: String)
        fun onSegment(text: String)
        /** 這次辨識結束了；還沒定稿的文字不會再更新 */
        fun onInterrupted()
        /** 連續出錯太多次，不再重試 */
        fun onGaveUp(error: Int)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var pipe: ParcelFileDescriptor? = null
    private var running = false
    private var failures = 0
    private var restartPending = false

    private val callbacks = object : RecognitionListener {
        override fun onPartialResults(partialResults: Bundle?) {
            text(partialResults)?.let {
                RecognitionTrace.partial(it)
                listener.onPartial(it)
            }
        }

        override fun onSegmentResults(segmentResults: Bundle) {
            text(segmentResults)?.let {
                RecognitionTrace.segment("SEG ", it)
                listener.onSegment(it)
            }
        }

        override fun onResults(results: Bundle?) {
            RecognitionTrace.event("onResults")
            text(results)?.let {
                RecognitionTrace.segment("RES ", it)
                listener.onSegment(it)
            }
            restart(RESTART_DELAY)
        }

        override fun onEndOfSegmentedSession() {
            RecognitionTrace.event("onEndOfSegmentedSession")
            restart(RESTART_DELAY)
        }

        override fun onError(error: Int) {
            if (!running) return
            RecognitionTrace.event("onError $error")
            // 一段時間沒人說話是正常情況，不算失敗
            if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                restart(RESTART_DELAY)
                return
            }
            failures++
            // 沒有語言資料時重試沒有用
            if (error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) {
                listener.onGaveUp(error)
            } else if (failures >= MAX_FAILURES) {
                listener.onGaveUp(error)
            } else {
                restart(RESTART_DELAY * failures)
            }
        }

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = RecognitionTrace.event("onBeginningOfSpeech")
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = RecognitionTrace.event("onEndOfSpeech")
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    fun start() {
        running = true
        listen()
    }

    private fun listen() {
        restartPending = false
        if (!running) return
        val target = recognizer ?: SpeechRecognizer.createOnDeviceSpeechRecognizer(context).also {
            it.setRecognitionListener(callbacks)
            recognizer = it
        }
        RecognitionTrace.event("startListening")
        val input = capture.openPipe()
        pipe = input
        target.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                // 要求加標點，長句才有地方斷。引擎可能忽略。暫定結果的句尾標點先不要，免得太早斷句
                .putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
                .putExtra(RecognizerIntent.EXTRA_HIDE_PARTIAL_TRAILING_PUNCTUATION, true)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, input)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SAMPLE_RATE)
                .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE),
        )
    }

    private fun text(bundle: Bundle?): String? {
        if (!running) return null
        val text = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
        if (text.isNullOrEmpty()) return null
        failures = 0
        return text
    }

    private fun restart(delayMillis: Long) {
        if (!running || restartPending) return
        restartPending = true
        closePipe()
        listener.onInterrupted()
        handler.postDelayed(::listen, delayMillis)
    }

    private fun closePipe() {
        capture.closePipe()
        pipe?.close()
        pipe = null
    }

    fun stop() {
        running = false
        handler.removeCallbacksAndMessages(null)
        closePipe()
        recognizer?.destroy()
        recognizer = null
    }

    private companion object {
        const val RESTART_DELAY = 500L
        const val MAX_FAILURES = 6
    }
}
