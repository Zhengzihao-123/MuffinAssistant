package com.yourstudy.fufu.demo.data.image

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.Point
import org.opencv.imgproc.Imgproc
import kotlin.math.sqrt

/**
 * 找图 / 找色 引擎
 *
 * 封装 OpenCV 的核心功能：
 * - 模板匹配（找图）
 * - 颜色匹配（找色）
 *
 * 优势：原 APK 用 libtinyCnn.so 做特征匹配，我们用 OpenCV 的
 * matchTemplate 替代，更成熟稳定。
 */
class ImageFinder(private val context: Context) {

    init {
        // OpenCV 初始化（应用启动时调用一次）
        if (!OpenCVLoader.initLocal()) {
            error("OpenCV 初始化失败")
        }
    }

    /**
     * 找图：在 source 中查找 template 的位置
     *
     * @param source 大图（屏幕截图）
     * @param template 小图（要找的按钮/图标）
     * @param threshold 匹配度阈值（0.0~1.0），建议 0.7~0.9
     * @return 找到的位置中心点，未找到返回 null
     */
    fun findImage(
        source: Bitmap,
        template: Bitmap,
        threshold: Double = 0.8
    ): Point? = findImageMatch(source, template, threshold)?.center

    /**
     * 带 ROI 与分数的找图（B1）：roi 为空时全屏匹配；模板大于搜索区按未命中处理。
     */
    fun findImageMatch(
        source: Bitmap,
        template: Bitmap,
        threshold: Double = 0.8,
        roi: RelativeRect? = null
    ): MatchResult? = findImageMatches(
        source = source,
        template = template,
        spec = RecognitionSpec(templateName = "", threshold = threshold, roi = roi)
    ).firstOrNull()

    /**
     * 按完整识别规格与可选预计算模板 / 单帧灰度缓存执行单目标匹配。
     */
    fun findImageMatch(
        source: Bitmap,
        template: Bitmap,
        spec: RecognitionSpec,
        preparedTemplate: PreparedTemplate? = null,
        grayFrame: GrayFrame? = null
    ): MatchResult? = findImageMatches(
        source = source,
        template = template,
        spec = spec.copy(maxMatches = 1),
        preparedTemplate = preparedTemplate,
        grayFrame = grayFrame
    ).firstOrNull()

    /**
     * 多目标模板匹配（支持 ROI 先裁、预计算灰度/掩码缓存、单帧 GrayFrame 复用及 NMS 去重）。
     */
    fun findImageMatches(
        source: Bitmap,
        template: Bitmap,
        spec: RecognitionSpec,
        preparedTemplate: PreparedTemplate? = null,
        grayFrame: GrayFrame? = null
    ): List<MatchResult> {
        if (source.isRecycled) {
            Log.w(TAG, "跳过匹配(源图已回收)")
            return emptyList()
        }
        val activePrepared = preparedTemplate?.takeIf { !it.isReleased }
        if (activePrepared == null && template.isRecycled) {
            Log.w(TAG, "跳过匹配(模板已回收): ${spec.templateName}")
            return emptyList()
        }
        return matchInternal(
            source = source,
            template = template,
            spec = spec,
            preparedTemplate = activePrepared,
            grayFrame = grayFrame?.takeIf { !it.isReleased }
        )
    }

    /**
     * 零额外 Bitmap 转换重载：直接基于预计算模板与共享 [GrayFrame] 匹配（供 PageDetector/frameSnapshot 使用）。
     */
    fun findImageMatches(
        grayFrame: GrayFrame,
        preparedTemplate: PreparedTemplate,
        spec: RecognitionSpec
    ): List<MatchResult> {
        if (grayFrame.isReleased || preparedTemplate.isReleased) return emptyList()
        return matchInternal(
            source = null,
            template = null,
            spec = spec,
            preparedTemplate = preparedTemplate,
            grayFrame = grayFrame
        )
    }

    private fun matchInternal(
        source: Bitmap?,
        template: Bitmap?,
        spec: RecognitionSpec,
        preparedTemplate: PreparedTemplate?,
        grayFrame: GrayFrame?
    ): List<MatchResult> {
        val srcW = grayFrame?.width ?: source?.width ?: return emptyList()
        val srcH = grayFrame?.height ?: source?.height ?: return emptyList()
        if (srcW <= 0 || srcH <= 0 || spec.maxMatches <= 0) return emptyList()

        val roiPx = spec.roi?.toPixels(srcW, srcH)
        if (roiPx != null && (roiPx.width() <= 0 || roiPx.height() <= 0)) {
            return emptyList()
        }
        val originX = roiPx?.left ?: 0
        val originY = roiPx?.top ?: 0
        val searchW = roiPx?.width() ?: srcW
        val searchH = roiPx?.height() ?: srcH

        val effectiveUseMask = if (spec.useMask && spec.method == MatchMethod.CCOEFF_NORMED) {
            Log.w(TAG, "CCOEFF_NORMED 不走掩码分支，自动安全降级为无掩码匹配: ${spec.templateName}")
            false
        } else {
            spec.useMask
        }

        // 先对搜索区域（ROI 优先）做轻量像素方差守卫，黑屏/纯色过渡帧在任何 Mat 分配之前短路返回
        if (source != null && !source.isRecycled && isSolidRegionBitmap(source, originX, originY, searchW, searchH)) {
            return emptyList()
        }

        var ownedPrepared: PreparedTemplate? = null
        var ownedSrcRgba: Mat? = null
        var ownedSrcGray: Mat? = null
        var ownedRoiMat: Mat? = null
        var croppedBitmap: Bitmap? = null
        val result = Mat()
        try {
            val activePrepared = preparedTemplate ?: run {
                val tplBmp = template ?: return emptyList()
                val created = PreparedTemplate.fromBitmap(
                    templateName = spec.templateName,
                    bitmap = tplBmp,
                    actualWidth = srcW,
                    wantMask = effectiveUseMask
                ) ?: return emptyList()
                ownedPrepared = created
                created
            }

            val tplW = activePrepared.width
            val tplH = activePrepared.height
            if (tplW <= 0 || tplH <= 0 || tplW > searchW || tplH > searchH) {
                Log.w(TAG, "跳过匹配(模板大于搜索区): template=${tplW}x${tplH} search=${searchW}x${searchH}")
                return emptyList()
            }

            val srcToMatch: Mat = if (grayFrame != null && !grayFrame.isReleased) {
                if (roiPx != null) {
                    val sub = grayFrame.grayMat.submat(
                        org.opencv.core.Rect(originX, originY, searchW, searchH)
                    )
                    ownedRoiMat = sub
                    sub
                } else {
                    grayFrame.grayMat
                }
            } else {
                val srcBmp = source ?: return emptyList()
                val needCrop = roiPx != null && (
                    originX > 0 || originY > 0 || searchW < srcBmp.width || searchH < srcBmp.height
                )
                val targetBmp = if (needCrop) {
                    val cropped = Bitmap.createBitmap(srcBmp, originX, originY, searchW, searchH)
                    croppedBitmap = cropped
                    cropped
                } else {
                    srcBmp
                }
                val rgba = Mat()
                val gray = Mat()
                ownedSrcRgba = rgba
                ownedSrcGray = gray
                Utils.bitmapToMat(targetBmp, rgba)
                Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
                rgba.release()
                ownedSrcRgba = null
                croppedBitmap?.let {
                    if (!it.isRecycled) it.recycle()
                    croppedBitmap = null
                }
                gray
            }

            // 纯 GrayFrame 路径（未传 Bitmap）补充 C++ 方差守卫
            if (source == null && isSolidGrayMat(srcToMatch)) {
                return emptyList()
            }

            val cvMethod = when (spec.method) {
                MatchMethod.CCOEFF_NORMED -> Imgproc.TM_CCOEFF_NORMED
                MatchMethod.CCORR_NORMED -> Imgproc.TM_CCORR_NORMED
                MatchMethod.SQDIFF_NORMED -> Imgproc.TM_SQDIFF_NORMED
            }
            val mask = if (effectiveUseMask) activePrepared.maskMat?.takeIf { !it.empty() } else null
            if (mask != null) {
                Imgproc.matchTemplate(srcToMatch, activePrepared.grayMat, result, cvMethod, mask)
            } else {
                Imgproc.matchTemplate(srcToMatch, activePrepared.grayMat, result, cvMethod)
            }

            if (result.empty() || result.rows() <= 0 || result.cols() <= 0) {
                return emptyList()
            }

            if (spec.maxMatches <= 1) {
                val mmr = Core.minMaxLoc(result)
                val rawVal = if (spec.method == MatchMethod.SQDIFF_NORMED) mmr.minVal else mmr.maxVal
                val loc = if (spec.method == MatchMethod.SQDIFF_NORMED) mmr.minLoc else mmr.maxLoc
                val score = normalizeTemplateScore(rawVal.toFloat(), spec.method)
                val left = originX + loc.x.toInt()
                val top = originY + loc.y.toInt()
                return if (score.isFinite() && score >= spec.threshold) {
                    listOf(
                        MatchResult(
                            center = Point(left + tplW / 2.0, top + tplH / 2.0),
                            rect = android.graphics.Rect(left, top, left + tplW, top + tplH),
                            score = score
                        )
                    )
                } else {
                    Log.w(
                        TAG,
                        "未命中 best=%.3f thr=%.2f @(%d,%d) 模板=%dx%d method=%s".format(
                            score, spec.threshold, left, top, tplW, tplH, spec.method
                        )
                    )
                    emptyList()
                }
            }

            val total = result.rows() * result.cols()
            val buf = FloatArray(total)
            result.get(0, 0, buf)
            val peaks = extractScoreCandidates(
                scores = buf,
                cols = result.cols(),
                rows = result.rows(),
                templateWidth = tplW,
                templateHeight = tplH,
                originX = originX,
                originY = originY,
                threshold = spec.threshold,
                method = spec.method,
                maxMatches = spec.maxMatches,
                iouThreshold = spec.iouThreshold
            )
            return peaks.map { c ->
                MatchResult(
                    center = Point(c.left + c.width / 2.0, c.top + c.height / 2.0),
                    rect = android.graphics.Rect(c.left, c.top, c.right, c.bottom),
                    score = c.score
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "matchTemplate 异常(${spec.templateName}): ${t.message}")
            return emptyList()
        } finally {
            runCatching { result.release() }
            runCatching { ownedRoiMat?.release() }
            runCatching { ownedSrcGray?.release() }
            runCatching { ownedSrcRgba?.release() }
            runCatching { croppedBitmap?.let { if (!it.isRecycled) it.recycle() } }
            runCatching { ownedPrepared?.release() }
        }
    }

    private fun isSolidRegionBitmap(
        source: Bitmap,
        originX: Int,
        originY: Int,
        regionW: Int,
        regionH: Int
    ): Boolean {
        val xEnd = (originX + regionW).coerceAtMost(source.width)
        val yEnd = (originY + regionH).coerceAtMost(source.height)
        val xStart = originX.coerceIn(0, xEnd)
        val yStart = originY.coerceIn(0, yEnd)
        val spanW = xEnd - xStart
        val spanH = yEnd - yStart
        if (spanW <= 0 || spanH <= 0) return true

        val stepX = (spanW / 14).coerceIn(1, 23)
        val stepY = (spanH / 14).coerceIn(1, 23)
        var sum = 0.0
        var sum2 = 0.0
        var minG = 255.0
        var maxG = 0.0
        var n = 0
        var y = yStart
        while (y < yEnd) {
            var x = xStart
            while (x < xEnd) {
                val c = source.getPixel(x, y)
                val g = ((c shr 16 and 0xFF) + (c shr 8 and 0xFF) + (c and 0xFF)) / 3.0
                if (g < minG) minG = g
                if (g > maxG) maxG = g
                // 单一高亮小图标落在纯色大 ROI 内时仍应允许进入模板匹配
                if (maxG - minG >= 18.0) return false
                sum += g
                sum2 += g * g
                n++
                x += stepX
            }
            y += stepY
        }
        if (n <= 1) return false
        val mean = sum / n
        val variance = (sum2 / n - mean * mean).coerceAtLeast(0.0)
        return sqrt(variance) < 3.0 && (maxG - minG) < 12.0
    }

    private fun isSolidGrayMat(grayMat: Mat): Boolean {
        val mean = MatOfDouble()
        val stddev = MatOfDouble()
        return try {
            Core.meanStdDev(grayMat, mean, stddev)
            val stdArr = stddev.toArray()
            stdArr.isEmpty() || stdArr[0] < 2.5
        } finally {
            runCatching { stddev.release() }
            runCatching { mean.release() }
        }
    }

    companion object {
        private const val TAG = "ImageFinder"
    }

    /**
     * 找色：在 source 中查找与 targetColor 接近的所有像素
     *
     * @param source 屏幕截图
     * @param targetColor 目标颜色，ARGB 格式（如 0xFFFF0000 是红色）
     * @param tolerance 颜色容忍度（0~255）
     * @return 找到的所有匹配点列表（最多返回前 100 个）
     */
    fun findColor(
        source: Bitmap,
        targetColor: Int,
        tolerance: Int = 30,
        roi: RelativeRect? = null
    ): List<Point> {
        val width = source.width
        val height = source.height
        // ROI 只缩小扫描范围，命中坐标仍是全图坐标（B1）
        val roiPx = roi?.toPixels(width, height)
        val xStart = roiPx?.left ?: 0
        val yStart = roiPx?.top ?: 0
        val xEnd = roiPx?.right ?: width
        val yEnd = roiPx?.bottom ?: height
        val points = mutableListOf<Point>()
        var scanned = 0

        android.util.Log.d(
            "ImageFinder",
            "findColor: 目标=0x${Integer.toHexString(targetColor)} tol=$tolerance 图=${width}x${height} step=8"
        )

        // 提取目标 RGB（ARGB 格式）
        val tr = (targetColor shr 16) and 0xFF
        val tg = (targetColor shr 8) and 0xFF
        val tb = targetColor and 0xFF

        // 步长（节省性能）
        val step = 8

        for (y in yStart until yEnd step step) {
            for (x in xStart until xEnd step step) {
                scanned++
                val pixel = source.getPixel(x, y)
                val pr = (pixel shr 16) and 0xFF
                val pg = (pixel shr 8) and 0xFF
                val pb = pixel and 0xFF

                // 颜色距离（Manhattan 距离）
                val dist = kotlin.math.abs(pr - tr) +
                           kotlin.math.abs(pg - tg) +
                           kotlin.math.abs(pb - tb)

                // 容忍度 × 3 是最大允许距离
                if (dist <= tolerance * 3) {
                    points.add(Point(x.toDouble(), y.toDouble()))
                    if (points.size >= 100) {
                        android.util.Log.d("ImageFinder", "findColor: 达到 100 上限提前返回")
                        return points
                    }
                }
            }
        }
        android.util.Log.d(
            "ImageFinder",
            "findColor: 扫描 $scanned 采样点, 匹配 ${points.size} 个" +
                (if (points.isNotEmpty()) " 首点=(${points[0].x.toInt()}, ${points[0].y.toInt()})" else "")
        )
        return points
    }

    /**
     * 找第一个匹配的颜色点
     */
    fun findFirstColor(
        source: Bitmap,
        targetColor: Int,
        tolerance: Int = 30
    ): Point? = findColor(source, targetColor, tolerance).firstOrNull()
}
