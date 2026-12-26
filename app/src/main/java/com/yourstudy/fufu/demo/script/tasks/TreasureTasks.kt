package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown

/**
 * 宝藏湖（B6）：营地 → 宝藏湖（龙守的宝藏湖）→ 收物进度领取 → 充磁收集漂浮奖励。
 * 真机走查：左列宝藏湖图标像素扫描中心 (69,974)；收物进度气泡点击弹奖励、点空白领取；
 * 磁力宝不足时充磁按钮点击无效果（无害），有余额时大容量优先。返回按钮像素中心 (88,1216)。
 *
 * 页面硬门控（2026-12-11 整线回归事故修复）：此前 waitForImage 超时只记 WARN、后续盲点
 * 照常执行，页面落错（活动「礼包」页）时充磁模板在礼包购买钮上误命中 0.88 并点击，
 * 打开 ¥25 TapTap 付款页（好在支付页加载失败未扣款）。现全段动作（气泡/领奖/充磁/返回）
 * 一律包在 panel_treasure_lake 模板门控内，没进页只记日志跳段，绝不在错页面点任何按钮。
 * 导航点（营地页签/宝藏湖图标）同样先验页：冒险页签在场才点营地页签，icon_camp_treasure
 * 在场才点图标（2026-12-11 营地真机帧裁切，正样本 ≥0.988、负样本 ≤0.35）。
 */
object TreasureTasks {

    // 冒险页签 ROI（与战斗/资源段同区量测：野外主城 0.64–0.76、营地 0.45、宠物页 0.41）
    private val tabAdventureRoi = RelativeRect(0.35f, 0.90f, 0.30f, 0.10f)
    // 充磁按钮与回收物进度红点（#F56042，tol=25 紧容差避开文字误判）：
    // 90 磁力宝时两钮均有红点（step=8 均 2 命中）；40 磁力宝时仅小充磁有红点（大充磁 0 命中，防止灰度误点红字禁用钮）。
    private const val LAKE_DOT_RED = 0xFFF56042.toInt()
    private val chargeBigDotRoi = RelativeRect.fromBase720(537, 1066, 24, 24)
    private val chargeSmallDotRoi = RelativeRect.fromBase720(336, 1066, 24, 24)
    private val lakeProgressDotRoi = RelativeRect.fromBase720(104, 280, 24, 24)
    private val chargeBtnAreaRoi = RelativeRect.fromBase720(150, 1060, 420, 80)

    fun ScriptBuilder.runTreasureLake(cfg: MuffinConfig) {
        if (!cfg.doTreasureLake) {
            log("【宝藏湖】已关闭，跳过")
            return
        }
        log("【宝藏湖】开始")
        loop(2) {
            // 上一段（星辰同行）返回没落回主城时停在活动列表页：先验活动卡点返回回营地页（同资源段收敛）
            ifExists("muffin/act_card_month_signin.png", threshold = 0.85) {
                tap(84, 1206); sleep(1000)
            }
            // 导航点先验页再点：冒险页签 ROI ≥0.60 才点营地页签（野外主城 0.64–0.76；营地页 0.45 不触发，
            // 本就在营地；旧 tab_bar_main 全宽模板在主城聊天条展开时仅 0.52 永不命中，2026-12-11 实证）；
            // 营地「宝藏湖」图标在场才点 (69,974)——错页时该坐标可能落在礼包卡上。
            // 图标模板交叉评分：营地正样本 0.988–1.000，礼包页/主城/大厅负样本 ≤0.35，门槛 0.85。
            ifExists("muffin/tab_adventure.png", threshold = 0.72, roi = tabAdventureRoi) {
                tap(145, 1210); sleep(1500)              // 营地页签
            }
            ifExists("muffin/icon_camp_treasure.png", threshold = 0.85) {
                tap(69, 974); sleep(2000)                // 宝藏湖图标（像素扫描中心）
            }
            waitForImage("muffin/panel_treasure_lake.png", timeoutMs = 8000, threshold = 0.85, intervalMs = 800)
        }
        // 两轮点按都没进页再补一轮按压（无障碍点按整段被吞时按压可靠；落点 (69,974) 已对齐图标中心：
        // 2026-12-11 新号完整跑实证营地门控命中、两轮点按未进页）
        ifExists("muffin/icon_camp_treasure.png", threshold = 0.85) {
            swipe(69, 974, 69, 974, 200)
            sleep(2000)
            waitForImage("muffin/panel_treasure_lake.png", timeoutMs = 8000, threshold = 0.85, intervalMs = 800)
        }
        ifExists("muffin/panel_treasure_lake.png", threshold = 0.85) {
            // 先查收物进度气泡红点（满 100 时领奖）
            ifColorExists(LAKE_DOT_RED, tolerance = 25, roi = lakeProgressDotRoi) {
                tap(85, 360); sleep(1200)
                waitForImage("muffin/panel_reward.png", timeoutMs = 4_000, threshold = 0.85, intervalMs = 500)
                tap(360, 300); sleep(1000)
            }
            // 大容量优先，红点色相门控防止灰度误点余额不足红字按钮；充磁紧裁模板中心对齐 (459,1100) / (258,1100)。
            // 动画约 6–8s 后才弹出获得奖励层，需 waitForImage 等齐再点空白关闭。
            loop(3) {
                ifColorExists(LAKE_DOT_RED, tolerance = 25, roi = chargeBigDotRoi) {
                    ifExists("muffin/btn_charge_big.png", threshold = 0.85, roi = chargeBtnAreaRoi) {
                        findImage("muffin/btn_charge_big.png", threshold = 0.85, roi = chargeBtnAreaRoi).click()
                        log("宝藏湖：大容量充磁")
                        waitForImage("muffin/panel_reward.png", timeoutMs = 12_000, threshold = 0.85, intervalMs = 600)
                        ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 300); sleep(1000) }
                        tap(360, 300); sleep(800)
                    }
                }
                ifColorExists(LAKE_DOT_RED, tolerance = 25, roi = chargeSmallDotRoi) {
                    ifExists("muffin/btn_charge_small.png", threshold = 0.85, roi = chargeBtnAreaRoi) {
                        findImage("muffin/btn_charge_small.png", threshold = 0.85, roi = chargeBtnAreaRoi).click()
                        log("宝藏湖：充磁")
                        waitForImage("muffin/panel_reward.png", timeoutMs = 12_000, threshold = 0.85, intervalMs = 600)
                        ifExists("muffin/panel_reward.png", threshold = 0.85) { tap(360, 300); sleep(1000) }
                        tap(360, 300); sleep(800)
                    }
                }
            }
            // 充磁后可能刚满 100 进度（实测 71/100 → 114/100），再检红点领取
            ifColorExists(LAKE_DOT_RED, tolerance = 25, roi = lakeProgressDotRoi) {
                tap(85, 360); sleep(1200)
                waitForImage("muffin/panel_reward.png", timeoutMs = 4_000, threshold = 0.85, intervalMs = 500)
                log("宝藏湖：领取回收物进度奖励")
                tap(360, 300); sleep(1000)
            }
            tap(88, 1216); sleep(1000)               // 宝藏湖页返回（像素量测中心）
            tap(360, 1210); sleep(1000)              // 冒险页签回野外场景
            log("【宝藏湖】完成")
        }
        convergeToTown("宝藏湖-回城", rounds = 2)
        log("【宝藏湖】结束（未进页时门控跳过，无动作执行）")
    }
}
