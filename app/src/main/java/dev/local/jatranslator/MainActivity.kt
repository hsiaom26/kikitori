package dev.local.jatranslator

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import dev.local.jatranslator.core.CaptionLanguage
import dev.local.jatranslator.core.CaptionLine
import dev.local.jatranslator.core.Segmenter
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : Activity() {
    private lateinit var settings: Settings
    private lateinit var floatButton: Button
    private val sessionListener: () -> Unit = { render() }
    private lateinit var sourceSpinner: Spinner
    private lateinit var languageButton: Button
    private lateinit var startButton: Button
    private lateinit var pauseButton: Button
    private lateinit var status: TextView
    private lateinit var pauseValue: TextView
    private lateinit var retryButton: Button
    private lateinit var downloadButton: Button
    private lateinit var translationButton: Button
    private val scope = MainScope()
    private lateinit var scroll: ScrollView
    private lateinit var list: LinearLayout
    private lateinit var live: LiveCaptionView
    private lateinit var latestButton: Button

    private val captionViews = LinkedHashMap<Int, CaptionView>()
    private var size = 22f
    private var follow = true // 停在最下面時自動捲動

    private val narrow get() = resources.configuration.screenWidthDp < 600
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        size = settings.textSize
        // 不要標題列，空間留給字幕
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(buildContent())
        settings.apply(Session.pipeline, FloatingCaptions.activeMode)
        Annotator.warmUp { render() }
        Session.prepareTranslation(this)
    }

    private fun buildContent(): View {
        sourceSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, Source.entries.map { it.title })
            setSelection(settings.source.coerceIn(Source.entries.indices))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    settings.source = position
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        }
        languageButton = button("") { switchLanguage() }
        startButton = button("") {
            if (Session.state == Session.State.STOPPED) requestStart() else Session.stop()
        }
        pauseButton = button("") {
            if (Session.state == Session.State.PAUSED) Session.resume() else Session.pause()
        }
        floatButton = button("浮") { showFloating() }
        floatButton.contentDescription = "浮動字幕"
        val menu = button("⋯") {}
        menu.contentDescription = "更多"
        menu.setOnClickListener { showMenu(it) }

        val toolbar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(sourceSpinner, WRAP_CONTENT, dp(48))
            addView(languageButton, WRAP_CONTENT, dp(52))
            // 空白把按鈕推到右邊
            addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
            for (item in listOf(startButton, pauseButton, floatButton, menu)) addView(item, WRAP_CONTENT, dp(52))
        }

        status = TextView(this).apply { setPadding(dp(4), 0, dp(4), 0) }
        retryButton = button("重試翻譯") { Session.retryTranslation() }
        downloadButton = button("") { Session.downloadSpeechModel(this) }
        translationButton = button("如何恢復系統翻譯") { explainTranslationRecovery() }

        // 放在主畫面上，邊聽邊調
        pauseValue = TextView(this).apply { setPadding(dp(4), 0, dp(4), 0) }
        val shorter = button("−") { adjustPause(-0.1) }.apply { contentDescription = "斷句停頓調短，句子變短" }
        val longer = button("＋") { adjustPause(0.1) }.apply { contentDescription = "斷句停頓調長，句子比較不碎" }
        // 狀態和斷句秒數同一排；狀態訊息太長時自己換行
        val statusRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(status, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(pauseValue, WRAP_CONTENT, WRAP_CONTENT)
            addView(shorter, WRAP_CONTENT, dp(48))
            addView(longer, WRAP_CONTENT, dp(48))
        }

        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, dp(8), dp(8))
        }
        live = LiveCaptionView(this).apply {
            alpha = 0.7f
            setPadding(dp(8), dp(4), dp(8), dp(8))
        }
        scroll = ScrollView(this).apply {
            addView(list)
            setOnScrollChangeListener { view, _, _, _, _ ->
                follow = !view.canScrollVertically(1)
                latestButton.visibility = if (follow) View.GONE else View.VISIBLE
            }
        }
        // 內容或視窗大小改變後，原本停在最下面就繼續跟著
        val keepAtBottom = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (follow) scroll.post { scrollToBottom() }
        }
        list.addOnLayoutChangeListener(keepAtBottom)
        scroll.addOnLayoutChangeListener(keepAtBottom)

        latestButton = button("回到最新 ↓") {
            follow = true
            latestButton.visibility = View.GONE
            scrollToBottom()
        }.apply { visibility = View.GONE }

        val body = FrameLayout(this).apply {
            addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(
                latestButton,
                FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL),
            )
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(toolbar, MATCH_PARENT, WRAP_CONTENT)
            addView(statusRow, MATCH_PARENT, WRAP_CONTENT)
            val actions = LinearLayout(context).apply {
                for (item in listOf(retryButton, downloadButton, translationButton)) addView(item, WRAP_CONTENT, WRAP_CONTENT)
            }
            addView(actions, MATCH_PARENT, WRAP_CONTENT)
            addView(body, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(View(context).apply { setBackgroundColor(0x40888888) }, MATCH_PARENT, dp(1))
            addView(live, MATCH_PARENT, WRAP_CONTENT)
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left + dp(4), bars.top, bars.right + dp(4), bars.bottom)
                insets
            }
        }
    }

    private fun switchLanguage() {
        val entries = CaptionLanguage.entries
        val next = entries[(Session.language.ordinal + 1) % entries.size]
        settings.language = next
        Session.changeLanguage(this, next)
    }

    /** 系統介面沒有下載模型的功能。實機上有效的是用自動字幕翻譯一次，設定頁顯示已下載不代表能用 */
    private fun explainTranslationRecovery() {
        val name = Session.language.title
        AlertDialog.Builder(this)
            .setTitle("恢復系統翻譯")
            .setMessage(
                "1. 開啟系統的「自動字幕」（按音量鍵後的音量面板，也可以在設定裡搜尋）。\n\n" +
                    "2. 開啟它的翻譯功能，選${name}翻成中文（繁體）。\n\n" +
                    "3. 播放一段${name}內容。如果出現下載提示就同意，等到字幕出現中文。\n\n" +
                    "4. 關掉自動字幕，回到這裡。下一句翻譯成功後，警告就會消失。\n\n" +
                    "不用重開手機。翻譯設定頁顯示已下載，也可能仍缺其他需要的模型。",
            )
            .setPositiveButton("知道了", null)
            .setNeutralButton("翻譯設定") { _, _ -> openTranslationDownload() }
            .show()
    }

    private fun openTranslationDownload() {
        scope.launch {
            if (!openSystemTranslationSettings(this@MainActivity)) {
                status.text = "打不開系統翻譯的設定頁。字幕仍會用備援 ML Kit 翻譯"
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun scrollToBottom() {
        scroll.scrollTo(0, maxOf(0, list.height - scroll.height))
    }

    /** 字體按鈕可以連按，選單不關 */
    private fun showMenu(anchor: View) {
        val popup = PopupWindow(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            addView(button("字大一點") { resize(2f) }, MATCH_PARENT, WRAP_CONTENT)
            addView(button("字小一點") { resize(-2f) }, MATCH_PARENT, WRAP_CONTENT)
            addView(
                Switch(context).apply {
                    text = "預翻譯"
                    minHeight = dp(48)
                    isChecked = settings.preTranslate
                    setOnCheckedChangeListener { _, checked ->
                        settings.preTranslate = checked
                        settings.apply(Session.pipeline, FloatingCaptions.activeMode)
                        render()
                    }
                },
                MATCH_PARENT, WRAP_CONTENT,
            )
            addView(TextView(context).apply { text = cutSummary() })
            addView(
                button("清除字幕") {
                    Session.clear()
                    popup.dismiss()
                },
                MATCH_PARENT, WRAP_CONTENT,
            )
        }
        val background = TypedValue()
        theme.resolveAttribute(android.R.attr.colorBackgroundFloating, background, true)
        // 矮視窗放不下時可以捲動
        popup.contentView = ScrollView(this).apply { addView(content) }
        popup.width = dp(180)
        popup.height = WRAP_CONTENT
        popup.isFocusable = true
        popup.setBackgroundDrawable(ColorDrawable(background.data))
        popup.elevation = dp(8).toFloat()
        popup.showAsDropDown(anchor)
    }

    /** 開啟浮動字幕後把本 App 收到後面，回到影片 */
    private fun showFloating() {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            status.text = "請開啟「顯示在其他應用程式上層」，回來再按一次「浮」"
            startActivity(
                Intent(
                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName"),
                ),
            )
            return
        }
        FloatingCaptions.show(this)
        moveTaskToBack(true)
    }

    /** 本次開啟 App 以來，句子是因為什麼切開的 */
    private fun cutSummary(): String {
        fun count(reason: Segmenter.Reason) = Session.pipeline.cutCounts[reason] ?: 0
        return "斷句次數\n句尾 ${count(Segmenter.Reason.ENDING)}\n聲音停頓 ${count(Segmenter.Reason.AUDIO_PAUSE)}\n" +
            "文字停住 ${count(Segmenter.Reason.TEXT_IDLE)}\n" +
            "標點 ${count(Segmenter.Reason.PUNCTUATION)}\n太長 ${count(Segmenter.Reason.TOO_LONG)}"
    }

    private fun resize(step: Float) {
        size = (size + step).coerceIn(14f, 40f)
        settings.textSize = size
        render()
    }

    private fun adjustPause(step: Double) {
        settings.pauseSeconds += step
        Session.pipeline.pauseSeconds = settings.pauseSeconds
        render()
    }

    private fun render() {
        val state = Session.state
        val pipeline = Session.pipeline

        sourceSpinner.isEnabled = state == Session.State.STOPPED
        val language = Session.language
        languageButton.text = "${language.short}→中"
        languageButton.contentDescription = "聽${language.title}，按一下換語言。停止時才能換"
        languageButton.isEnabled = state == Session.State.STOPPED && !Session.downloadingSpeechModel
        downloadButton.text = "下載${language.title}語音"
        val running = state != Session.State.STOPPED
        label(startButton, if (running) "■" else "▶", if (running) "停止" else "開始")
        val paused = state == Session.State.PAUSED
        label(pauseButton, if (paused) "▶❚" else "❚❚", if (paused) "繼續" else "暫停")
        pauseButton.isEnabled = running
        floatButton.isEnabled = running
        if (running) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        val backup = if (Session.usingBackupTranslator) "　⚠ ${Session.translatorFailure}，目前是備援 ML Kit" else ""
        translationButton.visibility = if (Session.usingBackupTranslator) View.VISIBLE else View.GONE
        status.text = Session.message + backup
        pauseValue.text = "斷句停頓 ${settings.pauseSeconds} 秒"
        retryButton.visibility = if (pipeline.translationFailed) View.VISIBLE else View.GONE
        downloadButton.visibility = if (Session.needsSpeechModel) View.VISIBLE else View.GONE
        downloadButton.isEnabled = !Session.downloadingSpeechModel

        renderLines(pipeline.lines)
        // 收聽中一直保留這塊高度，斷句時上面的字幕才不會跟著上下移動
        live.visibility = if (running) View.VISIBLE else View.GONE
        renderLive()
    }

    private fun renderLive() {
        val pipeline = Session.pipeline
        // 上下分割等矮視窗只留兩行
        val lines = if (resources.configuration.screenHeightDp < 500) 2 else 3
        live.bind(pipeline.pending, pipeline.draft, size, lines, if (settings.preTranslate) 2 else 0)
    }

    private fun renderLines(lines: List<CaptionLine>) {
        val ids = lines.mapTo(HashSet()) { it.id }
        val removed = captionViews.keys.filter { it !in ids }
        removed.forEach { list.removeView(captionViews.remove(it)) }
        for (line in lines) {
            // 新的一句等平假名算好再放進清單，才不會先出現沒標音的版本又重排
            if (line.id !in captionViews && !Annotator.ready(line.japanese, ::render)) break
            val view = captionViews.getOrPut(line.id) {
                CaptionView(this).also(list::addView)
            }
            val text = when {
                line.failed -> "（翻譯失敗）"
                else -> line.chinese
            }
            view.bind(line.japanese, text, size, showChinese = !line.skipped)
        }
    }

    private fun label(button: Button, icon: String, text: String) {
        button.text = if (narrow) icon else text
        button.contentDescription = text
    }

    override fun onStart() {
        super.onStart()
        // 回到 App 就收起浮動字幕
        FloatingCaptions.hideWhenReturning()
        Session.addListener(sessionListener)
        render()
    }

    override fun onStop() {
        Session.removeListener(sessionListener)
        super.onStop()
    }

    private fun requestStart() {
        val needed = listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        // 通知權限被拒絕也能收聽，只有麥克風權限是必要的
        if (needed.isNotEmpty() && !(needed == listOf(Manifest.permission.POST_NOTIFICATIONS) && askedNotification())) {
            settings.askedPermissions = true
            requestPermissions(needed.toTypedArray(), REQUEST_PERMISSIONS)
            return
        }
        begin()
    }

    private fun askedNotification() = settings.askedPermissions

    private fun begin() {
        if (selectedSource() == Source.SYSTEM) {
            // 只需要聲音。指定整個螢幕，避免選到單一 App 時收不到其他 App 的聲音
            val manager = getSystemService(MediaProjectionManager::class.java)
            startActivityForResult(
                manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()),
                REQUEST_PROJECTION,
            )
        } else {
            ListenService.start(this, Source.MICROPHONE)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_PERMISSIONS) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            begin()
        } else {
            status.text = "沒有麥克風權限。請到系統設定的 App 權限開啟（擷取系統聲音也需要）"
        }
    }

    @Deprecated("Activity 的舊回呼；沒有引入 AndroidX Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != REQUEST_PROJECTION) return
        if (resultCode == RESULT_OK && data != null) {
            ListenService.start(this, Source.SYSTEM, resultCode, data)
        } else {
            status.text = "沒有同意擷取，未開始"
        }
    }

    private fun selectedSource() = Source.entries[sourceSpinner.selectedItemPosition]

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        minWidth = dp(52)
        minimumWidth = dp(52)
        setPadding(dp(8), 0, dp(8), 0)
        setOnClickListener { action() }
    }

    private companion object {
        const val REQUEST_PERMISSIONS = 1
        const val REQUEST_PROJECTION = 2
    }
}
