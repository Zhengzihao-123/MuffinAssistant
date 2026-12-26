package com.yourstudy.fufu.demo.data.image

import android.graphics.Bitmap
import android.util.Log
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 预计算模板载体：提前完成 RGBA -> 灰度转换、透明/色键掩码抽取与目标分辨率等比缩放。
 * 所有原生 Mat 由 [PreparedTemplateCache] 或调用方在单帧/任务结束后统一 release。
 */
class PreparedTemplate(
    val key: String,
    val templateName: String,
    val scale: Float,
    val grayMat: Mat,
    val maskMat: Mat?
) {
    val width: Int get() = grayMat.cols()
    val height: Int get() = grayMat.rows()
    val hasMask: Boolean get() = maskMat != null && !maskMat.empty()

    @Volatile
    var isReleased: Boolean = false
        private set

    fun release() {
        if (isReleased) return
        isReleased = true
        runCatching { maskMat?.release() }
        runCatching { grayMat.release() }
    }

    companion object {
        private const val TAG = "PreparedTemplate"

        /** 基准宽度允许 +/-1% 容差，在 720 基准上零 resize 分配开销。 */
        fun normalizeScale(rawScale: Float): Float =
            if (abs(rawScale - 1f) <= 0.01f) 1f else rawScale.coerceIn(0.3f, 3.0f)

        fun buildCacheKey(
            templateName: String,
            actualWidth: Int,
            wantMask: Boolean,
            chromaKeyColor: Int? = null
        ): String {
            val scale = normalizeScale(CoordinateMapper.assetScale(actualWidth))
            val bucket = (scale * 100f).roundToInt()
            return "$templateName|$bucket|$wantMask|${chromaKeyColor ?: 0}"
        }

        /**
         * 从模板 [Bitmap] 生成预计算灰度/掩码 Mat。若位图已回收或异常返回 null。
         */
        fun fromBitmap(
            templateName: String,
            bitmap: Bitmap,
            actualWidth: Int = CoordinateMapper.BASE_WIDTH.toInt(),
            wantMask: Boolean = false,
            chromaKeyColor: Int? = null
        ): PreparedTemplate? {
            if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
                return null
            }
            val scale = normalizeScale(CoordinateMapper.assetScale(actualWidth))
            val rgbaMat = Mat()
            var grayMat = Mat()
            var maskMat: Mat? = null
            var alphaMat: Mat? = null
            var rgbMat: Mat? = null
            var diffMat: Mat? = null
            try {
                Utils.bitmapToMat(bitmap, rgbaMat)
                Imgproc.cvtColor(rgbaMat, grayMat, Imgproc.COLOR_RGBA2GRAY)

                if (wantMask) {
                    maskMat = buildMask(rgbaMat, bitmap, chromaKeyColor) { a, rgb, diff ->
                        alphaMat = a
                        rgbMat = rgb
                        diffMat = diff
                    }
                }

                if (scale != 1f) {
                    val dstW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
                    val dstH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
                    val resizedGray = Mat()
                    val interp = if (scale < 1f) Imgproc.INTER_AREA else Imgproc.INTER_LINEAR
                    Imgproc.resize(grayMat, resizedGray, Size(dstW.toDouble(), dstH.toDouble()), 0.0, 0.0, interp)
                    grayMat.release()
                    grayMat = resizedGray

                    val currentMask = maskMat
                    if (currentMask != null) {
                        val resizedMask = Mat()
                        Imgproc.resize(currentMask, resizedMask, Size(dstW.toDouble(), dstH.toDouble()), 0.0, 0.0, Imgproc.INTER_NEAREST)
                        currentMask.release()
                        if (Core.countNonZero(resizedMask) >= 8) {
                            maskMat = resizedMask
                        } else {
                            resizedMask.release()
                            maskMat = null
                        }
                    }
                }

                val key = buildCacheKey(templateName, actualWidth, wantMask, chromaKeyColor)
                val outGray = grayMat
                val outMask = maskMat
                // 所有权转移给返回值，防止 finally 误释放
                grayMat = Mat()
                maskMat = null
                return PreparedTemplate(
                    key = key,
                    templateName = templateName,
                    scale = scale,
                    grayMat = outGray,
                    maskMat = outMask
                )
            } catch (t: Throwable) {
                Log.w(TAG, "预计算模板失败 $templateName: ${t.message}")
                return null
            } finally {
                runCatching { diffMat?.release() }
                runCatching { rgbMat?.release() }
                runCatching { alphaMat?.release() }
                runCatching { maskMat?.release() }
                runCatching { grayMat.release() }
                runCatching { rgbaMat.release() }
            }
        }

        private inline fun buildMask(
            rgbaMat: Mat,
            bitmap: Bitmap,
            chromaKeyColor: Int?,
            onTempMats: (alpha: Mat?, rgb: Mat?, diff: Mat?) -> Unit
        ): Mat? {
            val totalPixels = rgbaMat.rows() * rgbaMat.cols()
            if (totalPixels <= 0) return null

            if (chromaKeyColor != null) {
                val rgb = Mat()
                val mask = Mat(rgbaMat.rows(), rgbaMat.cols(), CvType.CV_8UC1)
                onTempMats(null, rgb, null)
                Imgproc.cvtColor(rgbaMat, rgb, Imgproc.COLOR_RGBA2RGB)
                val r = (chromaKeyColor shr 16) and 0xFF
                val g = (chromaKeyColor shr 8) and 0xFF
                val b = chromaKeyColor and 0xFF
                val lower = Scalar((r - 12).coerceAtLeast(0).toDouble(), (g - 12).coerceAtLeast(0).toDouble(), (b - 12).coerceAtLeast(0).toDouble())
                val upper = Scalar((r + 12).coerceAtMost(255).toDouble(), (g + 12).coerceAtMost(255).toDouble(), (b + 12).coerceAtMost(255).toDouble())
                val bgMask = Mat()
                onTempMats(null, rgb, bgMask)
                Core.inRange(rgb, lower, upper, bgMask)
                Core.bitwise_not(bgMask, mask)
                val fgCount = Core.countNonZero(mask)
                if (fgCount in 16 until totalPixels) {
                    return mask
                }
                mask.release()
                return null
            }

            if (bitmap.hasAlpha() && rgbaMat.channels() >= 4) {
                val alpha = Mat()
                val mask = Mat()
                onTempMats(alpha, null, null)
                Core.extractChannel(rgbaMat, alpha, 3)
                Imgproc.threshold(alpha, mask, 127.0, 255.0, Imgproc.THRESH_BINARY)
                val fgCount = Core.countNonZero(mask)
                // 全不透明或全透明（有效前景过少）均无需掩码路径
                if (fgCount in 16 until totalPixels) {
                    return mask
                }
                mask.release()
            }
            return null
        }
    }
}

/**
 * 缓存命中统计快照，供单次运行结束性能汇总使用。
 */
data class TemplateCacheStats(
    val hits: Int,
    val misses: Int,
    val evictions: Int,
    val size: Int
) {
    val hitRate: Double
        get() {
            val total = hits + misses
            return if (total <= 0) 0.0 else hits.toDouble() / total.toDouble()
        }
}

/**
 * 预计算模板有界 LRU 缓存。淘汰或清理时同步释放原生 Mat，杜绝 Native 内存泄漏。
 */
class PreparedTemplateCache(private val maxEntries: Int = 48) {

    private var hits = 0
    private var misses = 0
    private var evictions = 0

    private val lru = object : LinkedHashMap<String, PreparedTemplate>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PreparedTemplate>?): Boolean {
            if (size <= maxEntries) return false
            eldest?.value?.release()
            evictions++
            return true
        }
    }

    @Synchronized
    fun getOrPrepare(
        templateName: String,
        templateBitmap: Bitmap,
        actualWidth: Int = CoordinateMapper.BASE_WIDTH.toInt(),
        wantMask: Boolean = false,
        chromaKeyColor: Int? = null
    ): PreparedTemplate? {
        val key = PreparedTemplate.buildCacheKey(templateName, actualWidth, wantMask, chromaKeyColor)
        val cached = lru[key]
        if (cached != null && !cached.isReleased) {
            hits++
            return cached
        }
        misses++
        val prepared = PreparedTemplate.fromBitmap(
            templateName = templateName,
            bitmap = templateBitmap,
            actualWidth = actualWidth,
            wantMask = wantMask,
            chromaKeyColor = chromaKeyColor
        ) ?: return null
        lru.remove(key)?.release()
        lru[key] = prepared
        return prepared
    }

    @Synchronized
    fun stats(): TemplateCacheStats = TemplateCacheStats(
        hits = hits,
        misses = misses,
        evictions = evictions,
        size = lru.size
    )

    @Synchronized
    fun resetStats() {
        hits = 0
        misses = 0
        evictions = 0
    }

    @Synchronized
    fun clear() {
        lru.values.forEach { it.release() }
        lru.clear()
    }
}

/**
 * 单帧灰度图共享容器：在同一 [ScriptEngine] frameSnapshot 或 [PageDetector] 判定周期内
 * 只对屏幕快照执行一次 RGBA -> GRAY 转换。
 */
class GrayFrame private constructor(
    val width: Int,
    val height: Int,
    val grayMat: Mat
) {
    @Volatile
    var isReleased: Boolean = false
        private set

    fun release() {
        if (isReleased) return
        isReleased = true
        runCatching { grayMat.release() }
    }

    companion object {
        private const val TAG = "GrayFrame"

        fun fromBitmap(source: Bitmap): GrayFrame? {
            if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
            val rgbaMat = Mat()
            var grayMat = Mat()
            return try {
                Utils.bitmapToMat(source, rgbaMat)
                Imgproc.cvtColor(rgbaMat, grayMat, Imgproc.COLOR_RGBA2GRAY)
                val out = GrayFrame(width = source.width, height = source.height, grayMat = grayMat)
                grayMat = Mat()
                out
            } catch (t: Throwable) {
                Log.w(TAG, "构建 GrayFrame 失败: ${t.message}")
                null
            } finally {
                runCatching { grayMat.release() }
                runCatching { rgbaMat.release() }
            }
        }
    }
}
