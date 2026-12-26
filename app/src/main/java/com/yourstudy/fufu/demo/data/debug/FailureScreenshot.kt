package com.yourstudy.fufu.demo.data.debug

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.io.File
import java.io.FileOutputStream

/**
 * 失败截图留证（B1）：终局失败时把当前帧存到外部专属目录 debug/failures/，只留最近 20 张。
 * 同步保存：调用方必须在回收位图前调用。任何异常只记日志不抛出（留证不能反过来搞挂脚本）。
 */
object FailureScreenshot {

    private const val KEEP = 20
    private const val TAG = "FailureScreenshot"

    /** @return 落盘绝对路径，失败返回 null */
    fun save(context: Context, bitmap: Bitmap, tag: String): String? =
        saveToSubDir(context = context, bitmap = bitmap, subDir = "failures", prefix = "fail", tag = tag)

    /** 通用调试截图落盘入口（复用 KEEP=20 滚动淘汰），供失败截图与画框诊断共用。 */
    fun saveToSubDir(
        context: Context,
        bitmap: Bitmap,
        subDir: String,
        prefix: String,
        tag: String
    ): String? {
        return try {
            val dir = File(context.getExternalFilesDir("debug"), subDir).apply { mkdirs() }
            val safeTag = tag.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
            val safePrefix = prefix.replace(Regex("[^A-Za-z0-9_-]"), "_").take(16)
            val file = File(dir, "${safePrefix}_${System.currentTimeMillis()}_$safeTag.png")
            val ok = FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
            if (!ok) {
                Log.w(TAG, "压缩失败: ${file.absolutePath}")
                return null
            }
            prune(dir)
            file.absolutePath
        } catch (e: Exception) {
            Log.w(TAG, "保存截图异常($subDir): ${e.message}")
            null
        }
    }

    private fun prune(dir: File) {
        try {
            // 文件系统 mtime 常为秒级粒度，同秒多次失败按含毫秒的文件名倒序兜底
            val files = dir.listFiles()
                ?.sortedWith(compareByDescending<File> { it.lastModified() }.thenByDescending { it.name })
                ?: return
            files.drop(KEEP).forEach { it.delete() }
        } catch (e: Exception) {
            Log.w(TAG, "清理旧截图失败: ${e.message}")
        }
    }
}
