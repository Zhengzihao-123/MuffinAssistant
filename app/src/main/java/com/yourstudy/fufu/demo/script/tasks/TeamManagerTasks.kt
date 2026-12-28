package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.ColorCheck
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown
import com.yourstudy.fufu.demo.script.tasks.TaskNav.withTownEntry

/**
 * 麦乐兽战队经理（主城右侧限时活动）：
 * 主城门控 → 右侧活动栏自适应识别 `icon_town_team_manager.png`（不硬编码槽位，随限时活动上下偏移）→
 * 确认 `panel_team_manager.png`（「对局奖励」标题栏）→
 * 循环最多 [MAX_MATCH_ROUNDS] 轮：
 *   1) 扫描下方 5 档「对局奖励」（5/10/15/20/25），检出橙黄可领圆点 [CLAIM_DOT_ORANGE] 即点击领取；
 *   2) 校验 5 档「对局奖励」是否全部出现绿色 ✓ [GREEN_CHECK]；若全部已领则不再匹配；
 *   3) 任一档缺失绿色 ✓ 时，点击「开始匹配」→ 等待进入对局（主页消失，排队中不误取消）→
 *      等待对局结束（最长 300s 覆盖 4 分钟必结束 + 1 分钟余量），期间一旦命中 `panel_tm_end.png`
 *      （「比赛结束」）立即点击提前跳过 30s 倒计时返回主页；
 *   4) 回到主页后再走下一轮领奖与 5/5 绿色 ✓ 判定；
 * 全部每日奖励完成后，扫描上方 5 档「驯兽师」总分奖励（50/100/150/200/250），有橙黄圆点则逐一领取 → 返回主城。
 */
object TeamManagerTasks {

    const val TPL_TOWN_ICON = "muffin/icon_town_team_manager.png"
    const val TPL_PANEL = "muffin/panel_team_manager.png"
    const val TPL_START_MATCH = "muffin/btn_tm_start_match.png"
    const val TPL_END_SCREEN = "muffin/panel_tm_end.png"
    const val TPL_REWARD = "muffin/panel_reward.png"

    /** 可领橙黄圆点（实测 live1/live2 RGB=250..254,184..199,62..63，u_match=246,163,69；与未解锁白底 minD=168..214） */
    const val CLAIM_DOT_ORANGE = 0xFFFAAF41.toInt()
    const val CLAIM_DOT_TOL = 28

    /** 已领鲜绿对勾（实测 live1 3/3 命中 minD=0；未领 minD=174..199） */
    const val GREEN_CHECK = 0xFF77E540.toInt()
    const val GREEN_CHECK_TOL = 28

    const val MAX_MATCH_ROUNDS = 6
    const val MATCH_QUEUE_TIMEOUT_MS = 120_000L
    const val MATCH_QUEUE_POLL_MS = 2_000L
    const val MATCH_DURATION_TIMEOUT_MS = 300_000L // 4 分钟必结束 + 1 分钟缓冲
    const val MATCH_DURATION_POLL_MS = 4_000L

    const val TOP_REWARD_Y = 289
    const val DAILY_REWARD_Y = 983
    const val END_SKIP_X = 360
    const val END_SKIP_Y = 1100
    const val BACK_BTN_X = 88
    const val BACK_BTN_Y = 1205

    val TOP_REWARD_XS = listOf(250, 330, 410, 490, 570)
    val DAILY_REWARD_XS = listOf(228, 314, 400, 486, 572)

    val townDockRoi = RelativeRect.fromBase720(500, 260, 160, 520)
    val panelHeaderRoi = RelativeRect.fromBase720(180, 840, 360, 150)
    val startMatchRoi = RelativeRect.fromBase720(240, 1060, 260, 120)
    val endTitleRoi = RelativeRect.fromBase720(150, 370, 420, 160)

    fun topDotRoi(cx: Int): RelativeRect = RelativeRect.fromBase720(cx + 8, 252, 26, 26)
    fun dailyDotRoi(cx: Int): RelativeRect = RelativeRect.fromBase720(cx + 8, 948, 26, 26)
    fun dailyGreenRoi(cx: Int): RelativeRect = RelativeRect.fromBase720(cx - 24, 962, 48, 44)

    val DAILY_GREEN_CHECKS: List<ColorCheck> = DAILY_REWARD_XS.map { cx ->
        ColorCheck(color = GREEN_CHECK, tolerance = GREEN_CHECK_TOL, roi = dailyGreenRoi(cx))
    }

    private fun ScriptBuilder.claimOrangeDotRow(
        label: String,
        xs: List<Int>,
        tapY: Int,
        dotRoiOf: (Int) -> RelativeRect
    ) {
        for ((idx, cx) in xs.withIndex()) {
            ifColorExists(CLAIM_DOT_ORANGE, tolerance = CLAIM_DOT_TOL, roi = dotRoiOf(cx)) {
                tap(cx, tapY)
                log("战队经理：领取${label}第 ${idx + 1} 档奖励")
                waitForImage(TPL_REWARD, timeoutMs = 3_500L, threshold = 0.85, intervalMs = 500L, required = false)
                ifExists(TPL_REWARD, threshold = 0.85) {
                    tap(360, 1020)
                    sleep(700)
                }
                sleep(400)
            }
        }
    }

    fun ScriptBuilder.runTeamManager(cfg: MuffinConfig) {
        if (!cfg.doTeamManager) {
            log("【战队经理】已关闭，跳过")
            return
        }
        withTownEntry("战队经理") {
            log("【战队经理】开始")
            ifExists(TPL_TOWN_ICON, threshold = 0.82, roi = townDockRoi) {
                findImage(TPL_TOWN_ICON, threshold = 0.82, roi = townDockRoi).click()
                log("战队经理：主城识别到入口并点击")
                sleep(1500)
            }
            ifNotExists(TPL_PANEL, threshold = 0.85, roi = panelHeaderRoi) {
                // 主城人物翅膀/特效可能压低半透明字样模板分，走 OCR「战队经理」精准兜底
                ifTextExists("战队经理", roi = townDockRoi) {
                    clickText("战队经理", roi = townDockRoi)
                    log("战队经理：OCR 识别到入口并点击")
                    sleep(1500)
                }
            }
            waitForImage(
                TPL_PANEL,
                timeoutMs = 6_000L,
                threshold = 0.85,
                intervalMs = 600L,
                roi = panelHeaderRoi,
                required = false
            )
            ifExists(TPL_PANEL, threshold = 0.85, roi = panelHeaderRoi) {
                // 1. 循环领取每日奖励 → 未全部绿勾则继续匹配并提前跳过结算倒计时
                loop(MAX_MATCH_ROUNDS) {
                    ifExists(TPL_PANEL, threshold = 0.85, roi = panelHeaderRoi) {
                        claimOrangeDotRow("对局奖励", DAILY_REWARD_XS, DAILY_REWARD_Y, ::dailyDotRoi)
                        ifAnyColorMissing(DAILY_GREEN_CHECKS) {
                            ifExists(TPL_START_MATCH, threshold = 0.85, roi = startMatchRoi) {
                                findImage(TPL_START_MATCH, threshold = 0.85, roi = startMatchRoi).click()
                                log("战队经理：每日奖励未全部领取，点击开始匹配")
                                sleep(1500)
                            }
                            // 等待匹配成功进入对局（匹配中按钮变为「匹配中 MM:SS」，btn_tm_start_match 不命中，不会误取消）
                            waitUntilImageGoneWithPoll(
                                templateName = TPL_PANEL,
                                timeoutMs = MATCH_QUEUE_TIMEOUT_MS,
                                intervalMs = MATCH_QUEUE_POLL_MS,
                                threshold = 0.85,
                                roi = panelHeaderRoi,
                                required = false
                            ) {
                                ifExists(TPL_START_MATCH, threshold = 0.85, roi = startMatchRoi) {
                                    findImage(TPL_START_MATCH, threshold = 0.85, roi = startMatchRoi).click()
                                    log("战队经理：仍在主页且未处于匹配中，补点开始匹配")
                                    sleep(1200)
                                }
                            }
                            // 等待比赛结束并返回主页（4 分钟必结束，最长等 5 分钟；命中「比赛结束」立即点击跳过 30s 倒计时）
                            waitForImageWithPoll(
                                templateName = TPL_PANEL,
                                timeoutMs = MATCH_DURATION_TIMEOUT_MS,
                                intervalMs = MATCH_DURATION_POLL_MS,
                                threshold = 0.85,
                                roi = panelHeaderRoi,
                                required = false
                            ) {
                                ifExists(TPL_END_SCREEN, threshold = 0.85, roi = endTitleRoi) {
                                    tap(END_SKIP_X, END_SKIP_Y)
                                    log("战队经理：检测到比赛结束，点击提前返回")
                                    sleep(1500)
                                }
                                ifTextExists("比赛结束", roi = endTitleRoi) {
                                    tap(END_SKIP_X, END_SKIP_Y)
                                    log("战队经理：OCR 检测到比赛结束，点击提前返回")
                                    sleep(1500)
                                }
                            }
                            sleep(800)
                        }
                    }
                }

                // 2. 每日奖励全部结束后，最终复扫一遍下方并检查领取上方「驯兽师」总分奖励
                ifExists(TPL_PANEL, threshold = 0.85, roi = panelHeaderRoi) {
                    claimOrangeDotRow("对局奖励", DAILY_REWARD_XS, DAILY_REWARD_Y, ::dailyDotRoi)
                    claimOrangeDotRow("驯兽师", TOP_REWARD_XS, TOP_REWARD_Y, ::topDotRoi)
                    loop(3) {
                        ifExists(TPL_PANEL, threshold = 0.85, roi = panelHeaderRoi) {
                            tap(BACK_BTN_X, BACK_BTN_Y)
                            sleep(900)
                        }
                    }
                }
            }
            convergeToTown("战队经理-回城", rounds = 2)
            log("【战队经理】完成")
        }
    }
}
