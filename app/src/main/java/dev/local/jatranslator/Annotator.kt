package dev.local.jatranslator

import android.os.Handler
import android.os.Looper
import android.util.LruCache
import dev.local.jatranslator.core.Furigana
import dev.local.jatranslator.core.Kana
import dev.local.jatranslator.core.KuromojiTokenizer
import dev.local.jatranslator.core.RubyPart
import java.util.concurrent.Executors

/** 標平假名。字典載入和分詞在背景執行緒，結果只快取在記憶體 */
object Annotator {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val furigana by lazy { Furigana(KuromojiTokenizer()) } // 只在 worker 使用
    private val cache = LruCache<String, List<RubyPart>>(300)

    /** 沒有漢字（包含英文）就沒有讀音要標，不用分詞 */
    fun cached(japanese: String): List<RubyPart>? =
        if (Kana.hasKanji(japanese)) cache.get(japanese) else listOf(RubyPart(japanese))

    fun annotate(japanese: String, done: (List<RubyPart>) -> Unit) {
        cached(japanese)?.let { return done(it) }
        worker.execute {
            val parts = furigana.annotate(japanese)
            cache.put(japanese, parts)
            main.post { done(parts) }
        }
    }

    /** 讀音算好了嗎？還沒的話開始算（同一句只算一次），算好呼叫 whenReady */
    fun ready(japanese: String, whenReady: () -> Unit): Boolean {
        if (cached(japanese) != null) return true
        if (pendingReady.add(japanese)) {
            annotate(japanese) {
                pendingReady.remove(japanese)
                whenReady()
            }
        }
        return false
    }

    private val pendingReady = HashSet<String>() // 只在主執行緒使用

    /** 開 App 時先載入，第一句才不用等 */
    fun warmUp(ready: () -> Unit) {
        worker.execute {
            furigana.annotate("準備")
            main.post(ready)
        }
    }
}
