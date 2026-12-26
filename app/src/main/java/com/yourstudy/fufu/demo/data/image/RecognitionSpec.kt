package com.yourstudy.fufu.demo.data.image

import android.graphics.Rect
import org.opencv.core.Point

/** 相对坐标矩形：left/top/width/height 均为截图尺寸的 0..1 分数，跨分辨率稳定（B1 识别规格层） */
data class RelativeRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
) {
    companion object {
        /** 按 720x1280 基准分辨率像素矩形构建相对 ROI（自动裁剪到 [0, 1]）。 */
        fun fromBase720(x: Int, y: Int, w: Int, h: Int): RelativeRect {
            val left = (x / CoordinateMapper.BASE_WIDTH).coerceIn(0f, 1f)
            val top = (y / CoordinateMapper.BASE_HEIGHT).coerceIn(0f, 1f)
            val width = (w.coerceAtLeast(0) / CoordinateMapper.BASE_WIDTH).coerceIn(0f, 1f - left)
            val height = (h.coerceAtLeast(0) / CoordinateMapper.BASE_HEIGHT).coerceIn(0f, 1f - top)
            return RelativeRect(left = left, top = top, width = width, height = height)
        }
    }

    /** 转像素矩形并钳制到画幅内；保证宽高至少 1px */
    fun toPixels(srcW: Int, srcH: Int): Rect {
        val l = (left * srcW).toInt().coerceIn(0, (srcW - 1).coerceAtLeast(0))
        val t = (top * srcH).toInt().coerceIn(0, (srcH - 1).coerceAtLeast(0))
        val r = ((left + width) * srcW).toInt().coerceIn(l + 1, srcW)
        val b = ((top + height) * srcH).toInt().coerceIn(t + 1, srcH)
        return Rect(l, t, r, b)
    }
}

/**
 * 声明式识别规格：模板 + 阈值 + 可选 ROI。
 * 阈值/ROI 只在规格里改，不散落在脚本调用点（B1）。
 */
/** 模板匹配算子，兼容掩码与非掩码路径。 */
enum class MatchMethod {
    CCOEFF_NORMED,
    CCORR_NORMED,
    SQDIFF_NORMED
}

data class RecognitionSpec(
    val templateName: String,
    val threshold: Double = 0.8,
    val roi: RelativeRect? = null,
    val method: MatchMethod = MatchMethod.CCOEFF_NORMED,
    val useMask: Boolean = false,
    val maxMatches: Int = 1,
    val iouThreshold: Double = 0.5
)

/** 一次匹配结果：中心点（设备像素）、模板矩形（设备像素）、归一化分数（默认委托实现时可能为 NaN） */
data class MatchResult(
    val center: Point,
    val rect: Rect,
    val score: Float
)
