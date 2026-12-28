package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown
import com.yourstudy.fufu.demo.script.tasks.TaskNav.withTownEntry

/**
 * 拾光奇旅（营地限时活动，基础日程免费轨）：
 * 主城门控 → 营地页签 → 营地左列活动栏识别 `icon_camp_shiguang.png`（不硬编码固定槽位，随活动增减自适应）→
 * 确认 `panel_shiguang.png`（「基础日程 / 额外日程」栏头，免疫背景换皮）→
 * 若右上哑铃经验图标存在红点则点击领取并关奖励弹窗 →
 * 若左下「一键领取」存在红点且模板命中（严格限定左侧免费轨 x<=380、点击蓝钮中心 x=248，绝不触碰右侧黄色「激活」付费按钮）则领取 →
 * 左下返回营地并收敛回主城。
 */
object ShiGuangQiLvTasks {

    const val TPL_CAMP_ICON = "muffin/icon_camp_shiguang.png"
    const val TPL_PANEL = "muffin/panel_shiguang.png"
    const val TPL_EXP_ICON = "muffin/icon_shiguang_exp.png"
    const val TPL_CLAIM_ALL = "muffin/btn_yijian_lingqu.png"

    /** 红点色相 #F56042（紧容差 tol=25、step=8 模拟验证：ON=2~3命中 minDist=3~4，OFF=0命中 minDist=142~254） */
    const val DOT_RED = 0xFFF56042.toInt()
    const val DOT_TOLERANCE = 25

    /** 蓝色「一键领取」按钮实测像素中心 (x=163..334, y=1129)，物理远离右侧黄色「激活」 */
    const val CLAIM_BTN_X = 248
    const val CLAIM_BTN_Y = 1129
    const val BACK_BTN_X = 88
    const val BACK_BTN_Y = 1205

    val campDockRoi = RelativeRect.fromBase720(0, 500, 260, 680)
    val panelHeaderRoi = RelativeRect.fromBase720(0, 260, 720, 220)
    // 起始 y=256，物理隔离上方黄色「激活」圆钮（底缘 y<=252）
    val expIconRoi = RelativeRect.fromBase720(550, 256, 140, 104)
    val expDotRoi = RelativeRect.fromBase720(618, 264, 32, 32)
    // 严格限定左侧免费轨「一键领取」区域 (x=140..380) 与其右上红点
    val claimBtnRoi = RelativeRect.fromBase720(140, 1080, 240, 95)
    val claimDotRoi = RelativeRect.fromBase720(312, 1098, 28, 28)

    fun ScriptBuilder.runShiGuangQiLv(cfg: MuffinConfig) {
        if (!cfg.doShiGuangQiLv) {
            log("【拾光奇旅】已关闭，跳过")
            return
        }
        withTownEntry("拾光奇旅") {
            log("【拾光奇旅】开始")
            tap(145, 1210); sleep(1500) // 营地页签
            ifExists("muffin/icon_camp_activity.png", threshold = 0.85) {
                ifExists(TPL_CAMP_ICON, threshold = 0.85, roi = campDockRoi) {
                    findImage(TPL_CAMP_ICON, threshold = 0.85, roi = campDockRoi).click()
                    log("拾光奇旅：营地识别到入口并点击")
                    sleep(1800)
                    waitForImage(
                        TPL_PANEL,
                        timeoutMs = 6_000L,
                        threshold = 0.85,
                        intervalMs = 600L,
                        roi = panelHeaderRoi,
                        required = false
                    )
                    ifExists(TPL_PANEL, threshold = 0.85, roi = panelHeaderRoi) {
                        // 1. 若右上哑铃图标（X10 经验）带红点，先领取经验（可能触发升级让左下「一键领取」亮红点）
                        ifExists(TPL_EXP_ICON, threshold = 0.85, roi = expIconRoi) {
                            ifColorExists(DOT_RED, tolerance = DOT_TOLERANCE, roi = expDotRoi) {
                                findImage(TPL_EXP_ICON, threshold = 0.85, roi = expIconRoi).click()
                                log("拾光奇旅：领取右上经验奖励")
                                waitForImage("muffin/panel_reward.png", timeoutMs = 4_000L, threshold = 0.85, intervalMs = 500L, required = false)
                                ifExists("muffin/panel_reward.png", threshold = 0.85) {
                                    tap(360, 1020); sleep(900)
                                }
                                sleep(600) // 等待左下红点刷新
                            }
                        }

                        // 2. 基础日程免费轨「一键领取」（红点门控 + 左侧 ROI + 固定点击蓝钮中心，绝不碰右侧黄色「激活」）
                        ifColorExists(DOT_RED, tolerance = DOT_TOLERANCE, roi = claimDotRoi) {
                            ifExists(TPL_CLAIM_ALL, threshold = 0.90, roi = claimBtnRoi) {
                                tap(CLAIM_BTN_X, CLAIM_BTN_Y)
                                log("拾光奇旅：点击一键领取（基础日程免费轨）")
                                waitForImage("muffin/panel_reward.png", timeoutMs = 4_000L, threshold = 0.85, intervalMs = 500L, required = false)
                                loop(3) {
                                    ifExists("muffin/panel_reward.png", threshold = 0.85) {
                                        tap(360, 1020)
                                        log("拾光奇旅：关闭奖励弹窗")
                                        sleep(900)
                                    }
                                }
                            }
                        }

                        // 3. 返回营地
                        loop(3) {
                            ifExists(TPL_PANEL, threshold = 0.85, roi = panelHeaderRoi) {
                                tap(BACK_BTN_X, BACK_BTN_Y); sleep(900)
                            }
                        }
                    }
                }
            }
            ifExists("muffin/icon_camp_activity.png", threshold = 0.85) {
                tap(360, 1210); sleep(1000) // 冒险页签回野外场景
            }
            convergeToTown("拾光奇旅-回城", rounds = 2)
            log("【拾光奇旅】完成")
        }
    }
}
