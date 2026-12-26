package com.yourstudy.fufu.demo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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

/** B3 真机引擎验收：计数循环、超时中止不盲退队、买体力预算、inputText 失败留证与心跳进度 */
@RunWith(AndroidJUnit4::class)
class B3DeviceAcceptanceTest {

    private fun dummyOcr() = object : OCR {
        override suspend fun recognize(bitmap: Bitmap): String = ""
        override suspend fun init(): Boolean = true
    }

    @Test
    fun countLoop_countsSuccessesAndBudgetCapsStamina() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val victoryTmpl = ctx.assets.open("templates/muffin/victory_elong_title.png").use {
            BitmapFactory.decodeStream(it)
        }
        val frame = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.DKGRAY)
            Canvas(this).drawBitmap(victoryTmpl, 180f, 90f, null)
        }
        victoryTmpl.recycle()

        val capture = object : ScreenCapture {
            override suspend fun capture(): Bitmap = frame.copy(Bitmap.Config.ARGB_8888, false)
            override fun isReady(): Boolean = true
        }
        var roundTaps = 0
        var budgetTaps = 0
        var leaveTaps = 0
        val input = object : InputSimulator {
            override fun tap(x: Float, y: Float) {
                when (x.toInt()) {
                    100 -> roundTaps++
                    360 -> budgetTaps++
                    999 -> leaveTaps++
                }
            }
            override fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {}
            override fun longPress(x: Float, y: Float, durationMs: Long) {}
            override fun inputText(text: String): Boolean = true
            override fun isReady(): Boolean = true
        }
        val engine = ScriptEngine(ctx, capture, ImageFinderImpl(ctx), input, dummyOcr())

        engine.run(script {
            countLoop(
                targetCount = 2,
                successTemplate = "muffin/victory_elong_title.png",
                successThreshold = 0.75,
                perRoundTimeoutMs = 5_000,
                pollIntervalMs = 100,
                postRoundCooldownMs = 50,
                onRoundSuccess = {
                    tap(100, 100)
                    budgeted("mijing_stamina", 1) { tap(360, 900) }
                    budgeted("mijing_stamina", 1) { tap(360, 900) }
                }
            )
            tap(999, 999)
        })
        frame.recycle()

        assertEquals("应准确结算计次 2 场", 2, roundTaps)
        assertEquals("预算上限 1 次时只应执行 1 次买体力点击", 1, budgetTaps)
        assertEquals("计数正常完成后才应执行段末退队", 1, leaveTaps)
        assertEquals(ScriptEngine.State.FINISHED, engine.state.value)
    }

    @Test
    fun countLoop_timeoutAbortsWithScreenshotAndDoesNotLeaveTeam() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.getExternalFilesDir("debug"), "failures")
        dir.listFiles()?.forEach { it.delete() }

        val blankCapture = object : ScreenCapture {
            override suspend fun capture(): Bitmap =
                Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.DKGRAY) }
            override fun isReady(): Boolean = true
        }
        var blindLeaveCalled = false
        val input = object : InputSimulator {
            override fun tap(x: Float, y: Float) {
                if (x.toInt() == 999) blindLeaveCalled = true
            }
            override fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {}
            override fun longPress(x: Float, y: Float, durationMs: Long) {}
            override fun inputText(text: String): Boolean = false
            override fun isReady(): Boolean = true
        }
        val engine = ScriptEngine(ctx, blankCapture, ImageFinderImpl(ctx), input, dummyOcr())
        var errorCaught = false
        val startProgress = engine.lastProgressAt.value

        engine.run(script {
            countLoop(
                targetCount = 1,
                successTemplate = "muffin/victory_elong_title.png",
                perRoundTimeoutMs = 400,
                pollIntervalMs = 100
            )
            tap(999, 999)
        }.onError { errorCaught = true })

        assertTrue("计数超时应抛异常进 onError", errorCaught)
        assertFalse("超时绝不能盲点退队", blindLeaveCalled)
        assertEquals(ScriptEngine.State.ERROR, engine.state.value)
        assertTrue("run() 开始应记录初始进度心跳", engine.lastProgressAt.value >= startProgress)
        val saved = dir.listFiles()?.filter { it.name.contains("count_") && it.extension == "png" }.orEmpty()
        assertTrue("超时应在 debug/failures/ 留截图", saved.isNotEmpty())
    }

    @Test
    fun inputTextFailure_savesScreenshotAndSkipsSend() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.getExternalFilesDir("debug"), "failures")
        dir.listFiles()?.forEach { it.delete() }

        val capture = object : ScreenCapture {
            override suspend fun capture(): Bitmap =
                Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
            override fun isReady(): Boolean = true
        }
        var sendClicked = false
        val failingInput = object : InputSimulator {
            override fun tap(x: Float, y: Float) { sendClicked = true }
            override fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {}
            override fun longPress(x: Float, y: Float, durationMs: Long) {}
            override fun inputText(text: String): Boolean = false
            override fun isReady(): Boolean = true
        }
        val engine = ScriptEngine(ctx, capture, ImageFinderImpl(ctx), failingInput, dummyOcr())

        engine.run(script {
            inputText("测试喊话")
            ifLastInputOk { tap(672, 1146) }
        })

        assertFalse("inputText 失败时必须跳过发送点击", sendClicked)
        val saved = dir.listFiles()?.filter { it.name.contains("input_failed") }.orEmpty()
        assertTrue("inputText 失败应留截图", saved.isNotEmpty())
    }
}
