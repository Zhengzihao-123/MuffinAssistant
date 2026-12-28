package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.LaunchPage
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.LaunchTasks.dismissTownPopups

/**
 * 模块边界导航与主城收敛公共辅助（统一「启动校准 / 主城进 → 主城出」契约）。
 *
 * 容错原则：
 * - 灰度 `TM_CCOEFF_NORMED` 对线性压暗不敏感（暗遮罩下 `tab_adventure.png` 仍可得 0.98–1.00），
 *   因此主城判定须叠加暖白高亮色相门控（[TOWN_TAB_CREAM]），拒绝把遮罩弹窗误判为主城；
 * - 遇到未预期副页/弹窗/未开宝箱/残留组队时，以“回到明亮主城重新校准”为第一优先级：
 *   1) 明确白名单文案门控的退出确认「确定」（严禁盲点购买/星钻/重置等危险确认窗）；
 *   2) 遗留宝箱结算窗（「上次的结算尚未完成」）→ 点返回再经文案门控放弃退出；
 *   3) 残留组队/战斗（`btn_likai_duiwu` / `icon_team_bubble`）→ 直接退队；
 *   4) 已知非左下角关闭弹窗与万能左下角蓝色「← 返回」模板（[BACK_PILL_BLUE] 颜色门控）。
 */
object TaskNav {

    val tabAdventureRoi = RelativeRect(0.35f, 0.90f, 0.30f, 0.10f)
    val catStreetTabRoi = RelativeRect(0.40f, 0.88f, 0.58f, 0.12f)
    val lobbyMatchRoi = RelativeRect(0.30f, 0.72f, 0.40f, 0.12f)
    val bannerTopRoi = RelativeRect(0f, 0.05f, 1f, 0.25f)
    val confirmWideRoi = RelativeRect(0.25f, 0.52f, 0.55f, 0.12f)
    val backBtnRoi = RelativeRect.fromBase720(0, 1140, 200, 140)
    val modalTextRoi = RelativeRect.fromBase720(130, 500, 460, 215)
    val teamBubbleRoi = RelativeRect.fromBase720(560, 460, 160, 280)
    // 严格收紧到右上「队伍」按钮区（y=250..390），排除下方 y=397 同形旗标的「结伴」图标
    val battleTeamRoi = RelativeRect.fromBase720(625, 250, 95, 140)
    val hostingBtnRoi = RelativeRect(0.75f, 0.55f, 0.25f, 0.35f)
    val blankHintRoi = RelativeRect.fromBase720(180, 780, 360, 380)
    private val skillTreeHeaderRoi = RelativeRect.fromBase720(180, 540, 360, 160)

    /** 亮态主城底栏「冒险」暖白底色（实测亮态 165–169 px；暗遮罩下 0 px） */
    const val TOWN_TAB_CREAM = 0xFFE5D9C8.toInt()
    /** 万能左下角「← 返回」蓝胶囊主色（实测各子页 79–104 px；主城 0–27 px，叠加弯月星标模板 >=0.90 零误触） */
    const val BACK_PILL_BLUE = 0xFF708FC4.toInt()

    /** 允许在启动校准/回城兜底时自动点击「确定」的白名单文案（绝不包含泛化词） */
    val SAFE_EXIT_CONFIRM_KEYWORDS = listOf(
        "宝箱尚未开启",
        "是否直接退出",
        "直接退出",
        "离开当前队伍",
        "是否离开当前队伍",
        "离开队伍",
        "退出当前队伍",
        "退出队伍",
        "退出挑战",
        "退出战斗",
        "放弃挑战"
    )

    /** 危险确认词黑名单：命中任一词时严禁自动点击「确定」 */
    val DANGEROUS_CONFIRM_KEYWORDS = listOf(
        "购买", "花费", "星钻", "消耗", "付费", "充值", "重置", "解散", "删除", "分解", "出售"
    )

    /** 判断弹窗文本是否属于可安全点击「确定」的退出/放弃类确认窗 */
    fun isSafeExitConfirmText(text: String): Boolean {
        if (DANGEROUS_CONFIRM_KEYWORDS.any { text.contains(it) }) return false
        return SAFE_EXIT_CONFIRM_KEYWORDS.any { text.contains(it) }
    }

    /** 宝箱退出确认保护（仅保留给战斗流程显式调用；启动/回城校准已改用放弃退出回主城）。 */
    fun ScriptBuilder.cancelChestExitConfirmIfPresent() {
        ifExists("muffin/btn_kaiqi_chest.png", threshold = 0.75) {
            ifExists("muffin/btn_queding.png", threshold = 0.8, roi = confirmWideRoi) {
                tap(360, 200)
                log("宝箱退出确认 → 点窗外上方取消（保留未开宝箱）")
                sleep(1200)
            }
        }
    }

    /**
     * 安全退出确认窗处理：仅当「确定」按钮与白名单退出/放弃文案同时在场，且不含任何付费/重置/解散等危险词时，
     * 才点击一次确定；使用 [ifTextMatchGate] 保证单次 OCR 且绝不在同帧连点多次。
     */
    fun ScriptBuilder.dismissSafeExitConfirmIfPresent(caller: String) {
        ifExists("muffin/btn_queding.png", threshold = 0.85, roi = confirmWideRoi) {
            ifTextMatchGate(
                includeKeywords = SAFE_EXIT_CONFIRM_KEYWORDS,
                excludeKeywords = DANGEROUS_CONFIRM_KEYWORDS,
                roi = modalTextRoi
            ) {
                findImage("muffin/btn_queding.png", threshold = 0.85, roi = confirmWideRoi).click()
                log("$caller：安全退出确认命中白名单 → 点击确定退回主城")
                sleep(1200)
            }
        }
    }

    /** 展开右侧「正在组队」浮窗（兼容大暴走/恶龙/秘境/调查队及 1/4..6/6）并尝试离开队伍。 */
    fun ScriptBuilder.dismissTeamBubbleIfPresent(caller: String, useOcrFallback: Boolean = false) {
        ifExists("muffin/icon_team_bubble_universal.png", threshold = 0.85, roi = teamBubbleRoi) {
            findImage("muffin/icon_team_bubble_universal.png", threshold = 0.85, roi = teamBubbleRoi).click()
            log("$caller：检测到右侧「正在组队」浮窗 → 展开队面板离队")
            waitForImage("muffin/btn_likai_duiwu.png", timeoutMs = 2_500, threshold = 0.80, intervalMs = 500)
            ifExists("muffin/btn_likai_duiwu.png", threshold = 0.80) {
                findImage("muffin/btn_likai_duiwu.png", threshold = 0.80).click()
                log("$caller：离开队伍")
                sleep(1200)
                dismissSafeExitConfirmIfPresent(caller)
            }
        }
        ifExists("muffin/icon_team_bubble.png", threshold = 0.85) {
            findImage("muffin/icon_team_bubble.png", threshold = 0.85).click()
            log("$caller：检测到旧版组队浮窗 → 展开队面板离队")
            waitForImage("muffin/btn_likai_duiwu.png", timeoutMs = 2_500, threshold = 0.80, intervalMs = 500)
            ifExists("muffin/btn_likai_duiwu.png", threshold = 0.80) {
                findImage("muffin/btn_likai_duiwu.png", threshold = 0.80).click()
                log("$caller：离开队伍")
                sleep(1200)
                dismissSafeExitConfirmIfPresent(caller)
            }
        }
        if (useOcrFallback) {
            ifTextExists("正在组队", roi = teamBubbleRoi) {
                clickText("正在组队", roi = teamBubbleRoi)
                log("$caller：OCR 检测到「正在组队」浮窗（防特效半透明漏检） → 展开队面板离队")
                waitForImage("muffin/btn_likai_duiwu.png", timeoutMs = 2_500, threshold = 0.80, intervalMs = 500)
                ifExists("muffin/btn_likai_duiwu.png", threshold = 0.80) {
                    findImage("muffin/btn_likai_duiwu.png", threshold = 0.80).click()
                    log("$caller：离开队伍")
                    sleep(1200)
                    dismissSafeExitConfirmIfPresent(caller)
                }
            }
        }
    }
    private fun ScriptBuilder.leaveBattleViaTeamPanel(caller: String) {
        waitForImage("muffin/btn_likai_duiwu.png", timeoutMs = 2_500, threshold = 0.80, intervalMs = 500)
        ifExists("muffin/btn_likai_duiwu.png", threshold = 0.80) {
            findImage("muffin/btn_likai_duiwu.png", threshold = 0.80).click()
            log("$caller：离开队伍")
            sleep(1200)
            dismissSafeExitConfirmIfPresent(caller)
        }
    }

    /**
     * 单轮万能回主城恢复：同时被 [LaunchTasks.waitUntilPage] 与 [convergeToTown] 对称复用。
     * 优先级：锁屏/奖励弹窗 → 安全退出确认(放弃未开箱/离队) → 延迟结算宝箱窗 → 离队/组队气泡 →
     * 特殊关闭方式面板 → 已知子页锚点 → 万能蓝色「← 返回」模板兜底。
     */
    fun ScriptBuilder.runUniversalTownRecoveryPass(caller: String, logActivity: Boolean = true) {
        with(LaunchTasks) { dismissTownPopups(actionSleepMs = 800, logActivity = logActivity) }
        ifExists("muffin/panel_field_victory.png", threshold = 0.85) {
            tap(360, 1020); sleep(900)
        }
        ifExists("muffin/panel_reward.png", threshold = 0.85) {
            tap(360, 1100); sleep(900)
        }
        dismissSafeExitConfirmIfPresent(caller)
        // 上次结算未开箱窗（「上次的结算尚未完成」）：按用户要求启动/校准优先，直接返回并确认放弃回主城
        ifExists("muffin/panel_chest_popup.png", threshold = 0.85) {
            tap(88, 1205)
            log("$caller：遗留未开宝箱弹窗 → 点返回放弃并回主城")
            sleep(1000)
            dismissSafeExitConfirmIfPresent(caller)
        }
        // 在队伍/战斗大厅：直接退队回主城
        ifExists("muffin/btn_likai_duiwu.png", threshold = 0.80) {
            findImage("muffin/btn_likai_duiwu.png", threshold = 0.80).click()
            log("$caller：检测到队伍界面 → 直接离开队伍")
            sleep(1200)
            dismissSafeExitConfirmIfPresent(caller)
        }
        // 战斗/野外挂着的「正在组队」浮窗（通用文字模板 + 兼容旧模板）：点开队面板并直接离队
        dismissTeamBubbleIfPresent(caller, useOcrFallback = false)
        // 秘境/梦魇/恶龙等副本战斗中：先走高速模板（亮背景秘境 1.000），再在底栏冒险在场时走背景无关的 OCR「队伍」兜底
        // （梦魇暗绿洞窟等深色背景会使未掩码模板降至 0.344，而 OCR「队伍」在任意色系背景下均稳定命中；主城不进此分支零 OCR 开销）
        ifExists("muffin/btn_battle_team.png", threshold = 0.78, roi = battleTeamRoi) {
            findImage("muffin/btn_battle_team.png", threshold = 0.78, roi = battleTeamRoi).click()
            log("$caller：检测到副本战斗右侧「队伍」旗标 → 展开队面板直接退队")
            leaveBattleViaTeamPanel(caller)
        }
        ifExists("muffin/tab_adventure.png", threshold = 0.72, roi = tabAdventureRoi) {
            ifNotExists("muffin/btn_tuoguan.png", threshold = 0.80, roi = hostingBtnRoi) {
                // 暗遮罩弹窗（如离线奖励结算卡/获得奖励/升级提示）会压低 btn_tuoguan 而 tab_adventure 仍达 0.98–1.00：
                // 仅在无托管钮的暗遮罩/战斗态触发 OCR，直接点击「点击空白」提示自身避开下方按钮
                ifTextExists("点击空白", roi = blankHintRoi) {
                    clickText("点击空白", roi = blankHintRoi)
                    log("$caller：OCR 检测到「点击空白」提示弹窗 → 点击空白处关闭")
                    sleep(900)
                }
                ifTextExists("队伍", roi = battleTeamRoi) {
                    clickText("队伍", roi = battleTeamRoi)
                    log("$caller：OCR 检测到副本战斗「队伍」按钮（兼容梦魇等暗背景） → 展开队面板直接退队")
                    leaveBattleViaTeamPanel(caller)
                }
                // 未知暗遮罩弹窗兜底（如换号触发的「旅程冲刺开启」等未收录弹窗）：
                // 暗遮罩下灰度 tab_adventure 仍达 0.99+ 会拦住末尾 [29/29] 非主城兜底，但暖白底色 TOWN_TAB_CREAM 必为 0 命中。
                // 仅在无确定钮/无离队钮/无返回钮/无队伍旗标/无组队气泡时点击弹窗外缘暗区安全关窗（避开顶栏立绘与底部页签）。
                ifColorNotExists(TOWN_TAB_CREAM, tolerance = 28, roi = tabAdventureRoi) {
                    ifNotExists("muffin/btn_queding.png", threshold = 0.85, roi = confirmWideRoi) {
                        ifNotExists("muffin/btn_likai_duiwu.png", threshold = 0.80) {
                            ifNotExists("muffin/btn_back_universal.png", threshold = 0.90, roi = backBtnRoi) {
                                ifNotExists("muffin/btn_battle_team.png", threshold = 0.78, roi = battleTeamRoi) {
                                    ifNotExists("muffin/icon_team_bubble_universal.png", threshold = 0.85, roi = teamBubbleRoi) {
                                        tap(690, 600)
                                        log("$caller：未知暗遮罩弹窗兜底 → 点击右侧外缘暗区 (690, 600)")
                                        sleep(600)
                                        ifColorNotExists(TOWN_TAB_CREAM, tolerance = 28, roi = tabAdventureRoi) {
                                            ifNotExists("muffin/btn_queding.png", threshold = 0.85, roi = confirmWideRoi) {
                                                ifNotExists("muffin/btn_back_universal.png", threshold = 0.90, roi = backBtnRoi) {
                                                    tap(360, 1100)
                                                    log("$caller：未知暗遮罩弹窗兜底 → 点击下方外缘暗区 (360, 1100)")
                                                    sleep(800)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // 非左下角「← 返回」关闭方式的弹窗/底栏页签页
        ifExists("muffin/popup_fast_buy.png", threshold = 0.85) {
            tap(360, 200); sleep(900)
        }
        ifExists("muffin/panel_month_signin.png", threshold = 0.85) {
            tap(690, 600)
            if (logActivity) log("月签到弹窗 → 点右侧空白关闭")
            sleep(900)
        }
        ifExists("muffin/panel_guild_tree.png", threshold = 0.90) {
            tap(159, 1200); sleep(1000)
        }
        ifExists("muffin/panel_equip_melt.png", threshold = 0.85) {
            tap(360, 150); sleep(900)
        }
        ifExists("muffin/icon_camp_treasure.png", threshold = 0.85) {
            tap(360, 1210)
            if (logActivity) log("营地页 → 点冒险页签回主城")
            sleep(1200)
        }
        ifExists("muffin/icon_camp_activity.png", threshold = 0.85) {
            tap(360, 1210); sleep(1200)
        }
        ifExists("muffin/page_pet.png", threshold = 0.85) {
            tap(360, 1205)
            if (logActivity) log("宠物页 → 点冒险页签回主城")
            sleep(1200)
        }
        ifExists("muffin/page_skill_tree.png", threshold = 0.85, roi = skillTreeHeaderRoi) {
            tap(360, 1205)
            if (logActivity) log("技能树页 → 点冒险页签回主城")
            sleep(1200)
        }
        ifExists("muffin/btn_ronglian.png", threshold = 0.8) {
            tap(360, 1205)
            if (logActivity) log("装备页 → 点冒险页签回主城")
            sleep(1200)
        }
        // 已知共享书本/旅团/活动页签（保留专有锚点防按钮换皮）
        ifExists("muffin/panel_book_open.png", threshold = 0.88, roi = RelativeRect.fromBase720(600, 50, 120, 140)) {
            tap(85, 1202)
            if (logActivity) log("手册/旅团任务书页 → 点返回收敛")
            sleep(1000)
        }
        ifExists("muffin/panel_guild_hall.png", threshold = 0.85) {
            tap(89, 1200)
            if (logActivity) log("旅团大厅 → 点返回回主城")
            sleep(1200)
        }
        ifExists("muffin/panel_activity_hub.png", threshold = 0.85, roi = RelativeRect.fromBase720(560, 1150, 160, 130)) {
            tap(84, 1206)
            if (logActivity) log("旅行活动（活动/礼包/月月卡/星辰同行/充值） → 点返回退出")
            sleep(1000)
        }
        // 万能返回模板兜底（取消亮蓝颜色门控：暗遮罩弹窗如「获得奖励」会把蓝胶囊压暗到 BGR≈[35,38,38] 导致误拦截；
        // 弯月星标模板自身在亮/暗子页均得 0.958–1.000、主城负样本 ≤0.455，阈值 0.90 足够零误触）
        ifExists("muffin/btn_back_universal.png", threshold = 0.90, roi = backBtnRoi) {
            findImage("muffin/btn_back_universal.png", threshold = 0.90, roi = backBtnRoi).click()
            log("$caller：万能返回模板命中 → 点击左下角「← 返回」")
            sleep(1000)
            dismissSafeExitConfirmIfPresent(caller)
        }
        // 终极坐标兜底：非主城页面（含异形返回图标/全屏奖励遮罩）仍未命中任何锚点时，安全点击左下角返回/空白位 (88, 1205)
        ifNotExists("muffin/tab_adventure.png", threshold = 0.72, roi = tabAdventureRoi) {
            tap(88, 1205)
            log("$caller：非主城兜底 → 点击左下角返回/空白 (88, 1205)")
            sleep(900)
            dismissSafeExitConfirmIfPresent(caller)
        }
    }

    /**
     * 安全收敛回主城：用 `waitUntilPage(TOWN)`（已叠加主城高亮防遮罩门控）轮询执行 [runUniversalTownRecoveryPass]。
     * 已在明亮主城时首帧即命中退出（~50ms，告别旧版 3×32 盲扫）；在任意多层副页/弹窗时逐级安全返回直至主城。
     */
    fun ScriptBuilder.convergeToTown(caller: String, rounds: Int = 4) {
        val timeoutMs = (rounds.coerceAtLeast(3) * 4_500L).coerceAtMost(28_000L)
        waitUntilPage(LaunchPage.TOWN, timeoutMs = timeoutMs, intervalMs = 600, required = false) {
            ifPage(LaunchPage.POWER_SAVE) {
                swipe(240, 1100, 560, 1100, 400)
                log("$caller：省电模式 → 右滑解锁")
                sleep(800)
            }
            ifPage(LaunchPage.HOSTING_POPUP) {
                tap(614, 890)
                log("$caller：关闭遗留托管设置弹窗")
                sleep(800)
            }
            ifPage(LaunchPage.ANNOUNCE) {
                tap(78, 1178)
                log("$caller：关闭公告弹窗")
                sleep(800)
            }
            ifPage(LaunchPage.UNKNOWN) {
                runUniversalTownRecoveryPass(caller, logActivity = false)
            }
        }
    }

    /**
     * 模块入口门控：先收敛至明亮主城并等待 `tab_adventure` 与暖白高亮色相双双在场才执行 [block]；
     * 未收敛到明亮主城（含被暗遮罩弹窗覆盖）时自然跳过，防止在错页面盲点。
     */
    fun ScriptBuilder.withTownEntry(caller: String, block: ScriptBuilder.() -> Unit) {
        convergeToTown(caller, rounds = 4)
        waitForImage("muffin/tab_adventure.png", timeoutMs = 4_000, threshold = 0.72, intervalMs = 600, roi = tabAdventureRoi)
        dismissTownPopups(actionSleepMs = 600, logActivity = false)
        ifExists("muffin/tab_adventure.png", threshold = 0.72, roi = tabAdventureRoi) {
            ifColorExists(TOWN_TAB_CREAM, tolerance = 28, roi = tabAdventureRoi) {
                ifNotExists("muffin/icon_team_bubble_universal.png", threshold = 0.85, roi = teamBubbleRoi) {
                    ifNotExists("muffin/btn_battle_team.png", threshold = 0.78, roi = battleTeamRoi) {
                        ifExists("muffin/btn_tuoguan.png", threshold = 0.80, roi = hostingBtnRoi) {
                            block()
                        }
                    }
                }
            }
        }
    }
}
