package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.LaunchTasks.dismissTownPopups
import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown

/**
 * 战斗日常任务：恶龙大通缉 & 秘境之间（Seg3 & Seg4）。
 * 保留 B1/B3 已验证的 countLoop 计次、ROI、超时截图留证（不盲退队）与体力购买预算。
 *
 * 秘境真机走查（2026-12-10）定案：
 * - 创建队伍弹窗「一键添加佣兵」开着会在进大厅瞬间被镜像秒填满，挡住邀请流程，
 *   故秘境创建时确保其关闭（ON 态模板门控），「匹配允许加入镜像」开启兜底。
 * - 大厅点空槽 + 开邀请弹窗：可邀请点两页（按邀请钮行距 119 盲点）→ 旅团镜像添加
 *   → 佣兵添加；按钮须 200ms 按压式 swipe（短 tap 不响应，真机验证）。
 * - 大厅按钮随满员变：未满「开始匹配」(btn_pipei_lobby)、满员「开始」(btn_kaishi_lobby)，
 *   满员后久不开始会被踢出队伍，故邀请后立即点开始。
 */
object BattleTasks {

    private val lobbyMatchRoi = RelativeRect(0.30f, 0.72f, 0.40f, 0.12f)
    private val matchTimeoutRoi = RelativeRect(0.15f, 0.42f, 0.70f, 0.16f)
    private val confirmButtonRoi = RelativeRect(0.25f, 0.50f, 0.50f, 0.15f)
    // 创建队伍弹窗两开关行 ROI（像素 x480..640，佣兵行 y795..850 / 镜像行 y850..905，真机量测）
    private val mercToggleRoi = RelativeRect(0.667f, 0.621f, 0.222f, 0.043f)
    private val mirrorToggleRoi = RelativeRect(0.667f, 0.664f, 0.222f, 0.043f)
    // 邀请弹窗按钮列 ROI（x432..648，y384..998）
    private val inviteListRoi = RelativeRect(0.60f, 0.30f, 0.30f, 0.48f)
    private val bannerTopRoi = RelativeRect(0f, 0.05f, 1f, 0.25f)
    // 试炼图标 ROI（2026-12-11 新号双帧量测：图标中心恒 (670,496)，紧裁 44px 模板在 ROI 内
    // 正样本 0.94–1.00、大厅/营地负样本 ≤0.17；在队伍时图标消失（在队伍态仅 0.29），天然不误触）
    private val trialIconRoiA = RelativeRect(0.88f, 0.355f, 0.12f, 0.066f)
    // 冒险页签 ROI（主城确认辅门控：野外主城 0.64–0.76、大厅 0.43、营地 0.45、宠物/技能树页 0.41–0.42）
    private val tabAdventureRoi = RelativeRect(0.35f, 0.90f, 0.30f, 0.10f)
    // 确认窗「确定」钮 ROI（x180..576，y666..819）：同时覆盖托管停止确认（中心 (483,744)）
    // 与体力不足确认（中心 (360,745)）两种确认窗（真机量测）
    private val confirmWideRoi = RelativeRect(0.25f, 0.52f, 0.55f, 0.12f)
    // 亮蓝激活大厅按钮色相（2026-12-22 实测：亮蓝激活 4517–5678 px；灰禁用「开始」0 px；橙色「匹配中」0 px）
    private const val LOBBY_ACTIVE_BLUE = 0xFF6C92C2.toInt()
    private val lobbyBtnColorRoi = RelativeRect.fromBase720(250, 955, 220, 70)
    // 空槽「+」检测 ROI：秘境 4 人厅仅一排 3 空位，恶龙 6 人厅覆盖上下两排空位（score 0.987–1.000 vs 负样本 ≤0.254）
    private val dungeonAllSlotsRoi = RelativeRect.fromBase720(130, 660, 465, 180)
    private val dragonAllSlotsRoi = RelativeRect.fromBase720(130, 360, 465, 520)

    /** 段3：恶龙（支持开启开关；开启恶龙匹配时先额外匹配 1 场并退队，再按恶龙场次走邀请+佣兵流程） */
    fun ScriptBuilder.runDragonDaily(cfg: MuffinConfig) {
        if (!cfg.doElong) return
        if (!cfg.doElongMatch && cfg.elongCount <= 0) return

        log("【恶龙日常】开始（匹配=${cfg.doElongMatch}，正常场次=${cfg.elongCount}，单场上限 8 分钟）")
        if (cfg.enableDetailedLog) {
            log("恶龙参数：threshold=0.75，胜利标题 ROI=(0.20,0.03,0.60,0.14)")
        }
        launchApp("com.xd.cfbmf")
        sleep(1500)
        loop(4) {
            dismissTownPopups(actionSleepMs = 800, logActivity = false)
            sleep(500)
        }
        if (cfg.doElongMatch) {
            runDragonSession(
                rounds = 1,
                stageLabel = "恶龙匹配",
                inviteFlow = false
            )
        }
        if (cfg.elongCount > 0) {
            runDragonSession(
                rounds = cfg.elongCount,
                stageLabel = "恶龙",
                inviteFlow = true
            )
        }
        convergeToTown("恶龙段收尾", rounds = 3)
    }

    private fun ScriptBuilder.runDragonSession(
        rounds: Int,
        stageLabel: String,
        inviteFlow: Boolean
    ) {
        if (rounds <= 0) return
        dismissFieldVictoryPopup()
        // 进恶龙详情：与秘境段同款收敛入口；注：elong_banner 命中选择页卡片中心 (345,617)，不做顶部 ROI 限制
        waitForImage("muffin/elong_banner.png", timeoutMs = 3_000, threshold = 0.85, intervalMs = 800)
        ifExists("muffin/elong_banner.png", threshold = 0.85) {
            findImage("muffin/elong_banner.png", threshold = 0.85).click()
            log("$stageLabel：进入恶龙大通缉")
            sleep(2000)
        }
        ifExists("muffin/btn_chuangjian.png", threshold = 0.85) {
            log("$stageLabel：已在详情页")
        }
        enterViaTrialIcon("muffin/elong_banner.png", null, stageLabel)
        waitForImage("muffin/btn_chuangjian.png", timeoutMs = 10_000, intervalMs = 1000)
        // 入口失败跳段门控（attempt8 修复）：详情创建钮不在场 = 没进图，整段跳过由后续段落继续，
        // 绝不在错页面盲进 countLoop 空等 480 秒
        ifExists("muffin/btn_chuangjian.png", threshold = 0.85) {
        dismissFieldVictoryPopup()

        // 创建队伍钮短点按不响应（2026-12-11 实测：点按与 200ms 按压三轮全落空、350ms 长按必开弹窗）：
        // 长按优先、点按兜底交替三轮，任一轮弹窗出现即由后续 popup 门控接管开关与确认
        pressAtLong(205, 1095)
        sleep(1200)
        dismissConfirmPopup()
        waitForImage("muffin/popup_rudui.png", timeoutMs = 4_000, intervalMs = 800)
        findImage("muffin/btn_chuangjian.png").click()
        sleep(1200)
        dismissConfirmPopup()
        waitForImage("muffin/popup_rudui.png", timeoutMs = 4_000, intervalMs = 800)
        pressAtLong(205, 1095)
        sleep(1200)
        dismissConfirmPopup()
        waitForImage("muffin/popup_rudui.png", timeoutMs = 6_000, intervalMs = 800)
        ifExists("muffin/popup_rudui.png") {
            dismissFieldVictoryPopup()
            // 邀请+佣兵流程下确保关闭一键自动佣兵（先邀请玩家/旅团镜像，再加佣兵）；匹配轮同样关闭避免抢位
            ifExists("muffin/toggle_youbing_on.png", threshold = 0.75, roi = mercToggleRoi) {
                tap(555, 825)
                log("$stageLabel 创建：关闭一键添加佣兵")
                sleep(600)
            }
            ifExists("muffin/toggle_mirror_off.png", threshold = 0.85, roi = mirrorToggleRoi) {
                findImage("muffin/toggle_mirror_off.png", threshold = 0.85, roi = mirrorToggleRoi).click()
                log("$stageLabel 创建：开启匹配允许加入镜像")
                sleep(1000)
            }
            tap(360, 930)
            log("$stageLabel：创建队伍确认")
            sleep(1500)
            dismissConfirmPopup()
            loop(3) {
                ifExists("muffin/popup_rudui.png") {
                    dismissFieldVictoryPopup()
                    tap(360, 930)
                    log("$stageLabel：创建队伍确认（重试）")
                    sleep(1500)
                    dismissConfirmPopup()
                }
            }
        }
        // 大厅门控前先关邀请弹窗残留（盖住开始钮时门控落空整场跳过，2026-12-11 第五轮实证）
        ifExists("muffin/panel_invite.png", threshold = 0.9) {
            tap(360, 100)
            sleep(900)
        }
        // 统一以「离开队伍」锚点确认已进大厅并进入单一 countLoop：
        // 每轮 beforeRound 均由 ensureFullPartyThenStart 先判空槽、再邀请（恶龙匹配轮 inviteFlow=false 除外）、
        // 满员且按钮亮蓝才点「开始」，避免 R1/R2/R3 在有空位时直接开匹。
        waitForImage("muffin/btn_likai_duiwu.png", timeoutMs = 8_000, threshold = 0.8, intervalMs = 800)
        ifExists("muffin/btn_likai_duiwu.png", threshold = 0.8) {
            countLoop(
                targetCount = rounds,
                successTemplate = "muffin/victory_elong_title.png",
                successThreshold = 0.75,
                successRoi = RelativeRect(0.20f, 0.03f, 0.60f, 0.14f),
                perRoundTimeoutMs = 480_000L,
                pollIntervalMs = 2500L,
                postRoundCooldownMs = 6_000L,
                beforeRound = {
                    ensureFullPartyThenStart(
                        stageLabel = stageLabel,
                        inviteFlow = inviteFlow,
                        slotsRoi = dragonAllSlotsRoi
                    )
                },
                onPoll = {
                    pollMatchTimeoutAndConfirm(
                        timeoutLog = "$stageLabel 匹配超时 → 点击确定重匹",
                        inviteFlow = inviteFlow,
                        slotsRoi = dragonAllSlotsRoi
                    )
                },
                onRoundSuccess = {
                    log("$stageLabel 结算：等待领奖弹窗并领取")
                    sleep(10_500)
                    loop(4) {
                        ifExists("muffin/panel_reward.png", threshold = 0.85) {
                            tap(360, 1100)
                            log("$stageLabel 结算：领取奖励")
                            sleep(1500)
                        }
                        sleep(600)
                    }
                }
            )
        }
        // 每阶段正常完成后退队，保证匹配段与邀请+佣兵段之间/以及秘境段前干净离队
        leaveTeamAfterLoop(
            bannerTemplate = "muffin/elong_banner.png",
            detailButtonTemplate = "muffin/btn_chuangjian.png",
            stageLabel = stageLabel,
            bannerX = 360,
            bannerY = 617
        )
        }
    }

    /** 段4：秘境×N（受开启秘境/体力购买开关控制，按 victory_dungeon_title 结算计次 + 可配置买体力 0..3） */
    fun ScriptBuilder.runDungeonDaily(cfg: MuffinConfig) {
        if (!cfg.doMijing || cfg.mijingCount <= 0) return

        log("【秘境日常】开始（目标 ${cfg.mijingCount} 场，买体力=${if (cfg.doMijingStaminaBuy) "${cfg.mijingStaminaBuyCount}次" else "关闭"}）")
        if (cfg.enableDetailedLog) {
            log("秘境参数：threshold=0.75，胜利标题 ROI=(0.12,0.03,0.76,0.16)")
        }
        launchApp("com.xd.cfbmf")
        sleep(1500)
        dismissFieldVictoryPopup()
        // 上次结算未开完的宝箱窗会盖在任意页面上（主城/详情实测），挡住入口与创建：先清箱再进组队
        handleDeferredChest(cfg)
        // 进秘境详情：三态（主城/选择页/已在详情）收敛，不依赖单帧页面识别
        // （run7 实测：设置页刚返回的过渡帧 PageDetector 误判 UNKNOWN，试炼点击被跳过整段脱轨）。
        waitForImage("muffin/mijing_banner.png", timeoutMs = 3_000, threshold = 0.85, intervalMs = 800)
        ifExists("muffin/mijing_banner.png", threshold = 0.85, roi = bannerTopRoi) {
            findImage("muffin/mijing_banner.png", threshold = 0.85, roi = bannerTopRoi).click()
            log("秘境：进入秘境之间")
            sleep(2000)
        }
        ifExists("muffin/btn_chuangjian_mijing.png", threshold = 0.85) {
            log("秘境：已在详情页")
        }
        // 试炼图标在右侧栏的位置随界面状态漂移 ±40px，盲点不可靠（run12/14/16 实测）：
        // 改图标模板命中点击（同帧捕获同帧点）；无障碍点击偶发被吞（run17 实测命中后仍未进页），
        // 循环重试至横幅出现（已进选择页后多余点击落在横幅间隙/详情背景，无害）
        enterViaTrialIcon("muffin/mijing_banner.png", bannerTopRoi, "秘境")
        waitForImage("muffin/btn_chuangjian_mijing.png", timeoutMs = 10_000, intervalMs = 1000)
        // 入口失败跳段门控（attempt8 修复）：详情创建钮不在场 = 没进图（多半还停在别家选关页），
        // 整段跳过由段5 回主城与后续段落继续，绝不在错页面盲进 countLoop 空等 480 秒
        ifExists("muffin/btn_chuangjian_mijing.png", threshold = 0.85) {
        dismissFieldVictoryPopup()
        // 进详情时延迟宝箱窗可能重新弹出盖住创建钮：创建前再清一次箱
        handleDeferredChest(cfg)
        // 创建队伍点击在无障碍下偶发被吞（run9/run10 实测各 3 连败，adb 手点必中）：
        // 创建钮短点按不响应（2026-12-11 新号实测同恶龙钮：点按与 200ms 按压三轮全落空、350ms 长按必开）：
        // 长按优先、点按兜底交替重试，任一次开出弹窗即由后续门控接管（弹窗已开时多余点击落在弹窗内无害）
        pressAtLong(200, 906)
        sleep(1200)
        dismissConfirmPopup()
        waitForImage("muffin/popup_rudui.png", timeoutMs = 4_000, intervalMs = 800)
        findImage("muffin/btn_chuangjian_mijing.png").click()
        sleep(1200)
        dismissConfirmPopup()
        waitForImage("muffin/popup_rudui.png", timeoutMs = 4_000, intervalMs = 800)
        pressAtLong(200, 906)
        sleep(1200)
        dismissConfirmPopup()
        waitForImage("muffin/popup_rudui.png", timeoutMs = 6_000, intervalMs = 800)
        ifExists("muffin/popup_rudui.png") {
            dismissFieldVictoryPopup()
            // 一键添加佣兵开着会秒填满队伍挡邀请：存住为开时才点关（关态模板反向门控防盲点翻转）
            ifExists("muffin/toggle_youbing_on.png", threshold = 0.75, roi = mercToggleRoi) {
                tap(555, 825)
                log("秘境创建：一键添加佣兵已开，关闭改走大厅邀请")
                sleep(600)
            }
            // 匹配允许加入镜像开启兜底（邀请+佣兵仍不满员时开始匹配靠镜像进本，与恶龙一致）
            ifExists("muffin/toggle_mirror_off.png", threshold = 0.85, roi = mirrorToggleRoi) {
                findImage("muffin/toggle_mirror_off.png", threshold = 0.85, roi = mirrorToggleRoi).click()
                log("秘境创建：开启匹配允许加入镜像")
                sleep(1000)
            }
            tap(360, 930)
            log("创建队伍确认")
            sleep(1500)
            dismissConfirmPopup()
            // 首点可能被野外胜利窗吞掉：弹窗仍在就重试（每轮先关胜利窗再点、再过托管确认）
            loop(3) {
                ifExists("muffin/popup_rudui.png") {
                    dismissFieldVictoryPopup()
                    tap(360, 930)
                    log("创建队伍确认（重试）")
                    sleep(1500)
                    dismissConfirmPopup()
                }
            }
        }
        ifExists("muffin/panel_invite.png", threshold = 0.9) {
            tap(360, 100)
            sleep(900)
        }
        // 统一以「离开队伍」锚点确认已进大厅并进入单一 countLoop：
        // 每轮 beforeRound 均先判空槽、有空槽先执行邀请流程，满员且按钮亮蓝才点「开始」。
        waitForImage("muffin/btn_likai_duiwu.png", timeoutMs = 8_000, threshold = 0.8, intervalMs = 800)
        ifExists("muffin/btn_likai_duiwu.png", threshold = 0.8) {
            countLoop(
                targetCount = cfg.mijingCount,
                successTemplate = "muffin/victory_dungeon_title.png",
                successThreshold = 0.75,
                // ROI 必须宽于标题模板（旧 0.60 宽 432 < 模板 462 恒不命中，run13 实测）；备选宝箱钮阈值 0.75：
                // 体力不足灰钮「体力不足」~0.79 也算结算凭据（开箱点击门控另用 0.85 分开）
                successRoi = RelativeRect(0.12f, 0.03f, 0.76f, 0.16f),
                successAltTemplate = "muffin/btn_kaiqi_chest.png",
                successAltThreshold = 0.75,
                perRoundTimeoutMs = 480_000L,
                pollIntervalMs = 2000L,
                // 人满久置会被踢出队伍，场间停顿收紧到 6s
                postRoundCooldownMs = 6_000L,
                beforeRound = {
                    ensureFullPartyThenStart(
                        stageLabel = "秘境",
                        inviteFlow = true,
                        slotsRoi = dungeonAllSlotsRoi
                    )
                },
                onPoll = {
                    pollMatchTimeoutAndConfirm(
                        timeoutLog = "秘境匹配超时 → 确定重匹",
                        inviteFlow = true,
                        slotsRoi = dungeonAllSlotsRoi
                    )
                },
                onRoundSuccess = {
                    // 副本结束立即开箱（settleChestsOpen），体力不足则买体力再开（buyStaminaForChests，可买多箱）
                    log("秘境结算：开宝箱（副本结束立即开）")
                    settleChestsOpen()
                    buyStaminaForChests(cfg)
                    settleChestsOpen()
                }
            )
        }
        // 段末收尾：大厅延迟宝箱窗可能还停着（最后一箱灰/双开完未关窗），先清箱关窗再退队，
        // 否则窗外点击触发退出确认、后续段落全在确认框后盲点（2026-12-11 实测脱轨）
        handleDeferredChest(cfg)
        // 段末：仅在计数循环正常完成后退队
        leaveTeamAfterLoop(
            bannerTemplate = "muffin/mijing_banner.png",
            detailButtonTemplate = "muffin/btn_chuangjian_mijing.png",
            stageLabel = "秘境段",
            bannerX = 360,
            bannerY = 205
        )
        }
    }

    /**
     * 主城 → 副本选择页 → 详情页收敛入口（恶龙/秘境共用）：
     * 每轮先以紧裁模板点按试炼图标并以横幅验态；无障碍点按可能整段被吞（2026-12-11 第6次完整跑
     * 实测图标命中 4 连点全部无进页，adb 同坐标点按必进），故图标模板仍在场（=仍在主城）时
     * 再以 200ms 按压其中心 (670,496)（2026-12-11 新号双帧量测；在队伍时图标消失，不触发）兜底；
     * 已进选择页后图标模板消失，按压不会触发、不会误点其它卡片。
     */
    private fun ScriptBuilder.enterViaTrialIcon(bannerTemplate: String, bannerRoi: RelativeRect?, stageLabel: String) {
        // 模块边界收敛（2026-12-11 attempt8 脱轨修复）：上一段离队后停在别家选关页时，
        // 本段图标不在场、横幅也对不上，会连环落空。故先验态：任一选关页横幅在场就点返回回主城，
        // 再走下方主城图标入口。已在详情页时两横幅都不在场，自然跳过不误点。
        loop(3) {
            unlockIfLocked()
            dismissFieldVictoryPopup()
            ifExists("muffin/elong_banner.png", threshold = 0.85) {
                tap(88, 1205)
                log("$stageLabel：当前在恶龙选关页 → 返回主城")
                sleep(1500)
            }
            ifExists("muffin/mijing_banner.png", threshold = 0.85, roi = bannerTopRoi) {
                tap(88, 1205)
                log("$stageLabel：当前在秘境选关页 → 返回主城")
                sleep(1500)
            }
            // 离队后也可能落在队伍大厅页（开始匹配/开始钮在场、无横幅无图标），同样点返回回主城
            ifExists("muffin/btn_pipei_lobby.png", threshold = 0.8, roi = lobbyMatchRoi) {
                tap(88, 1205)
                log("$stageLabel：当前在大厅页 → 返回主城")
                sleep(1500)
            }
            ifExists("muffin/btn_kaishi_lobby.png", threshold = 0.8, roi = lobbyMatchRoi) {
                tap(88, 1205)
                log("$stageLabel：当前在大厅页 → 返回主城")
                sleep(1500)
            }
        }
        loop(6) {
            unlockIfLocked()
            dismissFieldVictoryPopup()
            // 邀请弹窗残留先关（点窗外关闭）：防遮挡兜底按压落在大厅空位时弹出邀请窗后无限遮挡
            ifExists("muffin/panel_invite.png", threshold = 0.9) {
                tap(360, 100)
                log("$stageLabel：邀请弹窗残留 → 点窗外关闭")
                sleep(1000)
            }
            ifExists("muffin/icon_trial_a.png", threshold = 0.8, roi = trialIconRoiA) {
                findImage("muffin/icon_trial_a.png", threshold = 0.8, roi = trialIconRoiA).click()
                sleep(1200)
                waitForImage(bannerTemplate, timeoutMs = 2_000, threshold = 0.85, intervalMs = 500)
                ifExists(bannerTemplate, threshold = 0.85, roi = bannerRoi) {
                    findImage(bannerTemplate, threshold = 0.85, roi = bannerRoi).click()
                    log("$stageLabel：进入入口页")
                    sleep(2000)
                }
            }
            ifExists("muffin/icon_trial_a.png", threshold = 0.8, roi = trialIconRoiA) {
                pressAt(670, 496)
                log("$stageLabel：试炼图标点按未进页 → 按压兜底")
                sleep(1200)
                waitForImage(bannerTemplate, timeoutMs = 3_000, threshold = 0.85, intervalMs = 500)
                ifExists(bannerTemplate, threshold = 0.85, roi = bannerRoi) {
                    findImage(bannerTemplate, threshold = 0.85, roi = bannerRoi).click()
                    log("$stageLabel：进入入口页（按压后）")
                    sleep(2000)
                }
            }
            // 图标被野外战斗特效盖住时补按压（2026-12-11 新号完整跑实证：邀请场+秘境入口同在遮挡窗内
            // 连环落空）。门控双正验：冒险页签 ROI ≥0.60（选关页底栏也在场 0.67，单门控不够）且紧裁模板
            // 在图标 ROI ≥0.60（特效遮挡后分数衰减至约 0.6–0.8；大厅 0.12、营地 0.16、在队伍态图标
            // 消失时仅 0.29–0.32，均挡住）。命中后按压图标中心 (670,496) 并横幅验态。
            ifExists("muffin/tab_adventure.png", threshold = 0.72, roi = tabAdventureRoi) {
                ifExists("muffin/icon_trial_a.png", threshold = 0.6, roi = trialIconRoiA) {
                    pressAt(670, 496)
                    log("$stageLabel：试炼图标被遮挡（主城双门控在场）→ 按压兜底")
                    sleep(1200)
                    waitForImage(bannerTemplate, timeoutMs = 3_000, threshold = 0.85, intervalMs = 500)
                    ifExists(bannerTemplate, threshold = 0.85, roi = bannerRoi) {
                        findImage(bannerTemplate, threshold = 0.85, roi = bannerRoi).click()
                        log("$stageLabel：进入入口页（遮挡兜底后）")
                        sleep(2000)
                    }
                }
            }
        }
    }

    /**
     * 按压式点击：用于邀请弹窗列表按钮（短 tap 不响应、200ms 按压可靠，真机验证）
     * 与试炼图标点按兜底（图标仍在场才触发）。标准药丸按钮不要用它：无障碍零长度 swipe 不激活普通 Button（run4/run5 实测四连败），
     * 那类按钮一律用 tap() 的 80ms 点按（run1/run2 进队、手动 adb 均验证过）。
     */
    private fun ScriptBuilder.pressAt(x: Int, y: Int) {
        swipe(x, y, x, y, 200)
    }

    // 长按式点击（350ms）：创建队伍钮短点按与 200ms 按压均不响应（2026-12-11 新号实测：
    // adb 250ms 按压必开弹窗、点按三轮全落空），创建弹窗打开专用
    private fun ScriptBuilder.pressAtLong(x: Int, y: Int) {
        swipe(x, y, x, y, 350)
    }

    /**
     * 通用「确定」确认窗处理（真机证据）：
     * ①进队停托管确认（队伍创建钮后）②体力不足继续挑战确认（体力<20 时点创建队伍/开始匹配先弹它，
     * 点确定后才打开创建弹窗/进匹配）。同模板同钮位区，宽 ROI 一并覆盖；无窗则自然跳过。
     */
    private fun ScriptBuilder.dismissConfirmPopup() {
        ifExists("muffin/btn_queding.png", threshold = 0.8, roi = confirmWideRoi) {
            findImage("muffin/btn_queding.png", threshold = 0.8, roi = confirmWideRoi).click()
            log("确认弹窗 → 点击确定")
            sleep(1500)
        }
    }

    /** 挂机锁屏检查：长等待（入口重试/匹配轮询）中触发会盖住一切模板命中，先右滑解锁 */
    private fun ScriptBuilder.unlockIfLocked() {
        ifExists("muffin/lockscreen_handle.png", threshold = 0.85) {
            swipe(230, 1110, 580, 1110, 600)
            log("挂机锁屏 → 右滑解锁")
            sleep(1500)
        }
    }

    /**
     * 野外自动挑战的「战斗胜利」结算窗会随时压到菜单上（真机证据：盖住创建弹窗吞掉确认点击）。
     * 进组队流程前先关掉它：标题模板门控 + 点空白关闭，各段入口复用。
     */
    private fun ScriptBuilder.dismissFieldVictoryPopup() {
        loop(2) {
            ifExists("muffin/panel_field_victory.png", threshold = 0.85) {
                tap(360, 1020)
                log("野外战斗胜利窗 → 点击空白关闭")
                sleep(1200)
            }
            // 副本「获得奖励」层残留同样会盖住菜单（恶龙段单发领奖被吞后整链脱轨，2026-12-11 实测）
            ifExists("muffin/panel_reward.png", threshold = 0.85) {
                tap(360, 1100)
                log("获得奖励层 → 点击空白领取关闭")
                sleep(1200)
            }
        }
    }

    /**
     * 宝箱退出确认处理：与托管/体力确认同模板同钮位，靠宝箱钮是否在场区分。
     * 在场 = 退出确认：点「确定」会放弃未开宝箱（实测损失整箱奖励），必须点窗外上方取消；
     * 不在场 = 其它确认窗，交给 dismissConfirmPopup。
     */
    private fun ScriptBuilder.cancelExitConfirmIfPresent() {
        ifExists("muffin/btn_kaiqi_chest.png", threshold = 0.75) {
            ifExists("muffin/btn_queding.png", threshold = 0.8, roi = confirmWideRoi) {
                tap(360, 200)
                log("宝箱退出确认 → 点窗外上方取消（保留未开宝箱）")
                sleep(1200)
            }
        }
    }

    /**
     * 开箱循环：开启钮模板点击（即时结算页/大厅延迟窗都命中钮中心）。
     * 门控 0.85：灰钮「体力不足」~0.79 必须分开；双箱开完模板最佳分 ~0.33 自然退出。
     */
    private fun ScriptBuilder.settleChestsOpen() {
        loop(4) {
            cancelExitConfirmIfPresent()
            ifExists("muffin/btn_kaiqi_chest.png", threshold = 0.85) {
                findImage("muffin/btn_kaiqi_chest.png", threshold = 0.85).click()
                log("秘境结算：开启宝箱")
                sleep(2200)
            }
            ifExists("muffin/panel_reward.png", threshold = 0.85) {
                tap(360, 1020)
                log("秘境结算：领取宝箱奖励")
                sleep(1000)
            }
            sleep(600)
        }
    }

    /**
     * 体力不足买体力开箱（可连续多箱）：灰钮即终态不会自动弹补充窗，须点宝箱头 ⊕ 开窗。
     * 入口门控用专用灰钮模板 `btn_kaiqi_gray`（0.90）：橙钮在其上 0.847、已开钮 0.30，
     * 而通用开启钮模板在灰钮上 0.76–0.80——旧 0.75 门控会把已开/橙钮误判为灰箱，
     * 在购买窗未关时重复购买烧预算（2026-12-11 完整跑实测：误买 2 次耗尽当日限购）。
     * ⊕ 三布局依次试（字形/圆心像素量测）：结算页 (588,776)（脚本侧已验证）、
     * 城镇/大厅延迟窗 (570,472)（字形中心 564,472）、详情页延迟窗 (562,524)（字形中心 560,524，
     * 窗体下移约 48px——2026-12-11 完整跑实测：只试前两坐标在详情窗上全落空）；
     * 预算计数后置到补充窗确证之后；每轮买完统一开箱领奖，下一轮再处理下一灰箱。
     */
    private fun ScriptBuilder.buyStaminaForChests(cfg: MuffinConfig) {
        if (!cfg.doMijingStaminaBuy || cfg.mijingStaminaBuyCount <= 0) return
        loop(3) {
            ifExists("muffin/btn_kaiqi_gray.png", threshold = 0.90) {
                for ((plusX, plusY) in listOf(588 to 776, 570 to 472, 562 to 524)) {
                    tap(plusX, plusY)
                    sleep(1500)
                    ifExists("muffin/popup_buchong_tili.png", threshold = 0.75) {
                        budgeted("mijing_stamina", cfg.mijingStaminaBuyCount) {
                            ifExists("muffin/btn_goumai_tili.png", threshold = 0.75) {
                                findImage("muffin/btn_goumai_tili.png", threshold = 0.75).click()
                                log("补充体力 → 点击购买星钻20")
                                sleep(1500)
                            }
                        }
                        tap(40, 640)
                        sleep(800)
                        // 关窗复验：窗外点击被吞时购买窗仍在，下一坐标会在开着的购买窗上重复购买
                        ifExists("muffin/popup_buchong_tili.png", threshold = 0.75) {
                            tap(40, 640)
                            log("补充窗仍开 → 再次点窗外关闭")
                            sleep(800)
                        }
                    }
                }
                ifExists("muffin/btn_kaiqi_chest.png", threshold = 0.85) {
                    findImage("muffin/btn_kaiqi_chest.png", threshold = 0.85).click()
                    log("秘境结算：买体力后开启宝箱")
                    sleep(2200)
                }
                ifExists("muffin/panel_reward.png", threshold = 0.85) {
                    tap(360, 1020)
                    log("秘境结算：领取宝箱奖励")
                    sleep(1000)
                }
            }
            sleep(600)
        }
    }

    /**
     * 延迟结算宝箱窗处理（「上次的结算尚未完成」）：该窗会盖住主城/详情/大厅任意页面，
     * 不先清掉则入口模板被挡、窗外点击触发退出确认、后续全段脱轨（2026-12-11 实测）。
     * 门控用窗标题模板（与结算页同名标题仅 0.62 分离，延迟窗 0.99+）。
     */
    private fun ScriptBuilder.handleDeferredChest(cfg: MuffinConfig) {
        ifExists("muffin/panel_chest_popup.png", threshold = 0.85) {
            log("秘境：检测到未完成结算宝箱，先开箱/买体力")
            cancelExitConfirmIfPresent()
            settleChestsOpen()
            buyStaminaForChests(cfg)
            settleChestsOpen()
            // 双箱开完点窗外上方关窗；若仍有灰箱（预算耗尽）会弹退出确认，立即取消保留、绝不点确定
            tap(360, 105)
            sleep(1200)
            cancelExitConfirmIfPresent()
        }
    }

    /**
     * 大厅邀请（秘境）：点中槽 + 开邀请弹窗 → 可邀请两页 → 旅团镜像 → 佣兵 → 关弹窗。
     * 坐标/行距/页签中心均为 720×1280 真机像素量测；每阶段先模板验态，
     * 人满后弹窗可能自动关闭，验态失败即跳过该阶段避免在错误页面盲点。
     * 团满后须尽快开始（久置被踢），全程紧凑不长等。
     */
    private fun ScriptBuilder.runInviteFlow() {
        dismissFieldVictoryPopup()
        pressAt(360, 771)
        sleep(1500)
        waitForImage("muffin/panel_invite.png", timeoutMs = 8_000, threshold = 0.9, intervalMs = 800)
        ifExists("muffin/panel_invite.png", threshold = 0.9) {
            ifExists("muffin/btn_yaoqing.png", threshold = 0.85, roi = inviteListRoi) {
                log("大厅邀请：可邀请页点击（每页按邀请钮间距 119，滑一页再点一页）")
                for (page in 0..1) {
                    for (k in 0..4) {
                        ifExists("muffin/panel_invite.png", threshold = 0.9) {
                            pressAt(523, 435 + 119 * k)
                            sleep(500)
                        }
                    }
                    if (page == 0) {
                        ifExists("muffin/panel_invite.png", threshold = 0.9) {
                            swipe(360, 850, 360, 550, 300)
                            sleep(1000)
                        }
                    }
                }
            }
            // 旅团页签按压偶发被吞导致页没切：仅在未见添加镜像钮时重试切换一次，避免已切换后重复连点两轮
            ifExists("muffin/panel_invite.png", threshold = 0.9) {
                pressAtLong(468, 337)
                sleep(1500)
                pressAtLong(425, 383)
                sleep(1500)
            }
            ifNotExists("muffin/btn_tianjia_jingxiang.png", threshold = 0.8, roi = inviteListRoi) {
                ifExists("muffin/panel_invite.png", threshold = 0.9) {
                    pressAtLong(468, 337)
                    sleep(1500)
                    pressAtLong(425, 383)
                    sleep(1500)
                }
            }
            ifExists("muffin/panel_invite.png", threshold = 0.9) {
                ifExists("muffin/btn_tianjia_jingxiang.png", threshold = 0.8, roi = inviteListRoi) {
                    log("大厅邀请：旅团镜像添加")
                    for (k in 0..2) {
                        ifExists("muffin/panel_invite.png", threshold = 0.9) {
                            ifExists("muffin/btn_tianjia_jingxiang.png", threshold = 0.8, roi = inviteListRoi) {
                                pressAt(535, 482 + 119 * k)
                                sleep(600)
                            }
                        }
                    }
                }
            }
            ifExists("muffin/panel_invite.png", threshold = 0.9) {
                pressAt(561, 337)
                sleep(1500)
                ifExists("muffin/btn_tianjia_jingxiang.png", threshold = 0.8, roi = inviteListRoi) {
                    log("大厅邀请：佣兵添加")
                    for (k in 0..2) {
                        ifExists("muffin/panel_invite.png", threshold = 0.9) {
                            ifExists("muffin/btn_tianjia_jingxiang.png", threshold = 0.8, roi = inviteListRoi) {
                                pressAt(532, 428 + 119 * k)
                                sleep(600)
                            }
                        }
                    }
                }
            }
            tap(360, 100)
            sleep(1200)
            // 关窗复验（整线回归实测：关窗点击被吞、弹窗残留遮住大厅开始钮致满员被踢）：
            // 弹窗还在就交替点按/按压窗外，直到标题模板消失（点按整轮被吞时按压兜底）
            loop(2) {
                ifExists("muffin/panel_invite.png", threshold = 0.9) {
                    pressAt(360, 100)
                    log("大厅邀请：弹窗仍在 → 按压窗外关闭")
                    sleep(1000)
                }
            }
            loop(2) {
                ifExists("muffin/panel_invite.png", threshold = 0.9) {
                    tap(360, 100)
                    log("大厅邀请：弹窗仍在 → 再次点窗外关闭")
                    sleep(1000)
                }
            }
        }
    }

    /**
     * 每轮开打前的满员门控（恶龙匹配轮 inviteFlow=false 除外）：
     * - 必须先等大厅锚点 `btn_likai_duiwu` 就绪（防止结算→大厅过渡帧误判“无空槽=满员”，以及恶龙双计次）；
     * - 存在 slot_empty_plus 时先执行 runInviteFlow() 补满镜像/佣兵；
     * - 复验无空槽且按钮为亮蓝「开始」时立即开打；
     * - 邀请完毕仍检测到空槽时（用户确认兜底）点击亮蓝「开始匹配」。
     */
    private fun ScriptBuilder.ensureFullPartyThenStart(
        stageLabel: String,
        inviteFlow: Boolean,
        slotsRoi: RelativeRect
    ) {
        unlockIfLocked()
        dismissFieldVictoryPopup()
        ifExists("muffin/panel_invite.png", threshold = 0.9) {
            tap(360, 100)
            sleep(900)
        }
        waitForImage("muffin/btn_likai_duiwu.png", timeoutMs = 15_000, threshold = 0.8, intervalMs = 800)
        ifExists("muffin/btn_likai_duiwu.png", threshold = 0.8) {
            if (inviteFlow) {
                ifExists("muffin/slot_empty_plus.png", threshold = 0.85, roi = slotsRoi) {
                    log("$stageLabel：检测到空位 → 执行邀请流程")
                    runInviteFlow()
                    sleep(800)
                }
                ifExists("muffin/panel_invite.png", threshold = 0.9) {
                    tap(360, 100)
                    sleep(900)
                }
                ifNotExists("muffin/slot_empty_plus.png", threshold = 0.85, roi = slotsRoi) {
                    clickActiveLobbyStart(stageLabel)
                }
                ifExists("muffin/slot_empty_plus.png", threshold = 0.85, roi = slotsRoi) {
                    log("$stageLabel：邀请后仍有空位 → 兜底点击开始匹配")
                    clickActiveLobbyMatch(stageLabel)
                }
            } else {
                clickActiveLobbyStart(stageLabel)
                clickActiveLobbyMatch(stageLabel)
            }
        }
    }

    private fun ScriptBuilder.clickActiveLobbyStart(stageLabel: String) {
        ifColorExists(LOBBY_ACTIVE_BLUE, tolerance = 35, roi = lobbyBtnColorRoi) {
            ifExists("muffin/btn_kaishi_lobby.png", threshold = 0.8, roi = lobbyMatchRoi) {
                findImage("muffin/btn_kaishi_lobby.png", threshold = 0.8, roi = lobbyMatchRoi).click()
                log("$stageLabel：点击开始（队伍已满且按钮亮蓝）")
                sleep(1500)
            }
        }
    }

    private fun ScriptBuilder.clickActiveLobbyMatch(stageLabel: String) {
        ifColorExists(LOBBY_ACTIVE_BLUE, tolerance = 35, roi = lobbyBtnColorRoi) {
            ifExists("muffin/btn_pipei_lobby.png", threshold = 0.8, roi = lobbyMatchRoi) {
                findImage("muffin/btn_pipei_lobby.png", threshold = 0.8, roi = lobbyMatchRoi).click()
                log("$stageLabel：点击开始匹配")
                sleep(1500)
            }
        }
    }

    private fun ScriptBuilder.pollMatchTimeoutAndConfirm(
        timeoutLog: String,
        inviteFlow: Boolean,
        slotsRoi: RelativeRect
    ) {
        unlockIfLocked()
        // 托管野外战斗胜利窗/结算大窗会盖住大厅吞掉开始点击（attempt8 实测：统计大窗残留
        // 致计数轮询 480s 空等），每轮先关再处理超时/确认窗
        dismissFieldVictoryPopup()
        // 邀请弹窗残留同样会遮住大厅开始钮（整线回归实测：关窗被吞后满员被踢回主城），轮询里顺手关
        ifExists("muffin/panel_invite.png", threshold = 0.9) {
            tap(360, 100)
            log("轮询：邀请弹窗残留 → 点窗外关闭")
            sleep(1000)
        }
        ifExists("muffin/popup_match_timeout.png", roi = matchTimeoutRoi) {
            tap(360, 745)
            log(timeoutLog)
            sleep(1500)
            if (inviteFlow) {
                clickActiveLobbyMatch("匹配超时重匹")
            }
        }
        ifExists("muffin/btn_queding.png", roi = confirmButtonRoi) {
            findImage("muffin/btn_queding.png", roi = confirmButtonRoi).click()
            log("处理确认弹窗")
            sleep(1500)
        }
        // 仅在大厅锚点 btn_likai_duiwu 在场时才执行补点与空槽自愈（避免战斗帧误检蓝色像素）：
        // - 满员且按钮亮蓝 → 补点「开始」；
        // - inviteFlow=true 且大厅仍有空位+亮蓝按钮（非橙色「匹配中」）→ 自愈补跑邀请流程再开打/匹配，防止过渡慢或队员退队卡死；
        // - 恶龙匹配轮（inviteFlow=false）另允许在亮蓝「开始匹配」态补点防手势被吞。
        ifExists("muffin/btn_likai_duiwu.png", threshold = 0.8) {
            ifNotExists("muffin/slot_empty_plus.png", threshold = 0.85, roi = slotsRoi) {
                clickActiveLobbyStart("轮询补点")
            }
            if (inviteFlow) {
                ifExists("muffin/slot_empty_plus.png", threshold = 0.85, roi = slotsRoi) {
                    ifColorExists(LOBBY_ACTIVE_BLUE, tolerance = 35, roi = lobbyBtnColorRoi) {
                        log("轮询自愈：大厅仍有空位且按钮亮蓝 → 补跑邀请流程")
                        runInviteFlow()
                        sleep(800)
                        ifExists("muffin/panel_invite.png", threshold = 0.9) {
                            tap(360, 100)
                            sleep(900)
                        }
                        ifNotExists("muffin/slot_empty_plus.png", threshold = 0.85, roi = slotsRoi) {
                            clickActiveLobbyStart("轮询自愈")
                        }
                        ifExists("muffin/slot_empty_plus.png", threshold = 0.85, roi = slotsRoi) {
                            log("轮询自愈：邀请后仍有空位 → 兜底点击开始匹配")
                            clickActiveLobbyMatch("轮询自愈")
                        }
                    }
                }
            } else {
                clickActiveLobbyMatch("轮询补点")
            }
        }
    }

    private fun ScriptBuilder.leaveTeamAfterLoop(
        bannerTemplate: String,
        detailButtonTemplate: String,
        stageLabel: String,
        bannerX: Int,
        bannerY: Int
    ) {
        // 退队前先清掉可能残留的「获得奖励」层（领奖点击被吞时它会盖住整个大厅）
        loop(3) {
            ifExists("muffin/panel_reward.png", threshold = 0.85) {
                tap(360, 1100)
                log("$stageLabel：关闭残留领奖弹窗")
                sleep(1200)
            }
        }
        tap(655, 512)
        sleep(1500)
        waitForImage(bannerTemplate, timeoutMs = 15_000, intervalMs = 1000)
        // 选关页卡片只在验到时点：结算落点未定时盲点 (bannerX,bannerY) 会打在野外/大厅上（第七轮实证）
        ifExists(bannerTemplate, threshold = 0.85) {
            tap(bannerX, bannerY)
            sleep(2000)
        }
        // 离队点击重试三轮并以模板命中中心点按（固定点 (530,195) 落在钮左段、两轮被吞后队伍残留，
        // 下一段试炼图标消失连环落空，2026-12-11 第四轮实证；钮中心实测 (542,198) score 0.96）；
        // 确认窗走统一 dismissConfirmPopup（含托管停止确认同钮区）。
        // 每轮无条件等 1500ms：结算→大厅页面切换未完成时三轮在同一帧连查全落空（第七轮实证：
        // 离队钮在大厅页成像后约 7 秒才验到，竞态漏检致队伍残留、邀请/秘境连环跳过）
        loop(4) {
            dismissFieldVictoryPopup()
            ifExists("muffin/btn_likai_duiwu.png") {
                findImage("muffin/btn_likai_duiwu.png").click()
                log("$stageLabel：离开队伍")
                sleep(1500)
                dismissConfirmPopup()
                sleep(500)
            }
            sleep(1500)
        }
        ifExists("muffin/btn_likai_duiwu.png") {
            tap(88, 1205)
            sleep(1500)
        }
        ifExists(detailButtonTemplate) {
            tap(88, 1205)
            sleep(1200)
        }
        // 离队落点收敛（attempt8/回归实测）：可能停在选关页或大厅页，逐个验态点返回直至干净，
        // 下一段入口才有主城图标可用；已在主城时模板都不在场，自然跳过。
        // 环内先清奖励层与退队：结算后加载若耗时较长（15s+），大厅「获得奖励」遮罩会延后弹出，
        // 须先关奖励层再点离队，并对「正在组队」文字气泡做 OCR 点击兜底（恶龙 1/6 气泡）
        val teamBubbleRoi = RelativeRect.fromBase720(560, 460, 160, 280)
        loop(4) {
            dismissFieldVictoryPopup()
            ifExists("muffin/btn_likai_duiwu.png") {
                findImage("muffin/btn_likai_duiwu.png").click()
                log("$stageLabel：离开队伍（收敛环补点）")
                sleep(1500)
                dismissConfirmPopup()
                sleep(800)
            }
            ifExists("muffin/icon_team_bubble_universal.png", threshold = 0.85, roi = teamBubbleRoi) {
                findImage("muffin/icon_team_bubble_universal.png", threshold = 0.85, roi = teamBubbleRoi).click()
                log("$stageLabel：点通用「正在组」气泡进队面板")
                sleep(2000)
                ifExists("muffin/btn_likai_duiwu.png") {
                    findImage("muffin/btn_likai_duiwu.png").click()
                    log("$stageLabel：离开队伍（通用气泡兜底）")
                    sleep(1500)
                    dismissConfirmPopup()
                    sleep(800)
                }
            }
            ifExists("muffin/icon_team_bubble.png", threshold = 0.85) {
                findImage("muffin/icon_team_bubble.png", threshold = 0.85).click()
                log("$stageLabel：点正在组队气泡进队面板")
                sleep(2000)
                ifExists("muffin/btn_likai_duiwu.png") {
                    findImage("muffin/btn_likai_duiwu.png").click()
                    log("$stageLabel：离开队伍（气泡兜底）")
                    sleep(1500)
                    dismissConfirmPopup()
                    sleep(800)
                }
            }
            ifTextExists("正在组队", roi = teamBubbleRoi) {
                clickText("正在组队", roi = teamBubbleRoi)
                log("$stageLabel：OCR 点正在组队气泡进队面板")
                sleep(2000)
                ifExists("muffin/btn_likai_duiwu.png") {
                    findImage("muffin/btn_likai_duiwu.png").click()
                    log("$stageLabel：离开队伍（OCR气泡兜底）")
                    sleep(1500)
                    dismissConfirmPopup()
                    sleep(800)
                }
            }
            ifExists(detailButtonTemplate) {
                tap(88, 1205); sleep(1200)
            }
            ifExists("muffin/elong_banner.png", threshold = 0.85) {
                tap(88, 1205); log("$stageLabel：离队后回主城收敛（选关页）"); sleep(1500)
            }
            ifExists("muffin/mijing_banner.png", threshold = 0.85, roi = bannerTopRoi) {
                tap(88, 1205); log("$stageLabel：离队后回主城收敛（选关页）"); sleep(1500)
            }
            ifExists("muffin/btn_pipei_lobby.png", threshold = 0.8, roi = lobbyMatchRoi) {
                tap(88, 1205); log("$stageLabel：离队后回主城收敛（大厅页）"); sleep(1500)
            }
            ifExists("muffin/btn_kaishi_lobby.png", threshold = 0.8, roi = lobbyMatchRoi) {
                tap(88, 1205); log("$stageLabel：离队后回主城收敛（大厅页）"); sleep(1500)
            }
        }
        ifExists("muffin/btn_likai_duiwu.png") {
            log("$stageLabel：警告：收敛后仍在队伍中（下一段入口可能受影响）")
        }
    }
}
