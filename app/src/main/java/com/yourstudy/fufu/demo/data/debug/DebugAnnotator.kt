package com.yourstudy.fufu.demo.data.debug

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/**
 * 单条识别定位标注框（用于离线画框诊断与脚本调优验证）。
 */
data class DebugAnnotationBox(
    val label: String,
    val roiRect: Rect? = null,
    val hitRect: Rect? = null,
    val centerX: Int? = null,
    val centerY: Int? = null,
    val score: Float? = null,
    val hit: Boolean = hitRect != null
)

/**
 * 零平时开销调试画框器：
 * 只在终局失败或显式开启调试记录开关时，把 ROI、命中框、中心点与分数绘制到副本 PNG 落盘；
 * 正常静默挂机时零 Canvas / 浮窗开销。
 */
object DebugAnnotator {

    fun annotateCopy(source: Bitmap, boxes: List<DebugAnnotationBox>): Bitmap? {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
        val out = source.copy(Bitmap.Config.ARGB_8888, true) ?: return null
        if (boxes.isEmpty()) return out

        val canvas = Canvas(out)
        val roiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.rgb(33, 150, 243)
            strokeWidth = 3f
            pathEffect = DashPathEffect(floatArrayOf(12f, 6f), 0f)
        }
        val missRoiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.rgb(244, 67, 54)
            strokeWidth = 3f
            pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
        }
        val hitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.rgb(0, 220, 90)
            strokeWidth = 3.5f
        }
        val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.rgb(0, 255, 128)
            strokeWidth = 2.5f
        }
        val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(215, 211, 47, 47)
        }
        val hitBadgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(215, 46, 125, 50)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 22f
            isFakeBoldText = true
        }

        val fm = textPaint.fontMetrics
        val lineHeight = fm.descent - fm.ascent

        for (box in boxes) {
            box.roiRect?.let { r ->
                canvas.drawRect(r, if (box.hit) roiPaint else missRoiPaint)
            }
            box.hitRect?.let { hr ->
                canvas.drawRect(hr, hitPaint)
                val cx = (box.centerX ?: hr.centerX()).toFloat()
                val cy = (box.centerY ?: hr.centerY()).toFloat()
                canvas.drawLine(cx - 10f, cy, cx + 10f, cy, crossPaint)
                canvas.drawLine(cx, cy - 10f, cx, cy + 10f, crossPaint)
            } ?: run {
                if (box.centerX != null && box.centerY != null) {
                    val cx = box.centerX.toFloat()
                    val cy = box.centerY.toFloat()
                    canvas.drawLine(cx - 10f, cy, cx + 10f, cy, crossPaint)
                    canvas.drawLine(cx, cy - 10f, cx, cy + 10f, crossPaint)
                }
            }

            val anchorRect = box.hitRect ?: box.roiRect ?: continue
            val caption = buildString {
                append(box.label)
                if (box.score != null && box.score.isFinite()) {
                    append(" %.2f".format(box.score))
                } else if (!box.hit) {
                    append(" MISS")
                }
            }
            val textWidth = textPaint.measureText(caption)
            val padX = 8f
            val padY = 4f
            val bgW = textWidth + padX * 2
            val bgH = lineHeight + padY * 2
            val bgLeft = anchorRect.left.toFloat().coerceIn(0f, (out.width - bgW).coerceAtLeast(0f))
            val bgTop = (anchorRect.top - bgH - 2f).let { desired ->
                if (desired >= 0f) desired else anchorRect.top.toFloat().coerceIn(0f, (out.height - bgH).coerceAtLeast(0f))
            }
            val bgRect = RectF(bgLeft, bgTop, (bgLeft + bgW).coerceAtMost(out.width.toFloat()), (bgTop + bgH).coerceAtMost(out.height.toFloat()))
            canvas.drawRoundRect(bgRect, 6f, 6f, if (box.hit) hitBadgeBgPaint else badgeBgPaint)
            canvas.drawText(caption, bgRect.left + padX, bgRect.top + padY - fm.ascent, textPaint)
        }
        return out
    }

    /**
     * 在副本上画框并保存到 `debug/failures/` 或 `debug/hits/`，保存完成后立即回收副本。
     */
    fun saveAnnotated(
        context: Context,
        source: Bitmap,
        tag: String,
        boxes: List<DebugAnnotationBox>,
        isFailure: Boolean
    ): String? {
        val annotated = annotateCopy(source, boxes) ?: return null
        return try {
            FailureScreenshot.saveToSubDir(
                context = context,
                bitmap = annotated,
                subDir = if (isFailure) "failures" else "hits",
                prefix = if (isFailure) "fail_ann" else "hit_ann",
                tag = tag
            )
        } finally {
            if (annotated !== source && !annotated.isRecycled) {
                annotated.recycle()
            }
        }
    }
}
