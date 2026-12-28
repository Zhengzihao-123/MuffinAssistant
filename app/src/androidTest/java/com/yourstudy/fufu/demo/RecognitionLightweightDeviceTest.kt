package com.yourstudy.fufu.demo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yourstudy.fufu.demo.data.debug.DebugAnnotationBox
import com.yourstudy.fufu.demo.data.debug.DebugAnnotator
import com.yourstudy.fufu.demo.data.image.ImageFinder
import com.yourstudy.fufu.demo.data.image.MatchMethod
import com.yourstudy.fufu.demo.data.image.PreparedTemplateCache
import com.yourstudy.fufu.demo.data.image.RecognitionMode
import com.yourstudy.fufu.demo.data.image.RecognitionRegistry
import com.yourstudy.fufu.demo.data.image.RecognitionSpec
import com.yourstudy.fufu.demo.data.image.RecognitionTarget
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.data.ocr.OCREngine
import com.yourstudy.fufu.demo.data.ocr.OcrTextRegion
import com.yourstudy.fufu.demo.data.ocr.extractOcrFractions
import com.yourstudy.fufu.demo.data.ocr.extractOcrNumbers
import com.yourstudy.fufu.demo.data.ocr.parseBattleDurationSeconds
import com.yourstudy.fufu.demo.script.ImageFinderImpl
import com.yourstudy.fufu.demo.script.InputSimulator
import com.yourstudy.fufu.demo.script.LaunchPage
import com.yourstudy.fufu.demo.script.OCR
import com.yourstudy.fufu.demo.script.OCREngineImpl
import com.yourstudy.fufu.demo.script.ScreenCapture
import com.yourstudy.fufu.demo.script.ScriptEngine
import com.yourstudy.fufu.demo.script.script
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * 真机 / MuMu 轻量化定位与 OCR 底座验收测试 + 性能基准。
 */
@RunWith(AndroidJUnit4::class)
class RecognitionLightweightDeviceTest {

    private val appContext: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun muffinRecognitionJson_loadsFromAssetsCleanly() {
        RecognitionRegistry.clearCache()
        val registry = RecognitionRegistry.fromAssets(appContext)
        assertTrue("注册表应至少包含核心条目", registry.size() >= 10)
        assertNotNull(registry.get("page_powersave")?.toRecognitionSpec())
        assertNotNull(registry.get("page_town")?.toRecognitionSpec())
        val multi = registry.get("common_red_dot_multi")
        assertNotNull(multi)
        assertEquals(8, multi!!.maxMatches)
        assertNotNull(registry.get("ocr_confirm_text"))
    }

    @Test
    fun benchmark_roiFirstAndPreparedCache_beatsFullFrameUncachedBaseline() {
        val screen = createRichPatternScreen(720, 1280)
        val template = createDistinctButtonTemplate(48, 48)
        // 在 (520, 960) 贴入目标图案
        Canvas(screen).drawBitmap(template, 520f, 960f, null)

        val roi = RelativeRect.fromBase720(440, 900, 220, 200)
        val finder = ImageFinder(appContext)
        val cache = PreparedTemplateCache(maxEntries = 16)
        try {
            // 预热一次，避开 JIT 首次冷编译抖动
            finder.findImageMatch(screen, template, 0.8, roi)

            val fullStart = System.nanoTime()
            var fullHits = 0
            repeat(30) {
                val res = finder.findImageMatch(screen, template, threshold = 0.85, roi = null)
                if (res != null) fullHits++
            }
            val fullMs = (System.nanoTime() - fullStart) / 1_000_000L

            val optSpec = RecognitionSpec(
                templateName = "bench_btn",
                threshold = 0.85,
                roi = roi
            )
            val optStart = System.nanoTime()
            var optHits = 0
            repeat(30) {
                val prepared = cache.getOrPrepare("bench_btn", template, screen.width, wantMask = false)
                val hits = finder.findImageMatches(screen, template, optSpec, preparedTemplate = prepared)
                if (hits.isNotEmpty()) optHits++
            }
            val optMs = (System.nanoTime() - optStart) / 1_000_000L
            val stats = cache.stats()

            Log.i(
                "RecognitionBench",
                "30次匹配耗时对比: 全图无缓存=${fullMs}ms vs ROI+预计算缓存=${optMs}ms (hits=${stats.hits}, misses=${stats.misses})"
            )
            assertEquals(30, fullHits)
            assertEquals(30, optHits)
            assertEquals(1, stats.misses)
            assertEquals(29, stats.hits)
            assertTrue("ROI+预计算缓存应快于全图裸匹配: full=$fullMs opt=$optMs", optMs < fullMs)
        } finally {
            cache.clear()
            assertEquals(0, cache.stats().size)
            screen.recycle()
            template.recycle()
        }
    }

    @Test
    fun frameSnapshot_reusesSingleCaptureAndCachedOcrAcrossSteps() {
        runBlocking {
        val screen = createRichPatternScreen(720, 1280)
        val btnTpl = appContext.assets.open("templates/muffin/btn_queding.png").use {
            BitmapFactory.decodeStream(it)
        }
        assertNotNull("btn_queding.png 必须存在", btnTpl)

        // 把真实按钮模板贴到截图中，同时画出清晰大号文字面板
        val canvas = Canvas(screen)
        canvas.drawBitmap(btnTpl!!, 220f, 880f, null)

        val cardPaint = Paint().apply { color = Color.rgb(245, 240, 225) }
        canvas.drawRect(80f, 180f, 640f, 420f, cardPaint)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(35, 30, 25)
            textSize = 42f
            isFakeBoldText = true
        }
        canvas.drawText("消费 88 星钻", 120f, 260f, textPaint)
        canvas.drawText("每日限购 1/3", 120f, 350f, textPaint)

        var captureCalls = 0
        var ocrCalls = 0
        val taps = mutableListOf<Pair<Float, Float>>()

        val fakeCapture = object : ScreenCapture {
            override suspend fun capture(): Bitmap {
                captureCalls++
                return screen.copy(Bitmap.Config.ARGB_8888, false)
            }
            override fun isReady(): Boolean = true
        }
        val realOcrEngine = OCREngine(appContext)
        val countingOcr = object : OCR {
            override suspend fun init(): Boolean = realOcrEngine.init()
            override suspend fun recognize(bitmap: Bitmap): String = realOcrEngine.recognize(bitmap)
            override suspend fun recognizeRegions(bitmap: Bitmap, roi: RelativeRect?): List<OcrTextRegion> {
                ocrCalls++
                return realOcrEngine.recognizeRegions(bitmap, roi)
            }
        }
        val fakeInput = object : InputSimulator {
            override fun tap(x: Float, y: Float) { taps.add(x to y) }
            override fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {}
            override fun longPress(x: Float, y: Float, durationMs: Long) {}
            override fun inputText(text: String): Boolean = true
            override fun isReady(): Boolean = true
        }

        val engine = ScriptEngine(
            context = appContext,
            capture = fakeCapture,
            finder = ImageFinderImpl(appContext),
            input = fakeInput,
            ocr = countingOcr
        )

        val btnRoi = RelativeRect.fromBase720(180, 840, 360, 200)
        val panelRoi = RelativeRect.fromBase720(80, 180, 560, 240)
        var fractionGateRan = false
        var numberGateRan = false
        val testScript = script {
            frameSnapshot(panelRoi) {
                findImage("muffin/btn_queding.png", 0.78, btnRoi).click()
                ifExists("muffin/btn_queding.png", 0.78, btnRoi) {
                    log("同帧复用找图命中")
                }
                ifPage(LaunchPage.TOWN) {
                    log("页面判定分支")
                }
                ifNumberAtMost(panelRoi, maxInclusive = 100, keyword = "星钻") {
                    numberGateRan = true
                    tap(111, 222)
                }
                ifFractionBelow(panelRoi, keyword = "限购") {
                    fractionGateRan = true
                    tap(333, 444)
                }
                ifTextExists("星钻", roi = panelRoi) {
                    log("同ROI文字缓存复用")
                }
            }
        }

        try {
            engine.run(testScript)
            assertEquals(ScriptEngine.State.FINISHED, engine.state.value)
            assertEquals("frameSnapshot 内应只触发 1 次 capture()", 1, captureCalls)
            assertEquals("同一 ROI 连续 3 次 OCR 步只应调用 1 次底层 recognizeRegions", 1, ocrCalls)
            assertTrue("应该执行到数字门控", numberGateRan)
            assertTrue("应该执行到比值门控", fractionGateRan)
            assertTrue("应至少触发按钮点击与门控点击", taps.size >= 3)
            val telemetry = engine.lastTelemetry
            assertNotNull(telemetry)
            assertEquals(1, telemetry!!.captures)
            assertTrue((telemetry.templateCacheStats?.hits ?: 0) >= 1)
        } finally {
            realOcrEngine.release()
            btnTpl.recycle()
            screen.recycle()
        }
        }
    }

    @Test
    fun multiMatchNms_and_maskedDynamicBackground_workWithRealOpenCV() {
        val finder = ImageFinder(appContext)
        val dotTpl = appContext.assets.open("templates/muffin/dot_red_small.png").use {
            BitmapFactory.decodeStream(it)
        }
        assertNotNull("dot_red_small.png 必须存在", dotTpl)

        // 1. 多目标 NMS 去重测试
        val multiScreen = createRichPatternScreen(720, 1280)
        Canvas(multiScreen).apply {
            drawBitmap(dotTpl!!, 120f, 300f, null)
            drawBitmap(dotTpl, 340f, 300f, null)
            drawBitmap(dotTpl, 560f, 300f, null)
        }
        try {
            val hits = finder.findImageMatches(
                source = multiScreen,
                template = dotTpl!!,
                spec = RecognitionSpec(
                    templateName = "muffin/dot_red_small.png",
                    threshold = 0.85,
                    roi = RelativeRect.fromBase720(0, 220, 720, 240),
                    maxMatches = 6,
                    iouThreshold = 0.45
                )
            )
            assertEquals("应恰好检出 3 处无重叠红点", 3, hits.size)
            val xs = hits.map { it.center.x.toInt() }.sorted()
            val expectedBase = 120 + dotTpl.width / 2
            assertTrue(abs(xs[0] - expectedBase) <= 2)
            assertTrue(abs(xs[1] - (expectedBase + 220)) <= 2)
            assertTrue(abs(xs[2] - (expectedBase + 440)) <= 2)
        } finally {
            multiScreen.recycle()
            dotTpl?.recycle()
        }

        // 2. 透明掩码在截然不同的动态背景上稳定性测试（CCORR_NORMED + SQDIFF_NORMED + CCOEFF 降级保护）
        val maskedTpl = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        maskedTpl.eraseColor(Color.TRANSPARENT)
        val fgCanvas = Canvas(maskedTpl)
        val outerRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 200, 40)
            style = Paint.Style.FILL
        }
        val innerStar = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 80, 220)
            style = Paint.Style.FILL
        }
        fgCanvas.drawCircle(24f, 24f, 18f, outerRing)
        fgCanvas.drawRect(14f, 20f, 34f, 28f, innerStar)
        fgCanvas.drawRect(20f, 14f, 28f, 34f, innerStar)

        val bgBlue = createDynamicStripedScreen(720, 1280, baseColor = Color.rgb(20, 90, 180), stripeColor = Color.rgb(90, 170, 240))
        val bgWarm = createDynamicStripedScreen(720, 1280, baseColor = Color.rgb(180, 70, 30), stripeColor = Color.rgb(240, 200, 110))
        Canvas(bgBlue).drawBitmap(maskedTpl, 300f, 500f, null)
        Canvas(bgWarm).drawBitmap(maskedTpl, 300f, 500f, null)

        val searchRoi = RelativeRect.fromBase720(220, 420, 240, 240)
        try {
            val hitBlueCcorr = finder.findImageMatch(
                bgBlue,
                maskedTpl,
                RecognitionSpec("masked_star", threshold = 0.88, roi = searchRoi, method = MatchMethod.CCORR_NORMED, useMask = true)
            )
            val hitWarmCcorr = finder.findImageMatch(
                bgWarm,
                maskedTpl,
                RecognitionSpec("masked_star", threshold = 0.88, roi = searchRoi, method = MatchMethod.CCORR_NORMED, useMask = true)
            )
            val hitWarmSqdiff = finder.findImageMatch(
                bgWarm,
                maskedTpl,
                RecognitionSpec("masked_star", threshold = 0.85, roi = searchRoi, method = MatchMethod.SQDIFF_NORMED, useMask = true)
            )
            // CCOEFF + useMask=true 应自动安全降级且不崩溃
            finder.findImageMatch(
                bgBlue,
                maskedTpl,
                RecognitionSpec("masked_star", threshold = 0.5, roi = searchRoi, method = MatchMethod.CCOEFF_NORMED, useMask = true)
            )

            assertNotNull(hitBlueCcorr)
            assertNotNull(hitWarmCcorr)
            assertNotNull(hitWarmSqdiff)
            assertTrue(abs(hitBlueCcorr!!.center.x - 324.0) <= 2.0)
            assertTrue(abs(hitWarmCcorr!!.center.y - 524.0) <= 2.0)
            assertTrue(abs(hitWarmSqdiff!!.center.x - 324.0) <= 2.0)
        } finally {
            bgBlue.recycle()
            bgWarm.recycle()
            maskedTpl.recycle()
        }
    }

    @Test
    fun ocrSolidSkip_numericExtraction_and_debugAnnotatorOutput() {
        runBlocking {
        val ocr = OCREngine(appContext)
        assertTrue(ocr.init())

        val solidBlack = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLACK)
        }
        val scene = createRichPatternScreen(720, 1280)
        try {
            val solidStart = System.nanoTime()
            val solidRes = ocr.recognizeRegions(solidBlack)
            val solidMs = (System.nanoTime() - solidStart) / 1_000_000L
            assertTrue("纯黑屏应跳过 ML Kit 直接返回空列表", solidRes.isEmpty())
            Log.i("RecognitionBench", "纯黑帧 OCR 短路耗时=${solidMs}ms")

            val c = Canvas(scene)
            c.drawRect(60f, 200f, 660f, 460f, Paint().apply { color = Color.rgb(248, 245, 236) })
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 44f
                isFakeBoldText = true
            }
            c.drawText("体力 38/40", 100f, 280f, tp)
            c.drawText("消费 120 星钻", 100f, 380f, tp)

            val roi = RelativeRect.fromBase720(60, 200, 600, 260)
            val regions = ocr.recognizeRegions(scene, roi)
            assertTrue("合成数字 UI 应被 ML Kit 识别", regions.isNotEmpty())
            val fractions = extractOcrFractions(regions)
            val numbers = extractOcrNumbers(regions, keyword = "星钻")
            assertTrue("应提取出 38/40", fractions.any { it.current == 38 && it.max == 40 })
            assertTrue("应提取出 120 星钻", numbers.any { it.value == 120 })

            val roiPx = roi.toPixels(scene.width, scene.height)
            val hitRect = regions.first().toAndroidRect()
            val outPath = DebugAnnotator.saveAnnotated(
                context = appContext,
                source = scene,
                tag = "lightweight_verify",
                boxes = listOf(
                    DebugAnnotationBox(
                        label = "ocr_panel",
                        roiRect = roiPx,
                        hitRect = hitRect,
                        score = regions.first().score,
                        hit = true
                    )
                ),
                isFailure = false
            )
            assertNotNull("DebugAnnotator 应成功写出画框 PNG", outPath)
            val outFile = File(outPath!!)
            assertTrue(outFile.exists() && outFile.length() > 1024L)
            val decoded = BitmapFactory.decodeFile(outPath)
            assertNotNull(decoded)
            assertEquals(720, decoded!!.width)
            assertEquals(1280, decoded.height)
            // 验证绿框边线上确实被画上了高亮度绿色像素
            val borderPixel = decoded.getPixel(hitRect.left.coerceIn(0, 719), hitRect.centerY().coerceIn(0, 1279))
            assertTrue(Color.green(borderPixel) > 180)
            decoded.recycle()
            outFile.delete()
        } finally {
            ocr.release()
            solidBlack.recycle()
            scene.recycle()
        }
        }
    }

    @Test
    fun targetDslAndMultiMatchStep_executeThroughScriptEngineAndAnnotate() {
        runBlocking {
            val screen = createRichPatternScreen(720, 1280)
            val confirmTpl = appContext.assets.open("templates/muffin/btn_queding.png").use {
                BitmapFactory.decodeStream(it)
            }
            val dotTpl = appContext.assets.open("templates/muffin/dot_red_small.png").use {
                BitmapFactory.decodeStream(it)
            }
            assertNotNull(confirmTpl)
            assertNotNull(dotTpl)

            val canvas = Canvas(screen)
            canvas.drawBitmap(confirmTpl!!, 220f, 860f, null)
            canvas.drawBitmap(dotTpl!!, 150f, 400f, null)
            canvas.drawBitmap(dotTpl, 420f, 400f, null)
            canvas.drawRect(80f, 120f, 640f, 280f, Paint().apply { color = Color.rgb(248, 245, 236) })
            canvas.drawText(
                "确认购买",
                140f,
                215f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    textSize = 44f
                    isFakeBoldText = true
                }
            )

            val taps = mutableListOf<Pair<Float, Float>>()
            var ifTargetRan = false
            val hitsDir = File(appContext.getExternalFilesDir("debug"), "hits")
            val beforeHits = hitsDir.listFiles()?.map { it.name }?.toSet() ?: emptySet()

            val registry = RecognitionRegistry(
                mapOf(
                    "t_confirm_img" to RecognitionTarget(
                        id = "t_confirm_img",
                        mode = RecognitionMode.TEMPLATE,
                        template = "muffin/btn_queding.png",
                        threshold = 0.8,
                        roi = RelativeRect.fromBase720(160, 800, 400, 240)
                    ),
                    "t_confirm_ocr" to RecognitionTarget(
                        id = "t_confirm_ocr",
                        mode = RecognitionMode.OCR,
                        text = "确认购买",
                        minScore = 0.3f,
                        roi = RelativeRect.fromBase720(80, 120, 560, 160)
                    )
                )
            )
            val engine = ScriptEngine(
                context = appContext,
                capture = object : ScreenCapture {
                    override suspend fun capture(): Bitmap = screen.copy(Bitmap.Config.ARGB_8888, false)
                    override fun isReady(): Boolean = true
                },
                finder = ImageFinderImpl(appContext),
                input = object : InputSimulator {
                    override fun tap(x: Float, y: Float) { taps.add(x to y) }
                    override fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {}
                    override fun longPress(x: Float, y: Float, durationMs: Long) {}
                    override fun inputText(text: String): Boolean = true
                    override fun isReady(): Boolean = true
                },
                ocr = OCREngineImpl(appContext)
            ).apply {
                customRegistry = registry
                debugAnnotationEnabled = true
            }

            val s = script {
                frameSnapshot {
                    ifTarget("t_confirm_img") {
                        ifTargetRan = true
                        clickTarget("t_confirm_img")
                    }
                    waitTarget("t_confirm_ocr", timeoutMs = 3_000L, intervalMs = 200L, click = true)
                    findAllImages(
                        templateName = "muffin/dot_red_small.png",
                        threshold = 0.85,
                        roi = RelativeRect.fromBase720(80, 340, 560, 180),
                        maxMatches = 4
                    ).clickAllMatches(delayBetweenMs = 20L)
                }
            }

            val newHitFiles = mutableListOf<File>()
            try {
                engine.run(s)
                assertEquals(ScriptEngine.State.FINISHED, engine.state.value)
                assertTrue("ifTarget(t_confirm_img) 应执行内部块", ifTargetRan)
                // clickTarget + waitTarget(click=true) + 2 个多目标红点点击 = 4 次点击
                assertEquals(4, taps.size)
                val currentHits = hitsDir.listFiles()?.toList().orEmpty()
                newHitFiles.addAll(currentHits.filter { it.name !in beforeHits })
                assertTrue("开启 debugAnnotationEnabled 后应生成 hit_ann_*.png", newHitFiles.isNotEmpty())
            } finally {
                newHitFiles.forEach { it.delete() }
                confirmTpl.recycle()
                dotTpl.recycle()
                screen.recycle()
            }
        }
    }

    @Test
    fun repeatUntilText_clicksHostingPillUntilStartTextAppears_thenTapsOnceToExit() {
        runBlocking {
            val tuoguanPill = appContext.assets.open("templates/muffin/btn_tuoguan.png").use {
                BitmapFactory.decodeStream(it)
            }
            val startBtnTpl = appContext.assets.open("templates/muffin/btn_kaishi_tuoguan.png").use {
                BitmapFactory.decodeStream(it)
            }
            assertNotNull("btn_tuoguan.png 必须存在", tuoguanPill)
            assertNotNull("btn_kaishi_tuoguan.png 必须存在", startBtnTpl)

            // 帧A（托管态或未弹窗）：主城底图贴有静态 36×22「托管」字样，(270, 716) 无「开始托管」
            val townScreen = createRichPatternScreen(720, 1280)
            Canvas(townScreen).drawBitmap(tuoguanPill!!, 596f, 879f, null)

            // 帧B（弹出托管设置）：主城「托管」字样仍在，中央实测位 (270, 716) 贴入真实游戏「开始托管」按钮素材
            val popupScreen = createRichPatternScreen(720, 1280)
            Canvas(popupScreen).apply {
                drawBitmap(tuoguanPill, 596f, 879f, null)
                drawRect(90f, 480f, 630f, 810f, Paint().apply { color = Color.rgb(245, 238, 222) })
                drawBitmap(startBtnTpl!!, 270f, 716f, null)
            }

            // 按实际点击次数驱动状态转移：前 2 次点击「托管」前均无「开始托管」（模拟：在托管中 → 1击退托管 → 2击才弹窗）
            val taps = mutableListOf<Pair<Float, Float>>()
            val engine = ScriptEngine(
                context = appContext,
                capture = object : ScreenCapture {
                    override suspend fun capture(): Bitmap {
                        val src = if (taps.size < 2) townScreen else popupScreen
                        return src.copy(Bitmap.Config.ARGB_8888, false)
                    }
                    override fun isReady(): Boolean = true
                },
                finder = ImageFinderImpl(appContext),
                input = object : InputSimulator {
                    override fun tap(x: Float, y: Float) { taps.add(x to y) }
                    override fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {}
                    override fun longPress(x: Float, y: Float, durationMs: Long) {}
                    override fun inputText(text: String): Boolean = true
                    override fun isReady(): Boolean = true
                },
                ocr = OCREngineImpl(appContext)
            )

            val hostingBtnRoi = RelativeRect(0.75f, 0.55f, 0.25f, 0.35f)
            val startTextRoi = RelativeRect.fromBase720(220, 680, 280, 110)
            val s = script {
                repeatUntilText(
                    query = "开始托管",
                    maxAttempts = 5,
                    intervalMs = 20L,
                    roi = startTextRoi,
                    required = true
                ) {
                    findImage("muffin/btn_tuoguan.png", threshold = 0.80, roi = hostingBtnRoi).click()
                }
                ifTextExists("开始托管", roi = startTextRoi) {
                    findImage("muffin/btn_tuoguan.png", threshold = 0.80, roi = hostingBtnRoi).click()
                }
            }

            try {
                engine.run(s)
                assertEquals(ScriptEngine.State.FINISHED, engine.state.value)
                // 前2次循环点击托管 + 识别「开始托管」后点击1次托管退出 = 恰好3次，且全命中 (614, 890)
                assertEquals("应恰好执行 2 次循环点击 + 1 次退出点击共 3 次", 3, taps.size)
                assertTrue(
                    "所有点击均应命中实测托管胶囊中心 (614, 890), actual=$taps",
                    taps.all { abs(it.first - 614f) <= 2f && abs(it.second - 890f) <= 2f }
                )
            } finally {
                tuoguanPill.recycle()
                startBtnTpl?.recycle()
                townScreen.recycle()
                popupScreen.recycle()
            }
        }
    }

    @Test
    fun saveTemplateCrop_and_clickSavedTemplate_workAndRefreshCacheAcrossOverwrites() {
        runBlocking {
            val iconA = appContext.assets.open("templates/muffin/icon_guild.png").use {
                BitmapFactory.decodeStream(it)!!
            }
            val iconB = appContext.assets.open("templates/muffin/btn_paper_tasks.png").use {
                BitmapFactory.decodeStream(it)!!
            }
            val sourceA = createRichPatternScreen(720, 1280)
            Canvas(sourceA).drawBitmap(iconA, 110f, 272f, null)

            val pickerWithA = createRichPatternScreen(720, 1280)
            Canvas(pickerWithA).drawBitmap(iconA, 330f, 450f, null)

            val sourceB = createRichPatternScreen(720, 1280)
            Canvas(sourceB).drawBitmap(iconA, 110f, 272f, null) // 仍先测 B 覆写

            val pickerWithB = createRichPatternScreen(720, 1280)
            Canvas(pickerWithB).drawBitmap(iconB, 420f, 520f, null)

            var captureIdx = 0
            val frames = listOf(sourceA, pickerWithA, pickerWithB)
            val taps = mutableListOf<Pair<Float, Float>>()

            val engine = ScriptEngine(
                context = appContext,
                capture = object : ScreenCapture {
                    override suspend fun capture(): Bitmap {
                        val src = frames[minOf(captureIdx++, frames.lastIndex)]
                        return src.copy(Bitmap.Config.ARGB_8888, false)
                    }
                    override fun isReady(): Boolean = true
                },
                finder = ImageFinderImpl(appContext),
                input = object : InputSimulator {
                    override fun tap(x: Float, y: Float) { taps.add(x to y) }
                    override fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {}
                    override fun longPress(x: Float, y: Float, durationMs: Long) {}
                    override fun inputText(text: String): Boolean = true
                    override fun isReady(): Boolean = true
                },
                ocr = OCREngineImpl(appContext)
            )

            val key = "test_wish_learned"
            val saveRoiA = RelativeRect.fromBase720(110, 272, iconA.width, iconA.height)
            val saveRoiB = RelativeRect.fromBase720(420, 520, iconB.width, iconB.height)
            val gridRoi = RelativeRect.fromBase720(100, 200, 520, 750)

            try {
                // 1) 裁切保存 iconA -> 在 pickerWithA 命中并点击 +45px 下方商品名区
                engine.run(script {
                    saveTemplateCrop(key, saveRoiA)
                    clickSavedTemplate(
                        key = key,
                        roi = gridRoi,
                        threshold = 0.85,
                        offsetY = 45,
                        onHit = { log("learned_hit_A") },
                        onMiss = { log("learned_miss_A") }
                    )
                })
                assertEquals(ScriptEngine.State.FINISHED, engine.state.value)
                assertEquals(1, taps.size)
                assertTrue(engine.logs.value.any { it.message == "learned_hit_A" })
                assertTrue(engine.logs.value.none { it.message == "learned_miss_A" })
                val expectCenterAX = 330f + iconA.width / 2f
                val expectTapAY = 450f + iconA.height / 2f + 45f
                assertTrue(abs(taps[0].first - expectCenterAX) <= 2f && abs(taps[0].second - expectTapAY) <= 2f)

                // 2) 同帧覆写记忆模板为 iconB（验证 Cache 版本刷新，不被旧 iconA 缓存污染）再在 pickerWithB 命中
                captureIdx = 2
                engine.clearLogs()
                engine.run(script {
                    saveTemplateCrop(key, saveRoiB)
                    clickSavedTemplate(
                        key = key,
                        roi = gridRoi,
                        threshold = 0.85,
                        offsetY = 45,
                        onHit = { log("learned_hit_B") },
                        onMiss = { log("learned_miss_B") }
                    )
                })
                assertEquals(ScriptEngine.State.FINISHED, engine.state.value)
                assertEquals(2, taps.size)
                assertTrue(engine.logs.value.any { it.message == "learned_hit_B" })
                assertTrue(engine.logs.value.none { it.message == "learned_miss_B" })
                val expectCenterBX = 420f + iconB.width / 2f
                val expectTapBY = 520f + iconB.height / 2f + 45f
                assertTrue(abs(taps[1].first - expectCenterBX) <= 2f && abs(taps[1].second - expectTapBY) <= 2f)

                // 3) 确认新裁入的全部关键模板均可正常解码加载
                for (assetName in listOf(
                    "tab_adventure.png",
                    "tab_cat_oven_selected.png",
                    "icon_guild.png",
                    "btn_wish_claim.png",
                    "panel_wish_empty.png",
                    "panel_wish_picker.png",
                    "btn_paper_tasks.png",
                    "btn_investigation_start.png",
                    "panel_guild_hall.png",
                    "btn_profile_settings.png",
                    "icon_guild_ball.png",
                    "panel_hamster_ball.png",
                    "btn_tupo.png",
                    "btn_xilian.png",
                    "btn_paper_task_claim.png",
                    "panel_paper_tasks.png",
                    "price_ball_zero.png",
                    "panel_equip_melt.png",
                    "btn_equip_melt_convert.png",
                    "btn_star_tasks.png",
                    "slot_empty_plus.png",
                    "btn_ball_push_1of1.png",
                    "panel_book_open.png",
                    "btn_ball_buy_confirm.png",
                    "panel_activity_hub.png",
                    "btn_back_universal.png",
                    "icon_team_bubble_universal.png",
                    "btn_battle_team.png",
                    "btn_star_path_entry.png",
                    "panel_star_path.png",
                    "btn_star_path_max.png",
                    "popup_offline_modal.png",
                    "popup_team_invite.png",
                    "btn_chat_send.png",
                    "popup_tuoguan_summary.png",
                    "slot_empty_wait_join.png",
                    "btn_like_all.png",
                    "icon_battle_team_flag.png",
                    "icon_stats_arrow_expand.png",
                    "icon_stats_arrow_collapse.png",
                    "icon_camp_shiguang.png",
                    "panel_shiguang.png",
                    "icon_shiguang_exp.png",
                    "icon_town_team_manager.png",
                    "panel_team_manager.png",
                    "btn_tm_start_match.png",
                    "panel_tm_end.png"
                )) {
                    val bmp = appContext.assets.open("templates/muffin/$assetName").use {
                        BitmapFactory.decodeStream(it)
                    }
                    assertNotNull("$assetName 必须可解码", bmp)
                    bmp!!.recycle()
                }
            } finally {
                java.io.File(java.io.File(appContext.filesDir, "learned_templates"), "$key.png").delete()
                iconA.recycle()
                iconB.recycle()
                sourceA.recycle()
                sourceB.recycle()
                pickerWithA.recycle()
                pickerWithB.recycle()
            }
        }
    }

    @Test
    fun ifNotExists_runsOnlyWhenAbsentAndSkipsWhenTemplateMissing() {
        runBlocking {
            val slotTpl = appContext.assets.open("templates/muffin/slot_empty_plus.png").use {
                BitmapFactory.decodeStream(it)
            }
            assertNotNull("slot_empty_plus.png 必须可解码", slotTpl)
            val screenWithoutSlot = createRichPatternScreen(720, 1280)
            val screenWithSlot = createRichPatternScreen(720, 1280)
            Canvas(screenWithSlot).drawBitmap(slotTpl!!, 310f, 690f, null)

            var currentFrame = screenWithoutSlot
            val engine = ScriptEngine(
                context = appContext,
                capture = object : ScreenCapture {
                    override suspend fun capture(): Bitmap = currentFrame.copy(Bitmap.Config.ARGB_8888, false)
                    override fun isReady(): Boolean = true
                },
                finder = ImageFinderImpl(appContext),
                input = object : InputSimulator {
                    override fun tap(x: Float, y: Float) {}
                    override fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {}
                    override fun longPress(x: Float, y: Float, durationMs: Long) {}
                    override fun inputText(text: String): Boolean = true
                    override fun isReady(): Boolean = true
                },
                ocr = OCREngineImpl(appContext)
            )
            val roi = RelativeRect.fromBase720(130, 660, 465, 180)
            try {
                // 1) 无空槽：应执行内部步骤
                currentFrame = screenWithoutSlot
                engine.clearLogs()
                engine.run(script {
                    ifNotExists("muffin/slot_empty_plus.png", threshold = 0.85, roi = roi) {
                        log("slot_absent_ok")
                    }
                    ifNotExists("muffin/does_not_exist_999.png", threshold = 0.85) {
                        log("missing_tpl_should_not_run")
                    }
                })
                assertEquals(ScriptEngine.State.FINISHED, engine.state.value)
                assertTrue(engine.logs.value.any { it.message == "slot_absent_ok" })
                assertTrue(engine.logs.value.none { it.message == "missing_tpl_should_not_run" })

                // 2) 有空槽：不应执行内部步骤
                currentFrame = screenWithSlot
                engine.clearLogs()
                engine.run(script {
                    ifNotExists("muffin/slot_empty_plus.png", threshold = 0.85, roi = roi) {
                        log("slot_present_should_not_run")
                    }
                })
                assertEquals(ScriptEngine.State.FINISHED, engine.state.value)
                assertTrue(engine.logs.value.none { it.message == "slot_present_should_not_run" })
            } finally {
                slotTpl.recycle()
                screenWithoutSlot.recycle()
                screenWithSlot.recycle()
            }
        }
    }

    @Test
    fun battleDurationOcr_readsHeaderFromRealPanelGeometry() {
        runBlocking {
            val ocr = OCREngine(appContext)
            assertTrue("ML Kit 中文 OCR 初始化失败", ocr.init())
            val screen = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(screen)
            canvas.drawColor(Color.rgb(55, 75, 110))
            // 模拟 6 人恶龙面板与 2 人主城面板顶栏文字
            val panelPaint = Paint().apply { color = Color.rgb(66, 85, 109) }
            canvas.drawRect(0f, 380f, 186f, 430f, panelPaint)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(250, 248, 242)
                textSize = 20f
                isFakeBoldText = true
            }
            canvas.drawText("战斗耗时 02:11", 18f, 408f, textPaint)
            try {
                val roi = com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.computeStatsHeaderRoi(
                    collapseLeftPx = 189,
                    collapseCenterYPx = 406,
                    srcW = 720,
                    srcH = 1280
                )
                val regions = ocr.recognizeRegions(screen, roi)
                val parsed = parseBattleDurationSeconds(regions)
                Log.i("WorkTimeoutOcrTest", "regions=${regions.map { it.text }} parsed=$parsed")
                assertEquals(131, parsed)
            } finally {
                screen.recycle()
                ocr.release()
            }
        }
    }

    private fun createRichPatternScreen(w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(34, 42, 60))
        val linePaint = Paint().apply {
            color = Color.rgb(58, 72, 98)
            strokeWidth = 2f
        }
        val accentPaint = Paint().apply {
            color = Color.rgb(74, 92, 124)
            strokeWidth = 3f
        }
        var y = 0
        while (y < h) {
            c.drawLine(0f, y.toFloat(), w.toFloat(), y.toFloat(), linePaint)
            y += 19
        }
        var x = 0
        while (x < w) {
            c.drawLine(x.toFloat(), 0f, x.toFloat(), h.toFloat(), linePaint)
            x += 19
        }
        var d = -h
        while (d < w + h) {
            c.drawLine(d.toFloat(), 0f, (d + h).toFloat(), h.toFloat(), accentPaint)
            d += 53
        }
        return bmp
    }

    private fun createDynamicStripedScreen(w: Int, h: Int, baseColor: Int, stripeColor: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(baseColor)
        val p = Paint().apply {
            color = stripeColor
            strokeWidth = 10f
        }
        var i = -h
        while (i < w + h) {
            c.drawLine(i.toFloat(), 0f, (i + h).toFloat(), h.toFloat(), p)
            i += 32
        }
        return bmp
    }

    private fun createDistinctButtonTemplate(w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(235, 195, 70))
        val p = Paint().apply { color = Color.rgb(65, 35, 20) }
        c.drawRect(6f, 6f, (w - 6).toFloat(), (h - 6).toFloat(), Paint().apply {
            color = Color.rgb(180, 95, 25)
            style = Paint.Style.STROKE
            strokeWidth = 4f
        })
        c.drawCircle(w / 2f, h / 2f, w / 4f, p)
        c.drawRect(w / 2f - 4f, 8f, w / 2f + 4f, (h - 8).toFloat(), Paint().apply { color = Color.WHITE })
        return bmp
    }
}
