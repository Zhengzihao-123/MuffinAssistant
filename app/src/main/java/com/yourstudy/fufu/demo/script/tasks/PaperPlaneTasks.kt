package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown
import com.yourstudy.fufu.demo.script.tasks.TaskNav.withTownEntry

/**
 * 纸翼大作战（B6 + 2026-12-13 补齐每日任务弹窗）：
 * 主城门控 → 营地 → 营地旅行活动锚门控 → 先检再小步下滑找横幅 →
 * 点右上角「任务」先领每日任务积分 → 关闭弹窗后「一键领取」领积分里程碑 → 回主城。
 */
object PaperPlaneTasks {

    private const val PAPER_DOT_RED = 0xFFF56042.toInt()
    private val paperTaskBtnRoi = RelativeRect.fromBase720(510, 160, 130, 130)
    private val paperTaskPopupTitleRoi = RelativeRect.fromBase720(200, 110, 320, 115)
    private val paperTaskClaimColRoi = RelativeRect.fromBase720(430, 240, 210, 820)
    private val paperClaimDotRoi = RelativeRect.fromBase720(420, 1022, 40, 40)

    fun ScriptBuilder.runPaperPlane(cfg: MuffinConfig) {
        if (!cfg.doPaperPlane) {
            log("【纸翼大作战】已关闭，跳过")
            return
        }
        withTownEntry("纸翼大作战") {
            log("【纸翼大作战】开始")
            tap(145, 1210); sleep(1500)              // 营地页签
            ifExists("muffin/icon_camp_activity.png", threshold = 0.85) {
                tap(60, 1130); sleep(2000)           // 旅行活动（营地左列图标，像素量测中心）
                waitForImage("muffin/act_card_month_signin.png", timeoutMs = 8000, threshold = 0.85, intervalMs = 800)
                ifExists("muffin/act_card_month_signin.png", threshold = 0.85) {
                    // 逐步小步下滑，每滑一下都以纯橙内条模板 act_banner_paper.png（免疫换皮与边缘裁切）匹配并点击
                    loop(8) {
                        ifExists("muffin/act_banner_paper.png", threshold = 0.85) {
                            findImage("muffin/act_banner_paper.png", threshold = 0.85).click()
                            log("纸翼大作战：命中活动横幅并点击")
                            sleep(2000)
                        }
                        ifExists("muffin/act_card_month_signin.png", threshold = 0.85) {
                            swipe(360, 820, 360, 560, 300); sleep(800)
                        }
                    }
                    waitForImage("muffin/panel_paper_plane.png", timeoutMs = 8000, threshold = 0.85, intervalMs = 800)
                    ifExists("muffin/panel_paper_plane.png", threshold = 0.85) {
                        // 1. 先点右上角「任务」收集每日任务积分（btn_paper_tasks 为去背景内圆，免疫期数换皮与红点）
                        ifExists("muffin/btn_paper_tasks.png", threshold = 0.85, roi = paperTaskBtnRoi) {
                            findImage("muffin/btn_paper_tasks.png", threshold = 0.85, roi = paperTaskBtnRoi).click()
                            sleep(1500)
                            waitForImage("muffin/panel_paper_tasks.png", timeoutMs = 4_000, threshold = 0.85, intervalMs = 500, roi = paperTaskPopupTitleRoi)
                            ifExists("muffin/panel_paper_tasks.png", threshold = 0.85, roi = paperTaskPopupTitleRoi) {
                                // 实测点击任意一个「领取」即可一次领完所有已完成每日任务（100/100），无需向下滑动；
                                // exact=true 精确匹配「领取」并辅以亮橙模板 0.88，领后仅在 panel_reward 在场时关闭防误关弹窗。
                                ifTextExists("领取", exact = true, roi = paperTaskClaimColRoi) {
                                    clickText("领取", exact = true, roi = paperTaskClaimColRoi)
                                    log("纸翼大作战：领取每日任务积分")
                                    sleep(1200)
                                    ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1020); sleep(700) }
                                }
                                ifExists("muffin/panel_paper_tasks.png", threshold = 0.85, roi = paperTaskPopupTitleRoi) {
                                    ifExists("muffin/btn_paper_task_claim.png", threshold = 0.88, roi = paperTaskClaimColRoi) {
                                        findImage("muffin/btn_paper_task_claim.png", threshold = 0.88, roi = paperTaskClaimColRoi).click()
                                        log("纸翼大作战：领取每日任务积分（模板）")
                                        sleep(1200)
                                        ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1020); sleep(700) }
                                    }
                                }
                                loop(3) {
                                    ifExists("muffin/panel_paper_tasks.png", threshold = 0.85, roi = paperTaskPopupTitleRoi) {
                                        tap(89, 1216); sleep(1000) // 关闭每日任务弹窗回纸翼主页
                                    }
                                }
                            }
                        }

                        // 2. 一键领取积分里程碑奖励（红点 0xFFF56042 紧容差 25 门控 + 亮屏重裁 btn_paper_claim）
                        loop(2) {
                            ifColorExists(PAPER_DOT_RED, tolerance = 25, roi = paperClaimDotRoi) {
                                ifExists("muffin/btn_paper_claim.png", threshold = 0.85) {
                                    findImage("muffin/btn_paper_claim.png", threshold = 0.85).click()
                                    log("纸翼大作战：一键领取积分奖励")
                                    sleep(1500)
                                    ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 300); sleep(800) }
                                    tap(360, 300); sleep(1000)
                                }
                            }
                        }
                        loop(3) {
                            ifExists("muffin/panel_paper_plane.png", threshold = 0.85) {
                                tap(105, 1209); sleep(800) // 纸翼页左下返回实测中心 (105,1209)
                            }
                        }
                    }
                }
                loop(2) {
                    ifExists("muffin/panel_activity_hub.png", threshold = 0.85, roi = RelativeRect.fromBase720(560, 1150, 160, 130)) {
                        tap(84, 1206); sleep(1000)       // 活动中心返回 → 营地（门控防错页盲点）
                    }
                }
            }
            ifExists("muffin/icon_camp_activity.png", threshold = 0.85) {
                tap(360, 1210); sleep(1200)          // 冒险页签回野外场景
            }
            convergeToTown("纸翼大作战-回城", rounds = 2)
            log("【纸翼大作战】完成")
        }
    }
}
