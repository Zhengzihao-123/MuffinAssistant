package com.yourstudy.fufu.demo

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.ocr.OcrTextRegion
import com.yourstudy.fufu.demo.data.ocr.formatDurationMmSs
import com.yourstudy.fufu.demo.data.ocr.parseBattleDurationSeconds
import com.yourstudy.fufu.demo.script.WorkLoopStep
import com.yourstudy.fufu.demo.script.script
import com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks
import com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.runWorkLoop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkTimeoutLogicTest {

    @Test
    fun parseBattleDurationSeconds_handlesRealAndNoisyOcr() {
        assertEquals(0, parseBattleDurationSeconds("战斗耗时 00:00"))
        assertEquals(5, parseBattleDurationSeconds("战斗耗时 00:05"))
        assertEquals(27, parseBattleDurationSeconds("战斗耗时00:27"))
        assertEquals(69, parseBattleDurationSeconds("战斗耗时 01:09"))
        assertEquals(131, parseBattleDurationSeconds("战斗耗时 02:11"))
        assertEquals(68, parseBattleDurationSeconds("战斗耗时 01：08"))
        assertEquals(15, parseBattleDurationSeconds("战斗耗时 0O:l5"))
        assertEquals(131, parseBattleDurationSeconds("02 ; 11"))
        assertEquals(754, parseBattleDurationSeconds("12:34"))

        // 非法或无关文本返回 null
        assertNull(parseBattleDurationSeconds(""))
        assertNull(parseBattleDurationSeconds("战斗耗时 00:75"))
        assertNull(parseBattleDurationSeconds("等级128"))
        assertNull(parseBattleDurationSeconds("3.9京/秒"))
        assertNull(parseBattleDurationSeconds("123:45"))

        val regions = listOf(
            OcrTextRegion("玩家A...", "玩家A...", 0, 0, 80, 20, score = 0.9f),
            OcrTextRegion("战斗耗时 01:09", "战斗耗时 01:09", 0, 0, 180, 30, score = 0.95f)
        )
        assertEquals(69, parseBattleDurationSeconds(regions))
        assertEquals("02:11", formatDurationMmSs(131))
        assertEquals("00:00", formatDurationMmSs(-5))
    }

    @Test
    fun shouldPollBattleStats_honorsCadenceAndNearThreshold() {
        // 禁用时不采样
        assertFalse(WorkLoopTasks.shouldPollBattleStats(0, 50_000L, 0L, null))
        // 首次立即采样
        assertTrue(WorkLoopTasks.shouldPollBattleStats(120, 10_000L, 0L, null))
        // 常规 10s 间隔
        assertFalse(WorkLoopTasks.shouldPollBattleStats(120, 15_000L, 10_000L, 20))
        assertTrue(WorkLoopTasks.shouldPollBattleStats(120, 20_000L, 10_000L, 20))
        // 临近阈值（剩余 <= 15s）加密到 3s
        assertFalse(WorkLoopTasks.shouldPollBattleStats(120, 12_500L, 10_000L, 108))
        assertTrue(WorkLoopTasks.shouldPollBattleStats(120, 13_000L, 10_000L, 108))
        // 短阈值（20s）按 max(3s, budget/4) = 5s
        assertFalse(WorkLoopTasks.shouldPollBattleStats(20, 14_000L, 10_000L, 0))
        assertTrue(WorkLoopTasks.shouldPollBattleStats(20, 15_000L, 10_000L, 0))
    }

    @Test
    fun shouldCheckTownStatsExpand_checksInitiallyAndEvery30Seconds() {
        assertFalse(WorkLoopTasks.shouldCheckTownStatsExpand(false, 100_000L, 0L))
        assertTrue(WorkLoopTasks.shouldCheckTownStatsExpand(true, 10_000L, 0L))
        assertFalse(WorkLoopTasks.shouldCheckTownStatsExpand(true, 25_000L, 10_000L))
        assertTrue(WorkLoopTasks.shouldCheckTownStatsExpand(true, 40_000L, 10_000L))
    }

    @Test
    fun computeStatsHeaderRoi_anchorsDirectlyLeftOfCollapseTabAcrossPlayerCounts() {
        // 实测 720x1280 6人恶龙：< 左边界 x=189、中心 y=406，标题 y=395..409
        val dragonRoi = WorkLoopTasks.computeStatsHeaderRoi(
            collapseLeftPx = 189,
            collapseCenterYPx = 406,
            srcW = 720,
            srcH = 1280
        )
        assertEquals(0f, dragonRoi.left, 0.0001f)
        assertEquals(187f / 720f, dragonRoi.width, 0.001f)
        assertTrue(dragonRoi.top * 1280f <= 395f && (dragonRoi.top + dragonRoi.height) * 1280f >= 409f)

        // 实测 720x1280 2人主城：< 左边界 x=189、中心 y=552，标题 y=480..495
        val townRoi = WorkLoopTasks.computeStatsHeaderRoi(
            collapseLeftPx = 189,
            collapseCenterYPx = 552,
            srcW = 720,
            srcH = 1280
        )
        assertTrue(townRoi.top * 1280f <= 480f && (townRoi.top + townRoi.height) * 1280f >= 495f)
    }

    @Test
    fun decideWorkTimeoutAction_handlesPrepAndBattleThresholds() {
        assertEquals(
            WorkLoopTasks.WorkTimeoutAction.NONE,
            WorkLoopTasks.decideWorkTimeoutAction(120, 119, 120, 100)
        )
        assertEquals(
            WorkLoopTasks.WorkTimeoutAction.PREP_TIMEOUT,
            WorkLoopTasks.decideWorkTimeoutAction(120, 120, 120, 0)
        )
        assertEquals(
            WorkLoopTasks.WorkTimeoutAction.BATTLE_TIMEOUT,
            WorkLoopTasks.decideWorkTimeoutAction(0, 500, 120, 120)
        )
    }

    @Test
    fun muffinConfig_timeoutDefaultsAndSanitize() {
        val def = MuffinConfig()
        assertFalse(def.enablePrepTimeout)
        assertFalse(def.enableBattleTimeout)
        assertEquals(120, def.prepTimeoutSec)
        assertEquals(120, def.battleTimeoutSec)

        val clamped = MuffinConfig.sanitize(
            def.copy(prepTimeoutSec = 1, battleTimeoutSec = 9999)
        )
        assertEquals(MuffinConfig.MIN_TIMEOUT_SEC, clamped.prepTimeoutSec)
        assertEquals(MuffinConfig.MAX_TIMEOUT_SEC, clamped.battleTimeoutSec)
    }

    @Test
    fun workLoop_wiresTimeoutSecondsOnlyWhenEnabled() {
        val offStep = script {
            runWorkLoop(MuffinConfig())
        }.steps.single() as WorkLoopStep
        assertEquals(0, offStep.prepTimeoutSec)
        assertEquals(0, offStep.battleTimeoutSec)

        val onStep = script {
            runWorkLoop(
                MuffinConfig(
                    enablePrepTimeout = true,
                    prepTimeoutSec = 90,
                    enableBattleTimeout = true,
                    battleTimeoutSec = 150
                )
            )
        }.steps.single() as WorkLoopStep
        assertEquals(90, onStep.prepTimeoutSec)
        assertEquals(150, onStep.battleTimeoutSec)
        assertTrue(onStep.onPrepTimeout.steps.isNotEmpty())
        assertTrue(onStep.onBattleTimeout.steps.isNotEmpty())
    }
}
