package com.yourstudy.fufu.demo.workers

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.yourstudy.fufu.demo.MainActivity
import com.yourstudy.fufu.demo.data.overlay.FloatingWindowService
import java.util.Calendar
import java.util.concurrent.TimeUnit

/** B2 定时启动：到点拉起 MainActivity（singleTask + auto_run extra → requestRun），finally 排下一天 */
class DailyMuffinWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val i = Intent(applicationContext, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
            putExtra("auto_run", true)
        }
        return try {
            applicationContext.startActivity(i)
            Log.i(TAG, "定时任务已触发拉起 MainActivity")
            // Android 10+ 熄屏/无悬浮窗权限时系统可能静默拦截后台 Activity 启动：补一条点击直达通知兜底
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                !FloatingWindowService.hasOverlayPermission(applicationContext)
            ) {
                Log.w(TAG, "未持有悬浮窗豁免权，后台拉起可能受 BAL 限制 → 发兜底通知")
                postFallbackNotification(applicationContext, i)
            }
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "定时拉起 MainActivity 失败: ${e.message}")
            postFallbackNotification(applicationContext, i)
            Result.failure()
        } finally {
            scheduleNext(applicationContext)
        }
    }

    private fun postFallbackNotification(context: Context, launchIntent: Intent) {
        try {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    FALLBACK_CHANNEL_ID,
                    "定时日常提醒",
                    NotificationManager.IMPORTANCE_HIGH
                )
                nm.createNotificationChannel(ch)
            }
            val pi = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(context, FALLBACK_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("麦芬每日定时已到点")
                .setContentText("后台拉起可能受限，点此打开并自动运行日常")
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            nm.notify(NOTIFICATION_ID, n)
        } catch (e: Exception) {
            Log.w(TAG, "发送兜底通知失败: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "DailyMuffinWorker"
        private const val WORK = "daily_muffin"
        private const val FALLBACK_CHANNEL_ID = "daily_muffin_fallback"
        private const val NOTIFICATION_ID = 1003

        /** 计算距离下次目标时刻（默认 05:30）的毫秒延迟（纯函数便于单测） */
        fun computeDelayMs(nowMillis: Long, hour: Int = 5, minute: Int = 30): Long {
            val now = Calendar.getInstance().apply { timeInMillis = nowMillis }
            val next = (now.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= nowMillis) add(Calendar.DAY_OF_YEAR, 1)
            }
            return next.timeInMillis - nowMillis
        }

        /** 排到下一个 05:30（日常 5 点刷新后）；每次执行完在 finally 中恰续排一次 */
        fun scheduleNext(context: Context, hour: Int = 5, minute: Int = 30) {
            val delayMs = computeDelayMs(System.currentTimeMillis(), hour, minute)
            val req = OneTimeWorkRequestBuilder<DailyMuffinWorker>()
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, req)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK)
        }
    }
}
