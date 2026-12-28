package com.yourstudy.fufu.demo.script

import android.graphics.Bitmap
import com.yourstudy.fufu.demo.data.image.MatchMethod
import com.yourstudy.fufu.demo.data.image.RelativeRect
import org.opencv.core.Point

/**
 * 脚本 DSL —— "填表式"写自动化
 *
 * 用法示例：
 * ```
 * val myScript = script {
 *     findImage("btn_start.png").click()
 *     sleep(1000)
 *     findColor(red).clickFirst()
 *     loop(3) {
 *         findImage("challenge.png").click()
 *         sleep(2000)
 *     }
 * }
 *
 * engine.run(myScript)
 * ```
 *
 * 完整支持：click / sleep / loop / ifExists / inputText ...
 */

// === DSL 顶层入口 ===
fun script(block: ScriptBuilder.() -> Unit): Script {
    val builder = ScriptBuilder()
    builder.block()
    return builder.build()
}

class ScriptBuilder {
    private val steps = mutableListOf<Step>()
    private var errorHandler: ((Exception) -> Unit)? = null

    fun findImage(templateName: String, threshold: Double = 0.8, roi: RelativeRect? = null): ImageAction {
        return ImageAction(templateName, threshold, roi).also { steps.add(FindImageStep(it)) }
    }

    fun findColor(color: Int, tolerance: Int = 30, roi: RelativeRect? = null): ColorAction {
        return ColorAction(color, tolerance, roi).also { steps.add(FindColorStep(it)) }
    }

    fun sleep(ms: Long) {
        steps.add(WaitStep(ms))
    }

    fun tap(x: Int, y: Int) {
        steps.add(TapStep(x.toFloat(), y.toFloat()))
    }

    fun loop(times: Int, block: ScriptBuilder.() -> Unit) {
        val innerBuilder = ScriptBuilder()
        innerBuilder.block()
        steps.add(LoopStep(times, innerBuilder.build()))
    }

    fun ifExists(templateName: String, threshold: Double = 0.8, roi: RelativeRect? = null, block: ScriptBuilder.() -> Unit) {
        val innerBuilder = ScriptBuilder()
        innerBuilder.block()
        steps.add(IfExistsStep(templateName, threshold, innerBuilder.build(), roi))
    }

    /** 反向模板门控：模板文件存在且当前帧未命中时才执行内部步骤（模板缺失时记录告警并跳过） */
    fun ifNotExists(templateName: String, threshold: Double = 0.85, roi: RelativeRect? = null, block: ScriptBuilder.() -> Unit) {
        val innerBuilder = ScriptBuilder()
        innerBuilder.block()
        steps.add(IfNotExistsStep(templateName, threshold, innerBuilder.build(), roi))
    }

    /** 页面识别条件块（B1）：当前帧被 PageDetector 认作该页面时才执行内部步骤 */
    fun ifPage(page: LaunchPage, block: ScriptBuilder.() -> Unit) {
        val innerBuilder = ScriptBuilder()
        innerBuilder.block()
        steps.add(IfPageStep(page, innerBuilder.build()))
    }

    /** 轮询直到页面识别命中目标页（B1）：每轮只截一帧并复用结果，到达目标页即退出 */
    fun waitUntilPage(
        target: LaunchPage,
        timeoutMs: Long = 120_000,
        intervalMs: Long = 1000,
        required: Boolean = true,
        block: ScriptBuilder.() -> Unit
    ) {
        val innerBuilder = ScriptBuilder()
        innerBuilder.block()
        steps.add(UntilPageStep(target, timeoutMs, intervalMs, required, innerBuilder.build()))
    }

    fun log(message: String) {
        steps.add(LogStep(message))
    }

    // === B2 新增 5 个动作 ===

    /** 输入文字（需要无障碍服务支持，B3 批次实现真输入） */
    fun inputText(text: String) {
        steps.add(InputTextStep(text))
    }

    /** 滑动（默认 300ms） */
    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long = 300) {
        steps.add(SwipeStep(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), durationMs))
    }

    /** 长按（默认 800ms） */
    fun longPress(x: Int, y: Int, durationMs: Long = 800) {
        steps.add(LongPressStep(x.toFloat(), y.toFloat(), durationMs))
    }

    /** 等待模板出现（轮询截屏找图），直到找到或超时；required=true 时超时抛异常中断脚本 */
    fun waitForImage(
        templateName: String,
        timeoutMs: Long = 5000,
        threshold: Double = 0.8,
        required: Boolean = false,
        intervalMs: Long = 200,
        roi: RelativeRect? = null
    ) {
        steps.add(WaitForImageStep(templateName, timeoutMs, threshold, required, intervalMs, roi))
    }

    /** 等待颜色出现（轮询截屏找色），直到找到或超时；required=true 时超时抛异常中断脚本 */
    fun waitForColor(
        color: Int,
        timeoutMs: Long = 5000,
        tolerance: Int = 30,
        required: Boolean = false,
        intervalMs: Long = 200,
        roi: RelativeRect? = null
    ) {
        steps.add(WaitForColorStep(color, timeoutMs, tolerance, required, intervalMs, roi))
    }

    /** 启动指定包名的应用（游戏一键拉起，D 阶段核心动作） */
    fun launchApp(packageName: String) {
        steps.add(LaunchAppStep(packageName))
    }

    // === B3 新增：断言 + 重试 + 兜底 ===

    /** 断言图片必须找到（找不到抛 StepFailedException，可被 retry 重试） */
    fun expectImage(templateName: String, threshold: Double = 0.8, roi: RelativeRect? = null): ImageAction {
        return ImageAction(templateName, threshold, roi).also { steps.add(ExpectImageStep(it)) }
    }

    /** 断言颜色必须找到（找不到抛 StepFailedException，可被 retry 重试） */
    fun expectColor(color: Int, tolerance: Int = 30, roi: RelativeRect? = null): ColorAction {
        return ColorAction(color, tolerance, roi).also { steps.add(ExpectColorStep(it)) }
    }

    /** 重试块：内部步骤抛异常就重跑，最多 times 次；用户停止不会被吞 */
    fun retry(times: Int, intervalMs: Long = 500, block: ScriptBuilder.() -> Unit) {
        val innerBuilder = ScriptBuilder()
        innerBuilder.block()
        steps.add(RetryStep(times, intervalMs, innerBuilder.build()))
    }

    /**
     * B3 计数循环原语：循环 targetCount 场，每场执行 beforeRound 后轮询 successTemplate；
     * 命中则计次并执行 onRoundSuccess；单场超时则留截图并抛 StepFailedException 中止（绝不盲点退队）。
     */
    fun countLoop(
        targetCount: Int,
        successTemplate: String,
        successThreshold: Double = 0.75,
        successRoi: RelativeRect? = null,
        successAltTemplate: String? = null,
        successAltThreshold: Double = 0.75,
        perRoundTimeoutMs: Long = 480_000L,
        pollIntervalMs: Long = 2000L,
        postRoundCooldownMs: Long = 10_000L,
        beforeRound: ScriptBuilder.() -> Unit = {},
        onPoll: ScriptBuilder.() -> Unit = {},
        onRoundSuccess: ScriptBuilder.() -> Unit = {}
    ) {
        val bBefore = ScriptBuilder().apply(beforeRound).build()
        val bPoll = ScriptBuilder().apply(onPoll).build()
        val bSuccess = ScriptBuilder().apply(onRoundSuccess).build()
        steps.add(
            CountLoopStep(
                targetCount = targetCount,
                successTemplate = successTemplate,
                successThreshold = successThreshold,
                successRoi = successRoi,
                successAltTemplate = successAltTemplate,
                successAltThreshold = successAltThreshold,
                perRoundTimeoutMs = perRoundTimeoutMs,
                pollIntervalMs = pollIntervalMs,
                postRoundCooldownMs = postRoundCooldownMs,
                beforeRound = bBefore,
                onPoll = bPoll,
                onRoundSuccess = bSuccess
            )
        )
    }

    /** B3 有界预算块：同一脚本 run() 内最多执行 maxTimes 次（如秘境买体力 0..3 次） */
    fun budgeted(key: String, maxTimes: Int, block: ScriptBuilder.() -> Unit) {
        val inner = ScriptBuilder().apply(block).build()
        steps.add(BudgetedStep(key, maxTimes, inner))
    }

    /** B3 仅当最近一次 inputText 成功时执行内部步骤（失败则跳过发送） */
    fun ifLastInputOk(block: ScriptBuilder.() -> Unit) {
        val inner = ScriptBuilder().apply(block).build()
        steps.add(IfLastInputOkStep(inner))
    }

    // === B5 新增：OCR 文字识别原语 ===

    /** 查找文字（可链式 .click() 直接按全画幅设备像素点击，不走 CoordinateMapper） */
    fun findText(
        query: String,
        roi: RelativeRect? = null,
        exact: Boolean = false,
        minScore: Float = 0f
    ): TextAction {
        return TextAction(query, roi, exact, minScore).also { steps.add(FindTextClickStep(it)) }
    }

    /** 便捷点击文字：等价于 findText(...).click() */
    fun clickText(
        query: String,
        roi: RelativeRect? = null,
        exact: Boolean = false,
        minScore: Float = 0f
    ): TextAction = findText(query, roi, exact, minScore).click()

    /** 轮询等待文字出现；required=true 时超时留截图并抛 StepFailedException */
    fun waitForText(
        query: String,
        timeoutMs: Long = 10_000L,
        intervalMs: Long = 800L,
        roi: RelativeRect? = null,
        exact: Boolean = false,
        minScore: Float = 0f,
        required: Boolean = true
    ) {
        steps.add(WaitForTextStep(query, timeoutMs, intervalMs, roi, exact, minScore, required))
    }

    /** 若当前帧存在指定文字则执行内部步骤 */
    fun ifTextExists(
        query: String,
        roi: RelativeRect? = null,
        exact: Boolean = false,
        minScore: Float = 0f,
        block: ScriptBuilder.() -> Unit
    ) {
        val inner = ScriptBuilder().apply(block).build()
        steps.add(IfTextExistsStep(query, roi, exact, minScore, inner))
    }

    /**
     * 安全 OCR 关键词门控：拼接 [roi] 内识别文本，仅当不包含任一 [excludeKeywords] 且包含至少一个
     * [includeKeywords] 时执行 [block] 一次（防多词同框连点，且在运行时硬阻断付费/重置/解散等危险词）。
     */
    fun ifTextMatchGate(
        includeKeywords: List<String>,
        excludeKeywords: List<String> = emptyList(),
        roi: RelativeRect? = null,
        minScore: Float = 0f,
        block: ScriptBuilder.() -> Unit
    ) {
        val inner = ScriptBuilder().apply(block).build()
        steps.add(IfTextMatchGateStep(includeKeywords, excludeKeywords, roi, minScore, inner))
    }

    /** 重复执行 [block] 并轮询截帧检查，直至 OCR 在 [roi] 内识别到 [query] 或达到 [maxAttempts] 次动作 */
    fun repeatUntilText(
        query: String,
        maxAttempts: Int = 5,
        intervalMs: Long = 900L,
        roi: RelativeRect? = null,
        exact: Boolean = false,
        minScore: Float = 0f,
        required: Boolean = false,
        block: ScriptBuilder.() -> Unit
    ) {
        val action = ScriptBuilder().apply(block).build()
        steps.add(
            RepeatUntilTextStep(
                query = query,
                maxAttempts = maxAttempts.coerceAtLeast(1),
                intervalMs = intervalMs.coerceAtLeast(0L),
                roi = roi,
                exact = exact,
                minScore = minScore,
                required = required,
                action = action
            )
        )
    }

    /** 单帧 OCR 快照块：块内只截一帧并按 ROI 缓存识别结果，供多条文字条件复用 */
    fun ocrSnapshot(roi: RelativeRect? = null, block: ScriptBuilder.() -> Unit) {
        val inner = ScriptBuilder().apply(block).build()
        steps.add(OcrSnapshotStep(roi, inner))
    }

    // === 轻量化统一帧复用 & 声明式目标 & OCR 读数门控原语 ===

    /** 统一单帧共享块：块内找图、页检与 OCR 共用同一帧截图、同一灰度缓存及 ROI OCR 缓存 */
    fun frameSnapshot(roi: RelativeRect? = null, block: ScriptBuilder.() -> Unit) {
        val inner = ScriptBuilder().apply(block).build()
        steps.add(FrameSnapshotStep(roi, inner))
    }

    /** 按 muffin_recognition.json 中的逻辑目标 ID 定位（可链式 .click()） */
    fun findTarget(
        id: String,
        threshold: Double? = null,
        roi: RelativeRect? = null
    ): TargetAction {
        return TargetAction(id, threshold, roi).also { steps.add(FindTargetStep(it)) }
    }

    /** 便捷点击注册表目标：等价于 findTarget(id).click() */
    fun clickTarget(
        id: String,
        threshold: Double? = null,
        roi: RelativeRect? = null
    ): TargetAction = findTarget(id, threshold, roi).click()

    /** 轮询等待注册表目标出现（支持模板或 OCR 目标） */
    fun waitTarget(
        id: String,
        timeoutMs: Long = 8_000L,
        intervalMs: Long = 600L,
        required: Boolean = true,
        click: Boolean = false,
        threshold: Double? = null,
        roi: RelativeRect? = null
    ) {
        steps.add(WaitTargetStep(id, timeoutMs, intervalMs, required, click, threshold, roi))
    }

    /** 若当前帧命中注册表目标则执行内部步骤 */
    fun ifTarget(
        id: String,
        threshold: Double? = null,
        roi: RelativeRect? = null,
        block: ScriptBuilder.() -> Unit
    ) {
        val inner = ScriptBuilder().apply(block).build()
        steps.add(IfTargetStep(id, threshold, roi, inner))
    }

    /** 多目标 NMS 找图（可链式 .clickFirst() / .clickAllMatches()） */
    fun findAllImages(
        templateName: String,
        threshold: Double = 0.8,
        roi: RelativeRect? = null,
        maxMatches: Int = 8,
        iouThreshold: Double = 0.5,
        method: MatchMethod = MatchMethod.CCOEFF_NORMED,
        useMask: Boolean = false
    ): MultiImageAction {
        return MultiImageAction(
            templateName = templateName,
            threshold = threshold,
            roi = roi,
            maxMatches = maxMatches,
            iouThreshold = iouThreshold,
            method = method,
            useMask = useMask
        ).also { steps.add(FindAllImagesStep(it)) }
    }

    /** OCR 数字门控：读取 ROI 中满足关键字的整数，若存在且 value <= maxInclusive 则执行内部步骤 */
    fun ifNumberAtMost(
        roi: RelativeRect? = null,
        maxInclusive: Int,
        keyword: String? = null,
        minScore: Float = 0f,
        block: ScriptBuilder.() -> Unit
    ) {
        val inner = ScriptBuilder().apply(block).build()
        steps.add(IfNumberAtMostStep(roi, maxInclusive, keyword, minScore, inner))
    }

    /** OCR 比值门控：读取 ROI 中的 `cur/max` 比例，若存在且 `cur < max` 则执行内部步骤 */
    fun ifFractionBelow(
        roi: RelativeRect? = null,
        keyword: String? = null,
        minScore: Float = 0f,
        block: ScriptBuilder.() -> Unit
    ) {
        val inner = ScriptBuilder().apply(block).build()
        steps.add(IfFractionBelowStep(roi, keyword, minScore, inner))
    }

    /** 若区域内存在指定颜色像素（按 Manhattan RGB 容差，step=8）则执行内部步骤 */
    fun ifColorExists(
        color: Int,
        tolerance: Int = 35,
        roi: RelativeRect? = null,
        block: ScriptBuilder.() -> Unit
    ) {
        val inner = ScriptBuilder().apply(block).build()
        steps.add(IfColorExistsStep(color, tolerance, roi, inner, negate = false))
    }

    /** 若区域内不存在指定颜色像素（按 Manhattan RGB 容差，step=8）则执行内部步骤（例如暗遮罩下亮色底栏消失） */
    fun ifColorNotExists(
        color: Int,
        tolerance: Int = 35,
        roi: RelativeRect? = null,
        block: ScriptBuilder.() -> Unit
    ) {
        val inner = ScriptBuilder().apply(block).build()
        steps.add(IfColorExistsStep(color, tolerance, roi, inner, negate = true))
    }

    /** 单帧检查多组颜色条件；只要存在任意一组缺失对应颜色则执行内部步骤 */
    fun ifAnyColorMissing(
        checks: List<ColorCheck>,
        block: ScriptBuilder.() -> Unit
    ) {
        val inner = ScriptBuilder().apply(block).build()
        steps.add(IfAnyColorMissingStep(checks, inner))
    }

    /** 轮询直到模板出现（每轮未命中时执行 [onPoll]，命中即刻返回） */
    fun waitForImageWithPoll(
        templateName: String,
        timeoutMs: Long = 300_000L,
        intervalMs: Long = 4_000L,
        threshold: Double = 0.85,
        roi: RelativeRect? = null,
        required: Boolean = false,
        onPoll: ScriptBuilder.() -> Unit
    ) {
        val inner = ScriptBuilder().apply(onPoll).build()
        steps.add(
            WaitForImagePollStep(
                templateName = templateName,
                timeoutMs = timeoutMs,
                intervalMs = intervalMs,
                threshold = threshold,
                roi = roi,
                negate = false,
                required = required,
                onPoll = inner
            )
        )
    }

    /** 轮询直到模板消失（每轮仍命中时执行 [onPoll]，消失即刻返回） */
    fun waitUntilImageGoneWithPoll(
        templateName: String,
        timeoutMs: Long = 120_000L,
        intervalMs: Long = 2_000L,
        threshold: Double = 0.85,
        roi: RelativeRect? = null,
        required: Boolean = false,
        onPoll: ScriptBuilder.() -> Unit
    ) {
        val inner = ScriptBuilder().apply(onPoll).build()
        steps.add(
            WaitForImagePollStep(
                templateName = templateName,
                timeoutMs = timeoutMs,
                intervalMs = intervalMs,
                threshold = threshold,
                roi = roi,
                negate = true,
                required = required,
                onPoll = inner
            )
        )
    }

    /** 截取当前帧 ROI 区域并持久保存为可复用局部模板（如记录玩家上次许愿的道具图标） */
    fun saveTemplateCrop(key: String, roi: RelativeRect) {
        steps.add(SaveTemplateCropStep(key, roi))
    }

    /**
     * 使用 [saveTemplateCrop] 持久保存的局部模板进行匹配，命中后点击 `(centerX + offsetX, centerY + offsetY)`
     * 并执行 [onHit]；未保存或未命中时执行 [onMiss]。
     */
    fun clickSavedTemplate(
        key: String,
        roi: RelativeRect? = null,
        threshold: Double = 0.78,
        offsetX: Int = 0,
        offsetY: Int = 0,
        onHit: ScriptBuilder.() -> Unit = {},
        onMiss: ScriptBuilder.() -> Unit = {}
    ) {
        steps.add(
            ClickSavedTemplateStep(
                key = key,
                roi = roi,
                threshold = threshold,
                offsetX = offsetX,
                offsetY = offsetY,
                onHit = ScriptBuilder().apply(onHit).build(),
                onMiss = ScriptBuilder().apply(onMiss).build()
            )
        )
    }

    /** 持续打工监听循环（B7/打工核心）：持续响应清理、组队邀请、进本/结本状态转换及双源超时退队直至手动停止 */
    fun workLoop(
        pollIntervalMs: Long = 1500L,
        enterShoutLines: List<String> = emptyList(),
        prepTimeoutSec: Int = 0,
        battleTimeoutSec: Int = 0,
        onCleanup: ScriptBuilder.() -> Unit = {},
        onInvite: ScriptBuilder.() -> Unit = {},
        onEnterBattleShout: (String) -> Script = { Script(emptyList()) },
        onBattleToTown: ScriptBuilder.() -> Unit = {},
        onPrepTimeout: ScriptBuilder.() -> Unit = {},
        onBattleTimeout: ScriptBuilder.() -> Unit = {}
    ) {
        steps.add(
            WorkLoopStep(
                pollIntervalMs = pollIntervalMs.coerceAtLeast(300L),
                enterShoutLines = enterShoutLines,
                prepTimeoutSec = prepTimeoutSec.coerceAtLeast(0),
                battleTimeoutSec = battleTimeoutSec.coerceAtLeast(0),
                onCleanup = ScriptBuilder().apply(onCleanup).build(),
                onInvite = ScriptBuilder().apply(onInvite).build(),
                onEnterBattleShout = onEnterBattleShout,
                onBattleToTown = ScriptBuilder().apply(onBattleToTown).build(),
                onPrepTimeout = ScriptBuilder().apply(onPrepTimeout).build(),
                onBattleTimeout = ScriptBuilder().apply(onBattleTimeout).build()
            )
        )
    }

    /** 兜底错误处理：脚本异常逃逸到顶层时调用 */
    fun onError(handler: (Exception) -> Unit) {
        errorHandler = handler
    }

    fun build(): Script = Script(steps, errorHandler)
}

// === 脚本数据结构 ===
data class Script(
    val steps: List<Step>,
    val errorHandler: ((Exception) -> Unit)? = null
) {
    /** 链式设置兜底错误处理：script { ... }.onError { e -> ... } */
    fun onError(handler: (Exception) -> Unit): Script = copy(errorHandler = handler)
}

// === 步骤类型（用 sealed class 模拟模式匹配）===
sealed class Step
data class FindImageStep(val action: ImageAction) : Step()
data class FindColorStep(val action: ColorAction) : Step()
data class WaitStep(val ms: Long) : Step()
data class TapStep(val x: Float, val y: Float) : Step()
data class LoopStep(val times: Int, val inner: Script) : Step()
data class IfExistsStep(val templateName: String, val threshold: Double = 0.8, val inner: Script, val roi: RelativeRect? = null) : Step()
data class IfNotExistsStep(val templateName: String, val threshold: Double = 0.85, val inner: Script, val roi: RelativeRect? = null) : Step()
data class IfPageStep(val page: LaunchPage, val inner: Script) : Step()
data class UntilPageStep(
    val target: LaunchPage,
    val timeoutMs: Long,
    val intervalMs: Long,
    val required: Boolean,
    val inner: Script
) : Step()
data class LogStep(val message: String) : Step()
// B2 新增
data class InputTextStep(val text: String) : Step()
data class SwipeStep(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val durationMs: Long) : Step()
data class LongPressStep(val x: Float, val y: Float, val durationMs: Long) : Step()
data class WaitForImageStep(
    val templateName: String,
    val timeoutMs: Long,
    val threshold: Double,
    val required: Boolean = false,
    val intervalMs: Long = 200,
    val roi: RelativeRect? = null
) : Step()
data class WaitForColorStep(
    val color: Int,
    val timeoutMs: Long,
    val tolerance: Int,
    val required: Boolean = false,
    val intervalMs: Long = 200,
    val roi: RelativeRect? = null
) : Step()
data class LaunchAppStep(val packageName: String) : Step()
// B3 新增
data class ExpectImageStep(val action: ImageAction) : Step()
data class ExpectColorStep(val action: ColorAction) : Step()
data class RetryStep(val times: Int, val intervalMs: Long, val inner: Script) : Step()
data class CountLoopStep(
    val targetCount: Int,
    val successTemplate: String,
    val successThreshold: Double,
    val successRoi: RelativeRect?,
    val perRoundTimeoutMs: Long,
    val pollIntervalMs: Long,
    val postRoundCooldownMs: Long,
    val beforeRound: Script,
    val onPoll: Script,
    val onRoundSuccess: Script,
    // 备选结算凭据（可选）：主标题模板瞬时错过时，后结算界面的标志物命中同样计次（如秘境大厅宝箱窗开启钮）
    val successAltTemplate: String? = null,
    val successAltThreshold: Double = 0.75
) : Step()
data class BudgetedStep(val key: String, val maxTimes: Int, val inner: Script) : Step()
data class IfLastInputOkStep(val inner: Script) : Step()
// B5 新增
data class FindTextClickStep(val action: TextAction) : Step()
data class WaitForTextStep(
    val query: String,
    val timeoutMs: Long = 10_000L,
    val intervalMs: Long = 800L,
    val roi: RelativeRect? = null,
    val exact: Boolean = false,
    val minScore: Float = 0f,
    val required: Boolean = true
) : Step()
data class IfTextExistsStep(
    val query: String,
    val roi: RelativeRect? = null,
    val exact: Boolean = false,
    val minScore: Float = 0f,
    val inner: Script
) : Step()
data class IfTextMatchGateStep(
    val includeKeywords: List<String>,
    val excludeKeywords: List<String> = emptyList(),
    val roi: RelativeRect? = null,
    val minScore: Float = 0f,
    val inner: Script
) : Step()
data class RepeatUntilTextStep(
    val query: String,
    val maxAttempts: Int = 5,
    val intervalMs: Long = 900L,
    val roi: RelativeRect? = null,
    val exact: Boolean = false,
    val minScore: Float = 0f,
    val required: Boolean = false,
    val action: Script
) : Step()
data class OcrSnapshotStep(val roi: RelativeRect? = null, val inner: Script) : Step()
data class FrameSnapshotStep(val roi: RelativeRect? = null, val inner: Script) : Step()
data class FindTargetStep(val action: TargetAction) : Step()
data class WaitTargetStep(
    val targetId: String,
    val timeoutMs: Long = 8_000L,
    val intervalMs: Long = 600L,
    val required: Boolean = true,
    val clickOnHit: Boolean = false,
    val thresholdOverride: Double? = null,
    val roiOverride: RelativeRect? = null
) : Step()
data class IfTargetStep(
    val targetId: String,
    val thresholdOverride: Double? = null,
    val roiOverride: RelativeRect? = null,
    val inner: Script
) : Step()
data class FindAllImagesStep(val action: MultiImageAction) : Step()
data class IfNumberAtMostStep(
    val roi: RelativeRect? = null,
    val maxInclusive: Int,
    val keyword: String? = null,
    val minScore: Float = 0f,
    val inner: Script
) : Step()
data class IfFractionBelowStep(
    val roi: RelativeRect? = null,
    val keyword: String? = null,
    val minScore: Float = 0f,
    val inner: Script
) : Step()
data class ColorCheck(
    val color: Int,
    val tolerance: Int = 25,
    val roi: RelativeRect
)
data class IfAnyColorMissingStep(
    val checks: List<ColorCheck>,
    val inner: Script
) : Step()
data class WaitForImagePollStep(
    val templateName: String,
    val timeoutMs: Long = 300_000L,
    val intervalMs: Long = 4_000L,
    val threshold: Double = 0.85,
    val roi: RelativeRect? = null,
    val negate: Boolean = false,
    val required: Boolean = false,
    val onPoll: Script
) : Step()
data class IfColorExistsStep(
    val color: Int,
    val tolerance: Int = 35,
    val roi: RelativeRect? = null,
    val inner: Script,
    val negate: Boolean = false
) : Step()
data class SaveTemplateCropStep(
    val key: String,
    val roi: RelativeRect
) : Step()
data class ClickSavedTemplateStep(
    val key: String,
    val roi: RelativeRect? = null,
    val threshold: Double = 0.78,
    val offsetX: Int = 0,
    val offsetY: Int = 0,
    val onHit: Script = Script(emptyList()),
    val onMiss: Script = Script(emptyList())
) : Step()
data class WorkLoopStep(
    val pollIntervalMs: Long = 1500L,
    val enterShoutLines: List<String> = emptyList(),
    val prepTimeoutSec: Int = 0,
    val battleTimeoutSec: Int = 0,
    val onCleanup: Script = Script(emptyList()),
    val onInvite: Script = Script(emptyList()),
    val onEnterBattleShout: (String) -> Script = { Script(emptyList()) },
    val onBattleToTown: Script = Script(emptyList()),
    val onPrepTimeout: Script = Script(emptyList()),
    val onBattleTimeout: Script = Script(emptyList())
) : Step()

// === 动作辅助类（链式 API 由 Runner 解析）===
// var autoClick 让 .click() / .clickFirst() 能真正写入标记
class ImageAction(val templateName: String, val threshold: Double, val roi: RelativeRect? = null) {
    var autoClick: Boolean = false
    fun click(): ImageAction {
        autoClick = true
        return this
    }
}

class ColorAction(val color: Int, val tolerance: Int = 30, val roi: RelativeRect? = null) {
    var autoClick: Boolean = false
    fun clickFirst(): ColorAction {
        autoClick = true
        return this
    }
}

class TextAction(
    val query: String,
    val roi: RelativeRect? = null,
    val exact: Boolean = false,
    val minScore: Float = 0f
) {
    var autoClick: Boolean = false
    fun click(): TextAction {
        autoClick = true
        return this
    }
}

class TargetAction(
    val targetId: String,
    val thresholdOverride: Double? = null,
    val roiOverride: RelativeRect? = null
) {
    var autoClick: Boolean = false
    fun click(): TargetAction {
        autoClick = true
        return this
    }
}

class MultiImageAction(
    val templateName: String,
    val threshold: Double = 0.8,
    val roi: RelativeRect? = null,
    val maxMatches: Int = 8,
    val iouThreshold: Double = 0.5,
    val method: MatchMethod = MatchMethod.CCOEFF_NORMED,
    val useMask: Boolean = false
) {
    var clickAll: Boolean = false
    var clickFirstOnly: Boolean = false
    var clickDelayMs: Long = 200L

    fun clickFirst(): MultiImageAction {
        clickFirstOnly = true
        clickAll = false
        return this
    }

    fun clickAllMatches(delayBetweenMs: Long = 200L): MultiImageAction {
        clickAll = true
        clickFirstOnly = false
        clickDelayMs = delayBetweenMs.coerceAtLeast(0L)
        return this
    }
}
