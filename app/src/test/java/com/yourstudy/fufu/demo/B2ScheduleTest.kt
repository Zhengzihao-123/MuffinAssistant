package com.yourstudy.fufu.demo

import com.yourstudy.fufu.demo.workers.DailyMuffinWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** B2 定时延迟计算单测 */
class B2ScheduleTest {

    @Test
    fun computeDelayMs_beforeTargetSameDay() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 10, 4, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val delay = DailyMuffinWorker.computeDelayMs(now.timeInMillis, hour = 5, minute = 30)
        assertEquals(90 * 60 * 1000L, delay)
    }

    @Test
    fun computeDelayMs_afterTargetSchedulesNextDay() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 10, 6, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val delay = DailyMuffinWorker.computeDelayMs(now.timeInMillis, hour = 5, minute = 30)
        assertEquals(23 * 3600_000L + 30 * 60_000L, delay)
        assertTrue(delay > 0)
    }
}
