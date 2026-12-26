package com.yourstudy.fufu.demo

import com.yourstudy.fufu.demo.data.image.CoordinateMapper
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.data.ocr.OcrBounds
import com.yourstudy.fufu.demo.data.ocr.OcrTextRegion
import com.yourstudy.fufu.demo.data.ocr.computeRoiBounds
import com.yourstudy.fufu.demo.data.ocr.normalizeOcrText
import com.yourstudy.fufu.demo.data.ocr.selectOcrMatch
import com.yourstudy.fufu.demo.data.ocr.translateOcrBounds
import com.yourstudy.fufu.demo.script.FindTextClickStep
import com.yourstudy.fufu.demo.script.IfTextExistsStep
import com.yourstudy.fufu.demo.script.OcrSnapshotStep
import com.yourstudy.fufu.demo.script.WaitForTextStep
import com.yourstudy.fufu.demo.script.script
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** B5 OCR 数据模型、ROI 偏移翻译、文本规范化、匹配筛选与零二次缩放单测（纯 JVM 可跑） */
class B5OcrSpecTest {

    @Test
    fun roiBoundsTranslation_offsetsLocalBoxToFullFrame() {
        val roi = RelativeRect(0.25f, 0.5f, 0.5f, 0.25f)
        val roiBounds = computeRoiBounds(roi, 720, 1280)
        assertEquals(OcrBounds(180, 640, 540, 960), roiBounds)

        val translated = translateOcrBounds(
            localLeft = 12,
            localTop = 18,
            localRight = 112,
            localBottom = 58,
            roi = roi,
            srcW = 720,
            srcH = 1280
        )
        assertEquals(OcrBounds(192, 658, 292, 698), translated)
        assertEquals(242, translated.centerX)
        assertEquals(678, translated.centerY)

        val unshifted = translateOcrBounds(12, 18, 112, 58, roi = null, srcW = 720, srcH = 1280)
        assertEquals(OcrBounds(12, 18, 112, 58), unshifted)

        val clamped = computeRoiBounds(RelativeRect(-0.1f, -0.2f, 1.5f, 1.5f), 720, 1280)
        assertEquals(OcrBounds(0, 0, 720, 1280), clamped)
    }

    @Test
    fun normalizeOcrText_appliesDefaultAndCustomReplacements() {
        assertEquals("0/150", normalizeOcrText("０／１５０"))
        assertEquals("0/150", normalizeOcrText(" 0 / 150 "))
        assertEquals("(40:120)", normalizeOcrText("（４０：１２０）"))
        assertEquals("已售罄", normalizeOcrText("  已 售 磬  "))
        assertEquals("重新登录", normalizeOcrText("重 新 登 陆"))
        assertEquals("出发", normalizeOcrText("岀发"))
        assertEquals("每日体力", normalizeOcrText("每曰　休力"))
        assertEquals("每日体力 40", normalizeOcrText("每曰　休力 40"))
        assertEquals("自己", normalizeOcrText("自己"))
        assertEquals("Lv.80 恶龙", normalizeOcrText("Lv.80  恶 龙"))

        val custom = normalizeOcrText("foo  bar", mapOf("foo" to "baz"))
        assertEquals("baz bar", custom)
    }

    @Test
    fun selectOcrMatch_exactVsContainsAndMinScore() {
        val regions = listOf(
            OcrTextRegion("开始冒险", "开始冒险", 100, 200, 300, 260, score = 0.85f),
            OcrTextRegion("低分按钮", "低分按钮", 100, 300, 300, 360, score = 0.55f),
            OcrTextRegion("异常分数", "异常分数", 100, 400, 300, 460, score = Float.NaN)
        )

        assertNull("exact=true 不应匹配子串", selectOcrMatch(regions, "开始", exact = true))
        val exactHit = selectOcrMatch(regions, "开始冒险", exact = true)
        assertNotNull(exactHit)
        assertEquals(200, exactHit!!.centerX)

        val containsHit = selectOcrMatch(regions, "冒险", exact = false, minScore = 0.8f)
        assertNotNull(containsHit)
        assertEquals("开始冒险", containsHit!!.text)

        assertNull("低于 minScore 不应命中", selectOcrMatch(regions, "低分按钮", minScore = 0.7f))
        assertNull("NaN 分数不应命中", selectOcrMatch(regions, "异常分数", minScore = 0f))
        assertNull("空白查询不应命中", selectOcrMatch(regions, "   "))
    }

    @Test
    fun selectOcrMatch_picksBestScoreAndTieBreaksCleanly() {
        val candidates = listOf(
            OcrTextRegion("确定", "确定", 10, 10, 50, 30, score = 0.60f),
            OcrTextRegion("点击确定", "点击确定", 10, 50, 90, 70, score = 0.92f)
        )
        val bestByScore = selectOcrMatch(candidates, "确定", exact = false)
        assertEquals("最高分应优先", "点击确定", bestByScore?.text)

        val tiedScore = listOf(
            OcrTextRegion("请点击确定按钮", "请点击确定按钮", 10, 10, 120, 30, score = 0.90f),
            OcrTextRegion("点击确定", "点击确定", 10, 40, 100, 60, score = 0.90f),
            OcrTextRegion("确定", "确定", 10, 70, 60, 90, score = 0.90f)
        )
        val tieBreakExact = selectOcrMatch(tiedScore, "确定", exact = false)
        assertEquals("同分时精确匹配应胜出", "确定", tieBreakExact?.text)

        val tiedSubstring = tiedScore.take(2)
        assertEquals("同分且均为子串时较短文本胜出", "点击确定", selectOcrMatch(tiedSubstring, "确定")?.text)
    }

    @Test
    fun ocrRegionCoordinates_alreadyInDevicePixelsWithoutDoubleScaling() {
        val nonBaselineW = 1080
        val nonBaselineH = 1920
        val roi = RelativeRect(0.25f, 0.5f, 0.5f, 0.25f)
        val bounds = translateOcrBounds(10, 20, 110, 60, roi, nonBaselineW, nonBaselineH)
        val region = OcrTextRegion(
            text = "确认",
            rawText = "确认",
            left = bounds.left,
            top = bounds.top,
            right = bounds.right,
            bottom = bounds.bottom
        )

        assertEquals(330, region.centerX)
        assertEquals(1000, region.centerY)
        assertEquals(540f, CoordinateMapper.mapX(360f, nonBaselineW), 1e-6f)
        assertFalse(
            "OCR 中心点已是设备像素，与 CoordinateMapper 二次缩放值不同",
            CoordinateMapper.mapX(region.centerX.toFloat(), nonBaselineW) == region.centerX.toFloat()
        )
    }

    @Test
    fun textDsl_buildsExpectedStepsAndDefaults() {
        val roi = RelativeRect(0.1f, 0.2f, 0.8f, 0.3f)
        val built = script {
            findText("确定", roi = roi, exact = true, minScore = 0.7f).click()
            clickText("领取")
            waitForText("胜利", roi = roi)
            ifTextExists("体力不足", roi = roi, minScore = 0.5f) {
                tap(360, 900)
            }
            ocrSnapshot(roi = roi) {
                ifTextExists("免费") { tap(100, 200) }
            }
        }

        assertEquals(5, built.steps.size)
        val findStep = built.steps[0] as FindTextClickStep
        assertTrue(findStep.action.autoClick)
        assertEquals("确定", findStep.action.query)
        assertEquals(roi, findStep.action.roi)
        assertTrue(findStep.action.exact)
        assertEquals(0.7f, findStep.action.minScore, 1e-6f)

        val clickStep = built.steps[1] as FindTextClickStep
        assertTrue(clickStep.action.autoClick)
        assertEquals("领取", clickStep.action.query)

        val waitStep = built.steps[2] as WaitForTextStep
        assertEquals("胜利", waitStep.query)
        assertEquals(10_000L, waitStep.timeoutMs)
        assertEquals(800L, waitStep.intervalMs)
        assertTrue(waitStep.required)

        val ifStep = built.steps[3] as IfTextExistsStep
        assertEquals("体力不足", ifStep.query)
        assertEquals(0.5f, ifStep.minScore, 1e-6f)
        assertEquals(1, ifStep.inner.steps.size)

        val snapStep = built.steps[4] as OcrSnapshotStep
        assertEquals(roi, snapStep.roi)
        assertEquals(1, snapStep.inner.steps.size)
    }
}
