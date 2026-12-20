package dev.local.jatranslator

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.icu.util.ULocale
import android.os.CancellationSignal
import android.view.translation.TranslationContext
import android.view.translation.TranslationManager
import android.view.translation.TranslationRequest
import android.view.translation.TranslationRequestValue
import android.view.translation.TranslationResponse
import android.view.translation.TranslationResponseValue
import android.view.translation.TranslationSpec
import android.view.translation.Translator
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import dev.local.jatranslator.core.CaptionLanguage
import dev.local.jatranslator.core.ChineseConverter
import java.util.function.Consumer
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 打開系統的翻譯語言下載頁。系統沒有提供或打不開時回傳 false。
 * 要從畫面上的 Activity 呼叫
 */
suspend fun openSystemTranslationSettings(activity: Activity): Boolean = try {
    // 查詢會等系統服務回應，不能在主執行緒
    val page = withContext(Dispatchers.IO) {
        activity.getSystemService(TranslationManager::class.java)?.onDeviceTranslationSettingsActivityIntent
    }
    if (page == null) {
        false
    } else {
        // Android 14 起，要明確同意讓這個 PendingIntent 開啟畫面
        val options = ActivityOptions.makeBasic()
            .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        page.send(options.toBundle())
        true
    }
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    false
}

/**
 * 日文或英文 → 繁體中文，一個物件只翻一種來源語言。主要用 Android 系統翻譯（直接輸出繁體）；它不能用時改用 ML Kit，
 * 結果是簡體，轉成台灣字形再回傳。只在主執行緒呼叫
 */
class CaptionTranslator(
    context: Context,
    language: CaptionLanguage = CaptionLanguage.JAPANESE,
    private val onEngineChange: () -> Unit,
) {
    private val system = SystemTranslator(context.applicationContext, language)
    private val backup = MlKitBackup(language)
    private val mutex = Mutex() // 暫譯和定稿不同時送

    /** 最近一次翻譯是不是用備援 */
    var usingBackup = false
        private set

    /** 用備援時，系統翻譯不能用的原因 */
    var failure = ""
        private set

    /** 備援模型先下載好，需要時才接得上。下載失敗不影響系統翻譯 */
    suspend fun prepareBackup() {
        try {
            backup.prepare()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    suspend fun translate(text: String): String = mutex.withLock {
        var reason: String
        val primary = try {
            system.translate(text).also { reason = system.failure }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            reason = "系統翻譯發生錯誤 ${e.javaClass.simpleName}"
            null
        }
        val result = primary ?: backup.translate(text)
        if (primary != null) reason = ""
        if (usingBackup != (primary == null) || failure != reason) {
            usingBackup = primary == null
            failure = reason
            onEngineChange()
        }
        result
    }
}

/** Android 的 TranslationManager（裝置端）。不能用時回傳 null 或丟例外 */
private class SystemTranslator(private val context: Context, private val language: CaptionLanguage) {
    private var translator: Translator? = null

    /** 最近一次回傳 null 的原因 */
    var failure = ""
        private set

    suspend fun translate(text: String): String? {
        val target = translator?.takeUnless { it.isDestroyed } ?: create() ?: return null
        translator = target
        // 用 OrNull：逾時如果丟 CancellationException，會被當成取消而不是翻譯失敗
        val response = withTimeoutOrNull(TIMEOUT) { request(target, text) }
        val value = response
            ?.takeIf { it.translationStatus == TranslationResponse.TRANSLATION_STATUS_SUCCESS }
            ?.translationResponseValues?.get(0)
            ?.takeIf { it.statusCode == TranslationResponseValue.STATUS_SUCCESS }
        val result = value?.text?.toString()?.takeIf { it.isNotBlank() }
        if (result == null) {
            failure = if (response == null) "系統翻譯沒有回應" else "系統翻譯回報失敗"
            // 下一句重新建立一個
            target.destroy()
            translator = null
        }
        return result
    }

    private suspend fun create(): Translator? {
        val manager = context.getSystemService(TranslationManager::class.java)
        if (manager == null) {
            failure = "這支手機沒有系統翻譯"
            return null
        }
        val format = TranslationSpec.DATA_FORMAT_TEXT
        val request = TranslationContext.Builder(
            TranslationSpec(if (language == CaptionLanguage.ENGLISH) ULocale.ENGLISH else ULocale.JAPANESE, format),
            TranslationSpec(ULocale.forLanguageTag("zh-Hant"), format),
        ).build()
        var answered = false
        val created: Translator? = withTimeoutOrNull(TIMEOUT) {
            suspendCancellableCoroutine { continuation ->
                manager.createOnDeviceTranslator(
                    request, context.mainExecutor,
                    Consumer {
                        answered = true
                        continuation.resume(it)
                    },
                )
            }
        }
        // 有回覆但沒給翻譯器：實機上遇到的是語言模型未就緒
        if (created == null) failure = if (answered) "翻譯模型未就緒或不支援" else "系統翻譯沒有回應"
        return created
    }

    private suspend fun request(target: Translator, text: String): TranslationResponse =
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            target.translate(
                TranslationRequest.Builder()
                    .setTranslationRequestValues(listOf(TranslationRequestValue.forText(text)))
                    .build(),
                signal, context.mainExecutor,
                Consumer { response ->
                    if (response.isFinalResponse && continuation.isActive) continuation.resume(response)
                },
            )
        }

    private companion object {
        const val TIMEOUT = 5_000L
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCoroutine { continuation ->
    addOnCompleteListener {
        val error = it.exception
        when {
            error != null -> continuation.resumeWithException(error)
            it.isCanceled -> continuation.resumeWithException(IllegalStateException("canceled"))
            else -> continuation.resume(it.result)
        }
    }
}

/** ML Kit 裝置端翻譯，只在系統翻譯不能用時使用 */
private class MlKitBackup(language: CaptionLanguage) {
    private val client = Translation.getClient(
        TranslatorOptions.Builder()
            .setSourceLanguage(if (language == CaptionLanguage.ENGLISH) TranslateLanguage.ENGLISH else TranslateLanguage.JAPANESE)
            .setTargetLanguage(TranslateLanguage.CHINESE)
            .build(),
    )
    private val converter by lazy { ChineseConverter() }
    private var modelReady = false

    /** 第一次要下載模型，只在 Wi-Fi 下載 */
    suspend fun prepare() {
        if (modelReady) return
        client.downloadModelIfNeeded(DownloadConditions.Builder().requireWifi().build()).await()
        modelReady = true
    }

    suspend fun translate(text: String): String {
        prepare()
        val simplified = client.translate(text).await()
        return withContext(Dispatchers.Default) { converter.toTaiwanTraditional(simplified) }
    }
}
