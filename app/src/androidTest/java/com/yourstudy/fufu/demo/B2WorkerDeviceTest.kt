package com.yourstudy.fufu.demo

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.yourstudy.fufu.demo.workers.DailyMuffinWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** B2 真机验收：验证 DailyMuffinWorker 执行后在 finally 续排下一次定时任务 */
@RunWith(AndroidJUnit4::class)
class B2WorkerDeviceTest {

    @Test
    fun dailyWorker_executesAndSchedulesNext() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val wm = WorkManager.getInstance(ctx)
        DailyMuffinWorker.cancel(ctx)

        val req = OneTimeWorkRequestBuilder<DailyMuffinWorker>()
            .setInitialDelay(2, TimeUnit.SECONDS)
            .build()
        wm.enqueue(req)

        val deadline = System.currentTimeMillis() + 15_000
        var state: WorkInfo.State? = null
        while (System.currentTimeMillis() < deadline) {
            state = wm.getWorkInfoById(req.id).get()?.state
            if (state == WorkInfo.State.SUCCEEDED || state == WorkInfo.State.FAILED) break
            Thread.sleep(500)
        }
        assertEquals("DailyMuffinWorker 应在 15s 内执行成功", WorkInfo.State.SUCCEEDED, state)

        val nextInfos = wm.getWorkInfosForUniqueWork("daily_muffin").get()
        assertTrue("finally 中应续排 daily_muffin 下一次任务", nextInfos.any { it.state == WorkInfo.State.ENQUEUED })
        DailyMuffinWorker.cancel(ctx)
    }
}
