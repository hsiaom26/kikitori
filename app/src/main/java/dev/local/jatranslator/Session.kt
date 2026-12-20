package dev.local.jatranslator

import android.content.Context
import android.media.projection.MediaProjection
import android.os.SystemClock
import android.speech.SpeechRecognizer
import dev.local.jatranslator.core.CaptionLanguage
import dev.local.jatranslator.core.CaptionPipeline
import dev.local.jatranslator.core.Segmenter
import dev.local.jatranslator.core.SignalMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class Source(val title: String) {
    SYSTEM("系統"),
    MICROPHONE("麥克風"),
}

/**
 * 收聽狀態放在這裡，畫面重建（摺疊、旋轉、改視窗大小）時不會中斷，字幕也留著。
 * 字幕只在記憶體，不寫檔、不寫 log。除了聲音擷取，全部在主執行緒
 */
object Session {
    enum class State { STOPPED, LISTENING, PAUSED }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val translators = HashMap<CaptionLanguage, CaptionTranslator>()
    val pipeline: CaptionPipeline = CaptionPipeline(scope) { translate(it) }
    val language get() = pipeline.language
    val usingBackupTranslator get() = translators[language]?.usingBackup == true
    val translatorFailure get() = translators[language]?.failure.orEmpty()

    private suspend fun translate(text: String): String = checkNotNull(translators[language]).translate(text)

    /** 準備目前語言的翻譯器。App 啟動和換語言時呼叫，重複呼叫沒有作用 */
    fun prepareTranslation(context: Context) {
        if (language in translators) return
        val created = CaptionTranslator(context.applicationContext, language) { changed() }
        translators[language] = created
        scope.launch { created.prepareBackup() }
    }

    /** 只能在停止時換。字幕會清掉 */
    fun changeLanguage(context: Context, next: CaptionLanguage) {
        if (state != State.STOPPED || next == language) return
        pipeline.language = next
        prepareTranslation(context)
        needsSpeechModel = false
        message = "已切換成${next.title}，按開始收聽"
        changed()
    }

    private val listeners = LinkedHashSet<() -> Unit>()
    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    private fun changed() = listeners.toList().forEach { it() }

    var state = State.STOPPED
        private set
    var message = "按開始收聽"
        private set

    private var partial = "" // 目前辨識段落的暫定文字
    private val monitor = SignalMonitor()
    private var capture: AudioCapture? = null
    private var recognizer: Recognizer? = null
    private var ticker: Job? = null
    private var appContext: Context? = null
    private var textChanged = false

    init {
        pipeline.onChange = {
            pipeline.lines.filter { it.id > tracedLine }.forEach {
                RecognitionTrace.line(it.japanese)
                tracedLine = it.id
            }
            changed()
        }
    }

    private fun now() = SystemClock.elapsedRealtime() / 1000.0

    private var tracedLine = 0

    private fun feed(time: Double) {
        val quiet = capture?.quietSeconds ?: 0.0
        pipeline.feed(
            partial, time,
            audioPause = quiet >= pipeline.pauseSeconds,
            shortPause = quiet >= Segmenter.SHORT_PAUSE,
        )
    }

    private val recognizerListener = object : Recognizer.Listener {
        override fun onPartial(text: String) {
            textChanged = true
            partial = text
            feed(now())
        }

        override fun onSegment(text: String) {
            textChanged = true
            partial = ""
            pipeline.endSegment(text)
        }

        override fun onInterrupted() {
            // 正常定稿後 partial 是空的；中斷時保留還沒定稿的文字
            val unfinished = partial
            partial = ""
            pipeline.interrupt(unfinished)
        }

        override fun onGaveUp(error: Int) {
            if (error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) {
                needsSpeechModel = true
                fail("尚未下載${language.title}語音辨識資料，已停止。請按「下載${language.title}語音」")
            } else {
                fail("語音辨識一直失敗（錯誤 $error），已停止")
            }
        }
    }

    /** 辨識回報沒有目前語言的語音資料，畫面要提供下載 */
    var needsSpeechModel = false
        private set
    var downloadingSpeechModel = false
        private set

    private val speechModel = SpeechModel { text, finished ->
        downloadingSpeechModel = !finished
        // 收聽中的狀態訊息比下載進度重要
        if (state == State.STOPPED) message = text
        changed()
    }

    fun downloadSpeechModel(context: Context) = speechModel.download(context, language)

    fun start(context: Context, source: Source, projection: MediaProjection?) {
        if (state != State.STOPPED) return
        appContext = context.applicationContext
        needsSpeechModel = false // 還是沒有的話，辨識會再回報
        RecognitionTrace.reset()
        prepareTranslation(context)
        try {
            val created = AudioCapture(projection) {
                scope.launch { fail("聲音擷取中斷，已停止") }
            }
            capture = created
            created.start()
            state = State.LISTENING
            beginRecognition()
        } catch (e: Exception) {
            fail("無法開始（${e.javaClass.simpleName}）")
            return
        }
        message = "準備中…"
        ticker = scope.launch {
            while (isActive) {
                delay(250)
                tick()
            }
        }
        changed()
    }

    private fun beginRecognition() {
        partial = ""
        pipeline.newSource()
        monitor.reset(now())
        val context = appContext!!
        recognizer = Recognizer(context, capture!!, language, recognizerListener).also { it.start() }
    }

    private fun tick() {
        val level = capture?.takeLevel() ?: return
        if (state != State.LISTENING) return
        val time = now()
        val signal = monitor.update(level.receivedData, level.peak, textChanged, time)
        textChanged = false
        feed(time)
        val next = when (signal) {
            SignalMonitor.State.HEARING -> "聽得到"
            SignalMonitor.State.NO_DATA -> "沒有收到聲音資料"
            SignalMonitor.State.SILENT -> "收到靜音"
            SignalMonitor.State.UNRECOGNIZED -> "聽得到但辨識不出"
        }
        if (next != message) {
            message = next
            changed()
        }
    }

    /** 暫停期間聲音不送辨識；擷取不關，系統聲音才不用重新同意 */
    fun pause() {
        if (state != State.LISTENING) return
        recognizer?.stop()
        recognizer = null
        pipeline.flush()
        state = State.PAUSED
        message = "已暫停。暫停期間的聲音不會辨識"
        changed()
    }

    fun resume() {
        if (state != State.PAUSED) return
        state = State.LISTENING
        try {
            beginRecognition()
        } catch (e: Exception) {
            fail("無法繼續（${e.javaClass.simpleName}）")
            return
        }
        message = "繼續收聽"
        changed()
    }

    fun stop(reason: String = "已停止") {
        if (state == State.STOPPED && capture == null) return
        state = State.STOPPED
        recognizer?.stop()
        recognizer = null
        capture?.stop()
        capture = null
        ticker?.cancel()
        ticker = null
        pipeline.flush()
        message = reason
        appContext?.let(ListenService::stop)
        changed()
    }

    fun fail(reason: String) {
        if (state == State.STOPPED && capture == null) {
            message = reason
            appContext?.let(ListenService::stop)
            changed()
        } else {
            stop(reason)
        }
    }

    fun clear() = pipeline.clear(if (state == State.LISTENING) partial else "")

    fun retryTranslation() = pipeline.retryFailed()
}
