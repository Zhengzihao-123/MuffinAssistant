package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.LaunchTasks.dismissTownPopups

/**
 * 模块边界导航与主城收敛公共辅助（统一「主城进 → 主城出」契约）。
 * 所有独立日常模块通过 [withTownEntry] 先清弹窗、从已知副页安全回主城并验证 `tab_adventure` 在场，
 * 未验到主城锚点则跳过该模块，避免在错页面盲点坐标。
 */
object TaskNav {

    val tabAdventureRoi = RelativeRect(0.35f, 0.90f, 0.30f, 0.10f)
    val catStreetTabRoi = RelativeRect(0.40f, 0.88f, 0.58f, 0.12f)
    val lobbyMatchRoi = RelativeRect(0.30f, 0.72f, 0.40f, 0.12f)
    val bannerTopRoi = RelativeRect(0f, 0.05f, 1f, 0.25f)
    val confirmWideRoi = RelativeRect(0.25f, 0.52f, 0.55f, 0.12f)

    /** 宝箱退出确认保护：宝箱钮与确定钮同在场时点窗外取消，绝不点确定放弃宝箱。 */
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
     * 安全收敛回主城：依次处理挂机锁屏、结算/离线/活动/奖励弹窗、宝箱退出保护，
     * 并按当前页面锚点点击返回或冒险页签；已在主城时所有子页锚点不命中，几乎零开销通过。
     */
    fun ScriptBuilder.convergeToTown(caller: String, rounds: Int = 3) {
        loop(rounds) {
            cancelChestExitConfirmIfPresent()
            with(LaunchTasks) { dismissTownPopups(actionSleepMs = 800, logActivity = false) }
            ifExists("muffin/panel_field_victory.png", threshold = 0.85) {
                tap(360, 1020); sleep(900)
            }
            ifExists("muffin/panel_reward.png", threshold = 0.85) {
                tap(360, 1100); sleep(900)
            }
            ifExists("muffin/popup_fast_buy.png", threshold = 0.85) {
                tap(360, 200); sleep(900)
            }
            ifExists("muffin/btn_fast_buy.png", threshold = 0.85) {
                tap(88, 1205); sleep(1000)
            }
            ifExists("muffin/panel_month_signin.png", threshold = 0.85) {
                tap(690, 600); sleep(900)
            }
            // 冒险手册（主线/每日/每周/成就）与旅团任务共用翻开书本外观，任意页签停滞均点返回 (85,1202) 退出
            ifExists("muffin/panel_book_open.png", threshold = 0.88, roi = RelativeRect.fromBase720(600, 50, 120, 140)) {
                tap(85, 1202); sleep(1000)
            }
            ifExists("muffin/panel_guild_tree.png", threshold = 0.85) {
                tap(159, 1200); sleep(1000)
            }
            ifExists("muffin/panel_wish_picker.png", threshold = 0.85) {
                tap(89, 1200); sleep(900)
            }
            ifExists("muffin/btn_investigation_start.png", threshold = 0.85) {
                tap(89, 1200); sleep(900)
            }
            ifExists("muffin/panel_hamster_ball.png", threshold = 0.85) {
                tap(89, 1200); sleep(1000)
            }
            ifExists("muffin/panel_guild_hall.png", threshold = 0.85) {
                tap(89, 1200); sleep(1200)
            }
            ifExists("muffin/tab_cat_oven.png", threshold = 0.85, roi = catStreetTabRoi) {
                tap(88, 1205); sleep(1000)
            }
            ifExists("muffin/tab_cat_oven_selected.png", threshold = 0.85, roi = catStreetTabRoi) {
                tap(88, 1205); sleep(1000)
            }
            ifExists("muffin/panel_treasure_lake.png", threshold = 0.85) {
                tap(88, 1216); sleep(900)
            }
            ifExists("muffin/panel_paper_plane.png", threshold = 0.85) {
                tap(105, 1209); sleep(900)
            }
            ifExists("muffin/act_card_month_signin.png", threshold = 0.85) {
                tap(84, 1206); sleep(1000)
            }
            // 旅行活动全页签（活动/礼包/月月卡/星辰同行/充值）共用底栏右侧「充值」图标，滞留任一页签均点返回 (84,1206) 退出
            ifExists("muffin/panel_activity_hub.png", threshold = 0.85, roi = RelativeRect.fromBase720(560, 1150, 160, 130)) {
                tap(84, 1206); sleep(1000)
            }
            ifExists("muffin/icon_camp_treasure.png", threshold = 0.85) {
                tap(360, 1210); sleep(1000)
            }
            ifExists("muffin/icon_camp_activity.png", threshold = 0.85) {
                tap(360, 1210); sleep(1000)
            }
            ifExists("muffin/page_pet.png", threshold = 0.85) {
                tap(360, 1205); sleep(1000)
            }
            ifExists("muffin/page_skill_tree.png", threshold = 0.85) {
                tap(360, 1205); sleep(1000)
            }
            ifExists("muffin/panel_equip_melt.png", threshold = 0.85) {
                tap(360, 150); sleep(900)
            }
            ifExists("muffin/btn_ronglian.png", threshold = 0.8) {
                tap(360, 1205); sleep(1000)
            }
            ifExists("muffin/elong_banner.png", threshold = 0.85) {
                tap(88, 1205); sleep(1000)
            }
            ifExists("muffin/mijing_banner.png", threshold = 0.85, roi = bannerTopRoi) {
                tap(88, 1205); sleep(1000)
            }
            ifExists("muffin/btn_pipei_lobby.png", threshold = 0.8, roi = lobbyMatchRoi) {
                tap(88, 1205); sleep(1000)
            }
            ifExists("muffin/btn_kaishi_lobby.png", threshold = 0.8, roi = lobbyMatchRoi) {
                tap(88, 1205); sleep(1000)
            }
        }
    }

    /**
     * 模块入口门控：先收敛至主城并等待 `tab_adventure` 在场，确认在主城才执行 [block]；
     * 未收敛到主城时自然跳过，防止在错页面盲点。
     */
    fun ScriptBuilder.withTownEntry(caller: String, block: ScriptBuilder.() -> Unit) {
        convergeToTown(caller, rounds = 3)
        waitForImage("muffin/tab_adventure.png", timeoutMs = 4_000, threshold = 0.72, intervalMs = 600, roi = tabAdventureRoi)
        dismissTownPopups(actionSleepMs = 600, logActivity = false)
        ifExists("muffin/tab_adventure.png", threshold = 0.72, roi = tabAdventureRoi) {
            block()
        }
    }
}
