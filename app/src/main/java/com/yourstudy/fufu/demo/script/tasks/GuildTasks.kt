package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown
import com.yourstudy.fufu.demo.script.tasks.TaskNav.withTownEntry

/**
 * 旅团日常组（B6 + 2026-12-13 扩充 6 模块）：
 * - 旅团之树浇水（runGuildWatering）
 * - 服务区快速一键购买（runGuildServiceBuy，默认关）
 * - 旅团任务与成就领取（runGuildQuests）
 * - 仓鼠球计划推球 + 可配置星钻门槛礼包购买（runGuildHamsterBall，默认阈值 0=只买免费）
 * - 许愿墙领取并自动重选上次所选道具（runGuildWishWall，默认记忆当前许愿图标并复选）
 * - 调查队镜像组队清秘钥（runGuildInvestigation，默认关）
 *
 * 组合根 [runGuildDailyGroup] 遵守「主城进 → 旅团大厅内按配置依次完成 → 主城出」聚合流契约，
 * 各独立入口同样完整支持单模块「主城进 → 主城出」测试与调用。
 */
object GuildTasks {

    private const val WISH_LEARNED_KEY = "guild_wish_item"
    private const val UI_DOT_RED = 0xFFF56042.toInt()
    private const val LOBBY_ACTIVE_BLUE = 0xFF6C92C2.toInt()

    private val townGuildIconRoi = RelativeRect.fromBase720(600, 380, 120, 360)
    private val guildMenuRoi = RelativeRect.fromBase720(600, 520, 120, 480)
    private val questTitleRoi = RelativeRect.fromBase720(220, 75, 280, 65)
    private val questClaimColRoi = RelativeRect.fromBase720(420, 440, 220, 620)
    // ADB 实测：旅团任务宝箱本身无红点 (0 px)，红点仅在底栏「旅团任务」页签右上角 (x=465..476, y=1094..1105)
    private val questTabDotRoi = RelativeRect.fromBase720(458, 1086, 28, 28)
    private val questMilestoneCenters = listOf(243 to 390, 322 to 390, 402 to 390, 481 to 390, 560 to 390)

    private val ballTitleRoi = RelativeRect.fromBase720(180, 50, 360, 100)
    // ADB 实测「1285.1米/1000米」白字位于 y=255..272（y=189 为阶段标题横幅）
    private val ballProgressRoi = RelativeRect.fromBase720(210, 240, 310, 50)
    // 紧裁折扣后当前价格行（y=336..374），彻底避开上方删除线原价（y<=335）干扰 OCR
    private val ballPriceRoi = RelativeRect.fromBase720(496, 336, 95, 38)
    private val ballZeroPriceRoi = RelativeRect.fromBase720(482, 330, 82, 46)
    private val ballBuyBtnRoi = RelativeRect.fromBase720(410, 365, 205, 76)
    private val ballConfirmBtnRoi = RelativeRect.fromBase720(360, 730, 240, 100)
    private val ballConfirmTextRoi = RelativeRect.fromBase720(120, 420, 480, 260)
    private val ballPush1of1Roi = RelativeRect.fromBase720(455, 1070, 120, 50)
    private val ballYesterdayRoi = RelativeRect.fromBase720(180, 120, 360, 260)

    private val wishHeaderRoi = RelativeRect.fromBase720(68, 225, 145, 42)
    private val wishMySlotRoi = RelativeRect.fromBase720(68, 220, 145, 230)
    private val wishMyIconRoi = RelativeRect.fromBase720(110, 272, 64, 64)
    private val wishClaimBtnRoi = RelativeRect.fromBase720(68, 390, 145, 58)
    private val wishPickerTitleRoi = RelativeRect.fromBase720(220, 120, 280, 95)
    private val wishPickerGridRoi = RelativeRect.fromBase720(110, 195, 500, 770)
    private val wishTabs = listOf(315 to 1105, 440 to 1105, 565 to 1105) // 麦乐兽 / 骑行兽 / 秘宝

    private val investigationKeyRoi = RelativeRect.fromBase720(560, 72, 140, 46)
    private val teamBubbleTextRoi = RelativeRect.fromBase720(520, 500, 200, 240)
    private val confirmWideRoi = RelativeRect.fromBase720(180, 666, 396, 153)
    private val lobbyBtnColorRoi = RelativeRect.fromBase720(250, 955, 220, 70)
    private val inviteListRoi = RelativeRect(0.60f, 0.30f, 0.30f, 0.48f)

    /** 统一旅团入口聚合：一次进大厅依次执行开启的旅团子项，结束后收敛回主城 */
    fun ScriptBuilder.runGuildDailyGroup(cfg: MuffinConfig) {
        if (!cfg.doGuildWatering &&
            !cfg.doGuildServiceBuy &&
            !cfg.doGuildQuests &&
            !cfg.doGuildHamsterBall &&
            !cfg.doGuildWishWall &&
            !cfg.doGuildInvestigation
        ) {
            return
        }
        withGuildHall("旅团日常") {
            if (cfg.doGuildWatering) runWateringInHall(cfg) else log("【旅团浇水】已关闭，跳过")
            if (cfg.doGuildServiceBuy) runServiceBuyInHall()
            if (cfg.doGuildQuests) runQuestsInHall()
            if (cfg.doGuildHamsterBall) runHamsterBallInHall(cfg)
            if (cfg.doGuildWishWall) runWishWallInHall(cfg)
            if (cfg.doGuildInvestigation) runInvestigationInHall()
        }
    }

    /** 独立入口：旅团之树浇水 */
    fun ScriptBuilder.runGuildWatering(cfg: MuffinConfig) {
        if (!cfg.doGuildWatering) {
            log("【旅团浇水】已关闭，跳过")
            return
        }
        withGuildHall("旅团浇水") {
            runWateringInHall(cfg)
        }
    }

    /** 独立入口：旅团服务区快速一键购买（按上次自选清单，默认关） */
    fun ScriptBuilder.runGuildServiceBuy(cfg: MuffinConfig) {
        if (!cfg.doGuildServiceBuy) return
        withGuildHall("旅团服务区") {
            runServiceBuyInHall()
        }
    }

    /** 独立入口：旅团任务与成就领取 */
    fun ScriptBuilder.runGuildQuests(cfg: MuffinConfig) {
        if (!cfg.doGuildQuests) return
        withGuildHall("旅团任务") {
            runQuestsInHall()
        }
    }

    /** 独立入口：仓鼠球计划推球 + 可配置星钻门槛礼包 */
    fun ScriptBuilder.runGuildHamsterBall(cfg: MuffinConfig) {
        if (!cfg.doGuildHamsterBall) return
        withGuildHall("仓鼠球计划") {
            runHamsterBallInHall(cfg)
        }
    }

    /** 独立入口：许愿墙领取与自动重选 */
    fun ScriptBuilder.runGuildWishWall(cfg: MuffinConfig) {
        if (!cfg.doGuildWishWall) return
        withGuildHall("旅团许愿墙") {
            runWishWallInHall(cfg)
        }
    }

    /** 独立入口：旅团调查队自动清空秘钥（默认关） */
    fun ScriptBuilder.runGuildInvestigation(cfg: MuffinConfig) {
        if (!cfg.doGuildInvestigation) return
        withGuildHall("旅团调查队") {
            runInvestigationInHall()
        }
    }

    /** 共用主城 → 旅团大厅门控封装（含防红点位移图标匹配 + 按压兜底） */
    private fun ScriptBuilder.withGuildHall(caller: String, block: ScriptBuilder.() -> Unit) {
        withTownEntry(caller) {
            ifExists("muffin/icon_guild.png", threshold = 0.78, roi = townGuildIconRoi) {
                findImage("muffin/icon_guild.png", threshold = 0.78, roi = townGuildIconRoi).click()
                sleep(2000)
            }
            // 若图标偶发未中或仍有主城底栏，补固定坐标点击与按压兜底
            ifExists("muffin/tab_adventure.png", threshold = 0.72, roi = TaskNav.tabAdventureRoi) {
                tap(670, 560)
                sleep(2000)
            }
            waitGuildHallMenu(timeoutMs = 4_000L)
            ifExists("muffin/tab_adventure.png", threshold = 0.72, roi = TaskNav.tabAdventureRoi) {
                swipe(670, 560, 670, 560, 200)
                sleep(2500)
                waitGuildHallMenu(timeoutMs = 3_000L)
            }
            ifTextExists("许愿墙", roi = guildMenuRoi) {
                log("$caller：已进入旅团大厅")
                block()
            }
            ifExists("muffin/panel_guild_tree.png", threshold = 0.85) {
                tap(159, 1200); sleep(1200)
            }
            ifTextExists("许愿墙", roi = guildMenuRoi) {
                tap(89, 1200); sleep(1500)
            }
            convergeToTown("$caller-回城", rounds = 3)
        }
    }

    private fun ScriptBuilder.waitGuildHallMenu(timeoutMs: Long = 4_000L) {
        waitForText("许愿墙", timeoutMs = timeoutMs, intervalMs = 500, roi = guildMenuRoi, required = false)
    }

    private fun ScriptBuilder.exitSubPanelToHall(backX: Int = 89, backY: Int = 1200) {
        // 先清离线/胜利/奖励弹窗，防止盖住旅团大厅致等待「许愿墙」超时
        loop(2) {
            ifExists("muffin/popup_offline.png") { tap(360, 1100); sleep(800) }
            ifExists("muffin/popup_victory.png") { tap(360, 1100); sleep(800) }
            ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1100); sleep(800) }
        }
        tap(backX, backY); sleep(1200)
        waitGuildHallMenu(timeoutMs = 4_000L)
    }

    private fun ScriptBuilder.runWateringInHall(cfg: MuffinConfig) {
        log("【旅团浇水】开始（付费 ${cfg.guildWaterPaidCount} 次）")
        tap(360, 300); sleep(1200)
        waitForImage("muffin/panel_guild_tree.png", timeoutMs = 4_500, threshold = 0.85, intervalMs = 500)
        ifExists("muffin/panel_guild_tree.png", threshold = 0.85) {
            ifExists("muffin/btn_free_water.png", threshold = 0.85) {
                findImage("muffin/btn_free_water.png", threshold = 0.85).click()
                log("旅团浇水：免费浇水")
                sleep(1500)
                tap(360, 300); sleep(1000)
            }
            loop(cfg.guildWaterPaidCount) {
                ifExists("muffin/btn_water_paid.png", threshold = 0.85) {
                    findImage("muffin/btn_water_paid.png", threshold = 0.85).click()
                    log("旅团浇水：付费浇水")
                    sleep(1500)
                    tap(360, 300); sleep(1000)
                }
            }
            loop(3) {
                ifExists("muffin/panel_guild_tree.png", threshold = 0.85) {
                    tap(360, 300); sleep(600)
                    tap(159, 1200); sleep(1200)
                }
            }
            waitGuildHallMenu(timeoutMs = 4_000L)
        }
        log("【旅团浇水】完成")
    }

    private fun ScriptBuilder.runServiceBuyInHall() {
        log("【旅团服务区】开始（按上次自选清单快速购买）")
        ifTextExists("服务区", roi = guildMenuRoi) {
            clickText("服务区", roi = guildMenuRoi)
            sleep(2500) // 等待镜头拉近商店摊位（实测 ~2.0–2.5s）
            waitForImage("muffin/btn_fast_buy.png", timeoutMs = 5_000, threshold = 0.85, intervalMs = 600)
            ifExists("muffin/btn_fast_buy.png", threshold = 0.85) {
                findImage("muffin/btn_fast_buy.png", threshold = 0.85).click()
                sleep(1500)
                waitForImage("muffin/popup_fast_buy.png", timeoutMs = 4_000, threshold = 0.85, intervalMs = 600)
                ifExists("muffin/popup_fast_buy.png", threshold = 0.85) {
                    ifExists("muffin/btn_hamster_onekey_buy.png", threshold = 0.85) {
                        findImage("muffin/btn_hamster_onekey_buy.png", threshold = 0.85).click()
                        log("旅团服务区：点击一键购买")
                        sleep(1800)
                        tap(360, 1150); sleep(800)
                    }
                    tap(360, 200); sleep(800)
                }
            }
            exitSubPanelToHall()
        }
        log("【旅团服务区】完成")
    }

    private fun ScriptBuilder.runQuestsInHall() {
        log("【旅团任务】开始")
        ifTextExists("旅团任务", roi = guildMenuRoi) {
            clickText("旅团任务", roi = guildMenuRoi)
            sleep(1800)
            waitForText("旅团任务", timeoutMs = 4_000, intervalMs = 500, roi = questTitleRoi, required = false)
            ifTextExists("旅团任务", roi = questTitleRoi) {
                claimQuestRowsOnCurrentTab("旅团任务")
                // 检查「旅团成就」页签（实测底栏 (538,1108)）
                tap(538, 1108); sleep(1200)
                claimQuestRowsOnCurrentTab("旅团成就")
                // 领完任务与成就后再切回「旅团任务」(405,1108) 检查上方积分宝箱，确保新得积分立即解锁
                tap(405, 1108); sleep(1200)
                claimQuestMilestoneChests()
                exitSubPanelToHall()
            }
        }
        log("【旅团任务】完成")
    }

    private fun ScriptBuilder.claimQuestMilestoneChests() {
        for ((cx, cy) in questMilestoneCenters) {
            ifColorExists(UI_DOT_RED, tolerance = 25, roi = questTabDotRoi) {
                tap(cx, cy)
                log("旅团任务：底栏页签仍有红点 → 点击积分宝箱 ($cx,$cy)")
                waitForImage("muffin/panel_reward.png", timeoutMs = 1_800, threshold = 0.85, intervalMs = 400)
                ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1150); sleep(800) }
            }
        }
    }

    private fun ScriptBuilder.claimQuestRowsOnCurrentTab(tabLabel: String) {
        loop(4) {
            loop(3) {
                ifTextExists("领取", exact = true, roi = questClaimColRoi) {
                    clickText("领取", exact = true, roi = questClaimColRoi)
                    log("旅团任务：领取$tabLabel")
                    sleep(1000)
                    tap(360, 1150); sleep(600)
                }
            }
            swipe(360, 780, 360, 460, 300); sleep(700)
        }
    }

    private fun ScriptBuilder.runHamsterBallInHall(cfg: MuffinConfig) {
        log("【仓鼠球计划】开始（礼包购买星钻阈值 ≤ ${cfg.hamsterBallMaxDiamonds}）")
        ifExists("muffin/icon_guild_ball.png", threshold = 0.80, roi = guildMenuRoi) {
            findImage("muffin/icon_guild_ball.png", threshold = 0.80, roi = guildMenuRoi).click()
            sleep(1000)
            // 先检查是否弹出「昨日推进之王」展示窗并点空白关闭（收窄 ROI 避免全屏 OCR 拖慢），再等待面板标题
            ifTextExists("昨日", roi = ballYesterdayRoi) {
                tap(360, 1150); sleep(1000)
            }
            sleep(1000)
            waitForImage("muffin/panel_hamster_ball.png", timeoutMs = 4_000, threshold = 0.85, intervalMs = 600, roi = ballTitleRoi)
            ifExists("muffin/panel_hamster_ball.png", threshold = 0.85, roi = ballTitleRoi) {
                // 等待进度条「米/」文本加载完成，避免在半加载态（无价格框、无 0/1 或 1/1）误跳过
                waitForText("米/", timeoutMs = 6_000, intervalMs = 600, roi = ballProgressRoi, required = false)
                sleep(800)
                val buyBallStageGift: ScriptBuilder.() -> Unit = {
                    ifTextExists("购买", exact = true, roi = ballBuyBtnRoi) {
                        tap(512, 401)
                        log("仓鼠球计划：现价 ≤ ${cfg.hamsterBallMaxDiamonds} 星钻 → 点击购买阶段礼包")
                        // ADB 实测：点「购买」后会弹出二次确认窗（「是否确认要现在消耗X星钻购买礼盒？」→ 右侧「确认」(480,779)）
                        waitForImage("muffin/btn_ball_buy_confirm.png", timeoutMs = 3_000, threshold = 0.85, intervalMs = 400, roi = ballConfirmBtnRoi)
                        ifExists("muffin/btn_ball_buy_confirm.png", threshold = 0.85, roi = ballConfirmBtnRoi) {
                            ifTextExists("购买礼盒", roi = ballConfirmTextRoi) {
                                findImage("muffin/btn_ball_buy_confirm.png", threshold = 0.85, roi = ballConfirmBtnRoi).click()
                                log("仓鼠球计划：二次确认购买阶段礼包")
                                waitForImage("muffin/panel_reward.png", timeoutMs = 2_500, threshold = 0.85, intervalMs = 400)
                            }
                        }
                        ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1150); sleep(700) }
                        tap(360, 1150); sleep(900)
                    }
                }
                // 1. 顶部阶段礼包互斥门控：0 钻徽章模板优先，未命中再走现价数字 OCR <= 阈值（消除连点两次）
                ifExists("muffin/price_ball_zero.png", threshold = 0.90, roi = ballZeroPriceRoi) {
                    buyBallStageGift()
                }
                ifNotExists("muffin/price_ball_zero.png", threshold = 0.90, roi = ballZeroPriceRoi) {
                    ifNumberAtMost(roi = ballPriceRoi, maxInclusive = cfg.hamsterBallMaxDiamonds) {
                        buyBallStageGift()
                    }
                }
                // 2. 底部免费推球：用 1/1 专用模板区分（实测 1/1=1.000 / 0/1=0.838，阈值 0.92）
                ifExists("muffin/btn_ball_push_1of1.png", threshold = 0.92, roi = ballPush1of1Roi) {
                    tap(515, 1082)
                    log("仓鼠球计划：检测到 1/1 次 → 点击免费推球")
                    sleep(4000)
                    ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1150); sleep(800) }
                    tap(360, 1150); sleep(1000)
                    tap(360, 1150); sleep(800)
                }
                loop(3) {
                    ifExists("muffin/panel_reward.png", threshold = 0.85) {
                        tap(360, 1150); sleep(600)
                    }
                    ifExists("muffin/panel_hamster_ball.png", threshold = 0.85, roi = ballTitleRoi) {
                        tap(86, 1202); sleep(1200)
                    }
                }
                waitGuildHallMenu(timeoutMs = 4_000L)
            }
        }
        log("【仓鼠球计划】完成")
    }

    private fun ScriptBuilder.runWishWallInHall(cfg: MuffinConfig) {
        log("【旅团许愿墙】开始")
        ifExists("muffin/panel_guild_hall.png", threshold = 0.80, roi = guildMenuRoi) {
            findImage("muffin/panel_guild_hall.png", threshold = 0.80, roi = guildMenuRoi).click()
            sleep(2000)
            waitForText("我的许愿单", timeoutMs = 4_000, intervalMs = 500, roi = wishHeaderRoi, required = false)
            ifTextExists("我的许愿单", roi = wishHeaderRoi) {
                // 1. 先记忆当前「我的许愿单」所选图标（无论是待领取还是进行中态）
                ifExists("muffin/btn_wish_claim.png", threshold = 0.85, roi = wishClaimBtnRoi) {
                    saveTemplateCrop(WISH_LEARNED_KEY, wishMyIconRoi)
                    findImage("muffin/btn_wish_claim.png", threshold = 0.85, roi = wishClaimBtnRoi).click()
                    log("旅团许愿墙：领取已完成许愿奖励")
                    sleep(1500)
                    tap(360, 1150); sleep(1200)
                }
                ifTextExists("许愿未达成", roi = wishClaimBtnRoi) {
                    saveTemplateCrop(WISH_LEARNED_KEY, wishMyIconRoi)
                    log("旅团许愿墙：同步记录当前许愿图标，许愿进行中")
                }

                // 2. 若空出「+」格则自动重选上次所选道具（配置文本名优先 → 记忆图标模板 → 首格默认）
                ifExists("muffin/panel_wish_empty.png", threshold = 0.85, roi = wishMySlotRoi) {
                    tap(141, 315)
                    sleep(1500)
                    waitForImage("muffin/panel_wish_picker.png", timeoutMs = 4_000, threshold = 0.85, intervalMs = 500, roi = wishPickerTitleRoi)
                    ifExists("muffin/panel_wish_picker.png", threshold = 0.85, roi = wishPickerTitleRoi) {
                        for ((tabX, tabY) in wishTabs) {
                            ifExists("muffin/panel_wish_picker.png", threshold = 0.85, roi = wishPickerTitleRoi) {
                                tap(tabX, tabY); sleep(900)
                                loop(2) {
                                    ifExists("muffin/panel_wish_picker.png", threshold = 0.85, roi = wishPickerTitleRoi) {
                                        if (cfg.guildWishItemName.isNotBlank()) {
                                            ifTextExists(cfg.guildWishItemName, roi = wishPickerGridRoi) {
                                                clickText(cfg.guildWishItemName, roi = wishPickerGridRoi)
                                                log("旅团许愿墙：按名称匹配并重选 ${cfg.guildWishItemName}")
                                                sleep(600)
                                                tap(359, 1024); sleep(1200)
                                            }
                                        } else {
                                            // 点击图标下方 +45px 的商品名区域以选中绿色 ✓，绝不点图标中心弹详情窗
                                            clickSavedTemplate(
                                                key = WISH_LEARNED_KEY,
                                                roi = wishPickerGridRoi,
                                                threshold = 0.78,
                                                offsetY = 45,
                                                onHit = {
                                                    log("旅团许愿墙：命中上次所选记忆模板并确认选择")
                                                    sleep(600)
                                                    tap(359, 1024); sleep(1200)
                                                }
                                            )
                                        }
                                        ifExists("muffin/panel_wish_picker.png", threshold = 0.85, roi = wishPickerTitleRoi) {
                                            swipe(360, 780, 360, 460, 300); sleep(700)
                                        }
                                    }
                                }
                            }
                        }
                        // 兜底：若首次使用无记忆或原道具已满级下架，确认选定首格默认项
                        ifExists("muffin/panel_wish_picker.png", threshold = 0.85, roi = wishPickerTitleRoi) {
                            tap(359, 1024)
                            log("旅团许愿墙：按默认第一项提交许愿")
                            sleep(1200)
                        }
                    }
                    ifTextExists("许愿未达成", roi = wishClaimBtnRoi) {
                        saveTemplateCrop(WISH_LEARNED_KEY, wishMyIconRoi)
                    }
                }
                exitSubPanelToHall()
            }
        }
        log("【旅团许愿墙】完成")
    }

    private fun ScriptBuilder.runInvestigationInHall() {
        log("【旅团调查队】开始")
        ifTextExists("调查队", roi = guildMenuRoi) {
            clickText("调查队", roi = guildMenuRoi)
            sleep(2000)
            waitForImage("muffin/btn_investigation_start.png", timeoutMs = 5_000, threshold = 0.85, intervalMs = 600)
            ifExists("muffin/btn_investigation_start.png", threshold = 0.85) {
                for (k in 1..7) {
                    ifExists("muffin/btn_investigation_start.png", threshold = 0.85) {
                        ifTextExists("$k/7", roi = investigationKeyRoi) {
                            tap(364, 985) // 开启调查
                            log("旅团调查队：检测到 $k/7 秘钥 → 开启调查")
                            sleep(2500)
                            // 仅当确实进入调查队大厅（离开队伍钮在场且高清匹配/开始钮互斥其一在场）才执行邀请与按当前钥匙数连刷
                            ifExists("muffin/btn_likai_duiwu.png", threshold = 0.8) {
                                ifExists("muffin/btn_pipei_lobby.png", threshold = 0.88, roi = TaskNav.lobbyMatchRoi) {
                                    runInvestigationLobbyLoop(rounds = k)
                                }
                                ifNotExists("muffin/btn_pipei_lobby.png", threshold = 0.88, roi = TaskNav.lobbyMatchRoi) {
                                    ifExists("muffin/btn_kaishi_lobby.png", threshold = 0.88, roi = TaskNav.lobbyMatchRoi) {
                                        runInvestigationLobbyLoop(rounds = k)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            exitSubPanelToHall()
            // 兜底：若结算弹窗曾遮挡退队导致仍残留「调查团 正在组队」浮窗，重新点开并彻底离队
            leaveInvestigationTeamIfPresent()
        }
        log("【旅团调查队】完成")
    }

    private fun ScriptBuilder.leaveInvestigationTeamIfPresent() {
        loop(2) {
            ifExists("muffin/popup_offline.png") { tap(360, 1100); sleep(700) }
            ifExists("muffin/popup_victory.png") { tap(360, 1100); sleep(700) }
            ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1100); sleep(700) }
        }
        ifNotExists("muffin/btn_likai_duiwu.png", threshold = 0.8) {
            ifTextExists("正在组队", roi = teamBubbleTextRoi) {
                clickText("正在组队", roi = teamBubbleTextRoi)
                log("旅团调查队：检测到残留正在组队浮窗 → 重新打开大厅退队")
                waitForImage("muffin/btn_likai_duiwu.png", timeoutMs = 4_000, threshold = 0.8, intervalMs = 500, required = false)
            }
        }
        ifExists("muffin/btn_likai_duiwu.png", threshold = 0.8) {
            findImage("muffin/btn_likai_duiwu.png", threshold = 0.8).click()
            log("旅团调查队：离开队伍")
            sleep(1200)
            ifExists("muffin/btn_queding.png", threshold = 0.8, roi = confirmWideRoi) {
                findImage("muffin/btn_queding.png", threshold = 0.8, roi = confirmWideRoi).click()
                sleep(1200)
            }
        }
    }

    private fun ScriptBuilder.runInvestigationLobbyLoop(rounds: Int) {
        tap(360, 771); sleep(1200) // 空槽打开邀请弹窗
        waitForImage("muffin/panel_invite.png", timeoutMs = 4_000, threshold = 0.85, intervalMs = 500)
        ifExists("muffin/panel_invite.png", threshold = 0.85) {
            loop(3) {
                ifExists("muffin/panel_invite.png", threshold = 0.85) {
                    ifExists("muffin/btn_tianjia_jingxiang.png", threshold = 0.8, roi = inviteListRoi) {
                        findImage("muffin/btn_tianjia_jingxiang.png", threshold = 0.8, roi = inviteListRoi).click()
                        sleep(500)
                    }
                }
            }
            tap(360, 100); sleep(800)   // 关闭邀请弹窗
        }
        val runOneRound: ScriptBuilder.() -> Unit = {
            sleep(5_000)
            waitForText("开启", timeoutMs = 120_000, intervalMs = 2000, required = false)
            ifExists("muffin/btn_kaiqi_chest.png", threshold = 0.85) {
                findImage("muffin/btn_kaiqi_chest.png", threshold = 0.85).click()
                sleep(1500)
                tap(360, 1100); sleep(1000)
                tap(360, 1100); sleep(800)
            }
            ifTextExists("开启", roi = RelativeRect.fromBase720(200, 880, 320, 200)) {
                clickText("开启", roi = RelativeRect.fromBase720(200, 880, 320, 200))
                sleep(1500)
                tap(360, 1100); sleep(1000)
                tap(360, 1100); sleep(800)
            }
            // 先清离线/胜利/奖励遮罩（实测 popup_offline 盖住 btn_likai_duiwu 致超时跳过退队），再等 12s 回大厅
            loop(3) {
                ifExists("muffin/popup_offline.png") { tap(360, 1100); sleep(800) }
                ifExists("muffin/popup_victory.png") { tap(360, 1100); sleep(800) }
                ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1100); sleep(800) }
            }
            waitForImage("muffin/btn_likai_duiwu.png", timeoutMs = 12_000, threshold = 0.8, intervalMs = 600, required = false)
        }
        loop(rounds) {
            ifExists("muffin/btn_likai_duiwu.png", threshold = 0.8) {
                ifExists("muffin/btn_pipei_lobby.png", threshold = 0.88, roi = TaskNav.lobbyMatchRoi) {
                    ifColorExists(LOBBY_ACTIVE_BLUE, tolerance = 35, roi = lobbyBtnColorRoi) {
                        findImage("muffin/btn_pipei_lobby.png", threshold = 0.88, roi = TaskNav.lobbyMatchRoi).click()
                        runOneRound()
                    }
                }
                ifNotExists("muffin/btn_pipei_lobby.png", threshold = 0.88, roi = TaskNav.lobbyMatchRoi) {
                    ifExists("muffin/btn_kaishi_lobby.png", threshold = 0.88, roi = TaskNav.lobbyMatchRoi) {
                        ifColorExists(LOBBY_ACTIVE_BLUE, tolerance = 35, roi = lobbyBtnColorRoi) {
                            findImage("muffin/btn_kaishi_lobby.png", threshold = 0.88, roi = TaskNav.lobbyMatchRoi).click()
                            runOneRound()
                        }
                    }
                }
            }
        }
        leaveInvestigationTeamIfPresent()
    }
}
