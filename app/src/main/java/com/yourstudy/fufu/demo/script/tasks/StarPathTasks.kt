package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown
import com.yourstudy.fufu.demo.script.tasks.TaskNav.withTownEntry

/**
 * 星途强化（稚星道途）：
 * 主城门控 → 底部「旅人」页签 → 点击「稚星道途」入口 → 确认「启明」锚点 →
 * 从左到右、从上到下依次点击 6 个星位弹窗 → 只要底部「升级」按钮为亮蓝激活态，
 * 就先点「最大」再点「升级」→ 变灰后关闭弹窗切下一个星位 → 收敛回主城。
 *
 * 实测 720×1280 关键结论（2026-12-27）：
 * - 灰度 TM_CCOEFF_NORMED 无法区分蓝/灰「升级」按钮（相似度 1.000），必须叠加 0xFF6C92C2 颜色门控。
 * - 按 step=8、Manhattan 距离 tol=25（阈值 75）模拟：蓝态最小距离 8（98px），灰态最小距离 86–87（0px）。
 * - 弹窗顶部 (360, 120) 点击可稳定关闭弹窗且不退出「稚星道途」；(88, 1205) 返回「旅人」。
 */
object StarPathTasks {

    const val TPL_ENTRY = "muffin/btn_star_path_entry.png"
    const val TPL_PANEL = "muffin/panel_star_path.png"
    const val TPL_MAX_BTN = "muffin/btn_star_path_max.png"

    /** 与大厅激活蓝钮同色相：蓝态 98px (minDist=8)，灰态 0px (minDist=86..87) */
    const val UPGRADE_ACTIVE_BLUE = 0xFF6C92C2.toInt()
    const val UPGRADE_BLUE_TOLERANCE = 25

    const val TRAVELER_TAB_X = 460
    const val TRAVELER_TAB_Y = 1200
    const val MAX_BTN_X = 544
    const val MAX_BTN_Y = 934
    const val UPGRADE_BTN_X = 360
    const val UPGRADE_BTN_Y = 992
    const val POPUP_CLOSE_X = 360
    const val POPUP_CLOSE_Y = 120
    const val BACK_BTN_X = 88
    const val BACK_BTN_Y = 1205
    const val MAX_UPGRADE_BATCHES = 6

    data class StarSlot(val label: String, val x: Int, val y: Int)

    /** 6 个星位，严格按「从左到右、从上到下」顺序排列 */
    val SLOTS = listOf(
        StarSlot("左上", 82, 402),
        StarSlot("右上", 638, 402),
        StarSlot("左中", 82, 580),
        StarSlot("右中", 638, 580),
        StarSlot("左下", 82, 757),
        StarSlot("右下", 638, 757)
    )

    private val entryBtnRoi = RelativeRect.fromBase720(420, 380, 160, 180)
    private val panelTabRoi = RelativeRect.fromBase720(480, 1130, 150, 140)
    private val maxBtnRoi = RelativeRect.fromBase720(470, 880, 150, 110)
    private val upgradeBtnRoi = RelativeRect.fromBase720(232, 956, 256, 70)

    fun ScriptBuilder.runStarPathUpgrade(cfg: MuffinConfig) {
        if (!cfg.doStarPathUpgrade) return

        withTownEntry("星途强化") {
            log("【星途强化】开始（从左到右从上到下依次最大升级）")
            loop(2) {
                tap(TRAVELER_TAB_X, TRAVELER_TAB_Y); sleep(900) // 底部旅人页签（双击幂等防吞）
            }
            waitForImage(TPL_ENTRY, timeoutMs = 4_000L, threshold = 0.78, roi = entryBtnRoi, required = false)
            ifExists(TPL_ENTRY, threshold = 0.78, roi = entryBtnRoi) {
                findImage(TPL_ENTRY, threshold = 0.78, roi = entryBtnRoi).click()
                sleep(1200)
                waitForImage(TPL_PANEL, timeoutMs = 5_000L, threshold = 0.85, roi = panelTabRoi, required = false)
                ifExists(TPL_PANEL, threshold = 0.85, roi = panelTabRoi) {
                    for (slot in SLOTS) {
                        tap(slot.x, slot.y); sleep(700)
                        waitForImage(
                            TPL_MAX_BTN,
                            timeoutMs = 3_000L,
                            threshold = 0.85,
                            roi = maxBtnRoi,
                            required = false
                        )
                        ifExists(TPL_MAX_BTN, threshold = 0.85, roi = maxBtnRoi) {
                            loop(MAX_UPGRADE_BATCHES) {
                                ifExists(TPL_MAX_BTN, threshold = 0.85, roi = maxBtnRoi) {
                                    ifColorExists(
                                        UPGRADE_ACTIVE_BLUE,
                                        tolerance = UPGRADE_BLUE_TOLERANCE,
                                        roi = upgradeBtnRoi
                                    ) {
                                        tap(MAX_BTN_X, MAX_BTN_Y); sleep(300) // 点「最大」
                                        ifColorExists(
                                            UPGRADE_ACTIVE_BLUE,
                                            tolerance = UPGRADE_BLUE_TOLERANCE,
                                            roi = upgradeBtnRoi
                                        ) {
                                            tap(UPGRADE_BTN_X, UPGRADE_BTN_Y); sleep(900) // 点「升级」
                                            log("星途强化：${slot.label}已执行最大并升级")
                                        }
                                    }
                                }
                            }
                            loop(2) {
                                ifExists(TPL_MAX_BTN, threshold = 0.85, roi = maxBtnRoi) {
                                    tap(POPUP_CLOSE_X, POPUP_CLOSE_Y); sleep(500) // 关闭星位弹窗
                                }
                            }
                        }
                    }
                    tap(BACK_BTN_X, BACK_BTN_Y); sleep(900) // 返回旅人
                }
            }
            loop(2) {
                tap(360, 1205); sleep(700) // 冒险页签回主城
            }
            convergeToTown("星途强化-回城", rounds = 3)
            log("【星途强化】完成")
        }
    }
}
