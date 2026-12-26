package com.yourstudy.fufu.demo.data.screencap

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.view.WindowManager

/**
 * 截屏助手
 *
 * 封装 MediaProjection + VirtualDisplay + ImageRecorder 三件套，
 * 提供"申请 → 绑定 → 截图 → 释放"完整流程。
 *
 * 使用方式：
 * 1. createIntent() 获取启动 Intent
 * 2. 用户授权后调用 bind(resultCode, data)
 * 3. capture() 同步截图（会等一帧）
 * 4. Activity onDestroy / ViewModel onCleared 时调用 release()
 */
class ScreenCaptureHelper(private val context: Context) {

    private var mediaProjection: MediaProjection? = null
    private var imageReader: ImageReader? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null

    @Volatile
    private var capturedBitmap: Bitmap? = null

    /** 最近一帧到达时间（capture 等新帧用） */
    @Volatile
    private var lastFrameAt: Long = 0L

    // 帧锁：回调换帧回收旧帧与 capture() 拷贝帧必须互斥，否则拷到一半源图被回收（P0-1c）
    private val frameLock = Any()

    @Volatile
    private var released = false

    /** MediaProjection 是否已授权绑定（真实现脚本模式依赖此状态） */
    val isBound: Boolean get() = mediaProjection != null

    private val metrics: DisplayMetrics by lazy {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val out = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(out)
        out
    }

    /**
     * 获取 MediaProjection 启动 Intent
     */
    fun createIntent(): Intent {
        val mpm = context.getSystemService(MediaProjectionManager::class.java)
            ?: error("MediaProjectionManager not available")
        return mpm.createScreenCaptureIntent()
    }

    /**
     * 在用户授权回调里绑定 MediaProjection
     */
    fun bind(resultCode: Int, data: Intent?) {
        if (data == null) {
            error("Screen capture permission data is null")
        }
        val mpm = context.getSystemService(MediaProjectionManager::class.java)
        mediaProjection = mpm.getMediaProjection(resultCode, data)

        // 启动后台线程
        handlerThread = HandlerThread("ScreenCapture").apply { start() }
        handler = Handler(handlerThread!!.looper)

        // 同一实例 release 后再 bind 时恢复接收帧（released 标记在锁内清零）
        synchronized(frameLock) { released = false }
    }

    /**
     * 同步截图：等待一帧新画面并返回其副本。
     *
     * 实现说明（#13）：ImageReader/VirtualDisplay 在 bind 后**常驻复用**，
     * 不再每次 capture 重建 —— 反复创建会导致旧 BufferQueue abandoned、
     * 旧 reader 回调竞态写回收位图，并在 MuMu(houdini) 上诱发 native SIGSEGV。
     * 等待逻辑：记录调用时刻，等到 lastFrameAt 晚于该时刻即为新帧。
     */
    fun capture(): Bitmap? {
        val projection = mediaProjection ?: return null
        ensureDisplay()
        val start = System.currentTimeMillis()
        while (lastFrameAt <= start && System.currentTimeMillis() - start < 2000) {
            Thread.sleep(50)
        }
        // 返回副本：调用方使用期间，下一帧可能正在写入原位图；拷贝在帧锁内，与回调换帧回收互斥
        return synchronized(frameLock) {
            val bmp = capturedBitmap ?: return null
            bmp.copy(Bitmap.Config.ARGB_8888, false)
        }
    }

    private fun ensureDisplay() {
        if (imageReader != null) return
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        val dpi = metrics.densityDpi
        imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2).apply {
            setOnImageAvailableListener({ reader ->
                val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                var raw: Bitmap? = null
                try {
                    val planes = image.planes
                    val buffer = planes[0].buffer
                    val pixelStride = planes[0].pixelStride
                    val rowStride = planes[0].rowStride
                    val rowPadding = rowStride - pixelStride * w

                    val created = Bitmap.createBitmap(
                        w + rowPadding / pixelStride, h,
                        Bitmap.Config.ARGB_8888
                    )
                    raw = created
                    created.copyPixelsFromBuffer(buffer)
                    // 行对齐填充列是垃圾数据，裁掉（#5 诊断修复）
                    val newBmp = if (created.width > w) {
                        Bitmap.createBitmap(created, 0, 0, w, h).also { created.recycle(); raw = null }
                    } else created
                    synchronized(frameLock) {
                        if (released) {
                            newBmp.recycle()
                        } else {
                            val old = capturedBitmap
                            capturedBitmap = newBmp
                            lastFrameAt = System.currentTimeMillis()
                            if (old !== newBmp) old?.recycle()
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    raw?.recycle()
                } finally {
                    image.close()
                }
            }, handler)
        }
        virtualDisplay = mediaProjection!!.createVirtualDisplay(
            "ScreenCapture",
            w, h, dpi,
            0,  // flags: 0 表示使用默认行为
            imageReader!!.surface, null, handler
        )
        val center = synchronized(frameLock) { capturedBitmap?.getPixel(w / 2, h / 2) }
        android.util.Log.d(
            "ScreenCapture",
            "display created ${w}x${h} 首帧中心像素=0x${center?.let { Integer.toHexString(it) }}"
        )
    }

    /**
     * 释放所有资源
     */
    fun release() {
        // 先在锁内回收当前帧并置 released：随后到达的回调帧会被直接回收，不会复活已释放的位图
        synchronized(frameLock) {
            released = true
            capturedBitmap?.recycle()
            capturedBitmap = null
        }
        virtualDisplay?.release()
        imageReader?.close()
        mediaProjection?.stop()
        handlerThread?.quitSafely()
        virtualDisplay = null
        imageReader = null
        mediaProjection = null
        handler = null
        handlerThread = null
    }
}
