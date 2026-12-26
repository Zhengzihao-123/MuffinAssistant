package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown
import com.yourstudy.fufu.demo.script.tasks.TaskNav.withTownEntry

/**
 * 月签到（B6）：主城门控 → 营地 → 营地旅行活动锚门控 → 月签到卡片 →
 * 先点击今日签到 → 再用实测红点色相检查上方 5/10/15/20/25 累计签到奖励并领取 → 回主城。
 */
object SigninTasks {

    // 720×1280 像素量测：
    // 5 格橙框中心 x=249,333,417,501,586（间距 84px）、y=254；红点中心 (277,224)/(361,224)，RGB #F56042，约 210px；
    // 未达标格 tol=45 下红像素为 0。旧 20×20 灰度 dot_red_small 仅得 0.295–0.332 且旧 ROI 裁切红点下半部。
    private const val SIGNIN_DOT_RED = 0xFFF56042.toInt()
    private val milestoneCenters = listOf(249 to 254, 333 to 254, 417 to 254, 501 to 254, 586 to 254)

    fun ScriptBuilder.runMonthSignin(cfg: MuffinConfig) {
        if (!cfg.doMonthSignin) {
            log("【月签到】已关闭，跳过")
            return
        }
        withTownEntry("月签到") {
            log("【月签到】开始")
            tap(145, 1210); sleep(1500)          // 底部营地页签 → 营地场景
            ifExists("muffin/icon_camp_activity.png", threshold = 0.85) {
                tap(60, 1130); sleep(2000)       // 左列旅行活动图标 → 活动中心
                waitForImage("muffin/act_card_month_signin.png", timeoutMs = 8000, threshold = 0.85, intervalMs = 800)
                ifExists("muffin/act_card_month_signin.png", threshold = 0.85) {
                    findImage("muffin/act_card_month_signin.png", threshold = 0.85).click()
                    sleep(1500)
                    waitForImage("muffin/panel_month_signin.png", timeoutMs = 8000, threshold = 0.85, intervalMs = 800)
                    ifExists("muffin/panel_month_signin.png", threshold = 0.85) {
                        // 先签到再检累计箱，若当日签到刚凑满 5/10/15/20/25 天可当场领取
                        ifExists("muffin/btn_signin.png", threshold = 0.85) {
                            findImage("muffin/btn_signin.png", threshold = 0.85).click()
                            log("月签到：点击签到")
                            sleep(1500)
                            ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1100); sleep(800) }
                            tap(360, 300); sleep(1000)
                        }
                        if (cfg.claimMonthSigninMilestone) {
                            for ((cx, cy) in milestoneCenters) {
                                val dotRoi = RelativeRect.fromBase720(cx + 12, cy - 44, 32, 32)
                                ifColorExists(SIGNIN_DOT_RED, tolerance = 40, roi = dotRoi) {
                                    tap(cx, cy); sleep(1500)
                                    log("月签到：领取累计签到里程碑奖励 ($cx,$cy)")
                                    ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1100); sleep(800) }
                                    tap(360, 300); sleep(1000)
                                }
                            }
                        }
                        loop(3) {
                            ifExists("muffin/panel_month_signin.png", threshold = 0.85) {
                                tap(690, 600); sleep(900) // 实测 (360,1100) 无效；点弹窗右侧空白 (690,600) 必关
                            }
                        }
                    }
                }
                // 仅在确认回到旅行活动页时才点返回 (84,1206)，避免签到窗未关时后续 (360,1210) 误切到「礼包」页签
                loop(2) {
                    ifExists("muffin/panel_activity_hub.png", threshold = 0.85, roi = RelativeRect.fromBase720(560, 1150, 160, 130)) {
                        tap(84, 1206); sleep(1000)
                    }
                }
            }
            ifExists("muffin/icon_camp_activity.png", threshold = 0.85) {
                tap(360, 1210); sleep(1000)              // 仅在营地页才点冒险页签回野外场景
            }
            convergeToTown("月签到-回城", rounds = 2)
            log("【月签到】完成")
        }
    }
}
