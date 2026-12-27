package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.script
import com.yourstudy.fufu.demo.script.tasks.LaunchTasks.dismissTownPopups
import com.yourstudy.fufu.demo.script.tasks.LaunchTasks.ensureAcceptInviteOn
import com.yourstudy.fufu.demo.script.tasks.LaunchTasks.ensureHostingOn
import com.yourstudy.fufu.demo.script.tasks.ShoutTasks.buildWorkShoutMessage
import com.yourstudy.fufu.demo.script.tasks.ShoutTasks.sendQuickChatMessage
import com.yourstudy.fufu.demo.script.tasks.ShoutTasks.sendWorldChatMessage
import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown
import com.yourstudy.fufu.demo.script.tasks.TaskNav.dismissSafeExitConfirmIfPresent

/**
 * 持续打工模式（参考《出发吧麦芬》实际邀请弹窗与聊天流）：
 * - 纯打工模式跳过开局「退托管」与「拒绝邀请」，先确认开启「接受邀请」与「系统托管」；
 * - 若开启喊话则在进入循环前先发送 1 次世界打工词；
 * - 进入持续监听循环：清弹窗/离线结算卡 → 检测「组队邀请」弹窗并点「同意」→
 *   进本按配置发进本喊话（支持第1–4条/轮换）→ 战斗结束回到主城自动再发「世界喊话」招人。
 *
 * 实测 720×1280 关键锚点（2026-12-27）：
 * - `popup_team_invite.png`（26×74「组队邀请」）：正样本 1.000 vs 负样本 ≤0.458；
 * - 右下「同意」蓝钮 `(613, 663)` 叠加 0xFF6C92C2（tol=25）颜色门控。
 */
object WorkLoopTasks {

    const val TPL_TEAM_INVITE = "muffin/popup_team_invite.png"
    const val TPL_EMPTY_SLOT = "muffin/slot_empty_wait_join.png"
    const val TPL_LIKE_ALL = "muffin/btn_like_all.png"
    const val LIKE_ALL_ORANGE = 0xFFF2A94A.toInt()
    const val LIKE_ALL_ORANGE_TOLERANCE = 25
    // 实测空房房主「开始匹配」亮蓝 0xFF6584B9（tol=25 得 94 点）；非房主成员灰禁用态 0 点
    const val MATCH_ACTIVE_BLUE = 0xFF6584B9.toInt()
    const val MATCH_BLUE_TOLERANCE = 25
    const val AGREE_BLUE = 0xFF6C92C2.toInt()
    const val AGREE_BLUE_TOLERANCE = 25
    const val AGREE_BTN_X = 613
    const val AGREE_BTN_Y = 663

    private val teamInviteRoi = RelativeRect.fromBase720(430, 520, 150, 80)
    private val agreeBtnRoi = RelativeRect.fromBase720(555, 642, 120, 44)
    private val likeAllRoi = RelativeRect.fromBase720(470, 750, 175, 85)
    private val leaveTeamTopRoi = RelativeRect.fromBase720(450, 155, 220, 90)
    private val matchBtnRoi = RelativeRect.fromBase720(275, 960, 170, 60)
    // 实测空房三张「等待加入」蓝色铭牌位于 y=808（槽1/2/3 x=171/329/487）
    private val emptySlot1Roi = RelativeRect.fromBase720(125, 760, 155, 100)
    private val emptySlot2Roi = RelativeRect.fromBase720(280, 760, 160, 100)
    private val emptySlot3Roi = RelativeRect.fromBase720(440, 760, 160, 100)
    private val teamBubbleSoloRoi = RelativeRect.fromBase720(560, 460, 160, 300)
    private val hostingPopupRoi = RelativeRect(0.1f, 0.25f, 0.8f, 0.5f)
    private val tuoguanSummaryRoi = RelativeRect.fromBase720(280, 580, 160, 75)
    private val chatSendWideRoi = RelativeRect.fromBase720(495, 1135, 170, 115)

    fun hasAnyDailyTask(cfg: MuffinConfig): Boolean =
        (cfg.doElong && cfg.elongCount > 0) ||
            (cfg.doMijing && cfg.mijingCount > 0) ||
            cfg.doGuildWatering ||
            cfg.doGuildServiceBuy ||
            cfg.doGuildQuests ||
            cfg.doGuildHamsterBall ||
            cfg.doGuildWishWall ||
            cfg.doGuildInvestigation ||
            cfg.doResource ||
            cfg.doCatOven ||
            cfg.doHamsterShop ||
            cfg.doEquip ||
            cfg.doEquipRefine ||
            cfg.doEquipMelt ||
            cfg.doMonthSignin ||
            cfg.doHandbookClaim ||
            cfg.doHandbookWeekly ||
            cfg.doMonthCard ||
            cfg.doFreeGift ||
            cfg.doStarCompanion ||
            cfg.doPetEnhance ||
            cfg.doActiveSkillCast ||
            cfg.doSkillResetUpgrade ||
            cfg.doStarPathUpgrade ||
            cfg.doTreasureLake ||
            cfg.doPaperPlane

    fun shouldEnterWorkLoop(cfg: MuffinConfig): Boolean =
        cfg.autoAcceptInvite || cfg.doEndBattleShout || cfg.continueWorkAfterDaily || cfg.doEnterDungeonShout

    /** 未勾选任何日常项但开启了打工相关开关 → 走纯打工模式（绝不在开局切拒绝邀请） */
    fun isPureWorkMode(cfg: MuffinConfig): Boolean =
        !hasAnyDailyTask(cfg) && (shouldEnterWorkLoop(cfg) || cfg.doShout)

    fun resolveEnterShoutLines(cfg: MuffinConfig): List<String> {
        if (!cfg.doEnterDungeonShout) return emptyList()
        val all = listOf(cfg.enterShoutLine1, cfg.enterShoutLine2, cfg.enterShoutLine3, cfg.enterShoutLine4)
            .map { it.trim() }
        return if (cfg.enterShoutMode in 0..3) {
            listOfNotNull(all.getOrNull(cfg.enterShoutMode)?.takeIf { it.isNotEmpty() })
        } else {
            all.filter { it.isNotEmpty() }
        }
    }

    /** 纯打工启动准备：确保「接受邀请」为开 → 开启系统托管 → 发送首条世界打工词 → 进入持续监听 */
    fun ScriptBuilder.runPureWorkPrepareAndLoop(cfg: MuffinConfig) {
        log("【自动打工】纯打工模式：跳过开局退托管与拒绝邀请")
        ensureAcceptInviteOn()
        if (cfg.autoHosting) {
            ensureHostingOn()
        }
        val worldMsg = buildWorkShoutMessage(cfg)
        if ((cfg.doShout || cfg.doEndBattleShout) && worldMsg.isNotEmpty()) {
            log("【自动打工】发送首条世界打工喊话：$worldMsg")
            sendWorldChatMessage(worldMsg, switchToWorld = true)
        }
        runWorkLoop(cfg)
    }

    /** 持续监听组队邀请、进本喊话与战斗结束回主页喊话打工 */
    fun ScriptBuilder.runWorkLoop(cfg: MuffinConfig) {
        val worldMsg = buildWorkShoutMessage(cfg)
        val enterLines = resolveEnterShoutLines(cfg)
        workLoop(
            pollIntervalMs = 1500L,
            enterShoutLines = enterLines,
            onCleanup = {
                // 结算页「5/7秒后自动准备」窗口较短：优先检测并点击「一键全赞」（模板+亮橙颜色门控），随后固定点下方空白处提前退出
                ifExists(TPL_LIKE_ALL, threshold = 0.85, roi = likeAllRoi) {
                    ifColorExists(LIKE_ALL_ORANGE, tolerance = LIKE_ALL_ORANGE_TOLERANCE, roi = likeAllRoi) {
                        findImage(TPL_LIKE_ALL, threshold = 0.85, roi = likeAllRoi).click()
                        log("【自动打工】战斗结算 → 点击一键全赞")
                        sleep(450)
                        tap(360, 1165)
                        log("【自动打工】点击下方空白处提前退出结算")
                        sleep(700)
                    }
                }
                dismissTownPopups(actionSleepMs = 600, logActivity = false)
                ifExists("muffin/panel_field_victory.png", threshold = 0.85) {
                    tap(360, 1020)
                    log("关闭战斗结算奖励界面")
                    sleep(700)
                }
                ifExists("muffin/panel_reward.png", threshold = 0.85) {
                    tap(360, 1100)
                    log("关闭获得奖励界面")
                    sleep(700)
                }
                dismissSafeExitConfirmIfPresent("自动打工")
                leaveSoloRoomIfPresent()
                backFromLobbyIfStuck()
            },
            onInvite = {
                if (cfg.autoAcceptInvite) {
                    ifExists(TPL_TEAM_INVITE, threshold = 0.85, roi = teamInviteRoi) {
                        ifColorExists(AGREE_BLUE, tolerance = AGREE_BLUE_TOLERANCE, roi = agreeBtnRoi) {
                            tap(AGREE_BTN_X, AGREE_BTN_Y)
                            log("【自动打工】检测到组队邀请 → 点击同意")
                            sleep(1200)
                        }
                    }
                }
            },
            onEnterBattleShout = { line ->
                script {
                    log("【自动打工】进本喊话：$line")
                    sendQuickChatMessage(line)
                }
            },
            onBattleToTown = {
                if (cfg.doEndBattleShout && worldMsg.isNotEmpty()) {
                    sleep(800)
                    log("【自动打工】回主城喊话打工：$worldMsg")
                    sendWorldChatMessage(worldMsg, switchToWorld = true)
                }
            }
        )
    }

    /** 若战斗结束后房主离开导致仅剩自己成为房主（亮蓝「开始匹配」+ 下排 3 个「等待加入」空槽），自动离队回主城 */
    private fun ScriptBuilder.leaveSoloRoomIfPresent() {
        // 情况 A：房间面板已展开（排除确认窗压暗底层误触；非房主如 6 人恶龙 3/6 时「开始匹配」为灰 0 点，绝不误退）
        ifNotExists("muffin/btn_queding.png", threshold = 0.80, roi = TaskNav.confirmWideRoi) {
            leaveIfLeaderWithEmptySlots("【自动打工】检测到空房间（已成房主且下排全空）→ 点击离开队伍")
        }
        // 情况 B：房间面板已收起为主城右侧「正在组队 1/4」气泡 → 先展开房间再经房主蓝钮+三空槽核验后离队回城
        ifExists("muffin/icon_team_bubble_universal.png", threshold = 0.85, roi = teamBubbleSoloRoi) {
            ifTextExists("1/4", roi = teamBubbleSoloRoi) {
                findImage("muffin/icon_team_bubble_universal.png", threshold = 0.85, roi = teamBubbleSoloRoi).click()
                log("【自动打工】检测到「正在组队 1/4」→ 展开房间核验空房并离队")
                waitForImage("muffin/btn_likai_duiwu.png", timeoutMs = 2_500, threshold = 0.80, intervalMs = 500, roi = leaveTeamTopRoi)
                leaveIfLeaderWithEmptySlots("【自动打工】确认空房间（1/4）→ 点击离开队伍")
            }
        }
    }

    /** 仅在「离开队伍」+「开始匹配」亮蓝（确认自己为房主）+ 下排 3 个「等待加入」空槽同时满足时执行离队回城 */
    private fun ScriptBuilder.leaveIfLeaderWithEmptySlots(leaveLog: String) {
        ifExists("muffin/btn_likai_duiwu.png", threshold = 0.85, roi = leaveTeamTopRoi) {
            ifColorExists(MATCH_ACTIVE_BLUE, tolerance = MATCH_BLUE_TOLERANCE, roi = matchBtnRoi) {
                ifExists(TPL_EMPTY_SLOT, threshold = 0.85, roi = emptySlot1Roi) {
                    ifExists(TPL_EMPTY_SLOT, threshold = 0.85, roi = emptySlot2Roi) {
                        ifExists(TPL_EMPTY_SLOT, threshold = 0.85, roi = emptySlot3Roi) {
                            findImage("muffin/btn_likai_duiwu.png", threshold = 0.85, roi = leaveTeamTopRoi).click()
                            log(leaveLog)
                            sleep(900)
                            dismissSafeExitConfirmIfPresent("自动打工-空房离队")
                            convergeToTown("自动打工-空房离队回城", rounds = 4)
                        }
                    }
                }
            }
        }
    }

    /**
     * 结算提前点空白退出时，若房主已解散队伍会直接落到「梦魇狂潮 / 秘境之间」大厅（无「离开队伍」钮）；
     * 在排除组队房间、确认弹窗、托管弹窗/总结、全屏聊天与邀请弹窗后，安全点击左下角「← 返回」回到主城。
     */
    private fun ScriptBuilder.backFromLobbyIfStuck() {
        ifExists("muffin/btn_back_universal.png", threshold = 0.90, roi = TaskNav.backBtnRoi) {
            ifNotExists("muffin/btn_likai_duiwu.png", threshold = 0.80, roi = leaveTeamTopRoi) {
                ifNotExists("muffin/btn_queding.png", threshold = 0.80, roi = TaskNav.confirmWideRoi) {
                    ifNotExists("muffin/popup_tuoguo.png", threshold = 0.85, roi = hostingPopupRoi) {
                        ifNotExists(LaunchTasks.TPL_TUOGUAN_SUMMARY, threshold = 0.88, roi = tuoguanSummaryRoi) {
                            ifNotExists(ShoutTasks.TPL_CHAT_SEND, threshold = 0.80, roi = chatSendWideRoi) {
                                ifNotExists(TPL_TEAM_INVITE, threshold = 0.85, roi = teamInviteRoi) {
                                    tap(88, 1205)
                                    log("【自动打工】检测到副本大厅/子页 → 点击返回主城")
                                    sleep(900)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
