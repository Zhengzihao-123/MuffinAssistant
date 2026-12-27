package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.TaskNav.withTownEntry

/**
 * 世界频道喊话与通用聊天发送（实测 720×1280 2026-12-27）：
 * - 唤起底部频道栏 `(120, 960)` → 点 `^` `(34, 794)` 展开全屏聊天面板；
 * - 验证 `btn_chat_send.png`（发送蓝钮，正样本 1.000 / 负样本 ≤0.429）；
 * - 按需点 `世界 (202, 90)` → 点全屏输入框中心 `(283, 1209)`（修复旧版 `(260, 1173)` 偏高 36px 导致 EditText 未弹出）；
 * - `inputText` 成功后点系统 `确定 (616, 1216)` → 点 `发送 (581, 1209)` → 点 `v (105, 92)` 收起面板。
 */
object ShoutTasks {

    private const val WATCHDOG_SAFE_CHUNK_MS = 180_000L
    const val TPL_CHAT_SEND = "muffin/btn_chat_send.png"
    const val CHAT_REVEAL_X = 120
    const val CHAT_REVEAL_Y = 960
    const val CHAT_EXPAND_X = 34
    const val CHAT_EXPAND_Y = 794
    const val CHAT_WORLD_TAB_X = 202
    const val CHAT_WORLD_TAB_Y = 90
    const val CHAT_INPUT_X = 283
    const val CHAT_INPUT_Y = 1209
    const val CHAT_INPUT_HIGH_Y = 1173
    const val CHAT_CONFIRM_X = 616
    const val CHAT_CONFIRM_Y = 1216
    const val CHAT_SEND_X = 581
    const val CHAT_SEND_Y = 1209
    const val CHAT_SEND_HIGH_Y = 1173
    const val CHAT_COLLAPSE_X = 105
    const val CHAT_COLLAPSE_Y = 92
    // 实测主城/秘境/梦魇三场景通用底部快捷「点击输入...」条位置一致 (x=24..224, y=1100..1135)
    const val MINI_CHAT_INPUT_X = 121
    const val MINI_CHAT_INPUT_Y = 1117

    // 实测全屏聊天底栏存在两档高度（1173 与 1209，相差 36px）：宽 ROI 判展开，上下分区精确点输入框与发送钮
    private val chatSendRoi = RelativeRect.fromBase720(495, 1135, 170, 115)
    private val chatSendHighRoi = RelativeRect.fromBase720(495, 1135, 170, 70)
    private val chatSendLowRoi = RelativeRect.fromBase720(495, 1175, 170, 75)
    private val offlineCardHeaderRoi = RelativeRect.fromBase720(220, 260, 280, 120)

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

    /** 组合打工世界喊话：前缀(0~25字) + 职业职能 + 可选补充尾巴 */
    fun buildWorkShoutMessage(cfg: MuffinConfig): String {
        val jobRole = "${cfg.shoutJob}${cfg.shoutRole}".trim()
        return listOf(cfg.shoutPrefix.trim(), jobRole, cfg.shoutText.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
    }

    /**
     * 通过底部通用「点击输入... (121,1117)」直接发送消息（实测主城/秘境/梦魇坐标一致，
     * 点系统输入条右侧「确定 (616,1216)」即自动发出并收起；适用于无左侧频道列表的战斗进本喊话）。
     */
    fun ScriptBuilder.sendQuickChatMessage(message: String) {
        if (message.isBlank()) return
        tap(MINI_CHAT_INPUT_X, MINI_CHAT_INPUT_Y)
        sleep(1200)
        inputText(message)
        sleep(600)
        ifLastInputOk {
            tap(CHAT_CONFIRM_X, CHAT_CONFIRM_Y)
            log("已通过快捷输入框发送：$message")
            sleep(900)
        }
    }

    /** 发送一条聊天消息（主动展开全屏聊天并验证发送蓝钮，兼容底栏 1173/1209 两档高度） */
    fun ScriptBuilder.sendWorldChatMessage(message: String, switchToWorld: Boolean = true) {
        if (message.isBlank()) return
        // 若面板尚未展开则依次唤起频道栏并点「^」展开
        ifNotExists(TPL_CHAT_SEND, threshold = 0.80, roi = chatSendRoi) {
            tap(CHAT_REVEAL_X, CHAT_REVEAL_Y)
            sleep(1100)
            tap(CHAT_EXPAND_X, CHAT_EXPAND_Y)
            sleep(1400)
        }
        // 首次展开被战斗特效吞掉时重试一次
        ifNotExists(TPL_CHAT_SEND, threshold = 0.80, roi = chatSendRoi) {
            tap(CHAT_REVEAL_X, CHAT_REVEAL_Y)
            sleep(900)
            tap(CHAT_EXPAND_X, CHAT_EXPAND_Y)
            sleep(1400)
        }
        ifExists(TPL_CHAT_SEND, threshold = 0.80, roi = chatSendRoi) {
            if (switchToWorld) {
                tap(CHAT_WORLD_TAB_X, CHAT_WORLD_TAB_Y)
                sleep(500)
            }
            ifExists(TPL_CHAT_SEND, threshold = 0.80, roi = chatSendHighRoi) {
                tap(CHAT_INPUT_X, CHAT_INPUT_HIGH_Y)
            }
            ifNotExists(TPL_CHAT_SEND, threshold = 0.80, roi = chatSendHighRoi) {
                ifExists(TPL_CHAT_SEND, threshold = 0.80, roi = chatSendLowRoi) {
                    tap(CHAT_INPUT_X, CHAT_INPUT_Y)
                }
            }
            sleep(1300)
            inputText(message)
            sleep(600)
            ifLastInputOk {
                tap(CHAT_CONFIRM_X, CHAT_CONFIRM_Y) // 点系统输入条右侧「确定」回填游戏输入框
                sleep(600)
                // 动态点击当前实际高度的蓝色「发送」按钮（兼容 1173 / 1209 两档底栏）
                findImage(TPL_CHAT_SEND, threshold = 0.80, roi = chatSendRoi).click()
                log("已点击发送聊天消息：$message")
                sleep(900)
            }
            tap(CHAT_COLLAPSE_X, CHAT_COLLAPSE_Y)   // 收起全屏聊天面板
            sleep(700)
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
                    ifExists("muffin/popup_offline_modal.png", threshold = 0.85, roi = offlineCardHeaderRoi) {
                        tap(360, 1100); sleep(600)
                    }
                }
                tap(360, 1190) // 切回冒险主界面
                sleep(900)
                sendWorldChatMessage(message, switchToWorld = true)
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
                ifExists("muffin/popup_offline_modal.png", threshold = 0.85, roi = offlineCardHeaderRoi) {
                    tap(360, 1100); sleep(500)
                }
                tap(360, 1190)
            }
        }
    }
}
