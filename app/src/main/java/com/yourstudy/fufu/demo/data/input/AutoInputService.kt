package com.yourstudy.fufu.demo.data.input

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * 模拟输入服务
 *
 * 通过 Android AccessibilityService 实现模拟点击/滑动。
 *
 * 优势（相对原 APK 的 Instrumentation）：
 * - 合规（系统级 API，应用层可用）
 * - 简单（不需要 root）
 * - 支持所有手势
 *
 * 使用方式：
 * 1. 在 AndroidManifest.xml 注册
 * 2. 用户开启无障碍权限
 * 3. 调 tap(x, y) / swipe(x1, y1, x2, y2)
 */
class AutoInputService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "AutoInputService 已连接")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        Log.i(TAG, "AutoInputService 已断开")
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 不需要处理事件
    }

    override fun onInterrupt() {
        // 不需要处理中断
    }

    /**
     * 模拟点击屏幕坐标
     */
    fun tap(x: Float, y: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val path = Path()
            path.moveTo(x, y)
            // 一条极短的路径 = 点击
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 80))
                .build()
            dispatchGesture(gesture, null, null)
        }
    }

    /**
     * 模拟滑动
     */
    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 300) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val path = Path()
            path.moveTo(x1, y1)
            path.lineTo(x2, y2)
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
                .build()
            dispatchGesture(gesture, null, null)
        }
    }

    /**
     * 模拟长按
     */
    fun longPress(x: Float, y: Float, durationMs: Long = 800) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val path = Path()
            path.moveTo(x, y)
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
                .build()
            dispatchGesture(gesture, null, null)
        }
    }

    /**
     * B3 真实输入文本：优先在聚焦/可见的可编辑节点上执行 ACTION_SET_TEXT，
     * 失败时回退剪贴板 + ACTION_PASTE；找不到可编辑节点或两者均失败返回 false。
     */
    fun inputText(text: String): Boolean {
        val target = findEditableNode()
        if (target == null) {
            Log.w(TAG, "inputText 失败: 未找到可编辑节点")
            return false
        }
        return try {
            if (!target.isFocused) {
                target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            }
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                Log.i(TAG, "inputText 成功(ACTION_SET_TEXT): len=${text.length}")
                return true
            }
            // 回退：写入剪贴板并粘贴
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("fufu_input", text))
                if (target.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
                    Log.i(TAG, "inputText 成功(剪贴板+ACTION_PASTE): len=${text.length}")
                    return true
                }
            }
            Log.w(TAG, "inputText 失败: SET_TEXT 与 PASTE 均未生效")
            false
        } catch (e: Exception) {
            Log.w(TAG, "inputText 异常: ${e.message}")
            false
        } finally {
            @Suppress("DEPRECATION")
            target.recycle()
        }
    }

    private fun findEditableNode(): AccessibilityNodeInfo? {
        findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { focused ->
            if (focused.isEditable && focused.isVisibleToUser) return focused
            @Suppress("DEPRECATION")
            focused.recycle()
        }
        val roots = mutableListOf<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { roots.add(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            windows?.forEach { w -> w.root?.let { roots.add(it) } }
        }
        var fallback: AccessibilityNodeInfo? = null
        val queue = ArrayDeque<AccessibilityNodeInfo>(roots)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.isEditable && node.isVisibleToUser) {
                if (node.isFocused) {
                    fallback?.let { @Suppress("DEPRECATION") it.recycle() }
                    queue.forEach { @Suppress("DEPRECATION") it.recycle() }
                    return node
                }
                if (fallback == null) {
                    fallback = node
                    for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
                    continue
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
            @Suppress("DEPRECATION")
            node.recycle()
        }
        return fallback
    }

    companion object {
        private const val TAG = "AutoInputService"
        @Volatile
        var instance: AutoInputService? = null
            private set

        fun isReady(): Boolean = instance != null

        fun tap(x: Float, y: Float) {
            instance?.tap(x, y)
        }

        fun swipe(x1: Float, y1: Float, x2: Float, y2: Float) {
            instance?.swipe(x1, y1, x2, y2)
        }

        fun inputText(text: String): Boolean = instance?.inputText(text) ?: false
    }
}
