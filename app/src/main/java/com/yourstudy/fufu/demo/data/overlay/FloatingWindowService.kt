package com.yourstudy.fufu.demo.data.overlay

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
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
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.IBinder
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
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
import kotlin.math.abs

/**
 * 悬浮窗控制服务（双窗口零瞬移架构 + 方案 B1 收起态）：
 * - 展开态与收起态各自持有独立固定尺寸的 WindowManager 窗口（gravity 锁定停靠边，x 恒为 0）。
 *   收起/展开过程中 **不缩放窗口尺寸、不改变 windowParams.x**，从根源消除 Android 12 USE_BLAST
 *   与 SurfaceFlinger 提交不同步导致的「瞬移到屏幕中间偏左再滑回右侧」问题。
 * - 收起态（方案 B1）：透明磨砂贴边小拉手，上方发光状态圆点 + 下方竖排三字（待机中 / 运行中 / 已暂停），
 *   紧贴左右屏幕边缘，支持上下拖拽与松手吸附换边。
 * - 展开态：半透明深色毛玻璃单行控制条（运行 / 暂停 / 停止 / 退出 + 顶部状态栏与「收起」按钮）。
 * - 全程使用 TextView 胶囊按钮避开系统 Button 默认 minWidth=88dp 导致 720p 窄屏挤压换行的问题。
 */
class FloatingWindowService : Service() {

    private enum class RunState(val dotColor: Int, val verticalLabel: String) {
        READY(0xFF90CAF9.toInt(), "待机中"),
        RUNNING(0xFF4ADE80.toInt(), "运行中"),
        PAUSED(0xFFFBBF24.toInt(), "已暂停")
    }

    private var windowManager: WindowManager? = null

    private var expandedHost: FrameLayout? = null
    private var expandedParams: WindowManager.LayoutParams? = null
    private var expandedPanel: LinearLayout? = null
    private var expandedHeader: LinearLayout? = null
    private var expandedButtonRow: LinearLayout? = null
    private var expandedAttached = false

    private var collapsedHost: FrameLayout? = null
    private var collapsedParams: WindowManager.LayoutParams? = null
    private var collapsedTab: LinearLayout? = null
    private var collapsedDotHalo: View? = null
    private var collapsedDotCore: View? = null
    private val collapsedCharViews = mutableListOf<TextView>()
    private var collapsedAttached = false

    private var statusText: TextView? = null
    private var pauseButton: TextView? = null

    private var paused = false
    private var collapsed = false
    private var dockRight = true
    private var runState = RunState.READY
    private var anchorCenterY = 0

    private var activeTransition: AnimatorSet? = null
    private var snapAnimator: ValueAnimator? = null
    private var isTransitioning = false
    private var isDraggingCollapsed = false

    private val prefs by lazy { getSharedPreferences("floating_window", MODE_PRIVATE) }
    private val timeFmt by lazy { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    private val expandInterpolator = PathInterpolator(0.18f, 0.92f, 0.28f, 1.04f)
    private val collapseInterpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)
    private val snapInterpolator = PathInterpolator(0.2f, 0.9f, 0.25f, 1.04f)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundCompat()
        if (!hasOverlayPermission(this)) {
            Log.w(TAG, "无悬浮窗权限，服务退出")
            stopSelf()
            return
        }
        initOverlay()
        Log.i(TAG, "悬浮窗已显示 (dual-window B1)")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (windowManager != null && collapsed) {
            setCollapsed(false, animate = true)
        }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        cancelAnimations()
        if (collapsed) {
            applyExpandedDockLayout()
            applyCollapsedDockLayout(floating = false)
            attachCollapsedAtCurrentAnchor(visibleAlpha = COLLAPSED_IDLE_ALPHA)
            detachExpanded()
        } else {
            applyExpandedDockLayout()
            applyCollapsedDockLayout(floating = false)
            attachExpandedAtCurrentAnchor(visibleAlpha = 1f)
            detachCollapsed()
        }
    }

    private fun initOverlay() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm

        dockRight = prefs.getBoolean(KEY_DOCK_RIGHT, true)
        collapsed = prefs.getBoolean(KEY_COLLAPSED, false)
        anchorCenterY = prefs.getInt(KEY_CENTER_Y, dp(160f))

        buildExpandedWindow()
        buildCollapsedWindow()

        if (collapsed) {
            attachCollapsedAtCurrentAnchor(visibleAlpha = COLLAPSED_IDLE_ALPHA)
        } else {
            attachExpandedAtCurrentAnchor(visibleAlpha = 1f)
        }
    }

    private fun baseWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun gravityForDock(): Int =
        Gravity.TOP or (if (dockRight) Gravity.END else Gravity.START)

    private fun createWindowParams(width: Int, height: Int, y: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            width,
            height,
            baseWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = gravityForDock()
            x = 0
            this.y = y
            windowAnimations = 0
        }

    private fun buildExpandedWindow() {
        val host = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10f), dp(6f), dp(10f), dp(7f))
            elevation = 0f
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6f))
        }
        expandedHeader = header

        statusText = TextView(this).apply {
            text = "● 就绪（可拖拽 · 点右方收起）"
            textSize = 11f
            setTextColor(0xFFD0DCEB.toInt())
            isSingleLine = true
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val collapseChip = TextView(this).apply {
            text = "收起"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFF1F5F9.toInt())
            isSingleLine = true
            maxLines = 1
            gravity = Gravity.CENTER
            setPadding(dp(9f), dp(2.5f), dp(9f), dp(2.5f))
            background = GradientDrawable().apply {
                cornerRadius = dp(10f).toFloat()
                setColor(0x3DFFFFFF)
                setStroke(dp(0.8f).coerceAtLeast(1), 0x33FFFFFF)
            }
            setOnClickListener { setCollapsed(true, animate = true) }
        }
        header.addView(statusText)
        header.addView(gap(dp(8f)))
        header.addView(collapseChip)
        attachExpandedDragListener(header)
        panel.addView(header)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        expandedButtonRow = row

        row.addView(pill("运行", 0xDE2E7D32) {
            paused = false
            pauseButton?.text = "暂停"
            applyRunState(RunState.RUNNING)
            feedback("已请求运行")
            onRun?.invoke() ?: Log.w(TAG, "onRun 未注册")
        })
        row.addView(gap(dp(5f)))

        val pBtn = pill("暂停", 0xDEEF6C00) {
            paused = !paused
            pauseButton?.text = if (paused) "继续" else "暂停"
            applyRunState(if (paused) RunState.PAUSED else RunState.RUNNING)
            feedback(if (paused) "已暂停" else "已继续")
            if (paused) onPause?.invoke() else onResume?.invoke()
        }
        pauseButton = pBtn
        row.addView(pBtn)
        row.addView(gap(dp(5f)))

        row.addView(pill("停止", 0xDEC62828) {
            paused = false
            pauseButton?.text = "暂停"
            applyRunState(RunState.READY)
            feedback("已请求停止")
            onStop?.invoke() ?: Log.w(TAG, "onStop 未注册")
        })
        row.addView(gap(dp(5f)))

        row.addView(pill("退出", 0xCC475569) {
            closeAndReturnApp()
        })

        panel.addView(row)
        host.addView(panel)

        expandedHost = host
        expandedPanel = panel
        applyExpandedDockLayout()
    }

    private fun buildCollapsedWindow() {
        val tabW = dp(COLLAPSED_WIDTH_DP)
        val tabH = dp(COLLAPSED_HEIGHT_DP)

        val host = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }
        val tab = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2f), dp(7f), dp(2f), dp(7f))
            elevation = 0f
            alpha = COLLAPSED_IDLE_ALPHA
            layoutParams = FrameLayout.LayoutParams(tabW, tabH)
        }

        // 顶部发光状态圆点（外圈柔光 + 内圈实心白边）
        val haloSize = dp(13f)
        val coreSize = dp(7.5f)
        val dotBox = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(haloSize, haloSize).apply {
                bottomMargin = dp(4f)
            }
        }
        val halo = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(haloSize, haloSize, Gravity.CENTER)
        }
        val core = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(coreSize, coreSize, Gravity.CENTER)
        }
        dotBox.addView(halo)
        dotBox.addView(core)
        collapsedDotHalo = halo
        collapsedDotCore = core
        tab.addView(dotBox)

        // 竖排三字（待机中 / 运行中 / 已暂停），三行独立居中避免不同 ROM 行距偏移
        collapsedCharViews.clear()
        runState.verticalLabel.forEachIndexed { idx, ch ->
            val tv = TextView(this).apply {
                text = ch.toString()
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(0xF5FFFFFF.toInt())
                includeFontPadding = false
                gravity = Gravity.CENTER
                setShadowLayer(dp(1.5f).toFloat(), 0f, dp(0.6f).toFloat(), 0x77000000)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) topMargin = dp(1.5f)
                }
            }
            collapsedCharViews.add(tv)
            tab.addView(tv)
        }

        host.addView(tab)
        attachCollapsedDragListener(tab) {
            setCollapsed(false, animate = true)
        }

        collapsedHost = host
        collapsedTab = tab
        applyRunState(runState)
        applyCollapsedDockLayout(floating = false)
    }

    private fun applyRunState(state: RunState) {
        runState = state
        val c = state.dotColor
        val haloColor = Color.argb(95, Color.red(c), Color.green(c), Color.blue(c))
        collapsedDotHalo?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(haloColor)
        }
        collapsedDotCore?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(c)
            setStroke(dp(0.9f).coerceAtLeast(1), 0xB8FFFFFF.toInt())
        }
        val chars = state.verticalLabel
        collapsedCharViews.forEachIndexed { i, tv ->
            tv.text = chars.getOrNull(i)?.toString().orEmpty()
        }
    }

    private fun applyExpandedDockLayout() {
        val panel = expandedPanel ?: return
        val margin = dp(EXPANDED_MARGIN_DP)
        panel.layoutParams = (panel.layoutParams as? FrameLayout.LayoutParams
            ?: FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )).apply {
            gravity = (if (dockRight) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
            marginStart = if (!dockRight) margin else 0
            marginEnd = if (dockRight) margin else 0
        }
        val r = dp(16f).toFloat()
        panel.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xCE1E2936.toInt(), 0xDC111822.toInt())
        ).apply {
            cornerRadius = r
            setStroke(dp(1f).coerceAtLeast(1), 0x48FFFFFF)
        }
    }

    private fun applyCollapsedDockLayout(floating: Boolean) {
        val tab = collapsedTab ?: return
        val innerR = dp(15f).toFloat()
        val outerR = if (floating) innerR else 0f
        val radii = if (dockRight) {
            floatArrayOf(innerR, innerR, outerR, outerR, outerR, outerR, innerR, innerR)
        } else {
            floatArrayOf(outerR, outerR, innerR, innerR, innerR, innerR, outerR, outerR)
        }
        val strokePx = dp(1f).coerceAtLeast(1)
        val strokeInset = if (floating) 0 else -(strokePx * 2)

        // 高透磨砂玻璃质感：浅白高光渐变 + 轻微烟熏底色 + 明亮内侧描边（贴屏幕边一侧裁掉描边）
        val glassBase = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x68243344, 0x4C182230, 0x5C1E2A3A)
        ).apply {
            cornerRadii = radii
            setStroke(strokePx, 0x99FFFFFF.toInt())
        }
        val layers = LayerDrawable(arrayOf(glassBase))
        if (!floating) {
            if (dockRight) {
                layers.setLayerInset(0, 0, 0, strokeInset, 0)
            } else {
                layers.setLayerInset(0, strokeInset, 0, 0, 0)
            }
        }
        tab.background = layers
    }

    private fun attachExpandedAtCurrentAnchor(visibleAlpha: Float): Pair<Int, Int> {
        val host = expandedHost ?: return 0 to 0
        val panel = expandedPanel ?: return 0 to 0
        val wm = windowManager ?: return 0 to 0

        applyExpandedDockLayout()
        val (expandedW, expandedH) = measureViewSize(panel)
        val fullW = expandedW + dp(EXPANDED_MARGIN_DP)
        val y = clampYWithHeight(anchorCenterY - expandedH / 2, expandedH)
        val params = createWindowParams(fullW, expandedH, y)
        expandedParams = params

        panel.alpha = visibleAlpha
        panel.scaleX = 1f
        panel.scaleY = 1f
        panel.translationX = 0f

        if (!expandedAttached) {
            runCatching {
                wm.addView(host, params)
                expandedAttached = true
            }.onFailure { Log.w(TAG, "添加展开窗口失败: ${it.message}") }
        } else {
            runCatching { wm.updateViewLayout(host, params) }
        }
        return expandedW to expandedH
    }

    private fun attachCollapsedAtCurrentAnchor(visibleAlpha: Float) {
        val host = collapsedHost ?: return
        val tab = collapsedTab ?: return
        val wm = windowManager ?: return

        val tabW = dp(COLLAPSED_WIDTH_DP)
        val tabH = dp(COLLAPSED_HEIGHT_DP)
        val y = clampYWithHeight(anchorCenterY - tabH / 2, tabH)
        val params = createWindowParams(tabW, tabH, y)
        collapsedParams = params

        tab.alpha = visibleAlpha
        tab.scaleX = 1f
        tab.scaleY = 1f

        if (!collapsedAttached) {
            runCatching {
                wm.addView(host, params)
                collapsedAttached = true
            }.onFailure { Log.w(TAG, "添加收起窗口失败: ${it.message}") }
        } else {
            runCatching { wm.updateViewLayout(host, params) }
        }
    }

    private fun detachExpanded() {
        val host = expandedHost ?: return
        if (expandedAttached) {
            runCatching { windowManager?.removeViewImmediate(host) }
                .recoverCatching { windowManager?.removeView(host) }
            expandedAttached = false
        }
    }

    private fun detachCollapsed() {
        val host = collapsedHost ?: return
        if (collapsedAttached) {
            runCatching { windowManager?.removeViewImmediate(host) }
                .recoverCatching { windowManager?.removeView(host) }
            collapsedAttached = false
        }
    }

    private fun setCollapsed(collapse: Boolean, animate: Boolean) {
        if (collapsed == collapse && !isTransitioning) return
        cancelAnimations()
        collapsed = collapse
        prefs.edit()
            .putBoolean(KEY_COLLAPSED, collapse)
            .putInt(KEY_CENTER_Y, anchorCenterY)
            .apply()

        if (!animate) {
            if (collapse) {
                applyCollapsedDockLayout(floating = false)
                attachCollapsedAtCurrentAnchor(visibleAlpha = COLLAPSED_IDLE_ALPHA)
                detachExpanded()
            } else {
                attachExpandedAtCurrentAnchor(visibleAlpha = 1f)
                detachCollapsed()
            }
            return
        }

        if (!collapse) {
            runExpandAnimation()
        } else {
            runCollapseAnimation()
        }
    }

    private fun runExpandAnimation() {
        val expHost = expandedHost ?: return
        val panel = expandedPanel ?: return
        val tab = collapsedTab ?: return

        isTransitioning = true
        val (expandedW, expandedH) = attachExpandedAtCurrentAnchor(visibleAlpha = 0f)
        val dir = if (dockRight) 1f else -1f
        val startShift = dp(10f) * dir

        // 预先摆好展开起点，等窗口首帧 layout 完成后再启动动画，避免首帧闪白或缩放错位
        panel.pivotX = if (dockRight) expandedW.toFloat() else 0f
        panel.pivotY = expandedH / 2f
        panel.alpha = 0f
        panel.scaleX = 0.14f
        panel.scaleY = 0.54f
        panel.translationX = startShift

        expandedHeader?.alpha = 0f
        expandedHeader?.translationX = dp(8f) * dir
        expandedButtonRow?.alpha = 0f
        expandedButtonRow?.translationX = dp(12f) * dir

        val tabW = dp(COLLAPSED_WIDTH_DP)
        val tabH = dp(COLLAPSED_HEIGHT_DP)
        tab.pivotX = if (dockRight) tabW.toFloat() else 0f
        tab.pivotY = tabH / 2f

        expHost.post {
            if (!isTransitioning || collapsed) return@post
            val anims = mutableListOf<Animator>(
                ObjectAnimator.ofFloat(tab, View.ALPHA, tab.alpha, 0f).apply {
                    startDelay = 30L
                    duration = 110L
                },
                ObjectAnimator.ofFloat(tab, View.SCALE_X, 1f, 0.58f).apply {
                    duration = 140L
                },
                ObjectAnimator.ofFloat(tab, View.SCALE_Y, 1f, 0.85f).apply {
                    duration = 140L
                },
                ObjectAnimator.ofFloat(panel, View.ALPHA, 0.22f, 1f).apply {
                    duration = 190L
                    interpolator = expandInterpolator
                },
                ObjectAnimator.ofFloat(panel, View.SCALE_X, 0.14f, 1f).apply {
                    duration = EXPAND_DURATION_MS
                    interpolator = expandInterpolator
                },
                ObjectAnimator.ofFloat(panel, View.SCALE_Y, 0.54f, 1f).apply {
                    duration = EXPAND_DURATION_MS
                    interpolator = expandInterpolator
                },
                ObjectAnimator.ofFloat(panel, View.TRANSLATION_X, startShift, 0f).apply {
                    duration = EXPAND_DURATION_MS
                    interpolator = expandInterpolator
                }
            )
            expandedHeader?.let { header ->
                anims += ObjectAnimator.ofFloat(header, View.ALPHA, 0f, 1f).apply {
                    startDelay = 55L
                    duration = 180L
                }
                anims += ObjectAnimator.ofFloat(header, View.TRANSLATION_X, dp(8f) * dir, 0f).apply {
                    startDelay = 55L
                    duration = 200L
                    interpolator = expandInterpolator
                }
            }
            expandedButtonRow?.let { row ->
                anims += ObjectAnimator.ofFloat(row, View.ALPHA, 0f, 1f).apply {
                    startDelay = 75L
                    duration = 190L
                }
                anims += ObjectAnimator.ofFloat(row, View.TRANSLATION_X, dp(12f) * dir, 0f).apply {
                    startDelay = 75L
                    duration = 210L
                    interpolator = expandInterpolator
                }
            }

            val set = AnimatorSet().apply {
                playTogether(anims)
                addListener(object : AnimatorListenerAdapter() {
                    private var cancelled = false

                    override fun onAnimationCancel(animation: Animator) {
                        cancelled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        activeTransition = null
                        isTransitioning = false
                        if (cancelled) return
                        resetViewTransforms()
                        // 仅移除旧的收起窗口，展开窗口全程零 resize、零 x 位移
                        detachCollapsed()
                    }
                })
            }
            activeTransition = set
            set.start()
        }
    }

    private fun runCollapseAnimation() {
        val colHost = collapsedHost ?: return
        val panel = expandedPanel ?: return
        val tab = collapsedTab ?: return

        isTransitioning = true
        val (expandedW, expandedH) = measureViewSize(panel)
        val tabW = dp(COLLAPSED_WIDTH_DP)
        val tabH = dp(COLLAPSED_HEIGHT_DP)

        // 先在目标停靠边挂载固定尺寸的收起窗口（此时 alpha=0），其 mFrame 从第 0 帧即锁定在边缘
        applyCollapsedDockLayout(floating = false)
        attachCollapsedAtCurrentAnchor(visibleAlpha = 0f)

        val dir = if (dockRight) 1f else -1f
        val endShift = dp(10f) * dir
        panel.pivotX = if (dockRight) expandedW.toFloat() else 0f
        panel.pivotY = expandedH / 2f

        tab.pivotX = if (dockRight) tabW.toFloat() else 0f
        tab.pivotY = tabH / 2f
        tab.alpha = 0f
        tab.scaleX = 0.65f
        tab.scaleY = 0.85f

        colHost.post {
            if (!isTransitioning || !collapsed) return@post
            val anims = mutableListOf<Animator>(
                ObjectAnimator.ofFloat(panel, View.ALPHA, 1f, 0f).apply {
                    duration = 175L
                    interpolator = collapseInterpolator
                },
                ObjectAnimator.ofFloat(panel, View.SCALE_X, 1f, 0.14f).apply {
                    duration = COLLAPSE_DURATION_MS
                    interpolator = collapseInterpolator
                },
                ObjectAnimator.ofFloat(panel, View.SCALE_Y, 1f, 0.54f).apply {
                    duration = COLLAPSE_DURATION_MS
                    interpolator = collapseInterpolator
                },
                ObjectAnimator.ofFloat(panel, View.TRANSLATION_X, 0f, endShift).apply {
                    duration = COLLAPSE_DURATION_MS
                    interpolator = collapseInterpolator
                },
                ObjectAnimator.ofFloat(tab, View.ALPHA, 0f, COLLAPSED_IDLE_ALPHA).apply {
                    startDelay = 80L
                    duration = 140L
                    interpolator = expandInterpolator
                },
                ObjectAnimator.ofFloat(tab, View.SCALE_X, 0.65f, 1f).apply {
                    startDelay = 80L
                    duration = 155L
                    interpolator = expandInterpolator
                },
                ObjectAnimator.ofFloat(tab, View.SCALE_Y, 0.85f, 1f).apply {
                    startDelay = 80L
                    duration = 155L
                    interpolator = expandInterpolator
                }
            )
            expandedHeader?.let { header ->
                anims += ObjectAnimator.ofFloat(header, View.ALPHA, 1f, 0f).apply { duration = 95L }
            }
            expandedButtonRow?.let { row ->
                anims += ObjectAnimator.ofFloat(row, View.ALPHA, 1f, 0f).apply { duration = 95L }
            }

            val set = AnimatorSet().apply {
                playTogether(anims)
                addListener(object : AnimatorListenerAdapter() {
                    private var cancelled = false

                    override fun onAnimationCancel(animation: Animator) {
                        cancelled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        activeTransition = null
                        isTransitioning = false
                        if (cancelled) return
                        resetViewTransforms()
                        // 仅移除旧的展开窗口，收起窗口全程未曾 resize 或修改 x，绝对不会瞬移
                        detachExpanded()
                    }
                })
            }
            activeTransition = set
            set.start()
        }
    }

    private fun resetViewTransforms() {
        expandedPanel?.apply {
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
            translationX = 0f
        }
        expandedHeader?.apply {
            alpha = 1f
            translationX = 0f
        }
        expandedButtonRow?.apply {
            alpha = 1f
            translationX = 0f
        }
        collapsedTab?.apply {
            alpha = COLLAPSED_IDLE_ALPHA
            scaleX = 1f
            scaleY = 1f
        }
    }

    private fun cancelAnimations() {
        activeTransition?.cancel()
        activeTransition = null
        snapAnimator?.cancel()
        snapAnimator = null
        isTransitioning = false
        resetViewTransforms()
    }

    private fun animateCollapsedSnapToEdge(startOffsetFromDockedEdge: Int) {
        val host = collapsedHost ?: return
        val params = collapsedParams ?: return
        snapAnimator?.cancel()
        if (startOffsetFromDockedEdge == 0) {
            isDraggingCollapsed = false
            params.gravity = gravityForDock()
            params.x = 0
            runCatching { windowManager?.updateViewLayout(host, params) }
            applyCollapsedDockLayout(floating = false)
            collapsedTab?.animate()?.alpha(COLLAPSED_IDLE_ALPHA)?.setDuration(140L)?.start()
            return
        }
        snapAnimator = ValueAnimator.ofInt(startOffsetFromDockedEdge, 0).apply {
            duration = SNAP_DURATION_MS
            interpolator = snapInterpolator
            addUpdateListener { va ->
                if (!collapsedAttached || collapsedHost !== host) {
                    cancel()
                    return@addUpdateListener
                }
                params.gravity = gravityForDock()
                params.x = va.animatedValue as Int
                runCatching { windowManager?.updateViewLayout(host, params) }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    snapAnimator = null
                    isDraggingCollapsed = false
                    applyCollapsedDockLayout(floating = false)
                    collapsedTab?.animate()?.alpha(COLLAPSED_IDLE_ALPHA)?.setDuration(140L)?.start()
                }
            })
            start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachExpandedDragListener(target: View) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startScreenLeft = 0
        var startY = 0
        var dragging = false

        target.setOnTouchListener { _, event ->
            val host = expandedHost ?: return@setOnTouchListener false
            val params = expandedParams ?: return@setOnTouchListener false
            val screenW = resources.displayMetrics.widthPixels

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (isTransitioning) return@setOnTouchListener false
                    val viewW = host.width.takeIf { it > 0 } ?: measureViewSize(host).first
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startScreenLeft = if (dockRight) screenW - viewW - params.x else params.x
                    startY = params.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                    }
                    if (dragging) {
                        val viewW = host.width.takeIf { it > 0 } ?: measureViewSize(host).first
                        val viewH = host.height.takeIf { it > 0 } ?: measureViewSize(host).second
                        val newLeft = (startScreenLeft + dx).coerceIn(0, (screenW - viewW).coerceAtLeast(0))
                        params.x = if (dockRight) (screenW - viewW - newLeft).coerceAtLeast(0) else newLeft
                        params.y = clampYWithHeight(startY + dy, viewH)
                        anchorCenterY = params.y + viewH / 2
                        runCatching { windowManager?.updateViewLayout(host, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        val viewW = host.width.takeIf { it > 0 } ?: measureViewSize(host).first
                        val viewH = host.height.takeIf { it > 0 } ?: measureViewSize(host).second
                        val currentLeft = if (dockRight) screenW - viewW - params.x else params.x
                        dockRight = (currentLeft + viewW / 2) >= screenW / 2
                        anchorCenterY = params.y + viewH / 2
                        params.gravity = gravityForDock()
                        params.x = 0
                        applyExpandedDockLayout()
                        runCatching { windowManager?.updateViewLayout(host, params) }
                        prefs.edit()
                            .putBoolean(KEY_DOCK_RIGHT, dockRight)
                            .putInt(KEY_CENTER_Y, anchorCenterY)
                            .apply()
                    }
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachCollapsedDragListener(target: View, onTap: () -> Unit) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startScreenLeft = 0
        var startY = 0
        var dragging = false

        target.setOnTouchListener { _, event ->
            val host = collapsedHost ?: return@setOnTouchListener false
            val params = collapsedParams ?: return@setOnTouchListener false
            val screenW = resources.displayMetrics.widthPixels
            val tabW = dp(COLLAPSED_WIDTH_DP)
            val tabH = dp(COLLAPSED_HEIGHT_DP)

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (isTransitioning) return@setOnTouchListener false
                    snapAnimator?.cancel()
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startScreenLeft = if (dockRight) screenW - tabW - params.x else params.x
                    startY = params.y
                    dragging = false
                    collapsedTab?.animate()?.alpha(1f)?.setDuration(80L)?.start()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                        isDraggingCollapsed = true
                        applyCollapsedDockLayout(floating = true)
                    }
                    if (dragging) {
                        val newLeft = (startScreenLeft + dx).coerceIn(0, (screenW - tabW).coerceAtLeast(0))
                        params.x = if (dockRight) (screenW - tabW - newLeft).coerceAtLeast(0) else newLeft
                        params.y = clampYWithHeight(startY + dy, tabH)
                        anchorCenterY = params.y + tabH / 2
                        runCatching { windowManager?.updateViewLayout(host, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!dragging && event.actionMasked == MotionEvent.ACTION_UP) {
                        onTap()
                    } else if (dragging) {
                        val currentLeft = if (dockRight) screenW - tabW - params.x else params.x
                        dockRight = (currentLeft + tabW / 2) >= screenW / 2
                        anchorCenterY = params.y + tabH / 2
                        val offsetFromDocked = if (dockRight) {
                            (screenW - tabW - currentLeft).coerceAtLeast(0)
                        } else {
                            currentLeft.coerceAtLeast(0)
                        }
                        params.gravity = gravityForDock()
                        params.x = offsetFromDocked
                        runCatching { windowManager?.updateViewLayout(host, params) }
                        prefs.edit()
                            .putBoolean(KEY_DOCK_RIGHT, dockRight)
                            .putInt(KEY_CENTER_Y, anchorCenterY)
                            .apply()
                        animateCollapsedSnapToEdge(offsetFromDocked)
                    } else {
                        collapsedTab?.animate()?.alpha(COLLAPSED_IDLE_ALPHA)?.setDuration(140L)?.start()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun pill(text: String, color: Long, onClick: () -> Unit): TextView =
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
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            background = GradientDrawable().apply {
                cornerRadius = dp(14f).toFloat()
                setColor(color.toInt())
                setStroke(dp(0.8f).coerceAtLeast(1), 0x33FFFFFF)
            }
            setOnClickListener { onClick() }
        }

    private fun gap(widthPx: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(widthPx, 1)
    }

    private fun measureViewSize(view: View): Pair<Int, Int> {
        val spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        view.measure(spec, spec)
        return view.measuredWidth to view.measuredHeight
    }

    private fun clampYWithHeight(y: Int, viewHeight: Int): Int {
        val screenH = resources.displayMetrics.heightPixels
        val topMin = dp(24f)
        val bottomMax = (screenH - viewHeight - dp(24f)).coerceAtLeast(topMin)
        return y.coerceIn(topMin, bottomMax)
    }

    private fun feedback(msg: String) {
        statusText?.text = "● $msg · ${timeFmt.format(Date())}"
    }

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    private fun closeAndReturnApp() {
        prefs.edit().putBoolean(KEY_COLLAPSED, false).apply()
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
        detachExpanded()
        detachCollapsed()
        expandedHost = null
        expandedParams = null
        expandedPanel = null
        expandedHeader = null
        expandedButtonRow = null
        collapsedHost = null
        collapsedParams = null
        collapsedTab = null
        collapsedDotHalo = null
        collapsedDotCore = null
        collapsedCharViews.clear()
        statusText = null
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
            .setContentText("脚本控制条已就绪")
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
        removeOverlays()
        Log.i(TAG, "悬浮窗已关闭")
        super.onDestroy()
    }

    companion object {
        private const val TAG = "FloatingWindowService"
        private const val NOTIFICATION_ID = 1002
        private const val KEY_COLLAPSED = "collapsed"
        private const val KEY_DOCK_RIGHT = "dock_right"
        private const val KEY_CENTER_Y = "center_y"

        // 方案 B1：窄贴边（点 + 竖排三字）
        private const val COLLAPSED_WIDTH_DP = 28f
        private const val COLLAPSED_HEIGHT_DP = 76f
        private const val EXPANDED_MARGIN_DP = 6f
        private const val COLLAPSED_IDLE_ALPHA = 0.90f

        private const val EXPAND_DURATION_MS = 280L
        private const val COLLAPSE_DURATION_MS = 220L
        private const val SNAP_DURATION_MS = 220L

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
