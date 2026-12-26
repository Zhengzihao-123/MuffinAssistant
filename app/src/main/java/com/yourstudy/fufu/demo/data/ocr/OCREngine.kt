package com.yourstudy.fufu.demo.data.ocr

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.yourstudy.fufu.demo.data.image.RelativeRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/**
 * OCR 引擎（Google ML Kit 中文识别）
 *
 * 优势（相对 Tesseract4Android）：
 * - Google 官方维护
 * - 模型内置，无需下载训练数据
 * - 中文识别率更高
 * - API 更简洁
 *
 * 使用方式：
 * 1. init() 幂等线程安全初始化（recognize / recognizeRegions 未初始化时亦会自动初始化）
 * 2. recognize(bitmap) 识别全文，或 recognizeRegions(bitmap, roi) 识别带坐标与分数的区域
 * 3. release() 释放
 */
class OCREngine(private val context: Context) {

    // 中文识别器（用 Google 中文模型）
    private val recognizer = TextRecognition.getClient(
        ChineseTextRecognizerOptions.Builder().build()
    )

    private val initMutex = Mutex()

    @Volatile
    private var initialized = false

    @Volatile
    private var closed = false

    /**
     * 幂等、线程安全初始化（已释放后返回 false）。
     */
    suspend fun init(): Boolean {
        if (closed) return false
        if (initialized) return true
        return initMutex.withLock {
            if (closed) return@withLock false
            initialized = true
            true
        }
    }

    /**
     * 识别图片中的全文文字（未初始化时自动初始化；已释放时返回哨兵提示）。
     */
    suspend fun recognize(bitmap: Bitmap): String = withContext(Dispatchers.Default) {
        if (closed || !init()) {
            return@withContext "[OCR 未初始化]"
        }
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return@withContext "[OCR 识别异常: 位图无效或已回收]"
        }

        try {
            val visionText = processBitmap(bitmap)
            visionText.text.trim().ifEmpty { "[未识别到文字]" }
        } catch (e: Exception) {
            e.printStackTrace()
            "[OCR 识别异常: ${e.message}]"
        }
    }

    /**
     * ROI 区域文字识别（B5）：
     * - 按 roi 裁剪子图并在 finally 中仅回收裁剪副本（绝不回收调用方传入的 bitmap）
     * - 将 ML Kit 行包围盒平移回全画幅设备像素坐标并规范化错字
     */
    suspend fun recognizeRegions(
        bitmap: Bitmap,
        roi: RelativeRect? = null,
        replacements: Map<String, String> = DEFAULT_OCR_REPLACEMENTS
    ): List<OcrTextRegion> = withContext(Dispatchers.Default) {
        if (closed || !init()) {
            return@withContext emptyList()
        }
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return@withContext emptyList()
        }

        val roiPx = roi?.toPixels(bitmap.width, bitmap.height)
        if (roiPx != null && (roiPx.width() <= 0 || roiPx.height() <= 0)) {
            return@withContext emptyList()
        }

        val cropRect = roiPx?.takeIf {
            it.left != 0 || it.top != 0 || it.width() != bitmap.width || it.height() != bitmap.height
        }
        var cropped: Bitmap? = null
        var scaled: Bitmap? = null
        try {
            val targetBitmap = if (cropRect != null) {
                Bitmap.createBitmap(bitmap, cropRect.left, cropRect.top, cropRect.width(), cropRect.height()).also {
                    // Android 对全画幅无矩阵裁剪可能直接返回原引用，必须避免误回收调用方位图
                    if (it !== bitmap) cropped = it
                }
            } else {
                bitmap
            }

            if (isMostlySolidBitmap(targetBitmap)) {
                android.util.Log.d(
                    "OCREngine",
                    "跳过纯色 ROI OCR roi=${targetBitmap.width}x${targetBitmap.height}"
                )
                return@withContext emptyList()
            }

            // ML Kit 对矮小裁剪区（如 88×36 单字星钻价格、85px 按钮副标题）经常漏识别，轻量放大并还原坐标
            val ocrScale = when {
                cropRect != null && (targetBitmap.width < 140 || targetBitmap.height < 96) &&
                    targetBitmap.width * 3 <= 1440 && targetBitmap.height * 3 <= 1440 -> 3f
                cropRect != null && (targetBitmap.width < 260 || targetBitmap.height < 140) &&
                    targetBitmap.width * 2 <= 1440 && targetBitmap.height * 2 <= 1440 -> 2f
                else -> 1f
            }
            val padPx = if (ocrScale > 1f) 24 else 0
            val ocrBitmap = if (ocrScale > 1f) {
                val sw = (targetBitmap.width * ocrScale).roundToInt().coerceAtLeast(1)
                val sh = (targetBitmap.height * ocrScale).roundToInt().coerceAtLeast(1)
                val scaledRaw = Bitmap.createScaledBitmap(targetBitmap, sw, sh, true)
                val padded = Bitmap.createBitmap(sw + padPx * 2, sh + padPx * 2, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(padded)
                canvas.drawColor(targetBitmap.getPixel(0, 0))
                canvas.drawBitmap(scaledRaw, padPx.toFloat(), padPx.toFloat(), null)
                if (scaledRaw !== targetBitmap && scaledRaw !== bitmap && !scaledRaw.isRecycled) {
                    scaledRaw.recycle()
                }
                padded.also {
                    if (it !== targetBitmap && it !== bitmap) scaled = it
                }
            } else {
                targetBitmap
            }

            val startNs = System.nanoTime()
            val visionText = processBitmap(ocrBitmap)
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            val offsetX = roiPx?.left ?: 0
            val offsetY = roiPx?.top ?: 0

            val regions = buildList {
                for (block in visionText.textBlocks) {
                    for (line in block.lines) {
                        val box = line.boundingBox ?: continue
                        val rawText = line.text
                        val normalized = normalizeOcrText(rawText, replacements)
                        if (normalized.isEmpty()) continue

                        val translated = translateOcrBounds(
                            localLeft = ((box.left - padPx) / ocrScale).roundToInt().coerceIn(0, targetBitmap.width),
                            localTop = ((box.top - padPx) / ocrScale).roundToInt().coerceIn(0, targetBitmap.height),
                            localRight = ((box.right - padPx) / ocrScale).roundToInt().coerceIn(0, targetBitmap.width),
                            localBottom = ((box.bottom - padPx) / ocrScale).roundToInt().coerceIn(0, targetBitmap.height),
                            offsetX = offsetX,
                            offsetY = offsetY
                        )
                        add(
                            OcrTextRegion(
                                text = normalized,
                                rawText = rawText,
                                left = translated.left,
                                top = translated.top,
                                right = translated.right,
                                bottom = translated.bottom,
                                centerX = translated.centerX,
                                centerY = translated.centerY,
                                score = resolveLineConfidence(line)
                            )
                        )
                    }
                }
            }.sortedWith(compareBy({ it.top }, { it.left }))
            android.util.Log.d(
                "OCREngine",
                "recognizeRegions roi=${targetBitmap.width}x${targetBitmap.height} scale=$ocrScale lines=${regions.size} elapsedMs=$elapsedMs"
            )
            regions
        } catch (e: Exception) {
            android.util.Log.w("OCREngine", "区域 OCR 识别异常: ${e.message}")
            emptyList()
        } finally {
            scaled?.let {
                if (it !== bitmap && !it.isRecycled) it.recycle()
            }
            cropped?.let {
                if (it !== bitmap && !it.isRecycled) it.recycle()
            }
        }
    }

    private suspend fun processBitmap(bitmap: Bitmap): Text {
        val image = InputImage.fromBitmap(bitmap, 0)
        return suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    if (cont.isActive) cont.resume(visionText)
                }
                .addOnFailureListener { e ->
                    if (cont.isActive) cont.resumeWithException(e)
                }
                .addOnCanceledListener {
                    if (cont.isActive) cont.cancel()
                }
        }
    }

    private fun resolveLineConfidence(line: Text.Line): Float {
        val lineConf = line.confidence
        if (!lineConf.isNaN() && lineConf > 0f && lineConf <= 1f) {
            return lineConf
        }
        val elemConfs = line.elements
            .map { it.confidence }
            .filter { !it.isNaN() && it > 0f && it <= 1f }
        if (elemConfs.isNotEmpty()) {
            return elemConfs.average().toFloat().coerceIn(0f, 1f)
        }
        return 1.0f
    }

    /** 抽样计算局部 ROI 灰度标准差，纯黑/纯白加载过渡区直接跳过 ML Kit 推理 */
    private fun isMostlySolidBitmap(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return true
        val stepX = (w / 14).coerceIn(1, 23)
        val stepY = (h / 14).coerceIn(1, 23)
        var sum = 0.0
        var sum2 = 0.0
        var minG = 255.0
        var maxG = 0.0
        var n = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val c = bitmap.getPixel(x, y)
                val g = ((c shr 16 and 0xFF) + (c shr 8 and 0xFF) + (c and 0xFF)) / 3.0
                if (g < minG) minG = g
                if (g > maxG) maxG = g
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
        return kotlin.math.sqrt(variance) < 3.0 && (maxG - minG) < 12.0
    }

    fun release() {
        if (closed) return
        closed = true
        // 先停收新任务再关闭：closed=true 后新的 recognize()/recognizeRegions() 直接短路返回，
        // 在途调用走失败回调或异常兜底，避免对已关闭识别器再 process()
        initialized = false
        try { recognizer.close() } catch (e: Exception) { e.printStackTrace() }
    }
}
