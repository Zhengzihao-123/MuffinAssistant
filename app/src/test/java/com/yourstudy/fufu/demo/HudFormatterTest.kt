package com.yourstudy.fufu.demo

import com.yourstudy.fufu.demo.data.overlay.HudFormatter
import com.yourstudy.fufu.demo.script.ScriptEngine.LogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HudFormatterTest {

    @Test
    fun summarize_filtersLowLevelNoiseAndTranslatesToFriendlyStatus() {
        assertNull(HudFormatter.summarizeMessage(LogEntry(1L, "DEBUG", "[1/186] click")))
        assertNull(HudFormatter.summarizeMessage(LogEntry(2L, "OK", "点击 (360, 743)")))
        assertNull(HudFormatter.summarizeMessage(LogEntry(3L, "OK", "滑动 (360, 900) -> (360, 300) 300ms")))
        assertNull(HudFormatter.summarizeMessage(LogEntry(4L, "INFO", "[PERF] 截图=6280次 找图=6213次")))
        assertNull(HudFormatter.summarizeMessage(LogEntry(5L, "INFO", "恶龙参数：threshold=0.75，胜利标题 ROI=(0.2,0.03)")))

        assertEquals(
            "OK" to "匹配模板成功…",
            HudFormatter.summarizeMessage(LogEntry(6L, "OK", "等待图片 'btn_kaishi.png' 成功 @ 230ms @ (360, 743) score=0.99"))
        )
        assertEquals(
            "INF" to "正在执行恶龙日常…",
            HudFormatter.summarizeMessage(LogEntry(7L, "INFO", "【恶龙日常】开始（匹配=true，正常场次=3）"))
        )
        assertEquals(
            "OK" to "麦乐兽强化已完成",
            HudFormatter.summarizeMessage(LogEntry(8L, "INFO", "【麦乐兽强化】完成"))
        )
        assertEquals(
            "WRN" to "月签到已跳过",
            HudFormatter.summarizeMessage(LogEntry(9L, "INFO", "【月签到】已关闭，跳过"))
        )
        assertEquals(
            "OK" to "全部任务已完成",
            HudFormatter.summarizeMessage(LogEntry(10L, "INFO", "=== 脚本完成 ==="))
        )
    }

    @Test
    fun buildHudLines_deduplicatesConsecutiveMatchesAndCapsAtFour() {
        val entries = listOf(
            LogEntry(1000L, "INFO", "【恶龙日常】开始（匹配=true）"),
            LogEntry(2000L, "OK", "点击 (360, 743)"),
            LogEntry(3000L, "OK", "等待图片 'a.png' 成功 @ 100ms"),
            LogEntry(4000L, "OK", "等待图片 'b.png' 成功 @ 120ms"),
            LogEntry(5000L, "INFO", "【恶龙日常】完成"),
            LogEntry(6000L, "INFO", "【秘境之间】开始"),
            LogEntry(7000L, "INFO", "【猫猫烤箱】完成")
        )
        val lines = HudFormatter.buildHudLines(entries, maxLines = 4) { "T${it / 1000}" }
        assertEquals(4, lines.size)
        assertEquals("匹配模板成功…", lines[0].text)
        assertEquals("T4", lines[0].time)
        assertEquals("恶龙日常已完成", lines[1].text)
        assertEquals("正在执行秘境之间…", lines[2].text)
        assertEquals("猫猫烤箱已完成", lines[3].text)
        assertEquals("猫猫烤箱", HudFormatter.resolveCurrentStage(entries))
    }
}
