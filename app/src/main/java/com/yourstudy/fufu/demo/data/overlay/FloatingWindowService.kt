package com.yourstudy.fufu.demo.data.overlay

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.yourstudy.fufu.demo.MainActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 悬浮窗控制服务（方案 A：顶部状态栏安全区单行胶囊 + 居中控制弹窗）：
 * - 收起态（默认 / 运行中）：单个极简胶囊严格停靠在顶部空白安全区（y≈6..46px < 48px，
 *   0 个识别 ROI 重合），合并展示运行状态圆点 +「待机中/运行中/已暂停」+ 当前环节简洁文案。
 *   彻底移除左侧 4 行常驻 HUD 与右侧贴边拉手，确保 y≥48 游戏区域 100% 纯净无遮挡、不影响识别。
 * - 展开态（点击顶部胶囊触发）：在屏幕正中央弹出简洁毛玻璃控制弹窗，展示最近 4 条玩家友好进度提示
 *   以及单行「运行 / 暂停 / 停止 / 退出」按钮；点「收起」或顶部胶囊即可收回顶部。
 * - 双固定尺寸 WindowManager 窗口（windowAnimations = 0），展开/收起零瞬移闪烁。
 */
class FloatingWindowService : Service() {

    private enum class RunState(val dotColor: Int, val label: String) {
        READY(0xFF90CAF9.toInt(), "待机中"),
        RUNNING(0xFF4ADE80.toInt(), "运行中"),
        PAUSED(0xFFFBBF24.toInt(), "已暂停")
    }

    private var windowManager: WindowManager? = null

    // 顶部状态栏安全区单行胶囊
    private var pillHost: FrameLayout? = null
    private var pillParams: WindowManager.LayoutParams? = null
    private var pillView: LinearLayout? = null
    private var pillDot: View? = null
    private var pillText: TextView? = null
    private var pillAttached = false

    // 屏幕居中控制弹窗（含简洁 4 行进度 + 控制按钮）
    private var dialogHost: FrameLayout? = null
    private var dialogParams: WindowManager.LayoutParams? = null
    private var dialogCard: LinearLayout? = null
    private var dialogStageDot: View? = null
    private var dialogTitleText: TextView? = null
    private val dialogLogViews = mutableListOf<TextView>()
    private var dialogAttached = false

    private var pauseButton: TextView? = null

    private var paused = false
    private var expanded = false
    private var runState = RunState.READY
    private var activeTransition: AnimatorSet? = null
    private var isTransitioning = false

    private val timeFmt by lazy { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    private val expandInterpolator = PathInterpolator(0.18f, 0.92f, 0.28f, 1.04f)
    private val collapseInterpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundCompat()
        if (!hasOverlayPermission(this)) {
            Log.w(TAG, "无悬浮窗权限，服务退出")
            stopSelf()
            return
        }
        activeInstance = this
        initOverlay()
        Log.i(TAG, "悬浮窗已显示 (scheme A: top pill + center dialog)")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (windowManager != null) {
            renderHudState(currentHudStage, currentHudDotColor, currentHudLines)
        }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        cancelAnimations()
        attachPill()
        if (expanded) {
            attachDialog(alpha = 1f, scale = 1f)
        } else {
            detachDialog()
        }
    }

    private fun initOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        buildTopPill()
        buildCenterDialog()
        // 默认以纯净顶部单行胶囊启动，不遮挡游戏画面
        expanded = false
        attachPill()
        renderHudState(currentHudStage, currentHudDotColor, currentHudLines)
    }

    private fun baseWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun buildTopPill() {
        val host = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }

        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9f), dp(2.5f), dp(10f), dp(2.5f))
            background = buildPillBg(RunState.READY.dotColor)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dp(PILL_HEIGHT_DP),
                Gravity.CENTER
            )
            setOnClickListener {
                if (!isTransitioning) {
                    setExpanded(!expanded, animate = true)
                }
            }
        }

        val dot = View(this).apply {
            val sz = dp(5.5f)
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply { rightMargin = dp(5f) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(RunState.READY.dotColor)
            }
        }

        val tv = TextView(this).apply {
            text = "待机中"
            textSize = 9.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFF8FAFC.toInt())
            setShadowLayer(2.5f, 0f, 1f, 0xCC000000.toInt())
            isSingleLine = true
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            maxWidth = dp(PILL_TEXT_MAX_DP)
        }

        pill.addView(dot)
        pill.addView(tv)
        host.addView(pill)

        pillHost = host
        pillView = pill
        pillDot = dot
        pillText = tv
        pillParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            dp(PILL_HEIGHT_DP),
            baseWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            // 严格停靠顶部空白安全区 y=6..46px（< 48px，720×1280 下 0 个模板 ROI 重合）
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = dp(PILL_TOP_DP)
            windowAnimations = 0
        }
    }

    private fun buildPillBg(accentColor: Int): GradientDrawable {
        val stroke = Color.argb(145, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        return GradientDrawable().apply {
            cornerRadius = dp(PILL_HEIGHT_DP / 2f).toFloat()
            setColor(0xB80C121E.toInt())
            setStroke(dp(1f).coerceAtLeast(1), stroke)
        }
    }

    private fun buildCenterDialog() {
        val host = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            // 点弹窗外侧任意区域自动收起回顶部胶囊
            setOnClickListener {
                if (expanded && !isTransitioning) {
                    setExpanded(false, animate = true)
                }
            }
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true // 拦截卡片内部点击，防止误触外侧关闭
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            background = GradientDrawable().apply {
                cornerRadius = dp(18f).toFloat()
                setColor(0xE8101624.toInt())
                setStroke(dp(1f).coerceAtLeast(1), 0x4D94A3B8)
            }
            layoutParams = FrameLayout.LayoutParams(
                dp(DIALOG_WIDTH_DP),
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }

        // 顶部标题栏：状态点 + 当前环节 + 右上角「收起」
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8f))
        }
        val dot = View(this).apply {
            val sz = dp(7.5f)
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply { rightMargin = dp(6f) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(RunState.READY.dotColor)
            }
        }
        val titleTv = TextView(this).apply {
            text = "待机中"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFF8FAFC.toInt())
            isSingleLine = true
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val collapseChip = TextView(this).apply {
            text = "收起"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFF1F5F9.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(11f), dp(3.5f), dp(11f), dp(3.5f))
            background = GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(0x33FFFFFF)
                setStroke(dp(0.8f).coerceAtLeast(1), 0x3DFFFFFF)
            }
            setOnClickListener {
                if (!isTransitioning) {
                    setExpanded(false, animate = true)
                }
            }
        }
        header.addView(dot)
        header.addView(titleTv)
        header.addView(gap(dp(8f)))
        header.addView(collapseChip)
        card.addView(header)

        // 中部简洁进度区（最近 4 条玩家可读状态，仅在展开弹窗中展示，不挡游戏识别）
        val logBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
            background = GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(0x88090D16.toInt())
                setStroke(dp(0.8f).coerceAtLeast(1), 0x26CBD5E1)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(11f) }
        }
        dialogLogViews.clear()
        repeat(HUD_MAX_LINES) {
            val lineView = TextView(this).apply {
                textSize = 10.5f
                typeface = Typeface.MONOSPACE
                isSingleLine = true
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                setPadding(0, dp(2f), 0, dp(2f))
            }
            dialogLogViews.add(lineView)
            logBox.addView(lineView)
        }
        card.addView(logBox)

        // 底部单行控制按钮（运行 / 暂停 / 停止 / 退出）
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        row.addView(pillButton("运行", 0xE62E7D32) {
            paused = false
            pauseButton?.text = "暂停"
            applyRunState(RunState.RUNNING)
            setExpanded(false, animate = true)
            onRun?.invoke() ?: Log.w(TAG, "onRun 未注册")
        })
        row.addView(gap(dp(7f)))

        val pBtn = pillButton("暂停", 0xE6EF6C00) {
            paused = !paused
            pauseButton?.text = if (paused) "继续" else "暂停"
            applyRunState(if (paused) RunState.PAUSED else RunState.RUNNING)
            if (paused) onPause?.invoke() else onResume?.invoke()
        }
        pauseButton = pBtn
        row.addView(pBtn)
        row.addView(gap(dp(7f)))

        row.addView(pillButton("停止", 0xE6C62828) {
            paused = false
            pauseButton?.text = "暂停"
            applyRunState(RunState.READY)
            onStop?.invoke() ?: Log.w(TAG, "onStop 未注册")
        })
        row.addView(gap(dp(7f)))

        row.addView(pillButton("退出", 0xD9475569) {
            closeAndReturnApp()
        })
        card.addView(row)

        host.addView(card)

        dialogHost = host
        dialogCard = card
        dialogStageDot = dot
        dialogTitleText = titleTv
        dialogParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            baseWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            windowAnimations = 0
        }
    }

    private fun pillButton(text: String, color: Long, onClick: () -> Unit): TextView =
        TextView(this).apply {
            this.text = text
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            isSingleLine = true
            maxLines = 1
            gravity = Gravity.CENTER
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(8f), dp(7.5f), dp(8f), dp(7.5f))
            background = GradientDrawable().apply {
                cornerRadius = dp(14f).toFloat()
                setColor(color.toInt())
                setStroke(dp(0.8f).coerceAtLeast(1), 0x38FFFFFF)
            }
            setOnClickListener { onClick() }
        }

    private fun applyRunState(state: RunState) {
        runState = state
        val stageText = when {
            state == RunState.READY && currentHudStage == "启动准备" -> "待机中"
            else -> currentHudStage
        }
        renderHudState(stageText, state.dotColor, currentHudLines)
    }

    private fun renderHudState(stage: String, dotColor: Int, lines: List<HudLine>) {
        // 顶部胶囊文案：状态字样 + 简洁环节/最新状态
        val latestHint = lines.lastOrNull()?.text?.takeIf { !it.startsWith("等待") && !it.startsWith("仅显示") && !it.startsWith("已过滤") && !it.startsWith("纯透明") }
        val pillLabel = when (runState) {
            RunState.RUNNING -> buildString {
                append("运行中")
                if (stage.isNotBlank() && stage != "待机中") {
                    append(" · ")
                    append(stage)
                }
                if (!latestHint.isNullOrBlank() && latestHint != stage) {
                    append(" · ")
                    append(latestHint)
                }
            }
            RunState.PAUSED -> if (stage.isNotBlank() && stage != "待机中") "已暂停 · $stage" else "已暂停"
            RunState.READY -> when (stage) {
                "已完成" -> "已完成"
                "执行异常" -> "执行异常"
                "已停止" -> "已停止"
                else -> "待机中"
            }
        }
        val activeColor = when {
            stage == "执行异常" -> 0xFFF87171.toInt()
            runState == RunState.RUNNING -> dotColor
            runState == RunState.PAUSED -> RunState.PAUSED.dotColor
            stage == "已完成" -> 0xFF4ADE80.toInt()
            else -> RunState.READY.dotColor
        }

        pillDot?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(activeColor)
        }
        pillView?.background = buildPillBg(activeColor)
        pillText?.text = pillLabel

        dialogStageDot?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(activeColor)
        }
        dialogTitleText?.text = when (runState) {
            RunState.RUNNING -> "运行中 · $stage"
            RunState.PAUSED -> "已暂停 · $stage"
            RunState.READY -> if (stage in setOf("已完成", "执行异常", "已停止")) stage else "麦芬小助手 · $stage"
        }

        val padded = lines.takeLast(HUD_MAX_LINES)
        dialogLogViews.forEachIndexed { idx, tv ->
            val entry = padded.getOrNull(idx)
            if (entry == null) {
                tv.text = ""
            } else {
                val ssb = SpannableStringBuilder()
                val textColor = when (entry.level) {
                    "ERR" -> 0xFFFCA5A5.toInt()
                    "WRN" -> 0xFFFDE68A.toInt()
                    "OK" -> 0xFF86EFAC.toInt()
                    else -> 0xFFF1F5F9.toInt()
                }
                val s0 = ssb.length
                ssb.append("${entry.time}  ")
                ssb.setSpan(ForegroundColorSpan(0x99CBD5E1.toInt()), s0, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                val s1 = ssb.length
                ssb.append(entry.text)
                ssb.setSpan(ForegroundColorSpan(textColor), s1, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                tv.text = ssb
            }
        }
    }

    private fun setExpanded(target: Boolean, animate: Boolean) {
        if (target == expanded && !isTransitioning) return
        cancelAnimations()
        expanded = target

        val card = dialogCard ?: return
        if (target) {
            renderHudState(currentHudStage, currentHudDotColor, currentHudLines)
            attachDialog(alpha = if (animate) 0f else 1f, scale = if (animate) 0.90f else 1f)
            if (animate) {
                isTransitioning = true
                val hostAlpha = ObjectAnimator.ofFloat(dialogHost, View.ALPHA, 0f, 1f)
                val sx = ObjectAnimator.ofFloat(card, View.SCALE_X, 0.90f, 1f)
                val sy = ObjectAnimator.ofFloat(card, View.SCALE_Y, 0.90f, 1f)
                activeTransition = AnimatorSet().apply {
                    duration = EXPAND_DURATION_MS
                    interpolator = expandInterpolator
                    playTogether(hostAlpha, sx, sy)
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            isTransitioning = false
                            activeTransition = null
                        }
                    })
                    start()
                }
            }
        } else {
            if (animate && dialogAttached) {
                isTransitioning = true
                val hostAlpha = ObjectAnimator.ofFloat(dialogHost, View.ALPHA, 1f, 0f)
                val sx = ObjectAnimator.ofFloat(card, View.SCALE_X, 1f, 0.92f)
                val sy = ObjectAnimator.ofFloat(card, View.SCALE_Y, 1f, 0.92f)
                activeTransition = AnimatorSet().apply {
                    duration = COLLAPSE_DURATION_MS
                    interpolator = collapseInterpolator
                    playTogether(hostAlpha, sx, sy)
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            detachDialog()
                            isTransitioning = false
                            activeTransition = null
                        }
                    })
                    start()
                }
            } else {
                detachDialog()
            }
        }
    }

    private fun attachPill() {
        val wm = windowManager ?: return
        val host = pillHost ?: return
        val params = pillParams ?: return
        if (pillAttached) {
            runCatching { wm.updateViewLayout(host, params) }
            return
        }
        runCatching {
            wm.addView(host, params)
            pillAttached = true
        }.onFailure {
            Log.w(TAG, "顶部胶囊挂载失败: ${it.message}")
        }
    }

    private fun detachPill() {
        if (!pillAttached) return
        val host = pillHost ?: return
        runCatching { windowManager?.removeViewImmediate(host) }
        pillAttached = false
    }

    private fun attachDialog(alpha: Float, scale: Float) {
        val wm = windowManager ?: return
        val host = dialogHost ?: return
        val params = dialogParams ?: return
        host.alpha = alpha
        dialogCard?.scaleX = scale
        dialogCard?.scaleY = scale
        if (dialogAttached) {
            runCatching { wm.updateViewLayout(host, params) }
            return
        }
        runCatching {
            wm.addView(host, params)
            dialogAttached = true
        }.onFailure {
            Log.w(TAG, "居中弹窗挂载失败: ${it.message}")
        }
    }

    private fun detachDialog() {
        if (!dialogAttached) return
        val host = dialogHost ?: return
        runCatching { windowManager?.removeViewImmediate(host) }
        dialogAttached = false
    }

    private fun cancelAnimations() {
        activeTransition?.cancel()
        activeTransition = null
        isTransitioning = false
    }

    private fun gap(widthPx: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(widthPx, 1)
    }

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    private fun closeAndReturnApp() {
        // 退出悬浮窗时联动停止脚本（主界面无「继续」按钮，用停止而非暂停避免后台残留）
        paused = false
        pauseButton?.text = "暂停"
        applyRunState(RunState.READY)
        onStop?.invoke()
        removeOverlays()
        stopSelf()
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "返回 App 失败: ${e.message}")
        }
    }

    private fun removeOverlays() {
        cancelAnimations()
        detachDialog()
        detachPill()
        pillHost = null
        pillParams = null
        pillView = null
        pillDot = null
        pillText = null
        dialogHost = null
        dialogParams = null
        dialogCard = null
        dialogStageDot = null
        dialogTitleText = null
        dialogLogViews.clear()
        pauseButton = null
    }

    private fun startForegroundCompat() {
        val channelId = "floating_window_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "悬浮窗控制",
                NotificationManager.IMPORTANCE_LOW
            )
            channel.description = "脚本悬浮窗控制条"
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("麦芬小助手 悬浮窗运行中")
            .setContentText("点击屏幕顶部状态胶囊即可展开控制弹窗")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        removeOverlays()
        Log.i(TAG, "悬浮窗已关闭")
        super.onDestroy()
    }

    data class HudLine(
        val time: String,
        val level: String,
        val text: String
    )

    companion object {
        private const val TAG = "FloatingWindowService"
        private const val NOTIFICATION_ID = 1002

        // 顶部状态栏空白安全区（y=6..46px < 48px，0 个模板 ROI 重合）
        private const val PILL_TOP_DP = 3f
        private const val PILL_HEIGHT_DP = 20f
        private const val PILL_TEXT_MAX_DP = 205f
        private const val DIALOG_WIDTH_DP = 286f
        private const val HUD_MAX_LINES = 4

        private const val EXPAND_DURATION_MS = 220L
        private const val COLLAPSE_DURATION_MS = 160L

        private val DEFAULT_HUD_LINES = listOf(
            HudLine("--:--:--", "INF", "等待脚本启动…"),
            HudLine("--:--:--", "INF", "运行中顶部单行胶囊不挡画面"),
            HudLine("--:--:--", "INF", "点击顶部胶囊即可展开/收起"),
            HudLine("--:--:--", "INF", "已过滤坐标与底层调试日志")
        )

        @Volatile private var activeInstance: FloatingWindowService? = null
        @Volatile private var currentHudStage: String = "待机中"
        @Volatile private var currentHudDotColor: Int = 0xFF90CAF9.toInt()
        @Volatile private var currentHudLines: List<HudLine> = DEFAULT_HUD_LINES

        fun updateHud(stage: String, dotColor: Int, lines: List<HudLine>) {
            currentHudStage = stage
            currentHudDotColor = dotColor
            currentHudLines = if (lines.isEmpty()) DEFAULT_HUD_LINES else lines.takeLast(HUD_MAX_LINES)
            val inst = activeInstance ?: return
            inst.pillHost?.post {
                if (stage == "已完成" || stage == "已停止" || stage == "执行异常") {
                    inst.runState = RunState.READY
                    inst.paused = false
                    inst.pauseButton?.text = "暂停"
                } else if (inst.runState == RunState.READY && stage != "待机中") {
                    inst.runState = RunState.RUNNING
                }
                inst.renderHudState(currentHudStage, currentHudDotColor, currentHudLines)
            }
        }

        @Volatile var onRun: (() -> Unit)? = null
        @Volatile var onStop: (() -> Unit)? = null
        @Volatile var onPause: (() -> Unit)? = null
        @Volatile var onResume: (() -> Unit)? = null

        fun clearCallbacks() {
            onRun = null
            onStop = null
            onPause = null
            onResume = null
        }

        /**
         * 悬浮窗权限检查（#12）：
         * 直接查 AppOpsManager 的 system_alert_window 开关状态。
         */
        fun hasOverlayPermission(context: Context): Boolean {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? android.app.AppOpsManager
                ?: return false
            val mode: Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                appOps.unsafeCheckOpNoThrow(
                    android.app.AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                    android.os.Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    android.app.AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                    android.os.Process.myUid(),
                    context.packageName
                )
            }
            return mode == android.app.AppOpsManager.MODE_ALLOWED
        }

        fun start(context: Context) {
            val intent = Intent(context, FloatingWindowService::class.java)
            androidx.core.content.ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingWindowService::class.java))
        }
    }
}
