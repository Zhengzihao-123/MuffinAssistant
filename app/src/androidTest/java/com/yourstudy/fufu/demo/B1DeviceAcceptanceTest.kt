package com.yourstudy.fufu.demo

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yourstudy.fufu.demo.data.debug.FailureScreenshot
import com.yourstudy.fufu.demo.script.ImageFinderImpl
import com.yourstudy.fufu.demo.script.InputSimulator
import com.yourstudy.fufu.demo.script.OCR
import com.yourstudy.fufu.demo.script.ScreenCapture
import com.yourstudy.fufu.demo.script.ScriptEngine
import com.yourstudy.fufu.demo.script.script
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * B1 真机验收测试：验证 ScriptEngine 断言失败在 debug/failures/ 留证，且多次失败后总数 <= 20。
 */
@RunWith(AndroidJUnit4::class)
class B1DeviceAcceptanceTest {

    @Test
    fun failureScreenshot_savesOnExpectMissAndPrunesTo20() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.getExternalFilesDir("debug"), "failures")
        dir.listFiles()?.forEach { it.delete() }

        val dummyCapture = object : ScreenCapture {
            override suspend fun capture(): Bitmap =
                Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888).apply {
                    eraseColor(Color.DKGRAY)
                }
            override fun isReady(): Boolean = true
        }
        val dummyInput = object : InputSimulator {
            override fun tap(x: Float, y: Float) {}
            override fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {}
            override fun longPress(x: Float, y: Float, durationMs: Long) {}
            override fun inputText(text: String): Boolean = true
            override fun isReady(): Boolean = true
        }
        val dummyOcr = object : OCR {
            override suspend fun recognize(bitmap: Bitmap): String = ""
            override suspend fun init(): Boolean = true
        }

        val engine = ScriptEngine(ctx, dummyCapture, ImageFinderImpl(ctx), dummyInput, dummyOcr)
        // 用 btn_char_start.png 制造真实模板存在但纯色/不匹配帧上的 expectImage 失败
        var caught = false
        engine.run(script {
            expectImage("muffin/btn_char_start.png", threshold = 0.99)
        }.onError { caught = true })

        assertTrue("expectImage 未命中应走入 onError", caught)
        val afterOne = dir.listFiles()?.filter { it.extension == "png" }.orEmpty()
        assertEquals("单次未命中应在 debug/failures/ 恰新增 1 张图", 1, afterOne.size)

        // 连续触发 25 次留证，验证保留上限 <= 20
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        try {
            repeat(25) { idx ->
                val saved = FailureScreenshot.save(ctx, bmp, "prune_$idx")
                assertNotNull(saved)
                Thread.sleep(5)
            }
        } finally {
            bmp.recycle()
        }
        val afterMany = dir.listFiles()?.filter { it.extension == "png" }.orEmpty()
        assertTrue("多次失败后应修剪到 <= 20 张，实际=${afterMany.size}", afterMany.size <= 20)
    }
}
