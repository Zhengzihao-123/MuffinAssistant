package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.LaunchPage
import com.yourstudy.fufu.demo.script.ScriptBuilder

import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown
import com.yourstudy.fufu.demo.script.tasks.TaskNav.withTownEntry

/**
 * 启动链、托管开启、防打扰与收尾打工态恢复（Seg1 / Seg2 / 收尾恢复）。
 */
object LaunchTasks {

    private val activityPopupRoi = RelativeRect(0.15f, 0.10f, 0.70f, 0.12f)
    private val profileSettingsRoi = RelativeRect.fromBase720(530, 975, 130, 125)
    private val wanfaTabRoi = RelativeRect(0.55f, 0.80f, 0.35f, 0.12f)
    private val inviteToggleRoi = RelativeRect(0.14f, 0.305f, 0.18f, 0.055f)
    private val hostingBtnRoi = RelativeRect(0.75f, 0.55f, 0.25f, 0.35f)
    private val hostingPopupRoi = RelativeRect(0.1f, 0.25f, 0.8f, 0.5f)
    private val hostingActionTextRoi = RelativeRect.fromBase720(220, 680, 280, 110)

    /** 段1：页面识别驱动进入主城 → 清理进城弹窗 → 连续点托管至出现「开始托管」后再点一次退出托管 */
    fun ScriptBuilder.runLaunchAndHosting(cfg: MuffinConfig) {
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
                tap(614, 890)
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
                dismissTownPopups(actionSleepMs = 800, logActivity = true)
                // 底栏页签页（营地/宠物/技能树/装备）识别为 UNKNOWN：验到页锚才点冒险页签收敛主城。
                // 此前从营地页启动会空转 120s 后整轮中止（2026-12-11 窄回归实证，失败帧为营地页）。
                // camp 锚交叉评分正样本 ≥0.988、负样本 ≤0.35；其余锚为注册表同款阈值 0.85。
                ifExists("muffin/icon_camp_treasure.png", threshold = 0.85) {
                    tap(360, 1210)
                    log("营地页 → 点冒险页签回主城")
                    sleep(1500)
                }
                ifExists("muffin/page_pet.png", threshold = 0.85) {
                    tap(360, 1205)
                    log("宠物页 → 点冒险页签回主城")
                    sleep(1500)
                }
                ifExists("muffin/page_skill_tree.png", threshold = 0.85) {
                    tap(360, 1205)
                    log("技能树页 → 点冒险页签回主城")
                    sleep(1500)
                }
                ifExists("muffin/btn_ronglian.png", threshold = 0.8) {
                    tap(360, 1205)
                    log("装备页 → 点冒险页签回主城")
                    sleep(1500)
                }
                ifExists("muffin/panel_book_open.png", threshold = 0.88, roi = RelativeRect.fromBase720(600, 50, 120, 140)) {
                    tap(85, 1202)
                    log("手册/旅团任务书页 → 点返回收敛")
                    sleep(1200)
                }
                ifExists("muffin/panel_guild_hall.png", threshold = 0.85) {
                    tap(89, 1200)
                    log("旅团大厅 → 点返回回主城")
                    sleep(1200)
                }
                ifExists("muffin/panel_month_signin.png", threshold = 0.85) {
                    tap(690, 600)
                    log("月签到弹窗 → 点右侧空白关闭")
                    sleep(1000)
                }
                ifExists("muffin/panel_activity_hub.png", threshold = 0.85, roi = RelativeRect.fromBase720(560, 1150, 160, 130)) {
                    tap(84, 1206)
                    log("旅行活动（活动/礼包/月月卡/星辰同行/充值） → 点返回退出")
                    sleep(1200)
                }
            }
        }
        log("已进入游戏主界面")
        loop(8) {
            dismissTownPopups(actionSleepMs = 1000, logActivity = true)
            sleep(800)
        }
        ensureHostingExited()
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
            ifExists("muffin/btn_tuoguan.png", threshold = 0.70, roi = hostingBtnRoi) {
                findImage("muffin/btn_tuoguan.png", threshold = 0.70, roi = hostingBtnRoi).click()
            }
            // 弹窗或胜负浮层压暗背景导致 btn_tuoguan 低于阈值时，补点托管原位 (614,890) 退出托管态
            ifTextExists("停止托管", roi = hostingActionTextRoi) {
                tap(614, 890)
            }
        }
    }

    /**
     * 启动防打扰退出托管（无论末尾是否启用 [MuffinConfig.autoHosting]，日常期间都必须处于非托管态）：
     * 连续点击「托管」直至出现「开始托管」字样，再点击一次「托管」关闭弹窗完成退出。
     */
    private fun ScriptBuilder.ensureHostingExited() {
        log("【启动防打扰】连续点击托管直至出现「开始托管」，再点一次托管退出托管")
        repeatClickHostingUntilStartPopup(maxAttempts = 5)
        ifTextExists("开始托管", roi = hostingActionTextRoi) {
            tap(614, 890)
            log("检测到「开始托管」→ 再点击一次托管退出托管")
            sleep(800)
            ifExists("muffin/popup_tuoguo.png", roi = hostingPopupRoi) {
                tap(614, 890)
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
        ifExists("muffin/icon_guild.png", threshold = 0.78, roi = RelativeRect.fromBase720(600, 380, 120, 360)) {
            tap(52, 70)
            sleep(1200)
            waitForImage("muffin/btn_profile_settings.png", timeoutMs = 2_500, threshold = 0.85, intervalMs = 500, roi = profileSettingsRoi)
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

    /**
     * 收尾恢复打工态（全套日常与世界喊话跑完后的最后一步）：
     * 1. 与开局防打扰对称，**每次结束固定重开「接受邀请」**：进玩家信息 → 设置 → 玩法设置 →
     *    仅当 `toggle_jieshou_off`（全轨 75×35 模板）在场时点开并复验 `toggle_jieshou_on`，幂等不误关；
     * 2. 若开启 [MuffinConfig.autoHosting]：连续点击托管至出现「开始托管」弹窗后点「开始托管」恢复挂机（避免在已托管态误关）。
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
                repeatClickHostingUntilStartPopup(maxAttempts = 4)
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
    }
}
