package com.yourstudy.fufu.demo

import com.yourstudy.fufu.demo.data.image.CoordinateMapper
import com.yourstudy.fufu.demo.data.image.MatchMethod
import com.yourstudy.fufu.demo.data.image.NmsCandidate
import com.yourstudy.fufu.demo.data.image.RecognitionMode
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.data.image.computeIoU
import com.yourstudy.fufu.demo.data.image.extractScoreCandidates
import com.yourstudy.fufu.demo.data.image.normalizeTemplateScore
import com.yourstudy.fufu.demo.data.image.parseRecognitionJson
import com.yourstudy.fufu.demo.data.image.selectPeaksWithNms
import com.yourstudy.fufu.demo.data.ocr.OcrTextRegion
import com.yourstudy.fufu.demo.data.ocr.extractOcrFractions
import com.yourstudy.fufu.demo.data.ocr.extractOcrNumbers
import com.yourstudy.fufu.demo.data.ocr.normalizeOcrText
import com.yourstudy.fufu.demo.script.ClickSavedTemplateStep
import com.yourstudy.fufu.demo.script.FindAllImagesStep
import com.yourstudy.fufu.demo.script.FindTargetStep
import com.yourstudy.fufu.demo.script.FrameSnapshotStep
import com.yourstudy.fufu.demo.script.IfColorExistsStep
import com.yourstudy.fufu.demo.script.IfFractionBelowStep
import com.yourstudy.fufu.demo.script.IfNumberAtMostStep
import com.yourstudy.fufu.demo.script.IfTargetStep
import com.yourstudy.fufu.demo.script.RepeatUntilTextStep
import com.yourstudy.fufu.demo.script.SaveTemplateCropStep
import com.yourstudy.fufu.demo.script.WaitTargetStep
import com.yourstudy.fufu.demo.script.script
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 通用轻量定位与 OCR 底座纯 JVM 单元测试：
 * 1. RecognitionRegistry JSON 解析、base720 坐标、三模式与脏字段安全回退
 * 2. NMS 去重、IoU 计算与 SQDIFF/NaN 分数归一化
 * 3. OcrModels 分数/数字抽取与游戏错字替换
 * 4. 新版统一帧快照与目标 DSL 构建验证
 */
class RecognitionCoreSpecTest {

    @Test
    fun base720_and_assetScale_behaveCorrectly() {
        assertEquals(1.0f, CoordinateMapper.assetScale(720), 1e-6f)
        assertEquals(1.5f, CoordinateMapper.assetScale(1080), 1e-6f)
        assertEquals(1.0f, CoordinateMapper.assetScale(0), 1e-6f)

        val rect = RelativeRect.fromBase720(72, 128, 360, 640)
        assertEquals(0.1f, rect.left, 1e-5f)
        assertEquals(0.1f, rect.top, 1e-5f)
        assertEquals(0.5f, rect.width, 1e-5f)
        assertEquals(0.5f, rect.height, 1e-5f)

        val clamped = RelativeRect.fromBase720(700, 1200, 100, 200)
        assertTrue(clamped.left + clamped.width <= 1.0001f)
        assertTrue(clamped.top + clamped.height <= 1.0001f)
    }

    @Test
    fun parseRecognitionJson_parsesAllModesAndFallsBackSafely() {
        val sampleJson = """
            {
              "version": 1,
              "targets": {
                "confirm_btn": {
                  "mode": "template",
                  "template": "muffin/btn_queding.png",
                  "threshold": 0.85,
                  "base720": [72, 640, 360, 256]
                },
                "masked_badge": {
                  "template": "muffin/icon_trial.png",
                  "useMask": true,
                  "maxMatches": 4,
                  "iouThreshold": 0.4,
                  "roi": { "base720": [0, 128, 720, 640] }
                },
                "stamina_text": {
                  "mode": "ocr",
                  "text": "体力",
                  "exact": true,
                  "minScore": 0.65,
                  "roi": [0.1, 0.2, 0.5, 0.1]
                },
                "red_dot_color": {
                  "mode": "color",
                  "color": "#FF2200",
                  "tolerance": 25
                },
                "invalid_threshold_entry": {
                  "mode": "template",
                  "template": "muffin/btn_claim.png",
                  "threshold": 9.9,
                  "method": "sqdiff_normed"
                },
                "broken_empty_entry": {
                  "mode": "template"
                }
              }
            }
        """.trimIndent()

        val map = parseRecognitionJson(sampleJson)
        assertEquals(5, map.size)
        assertNull(map["broken_empty_entry"])

        val confirm = map["confirm_btn"]
        assertNotNull(confirm)
        assertEquals(RecognitionMode.TEMPLATE, confirm!!.mode)
        assertEquals("muffin/btn_queding.png", confirm.template)
        assertEquals(0.85, confirm.threshold, 1e-6)
        assertEquals(0.1f, confirm.roi!!.left, 1e-5f)
        assertEquals(0.5f, confirm.roi!!.top, 1e-5f)

        val masked = map["masked_badge"]!!
        assertEquals(RecognitionMode.TEMPLATE, masked.mode)
        assertTrue(masked.useMask)
        assertEquals(MatchMethod.CCORR_NORMED, masked.method)
        assertEquals(4, masked.maxMatches)
        assertEquals(0.4, masked.iouThreshold, 1e-6)
        assertEquals(0.1f, masked.roi!!.top, 1e-5f)

        val ocrTarget = map["stamina_text"]!!
        assertEquals(RecognitionMode.OCR, ocrTarget.mode)
        assertEquals("体力", ocrTarget.text)
        assertTrue(ocrTarget.exact)
        assertEquals(0.65f, ocrTarget.minScore, 1e-5f)

        val colorTarget = map["red_dot_color"]!!
        assertEquals(RecognitionMode.COLOR, colorTarget.mode)
        assertEquals(0xFFFF2200.toInt(), colorTarget.color)
        assertEquals(25, colorTarget.tolerance)

        val invalidThr = map["invalid_threshold_entry"]!!
        assertEquals(0.8, invalidThr.threshold, 1e-6)
        assertEquals(MatchMethod.SQDIFF_NORMED, invalidThr.method)

        assertTrue(parseRecognitionJson("{ not valid json").isEmpty())
        assertTrue(parseRecognitionJson("").isEmpty())
    }

    @Test
    fun nms_and_sqdiffNormalization_workDeterministically() {
        assertEquals(0.95f, normalizeTemplateScore(0.05f, MatchMethod.SQDIFF_NORMED), 1e-5f)
        assertEquals(1.0f, normalizeTemplateScore(0.0f, MatchMethod.SQDIFF_NORMED), 1e-5f)
        assertFalse(normalizeTemplateScore(Float.NaN, MatchMethod.CCORR_NORMED).isFinite())
        assertFalse(normalizeTemplateScore(Float.POSITIVE_INFINITY, MatchMethod.CCOEFF_NORMED).isFinite())
        assertFalse(normalizeTemplateScore(-1e9f, MatchMethod.SQDIFF_NORMED).isFinite())

        val boxA = NmsCandidate(100, 100, 40, 40, 0.95f)
        val boxANear = NmsCandidate(104, 104, 40, 40, 0.90f)
        val boxB = NmsCandidate(260, 300, 40, 40, 0.88f)
        assertTrue(computeIoU(boxA, boxANear) > 0.5)
        assertEquals(0.0, computeIoU(boxA, boxB), 1e-6)

        val picked = selectPeaksWithNms(listOf(boxANear, boxB, boxA), maxMatches = 5, iouThreshold = 0.5)
        assertEquals(2, picked.size)
        assertEquals(100, picked[0].left)
        assertEquals(260, picked[1].left)

        // 验证 extractScoreCandidates：SQDIFF 低值转高分、NaN 免疫、ROI 坐标平移与多峰 NMS
        val cols = 12
        val rows = 10
        val scores = FloatArray(cols * rows) { 0.85f }
        // 峰 1 位于 (c=2, r=2)，邻近 (c=3, r=2) 应被 NMS 抑制
        scores[2 * cols + 2] = 0.04f
        scores[2 * cols + 3] = 0.08f
        // 峰 2 位于 (c=9, r=7)
        scores[7 * cols + 9] = 0.10f
        // 注入 NaN 脏值不应导致崩溃或误命中
        scores[4 * cols + 4] = Float.NaN

        val multi = extractScoreCandidates(
            scores = scores,
            cols = cols,
            rows = rows,
            templateWidth = 20,
            templateHeight = 20,
            originX = 50,
            originY = 100,
            threshold = 0.85,
            method = MatchMethod.SQDIFF_NORMED,
            maxMatches = 4,
            iouThreshold = 0.4
        )
        assertEquals(2, multi.size)
        assertEquals(52, multi[0].left)
        assertEquals(102, multi[0].top)
        assertEquals(0.96f, multi[0].score, 1e-4f)
        assertEquals(59, multi[1].left)
        assertEquals(107, multi[1].top)
        assertEquals(0.90f, multi[1].score, 1e-4f)
    }

    @Test
    fun ocrExtractors_parseFractionsNumbersAndTypos() {
        fun mkRegion(raw: String, score: Float = 0.92f) = OcrTextRegion(
            text = normalizeOcrText(raw),
            rawText = raw,
            left = 10,
            top = 20,
            right = 210,
            bottom = 60,
            score = score
        )

        val regions = listOf(
            mkRegion("体カ 38 ／ 40"),
            mkRegion("每曰限贝 2/3"),
            mkRegion("(0/150)"),
            mkRegion("第1关 消费 1,250 星镄"),
            mkRegion("Lv.710"),
            mkRegion("低置信度 999", score = 0.2f),
            mkRegion("无数字文本")
        )

        val fractions = extractOcrFractions(regions, minScore = 0.5f)
        assertEquals(3, fractions.size)
        assertEquals(38, fractions[0].current)
        assertEquals(40, fractions[0].max)
        assertEquals(2, fractions[1].current)
        assertEquals(3, fractions[1].max)
        assertEquals(0, fractions[2].current)
        assertEquals(150, fractions[2].max)

        val limitedFractions = extractOcrFractions(regions, minScore = 0.5f, keyword = "限购")
        assertEquals(1, limitedFractions.size)
        assertEquals(2, limitedFractions[0].current)

        val diamondPrices = extractOcrNumbers(regions, keyword = "星钻", minScore = 0.5f)
        assertEquals(listOf(1250, 1), diamondPrices.map { it.value })

        val levels = extractOcrNumbers(listOf(mkRegion("Lv.710")), keyword = "Lv")
        assertEquals(listOf(710), levels.map { it.value })

        assertTrue(extractOcrNumbers(regions, keyword = "星钻", minScore = 0.99f).isEmpty())
    }

    @Test
    fun dsl_buildsNewFrameSnapshotTargetAndNumericSteps() {
        val s = script {
            frameSnapshot(RelativeRect.fromBase720(0, 100, 720, 600)) {
                ifTarget("common_confirm_btn") {
                    clickTarget("common_confirm_btn")
                }
                findAllImages("muffin/dot_red_small.png", maxMatches = 6).clickAllMatches()
                ifNumberAtMost(maxInclusive = 200, keyword = "星钻") {
                    waitTarget("common_claim_btn", timeoutMs = 3000L)
                }
                ifFractionBelow(keyword = "每日限购") {
                    log("还有购买次数")
                }
            }
            repeatUntilText("开始托管", maxAttempts = 0, intervalMs = -50L) {
                log("点击托管")
            }
            ifColorExists(0x112233, tolerance = 40) {
                saveTemplateCrop("wish_key", RelativeRect.fromBase720(110, 272, 64, 64))
                clickSavedTemplate("wish_key", offsetY = 45, onHit = { log("hit") }, onMiss = { log("miss") })
            }
        }

        assertEquals(3, s.steps.size)
        val snap = s.steps[0] as FrameSnapshotStep
        assertEquals(4, snap.inner.steps.size)
        val ifT = snap.inner.steps[0] as IfTargetStep
        assertTrue(ifT.inner.steps[0] is FindTargetStep)
        assertTrue(snap.inner.steps[1] is FindAllImagesStep)
        val numGate = snap.inner.steps[2] as IfNumberAtMostStep
        assertTrue(numGate.inner.steps[0] is WaitTargetStep)
        assertTrue(snap.inner.steps[3] is IfFractionBelowStep)

        val repeat = s.steps[1] as RepeatUntilTextStep
        assertEquals("开始托管", repeat.query)
        assertEquals(1, repeat.maxAttempts)
        assertEquals(0L, repeat.intervalMs)
        assertEquals(1, repeat.action.steps.size)

        val colorStep = s.steps[2] as IfColorExistsStep
        assertTrue(colorStep.inner.steps[0] is SaveTemplateCropStep)
        val savedClick = colorStep.inner.steps[1] as ClickSavedTemplateStep
        assertEquals("wish_key", savedClick.key)
        assertEquals(45, savedClick.offsetY)
    }
}
