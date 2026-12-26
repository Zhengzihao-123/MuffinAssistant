package com.yourstudy.fufu.demo

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.data.ocr.OcrTextRegion
import com.yourstudy.fufu.demo.script.ImageFinderImpl
import com.yourstudy.fufu.demo.script.InputSimulator
import com.yourstudy.fufu.demo.script.OCR
import com.yourstudy.fufu.demo.script.ScreenCapture
import com.yourstudy.fufu.demo.script.ScriptEngine
import com.yourstudy.fufu.demo.script.script
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * B5 OCR 引擎与 Text DSL 集成测试（使用 Mock OCR，无需真机屏幕内容）：
 * - findText().click() 直接点击设备像素，严禁经 CoordinateMapper 二次缩放
 * - findText 未命中留存 FailureScreenshot
 * - waitForText(required=true) 超时留截图并中止脚本
 * - ifTextExists 分支执行并刷新 lastProgressAt
 * - ocrSnapshot 单帧多条件复用仅调用一次 screenCapture.capture()
 */
@RunWith(AndroidJUnit4::class)
class B5OcrEngineTest {

    private fun freshCapture(width: Int = 720, height: Int = 1280, onCapture: () -> Unit = {}): ScreenCapture =
        object : ScreenCapture {
            override suspend fun capture(): Bitmap {
                onCapture()
                return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                    eraseColor(Color.DKGRAY)
                }
            }

            override fun isReady(): Boolean = true
        }

    private class RecordingInput : InputSimulator {
        val taps = mutableListOf<Pair<Float, Float>>()
        override fun tap(x: Float, y: Float) {
            taps.add(x to y)
        }

        override fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {}
        override fun longPress(x: Float, y: Float, durationMs: Long) {}
        override fun inputText(text: String): Boolean = true
        override fun isReady(): Boolean = true
    }

    @Test
    fun findTextClick_tapsExactDevicePixelsWithoutCoordinateScaling() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val input = RecordingInput()
        var initCalls = 0
        val mockOcr = object : OCR {
            override suspend fun init(): Boolean {
                initCalls++
                return true
            }

            override suspend fun recognize(bitmap: Bitmap): String = ""

            override suspend fun recognizeRegions(bitmap: Bitmap, roi: RelativeRect?): List<OcrTextRegion> = listOf(
                OcrTextRegion(
                    text = "开始冒险",
                    rawText = "开始冒险",
                    left = 400,
                    top = 800,
                    right = 600,
                    bottom = 880,
                    centerX = 500,
                    centerY = 840,
                    score = 0.95f
                )
            )
        }
        val engine = ScriptEngine(ctx, freshCapture(width = 1080, height = 1920), ImageFinderImpl(ctx), input, mockOcr)

        engine.run(script {
            findText("冒险").click()
        })

        assertEquals(ScriptEngine.State.FINISHED, engine.state.value)
        assertEquals(1, initCalls)
        assertEquals(listOf(500f to 840f), input.taps)
    }

    @Test
    fun findTextMiss_savesFailureScreenshotAndContinues() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.getExternalFilesDir("debug"), "failures")
        dir.listFiles()?.forEach { it.delete() }

        val input = RecordingInput()
        val mockOcr = object : OCR {
            override suspend fun init(): Boolean = true
            override suspend fun recognize(bitmap: Bitmap): String = ""
            override suspend fun recognizeRegions(bitmap: Bitmap, roi: RelativeRect?): List<OcrTextRegion> = emptyList()
        }
        val engine = ScriptEngine(ctx, freshCapture(), ImageFinderImpl(ctx), input, mockOcr)

        engine.run(script {
            findText("missing_btn").click()
            tap(100, 200)
        })

        assertEquals(ScriptEngine.State.FINISHED, engine.state.value)
        assertEquals(listOf(100f to 200f), input.taps)
        val saved = dir.listFiles()?.filter { it.name.contains("find_text_") && it.extension == "png" }.orEmpty()
        assertTrue("findText 未命中应在 debug/failures/ 留存截图", saved.isNotEmpty())
    }

    @Test
    fun waitForTextRequired_timeoutAbortsWithFailureScreenshot() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.getExternalFilesDir("debug"), "failures")
        dir.listFiles()?.forEach { it.delete() }

        val input = RecordingInput()
        val mockOcr = object : OCR {
            override suspend fun init(): Boolean = true
            override suspend fun recognize(bitmap: Bitmap): String = ""
            override suspend fun recognizeRegions(bitmap: Bitmap, roi: RelativeRect?): List<OcrTextRegion> = emptyList()
        }
        val engine = ScriptEngine(ctx, freshCapture(), ImageFinderImpl(ctx), input, mockOcr)
        var errorCaught = false

        engine.run(script {
            waitForText("timeout_target", timeoutMs = 240L, intervalMs = 60L, required = true)
            tap(999, 999)
        }.onError { errorCaught = true })

        assertTrue("waitForText(required=true) 超时应进入 onError", errorCaught)
        assertEquals(ScriptEngine.State.ERROR, engine.state.value)
        assertTrue("超时后不应执行后续点击", input.taps.isEmpty())
        val saved = dir.listFiles()?.filter { it.name.contains("wait_text_") && it.extension == "png" }.orEmpty()
        assertTrue("waitForText 超时应在 debug/failures/ 留截图", saved.isNotEmpty())
    }

    @Test
    fun ifTextExists_branchesAndUpdatesLastProgressAt() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val input = RecordingInput()
        var progressBeforeCheck = 0L
        lateinit var engine: ScriptEngine

        val capture = freshCapture {
            progressBeforeCheck = engine.lastProgressAt.value
        }
        val mockOcr = object : OCR {
            override suspend fun init(): Boolean = true
            override suspend fun recognize(bitmap: Bitmap): String = ""
            override suspend fun recognizeRegions(bitmap: Bitmap, roi: RelativeRect?): List<OcrTextRegion> {
                Thread.sleep(20)
                return listOf(
                    OcrTextRegion("体力不足", "体力不足", 100, 300, 260, 340, 180, 320, 0.92f)
                )
            }
        }
        engine = ScriptEngine(ctx, capture, ImageFinderImpl(ctx), input, mockOcr)

        engine.run(script {
            ifTextExists("已售罄") { tap(111, 111) }
            ifTextExists("体力不足") { log("matched_stamina_branch") }
        })

        assertEquals(ScriptEngine.State.FINISHED, engine.state.value)
        assertFalse("未命中分支不应执行", input.taps.contains(111f to 111f))
        assertTrue(
            "命中分支应执行内部步骤",
            engine.logs.value.any { it.type == "INFO" && it.message == "matched_stamina_branch" }
        )
        assertTrue(
            "ifTextExists 命中自身应刷新 lastProgressAt（即使内部无 TapStep）",
            engine.lastProgressAt.value > progressBeforeCheck
        )
    }

    @Test
    fun ocrSnapshot_reusesSingleCaptureAcrossMultipleQueries() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val input = RecordingInput()
        var captureCount = 0
        var ocrCallCount = 0

        val capture = freshCapture { captureCount++ }
        val mockOcr = object : OCR {
            override suspend fun init(): Boolean = true
            override suspend fun recognize(bitmap: Bitmap): String = ""
            override suspend fun recognizeRegions(bitmap: Bitmap, roi: RelativeRect?): List<OcrTextRegion> {
                ocrCallCount++
                return listOf(
                    OcrTextRegion("免费领取", "免费领取", 100, 300, 260, 340, 180, 320, 0.96f),
                    OcrTextRegion("确定", "确定", 300, 880, 420, 920, 360, 900, 0.98f)
                )
            }
        }
        val engine = ScriptEngine(ctx, capture, ImageFinderImpl(ctx), input, mockOcr)

        engine.run(script {
            ocrSnapshot {
                ifTextExists("已售罄") { tap(111, 111) }
                ifTextExists("免费领取") { tap(222, 222) }
                findText("确定").click()
            }
        })

        assertEquals(ScriptEngine.State.FINISHED, engine.state.value)
        assertEquals("ocrSnapshot 内多条件复用应只截图一次", 1, captureCount)
        assertEquals("同 ROI 多条文字查询应只调用一次 recognizeRegions", 1, ocrCallCount)
        assertEquals(listOf(222f to 222f, 360f to 900f), input.taps)
    }
}
