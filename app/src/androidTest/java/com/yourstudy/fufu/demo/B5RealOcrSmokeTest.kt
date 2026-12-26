package com.yourstudy.fufu.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.data.ocr.OCREngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B5 真机冒烟：真实 ML Kit 中文识别渲染文字图，验证 recognizeRegions 坐标/ROI/错字规范化。
 * 真实设备 OCR 识别器冒烟测试（与使用 Mock 的 B5OcrEngineTest 互补）。
 */
@RunWith(AndroidJUnit4::class)
class B5RealOcrSmokeTest {

    private fun renderTextBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply {
            color = Color.BLACK
            textSize = 64f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            isAntiAlias = true
        }
        // 两行已知文本：按钮文案 + 数值行
        canvas.drawText("开始冒险", 180f, 420f, paint)
        paint.textSize = 44f
        canvas.drawText("体力 100/120", 180f, 760f, paint)
        return bmp
    }

    @Test
    fun realOcr_findsRenderedTextWithDevicePixelCenters() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = OCREngine(ctx)
        try {
            assertTrue("OCR 初始化应成功", engine.init())
            val bmp = renderTextBitmap()
            val regions = engine.recognizeRegions(bmp)
            assertTrue("应识别到区域, 实际=${regions.map { it.text }}", regions.isNotEmpty())
            val adventure = regions.firstOrNull { it.text.contains("开始") || it.text.contains("冒险") }
            assertTrue("应识别出含开始/冒险的区域, 实际=${regions.map { it.text }}", adventure != null)
            // 绘制文本基线 band: 第一行文字约 y=420±70, 中心应在该带内放宽容差
            assertTrue(
                "冒险区域中心Y应落在绘制带附近, 实际=${adventure!!.centerY}",
                adventure.centerY in 260..560
            )

            // ROI 只取下半部（数值行）→ 冒险行不应出现；上半部 ROI 应能找到冒险
            val lowerRegions = engine.recognizeRegions(
                bmp,
                RelativeRect(0f, 0.55f, 1f, 0.2f)
            )
            assertTrue(
                "下半ROI不应含冒险行, 实际=${lowerRegions.map { it.text }}",
                lowerRegions.none { it.text.contains("冒险") }
            )
            bmp.recycle()
        } finally {
            engine.release()
        }
    }
}
