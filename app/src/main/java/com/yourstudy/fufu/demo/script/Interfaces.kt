package com.yourstudy.fufu.demo.script

import android.graphics.Bitmap
import com.yourstudy.fufu.demo.data.image.GrayFrame
import com.yourstudy.fufu.demo.data.image.MatchResult
import com.yourstudy.fufu.demo.data.image.RecognitionSpec
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.data.image.TemplateCacheStats
import com.yourstudy.fufu.demo.data.ocr.OcrTextRegion
import org.opencv.core.Point

/**
 * 截图接口
 *
 * 默认实现：[ScreenCaptureImpl]（MediaProjection）
 */
interface ScreenCapture {
    // 返回位图副本归调用方所有（实现返回独立副本），用完可安全 recycle（P0-1 所有权约定）
    suspend fun capture(): Bitmap
    fun isReady(): Boolean
}

/**
 * 找图接口
 *
 * 默认实现：[ImageFinderImpl]（OpenCV matchTemplate）
 */
interface ImageFinder {
    fun findImage(screenshot: Bitmap, template: Bitmap, threshold: Double = 0.8): Point?

    /** 带 ROI 与分数的找图（B1）；默认实现退化为旧找图（矩形按中心点推算、分数为 NaN），真实现应覆写 */
    fun findImageMatch(screenshot: Bitmap, template: Bitmap, threshold: Double = 0.8, roi: RelativeRect? = null): MatchResult? =
        findImage(screenshot, template, threshold)?.let { p ->
            MatchResult(
                center = p,
                rect = android.graphics.Rect(
                    (p.x - template.width / 2.0).toInt(), (p.y - template.height / 2.0).toInt(),
                    (p.x + template.width / 2.0).toInt(), (p.y + template.height / 2.0).toInt()
                ),
                score = Float.NaN
            )
        }

    /** 多目标/掩码/单帧复用找图；默认退化为单目标 findImageMatch，兼容既有测试桩。 */
    fun findImageMatches(
        screenshot: Bitmap,
        template: Bitmap,
        spec: RecognitionSpec,
        grayFrame: GrayFrame? = null
    ): List<MatchResult> = listOfNotNull(
        findImageMatch(screenshot, template, spec.threshold, spec.roi)
    )

    /** 构建当前帧可复用的灰度容器；测试桩默认返回 null。 */
    fun openGrayFrame(screenshot: Bitmap): GrayFrame? = null

    fun cacheStats(): TemplateCacheStats? = null

    fun clearCache() {}

    fun findColor(screenshot: Bitmap, targetColor: Int, tolerance: Int = 30, roi: RelativeRect? = null): List<Point>
    fun findFirstColor(screenshot: Bitmap, targetColor: Int, tolerance: Int = 30): Point?
}

/**
 * 模拟输入接口
 *
 * 默认实现：[InputSimulatorImpl]（AccessibilityService）
 */
interface InputSimulator {
    fun tap(x: Float, y: Float)
    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 300)
    fun longPress(x: Float, y: Float, durationMs: Long = 800)
    /** B3：真实输入文本，成功返回 true，失败返回 false（由引擎如实告警并留证） */
    fun inputText(text: String): Boolean
    fun isReady(): Boolean
}

/**
 * OCR 接口
 *
 * 默认实现：[OCREngineImpl]（ML Kit）
 */
interface OCR {
    suspend fun recognize(bitmap: Bitmap): String
    suspend fun init(): Boolean

    /** ROI 区域文字识别（B5），返回全画幅设备像素坐标列表；默认空列表以兼容既有测试桩 */
    suspend fun recognizeRegions(bitmap: Bitmap, roi: RelativeRect? = null): List<OcrTextRegion> = emptyList()
}
