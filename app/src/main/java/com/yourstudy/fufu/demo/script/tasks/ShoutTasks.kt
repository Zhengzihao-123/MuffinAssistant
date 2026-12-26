package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.TaskNav.withTownEntry

/**
 * 世界频道喊话任务（Seg8）：真实输入 + ifLastInputOk + 可配置重复次数/间隔/前缀。
 */
object ShoutTasks {

    private const val WATCHDOG_SAFE_CHUNK_MS = 180_000L

    /** 组合前缀与喊话正文；仅前缀或正文非空时保留，避免多余空格 */
    fun buildShoutMessage(cfg: MuffinConfig): String {
        val prefix = cfg.shoutPrefix.trim()
        val body = cfg.shoutText.trim()
        return when {
            prefix.isEmpty() -> body
            body.isEmpty() -> prefix
            else -> "$prefix $body"
        }
    }

    /** 段8：世界频道喊话（支持 repeatCount 次与 shoutIntervalSec 间隔） */
    fun ScriptBuilder.runWorldShout(cfg: MuffinConfig) {
        if (!cfg.doShout) return

        val message = buildShoutMessage(cfg)
        if (message.isEmpty()) {
            log("【收尾】喊话文案为空，跳过世界喊话")
            return
        }
        val repeatCount = cfg.shoutRepeatCount.coerceIn(
            MuffinConfig.MIN_SHOUT_REPEAT,
            MuffinConfig.MAX_SHOUT_REPEAT
        )
        val intervalSec = cfg.shoutIntervalSec.coerceIn(
            MuffinConfig.MIN_SHOUT_INTERVAL_SEC,
            MuffinConfig.MAX_SHOUT_INTERVAL_SEC
        )
        val intervalDesc = if (repeatCount > 1) "，间隔 ${intervalSec}s" else ""
        log("【收尾】发送喊话（共 $repeatCount 次$intervalDesc）")
        if (cfg.enableDetailedLog) {
            log("喊话内容: \"$message\"")
        }

        withTownEntry("世界喊话") {
            for (round in 1..repeatCount) {
                if (round > 1) {
                    log("等待喊话间隔 ${intervalSec}s 后发送第 $round/$repeatCount 次")
                    waitWithWatchdogKeepAlive(intervalSec)
                    ifExists("muffin/popup_victory.png") { tap(360, 1100); sleep(600) }
                    ifExists("muffin/popup_offline.png") { tap(360, 1100); sleep(600) }
                }
                tap(360, 1190)      // 切回冒险主界面
                sleep(1200)
                tap(120, 1020)      // 唤起主城聊天条与展开箭头
                sleep(800)
                tap(34, 796)        // 展开全屏聊天面板
                sleep(1500)
                tap(260, 1173)      // 点击输入框弹出系统 EditText 输入条
                sleep(1200)
                inputText(message)
                sleep(600)
                ifLastInputOk {
                    tap(616, 1216)  // 点输入条右侧「确定」回填游戏输入框
                    sleep(600)
                    tap(580, 1173)
                    log("已点击发送喊话（$round/$repeatCount）")
                    sleep(1000)
                }
                tap(105, 88)        // 收起聊天面板
                sleep(800)
            }
        }
    }

    /**
     * 长间隔（如 1800s）分段休眠并轻点冒险底栏刷新引擎进度心跳，
     * 防止 MainViewModel 的 7 分钟静默看门狗在正常喊话间隔期内误重启脚本。
     */
    private fun ScriptBuilder.waitWithWatchdogKeepAlive(totalSec: Int) {
        var remainingMs = totalSec * 1000L
        while (remainingMs > 0L) {
            val chunk = minOf(remainingMs, WATCHDOG_SAFE_CHUNK_MS)
            sleep(chunk)
            remainingMs -= chunk
            if (remainingMs > 0L) {
                ifExists("muffin/popup_victory.png") { tap(360, 1100); sleep(500) }
                ifExists("muffin/popup_offline.png") { tap(360, 1100); sleep(500) }
                tap(360, 1190)
            }
        }
    }
}
