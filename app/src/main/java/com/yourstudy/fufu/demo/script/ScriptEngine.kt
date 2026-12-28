package com.yourstudy.fufu.demo.script

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.File
import java.io.FileOutputStream
import com.yourstudy.fufu.demo.data.debug.DebugAnnotationBox
import com.yourstudy.fufu.demo.data.debug.DebugAnnotator
import com.yourstudy.fufu.demo.data.debug.FailureScreenshot
import com.yourstudy.fufu.demo.data.image.CoordinateMapper
import com.yourstudy.fufu.demo.data.image.GrayFrame
import com.yourstudy.fufu.demo.data.image.MatchMethod
import com.yourstudy.fufu.demo.data.image.MatchResult
import com.yourstudy.fufu.demo.data.image.RecognitionMode
import com.yourstudy.fufu.demo.data.image.RecognitionRegistry
import com.yourstudy.fufu.demo.data.image.RecognitionSpec
import com.yourstudy.fufu.demo.data.image.RecognitionTarget
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.data.image.TemplateCacheStats
import com.yourstudy.fufu.demo.data.ocr.OcrTextRegion
import com.yourstudy.fufu.demo.data.ocr.extractOcrFractions
import com.yourstudy.fufu.demo.data.ocr.extractOcrNumbers
import com.yourstudy.fufu.demo.data.ocr.selectOcrMatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** 步骤失败（可被 retry 重试、被 onError 兜底） */
class StepFailedException(message: String) : Exception(message)

/** 用户主动停止（不可被 retry 吞掉） */
class ScriptStoppedException(message: String = "用户停止") : Exception(message)

/**
 * 脚本执行器
 *
 * 把 Script 跑起来，按步骤调接口。
 * - 每步执行后更新 log（用 StateFlow 让 UI 订阅）
 * - 支持暂停/继续/停止
 * - 出错自动停止 + 报告
 */
class ScriptEngine(
    private val context: Context,
    private val capture: ScreenCapture,
    private val finder: ImageFinder,
    private val input: InputSimulator,
    private val ocr: OCR
) {
    enum class State { IDLE, RUNNING, PAUSED, FINISHED, STOPPED, ERROR }

    data class LogEntry(
        val timestamp: Long = System.currentTimeMillis(),
        val type: String,        // INFO / OK / ERROR / DEBUG
        val message: String
    )

    data class RunTelemetry(
        val captures: Int,
        val matchCount: Int,
        val matchTotalMs: Long,
        val ocrCalls: Int,
        val ocrTotalMs: Long,
        val templateCacheStats: TemplateCacheStats?
    )

    /** 可选自定义识别注册表（未设置时从 assets/recognition/muffin_recognition.json 懒加载）。 */
    var customRegistry: RecognitionRegistry? = null

    /** 开启后在找图/目标命中或未命中时由 DebugAnnotator 绘制标注 PNG 到 debug/hits/ 或 debug/failures/。 */
    var debugAnnotationEnabled: Boolean = false

    @Volatile
    private var _lastTelemetry: RunTelemetry? = null
    val lastTelemetry: RunTelemetry? get() = _lastTelemetry

    private val _state = MutableStateFlow(State.IDLE)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    // B3：真实进度心跳时间（只在有效动作/命中时更新；轮询/等待/DEBUG 日志不刷新）
    private val _lastProgressAt = MutableStateFlow(System.currentTimeMillis())
    val lastProgressAt: StateFlow<Long> = _lastProgressAt.asStateFlow()

    private fun markProgress() {
        _lastProgressAt.value = System.currentTimeMillis()
    }

    @Volatile private var paused = false
    @Volatile private var stopped = false

    // 识别工作单线程收敛：OpenCV Mat 非线程安全、模板缓存只许在此线程访问（P0-1）
    // 全进程共享同一调度器视图：两个重叠运行的引擎实例之间也互斥（复核清单决议采纳）
    private val recognitionDispatcher = sharedRecognitionDispatcher

    companion object {
        private val sharedRecognitionDispatcher = Dispatchers.Default.limitedParallelism(1)
    }

    // 模板解码缓存：有界 LRU（B1 升级：超限逐出并回收；单线程收敛保证逐出不在匹配进行中发生）
    private val templateCache = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
            val evict = size > 48
            if (evict) eldest?.value?.recycle()
            return evict
        }
    }

    // 实际显示尺寸（手写坐标映射回退用；优先取最近一次截图尺寸）
    private val displaySize: Pair<Int, Int> by lazy {
        val m = context.resources.displayMetrics
        m.widthPixels to m.heightPixels
    }
    private var lastCaptureSize: Pair<Int, Int>? = null
    private fun currentCanvasSize(): Pair<Int, Int> = lastCaptureSize ?: displaySize

    // WaitForImage / UntilPage 轮询暂存的最后一帧副本（终局失败留证用；成功或已留证时清除）
    private var lastFrameStash: Bitmap? = null
    private var detectedPageInTick: LaunchPage? = null
    private var lastInputSucceeded: Boolean = false
    private val budgetCounts = mutableMapOf<String, Int>()
    private val learnedTemplateVersions = mutableMapOf<String, Int>()
    private var ocrInitialized: Boolean = false
    private var activeSnapshot: FrameSnapshotState? = null
    private var captureCount: Int = 0
    private var matchCount: Int = 0
    private var matchTotalMs: Long = 0L
    private var ocrCallCount: Int = 0
    private var ocrTotalMs: Long = 0L

    private class FrameSnapshotState(
        val bitmap: Bitmap,
        val defaultRoi: RelativeRect?,
        var grayFrame: GrayFrame? = null,
        val regionsByRoi: MutableMap<RelativeRect?, List<OcrTextRegion>> = mutableMapOf(),
        private val ownsResources: Boolean = true
    ) {
        fun getOrOpenGrayFrame(finder: ImageFinder): GrayFrame? {
            if (grayFrame == null) {
                grayFrame = finder.openGrayFrame(bitmap)
            }
            return grayFrame
        }

        fun childWithRoi(newDefaultRoi: RelativeRect?): FrameSnapshotState = FrameSnapshotState(
            bitmap = bitmap,
            defaultRoi = newDefaultRoi ?: defaultRoi,
            grayFrame = grayFrame,
            regionsByRoi = regionsByRoi,
            ownsResources = false
        )

        fun release() {
            if (!ownsResources) return
            grayFrame?.release()
            grayFrame = null
        }
    }

    private data class TargetEvaluation(
        val target: RecognitionTarget,
        val hit: Boolean,
        val pointX: Int = 0,
        val pointY: Int = 0,
        val score: Float? = null,
        val detail: String = "",
        val debugBox: DebugAnnotationBox? = null
    )

    private val assetsRegistry: RecognitionRegistry by lazy {
        RecognitionRegistry.fromAssets(context)
    }

    private fun resolveRegistry(): RecognitionRegistry = customRegistry ?: assetsRegistry

    private val pageDetector: PageDetector by lazy {
        PageDetector(finder, { name -> loadTemplate(name) }, resolveRegistry())
    }

    private suspend fun captureFrame(): Bitmap {
        val bitmap = capture.capture()
        captureCount++
        lastCaptureSize = bitmap.width to bitmap.height
        return bitmap
    }

    suspend fun run(script: Script) {
        if (_state.value == State.RUNNING) {
            addLog("ERROR", "脚本已在运行中")
            return
        }

        _state.value = State.RUNNING
        stopped = false
        paused = false
        lastInputSucceeded = false
        ocrInitialized = false
        activeSnapshot?.release()
        activeSnapshot = null
        captureCount = 0
        matchCount = 0
        matchTotalMs = 0L
        ocrCallCount = 0
        ocrTotalMs = 0L
        _lastTelemetry = null
        budgetCounts.clear()
        markProgress()
        lastFrameStash?.recycle()
        lastFrameStash = null
        addLog("INFO", "=== 脚本开始 ===")
        addLog("INFO", "共 ${script.steps.size} 步")

        try {
            // 截屏 capture() 内部有 Thread.sleep 且识别须单线程收敛，走 recognitionDispatcher 避免卡主线程（P0-1）
            withContext(recognitionDispatcher) {
                executeSteps(script.steps)
            }
            addLog("INFO", "=== 脚本完成 ===")
            _state.value = State.FINISHED
        } catch (e: ScriptStoppedException) {
            addLog("INFO", "=== 脚本已停止 ===")
            _state.value = State.STOPPED
        } catch (e: Exception) {
            lastFrameStash?.let { stash ->
                val path = FailureScreenshot.save(context, stash, "fatal")
                addLog("ERROR", "失败截图: ${path ?: "（保存失败）"}")
            }
            if (script.errorHandler != null) {
                script.errorHandler!!.invoke(e)
                addLog("ERROR", "脚本失败（onError 已处理）: ${e.message}")
            } else {
                addLog("ERROR", "脚本异常: ${e.message}")
            }
            _state.value = State.ERROR
        } finally {
            val cacheStatsSnapshot = finder.cacheStats()
            val summary = RunTelemetry(
                captures = captureCount,
                matchCount = matchCount,
                matchTotalMs = matchTotalMs,
                ocrCalls = ocrCallCount,
                ocrTotalMs = ocrTotalMs,
                templateCacheStats = cacheStatsSnapshot
            )
            _lastTelemetry = summary
            val hitRatePct = ((cacheStatsSnapshot?.hitRate ?: 0.0) * 100.0).toInt()
            addLog(
                "INFO",
                "[PERF] 截图=${summary.captures}次 找图=${summary.matchCount}次/${summary.matchTotalMs}ms " +
                    "OCR=${summary.ocrCalls}次/${summary.ocrTotalMs}ms " +
                    "模板缓存=${cacheStatsSnapshot?.hits ?: 0}/${(cacheStatsSnapshot?.hits ?: 0) + (cacheStatsSnapshot?.misses ?: 0)}($hitRatePct%)"
            )
            lastFrameStash?.recycle()
            lastFrameStash = null
            detectedPageInTick = null
            activeSnapshot?.release()
            activeSnapshot = null
            ocrInitialized = false
            finder.clearCache()
            templateCache.values.forEach { if (!it.isRecycled) it.recycle() }
            templateCache.clear()
        }
    }

    private suspend fun executeSteps(steps: List<Step>) {
        for ((index, step) in steps.withIndex()) {
            checkStopped()
            waitIfPaused()
            addLog("DEBUG", "[${index + 1}/${steps.size}] ${stepName(step)}")
            executeStep(step)
        }
    }

    private suspend fun executeStep(step: Step) {
        when (step) {
            is WaitStep -> {
                delay(step.ms)
            }
            is TapStep -> {
                val canvas = currentCanvasSize()
                val mx = CoordinateMapper.mapX(step.x, canvas.first)
                val my = CoordinateMapper.mapY(step.y, canvas.second)
                input.tap(mx, my)
                markProgress()
                addLog("OK", "点击 (${step.x}, ${step.y})" + if (mx != step.x || my != step.y) " → 映射 (${mx}, ${my})" else "")
            }
            is FindImageStep -> {
                val matched = withImageFrame { bitmap, grayFrame ->
                    val template = loadTemplate(step.action.templateName)
                    if (template == null) {
                        addLog("WARN", "模板图片未找到: ${step.action.templateName}")
                        null
                    } else {
                        val spec = RecognitionSpec(
                            templateName = step.action.templateName,
                            threshold = step.action.threshold,
                            roi = step.action.roi
                        )
                        matchImageWithMetrics(bitmap, grayFrame, template, spec).firstOrNull().also { hit ->
                            if (debugAnnotationEnabled) {
                                saveDebugBoxSnapshot(
                                    bitmap = bitmap,
                                    tag = "img_${step.action.templateName}",
                                    roi = step.action.roi,
                                    hitRect = hit?.rect,
                                    centerX = hit?.center?.x?.toInt(),
                                    centerY = hit?.center?.y?.toInt(),
                                    score = hit?.score
                                )
                            }
                        }
                    }
                }
                if (matched != null) {
                    markProgress()
                    val point = matched.center
                    val willClick = step.action.autoClick
                    addLog(
                        "OK",
                        "找到图片 '${step.action.templateName}' @ (${point.x.toInt()}, ${point.y.toInt()}) score=${"%.2f".format(matched.score)}" +
                            if (willClick) " → 点击" else " → 不点击"
                    )
                    if (willClick) input.tap(point.x.toFloat(), point.y.toFloat())
                } else {
                    addLog("WARN", "未找到图片: ${step.action.templateName}")
                }
            }
            is FindColorStep -> {
                val firstPoint = withImageFrame { bitmap, _ ->
                    finder.findColor(bitmap, step.action.color, step.action.tolerance, step.action.roi).firstOrNull()
                }
                if (firstPoint != null) {
                    markProgress()
                    val willClick = step.action.autoClick
                    addLog(
                        "OK",
                        "找到颜色 @ (${firstPoint.x.toInt()}, ${firstPoint.y.toInt()})" +
                            if (willClick) " → 点击" else " → 不点击"
                    )
                    if (willClick) input.tap(firstPoint.x.toFloat(), firstPoint.y.toFloat())
                } else {
                    addLog("WARN", "未找到颜色")
                }
            }
            is LoopStep -> {
                for (i in 1..step.times) {
                    addLog("INFO", "循环 ${i}/${step.times}")
                    executeSteps(step.inner.steps)
                }
            }
            is IfExistsStep -> {
                val match = withImageFrame { bitmap, grayFrame ->
                    val template = loadTemplate(step.templateName)
                    if (template == null) {
                        addLog("WARN", "模板未找到: ${step.templateName}")
                        null
                    } else {
                        val spec = RecognitionSpec(
                            templateName = step.templateName,
                            threshold = step.threshold,
                            roi = step.roi
                        )
                        matchImageWithMetrics(bitmap, grayFrame, template, spec).firstOrNull()
                    }
                }
                if (match != null) {
                    markProgress()
                    addLog("OK", "条件满足 (找到 ${step.templateName})，执行内部步骤")
                    executeSteps(step.inner.steps)
                } else {
                    addLog("INFO", "条件不满足，跳过")
                }
            }
            is IfNotExistsStep -> {
                val template = loadTemplate(step.templateName)
                if (template == null) {
                    addLog("WARN", "模板未找到，跳过 ifNotExists: ${step.templateName}")
                } else {
                    val match = withImageFrame { bitmap, grayFrame ->
                        val spec = RecognitionSpec(
                            templateName = step.templateName,
                            threshold = step.threshold,
                            roi = step.roi
                        )
                        matchImageWithMetrics(bitmap, grayFrame, template, spec).firstOrNull()
                    }
                    if (match == null) {
                        markProgress()
                        addLog("OK", "条件满足 (不存在 ${step.templateName})，执行内部步骤")
                        executeSteps(step.inner.steps)
                    } else {
                        addLog("INFO", "条件不满足 (仍存在 ${step.templateName} score=${"%.2f".format(match.score)})，跳过")
                    }
                }
            }
            is IfPageStep -> {
                val page = detectedPageInTick ?: withImageFrame { bitmap, grayFrame ->
                    pageDetector.detect(bitmap, grayFrame).also {
                        addLog("DEBUG", "页面识别: $it（目标 ${step.page}）")
                    }
                }
                if (page == step.page) {
                    executeSteps(step.inner.steps)
                }
            }
            is UntilPageStep -> {
                waitFor(step.timeoutMs, step.intervalMs) { elapsed ->
                    val bitmap = captureFrame()
                    lastFrameStash?.recycle()
                    lastFrameStash = bitmap.copy(Bitmap.Config.ARGB_8888, true)
                    val page = try {
                        pageDetector.detect(bitmap)
                    } finally {
                        bitmap.recycle()
                    }
                    addLog("DEBUG", "页面识别: $page（目标 ${step.target}）")
                    if (page == step.target) {
                        markProgress()
                        addLog("OK", "已到达页面 ${step.target} @ ${elapsed}ms")
                        lastFrameStash?.recycle()
                        lastFrameStash = null
                        true
                    } else {
                        detectedPageInTick = page
                        try {
                            executeSteps(step.inner.steps)
                        } finally {
                            detectedPageInTick = null
                        }
                        false
                    }
                } ?: if (step.required) {
                    val stashPath = lastFrameStash?.let { FailureScreenshot.save(context, it, "page_${step.target}") }
                    lastFrameStash?.recycle()
                    lastFrameStash = null
                    throw StepFailedException("等待页面超时: ${step.target}（失败截图: ${stashPath ?: "无"}）")
                } else {
                    addLog("WARN", "等待页面超时: ${step.target}")
                }
            }
            is LogStep -> {
                addLog("INFO", step.message)
            }
            // === B3 真输入：ACTION_SET_TEXT → 剪贴板粘贴 → 失败留证并跳过发送 ===
            is InputTextStep -> {
                val ok = input.inputText(step.text)
                lastInputSucceeded = ok
                if (ok) {
                    markProgress()
                    addLog("OK", "输入文字成功: \"${step.text}\"")
                } else {
                    val failPath = try {
                        val bmp = captureFrame()
                        try {
                            FailureScreenshot.save(context, bmp, "input_failed")
                        } finally {
                            bmp.recycle()
                        }
                    } catch (_: Exception) {
                        null
                    }
                    addLog("WARN", "输入文字失败（留证: ${failPath ?: "无"}），将跳过发送: \"${step.text}\"")
                }
            }
            is SwipeStep -> {
                val canvas = currentCanvasSize()
                val mx1 = CoordinateMapper.mapX(step.x1, canvas.first)
                val my1 = CoordinateMapper.mapY(step.y1, canvas.second)
                val mx2 = CoordinateMapper.mapX(step.x2, canvas.first)
                val my2 = CoordinateMapper.mapY(step.y2, canvas.second)
                input.swipe(mx1, my1, mx2, my2, step.durationMs)
                markProgress()
                addLog("OK", "滑动 (${step.x1.toInt()}, ${step.y1.toInt()}) -> (${step.x2.toInt()}, ${step.y2.toInt()}) ${step.durationMs}ms")
            }
            is LongPressStep -> {
                val canvas = currentCanvasSize()
                val mx = CoordinateMapper.mapX(step.x, canvas.first)
                val my = CoordinateMapper.mapY(step.y, canvas.second)
                input.longPress(mx, my, step.durationMs)
                markProgress()
                addLog("OK", "长按 (${step.x.toInt()}, ${step.y.toInt()}) ${step.durationMs}ms")
            }
            is WaitForImageStep -> {
                waitFor(step.timeoutMs, step.intervalMs) { elapsed ->
                    val bitmap = captureFrame()
                    // 暂存本轮帧副本供终局失败留证（覆盖上一轮并回收）
                    lastFrameStash?.recycle()
                    lastFrameStash = bitmap.copy(Bitmap.Config.ARGB_8888, true)
                    try {
                        val template = loadTemplate(step.templateName)
                        if (template == null) {
                            addLog("WARN", "模板未找到: ${step.templateName}")
                            return@waitFor false
                        }
                        val match = matchImageWithMetrics(
                            bitmap = bitmap,
                            grayFrame = null,
                            template = template,
                            spec = RecognitionSpec(step.templateName, step.threshold, step.roi)
                        ).firstOrNull()
                        if (match != null) {
                            markProgress()
                            addLog("OK", "等待图片 '${step.templateName}' 成功 @ ${elapsed}ms @ (${match.center.x.toInt()}, ${match.center.y.toInt()}) score=${"%.2f".format(match.score)}")
                            lastFrameStash?.recycle()
                            lastFrameStash = null
                            true
                        } else {
                            false
                        }
                    } finally {
                        bitmap.recycle()
                    }
                } ?: if (step.required) {
                    val stashPath = lastFrameStash?.let { FailureScreenshot.save(context, it, "wait_${step.templateName}") }
                    lastFrameStash?.recycle()
                    lastFrameStash = null
                    throw StepFailedException("等待图片超时: ${step.templateName}（失败截图: ${stashPath ?: "无"}）")
                } else {
                    addLog("WARN", "等待图片超时: ${step.templateName}")
                }
            }
            is WaitForColorStep -> {
                waitFor(step.timeoutMs, step.intervalMs) { elapsed ->
                    val bitmap = captureFrame()
                    try {
                        val points = finder.findColor(bitmap, step.color, step.tolerance, step.roi)
                        if (points.isNotEmpty()) {
                            markProgress()
                            addLog("OK", "等待颜色 0x${step.color.toString(16)} 成功 @ ${elapsed}ms @ (${points.first().x.toInt()}, ${points.first().y.toInt()})")
                            true
                        } else {
                            false
                        }
                    } finally {
                        bitmap.recycle()
                    }
                } ?: if (step.required) {
                    throw StepFailedException("等待颜色超时: 0x${step.color.toString(16)}")
                } else {
                    addLog("WARN", "等待颜色超时: 0x${step.color.toString(16)}")
                }
            }
            is LaunchAppStep -> {
                val intent = context.packageManager.getLaunchIntentForPackage(step.packageName)
                if (intent == null) {
                    throw StepFailedException("设备上未安装应用: ${step.packageName}")
                }
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                markProgress()
                addLog("OK", "启动应用: ${step.packageName}")
            }
            // === B3 新增：断言 + 重试 ===
            is ExpectImageStep -> {
                val match = withImageFrame { bitmap, grayFrame ->
                    val template = loadTemplate(step.action.templateName)
                        ?: throw StepFailedException("模板图片不存在: ${step.action.templateName}")
                    val spec = RecognitionSpec(step.action.templateName, step.action.threshold, step.action.roi)
                    val found = matchImageWithMetrics(bitmap, grayFrame, template, spec).firstOrNull()
                    if (found == null) {
                        val roiPx = step.action.roi?.toPixels(bitmap.width, bitmap.height)
                        val failPath = DebugAnnotator.saveAnnotated(
                            context = context,
                            source = bitmap,
                            tag = "expect_${step.action.templateName}",
                            boxes = listOf(DebugAnnotationBox(label = step.action.templateName, roiRect = roiPx, hit = false)),
                            isFailure = true
                        ) ?: FailureScreenshot.save(context, bitmap, "expect_${step.action.templateName}")
                        throw StepFailedException("未找到图片: ${step.action.templateName}（失败截图: ${failPath ?: "无"}）")
                    }
                    found
                }
                markProgress()
                val point = match.center
                val willClick = step.action.autoClick
                addLog(
                    "OK",
                    "确认图片 '${step.action.templateName}' @ (${point.x.toInt()}, ${point.y.toInt()}) score=${"%.2f".format(match.score)}" +
                        if (willClick) " → 点击" else ""
                )
                if (willClick) input.tap(point.x.toFloat(), point.y.toFloat())
            }
            is ExpectColorStep -> {
                val first = withImageFrame { bitmap, _ ->
                    val points = finder.findColor(bitmap, step.action.color, step.action.tolerance, step.action.roi)
                    if (points.isEmpty()) {
                        val path = FailureScreenshot.save(context, bitmap, "expect_color")
                        throw StepFailedException("未找到颜色 0x${step.action.color.toString(16)}（失败截图: ${path ?: "无"}）")
                    }
                    points.first()
                }
                markProgress()
                val willClick = step.action.autoClick
                addLog(
                    "OK",
                    "确认颜色 @ (${first.x.toInt()}, ${first.y.toInt()})" +
                        if (willClick) " → 点击" else ""
                )
                if (willClick) input.tap(first.x.toFloat(), first.y.toFloat())
            }
            is RetryStep -> {
                var lastError: Exception? = null
                for (attempt in 1..step.times) {
                    checkStopped()
                    waitIfPaused()
                    addLog("INFO", "重试块 第 ${attempt}/${step.times} 次")
                    try {
                        executeSteps(step.inner.steps)
                        lastError = null
                        break
                    } catch (e: ScriptStoppedException) {
                        throw e
                    } catch (e: Exception) {
                        lastError = e
                        addLog("WARN", "第 ${attempt} 次失败: ${e.message}")
                        if (attempt < step.times) delay(step.intervalMs)
                    }
                }
                lastError?.let { throw it }
            }
            is CountLoopStep -> {
                if (step.targetCount <= 0) return
                for (round in 1..step.targetCount) {
                    checkStopped()
                    waitIfPaused()
                    addLog("INFO", "计数循环 第 ${round}/${step.targetCount} 场开始")
                    executeSteps(step.beforeRound.steps)
                    val matched = waitFor(step.perRoundTimeoutMs, step.pollIntervalMs) { elapsed ->
                        val bitmap = captureFrame()
                        lastFrameStash?.recycle()
                        lastFrameStash = bitmap.copy(Bitmap.Config.ARGB_8888, true)
                        var matchedName = step.successTemplate
                        val match = try {
                            val template = loadTemplate(step.successTemplate)
                            val primary = if (template == null) {
                                addLog("WARN", "结算模板未找到: ${step.successTemplate}")
                                null
                            } else {
                                matchImageWithMetrics(
                                    bitmap = bitmap,
                                    grayFrame = null,
                                    template = template,
                                    spec = RecognitionSpec(step.successTemplate, step.successThreshold, step.successRoi)
                                ).firstOrNull()
                            }
                            primary ?: step.successAltTemplate?.let { altName ->
                                val altTemplate = loadTemplate(altName)
                                if (altTemplate == null) {
                                    addLog("WARN", "备选结算模板未找到: $altName")
                                    null
                                } else {
                                    matchImageWithMetrics(
                                        bitmap = bitmap,
                                        grayFrame = null,
                                        template = altTemplate,
                                        spec = RecognitionSpec(altName, step.successAltThreshold, null)
                                    ).firstOrNull()?.also { matchedName = altName }
                                }
                            }
                        } finally {
                            bitmap.recycle()
                        }
                        if (match != null) {
                            markProgress()
                            addLog(
                                "OK",
                                "结算计次 ${round}/${step.targetCount}: '$matchedName' @ ${elapsed}ms score=${"%.2f".format(match.score)}"
                            )
                            lastFrameStash?.recycle()
                            lastFrameStash = null
                            true
                        } else {
                            executeSteps(step.onPoll.steps)
                            false
                        }
                    }
                    if (matched == null) {
                        val stashPath = lastFrameStash?.let {
                            FailureScreenshot.save(context, it, "count_${step.successTemplate}_r$round")
                        }
                        lastFrameStash?.recycle()
                        lastFrameStash = null
                        throw StepFailedException(
                            "计数循环超时(${round}/${step.targetCount}): ${step.successTemplate}（失败截图: ${stashPath ?: "无"}）"
                        )
                    }
                    executeSteps(step.onRoundSuccess.steps)
                    if (round < step.targetCount && step.postRoundCooldownMs > 0) {
                        delay(step.postRoundCooldownMs)
                    }
                }
            }
            is BudgetedStep -> {
                val used = budgetCounts[step.key] ?: 0
                if (used < step.maxTimes) {
                    budgetCounts[step.key] = used + 1
                    addLog("INFO", "执行预算动作 ${step.key} (${used + 1}/${step.maxTimes})")
                    executeSteps(step.inner.steps)
                } else {
                    addLog("INFO", "已达次数上限 ${step.key} (${used}/${step.maxTimes})，跳过")
                }
            }
            is IfLastInputOkStep -> {
                if (lastInputSucceeded) {
                    executeSteps(step.inner.steps)
                } else {
                    addLog("WARN", "上一步输入未成功，跳过内部发送步骤")
                }
            }
            // === B5：OCR 文字步骤（中心点已是设备像素，严禁走 CoordinateMapper） ===
            is FindTextClickStep -> {
                withOcrFrame(step.action.roi) { bitmap, regions ->
                    val match = selectOcrMatch(regions, step.action.query, step.action.exact, step.action.minScore)
                    if (match != null) {
                        markProgress()
                        val willClick = step.action.autoClick
                        addLog(
                            "OK",
                            "找到文字 '${step.action.query}' → '${match.text}' @ (${match.centerX}, ${match.centerY}) score=${"%.2f".format(match.score)}" +
                                if (willClick) " → 点击" else " → 不点击"
                        )
                        if (willClick) {
                            input.tap(match.centerX.toFloat(), match.centerY.toFloat())
                        }
                    } else {
                        val failPath = FailureScreenshot.save(context, bitmap, "find_text_${step.action.query}")
                        addLog("WARN", "未找到文字: ${step.action.query}（失败截图: ${failPath ?: "无"}）")
                    }
                }
            }
            is WaitForTextStep -> {
                ensureOcrInitialized()
                waitFor(step.timeoutMs, step.intervalMs) { elapsed ->
                    val bitmap = captureFrame()
                    lastFrameStash?.recycle()
                    lastFrameStash = bitmap.copy(Bitmap.Config.ARGB_8888, true)
                    try {
                        val regions = recognizeRegionsWithMetrics(bitmap, step.roi)
                        val match = selectOcrMatch(regions, step.query, step.exact, step.minScore)
                        if (match != null) {
                            markProgress()
                            addLog(
                                "OK",
                                "等待文字 '${step.query}' 成功 @ ${elapsed}ms @ (${match.centerX}, ${match.centerY}) score=${"%.2f".format(match.score)}"
                            )
                            lastFrameStash?.recycle()
                            lastFrameStash = null
                            true
                        } else {
                            false
                        }
                    } finally {
                        bitmap.recycle()
                    }
                } ?: if (step.required) {
                    val stashPath = lastFrameStash?.let { FailureScreenshot.save(context, it, "wait_text_${step.query}") }
                    lastFrameStash?.recycle()
                    lastFrameStash = null
                    throw StepFailedException("等待文字超时: ${step.query}（失败截图: ${stashPath ?: "无"}）")
                } else {
                    lastFrameStash?.recycle()
                    lastFrameStash = null
                    addLog("WARN", "等待文字超时: ${step.query}")
                }
            }
            is IfTextExistsStep -> {
                var match: OcrTextRegion? = null
                withOcrFrame(step.roi) { _, regions ->
                    match = selectOcrMatch(regions, step.query, step.exact, step.minScore)
                }
                val hit = match
                if (hit != null) {
                    markProgress()
                    addLog(
                        "OK",
                        "条件满足 (找到文字 '${step.query}' → '${hit.text}' @ (${hit.centerX}, ${hit.centerY}) score=${"%.2f".format(hit.score)})，执行内部步骤"
                    )
                    executeSteps(step.inner.steps)
                } else {
                    addLog("INFO", "条件不满足 (未找到文字 '${step.query}')，跳过")
                }
            }
            is IfTextMatchGateStep -> {
                var fullText = ""
                withOcrFrame(step.roi) { _, regions ->
                    fullText = regions
                        .filter { it.score >= step.minScore }
                        .joinToString("\n") { it.text }
                }
                val blocked = step.excludeKeywords.firstOrNull { fullText.contains(it) }
                val matched = if (blocked == null) {
                    step.includeKeywords.firstOrNull { fullText.contains(it) }
                } else null
                if (blocked != null) {
                    addLog("WARN", "安全文案门控阻断: 命中危险词 '$blocked'，跳过")
                } else if (matched != null) {
                    markProgress()
                    addLog("OK", "安全文案门控满足: 命中 '$matched'，执行内部步骤（单次）")
                    executeSteps(step.inner.steps)
                } else {
                    addLog("INFO", "安全文案门控未命中，跳过")
                }
            }
            is RepeatUntilTextStep -> {
                ensureOcrInitialized()
                var matched = false
                for (attempt in 0..step.maxAttempts) {
                    checkStopped()
                    waitIfPaused()
                    val bitmap = captureFrame()
                    lastFrameStash?.recycle()
                    lastFrameStash = bitmap.copy(Bitmap.Config.ARGB_8888, true)
                    val hit = try {
                        val regions = recognizeRegionsWithMetrics(bitmap, step.roi)
                        selectOcrMatch(regions, step.query, step.exact, step.minScore)
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                    if (hit != null) {
                        markProgress()
                        addLog(
                            "OK",
                            "重复等待达成（第 ${attempt} 次检查找到文字 '${step.query}' → '${hit.text}' @ (${hit.centerX}, ${hit.centerY}) score=${"%.2f".format(hit.score)}）"
                        )
                        lastFrameStash?.recycle()
                        lastFrameStash = null
                        matched = true
                        break
                    }
                    if (attempt < step.maxAttempts) {
                        addLog("INFO", "未见文字 '${step.query}'（第 ${attempt + 1}/${step.maxAttempts} 次执行动作）")
                        executeSteps(step.action.steps)
                        if (step.intervalMs > 0L) delay(step.intervalMs)
                    }
                }
                if (!matched) {
                    val stashPath = if (step.required) {
                        lastFrameStash?.let { FailureScreenshot.save(context, it, "repeat_until_${step.query}") }
                    } else null
                    lastFrameStash?.recycle()
                    lastFrameStash = null
                    if (step.required) {
                        throw StepFailedException("重复等待文字未出现: ${step.query}（失败截图: ${stashPath ?: "无"}）")
                    } else {
                        addLog("WARN", "连续执行 ${step.maxAttempts} 次后仍未见文字: ${step.query}")
                    }
                }
            }
            is OcrSnapshotStep -> runInFrameSnapshot(step.roi, initOcr = true) {
                executeSteps(step.inner.steps)
            }
            is FrameSnapshotStep -> runInFrameSnapshot(step.roi, initOcr = false) {
                executeSteps(step.inner.steps)
            }
            is FindTargetStep -> {
                val eval = withImageFrame { bitmap, grayFrame ->
                    evaluateTargetOnFrame(
                        bitmap = bitmap,
                        grayFrame = grayFrame,
                        targetId = step.action.targetId,
                        thresholdOverride = step.action.thresholdOverride,
                        roiOverride = step.action.roiOverride
                    )?.also { result ->
                        if (debugAnnotationEnabled && result.debugBox != null) {
                            DebugAnnotator.saveAnnotated(
                                context = context,
                                source = bitmap,
                                tag = "target_${step.action.targetId}",
                                boxes = listOf(result.debugBox),
                                isFailure = !result.hit
                            )
                        }
                    }
                } ?: return
                if (eval.hit) {
                    markProgress()
                    val willClick = step.action.autoClick
                    addLog(
                        "OK",
                        "命中目标 '${step.action.targetId}' (${eval.detail}) @ (${eval.pointX}, ${eval.pointY})" +
                            (eval.score?.let { " score=${"%.2f".format(it)}" } ?: "") +
                            if (willClick) " → 点击" else ""
                    )
                    if (willClick) input.tap(eval.pointX.toFloat(), eval.pointY.toFloat())
                } else {
                    addLog("WARN", "未命中目标: ${step.action.targetId} (${eval.detail})")
                }
            }
            is WaitTargetStep -> {
                var lastEval: TargetEvaluation? = null
                val elapsed = waitFor(step.timeoutMs, step.intervalMs) { elapsedMs ->
                    val bitmap = captureFrame()
                    lastFrameStash?.recycle()
                    lastFrameStash = bitmap.copy(Bitmap.Config.ARGB_8888, true)
                    val gray = finder.openGrayFrame(bitmap)
                    try {
                        val eval = evaluateTargetOnFrame(
                            bitmap = bitmap,
                            grayFrame = gray,
                            targetId = step.targetId,
                            thresholdOverride = step.thresholdOverride,
                            roiOverride = step.roiOverride
                        )
                        lastEval = eval
                        if (eval != null && eval.hit) {
                            if (debugAnnotationEnabled && eval.debugBox != null) {
                                DebugAnnotator.saveAnnotated(
                                    context = context,
                                    source = bitmap,
                                    tag = "wait_target_${step.targetId}",
                                    boxes = listOf(eval.debugBox),
                                    isFailure = false
                                )
                            }
                            markProgress()
                            addLog(
                                "OK",
                                "等待目标 '${step.targetId}' 成功 @ ${elapsedMs}ms @ (${eval.pointX}, ${eval.pointY})" +
                                    (eval.score?.let { " score=${"%.2f".format(it)}" } ?: "") +
                                    if (step.clickOnHit) " → 点击" else ""
                            )
                            if (step.clickOnHit) input.tap(eval.pointX.toFloat(), eval.pointY.toFloat())
                            lastFrameStash?.recycle()
                            lastFrameStash = null
                            true
                        } else {
                            false
                        }
                    } finally {
                        gray?.release()
                        bitmap.recycle()
                    }
                }
                if (elapsed == null) {
                    val failPath = lastFrameStash?.let { stash ->
                        val box = lastEval?.debugBox
                        if (box != null) {
                            DebugAnnotator.saveAnnotated(context, stash, "wait_target_${step.targetId}", listOf(box), isFailure = true)
                        } else {
                            FailureScreenshot.save(context, stash, "wait_target_${step.targetId}")
                        }
                    }
                    lastFrameStash?.recycle()
                    lastFrameStash = null
                    if (step.required) {
                        throw StepFailedException("等待目标超时: ${step.targetId}（失败截图: ${failPath ?: "无"}）")
                    } else {
                        addLog("WARN", "等待目标超时: ${step.targetId}")
                    }
                }
            }
            is IfTargetStep -> {
                val eval = withImageFrame { bitmap, grayFrame ->
                    evaluateTargetOnFrame(
                        bitmap = bitmap,
                        grayFrame = grayFrame,
                        targetId = step.targetId,
                        thresholdOverride = step.thresholdOverride,
                        roiOverride = step.roiOverride
                    )?.also { result ->
                        if (debugAnnotationEnabled && result.debugBox != null) {
                            DebugAnnotator.saveAnnotated(
                                context = context,
                                source = bitmap,
                                tag = "if_target_${step.targetId}",
                                boxes = listOf(result.debugBox),
                                isFailure = !result.hit
                            )
                        }
                    }
                }
                if (eval != null && eval.hit) {
                    markProgress()
                    addLog("OK", "目标条件满足 '${step.targetId}' @ (${eval.pointX}, ${eval.pointY})，执行内部步骤")
                    executeSteps(step.inner.steps)
                } else {
                    addLog("INFO", "目标条件不满足 (${step.targetId})，跳过")
                }
            }
            is FindAllImagesStep -> {
                val action = step.action
                val matches = withImageFrame { bitmap, grayFrame ->
                    val template = loadTemplate(action.templateName)
                    if (template == null) {
                        addLog("WARN", "多目标模板未找到: ${action.templateName}")
                        emptyList()
                    } else {
                        val spec = RecognitionSpec(
                            templateName = action.templateName,
                            threshold = action.threshold,
                            roi = action.roi,
                            method = action.method,
                            useMask = action.useMask,
                            maxMatches = action.maxMatches,
                            iouThreshold = action.iouThreshold
                        )
                        matchImageWithMetrics(bitmap, grayFrame, template, spec).also { hits ->
                            if (debugAnnotationEnabled) {
                                val roiPx = action.roi?.toPixels(bitmap.width, bitmap.height)
                                val boxes = if (hits.isEmpty()) {
                                    listOf(DebugAnnotationBox(label = action.templateName, roiRect = roiPx, hit = false))
                                } else {
                                    hits.mapIndexed { idx, m ->
                                        DebugAnnotationBox(
                                            label = "${action.templateName}#${idx + 1}",
                                            roiRect = if (idx == 0) roiPx else null,
                                            hitRect = m.rect,
                                            centerX = m.center.x.toInt(),
                                            centerY = m.center.y.toInt(),
                                            score = m.score,
                                            hit = true
                                        )
                                    }
                                }
                                DebugAnnotator.saveAnnotated(
                                    context = context,
                                    source = bitmap,
                                    tag = "multi_${action.templateName}",
                                    boxes = boxes,
                                    isFailure = hits.isEmpty()
                                )
                            }
                        }
                    }
                }
                if (matches.isNotEmpty()) {
                    markProgress()
                    addLog(
                        "OK",
                        "多目标匹配 '${action.templateName}' 命中 ${matches.size} 处（最高分=${"%.2f".format(matches.first().score)}）"
                    )
                    if (action.clickFirstOnly) {
                        val p = matches.first().center
                        input.tap(p.x.toFloat(), p.y.toFloat())
                    } else if (action.clickAll) {
                        for ((idx, m) in matches.withIndex()) {
                            checkStopped()
                            waitIfPaused()
                            input.tap(m.center.x.toFloat(), m.center.y.toFloat())
                            if (idx + 1 < matches.size && action.clickDelayMs > 0) {
                                delay(action.clickDelayMs)
                            }
                        }
                    }
                } else {
                    addLog("INFO", "多目标匹配 '${action.templateName}' 未命中")
                }
            }
            is IfNumberAtMostStep -> {
                val numberMatch = withOcrFrame(step.roi) { _, regions ->
                    extractOcrNumbers(regions, keyword = step.keyword, minScore = step.minScore).firstOrNull()
                }
                if (numberMatch != null && numberMatch.value <= step.maxInclusive) {
                    markProgress()
                    addLog(
                        "OK",
                        "OCR 数字门控满足: ${numberMatch.value} <= ${step.maxInclusive}" +
                            (step.keyword?.let { " (关键词='$it')" } ?: "")
                    )
                    executeSteps(step.inner.steps)
                } else {
                    addLog(
                        "INFO",
                        "OCR 数字门控跳过: 读数=${numberMatch?.value ?: "无"} 阈值<=${step.maxInclusive}"
                    )
                }
            }
            is IfFractionBelowStep -> {
                val fraction = withOcrFrame(step.roi) { _, regions ->
                    extractOcrFractions(regions, minScore = step.minScore, keyword = step.keyword).firstOrNull()
                }
                if (fraction != null && fraction.current < fraction.max) {
                    markProgress()
                    addLog("OK", "OCR 比值门控满足: ${fraction.current}/${fraction.max}，执行内部步骤")
                    executeSteps(step.inner.steps)
                } else {
                    val desc = fraction?.let { "${it.current}/${it.max}" } ?: "无"
                    addLog("INFO", "OCR 比值门控跳过: 比值=$desc")
                }
            }
            is IfAnyColorMissingStep -> {
                val missingCount = withImageFrame { bitmap, _ ->
                    step.checks.count { c ->
                        finder.findColor(bitmap, c.color, c.tolerance, c.roi).isEmpty()
                    }
                }
                if (missingCount > 0) {
                    markProgress()
                    addLog("OK", "颜色组合检查: 有 $missingCount/${step.checks.size} 项缺失，执行内部步骤")
                    executeSteps(step.inner.steps)
                } else {
                    addLog("INFO", "颜色组合检查: ${step.checks.size}/${step.checks.size} 项全部命中，跳过")
                }
            }
            is WaitForImagePollStep -> {
                val deadline = System.currentTimeMillis() + step.timeoutMs
                var satisfied = false
                while (System.currentTimeMillis() <= deadline) {
                    checkStopped()
                    val found = withImageFrame { bitmap, grayFrame ->
                        val tpl = loadTemplate(step.templateName) ?: return@withImageFrame false
                        val spec = RecognitionSpec(
                            templateName = step.templateName,
                            threshold = step.threshold,
                            roi = step.roi
                        )
                        matchImageWithMetrics(bitmap, grayFrame, tpl, spec).isNotEmpty()
                    }
                    if (if (step.negate) !found else found) {
                        satisfied = true
                        markProgress()
                        addLog(
                            "OK",
                            "轮询达成: ${if (step.negate) "已消失" else "已出现"} ${step.templateName}"
                        )
                        break
                    }
                    executeSteps(step.onPoll.steps)
                    val remaining = deadline - System.currentTimeMillis()
                    if (remaining <= 0) break
                    var sleepLeft = minOf(step.intervalMs, remaining)
                    while (sleepLeft > 0) {
                        waitIfPaused()
                        val chunk = minOf(250L, sleepLeft)
                        delay(chunk)
                        sleepLeft -= chunk
                    }
                }
                if (!satisfied) {
                    val msg = "轮询超时 (${step.timeoutMs}ms): ${step.templateName}"
                    if (step.required) {
                        throw StepFailedException(msg)
                    } else {
                        addLog("WARN", msg)
                    }
                }
            }
            is IfColorExistsStep -> {
                val points = withImageFrame { bitmap, _ ->
                    finder.findColor(bitmap, step.color, step.tolerance, step.roi)
                }
                val matched = if (step.negate) points.isEmpty() else points.isNotEmpty()
                if (matched) {
                    markProgress()
                    if (step.negate) {
                        addLog("OK", "颜色条件满足 (不存在 0x${step.color.toString(16)})，执行内部步骤")
                    } else {
                        addLog("OK", "颜色条件满足 0x${step.color.toString(16)} (${points.size}点)，执行内部步骤")
                    }
                    executeSteps(step.inner.steps)
                } else {
                    if (step.negate) {
                        addLog("INFO", "颜色条件不满足 (仍存在 0x${step.color.toString(16)} ${points.size}点)，跳过")
                    } else {
                        addLog("INFO", "颜色条件不满足 0x${step.color.toString(16)}，跳过")
                    }
                }
            }
            is SaveTemplateCropStep -> {
                val savedPath = withImageFrame { bitmap, _ ->
                    saveLearnedTemplateCrop(step.key, bitmap, step.roi)
                }
                if (savedPath != null) {
                    markProgress()
                    addLog("OK", "已保存记忆模板 '${step.key}' → $savedPath")
                } else {
                    addLog("WARN", "保存记忆模板失败: ${step.key}（ROI 无效或超出画幅）")
                }
            }
            is ClickSavedTemplateStep -> {
                val loaded = loadLearnedTemplate(step.key)
                if (loaded == null) {
                    addLog("INFO", "记忆模板 '${step.key}' 尚未保存，走未命中分支")
                    executeSteps(step.onMiss.steps)
                } else {
                    val (cacheKey, template) = loaded
                    val match = withImageFrame { bitmap, grayFrame ->
                        val spec = RecognitionSpec(
                            templateName = cacheKey,
                            threshold = step.threshold,
                            roi = step.roi
                        )
                        matchImageWithMetrics(bitmap, grayFrame, template, spec).firstOrNull()
                    }
                    if (match != null) {
                        val tapX = (match.center.x + step.offsetX).toFloat()
                        val tapY = (match.center.y + step.offsetY).toFloat()
                        markProgress()
                        addLog(
                            "OK",
                            "命中记忆模板 '${step.key}' @ (${match.center.x.toInt()}, ${match.center.y.toInt()}) " +
                                "score=${"%.2f".format(match.score)} → 点击 (${tapX.toInt()}, ${tapY.toInt()})"
                        )
                        input.tap(tapX, tapY)
                        executeSteps(step.onHit.steps)
                    } else {
                        addLog("INFO", "记忆模板 '${step.key}' 当前未命中，走未命中分支")
                        executeSteps(step.onMiss.steps)
                    }
                }
            }
            is WorkLoopStep -> {
                var inBattle = false
                var needsTownShout = false
                var battleRound = 0
                val timeoutEnabled = step.prepTimeoutSec > 0 || step.battleTimeoutSec > 0
                val pollBudgetSec = when {
                    step.battleTimeoutSec > 0 -> step.battleTimeoutSec
                    step.prepTimeoutSec > 0 -> step.prepTimeoutSec
                    else -> 0
                }
                var prepStartMs: Long? = null
                var battleStartMs: Long? = null
                var lastStatsPollMs = 0L
                var lastKnownBattleSec: Int? = null
                var lastLoggedBattleSec: Int? = null
                var consecutiveStatsOcrFails = 0
                var fallbackWarned = false
                var lastTownStatsCheckMs = 0L

                val battleTeamTpl = loadTemplate("muffin/btn_battle_team.png")
                // 实测旧 btn_battle_team.png 含亮色背景角，在深眠域/中眠域/秘境深色背景仅 0.16–0.25；
                // 新增紧裁旗帜内芯模板（深色背景 0.980–1.000），与旧模板 OR 兼容全亮度背景
                val battleFlagTpl = loadTemplate("muffin/icon_battle_team_flag.png")
                val likeAllTpl = loadTemplate("muffin/btn_like_all.png")
                val leaveTeamTpl = if (step.prepTimeoutSec > 0) loadTemplate("muffin/btn_likai_duiwu.png") else null
                val teamBubbleTpl = if (step.prepTimeoutSec > 0) loadTemplate("muffin/icon_team_bubble_universal.png") else null
                val statsExpandTpl = if (timeoutEnabled) {
                    loadTemplate(com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.TPL_STATS_EXPAND)
                } else null
                val statsCollapseTpl = if (timeoutEnabled) {
                    loadTemplate(com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.TPL_STATS_COLLAPSE)
                } else null

                val battleTeamRoi = com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.battleTeamRoi
                val leaveTeamTopRoi = com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.leaveTeamTopRoi
                val teamBubbleRoi = com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.teamBubbleSoloRoi
                val statsExpandRoi = com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.statsExpandRoi
                val statsCollapseRoi = com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.statsCollapseRoi
                val likeAllRoi = RelativeRect.fromBase720(470, 750, 175, 85)

                fun resetTimeoutTimers(clearPrep: Boolean = true) {
                    if (clearPrep) prepStartMs = null
                    battleStartMs = null
                    lastStatsPollMs = 0L
                    lastKnownBattleSec = null
                    lastLoggedBattleSec = null
                    consecutiveStatsOcrFails = 0
                    fallbackWarned = false
                }

                addLog(
                    "INFO",
                    "【自动打工】进入持续监听循环（准备超时=${if (step.prepTimeoutSec > 0) "${step.prepTimeoutSec}s" else "关"}，" +
                        "战斗超时=${if (step.battleTimeoutSec > 0) "${step.battleTimeoutSec}s" else "关"}）"
                )
                while (true) {
                    checkStopped()
                    waitIfPaused()
                    markProgress()
                    // 1) 轻量清弹窗 / 一键全赞 / 锁屏 / 离线结算卡 / 空房离队
                    executeSteps(step.onCleanup.steps)
                    // 2) 检测「组队邀请」弹窗并自动同意
                    executeSteps(step.onInvite.steps)
                    // 3) 单帧检测主城 / 结算（一键全赞） / 副本战斗中 / 房间准备态
                    var nowInRoom = false
                    val (nowInTown, nowInBattle, nowInSettlement) = withImageFrame { bitmap, grayFrame ->
                        val town = pageDetector.detect(bitmap, grayFrame) == LaunchPage.TOWN
                        val settlement = if (town || likeAllTpl == null) {
                            false
                        } else {
                            val spec = RecognitionSpec("muffin/btn_like_all.png", 0.85, likeAllRoi)
                            matchImageWithMetrics(bitmap, grayFrame, likeAllTpl, spec).isNotEmpty()
                        }
                        val battle = if (town || settlement) {
                            false
                        } else {
                            val flagHit = battleFlagTpl != null && matchImageWithMetrics(
                                bitmap,
                                grayFrame,
                                battleFlagTpl,
                                RecognitionSpec("muffin/icon_battle_team_flag.png", 0.80, battleTeamRoi)
                            ).isNotEmpty()
                            val legacyHit = !flagHit && battleTeamTpl != null && matchImageWithMetrics(
                                bitmap,
                                grayFrame,
                                battleTeamTpl,
                                RecognitionSpec("muffin/btn_battle_team.png", 0.78, battleTeamRoi)
                            ).isNotEmpty()
                            flagHit || legacyHit
                        }
                        if (!battle && !settlement && step.prepTimeoutSec > 0) {
                            val leaveHit = leaveTeamTpl != null && matchImageWithMetrics(
                                bitmap,
                                grayFrame,
                                leaveTeamTpl,
                                RecognitionSpec("muffin/btn_likai_duiwu.png", 0.82, leaveTeamTopRoi)
                            ).isNotEmpty()
                            val bubbleHit = !leaveHit && teamBubbleTpl != null && matchImageWithMetrics(
                                bitmap,
                                grayFrame,
                                teamBubbleTpl,
                                RecognitionSpec("muffin/icon_team_bubble_universal.png", 0.85, teamBubbleRoi)
                            ).isNotEmpty()
                            nowInRoom = leaveHit || bubbleHit
                        }
                        Triple(town, battle, settlement)
                    }
                    val nowMs = android.os.SystemClock.elapsedRealtime()
                    if (nowInBattle) {
                        if (!inBattle) {
                            inBattle = true
                            needsTownShout = true
                            battleRound++
                            resetTimeoutTimers(clearPrep = false)
                            battleStartMs = nowMs
                            addLog("INFO", "【自动打工】检测到进入战斗（第 $battleRound 场）")
                            if (step.enterShoutLines.isNotEmpty()) {
                                val line = step.enterShoutLines[(battleRound - 1) % step.enterShoutLines.size]
                                executeSteps(step.onEnterBattleShout(line).steps)
                            }
                            addLog("INFO", "【自动打工】战斗中，等待结算")
                        }
                        // 双源战斗超时：展开左侧统计面板并低频 OCR「战斗耗时 MM:SS」；连续失败 3 次自动回退系统时钟
                        if (timeoutEnabled &&
                            com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.shouldPollBattleStats(
                                pollBudgetSec = pollBudgetSec,
                                nowMs = nowMs,
                                lastPollMs = lastStatsPollMs,
                                lastKnownDurationSec = lastKnownBattleSec
                            )
                        ) {
                            lastStatsPollMs = nowMs
                            ensureOcrInitialized()
                            var collapseHit = if (statsCollapseTpl != null) {
                                withImageFrame { bitmap, grayFrame ->
                                    val hits = matchImageWithMetrics(
                                        bitmap,
                                        grayFrame,
                                        statsCollapseTpl,
                                        RecognitionSpec(
                                            com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.TPL_STATS_COLLAPSE,
                                            0.85,
                                            statsCollapseRoi
                                        )
                                    )
                                    hits.firstOrNull()?.let { Triple(it, bitmap.width, bitmap.height) }
                                }
                            } else null

                            // 若检测到被收起，点击 `>` 箭头重新展开（游戏会记住展开态，仅作防误触恢复）
                            if (collapseHit == null && statsExpandTpl != null) {
                                val expandPt = withImageFrame { bitmap, grayFrame ->
                                    matchImageWithMetrics(
                                        bitmap,
                                        grayFrame,
                                        statsExpandTpl,
                                        RecognitionSpec(
                                            com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.TPL_STATS_EXPAND,
                                            0.85,
                                            statsExpandRoi
                                        )
                                    ).firstOrNull()?.center
                                }
                                if (expandPt != null) {
                                    input.tap(expandPt.x.toFloat(), expandPt.y.toFloat())
                                    addLog("INFO", "【自动打工】战斗统计面板已收起 → 点击展开")
                                    delay(400)
                                    collapseHit = if (statsCollapseTpl != null) {
                                        withImageFrame { bitmap, grayFrame ->
                                            val hits = matchImageWithMetrics(
                                                bitmap,
                                                grayFrame,
                                                statsCollapseTpl,
                                                RecognitionSpec(
                                                    com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.TPL_STATS_COLLAPSE,
                                                    0.85,
                                                    statsCollapseRoi
                                                )
                                            )
                                            hits.firstOrNull()?.let { Triple(it, bitmap.width, bitmap.height) }
                                        }
                                    } else null
                                }
                            }

                            var parsedSec: Int? = null
                            if (collapseHit != null) {
                                val (match, srcW, srcH) = collapseHit
                                val headerRoi = com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.computeStatsHeaderRoi(
                                    collapseLeftPx = match.rect.left,
                                    collapseCenterYPx = match.center.y.toInt(),
                                    srcW = srcW,
                                    srcH = srcH
                                )
                                val frame = captureFrame()
                                val regions = try {
                                    ocr.recognizeRegions(frame, headerRoi)
                                } catch (e: Exception) {
                                    addLog("WARN", "【自动打工】战斗耗时 OCR 异常：${e.message}")
                                    emptyList()
                                } finally {
                                    if (!frame.isRecycled) frame.recycle()
                                }
                                parsedSec = com.yourstudy.fufu.demo.data.ocr.parseBattleDurationSeconds(regions)
                            }

                            if (parsedSec != null) {
                                consecutiveStatsOcrFails = 0
                                fallbackWarned = false
                                lastKnownBattleSec = parsedSec
                                val mmss = com.yourstudy.fufu.demo.data.ocr.formatDurationMmSs(parsedSec)
                                if (parsedSec > 0) {
                                    prepStartMs = null
                                    val isFirstOrNear = lastLoggedBattleSec == null ||
                                        lastLoggedBattleSec == 0 ||
                                        (step.battleTimeoutSec > 0 && step.battleTimeoutSec - parsedSec <= 15)
                                    lastLoggedBattleSec = parsedSec
                                    addLog(
                                        if (isFirstOrNear) "INFO" else "DEBUG",
                                        "【自动打工】战斗耗时 $mmss" +
                                            if (step.battleTimeoutSec > 0) "（阈值 ${step.battleTimeoutSec}s）" else ""
                                    )
                                    if (step.battleTimeoutSec > 0 && parsedSec >= step.battleTimeoutSec) {
                                        addLog("WARN", "【自动打工】战斗耗时 $mmss 已达超时阈值 ${step.battleTimeoutSec}s → 执行超时退队")
                                        executeSteps(step.onBattleTimeout.steps)
                                        inBattle = false
                                        needsTownShout = true
                                        resetTimeoutTimers(clearPrep = true)
                                    }
                                } else {
                                    // 战斗耗时 00:00（如「等待队友准备就绪」）：归入准备阶段计时，不误触发战斗超时
                                    if (prepStartMs == null) {
                                        prepStartMs = nowMs
                                        if (step.prepTimeoutSec > 0) {
                                            addLog("INFO", "【自动打工】等待开战（00:00），开始准备阶段计时（阈值 ${step.prepTimeoutSec}s）")
                                        }
                                    }
                                    val waitSec = ((nowMs - (prepStartMs ?: nowMs)) / 1000L)
                                    if (step.prepTimeoutSec > 0 && waitSec >= step.prepTimeoutSec) {
                                        addLog("WARN", "【自动打工】等待开战已达准备超时 ${waitSec}s（阈值 ${step.prepTimeoutSec}s）→ 执行超时离队")
                                        executeSteps(step.onPrepTimeout.steps)
                                        inBattle = false
                                        needsTownShout = true
                                        resetTimeoutTimers(clearPrep = true)
                                    }
                                }
                            } else {
                                consecutiveStatsOcrFails++
                                val fallbackSec = battleStartMs?.let { ((nowMs - it) / 1000L).toInt() }
                                if (consecutiveStatsOcrFails >= 3 && step.battleTimeoutSec > 0 && fallbackSec != null) {
                                    if (!fallbackWarned) {
                                        fallbackWarned = true
                                        addLog("WARN", "【自动打工】战斗耗时 OCR 连续失败 $consecutiveStatsOcrFails 次，回退系统时钟计时")
                                    }
                                    if (fallbackSec >= step.battleTimeoutSec) {
                                        addLog("WARN", "【自动打工】系统时钟兜底已达战斗超时 ${fallbackSec}s（阈值 ${step.battleTimeoutSec}s）→ 执行超时退队")
                                        executeSteps(step.onBattleTimeout.steps)
                                        inBattle = false
                                        needsTownShout = true
                                        resetTimeoutTimers(clearPrep = true)
                                    }
                                }
                            }
                        }
                    } else if (nowInSettlement) {
                        // 结算页先复位 inBattle，确保「5秒后自动准备」连打下一场时仍会重新进本喊话；保留 needsTownShout 至回城
                        inBattle = false
                        resetTimeoutTimers(clearPrep = true)
                    } else if (nowInRoom) {
                        inBattle = false
                        resetTimeoutTimers(clearPrep = false)
                        if (prepStartMs == null) {
                            prepStartMs = nowMs
                            if (step.prepTimeoutSec > 0) {
                                addLog("INFO", "【自动打工】进入房间等待，开始准备阶段计时（阈值 ${step.prepTimeoutSec}s）")
                            }
                        }
                        val prepElapsedSec = (nowMs - (prepStartMs ?: nowMs)) / 1000L
                        if (step.prepTimeoutSec > 0 && prepElapsedSec >= step.prepTimeoutSec) {
                            addLog("WARN", "【自动打工】准备阶段等待 ${prepElapsedSec}s 已达超时阈值 ${step.prepTimeoutSec}s → 执行超时离队")
                            executeSteps(step.onPrepTimeout.steps)
                            needsTownShout = true
                            resetTimeoutTimers(clearPrep = true)
                        }
                    } else if (nowInTown) {
                        inBattle = false
                        resetTimeoutTimers(clearPrep = true)
                        // 按用户实测：游戏会记住左侧战斗统计展开状态，在主城初次展开并每 30s 巡检防误触收起
                        if (com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.shouldCheckTownStatsExpand(
                                timeoutEnabled = timeoutEnabled,
                                nowMs = nowMs,
                                lastCheckMs = lastTownStatsCheckMs
                            ) && statsExpandTpl != null && statsCollapseTpl != null
                        ) {
                            lastTownStatsCheckMs = nowMs
                            val expandPt = withImageFrame { bitmap, grayFrame ->
                                val alreadyExpanded = matchImageWithMetrics(
                                    bitmap,
                                    grayFrame,
                                    statsCollapseTpl,
                                    RecognitionSpec(
                                        com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.TPL_STATS_COLLAPSE,
                                        0.85,
                                        statsCollapseRoi
                                    )
                                ).isNotEmpty()
                                if (alreadyExpanded) {
                                    null
                                } else {
                                    matchImageWithMetrics(
                                        bitmap,
                                        grayFrame,
                                        statsExpandTpl,
                                        RecognitionSpec(
                                            com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.TPL_STATS_EXPAND,
                                            0.85,
                                            statsExpandRoi
                                        )
                                    ).firstOrNull()?.center
                                }
                            }
                            if (expandPt != null) {
                                input.tap(expandPt.x.toFloat(), expandPt.y.toFloat())
                                addLog("INFO", "【自动打工】主城展开左侧战斗统计面板（防后续误触收起）")
                                delay(300)
                            }
                        }
                        if (needsTownShout) {
                            needsTownShout = false
                            addLog("INFO", "【自动打工】战斗结束已回到主城")
                            executeSteps(step.onBattleToTown.steps)
                        }
                    }
                    var slept = 0L
                    while (slept < step.pollIntervalMs) {
                        checkStopped()
                        waitIfPaused()
                        val chunk = minOf(250L, step.pollIntervalMs - slept)
                        delay(chunk)
                        slept += chunk
                    }
                }
            }
        }
    }

    private suspend fun runInFrameSnapshot(roi: RelativeRect?, initOcr: Boolean, block: suspend () -> Unit) {
        if (initOcr) ensureOcrInitialized()
        val previous = activeSnapshot
        if (previous != null) {
            activeSnapshot = previous.childWithRoi(roi)
            try {
                block()
            } finally {
                activeSnapshot = previous
            }
            return
        }
        val bitmap = captureFrame()
        val state = FrameSnapshotState(bitmap, roi)
        activeSnapshot = state
        try {
            block()
        } finally {
            activeSnapshot = null
            state.release()
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private suspend inline fun <T> withImageFrame(
        crossinline block: suspend (bitmap: Bitmap, grayFrame: GrayFrame?) -> T
    ): T {
        val snapshot = activeSnapshot
        if (snapshot != null) {
            return block(snapshot.bitmap, snapshot.getOrOpenGrayFrame(finder))
        }
        val bitmap = captureFrame()
        return try {
            block(bitmap, null)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun matchImageWithMetrics(
        bitmap: Bitmap,
        grayFrame: GrayFrame?,
        template: Bitmap,
        spec: RecognitionSpec
    ): List<MatchResult> {
        val startNs = System.nanoTime()
        val hits = finder.findImageMatches(bitmap, template, spec, grayFrame)
        matchTotalMs += (System.nanoTime() - startNs) / 1_000_000L
        matchCount++
        return hits
    }

    private suspend fun recognizeRegionsWithMetrics(bitmap: Bitmap, roi: RelativeRect?): List<OcrTextRegion> {
        val ready = ensureOcrInitialized()
        if (!ready) return emptyList()
        val startNs = System.nanoTime()
        val regions = ocr.recognizeRegions(bitmap, roi)
        ocrTotalMs += (System.nanoTime() - startNs) / 1_000_000L
        ocrCallCount++
        return regions
    }

    private suspend fun evaluateTargetOnFrame(
        bitmap: Bitmap,
        grayFrame: GrayFrame?,
        targetId: String,
        thresholdOverride: Double?,
        roiOverride: RelativeRect?
    ): TargetEvaluation? {
        val target = resolveRegistry().get(targetId)
        if (target == null) {
            addLog("WARN", "识别注册表未定义目标: $targetId")
            return null
        }
        val effectiveRoi = roiOverride ?: target.roi
        val roiPx = effectiveRoi?.toPixels(bitmap.width, bitmap.height)
        return when (target.mode) {
            RecognitionMode.TEMPLATE -> {
                val baseSpec = target.toRecognitionSpec() ?: run {
                    addLog("WARN", "目标 $targetId 缺少 template 配置")
                    return null
                }
                val spec = baseSpec.copy(
                    threshold = thresholdOverride ?: target.threshold,
                    roi = effectiveRoi
                )
                val template = loadTemplate(spec.templateName) ?: run {
                    addLog("WARN", "目标 $targetId 模板未找到: ${spec.templateName}")
                    return TargetEvaluation(
                        target = target,
                        hit = false,
                        detail = "模板缺失:${spec.templateName}",
                        debugBox = DebugAnnotationBox(label = targetId, roiRect = roiPx, hit = false)
                    )
                }
                val best = matchImageWithMetrics(bitmap, grayFrame, template, spec).firstOrNull()
                if (best != null) {
                    val cx = best.center.x.toInt()
                    val cy = best.center.y.toInt()
                    TargetEvaluation(
                        target = target,
                        hit = true,
                        pointX = cx,
                        pointY = cy,
                        score = best.score,
                        detail = spec.templateName,
                        debugBox = DebugAnnotationBox(
                            label = targetId,
                            roiRect = roiPx,
                            hitRect = best.rect,
                            centerX = cx,
                            centerY = cy,
                            score = best.score,
                            hit = true
                        )
                    )
                } else {
                    TargetEvaluation(
                        target = target,
                        hit = false,
                        detail = spec.templateName,
                        debugBox = DebugAnnotationBox(label = targetId, roiRect = roiPx, hit = false)
                    )
                }
            }
            RecognitionMode.OCR -> {
                val query = target.text ?: run {
                    addLog("WARN", "目标 $targetId 缺少 text 配置")
                    return null
                }
                val snapshot = activeSnapshot
                val regions = if (snapshot != null) {
                    val cacheKey = effectiveRoi ?: snapshot.defaultRoi
                    snapshot.regionsByRoi[cacheKey] ?: recognizeRegionsWithMetrics(snapshot.bitmap, cacheKey).also {
                        snapshot.regionsByRoi[cacheKey] = it
                    }
                } else {
                    recognizeRegionsWithMetrics(bitmap, effectiveRoi)
                }
                val minScore = thresholdOverride?.toFloat() ?: target.minScore
                val match = selectOcrMatch(regions, query, target.exact, minScore)
                if (match != null) {
                    TargetEvaluation(
                        target = target,
                        hit = true,
                        pointX = match.centerX,
                        pointY = match.centerY,
                        score = match.score,
                        detail = match.text,
                        debugBox = DebugAnnotationBox(
                            label = targetId,
                            roiRect = roiPx,
                            hitRect = match.toAndroidRect(),
                            centerX = match.centerX,
                            centerY = match.centerY,
                            score = match.score,
                            hit = true
                        )
                    )
                } else {
                    TargetEvaluation(
                        target = target,
                        hit = false,
                        detail = query,
                        debugBox = DebugAnnotationBox(label = targetId, roiRect = roiPx, hit = false)
                    )
                }
            }
            RecognitionMode.COLOR -> {
                val color = target.color ?: run {
                    addLog("WARN", "目标 $targetId 缺少 color 配置")
                    return null
                }
                val first = finder.findColor(bitmap, color, target.tolerance, effectiveRoi).firstOrNull()
                if (first != null) {
                    val cx = first.x.toInt()
                    val cy = first.y.toInt()
                    TargetEvaluation(
                        target = target,
                        hit = true,
                        pointX = cx,
                        pointY = cy,
                        score = 1f,
                        detail = "0x${color.toString(16)}",
                        debugBox = DebugAnnotationBox(
                            label = targetId,
                            roiRect = roiPx,
                            centerX = cx,
                            centerY = cy,
                            score = 1f,
                            hit = true
                        )
                    )
                } else {
                    TargetEvaluation(
                        target = target,
                        hit = false,
                        detail = "0x${color.toString(16)}",
                        debugBox = DebugAnnotationBox(label = targetId, roiRect = roiPx, hit = false)
                    )
                }
            }
        }
    }

    private fun saveDebugBoxSnapshot(
        bitmap: Bitmap,
        tag: String,
        roi: RelativeRect?,
        hitRect: android.graphics.Rect?,
        centerX: Int?,
        centerY: Int?,
        score: Float?
    ) {
        val roiPx = roi?.toPixels(bitmap.width, bitmap.height)
        val box = DebugAnnotationBox(
            label = tag,
            roiRect = roiPx,
            hitRect = hitRect,
            centerX = centerX,
            centerY = centerY,
            score = score,
            hit = hitRect != null
        )
        DebugAnnotator.saveAnnotated(
            context = context,
            source = bitmap,
            tag = tag,
            boxes = listOf(box),
            isFailure = !box.hit
        )
    }

    private suspend fun ensureOcrInitialized(): Boolean {
        if (ocrInitialized) return true
        val ok = ocr.init()
        ocrInitialized = ok
        if (!ok) {
            addLog("WARN", "OCR 初始化失败")
        }
        return ok
    }

    private suspend inline fun <T> withOcrFrame(
        roi: RelativeRect?,
        crossinline block: suspend (bitmap: Bitmap, regions: List<OcrTextRegion>) -> T
    ): T {
        val snapshot = activeSnapshot
        if (snapshot != null) {
            val effectiveRoi = roi ?: snapshot.defaultRoi
            val cached = snapshot.regionsByRoi[effectiveRoi]
            val regions = cached ?: recognizeRegionsWithMetrics(snapshot.bitmap, effectiveRoi).also {
                snapshot.regionsByRoi[effectiveRoi] = it
            }
            return block(snapshot.bitmap, regions)
        }
        val bitmap = captureFrame()
        return try {
            val regions = recognizeRegionsWithMetrics(bitmap, roi)
            block(bitmap, regions)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    /**
     * 轮询等待某条件成立。
     * @return 成功时返回 elapsed ms，超时返回 null
     */
    private suspend fun waitFor(timeoutMs: Long, intervalMs: Long = 200, check: suspend (Long) -> Boolean): Long? {
        val start = System.currentTimeMillis()
        var lastHeartbeat = System.currentTimeMillis()
        while (true) {
            checkStopped()
            waitIfPaused()
            val elapsed = System.currentTimeMillis() - start
            if (check(elapsed)) return elapsed
            if (elapsed >= timeoutMs) return null
            // D5 心跳：长等待期间每 30s 打一条进度日志并刷新进度心跳（既是 UX 也是看门狗的心跳源）。
            // 计数循环单轮上限 480s 大于看门狗 7min 阈值：轮询本身在持续截图验态即真实进度，
            // 不续命会误判长战斗卡死并整轮重启（2026-12-11 秘境第2场 BOSS 战实证）；
            // 真卡死仍由各 waitForImage/waitUntilPage 自身超时与计数循环 480s 上限兜底。
            val now = System.currentTimeMillis()
            if (now - lastHeartbeat >= 30_000) {
                markProgress()
                addLog("INFO", "等待中… ${elapsed / 1000}s / ${timeoutMs / 1000}s")
                lastHeartbeat = now
            }
            delay(intervalMs)
        }
    }

    private fun stepName(step: Step): String = when (step) {
        is WaitStep -> "等待 ${step.ms}ms"
        is TapStep -> "点击 (${step.x}, ${step.y})"
        is FindImageStep -> "找图: ${step.action.templateName}"
        is FindColorStep -> "找色: 0x${step.action.color.toString(16)}"
        is LoopStep -> "循环 ${step.times} 次"
        is IfExistsStep -> "若存在: ${step.templateName}"
        is IfNotExistsStep -> "若不存在: ${step.templateName}"
        is LogStep -> "日志: ${step.message}"
        is InputTextStep -> "输入文字: \"${step.text}\""
        is SwipeStep -> "滑动 (${step.x1.toInt()},${step.y1.toInt()})→(${step.x2.toInt()},${step.y2.toInt()})"
        is LongPressStep -> "长按 (${step.x.toInt()}, ${step.y.toInt()})"
        is WaitForImageStep -> "等待图片: ${step.templateName} (≤${step.timeoutMs}ms${if (step.required) ",必须" else ""})"
        is WaitForColorStep -> "等待颜色: 0x${step.color.toString(16)} (≤${step.timeoutMs}ms)"
        is LaunchAppStep -> "启动应用: ${step.packageName}"
        is ExpectImageStep -> "断言图片: ${step.action.templateName}"
        is ExpectColorStep -> "断言颜色: 0x${step.action.color.toString(16)}"
        is RetryStep -> "重试块 ×${step.times}"
        is IfPageStep -> "若页面为 ${step.page}"
        is UntilPageStep -> "等待页面 ${step.target} (≤${step.timeoutMs}ms)"
        is CountLoopStep -> "计数循环 ×${step.targetCount} (${step.successTemplate})"
        is BudgetedStep -> "有界预算 ${step.key} (≤${step.maxTimes})"
        is IfLastInputOkStep -> "若上次输入成功"
        is FindTextClickStep -> "找文字: ${step.action.query}${if (step.action.autoClick) " (点击)" else ""}"
        is WaitForTextStep -> "等待文字: ${step.query} (≤${step.timeoutMs}ms${if (step.required) ",必须" else ""})"
        is IfTextExistsStep -> "若存在文字: ${step.query}"
        is IfTextMatchGateStep -> "安全文案门控(${step.includeKeywords.size}白/${step.excludeKeywords.size}黑)"
        is RepeatUntilTextStep -> "重复直至文字: ${step.query} (≤${step.maxAttempts}次)"
        is OcrSnapshotStep -> "单帧OCR快照${if (step.roi != null) " (ROI)" else ""}"
        is FrameSnapshotStep -> "统一单帧快照${if (step.roi != null) " (ROI)" else ""}"
        is FindTargetStep -> "查找目标: ${step.action.targetId}${if (step.action.autoClick) " (点击)" else ""}"
        is WaitTargetStep -> "等待目标: ${step.targetId} (≤${step.timeoutMs}ms)"
        is IfTargetStep -> "若命中目标: ${step.targetId}"
        is FindAllImagesStep -> "多目标找图: ${step.action.templateName} (max=${step.action.maxMatches})"
        is IfNumberAtMostStep -> "若数字<=${step.maxInclusive}${step.keyword?.let { " [$it]" } ?: ""}"
        is IfFractionBelowStep -> "若比例未满${step.keyword?.let { " [$it]" } ?: ""}"
        is IfAnyColorMissingStep -> "若任意颜色缺失 (${step.checks.size}项)"
        is WaitForImagePollStep -> "${if (step.negate) "等待消失" else "等待出现"}: ${step.templateName} (≤${step.timeoutMs}ms)"
        is IfColorExistsStep -> "${if (step.negate) "若不存在颜色" else "若存在颜色"} 0x${step.color.toString(16)}"
        is SaveTemplateCropStep -> "保存记忆模板: ${step.key}"
        is ClickSavedTemplateStep -> "匹配记忆模板: ${step.key}"
        is WorkLoopStep -> "持续打工监听 (${step.pollIntervalMs}ms/轮)"
    }

    private fun safeLearnedKey(key: String): String =
        key.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "default" }

    private fun learnedTemplateFile(key: String): File =
        File(File(context.filesDir, "learned_templates"), "${safeLearnedKey(key)}.png")

    private fun saveLearnedTemplateCrop(key: String, source: Bitmap, roi: RelativeRect): String? {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
        val rect = roi.toPixels(source.width, source.height)
        if (rect.width() <= 0 || rect.height() <= 0) return null
        var cropped: Bitmap? = null
        return try {
            cropped = Bitmap.createBitmap(source, rect.left, rect.top, rect.width(), rect.height())
            val outFile = learnedTemplateFile(key)
            outFile.parentFile?.mkdirs()
            FileOutputStream(outFile).use { fos ->
                if (!cropped.compress(Bitmap.CompressFormat.PNG, 100, fos)) return null
            }
            val safe = safeLearnedKey(key)
            learnedTemplateVersions[safe] = (learnedTemplateVersions[safe] ?: 0) + 1
            outFile.absolutePath
        } catch (e: Exception) {
            android.util.Log.w("ScriptEngine", "保存记忆模板失败: $key (${e.message})")
            null
        } finally {
            if (cropped != null && cropped !== source && !cropped.isRecycled) {
                cropped.recycle()
            }
        }
    }

    private fun loadLearnedTemplate(key: String): Pair<String, Bitmap>? {
        val outFile = learnedTemplateFile(key)
        if (!outFile.exists() || outFile.length() <= 0L) return null
        val safe = safeLearnedKey(key)
        val ver = learnedTemplateVersions[safe] ?: 0
        val cacheKey = "learned:$safe#v$ver:${outFile.lastModified()}"
        templateCache[cacheKey]?.let { if (!it.isRecycled) return cacheKey to it }
        val decoded = try {
            BitmapFactory.decodeFile(outFile.absolutePath)
        } catch (e: Exception) {
            android.util.Log.w("ScriptEngine", "记忆模板解码失败: $key (${e.message})")
            null
        }
        if (decoded != null) {
            templateCache[cacheKey] = decoded
            return cacheKey to decoded
        }
        return null
    }

    private fun loadTemplate(name: String): Bitmap? {
        templateCache[name]?.let { return it }
        val hotfixFile = runCatching {
            com.yourstudy.fufu.demo.data.update.HotfixManager.get(context).resolveTemplateFile(name)
        }.getOrNull()
        val fromHotfix = if (hotfixFile != null) {
            try {
                BitmapFactory.decodeFile(hotfixFile.absolutePath)?.also {
                    addLog("DEBUG", "模板命中热补丁: $name")
                }
            } catch (e: Exception) {
                android.util.Log.w("ScriptEngine", "热补丁模板解码失败，回退内置: $name (${e.message})")
                null
            }
        } else {
            null
        }
        val decoded = fromHotfix ?: try {
            context.assets.open("templates/$name").use { input ->
                android.graphics.BitmapFactory.decodeStream(input)
            }
        } catch (e: Exception) {
            android.util.Log.w("ScriptEngine", "模板解码失败: $name (${e.message})")
            null
        }
        if (decoded != null) {
            templateCache[name] = decoded
            if (fromHotfix == null) {
                addLog("DEBUG", "模板解码缓存未命中，已解码: $name")
            }
        }
        return decoded
    }

    fun pause() {
        paused = true
        addLog("INFO", "已暂停")
    }

    fun resume() {
        paused = false
        addLog("INFO", "继续")
    }

    fun stop() {
        stopped = true
        addLog("INFO", "停止中...")
    }

    private fun checkStopped() {
        if (stopped) throw ScriptStoppedException()
    }

    private suspend fun waitIfPaused() {
        while (paused && !stopped) {
            delay(100)
        }
        checkStopped()
    }

    private fun addLog(type: String, message: String) {
        // 同步写 Logcat：App 隐藏（悬浮窗模式）时脚本日志仍可从 adb logcat -s ScriptEngine 观察
        android.util.Log.i("ScriptEngine", "[$type] $message")
        _logs.value = _logs.value + LogEntry(type = type, message = message)
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }
}
