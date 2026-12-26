package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown
import com.yourstudy.fufu.demo.script.tasks.TaskNav.withTownEntry

/**
 * 活动中心领取（B6）：月月卡每日奖励 + 免费星钻礼包。
 * 流程：主城门控 → 营地 → 旅行活动进活动中心 → 月月卡页签 → 礼包页签 → 收敛回主城。
 * 月月卡未激活时只检测未激活徽章并跳过，绝不点击购买按钮；激活态领取按钮待真机验证后补。
 */
object ActivityTasks {

    private val starTaskBtnRoi = RelativeRect.fromBase720(555, 355, 110, 115)
    private val starTaskPopupTitleRoi = RelativeRect.fromBase720(200, 110, 320, 115)
    private val starTaskClaimColRoi = RelativeRect.fromBase720(430, 240, 210, 820)
    // 严格限定左侧免费轨「一键领取」区域 (x=110..365)，物理隔离右侧「解锁星辰同行 ¥68」付费按钮
    private val starClaimBtnRoi = RelativeRect.fromBase720(110, 1050, 255, 110)
    private val starTaskTabs = listOf(305 to 1088, 425 to 1088, 545 to 1088) // 每日任务 / 每周任务 / 赛季任务

    fun ScriptBuilder.runActivityHubClaims(cfg: MuffinConfig) {
        if (!cfg.doMonthCard && !cfg.doFreeGift) return

        withTownEntry("活动中心") {
            log("【活动中心】开始")
            tap(145, 1210); sleep(1500)              // 营地页签
            ifExists("muffin/icon_camp_activity.png", threshold = 0.85) {
                tap(60, 1130); sleep(2000)           // 旅行活动（营地左列图标，像素量测中心）
                waitForImage("muffin/act_card_month_signin.png", timeoutMs = 8000, threshold = 0.85, intervalMs = 800)

                if (cfg.doMonthCard) {
                    ifExists("muffin/act_card_month_signin.png", threshold = 0.85) {
                        tap(487, 1225); sleep(1500)  // 月月卡页签
                        waitForImage("muffin/panel_moon_card.png", timeoutMs = 8000, threshold = 0.85, intervalMs = 800)
                        ifExists("muffin/badge_moon_inactive.png", threshold = 0.85) {
                            log("【月月卡】未激活，跳过（不购买）")
                        }
                    }
                }

                if (cfg.doFreeGift) {
                    tap(387, 1225); sleep(1500)      // 礼包页签
                    // 阈值硬门控 0.97：防止命中 ¥25/¥68 价格条
                    ifExists("muffin/btn_free_gift.png", threshold = 0.97) {
                        findImage("muffin/btn_free_gift.png", threshold = 0.97).click()
                        sleep(1500)
                        ifExists("muffin/btn_free_buy.png", threshold = 0.97) {
                            findImage("muffin/btn_free_buy.png", threshold = 0.97).click()
                            log("活动中心：领取免费礼包（免费星钻）")
                            sleep(1500)
                            tap(360, 300); sleep(1000)
                        }
                    }
                }
            }

            loop(2) {
                ifExists("muffin/panel_activity_hub.png", threshold = 0.85, roi = RelativeRect.fromBase720(560, 1150, 160, 130)) {
                    tap(84, 1206); sleep(1000)       // 活动中心返回（门控防错页盲点）
                }
            }
            ifExists("muffin/icon_camp_activity.png", threshold = 0.85) {
                tap(360, 1210); sleep(1000)          // 仅在营地页才点冒险页签回野外场景
            }
            convergeToTown("活动中心-回城", rounds = 2)
            log("【活动中心】完成")
        }
    }

    /**
     * 星辰同行（B6 + 2026-12-22 实机抓帧补齐任务弹窗）：
     * 主城门控 → 营地 → 活动中心底部「星辰同行」页签 → `btn_star_tasks` 页锚门控 →
     * 先点右上「任务」(610,404) 依次在每日/每周/赛季三页签收完可领取任务积分 →
     * 关闭弹窗后在严格左侧免费轨 ROI (x<=365) 点击「一键领取」→ 收敛回主城。
     */
    fun ScriptBuilder.runStarCompanion(cfg: MuffinConfig) {
        if (!cfg.doStarCompanion) return

        withTownEntry("星辰同行") {
            log("【星辰同行】开始")
            tap(145, 1210); sleep(1500)              // 营地页签
            ifExists("muffin/icon_camp_activity.png", threshold = 0.85) {
                tap(60, 1130); sleep(2000)           // 旅行活动
                waitForImage("muffin/act_card_month_signin.png", timeoutMs = 8000, threshold = 0.85, intervalMs = 800)
                ifExists("muffin/act_card_month_signin.png", threshold = 0.85) {
                    tap(565, 1195); sleep(2000)      // 星辰同行页签
                    waitForImage("muffin/btn_star_tasks.png", timeoutMs = 4_000, threshold = 0.85, intervalMs = 500, roi = starTaskBtnRoi)
                    // 1. 先点「任务」收齐每日/每周/赛季任务积分，再回主页一键领免费轨等级奖励
                    ifExists("muffin/btn_star_tasks.png", threshold = 0.85, roi = starTaskBtnRoi) {
                        findImage("muffin/btn_star_tasks.png", threshold = 0.85, roi = starTaskBtnRoi).click()
                        sleep(1500)
                        waitForImage("muffin/panel_paper_tasks.png", timeoutMs = 4_000, threshold = 0.85, intervalMs = 500, roi = starTaskPopupTitleRoi)
                        ifExists("muffin/panel_paper_tasks.png", threshold = 0.85, roi = starTaskPopupTitleRoi) {
                            for ((tabX, tabY) in starTaskTabs) {
                                tap(tabX, tabY); sleep(800)
                                loop(3) {
                                    ifTextExists("领取", exact = true, roi = starTaskClaimColRoi) {
                                        clickText("领取", exact = true, roi = starTaskClaimColRoi)
                                        log("星辰同行：领取任务积分")
                                        sleep(1200)
                                        ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1020); sleep(700) }
                                        tap(360, 1150); sleep(600)
                                    }
                                }
                            }
                            loop(3) {
                                ifExists("muffin/panel_paper_tasks.png", threshold = 0.85, roi = starTaskPopupTitleRoi) {
                                    tap(88, 1205); sleep(900) // 返回关闭任务弹窗
                                }
                            }
                        }
                    }
                    // 2. 左侧免费轨「一键领取」（严控 ROI 在 x<=365，绝不触碰右侧 ¥68 解锁按钮）
                    ifExists("muffin/btn_yijian_lingqu.png", threshold = 0.90, roi = starClaimBtnRoi) {
                        findImage("muffin/btn_yijian_lingqu.png", threshold = 0.90, roi = starClaimBtnRoi).click()
                        log("星辰同行：点击一键领取（免费轨）")
                        sleep(1500)
                        loop(3) {
                            ifExists("muffin/panel_reward.png", threshold = 0.85) {
                                tap(360, 1020)
                                log("星辰同行：领取免费轨奖励")
                                sleep(1000)
                            }
                            sleep(600)
                        }
                    }
                }
            }
            loop(2) {
                ifExists("muffin/panel_activity_hub.png", threshold = 0.85, roi = RelativeRect.fromBase720(560, 1150, 160, 130)) {
                    tap(84, 1206); sleep(1000)       // 活动中心返回（门控防错页盲点）
                }
            }
            ifExists("muffin/icon_camp_activity.png", threshold = 0.85) {
                tap(360, 1210); sleep(1000)          // 仅在营地页才点冒险页签回野外场景
            }
            convergeToTown("星辰同行-回城", rounds = 2)
            log("【星辰同行】完成")
        }
    }
}
