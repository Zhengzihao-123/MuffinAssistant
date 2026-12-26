package com.yourstudy.fufu.demo.script

import android.content.Context
import android.graphics.Bitmap
import com.yourstudy.fufu.demo.data.image.GrayFrame
import com.yourstudy.fufu.demo.data.image.ImageFinder as DataImageFinder
import com.yourstudy.fufu.demo.data.image.MatchMethod
import com.yourstudy.fufu.demo.data.image.MatchResult
import com.yourstudy.fufu.demo.data.image.PreparedTemplateCache
import com.yourstudy.fufu.demo.data.image.RecognitionSpec
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.data.image.TemplateCacheStats
import com.yourstudy.fufu.demo.data.input.AutoInputService
import com.yourstudy.fufu.demo.data.ocr.OCREngine
import com.yourstudy.fufu.demo.data.ocr.OcrTextRegion
import com.yourstudy.fufu.demo.data.screencap.ScreenCaptureHelper
import org.opencv.core.Point

/**
 * 真实现 - 包装你已有代码
 *
 * 这些类把你的现有功能适配到统一接口上
 */

// 真截图 —— 复用 ViewModel 已授权的 ScreenCaptureHelper（#5 修复：此前真实现模式从未 bind，capture 必失败）
class ScreenCaptureImpl(private val helper: ScreenCaptureHelper) : ScreenCapture {

    override suspend fun capture(): Bitmap {
        return helper.capture() ?: throw IllegalStateException("截图失败（未授权或未收到帧）")
    }

    override fun isReady(): Boolean = helper.isBound
}

// 真找图 - 包装你已实现的 ImageFinder（接入预计算灰度/掩码缓存与多目标 NMS）
class ImageFinderImpl(context: Context) : ImageFinder {
    private val finder = DataImageFinder(context)
    private val templateCache = PreparedTemplateCache(maxEntries = 48)

    override fun findImage(screenshot: Bitmap, template: Bitmap, threshold: Double): Point? {
        return finder.findImage(screenshot, template, threshold)
    }

    override fun findImageMatch(screenshot: Bitmap, template: Bitmap, threshold: Double, roi: RelativeRect?): MatchResult? {
        return finder.findImageMatch(screenshot, template, threshold, roi)
    }

    override fun findImageMatches(
        screenshot: Bitmap,
        template: Bitmap,
        spec: RecognitionSpec,
        grayFrame: GrayFrame?
    ): List<MatchResult> {
        val wantMask = spec.useMask && spec.method != MatchMethod.CCOEFF_NORMED
        val prepared = if (spec.templateName.isNotBlank()) {
            templateCache.getOrPrepare(
                templateName = spec.templateName,
                templateBitmap = template,
                actualWidth = screenshot.width,
                wantMask = wantMask
            )
        } else {
            null
        }
        return finder.findImageMatches(
            source = screenshot,
            template = template,
            spec = spec,
            preparedTemplate = prepared,
            grayFrame = grayFrame
        )
    }

    override fun openGrayFrame(screenshot: Bitmap): GrayFrame? = GrayFrame.fromBitmap(screenshot)

    override fun cacheStats(): TemplateCacheStats = templateCache.stats()

    override fun clearCache() {
        templateCache.clear()
        templateCache.resetStats()
    }

    override fun findColor(screenshot: Bitmap, targetColor: Int, tolerance: Int, roi: RelativeRect?): List<Point> {
        return finder.findColor(screenshot, targetColor, tolerance, roi)
    }

    override fun findFirstColor(screenshot: Bitmap, targetColor: Int, tolerance: Int): Point? {
        return finder.findFirstColor(screenshot, targetColor, tolerance)
    }
}

// 真点击 - 包装 AutoInputService
object InputSimulatorImpl : InputSimulator {
    override fun tap(x: Float, y: Float) {
        AutoInputService.tap(x, y)
    }

    override fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {
        AutoInputService.swipe(x1, y1, x2, y2)
    }

    override fun longPress(x: Float, y: Float, durationMs: Long) {
        AutoInputService.instance?.longPress(x, y, durationMs)
    }

    override fun inputText(text: String): Boolean = AutoInputService.inputText(text)

    override fun isReady(): Boolean = AutoInputService.isReady()
}

// 真 OCR - 包装你已实现的 OCREngine
class OCREngineImpl(private val engine: OCREngine) : OCR {
    // 传 Context 新建独立识别器；传 OCREngine 复用 VM 共享实例（释放只由 VM onCleared 负责）
    constructor(context: Context) : this(OCREngine(context))

    override suspend fun init(): Boolean = engine.init()

    override suspend fun recognize(bitmap: Bitmap): String {
        return engine.recognize(bitmap)
    }

    override suspend fun recognizeRegions(bitmap: Bitmap, roi: RelativeRect?): List<OcrTextRegion> {
        return engine.recognizeRegions(bitmap, roi)
    }
}
