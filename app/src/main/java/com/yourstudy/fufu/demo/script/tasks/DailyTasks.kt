package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown
import com.yourstudy.fufu.demo.script.tasks.TaskNav.tabAdventureRoi
import com.yourstudy.fufu.demo.script.tasks.TaskNav.withTownEntry

/**
 * 城内日常任务：回主界面、猫猫街资源/摸鱼、猫猫烤箱、仓鼠百货、装备强化/洗炼/熔炼、冒险手册（Seg5-7 + 2026-12-12 补全）。
 */
object DailyTasks {

    private val ovenActionTextRoi = RelativeRect.fromBase720(250, 995, 220, 65)
    private val moyuCatRoi = RelativeRect.fromBase720(200, 100, 420, 360)
    private val equipActionTextRoi = RelativeRect.fromBase720(240, 820, 240, 210)
    private val equipRefineBtnRoi = RelativeRect.fromBase720(220, 940, 280, 100)
    private val equipMeltHeaderRoi = RelativeRect.fromBase720(220, 230, 280, 90)
    private val equipMeltConvertRoi = RelativeRect.fromBase720(230, 895, 240, 90)
    private val equipMeltSlot1 = 160 to 355 // ADB 实测左上第一格选中绿框中心 (160,355)
    private const val QUEST_DOT_RED = 0xFFF56042.toInt()
    private val bookOpenRoi = RelativeRect.fromBase720(600, 50, 120, 140)
    private val handbookTabRoi = RelativeRect.fromBase720(248, 1085, 122, 55)
    private val handbookTitleRoi = RelativeRect.fromBase720(220, 80, 280, 70)
    private val handbookClaimBtnRoi = RelativeRect.fromBase720(430, 500, 220, 560)
    private val handbookDailyTabBtn = 301 to 1120
    private val handbookWeeklyTabBtn = 427 to 1110
    // 积分宝箱本身无红点（ADB 实测 0 px），红点仅在底栏「每日」「每周」页签右上角；点任一达标箱即可一次收齐并消除页签红点
    private val handbookDailyDotRoi = RelativeRect.fromBase720(342, 1088, 28, 28)
    private val handbookWeeklyDotRoi = RelativeRect.fromBase720(462, 1088, 28, 28)
    private val handbookMilestoneCenters = listOf(243 to 395, 324 to 395, 406 to 395, 488 to 395, 570 to 395)

    /** 段5：回主界面（清理战斗/离线结算、延迟宝箱退出确认保护及副本列表页） */
    fun ScriptBuilder.returnToTown() {
        convergeToTown("回主城清理", rounds = 4)
    }

    /** 共用「麦乐兽 → 左上猫机浮钮 (35,283) 进麦芬/猫猫街」入口门控。 */
    private fun ScriptBuilder.enterCatStreetFromTown(caller: String, block: ScriptBuilder.() -> Unit) {
        convergeToTown(caller, rounds = 3)
        ifExists("muffin/tab_adventure.png", threshold = 0.72, roi = tabAdventureRoi) {
            tap(561, 1200); sleep(1500)
        }
        waitForImage("muffin/page_pet.png", timeoutMs = 10_000, intervalMs = 800)
        ifExists("muffin/page_pet.png", threshold = 0.85) {
            // 实测麦乐兽页左侧猫机浮钮中心 (35,283)（旧 (25,680) 已失效）
            tap(35, 283)
            sleep(2000)
            block()
            // 退出前先清可能盖屏的离线/胜利/奖励/助手弹层，避免 (88,1205) 返回点击被弹窗吞掉
            loop(2) {
                ifExists("muffin/popup_offline.png") { tap(360, 1100); sleep(700) }
                ifExists("muffin/popup_victory.png") { tap(360, 1100); sleep(700) }
                ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1100); sleep(700) }
                ifExists("muffin/popup_helper.png") { tap(88, 1205); sleep(800) }
            }
            tap(88, 1205) // 猫猫街返回 → 宠物页
            sleep(1500)
            convergeToTown("$caller-回城", rounds = 3)
        }
    }

    /** 共用「行李 → 装备页 (`btn_ronglian` 门控)」入口辅助。 */
    private fun ScriptBuilder.withEquipmentPage(caller: String, block: ScriptBuilder.() -> Unit) {
        withTownEntry(caller) {
            tap(255, 1207) // 行李页签 → 装备页
            waitForImage("muffin/btn_ronglian.png", timeoutMs = 4_000, threshold = 0.8, intervalMs = 600)
            sleep(800)
            ifExists("muffin/btn_ronglian.png", threshold = 0.8) {
                block()
            }
            convergeToTown("$caller-回城", rounds = 2)
        }
    }

    /**
     * 段6：资源 + 摸鱼（麦乐兽 → 猫机浮钮 (35,283) → 猫猫街）。
     * - 仅开摸鱼(!doResource && doMoyu)时，只用 tap(88,1205) 关闭弹窗，绝不点击 (360,1038) 误收资源；
     * - 兑换购买弹窗底部的「一键购买」金额动态变化，点击固定中心 (360,1052)，不匹配数字。
     */
    fun ScriptBuilder.runResourceAndMoyu(cfg: MuffinConfig) {
        if (!cfg.doResource && !cfg.doMoyu) return

        if (cfg.doResource) {
            log("【资源日常】猫猫街 → 麦芬助手一键收取 → 兑换卢恩固定位一键购买")
        } else {
            log("【摸鱼导航】前往猫猫街（未开资源日常，跳过助手收取与购买）")
        }
        launchApp("com.xd.cfbmf")
        sleep(1500)

        enterCatStreetFromTown("资源与摸鱼") {
            ifExists("muffin/popup_helper.png") {
                if (cfg.doResource) {
                    tap(360, 1038)
                    log("麦芬助手一键收取")
                    sleep(2500)
                    tap(360, 1150) // 空白关"获得奖励"
                    sleep(1000)
                    tap(360, 1150)
                    sleep(800)
                } else {
                    log("纯摸鱼模式：跳过麦芬助手一键收取，直接关闭弹窗")
                }
                ifExists("muffin/popup_helper.png", threshold = 0.80) {
                    tap(88, 1205)      // 关助手 → 猫猫街
                    sleep(1200)
                }
            }

            if (cfg.doResource) {
                waitForImage("muffin/icon_duihuan.png", timeoutMs = 4_000, threshold = 0.8, intervalMs = 600)
                ifExists("muffin/icon_duihuan.png", threshold = 0.8) {
                    findImage("muffin/icon_duihuan.png", threshold = 0.8).click()
                    log("点兑换卢恩 → 资源购买页")
                    sleep(2000)
                    // 底部一键购买按钮金额会随勾选动态变化，固定点按按钮几何中心 (360,1052)
                    tap(360, 1052)
                    sleep(2500)
                    tap(360, 1150)     // 空白关结果
                    sleep(1000)
                    ifTextExists("一键购买") {
                        tap(88, 1205)  // 若购买页仍在场再点返回，防空白关闭已回猫猫街时误退到宠物页
                        sleep(1200)
                    }
                }
            }

            if (cfg.doMoyu) {
                ifExists("muffin/page_pet.png") {
                    tap(35, 283)
                    sleep(1800)
                    ifExists("muffin/popup_helper.png") {
                        tap(88, 1205)
                        sleep(1200)
                    }
                }
                log("【摸鱼日常】撸芙芙（0/150 好感度）")
                loop(10) {
                    ifExists("muffin/npc_moyu_cat.png", threshold = 0.72, roi = moyuCatRoi) {
                        findImage("muffin/npc_moyu_cat.png", threshold = 0.72, roi = moyuCatRoi).click()
                        log("摸鱼一次")
                    }
                    sleep(1200)
                }
            }
        }
    }

    /**
     * 猫猫烤箱（每日烘焙 1 次猫包，耗果木不耗星钻）：
     * 进猫猫街 → 关可能弹出的麦芬助手 → 点底栏「猫猫烤箱」(579,1189) →
     * 依次点「升温」/「出炉」按钮固定位 (360,1029) → 点空白关闭奖励 → 回主城。
     */
    fun ScriptBuilder.runCatOven(cfg: MuffinConfig) {
        if (!cfg.doCatOven) return

        log("【猫猫烤箱】开始（每日烘焙1次猫包）")
        enterCatStreetFromTown("猫猫烤箱") {
            ifExists("muffin/popup_helper.png") {
                tap(88, 1205)
                sleep(1200)
            }
            waitForImage("muffin/tab_cat_oven.png", timeoutMs = 4_000, threshold = 0.85, intervalMs = 600)
            ifExists("muffin/tab_cat_oven.png", threshold = 0.85) {
                findImage("muffin/tab_cat_oven.png", threshold = 0.85).click()
                sleep(1500)
                // 第一轮可能升温或先出炉昨日猫包，每轮清理可能弹出的奖励/离线遮罩后检测升温→出炉
                loop(2) {
                    ifExists("muffin/popup_offline.png") { tap(360, 1100); sleep(800) }
                    ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1100); sleep(800) }
                    ifTextExists("出炉", roi = ovenActionTextRoi) {
                        tap(360, 1029)
                        log("猫猫烤箱：点击出炉")
                        sleep(2000)
                        tap(360, 1150) // 关闭获得奖励
                        sleep(1000)
                        ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1100); sleep(800) }
                    }
                    ifTextExists("升温", roi = ovenActionTextRoi) {
                        tap(360, 1029)
                        log("猫猫烤箱：点击升温")
                        sleep(1800)
                    }
                }
            }
        }
        log("【猫猫烤箱】完成")
    }

    /**
     * 仓鼠百货快速购买（不限金额，按玩家上次自选清单一键购买）：
     * 主城门控 → 营地 (145,1210) → 商店气泡 `icon_camp_hamster_shop` → 等待镜头缩放 →
     * `btn_fast_buy` → `popup_fast_buy` 门控 → `btn_hamster_onekey_buy` → 关弹窗回主城。
     */
    fun ScriptBuilder.runHamsterShop(cfg: MuffinConfig) {
        if (!cfg.doHamsterShop) return

        withTownEntry("仓鼠百货") {
            log("【仓鼠百货】开始（按自选清单快速购买）")
            tap(145, 1210); sleep(1500) // 营地页签
            waitForImage("muffin/icon_camp_hamster_shop.png", timeoutMs = 4_000, threshold = 0.85, intervalMs = 600)
            ifExists("muffin/icon_camp_hamster_shop.png", threshold = 0.85) {
                findImage("muffin/icon_camp_hamster_shop.png", threshold = 0.85).click()
                sleep(3500) // 等待大篷车拉近镜头与商店列表加载
                waitForImage("muffin/btn_fast_buy.png", timeoutMs = 6_000, threshold = 0.85, intervalMs = 800)
                ifExists("muffin/btn_fast_buy.png", threshold = 0.85) {
                    findImage("muffin/btn_fast_buy.png", threshold = 0.85).click()
                    sleep(1500)
                    waitForImage("muffin/popup_fast_buy.png", timeoutMs = 5_000, threshold = 0.85, intervalMs = 800)
                    ifExists("muffin/popup_fast_buy.png", threshold = 0.85) {
                        ifExists("muffin/btn_hamster_onekey_buy.png", threshold = 0.85) {
                            findImage("muffin/btn_hamster_onekey_buy.png", threshold = 0.85).click()
                            log("仓鼠百货：点击一键购买")
                            sleep(1800)
                            tap(360, 1150); sleep(800) // 关闭获得奖励
                        }
                        tap(360, 200); sleep(800)      // 若推荐窗仍开则点窗外关闭
                    }
                    tap(88, 1205); sleep(1200)         // 退出百货回营地
                }
            }
            convergeToTown("仓鼠百货-回城", rounds = 2)
            log("【仓鼠百货】完成")
        }
    }

    /**
     * 段7：装备强化（最左上方武器部位强化 1 次）：
     * 行囊 (`btn_ronglian` 门控) → 点击最左上武器格 (145,179) → OCR 验「强化」或「突破」钮在场后点 (359,869) 一次 → 退出。
     */
    fun ScriptBuilder.runEquipUpgrade(cfg: MuffinConfig) {
        if (!cfg.doEquip) return

        log("【养成日常】行囊 → 最左上方武器强化 1 次")
        withEquipmentPage("装备强化") {
            tap(145, 179); sleep(1500) // 最左上方武器格（实测中心 (145,179)）
            loop(2) {
                ifExists("muffin/btn_ronglian.png", threshold = 0.8) {
                    tap(145, 179); sleep(1200)
                }
            }
            ifTextExists("强化", roi = equipActionTextRoi) {
                clickText("强化", roi = equipActionTextRoi)
                log("装备强化：点击强化 1 次")
                sleep(1200)
            }
            ifExists("muffin/btn_tupo.png", threshold = 0.88, roi = equipActionTextRoi) {
                findImage("muffin/btn_tupo.png", threshold = 0.88, roi = equipActionTextRoi).click()
                log("装备强化：点击突破 1 次")
                sleep(1500)
                tap(360, 1150); sleep(800) // 关突破成功遮罩
            }
            tap(88, 1205); sleep(1000)     // 关装备详情
        }
    }

    /**
     * 装备洗炼（最左上方武器洗炼 1 次并保留原属性，默认关）：
     * 行囊 → 武器格 (145,179) → 「洗炼」页签 (440,1072) → 点洗炼 (359,992) → 等待并点击「保留原有」。
     */
    fun ScriptBuilder.runEquipRefine(cfg: MuffinConfig) {
        if (!cfg.doEquipRefine) return

        log("【装备洗炼】开始（洗炼 1 次并保留原属性）")
        withEquipmentPage("装备洗炼") {
            tap(145, 179); sleep(1500)
            loop(2) {
                ifExists("muffin/btn_ronglian.png", threshold = 0.8) {
                    tap(145, 179); sleep(1200)
                }
            }
            tap(440, 1072); sleep(1200) // 详情底栏「洗炼」页签（实测中心 (440,1072)）
            ifExists("muffin/btn_xilian.png", threshold = 0.88, roi = equipRefineBtnRoi) {
                findImage("muffin/btn_xilian.png", threshold = 0.88, roi = equipRefineBtnRoi).click()
                log("装备洗炼：点击洗炼")
                sleep(1500)
                waitForText("保留原有", timeoutMs = 4_000, intervalMs = 500, required = false)
                ifTextExists("保留原有") {
                    clickText("保留原有")
                    log("装备洗炼：已点击保留原有属性")
                    sleep(1000)
                }
            }
            tap(88, 1205); sleep(1000)
        }
        log("【装备洗炼】完成")
    }

    /**
     * 装备熔炼（低阶套装转化，默认关）：
     * 行囊 → 点击 `btn_ronglian` → 以 `panel_equip_melt` 模板确认弹窗 →
     * 点击 `btn_equip_melt_convert`（OCR「转化」兜底）→ 关奖励与熔炼弹窗回主城。
     */
    fun ScriptBuilder.runEquipMelt(cfg: MuffinConfig) {
        if (!cfg.doEquipMelt) return

        log("【装备熔炼】开始")
        withEquipmentPage("装备熔炼") {
            ifExists("muffin/panel_field_victory.png", threshold = 0.85) { tap(360, 1020); sleep(800) }
            ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1100); sleep(800) }
            findImage("muffin/btn_ronglian.png", threshold = 0.8).click()
            sleep(1500)
            waitForImage(
                "muffin/panel_equip_melt.png",
                timeoutMs = 4_000,
                threshold = 0.85,
                intervalMs = 500,
                roi = equipMeltHeaderRoi
            )
            ifExists("muffin/panel_equip_melt.png", threshold = 0.85, roi = equipMeltHeaderRoi) {
                // ADB 实测：打开装备熔炼弹窗后默认未选中任何装备，须先点击左上第一格装备 (160,355) 亮起绿勾再点「转化」
                tap(equipMeltSlot1.first, equipMeltSlot1.second)
                log("装备熔炼：选中左上第一格装备")
                sleep(600)
                ifExists("muffin/btn_equip_melt_convert.png", threshold = 0.85, roi = equipMeltConvertRoi) {
                    findImage("muffin/btn_equip_melt_convert.png", threshold = 0.85, roi = equipMeltConvertRoi).click()
                    log("装备熔炼：点击转化")
                    waitForImage("muffin/panel_reward.png", timeoutMs = 3_000, threshold = 0.85, intervalMs = 500)
                    ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1150); sleep(800) }
                    tap(360, 1150); sleep(800)
                }
                ifExists("muffin/panel_equip_melt.png", threshold = 0.85, roi = equipMeltHeaderRoi) {
                    ifTextExists("转化", roi = equipMeltConvertRoi) {
                        tap(359, 940)
                        log("装备熔炼：点击转化（OCR 兜底）")
                        waitForImage("muffin/panel_reward.png", timeoutMs = 2_500, threshold = 0.85, intervalMs = 500)
                        ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1150); sleep(800) }
                        tap(360, 1150); sleep(800)
                    }
                }
                loop(2) {
                    ifExists("muffin/panel_equip_melt.png", threshold = 0.85, roi = equipMeltHeaderRoi) {
                        tap(360, 150); sleep(800) // 关闭熔炼弹窗（实测点击上方空白关闭）
                    }
                }
            }
        }
        log("【装备熔炼】完成")
    }

    /**
     * B6：冒险手册每日/每周任务 + 积分宝箱领取（主城门控 → 页签验态 → 单点一次收齐任务（无下滑）→ 5 积分宝箱红点色相门控 → 回主城）。
     */
    fun ScriptBuilder.runHandbookDailyClaim(cfg: MuffinConfig) {
        if (!cfg.doHandbookClaim) return

        withTownEntry("冒险手册") {
            log("【冒险手册】每日任务与积分宝箱领取")
            tap(670, 335); sleep(2000)
            // 使用翻开书本通用模板门控（兼容主线「出发吧麦芬」/每日/每周/成就任意默认页签，规避白字蓝底 OCR 超时）
            waitForImage("muffin/panel_book_open.png", timeoutMs = 5_000, threshold = 0.88, intervalMs = 500, roi = bookOpenRoi)
            ifExists("muffin/panel_book_open.png", threshold = 0.88, roi = bookOpenRoi) {
                claimHandbookTab(
                    tabLabel = "每日",
                    tabX = handbookDailyTabBtn.first,
                    tabY = handbookDailyTabBtn.second,
                    tabDotRoi = handbookDailyDotRoi
                )
                if (cfg.doHandbookWeekly) {
                    log("冒险手册：检查每周任务页签")
                    claimHandbookTab(
                        tabLabel = "每周",
                        tabX = handbookWeeklyTabBtn.first,
                        tabY = handbookWeeklyTabBtn.second,
                        tabDotRoi = handbookWeeklyDotRoi
                    )
                }
            }
            loop(3) {
                ifExists("muffin/popup_victory.png") { tap(360, 1100); sleep(800) }
                ifExists("muffin/popup_offline.png") { tap(360, 1100); sleep(800) }
                ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1100); sleep(800) }
                ifExists("muffin/panel_book_open.png", threshold = 0.88, roi = bookOpenRoi) {
                    tap(85, 1202); sleep(1000)
                }
            }
            convergeToTown("冒险手册-回城", rounds = 2)
            log("【冒险手册】领取完成")
        }
    }

    /** 麦芬活跃领取机制：点任意 1 个「领取」收齐已完成任务；宝箱本身无红点，按底栏页签红点驱动逐箱尝试，点中任一达标箱即一次领完并消红点。 */
    private fun ScriptBuilder.claimHandbookTab(
        tabLabel: String,
        tabX: Int,
        tabY: Int,
        tabDotRoi: RelativeRect
    ) {
        ifExists("muffin/panel_field_victory.png", threshold = 0.85) { tap(360, 1020); sleep(800) }
        ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1100); sleep(800) }
        tap(tabX, tabY); sleep(1200)
        waitForText("任务", timeoutMs = 4_000, intervalMs = 500, roi = handbookTitleRoi, required = false)
        loop(2) {
            ifExists("muffin/panel_field_victory.png", threshold = 0.85) { tap(360, 1020); sleep(800) }
            ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1100); sleep(800) }
            ifExists("muffin/btn_claim.png", threshold = 0.85, roi = handbookClaimBtnRoi) {
                findImage("muffin/btn_claim.png", threshold = 0.85, roi = handbookClaimBtnRoi).click()
                log("冒险手册：领取${tabLabel}奖励")
                sleep(1200)
                ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 1100); sleep(800) }
            }
        }
        for ((cx, cy) in handbookMilestoneCenters) {
            ifColorExists(QUEST_DOT_RED, tolerance = 25, roi = tabDotRoi) {
                tap(cx, cy)
                log("冒险手册：底栏${tabLabel}仍有红点 → 点击积分宝箱 ($cx,$cy)")
                waitForImage("muffin/panel_reward.png", timeoutMs = 1_800, threshold = 0.85, intervalMs = 400)
                ifExists("muffin/panel_reward.png", threshold = 0.85) {
                    tap(360, 1100); sleep(800)
                }
            }
        }
    }
}
