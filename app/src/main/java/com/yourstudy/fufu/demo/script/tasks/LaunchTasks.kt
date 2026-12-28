package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.LaunchPage
import com.yourstudy.fufu.demo.script.ScriptBuilder

import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown
import com.yourstudy.fufu.demo.script.tasks.TaskNav.dismissTeamBubbleIfPresent
import com.yourstudy.fufu.demo.script.tasks.TaskNav.runUniversalTownRecoveryPass
import com.yourstudy.fufu.demo.script.tasks.TaskNav.withTownEntry

/**
 * 启动链、托管开启、防打扰与收尾打工态恢复（Seg1 / Seg2 / 收尾恢复）。
 */
object LaunchTasks {

    private const val HOSTING_BTN_X = 614
    private const val HOSTING_BTN_Y = 862
    const val TPL_TUOGUAN_SUMMARY = "muffin/popup_tuoguan_summary.png"
    const val TUOGUAN_SUMMARY_CONFIRM_X = 360
    const val TUOGUAN_SUMMARY_CONFIRM_Y = 830

    private val activityPopupRoi = RelativeRect(0.15f, 0.10f, 0.70f, 0.12f)
    private val profileSettingsRoi = RelativeRect.fromBase720(530, 975, 130, 125)
    private val wanfaTabRoi = RelativeRect(0.55f, 0.80f, 0.35f, 0.12f)
    private val inviteToggleRoi = RelativeRect(0.14f, 0.305f, 0.18f, 0.055f)
    private val hostingBtnRoi = RelativeRect(0.75f, 0.55f, 0.25f, 0.35f)
    private val hostingPopupRoi = RelativeRect(0.1f, 0.25f, 0.8f, 0.5f)
    private val hostingActionTextRoi = RelativeRect.fromBase720(220, 680, 280, 110)
    private val offlineCardHeaderRoi = RelativeRect.fromBase720(220, 260, 280, 120)
    // 托管总结标题位于 y=606（高于托管设置 y=524 约 82px），收紧 ROI + 0.88 阈值防误判
    private val tuoguanSummaryRoi = RelativeRect.fromBase720(280, 580, 160, 75)

    /** 段1：页面识别驱动进入主城 → 清理进城弹窗 → 连续点托管至出现「开始托管」后再点一次退出托管 */
    fun ScriptBuilder.runLaunchAndHosting(cfg: MuffinConfig) {
        runLaunchToTown(cfg)
        // 在队伍中时右侧「托管」会被隐藏，且战斗特效偶发压低气泡模板分：退队前额外跑 1 次含 OCR 兜底的组队气泡清理
        dismissTeamBubbleIfPresent("启动校准", useOcrFallback = true)
        ensureHostingExited()
    }

    /** 启动游戏并收敛至明亮主城、清理进城弹窗（供纯打工模式复用，不退托管、不切拒绝邀请） */
    fun ScriptBuilder.runLaunchToTown(cfg: MuffinConfig) {
        launchApp("com.xd.cfbmf")
        sleep(1500)
        if (cfg.enableDetailedLog) {
            log("启动链轮询：省电/公告/标题/选角/进城弹窗 → 主城")
        }
        waitUntilPage(LaunchPage.TOWN, timeoutMs = 120_000, intervalMs = 1000, required = true) {
            // 挂机锁屏可盖在任意页面上（含标题/选角）：每轮先查并解锁，否则按钮点击全被锁屏吞掉
            ifExists("muffin/lockscreen_handle.png", threshold = 0.85) {
                swipe(230, 1110, 580, 1110, 600)
                log("挂机锁屏 → 右滑解锁")
                sleep(1500)
            }
            ifPage(LaunchPage.POWER_SAVE) {
                swipe(240, 1100, 560, 1100, 400)
                log("省电模式 → 右滑解锁")
                sleep(800)
            }
            ifPage(LaunchPage.HOSTING_POPUP) {
                tap(88, 1205)
                log("关闭遗留托管设置弹窗")
                sleep(800)
            }
            ifPage(LaunchPage.ANNOUNCE) {
                tap(78, 1178)
                log("关闭公告弹窗")
                sleep(800)
            }
            ifPage(LaunchPage.TITLE) {
                findImage("muffin/btn_title_start.png", roi = RelativeRect(0.15f, 0.6f, 0.7f, 0.35f)).click()
                // 无障碍点按偶发被吞（run15 实测整窗连败）：同轮再按压一次兜底
                swipe(360, 1035, 360, 1035, 200)
                log("标题页 → 开始冒险之旅")
                sleep(600)
            }
            ifPage(LaunchPage.CHAR_SELECT) {
                findImage("muffin/btn_char_start.png", roi = RelativeRect(0.15f, 0.75f, 0.7f, 0.25f)).click()
                swipe(360, 1213, 360, 1213, 200)
                log("角色页 → 开始冒险")
                sleep(600)
            }
            ifPage(LaunchPage.UNKNOWN) {
                // 启动校准与模块回城共用同一万能恢复流程（弃未开箱、直接退队、万能蓝色「← 返回」兜底）
                runUniversalTownRecoveryPass("启动校准", logActivity = true)
            }
        }
        log("已进入游戏主界面")
        loop(8) {
            dismissTownPopups(actionSleepMs = 1000, logActivity = true)
            sleep(800)
        }
    }

    /**
     * 连续点击主城「托管」图标直至弹窗出现「开始托管」字样：
     * 游戏未托管时首次点击即弹出「开始托管」，已在托管中时首次点击先退出托管、再次点击才弹出。
     */
    private fun ScriptBuilder.repeatClickHostingUntilStartPopup(maxAttempts: Int) {
        repeatUntilText(
            query = "开始托管",
            maxAttempts = maxAttempts,
            intervalMs = 900L,
            roi = hostingActionTextRoi,
            required = false
        ) {
            dismissTownPopups(actionSleepMs = 600, logActivity = false)
            // 实测托管圆钮中心在 (614,862)；btn_tuoguan.png 仅覆盖下方文字胶囊(y=879..901)，点 (614,890) 偏底易漏判
            ifNotExists("muffin/popup_tuoguo.png", threshold = 0.85, roi = hostingPopupRoi) {
                ifExists("muffin/btn_tuoguan.png", threshold = 0.70, roi = hostingBtnRoi) {
                    tap(HOSTING_BTN_X, HOSTING_BTN_Y)
                }
                ifNotExists("muffin/btn_tuoguan.png", threshold = 0.70, roi = hostingBtnRoi) {
                    ifExists("muffin/tab_adventure.png", threshold = 0.85) {
                        ifColorExists(TaskNav.TOWN_TAB_CREAM, tolerance = 28, roi = RelativeRect.fromBase720(288, 1140, 144, 130)) {
                            tap(HOSTING_BTN_X, HOSTING_BTN_Y)
                        }
                    }
                }
            }
            // 弹窗或胜负浮层压暗背景时，补点托管圆钮原位 (614,862) 退出托管态
            ifTextExists("停止托管", roi = hostingActionTextRoi) {
                tap(HOSTING_BTN_X, HOSTING_BTN_Y)
            }
        }
    }

    /**
     * 启动防打扰退出托管（无论末尾是否启用 [MuffinConfig.autoHosting]，日常期间都必须处于非托管态）：
     * 连续点击「托管」直至出现「开始托管」字样，再点击一次「托管」关闭弹窗完成退出。
     */
    private fun ScriptBuilder.ensureHostingExited() {
        log("【启动防打扰】连续点击托管直至出现「开始托管」，再点返回关闭弹窗退出托管")
        repeatClickHostingUntilStartPopup(maxAttempts = 5)
        ifTextExists("开始托管", roi = hostingActionTextRoi) {
            tap(88, 1205)
            log("检测到「开始托管」→ 点击返回(88,1205)关闭弹窗完成退出托管")
            sleep(800)
            ifExists("muffin/popup_tuoguo.png", roi = hostingPopupRoi) {
                tap(88, 1205)
                sleep(800)
            }
        }
    }

    /** 共用主城 → 玩家信息 → 设置(齿轮) → 玩法设置页签导航与返回 */
    private fun ScriptBuilder.withGameplaySettings(
        detailed: Boolean = false,
        block: ScriptBuilder.() -> Unit
    ) {
        if (detailed) {
            log("打开玩家信息(52,70) → 设置(btn_profile_settings) → 玩法设置")
        }
        dismissTownPopups(actionSleepMs = 500, logActivity = false)
        tap(52, 70)
        sleep(1200)
        waitForImage("muffin/btn_profile_settings.png", timeoutMs = 2_500, threshold = 0.85, intervalMs = 500, roi = profileSettingsRoi)
        // 暗遮罩下右侧「旅团」图标灰度分仍高达 0.894（>=0.78）：必须先确认齿轮不在场才补点 (52,70)，否则会把已打开的玩家信息再次关闭！
        ifNotExists("muffin/btn_profile_settings.png", threshold = 0.85, roi = profileSettingsRoi) {
            ifExists("muffin/icon_guild.png", threshold = 0.78, roi = RelativeRect.fromBase720(600, 380, 120, 360)) {
                tap(52, 70)
                sleep(1200)
                waitForImage("muffin/btn_profile_settings.png", timeoutMs = 2_500, threshold = 0.85, intervalMs = 500, roi = profileSettingsRoi)
            }
        }
        ifExists("muffin/btn_profile_settings.png", threshold = 0.85, roi = profileSettingsRoi) {
            findImage("muffin/btn_profile_settings.png", threshold = 0.85, roi = profileSettingsRoi).click()
            sleep(800)
            ifExists("muffin/btn_profile_settings.png", threshold = 0.85, roi = profileSettingsRoi) {
                swipe(594, 1031, 594, 1031, 180)
                sleep(800)
            }
        }
        waitForImage("muffin/set_wanfa_tab.png", timeoutMs = 4_000, threshold = 0.80, intervalMs = 500, roi = wanfaTabRoi)
        ifExists("muffin/set_wanfa_tab.png", threshold = 0.80, roi = wanfaTabRoi) {
            findImage("muffin/set_wanfa_tab.png", threshold = 0.80, roi = wanfaTabRoi).click()
            log("切到玩法设置页签")
            sleep(1000)
            block()
        }
        tap(88, 1205)
        sleep(900)
        tap(88, 1205)
        sleep(900)
    }

    /** 段2：防打扰（玩家信息 → 设置 → 玩法设置 → 关闭接受邀请） */
    fun ScriptBuilder.runAntiDisturb(cfg: MuffinConfig) {
        withTownEntry("防打扰") {
            log("【防打扰】切换拒绝邀请")
            withGameplaySettings(detailed = cfg.enableDetailedLog) {
                ifExists("muffin/toggle_jieshou_on.png", roi = inviteToggleRoi) {
                    findImage("muffin/toggle_jieshou_on.png", roi = inviteToggleRoi).click()
                    log("接受邀请 开→关")
                    sleep(800)
                    // Unity 设置页短点击偶发不翻转：复验开态仍在场时补 200ms 原地按压
                    ifExists("muffin/toggle_jieshou_on.png", threshold = 0.85, roi = inviteToggleRoi) {
                        swipe(159, 422, 159, 422, 200)
                        log("接受邀请 开→关（按压兜底）")
                        sleep(1000)
                    }
                }
            }
            convergeToTown("防打扰-回城", rounds = 2)
        }
    }

    /** 确保「接受邀请」为开启状态（幂等：仅在检测到关态时点击翻开） */
    fun ScriptBuilder.ensureAcceptInviteOn() {
        withTownEntry("开启接受邀请") {
            log("【接受邀请】确认开启状态")
            withGameplaySettings {
                ifExists("muffin/toggle_jieshou_off.png", threshold = 0.85, roi = inviteToggleRoi) {
                    findImage("muffin/toggle_jieshou_off.png", threshold = 0.85, roi = inviteToggleRoi).click()
                    log("接受邀请 关→开")
                    sleep(800)
                    ifExists("muffin/toggle_jieshou_off.png", threshold = 0.85, roi = inviteToggleRoi) {
                        swipe(159, 422, 159, 422, 200)
                        log("接受邀请 关→开（按压兜底）")
                        sleep(1000)
                    }
                    ifExists("muffin/toggle_jieshou_on.png", threshold = 0.85, roi = inviteToggleRoi) {
                        log("【接受邀请】已确认为开启状态")
                    }
                }
            }
            convergeToTown("开启接受邀请-回城", rounds = 2)
        }
    }

    /** 确保进入「系统托管」状态 */
    fun ScriptBuilder.ensureHostingOn() {
        withTownEntry("开启系统托管") {
            log("【系统托管】确认开启系统托管")
            repeatClickHostingUntilStartPopup(maxAttempts = 6)
            ifTextExists("开始托管", roi = hostingActionTextRoi) {
                findImage("muffin/btn_kaishi_tuoguan.png", threshold = 0.80, roi = hostingActionTextRoi).click()
                log("已点击开始托管（进入托管中）")
                sleep(1200)
            }
        }
    }

    /**
     * 收尾恢复打工态（全套日常与世界喊话跑完后的最后一步）：
     * 1. 与开局防打扰对称，**每次结束固定重开「接受邀请」**；
     * 2. 若开启 [MuffinConfig.autoHosting]：连续点击托管至出现「开始托管」弹窗后点「开始托管」恢复挂机。
     */
    fun ScriptBuilder.runRestoreWorkMode(cfg: MuffinConfig) {
        withTownEntry("收尾恢复") {
            log("【收尾恢复】重开接受邀请（每次结束固定恢复）")
            withGameplaySettings {
                ifExists("muffin/toggle_jieshou_off.png", threshold = 0.85, roi = inviteToggleRoi) {
                    findImage("muffin/toggle_jieshou_off.png", threshold = 0.85, roi = inviteToggleRoi).click()
                    log("接受邀请 关→开")
                    sleep(800)
                    // 真机实证：80ms 短点击偶发不翻转玩法设置开关，200ms 按压必翻开
                    ifExists("muffin/toggle_jieshou_off.png", threshold = 0.85, roi = inviteToggleRoi) {
                        swipe(159, 422, 159, 422, 200)
                        log("接受邀请 关→开（按压兜底）")
                        sleep(1000)
                    }
                    ifExists("muffin/toggle_jieshou_on.png", threshold = 0.85, roi = inviteToggleRoi) {
                        log("【收尾恢复】接受邀请已确认为开启状态")
                    }
                }
            }
            convergeToTown("收尾恢复-回城", rounds = 2)

            if (cfg.autoHosting) {
                log("【收尾恢复】确认开启系统托管")
                repeatClickHostingUntilStartPopup(maxAttempts = 6)
                ifTextExists("开始托管", roi = hostingActionTextRoi) {
                    findImage("muffin/btn_kaishi_tuoguan.png", threshold = 0.80, roi = hostingActionTextRoi).click()
                    log("收尾恢复：已点击开始托管（进入托管中）")
                    sleep(1200)
                }
            }
        }
    }

    internal fun ScriptBuilder.dismissTownPopups(actionSleepMs: Long, logActivity: Boolean) {
        // 游戏挂机锁屏（无操作过久触发）：像素量测把手中心 (230,1110) 右滑解锁
        ifExists("muffin/lockscreen_handle.png", threshold = 0.85) {
            swipe(230, 1110, 580, 1110, 600)
            log("挂机锁屏 → 右滑解锁")
            sleep(1500)
        }
        ifExists("muffin/popup_activity.png", roi = activityPopupRoi) {
            tap(88, 1205)
            if (logActivity) log("关闭活动速递弹窗")
            sleep(actionSleepMs)
        }
        ifExists("muffin/popup_victory.png") {
            tap(360, 1100)
            log("关闭战斗胜利弹窗")
            sleep(actionSleepMs)
        }
        ifExists("muffin/popup_offline.png") {
            tap(360, 1100)
            log("关闭离线奖励弹窗")
            sleep(actionSleepMs)
        }
        // 浅色蓝框「离线奖励」结算卡与旧黄字 popup_offline.png 样式不同（旧模板仅 0.6225），独立模板兜底
        ifExists("muffin/popup_offline_modal.png", threshold = 0.85, roi = offlineCardHeaderRoi) {
            tap(360, 1100)
            log("关闭离线奖励弹窗（结算卡）")
            sleep(actionSleepMs)
        }
        // 已有托管助战记录时停止托管会弹出「托管总结」（橙色确定按钮 @ 360,830），不关闭会挡住托管按钮导致重启托管失败
        ifExists(TPL_TUOGUAN_SUMMARY, threshold = 0.88, roi = tuoguanSummaryRoi) {
            tap(TUOGUAN_SUMMARY_CONFIRM_X, TUOGUAN_SUMMARY_CONFIRM_Y)
            log("关闭托管总结弹窗")
            sleep(maxOf(actionSleepMs, 900L))
        }
    }
}
