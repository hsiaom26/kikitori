package dev.local.jatranslator

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.local.jatranslator.core.CaptionLine
import kotlin.math.abs

/**
 * 浮在其他 App 上的字幕（下面說的日文，英文模式時是英文原文，不標讀音），高度固定（只有換字級或模式時改變）。
 * 三種模式（FloatingMode），日文一律附平假名，都不做預翻譯：
 * 純日文：上面是切好的句子，下面固定兩行是正在聽的日文，辨識到什麼就顯示什麼；不呼叫翻譯。
 * 只有中文：一句切好、翻好才出現。
 * 日中：和純日文一樣，句子切好立刻移到上面，中文翻好後補在下面。
 * 拖曳移動；點一下顯示或收起控制列。寬度有三檔（螢幕的 1/2、2/3、92%）。只在收聽或暫停時存在。所有呼叫都在主執行緒
 */
@SuppressLint("StaticFieldLeak") // 用 application context，hide 時整個丟掉
object FloatingCaptions {
    private var panel: Panel? = null
    private var shownAt = 0L

    /** 浮動字幕開著時的模式，沒開是 null */
    val activeMode get() = panel?.mode

    /** 回到 App 時收起。剛打開時不收：離開分割畫面的過程中畫面可能短暫重建 */
    fun hideWhenReturning() {
        if (SystemClock.uptimeMillis() - shownAt > 1500) hide()
    }

    fun show(context: Context) {
        if (panel != null || Session.state == Session.State.STOPPED) return
        val app = context.applicationContext
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val windowContext = app.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        val themed = ContextThemeWrapper(windowContext, android.R.style.Theme_DeviceDefault)
        panel = Panel(themed).also { it.attach() }
        shownAt = SystemClock.uptimeMillis()
    }

    fun hide() {
        panel?.detach()
        panel = null
    }

    @SuppressLint("ViewConstructor", "ClickableViewAccessibility")
    private class Panel(context: Context) : LinearLayout(context) {
        private val settings = Settings(context)
        val mode get() = settings.floatingMode
        private val windows = context.getSystemService(WindowManager::class.java)
        private val history = BottomStack(context)
        private val captions = LinkedHashMap<Int, LiveCaptionView>()
        private val placeholder = TextView(context).apply { setTextColor(DIM) }
        private val live = LiveCaptionView(context).apply { textColor = DIM }
        private val controls = LinearLayout(context)
        private val backupNotice = TextView(context).apply {
            text = "⚠ 目前是備援翻譯 ML Kit"
            setBackgroundColor(BACKGROUND)
            textSize = 12f
            setTextColor(0xFFFFD080.toInt())
        }
        private val pauseButton = button("❚❚") {
            if (Session.state == Session.State.PAUSED) Session.resume() else Session.pause()
        }
        private val modeButton = button("") {
            val modes = FloatingMode.entries
            settings.floatingMode = modes[(settings.floatingMode.ordinal + 1) % modes.size]
            settings.apply(Session.pipeline, settings.floatingMode)
            render()
        }
        private val pauseValue = TextView(context).apply {
            gravity = Gravity.CENTER
            textSize = 13f
            setTextColor(Color.WHITE)
        }
        private val params = WindowManager.LayoutParams(
            panelWidth(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // 不搶焦點，下面的 App 照常操作
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.BOTTOM or Gravity.START } // y 是離底部的距離

        private val listener: () -> Unit = { scheduleRender() }

        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false

        init {
            orientation = VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                setColor(BACKGROUND) // 不透明，後面 App 的文字才不會和字幕疊在一起
                cornerRadius = dp(14).toFloat()
            }
            controls.apply {
                orientation = VERTICAL
                visibility = GONE
                val first = listOf(
                    pauseButton,
                    modeButton,
                    button("A−") { resize(-2f) },
                    button("A＋") { resize(2f) },
                    button("App") { openApp() },
                    button("✕") { hide() },
                )
                addView(
                    LinearLayout(context).apply { first.forEach { addView(it, LayoutParams(0, dp(ROW_DP), 1f)) } },
                    MATCH_PARENT, WRAP_CONTENT,
                )
                val shorter = button("−") { adjustPause(-0.1) }
                shorter.contentDescription = "斷句停頓調短，句子變短"
                val longer = button("＋") { adjustPause(0.1) }
                longer.contentDescription = "斷句停頓調長，句子比較不碎"
                val narrower = button("窄") { changeWidth(-1) }
                narrower.contentDescription = "浮動字幕變窄"
                val wider = button("寬") { changeWidth(1) }
                wider.contentDescription = "浮動字幕變寬"
                addView(
                    LinearLayout(context).apply {
                        addView(shorter, LayoutParams(0, dp(ROW_DP), 1f))
                        addView(pauseValue, LayoutParams(0, dp(ROW_DP), 2f))
                        addView(longer, LayoutParams(0, dp(ROW_DP), 1f))
                        addView(narrower, LayoutParams(0, dp(ROW_DP), 1f))
                        addView(wider, LayoutParams(0, dp(ROW_DP), 1f))
                    },
                    MATCH_PARENT, WRAP_CONTENT,
                )
            }
            // 控制列和備援提示蓋在字幕上面，出現時視窗高度不變
            controls.setBackgroundColor(BACKGROUND)
            history.addView(placeholder)
            val top = LinearLayout(context).apply {
                orientation = VERTICAL
                addView(controls, MATCH_PARENT, WRAP_CONTENT)
                addView(backupNotice, MATCH_PARENT, WRAP_CONTENT)
            }
            val upper = FrameLayout(context).apply {
                addView(history, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                addView(top, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP))
            }
            addView(upper, MATCH_PARENT, 0)
            addView(live, MATCH_PARENT, WRAP_CONTENT)
            setOnTouchListener { _, event -> drag(event) }
        }

        private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

        private fun screen() = windows.currentWindowMetrics.bounds

        private fun landscape() = screen().run { width() > height() }

        /** 沒選過時：窄螢幕用最寬，大螢幕用 2/3 */
        private fun widthLevel(): Int {
            val saved = settings.floatingWidth(landscape())
            if (saved in WIDTHS.indices) return saved
            return if (screen().width() < dp(600)) WIDTHS.lastIndex else 1
        }

        /** 依目前方向的螢幕寬度計算。太窄時控制列的按鈕按不到，所以有下限 */
        private fun panelWidth(): Int {
            val full = screen().width()
            val widest = (full * WIDTHS.last()).toInt()
            return (full * WIDTHS[widthLevel()]).toInt().coerceIn(minOf(dp(MIN_WIDTH_DP), widest), widest)
        }

        private fun changeWidth(step: Int) {
            val next = (widthLevel() + step).coerceIn(WIDTHS.indices)
            settings.setFloatingWidth(landscape(), next)
            val before = params.width
            params.width = panelWidth()
            params.x -= (params.width - before) / 2 // 以中心為準縮放
            clamp()
            settings.floatingX = params.x
            windows.updateViewLayout(this, params)
        }

        private fun button(label: String, action: () -> Unit) = Button(context).apply {
            text = label
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            setPadding(0, 0, 0, 0)
            setOnClickListener { action() }
        }

        fun attach() {
            params.x = settings.floatingX
            // 第一次放在靠近底部的地方
            params.y = settings.floatingBottom.takeIf { it >= 0 } ?: (screen().height() * 0.08f).toInt()
            clamp()
            windows.addView(this, params)
            settings.apply(Session.pipeline, settings.floatingMode)
            Session.addListener(listener)
            render()
        }

        fun detach() {
            Session.removeListener(listener)
            windows.removeView(this)
            // 回到主畫面的設定：恢復翻譯，預翻譯照開關
            settings.apply(Session.pipeline)
        }

        private fun clamp() {
            val bounds = screen()
            params.x = params.x.coerceIn(0, maxOf(0, bounds.width() - params.width))
            params.y = params.y.coerceIn(0, maxOf(0, bounds.height() - maxOf(height, dp(100))))
        }

        private fun drag(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    val slop = ViewConfiguration.get(context).scaledTouchSlop
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) dragging = true
                    if (dragging) {
                        params.x = startX + dx.toInt()
                        params.y = startY - dy.toInt()
                        clamp()
                        windows.updateViewLayout(this, params)
                    }
                }
                MotionEvent.ACTION_UP -> if (dragging) {
                    settings.floatingX = params.x
                    settings.floatingBottom = params.y
                } else {
                    controls.visibility = if (controls.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                }
            }
            return true
        }

        /** 摺疊、展開、旋轉後重新配合螢幕大小 */
        override fun onConfigurationChanged(newConfig: Configuration) {
            super.onConfigurationChanged(newConfig)
            post {
                if (!isAttachedToWindow) return@post
                params.width = panelWidth()
                updateHeight()
                clamp()
                windows.updateViewLayout(this, params)
            }
        }

        private fun updateHeight() {
            val size = settings.floatingTextSize
            val sp = resources.displayMetrics.density * resources.configuration.fontScale
            val rows = if (settings.floatingMode == FloatingMode.CHINESE) 4.5f else 7.5f
            // 至少要放得下兩排控制列
            val wanted = maxOf((size * sp * rows).toInt(), dp(ROW_DP * 2))
            val height = minOf(wanted, (screen().height() * 0.4f).toInt())
            val area = history.parent as View
            if (area.layoutParams.height != height) {
                area.layoutParams = area.layoutParams.also { it.height = height }
            }
        }

        private fun resize(step: Float) {
            settings.floatingTextSize += step
            render()
        }

        private fun adjustPause(step: Double) {
            settings.pauseSeconds += step
            Session.pipeline.pauseSeconds = settings.pauseSeconds
            render()
        }

        private fun openApp() {
            context.startActivity(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            hide()
        }

        private fun scheduleRender() {
            if (Session.state == Session.State.STOPPED) {
                // 通知按停止、擷取被系統結束等情況
                post { if (Session.state == Session.State.STOPPED) hide() }
                return
            }
            // 日文逐字出現本身就平順，不限制重畫頻率
            render()
        }

        private fun render() {
            val pipeline = Session.pipeline
            backupNotice.visibility = if (Session.usingBackupTranslator) View.VISIBLE else View.GONE

            modeButton.text = mode.label(Session.language)
            modeButton.contentDescription = "模式：${mode.description(Session.language)}，按一下換下一種"
            pauseValue.text = "斷句 ${settings.pauseSeconds} 秒"
            val paused = Session.state == Session.State.PAUSED
            // 收聽中螢幕不休眠
            val keepOn = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            val flags = if (paused) params.flags and keepOn.inv() else params.flags or keepOn
            if (flags != params.flags) {
                params.flags = flags
                if (isAttachedToWindow) windows.updateViewLayout(this, params)
            }
            pauseButton.text = if (paused) "▶" else "❚❚"
            pauseButton.contentDescription = if (paused) "繼續" else "暫停"

            // 定稿區的行數是上限（不補空行）；正在說的那段固定兩行
            updateHeight()

            val size = settings.floatingTextSize
            // 中文字級由 LiveCaptionView 乘上 0.85，只有中文時放回原大小
            val viewSize = if (mode == FloatingMode.CHINESE) size / 0.85f else size
            renderHistory(viewSize, mode, paused)

            if (mode == FloatingMode.CHINESE) {
                live.visibility = View.GONE
            } else {
                live.visibility = View.VISIBLE
                live.bind(pipeline.pending, "", viewSize, LIVE_LINES, chineseLines = 0)
            }
        }

        /** 切好的句子。日文不再改，中文翻好才補上，新的一句來了往上推 */
        private fun renderHistory(viewSize: Float, mode: FloatingMode, paused: Boolean) {
            val showJapanese = mode != FloatingMode.CHINESE
            val candidates = if (showJapanese) {
                Session.pipeline.lines
            } else {
                Session.pipeline.lines.filter { it.chinese.isNotEmpty() || it.failed }
            }
            // 平假名算好才放上去，日文不會先以沒標音的樣子出現
            val done = candidates.takeLast(HISTORY_LINES).filter { line ->
                !showJapanese || line.id in captions ||
                    Annotator.ready(line.japanese) { if (isAttachedToWindow) render() }
            }
            val ids = done.mapTo(HashSet()) { it.id }
            captions.keys.filter { it !in ids }.forEach { history.removeView(captions.remove(it)) }
            val empty = done.isEmpty()
            placeholder.visibility = if (empty) View.VISIBLE else View.GONE
            if (empty) {
                val hint = if (paused) "已暫停" else "等待聲音…"
                if (placeholder.text.toString() != hint) placeholder.text = hint
                placeholder.textSize = viewSize * 0.85f
            }
            done.forEachIndexed { index, line ->
                // 顏色固定：往上推的舊字幕外觀不變
                val view = captions.getOrPut(line.id) {
                    LiveCaptionView(context).apply {
                        textColor = Color.WHITE
                        chineseColor = CaptionColors.CHINESE_ON_DARK // 浮動字幕固定深色底
                        setPadding(0, 0, 0, dp(4))
                    }
                }
                // 順序要和句子一致（換模式後重新出現的舊句子不能排到最下面）。第 0 個是提示文字
                val position = index + 1
                if (history.getChildAt(position) !== view) {
                    if (view.parent != null) history.removeView(view)
                    history.addView(view, position)
                }
                val chinese = when {
                    mode == FloatingMode.ORIGINAL || line.skipped -> null
                    line.failed -> "（翻譯失敗）"
                    // 翻譯中先佔一行，中文回來時畫面比較不會跳
                    else -> line.chinese.ifEmpty { "…" }
                }
                view.bind(
                    line.japanese, chinese.orEmpty(), viewSize,
                    if (showJapanese) NO_LIMIT else 0, if (chinese == null) 0 else NO_LIMIT, fixedHeight = false,
                )
            }
        }

        private companion object {
            const val ROW_DP = 42
            const val MIN_WIDTH_DP = 280
            val WIDTHS = floatArrayOf(1f / 2, 2f / 3, 0.92f)
            val BACKGROUND = 0xFF101418.toInt()
            const val LIVE_LINES = 2
            const val HISTORY_LINES = 4
            const val NO_LIMIT = 20
            val DIM = 0xFFB8C4D0.toInt()
        }
    }
}
