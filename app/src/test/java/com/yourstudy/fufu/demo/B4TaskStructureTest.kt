package com.yourstudy.fufu.demo

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.script.BudgetedStep
import com.yourstudy.fufu.demo.script.ClickSavedTemplateStep
import com.yourstudy.fufu.demo.script.CountLoopStep
import com.yourstudy.fufu.demo.script.ExpectImageStep
import com.yourstudy.fufu.demo.script.FindImageStep
import com.yourstudy.fufu.demo.script.FindTargetStep
import com.yourstudy.fufu.demo.script.FindTextClickStep
import com.yourstudy.fufu.demo.script.FrameSnapshotStep
import com.yourstudy.fufu.demo.script.IfAnyColorMissingStep
import com.yourstudy.fufu.demo.script.IfColorExistsStep
import com.yourstudy.fufu.demo.script.IfExistsStep
import com.yourstudy.fufu.demo.script.IfNotExistsStep
import com.yourstudy.fufu.demo.script.IfFractionBelowStep
import com.yourstudy.fufu.demo.script.IfLastInputOkStep
import com.yourstudy.fufu.demo.script.IfNumberAtMostStep
import com.yourstudy.fufu.demo.script.IfPageStep
import com.yourstudy.fufu.demo.script.IfTextExistsStep
import com.yourstudy.fufu.demo.script.IfTextMatchGateStep
import com.yourstudy.fufu.demo.script.IfTargetStep
import com.yourstudy.fufu.demo.script.InputTextStep
import com.yourstudy.fufu.demo.script.LaunchPage
import com.yourstudy.fufu.demo.script.LogStep
import com.yourstudy.fufu.demo.script.LoopStep
import com.yourstudy.fufu.demo.script.PageDetector
import com.yourstudy.fufu.demo.script.RetryStep
import com.yourstudy.fufu.demo.script.SampleScripts
import com.yourstudy.fufu.demo.script.SaveTemplateCropStep
import com.yourstudy.fufu.demo.script.Script
import com.yourstudy.fufu.demo.script.ScriptEngine
import com.yourstudy.fufu.demo.script.Step
import com.yourstudy.fufu.demo.script.SwipeStep
import com.yourstudy.fufu.demo.script.TapStep
import com.yourstudy.fufu.demo.script.OcrSnapshotStep
import com.yourstudy.fufu.demo.script.RepeatUntilTextStep
import com.yourstudy.fufu.demo.script.UntilPageStep
import com.yourstudy.fufu.demo.script.WaitForImagePollStep
import com.yourstudy.fufu.demo.script.WaitForImageStep
import com.yourstudy.fufu.demo.script.WaitTargetStep
import com.yourstudy.fufu.demo.script.WaitStep
import com.yourstudy.fufu.demo.script.WorkLoopStep
import com.yourstudy.fufu.demo.script.script
import com.yourstudy.fufu.demo.script.tasks.ActivityTasks.runActivityHubClaims
import com.yourstudy.fufu.demo.script.tasks.ActivityTasks.runStarCompanion
import com.yourstudy.fufu.demo.script.tasks.PaperPlaneTasks.runPaperPlane
import com.yourstudy.fufu.demo.script.tasks.ShiGuangQiLvTasks
import com.yourstudy.fufu.demo.script.tasks.ShiGuangQiLvTasks.runShiGuangQiLv
import com.yourstudy.fufu.demo.script.tasks.TeamManagerTasks
import com.yourstudy.fufu.demo.script.tasks.TeamManagerTasks.runTeamManager
import com.yourstudy.fufu.demo.script.tasks.TreasureTasks.runTreasureLake
import com.yourstudy.fufu.demo.script.tasks.DailyTasks.runCatOven
import com.yourstudy.fufu.demo.script.tasks.DailyTasks.runEquipMelt
import com.yourstudy.fufu.demo.script.tasks.DailyTasks.runEquipRefine
import com.yourstudy.fufu.demo.script.tasks.DailyTasks.runEquipUpgrade
import com.yourstudy.fufu.demo.script.tasks.DailyTasks.runHamsterShop
import com.yourstudy.fufu.demo.script.tasks.DailyTasks.runHandbookDailyClaim
import com.yourstudy.fufu.demo.script.tasks.BattleTasks.runDragonDaily
import com.yourstudy.fufu.demo.script.tasks.BattleTasks.runDungeonDaily
import com.yourstudy.fufu.demo.script.tasks.DailyTasks.runResourceDaily
import com.yourstudy.fufu.demo.script.tasks.GuildTasks.runGuildDailyGroup
import com.yourstudy.fufu.demo.script.tasks.GuildTasks.runGuildHamsterBall
import com.yourstudy.fufu.demo.script.tasks.GuildTasks.runGuildInvestigation
import com.yourstudy.fufu.demo.script.tasks.GuildTasks.runGuildQuests
import com.yourstudy.fufu.demo.script.tasks.GuildTasks.runGuildServiceBuy
import com.yourstudy.fufu.demo.script.tasks.GuildTasks.runGuildWatering
import com.yourstudy.fufu.demo.script.tasks.GuildTasks.runGuildWishWall
import com.yourstudy.fufu.demo.script.tasks.SigninTasks.runMonthSignin
import com.yourstudy.fufu.demo.script.tasks.LaunchTasks.runLaunchAndHosting
import com.yourstudy.fufu.demo.script.tasks.LaunchTasks.runRestoreWorkMode
import com.yourstudy.fufu.demo.script.tasks.PetTasks.runPetEnhance
import com.yourstudy.fufu.demo.script.tasks.SkillTasks.runActiveSkillCast
import com.yourstudy.fufu.demo.script.tasks.SkillTasks.runSkillResetUpgrade
import com.yourstudy.fufu.demo.script.tasks.StarPathTasks
import com.yourstudy.fufu.demo.script.tasks.StarPathTasks.runStarPathUpgrade
import com.yourstudy.fufu.demo.script.tasks.ShoutTasks
import com.yourstudy.fufu.demo.script.tasks.ShoutTasks.runWorldShout
import com.yourstudy.fufu.demo.script.tasks.TaskNav
import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown
import com.yourstudy.fufu.demo.script.tasks.TaskNav.withTownEntry
import com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks
import com.yourstudy.fufu.demo.ui.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** B4 任务拆分结构、Seg6 门禁修复、喊话次数/间隔、配置边界与日志过滤单测 */
class B4TaskStructureTest {

    private fun flattenSteps(steps: List<Step>): List<Step> = buildList {
        for (step in steps) {
            add(step)
            when (step) {
                is LoopStep -> addAll(flattenSteps(step.inner.steps))
                is IfExistsStep -> addAll(flattenSteps(step.inner.steps))
                is IfNotExistsStep -> addAll(flattenSteps(step.inner.steps))
                is IfPageStep -> addAll(flattenSteps(step.inner.steps))
                is UntilPageStep -> addAll(flattenSteps(step.inner.steps))
                is RetryStep -> addAll(flattenSteps(step.inner.steps))
                is BudgetedStep -> addAll(flattenSteps(step.inner.steps))
                is IfLastInputOkStep -> addAll(flattenSteps(step.inner.steps))
                is IfTextExistsStep -> addAll(flattenSteps(step.inner.steps))
                is IfTextMatchGateStep -> addAll(flattenSteps(step.inner.steps))
                is RepeatUntilTextStep -> addAll(flattenSteps(step.action.steps))
                is OcrSnapshotStep -> addAll(flattenSteps(step.inner.steps))
                is FrameSnapshotStep -> addAll(flattenSteps(step.inner.steps))
                is IfTargetStep -> addAll(flattenSteps(step.inner.steps))
                is IfNumberAtMostStep -> addAll(flattenSteps(step.inner.steps))
                is IfFractionBelowStep -> addAll(flattenSteps(step.inner.steps))
                is IfColorExistsStep -> addAll(flattenSteps(step.inner.steps))
                is IfAnyColorMissingStep -> addAll(flattenSteps(step.inner.steps))
                is WaitForImagePollStep -> addAll(flattenSteps(step.onPoll.steps))
                is ClickSavedTemplateStep -> {
                    addAll(flattenSteps(step.onHit.steps))
                    addAll(flattenSteps(step.onMiss.steps))
                }
                is CountLoopStep -> {
                    addAll(flattenSteps(step.beforeRound.steps))
                    addAll(flattenSteps(step.onPoll.steps))
                    addAll(flattenSteps(step.onRoundSuccess.steps))
                }
                is WorkLoopStep -> {
                    addAll(flattenSteps(step.onCleanup.steps))
                    addAll(flattenSteps(step.onInvite.steps))
                    addAll(flattenSteps(step.onBattleToTown.steps))
                    addAll(flattenSteps(step.onPrepTimeout.steps))
                    addAll(flattenSteps(step.onBattleTimeout.steps))
                    step.enterShoutLines.firstOrNull()?.let { addAll(flattenSteps(step.onEnterBattleShout(it).steps)) }
                }
                else -> Unit
            }
        }
    }

    private fun flatten(script: Script): List<Step> = flattenSteps(script.steps)

    private fun referencedTemplates(steps: List<Step>): Set<String> = buildSet {
        for (step in steps) {
            when (step) {
                is FindImageStep -> add(step.action.templateName)
                is ExpectImageStep -> add(step.action.templateName)
                is IfExistsStep -> add(step.templateName)
                is IfNotExistsStep -> add(step.templateName)
                is WaitForImageStep -> add(step.templateName)
                is WaitForImagePollStep -> add(step.templateName)
                is CountLoopStep -> {
                    add(step.successTemplate)
                    step.successAltTemplate?.let { add(it) }
                }
                is FindTargetStep -> add(step.action.targetId)
                is WaitTargetStep -> add(step.targetId)
                is IfTargetStep -> add(step.targetId)
                else -> Unit
            }
        }
    }

    @Test
    fun seg6_resourceMode_collectsHelperAndBuys() {
        val disabled = flatten(script { runResourceDaily(MuffinConfig(doResource = false)) })
        assertTrue("关闭资源日常不应产生步骤", disabled.isEmpty())

        val built = script {
            runResourceDaily(MuffinConfig(doResource = true))
        }
        val flat = flatten(built)
        val helperCheck = flat.filterIsInstance<IfExistsStep>()
            .first { it.templateName == "muffin/popup_helper.png" }
        val helperInner = flattenSteps(helperCheck.inner.steps)

        assertTrue(
            "开启资源日常时应点击助手一键收取 (360, 1038)",
            helperInner.any { it is TapStep && it.x == 360f && it.y == 1038f }
        )
        assertTrue(
            "收取后应点击 (88, 1205) 关闭助手",
            helperInner.any { it is TapStep && it.x == 88f && it.y == 1205f }
        )
        val templates = referencedTemplates(flat)
        assertTrue("开启资源日常应点击兑换卢恩", "muffin/icon_duihuan.png" in templates)
        assertFalse("已移除摸鱼日常，不应再引用 npc_moyu_cat.png", "muffin/npc_moyu_cat.png" in templates)
    }

    @Test
    fun seg1_autoHostingGate_controlsHostingTemplates() {
        val startEnabledSteps = flatten(script { runLaunchAndHosting(MuffinConfig(autoHosting = true)) })
        val startDisabledSteps = flatten(script { runLaunchAndHosting(MuffinConfig(autoHosting = false)) })
        val enabledTemplates = referencedTemplates(startEnabledSteps)
        val disabledTemplates = referencedTemplates(startDisabledSteps)

        // 启动流程无论末尾是否恢复托管，都必须连续点托管直至出现「开始托管」，再点一次托管退出（绝不在开局点开始托管）
        for ((label, steps, templates) in listOf(
            Triple("autoHosting=true", startEnabledSteps, enabledTemplates),
            Triple("autoHosting=false", startDisabledSteps, disabledTemplates)
        )) {
            assertTrue("$label 启动退出托管应包含托管按钮", "muffin/btn_tuoguan.png" in templates)
            assertFalse("$label 启动阶段严禁点击开始托管进入托管模式", "muffin/btn_kaishi_tuoguan.png" in templates)
            assertTrue(
                "$label 启动阶段应重复点托管直至 OCR 出现「开始托管」",
                steps.any { it is RepeatUntilTextStep && it.query == "开始托管" }
            )
            assertTrue(
                "$label 启动阶段确认出现「开始托管」后应再点击一次托管退出",
                steps.any { it is IfTextExistsStep && it.query == "开始托管" }
            )
        }
        // 底栏页签页收敛（2026-12-11：从营地页启动整轮中止的修复）：四页锚须在启动链内
        assertTrue("启动链应以营地宝藏湖图标收敛营地页", "muffin/icon_camp_treasure.png" in enabledTemplates)
        assertTrue("启动链应以宠物页锚收敛宠物页", "muffin/page_pet.png" in enabledTemplates)
        assertTrue("启动链应以技能树锚收敛技能树页", "muffin/page_skill_tree.png" in enabledTemplates)
        assertTrue("启动链应以熔炼钮锚收敛装备页", "muffin/btn_ronglian.png" in enabledTemplates)
    }

    @Test
    fun seg8_worldShout_honorsPrefixRepeatAndInterval() {
        assertEquals(
            "日常打卡",
            ShoutTasks.buildShoutMessage(MuffinConfig(shoutPrefix = "  ", shoutText = "日常打卡"))
        )
        assertEquals(
            "[招人] 来输出",
            ShoutTasks.buildShoutMessage(MuffinConfig(shoutPrefix = "[招人]", shoutText = "来输出"))
        )

        val single = flatten(
            script {
                runWorldShout(
                    MuffinConfig(
                        doShout = true,
                        shoutRepeatCount = 1,
                        shoutIntervalSec = 10,
                        shoutPrefix = "[招募]",
                        shoutText = "来输出"
                    )
                )
            }
        )
        assertEquals(1, single.count { it is InputTextStep && it.text == "[招募] 来输出" })
        assertEquals(1, single.count { it is IfLastInputOkStep })
        assertFalse("单次喊话不应等待间隔", single.any { it is WaitStep && it.ms == 10_000L })

        val repeatedShort = flatten(
            script {
                runWorldShout(
                    MuffinConfig(
                        doShout = true,
                        shoutRepeatCount = 2,
                        shoutIntervalSec = 10,
                        shoutPrefix = "",
                        shoutText = "来输出"
                    )
                )
            }
        )
        val inputIndices = repeatedShort.mapIndexedNotNull { i, s -> if (s is InputTextStep) i else null }
        assertEquals(2, inputIndices.size)
        val betweenShort = repeatedShort.subList(inputIndices[0] + 1, inputIndices[1])
        assertTrue("两次喊话之间应等待 10_000ms", betweenShort.any { it is WaitStep && it.ms == 10_000L })

        val repeatedLong = flatten(
            script {
                runWorldShout(
                    MuffinConfig(
                        doShout = true,
                        shoutRepeatCount = 2,
                        shoutIntervalSec = 1800,
                        shoutText = "来输出"
                    )
                )
            }
        )
        val longIndices = repeatedLong.mapIndexedNotNull { i, s -> if (s is InputTextStep) i else null }
        val betweenLong = repeatedLong.subList(longIndices[0] + 1, longIndices[1])
        val sleepMsBetween = betweenLong.filterIsInstance<WaitStep>().sumOf { it.ms }
        assertTrue("长间隔 1800s 总等待应不少于 1_800_000ms", sleepMsBetween >= 1_800_000L)
        assertTrue(
            "长间隔分段应包含保活点击以防看门狗误触发",
            betweenLong.any { it is TapStep && it.x == 360f && it.y == 1190f }
        )
    }

    @Test
    fun muffinDailyV3_keepsExpectedSegmentOrder() {
        val full = flatten(
            SampleScripts.muffinDailyV3(
                MuffinConfig(
                    autoHosting = true,
                    restoreAcceptInvite = true,
                    elongCount = 1,
                    mijingCount = 1,
                    doGuildWatering = true,
                    doGuildServiceBuy = true,
                    doGuildQuests = true,
                    doGuildHamsterBall = true,
                    doGuildWishWall = true,
                    doGuildInvestigation = true,
                    doResource = true,
                    doCatOven = true,
                    doHamsterShop = true,
                    doEquip = true,
                    doEquipRefine = true,
                    doEquipMelt = true,
                    doPetEnhance = true,
                    doSkillResetUpgrade = true,
                    doStarPathUpgrade = true,
                    doMonthSignin = true,
                    doHandbookClaim = true,
                    doHandbookWeekly = true,
                    doMonthCard = true,
                    doFreeGift = true,
                    doStarCompanion = true,
                    doTreasureLake = true,
                    doPaperPlane = true,
                    doShiGuangQiLv = true,
                    doTeamManager = true,
                    doShout = true
                )
            )
        )

        val idxLaunch = full.indexOfFirst { it is UntilPageStep && it.target == LaunchPage.TOWN }
        val idxAntiDisturb = full.indexOfFirst { it is IfExistsStep && it.templateName == "muffin/toggle_jieshou_on.png" }
        val idxDragon = full.indexOfFirst { it is CountLoopStep && it.successTemplate == "muffin/victory_elong_title.png" }
        val idxDungeon = full.indexOfFirst { it is CountLoopStep && it.successTemplate == "muffin/victory_dungeon_title.png" }
        val idxGuildWater = full.indexOfFirst { it is FindImageStep && it.action.templateName == "muffin/btn_free_water.png" }
        val idxGuildService = full.indexOfFirst { it is LogStep && it.message == "【旅团服务区】开始（按上次自选清单快速购买）" }
        val idxGuildQuests = full.indexOfFirst { it is LogStep && it.message == "【旅团任务】开始" }
        val idxGuildBall = full.indexOfFirst { it is LogStep && it.message.startsWith("【仓鼠球计划】开始") }
        val idxGuildWish = full.indexOfFirst { it is IfExistsStep && it.templateName == "muffin/btn_wish_claim.png" }
        val idxGuildInvestigation = full.indexOfFirst { it is WaitForImageStep && it.templateName == "muffin/btn_investigation_start.png" }
        val idxHelper = full.indexOfFirst { it is IfExistsStep && it.templateName == "muffin/popup_helper.png" }
        val idxCatOven = full.indexOfFirst { it is FindImageStep && it.action.templateName == "muffin/tab_cat_oven.png" }
        val idxHamster = full.indexOfFirst { it is FindImageStep && it.action.templateName == "muffin/btn_hamster_onekey_buy.png" && full.indexOfFirst { s -> s is LogStep && s.message.startsWith("【仓鼠百货】") } < full.indexOf(it) }
        val idxEquip = full.indexOfFirst { it is FindTextClickStep && it.action.query == "强化" }
        val idxEquipRefine = full.indexOfFirst { it is FindImageStep && it.action.templateName == "muffin/btn_xilian.png" }
        val idxEquipMelt = full.indexOfFirst { it is TapStep && it.x == 359f && it.y == 940f }
        val idxPet = full.indexOfFirst { it is WaitTargetStep && it.targetId == "pet_page_anchor" }
        val idxSkill = full.indexOfFirst { it is LogStep && it.message == "【升级技能】开始（固定点击重置左上技能后回升）" }
        val idxStarPath = full.indexOfFirst { it is LogStep && it.message == "【星途强化】开始（从左到右从上到下依次最大升级）" }
        val idxMonthSignin = full.indexOfFirst { it is WaitForImageStep && it.templateName == "muffin/panel_month_signin.png" }
        val idxHandbook = full.indexOfFirst { it is LogStep && it.message == "【冒险手册】每日任务与积分宝箱领取" }
        val idxActivityHub = full.indexOfFirst { it is IfExistsStep && it.templateName == "muffin/btn_free_gift.png" }
        val idxStar = full.indexOfFirst { it is IfExistsStep && it.templateName == "muffin/btn_yijian_lingqu.png" }
        val idxTreasure = full.indexOfFirst { it is WaitForImageStep && it.templateName == "muffin/panel_treasure_lake.png" }
        val idxPaperPlane = full.indexOfFirst { it is IfExistsStep && it.templateName == "muffin/btn_paper_tasks.png" }
        val idxShiGuang = full.indexOfFirst { it is IfExistsStep && it.templateName == ShiGuangQiLvTasks.TPL_CAMP_ICON }
        val idxTeamManager = full.indexOfFirst { it is IfExistsStep && it.templateName == TeamManagerTasks.TPL_TOWN_ICON }
        val idxRestore = full.indexOfFirst { it is IfExistsStep && it.templateName == "muffin/toggle_jieshou_off.png" }
        val idxShout = full.indexOfFirst { it is InputTextStep }

        val order = listOf(
            idxLaunch, idxAntiDisturb, idxDragon, idxDungeon,
            idxGuildWater, idxGuildService, idxGuildQuests, idxGuildBall, idxGuildWish, idxGuildInvestigation,
            idxHelper, idxCatOven, idxHamster,
            idxEquip, idxEquipRefine, idxEquipMelt, idxPet, idxSkill, idxStarPath,
            idxMonthSignin, idxHandbook, idxActivityHub, idxStar, idxTreasure, idxPaperPlane, idxShiGuang, idxTeamManager,
            idxShout, idxRestore
        )
        assertTrue("所有 29 段关键锚点均应存在于全流程", order.all { it >= 0 })
        assertEquals("各段组合顺序应严格按顺序递增（收尾重开接受邀请放在喊话后的最后一步）", order.sorted(), order)
    }

    @Test
    fun guildWatering_gatesOnConfigAndPaidCount() {
        val enabled = referencedTemplates(
            flatten(script { runGuildWatering(MuffinConfig(doGuildWatering = true, guildWaterPaidCount = 2)) })
        )
        assertTrue("开启浇水应包含免费浇水按钮模板", "muffin/btn_free_water.png" in enabled)
        assertTrue("开启浇水应包含付费浇水按钮模板", "muffin/btn_water_paid.png" in enabled)
        assertTrue("开启浇水应以旅团之树面板为门", "muffin/panel_guild_tree.png" in enabled)

        val disabled = referencedTemplates(
            flatten(script { runGuildWatering(MuffinConfig(doGuildWatering = false)) })
        )
        assertFalse("关闭浇水不应包含免费浇水按钮", "muffin/btn_free_water.png" in disabled)
        assertFalse("关闭浇水不应包含付费浇水按钮", "muffin/btn_water_paid.png" in disabled)

        assertEquals(4, MuffinConfig.sanitize(MuffinConfig(guildWaterPaidCount = 99)).guildWaterPaidCount)
        assertEquals(0, MuffinConfig.sanitize(MuffinConfig(guildWaterPaidCount = -1)).guildWaterPaidCount)
        assertTrue(MuffinConfig().doGuildWatering)
        assertEquals(0, MuffinConfig().guildWaterPaidCount)
    }

    @Test
    fun activityHub_gatesOnConfigTemplates() {
        val enabled = referencedTemplates(
            flatten(script { runActivityHubClaims(MuffinConfig(doMonthCard = true, doFreeGift = true)) })
        )
        assertTrue("开启月月卡应等待月卡面板", "muffin/panel_moon_card.png" in enabled)
        assertTrue("开启月月卡应检测未激活徽章", "muffin/badge_moon_inactive.png" in enabled)
        assertTrue("开启免费礼包应包含免费按钮模板", "muffin/btn_free_gift.png" in enabled)
        assertTrue("开启免费礼包应包含弹出层购买按钮模板", "muffin/btn_free_buy.png" in enabled)

        val monthOnly = referencedTemplates(
            flatten(script { runActivityHubClaims(MuffinConfig(doMonthCard = true, doFreeGift = false)) })
        )
        assertFalse("关闭免费礼包不应包含免费按钮", "muffin/btn_free_gift.png" in monthOnly)
        assertTrue("仅月卡开启仍应检测未激活徽章", "muffin/badge_moon_inactive.png" in monthOnly)

        val disabled = flatten(script { runActivityHubClaims(MuffinConfig(doMonthCard = false, doFreeGift = false)) })
        assertTrue("双关时活动中心任务应为空步骤", disabled.isEmpty())
        assertFalse("月月卡每日领取默认关闭", MuffinConfig().doMonthCard)
        assertTrue(MuffinConfig().doFreeGift)
    }

    @Test
    fun starCompanion_gatesOnConfigTemplates() {
        val starSteps = flatten(script { runStarCompanion(MuffinConfig(doStarCompanion = true)) })
        val enabled = referencedTemplates(starSteps)
        assertTrue("开启星辰同行应先以任务按钮模板验态并收集任务积分", "muffin/btn_star_tasks.png" in enabled)
        assertTrue("星辰同行任务弹窗应复用每日任务标题锚点", "muffin/panel_paper_tasks.png" in enabled)
        assertTrue("星辰同行任务弹窗应点击每日/每周/赛季三页签", starSteps.any { it is TapStep && it.x == 545f && it.y == 1088f })
        assertTrue("开启星辰同行应以一键领取钮模板验态", "muffin/btn_yijian_lingqu.png" in enabled)
        assertTrue("领取应以奖励层标题模板门控", "muffin/panel_reward.png" in enabled)
        assertTrue("应等待活动中心页", "muffin/act_card_month_signin.png" in enabled)

        val disabled = flatten(script { runStarCompanion(MuffinConfig(doStarCompanion = false)) })
        assertTrue("关闭时星辰同行任务应为空步骤", disabled.isEmpty())
        assertTrue(MuffinConfig().doStarCompanion)
    }

    @Test
    fun petEnhance_gatesOnConfigAndFixedTaps() {
        val flat = flatten(script { runPetEnhance(MuffinConfig(doPetEnhance = true)) })
        val targets = referencedTemplates(flat)
        assertTrue("宠物页应以页锚验态", "pet_page_anchor" in targets)
        assertTrue("详情应以升1级OCR验态", "pet_up1_text" in targets)
        assertTrue("应点麦乐兽页签固定坐标", flat.any { it is TapStep && it.x == 561f && it.y == 1200f })
        assertTrue("应点三宠最左卡固定坐标", flat.any { it is TapStep && it.x == 245f && it.y == 350f })
        assertTrue("应点升1级钮固定坐标", flat.any { it is TapStep && it.x == 360f && it.y == 1051f })
        val upLoop = flat.filterIsInstance<LoopStep>().firstOrNull { l ->
            flattenSteps(l.inner.steps).any { it is TapStep && it.x == 360f && it.y == 1051f }
        }
        assertTrue("升1级应为2次循环", upLoop != null && upLoop.times == 2)
        assertFalse(
            "禁止用宠物卡图片模板匹配",
            targets.any { it.contains("_card") && it != "muffin/act_card_month_signin.png" }
        )

        val disabled = flatten(script { runPetEnhance(MuffinConfig(doPetEnhance = false)) })
        assertTrue("关闭时麦乐兽强化应为空步骤", disabled.isEmpty())
        assertTrue(MuffinConfig().doPetEnhance)
    }

    @Test
    fun skillReset_gatesOnConfigAndFixedTaps() {
        val flat = flatten(script { runSkillResetUpgrade(MuffinConfig(doSkillResetUpgrade = true)) })
        val targets = referencedTemplates(flat)
        assertFalse("升级技能流程不应再依赖 skill_tree_anchor 匹配", "skill_tree_anchor" in targets)
        assertFalse("升级技能流程不应再依赖无畏 OCR 匹配", "skill_detail_wuwei" in targets)
        assertFalse("升级技能流程不应再依赖弹窗一模板匹配", "popup_skill_reset1" in targets)
        assertFalse("升级技能流程不应再依赖弹窗二模板匹配", "popup_skill_reset2" in targets)
        assertTrue("应点旅人页签固定坐标", flat.any { it is TapStep && it.x == 460f && it.y == 1200f })
        assertTrue("应点最左上技能固定坐标", flat.any { it is TapStep && it.x == 228f && it.y == 753f })
        assertTrue("应点重置圆钮固定坐标", flat.any { it is TapStep && it.x == 139f && it.y == 988f })
        assertTrue("应点弹窗一确认量测坐标", flat.any { it is TapStep && it.x == 481f && it.y == 780f })
        assertTrue("应点弹窗二重置量测坐标", flat.any { it is TapStep && it.x == 473f && it.y == 776f })
        val upLoop = flat.filterIsInstance<LoopStep>().firstOrNull { l ->
            l.times == 5 && flattenSteps(l.inner.steps).any { it is TapStep && it.x == 360f && it.y == 983f }
        }
        assertTrue("升级回升应为5次连点循环", upLoop != null)
        val backLoop = flat.filterIsInstance<LoopStep>().firstOrNull { l ->
            l.times == 5 && flattenSteps(l.inner.steps).any { it is TapStep && it.x == 360f && it.y == 1205f }
        }
        assertTrue("回主城应为5次连点循环", backLoop != null)

        val disabled = flatten(script { runSkillResetUpgrade(MuffinConfig(doSkillResetUpgrade = false)) })
        assertTrue("关闭时升级技能应为空步骤", disabled.isEmpty())
        assertTrue("升级技能默认开启", MuffinConfig().doSkillResetUpgrade)
    }

    @Test
    fun paperPlane_gatesOnConfigTemplates() {
        val enabledSteps = flatten(script { runPaperPlane(MuffinConfig(doPaperPlane = true)) })
        val enabled = referencedTemplates(enabledSteps)
        assertTrue("开启纸翼应包含横幅模板", "muffin/act_banner_paper.png" in enabled)
        assertTrue("开启纸翼应等待面板模板", "muffin/panel_paper_plane.png" in enabled)
        assertTrue("开启纸翼应先点右上角任务模板", "muffin/btn_paper_tasks.png" in enabled)
        assertTrue(
            "纸翼每日任务弹窗应精确匹配「领取」(exact=true) 避免误点已领取",
            enabledSteps.any { it is FindTextClickStep && it.action.query == "领取" && it.action.exact }
        )
        assertTrue(
            "纸翼每日任务领取模板阈值应放宽至 0.88（正样本 ≥0.996 / 负样本 0.769）",
            enabledSteps.any { it is IfExistsStep && it.templateName == "muffin/btn_paper_task_claim.png" && it.threshold == 0.88 }
        )
        assertTrue(
            "纸翼领奖后应显式清理 panel_reward 防止盖住下一行按钮",
            enabledSteps.any { it is IfExistsStep && it.templateName == "muffin/panel_reward.png" }
        )
        assertTrue(
            "纸翼一键领取前应以红点色相 0xFFF56042 门控",
            enabledSteps.any { it is IfColorExistsStep && it.color == 0xFFF56042.toInt() }
        )
        assertTrue("开启纸翼应包含一键领取模板", "muffin/btn_paper_claim.png" in enabled)
        val paperLoop = enabledSteps.filterIsInstance<LoopStep>().firstOrNull { it.times == 8 }
        assertTrue("纸翼下滑找横幅应为 8 步小步循环以适配新增活动", paperLoop != null)
        assertTrue("纸翼横幅模板阈值应为 0.85（纯橙内条免疫换皮与边缘裁切）", enabledSteps.any { it is IfExistsStep && it.templateName == "muffin/act_banner_paper.png" && it.threshold == 0.85 })
        val paperPopupBlock = enabledSteps.filterIsInstance<IfExistsStep>()
            .firstOrNull { it.templateName == "muffin/panel_paper_tasks.png" }
        assertTrue("纸翼每日任务弹窗门控应存在", paperPopupBlock != null)
        assertFalse(
            "纸翼每日任务与领取页单点即可领完，不应包含任何下滑 SwipeStep",
            flattenSteps(paperPopupBlock!!.inner.steps).any { it is SwipeStep }
        )
        val idxTaskBtn = enabledSteps.indexOfFirst { it is FindImageStep && it.action.templateName == "muffin/btn_paper_tasks.png" }
        val idxDotGate = enabledSteps.indexOfFirst { it is IfColorExistsStep && it.color == 0xFFF56042.toInt() }
        val idxMilestone = enabledSteps.indexOfFirst { it is FindImageStep && it.action.templateName == "muffin/btn_paper_claim.png" }
        assertTrue("纸翼应先收每日任务积分再检红点领里程碑", idxTaskBtn >= 0 && idxDotGate > idxTaskBtn && idxMilestone > idxDotGate)

        val disabled = referencedTemplates(
            flatten(script { runPaperPlane(MuffinConfig(doPaperPlane = false)) })
        )
        assertFalse("关闭纸翼不应包含一键领取模板", "muffin/btn_paper_claim.png" in disabled)
        assertTrue(MuffinConfig().doPaperPlane)
    }

    @Test
    fun treasureLake_gatesOnConfigTemplates() {
        val enabledSteps = flatten(script { runTreasureLake(MuffinConfig(doTreasureLake = true)) })
        val enabled = referencedTemplates(enabledSteps)
        assertTrue("开启宝藏湖应等待宝藏湖面板", "muffin/panel_treasure_lake.png" in enabled)
        assertTrue("开启宝藏湖应包含大容量充磁模板", "muffin/btn_charge_big.png" in enabled)
        assertTrue("开启宝藏湖应包含充磁模板", "muffin/btn_charge_small.png" in enabled)
        assertTrue("开启宝藏湖充磁应以紧容差红点 0xFFF56042 门控", enabledSteps.any { it is IfColorExistsStep && it.color == 0xFFF56042.toInt() && it.tolerance == 25 })
        assertTrue("开启宝藏湖充磁后应等待 panel_reward", enabledSteps.any { it is WaitForImageStep && it.templateName == "muffin/panel_reward.png" })

        val disabled = referencedTemplates(
            flatten(script { runTreasureLake(MuffinConfig(doTreasureLake = false)) })
        )
        assertFalse("关闭宝藏湖不应包含充磁模板", "muffin/btn_charge_big.png" in disabled)
        assertTrue(MuffinConfig().doTreasureLake)
    }

    @Test
    fun freeGiftAndTreasureNav_hardGates() {
        // 付款防误触（2026-12-11 回归 #5：btn_free_gift 在 0.85 门槛命中 ¥25 价格条拉起付款）
        val activity = flatten(script { runActivityHubClaims(MuffinConfig(doMonthCard = true, doFreeGift = true)) })
        fun ifThresholds(steps: List<Step>, name: String): List<Double> =
            steps.filterIsInstance<IfExistsStep>().filter { it.templateName == name }.map { it.threshold }
        fun actionThresholds(steps: List<Step>, name: String): List<Double> =
            steps.filterIsInstance<FindImageStep>().map { it.action }.filter { it.templateName == name }.map { it.threshold }

        val giftIfs = ifThresholds(activity, "muffin/btn_free_gift.png")
        val giftActs = actionThresholds(activity, "muffin/btn_free_gift.png")
        val buyIfs = ifThresholds(activity, "muffin/btn_free_buy.png")
        val buyActs = actionThresholds(activity, "muffin/btn_free_buy.png")
        assertTrue("免费礼包入口门控应存在", giftIfs.isNotEmpty())
        assertTrue("免费礼包入口点击动作应存在", giftActs.isNotEmpty())
        assertTrue("btn_free_gift 门控阈值须 ≥0.97", giftIfs.all { it >= 0.97 })
        assertTrue("btn_free_gift 点击阈值须 ≥0.97", giftActs.all { it >= 0.97 })
        assertTrue("btn_free_buy 门控阈值须 ≥0.97", buyIfs.isNotEmpty() && buyIfs.all { it >= 0.97 })
        assertTrue("btn_free_buy 点击阈值须 ≥0.97", buyActs.isNotEmpty() && buyActs.all { it >= 0.97 })
        assertTrue("活动段应有营地图标门控", ifThresholds(activity, "muffin/icon_camp_activity.png").isNotEmpty())

        val star = flatten(script { runStarCompanion(MuffinConfig(doStarCompanion = true)) })
        assertTrue("星辰同行应有营地图标门控", ifThresholds(star, "muffin/icon_camp_activity.png").isNotEmpty())
        assertTrue("星辰同行页签应由活动卡门控", ifThresholds(star, "muffin/act_card_month_signin.png").isNotEmpty())

        val treasure = flatten(script { runTreasureLake(MuffinConfig(doTreasureLake = true)) })
        assertTrue("宝藏湖导航应有营地宝藏湖图标门控", ifThresholds(treasure, "muffin/icon_camp_treasure.png").isNotEmpty())
        assertTrue("宝藏湖导航应有主城页签门控", ifThresholds(treasure, "muffin/tab_adventure.png").isNotEmpty())
        // 宝藏湖点按未进页按压兜底（2026-12-11 新号完整跑：营地门控命中、两轮点按未进页）
        assertTrue(
            "宝藏湖应有 (69,974) 按压兜底",
            treasure.filterIsInstance<SwipeStep>().any { it.x1 == 69f && it.y1 == 974f && it.x2 == 69f && it.y2 == 974f && it.durationMs == 200L }
        )

        // 资源段入口收敛（旧盲点页签在无底栏页面整段跳过 → 改页锚逐级收敛）
        val resource = flatten(script { runResourceDaily(MuffinConfig(doResource = true)) })
        assertTrue("资源段入口应有营地页收敛门控", ifThresholds(resource, "muffin/icon_camp_treasure.png").isNotEmpty())
        assertTrue("资源段入口应有主城确认门控", ifThresholds(resource, "muffin/tab_adventure.png").isNotEmpty())
        assertTrue("资源段应点麦乐兽页签 (561,1200)", resource.filterIsInstance<TapStep>().any { it.x == 561f && it.y == 1200f })
        assertTrue("资源段宠物页锚应用页眉模板", ifThresholds(resource, "muffin/page_pet.png").isNotEmpty())
    }

    @Test
    fun handbookClaim_gatesOnConfig() {
        val enabledSteps = flatten(script { runHandbookDailyClaim(MuffinConfig(doHandbookClaim = true, doHandbookWeekly = true)) })
        val enabled = referencedTemplates(enabledSteps)
        assertTrue("开启手册领取应包含领取按钮模板", "muffin/btn_claim.png" in enabled)
        val handbookBookBlock = enabledSteps.filterIsInstance<IfExistsStep>()
            .firstOrNull { it.templateName == "muffin/panel_book_open.png" }
        assertTrue("冒险手册应在确认翻开书本模板（兼容主线/每日/每周/成就）后才执行领取", handbookBookBlock != null)
        assertFalse(
            "冒险手册领取逻辑单点即可收齐已完成任务，不应包含任何滑动 SwipeStep",
            flattenSteps(handbookBookBlock!!.inner.steps).any { it is SwipeStep }
        )
        assertEquals(
            "每日与每周均应以实测红点色相 0xFFF56042 检测 5 个积分宝箱（共 10 次）",
            10,
            enabledSteps.count { it is IfColorExistsStep && it.color == 0xFFF56042.toInt() }
        )
        assertFalse("冒险手册不应再依赖失效的 dot_red_small.png", "muffin/dot_red_small.png" in enabled)

        val dailyOnlySteps = flatten(script { runHandbookDailyClaim(MuffinConfig(doHandbookClaim = true, doHandbookWeekly = false)) })
        assertEquals(
            "仅每日开启时应检测 5 个每日积分宝箱",
            5,
            dailyOnlySteps.count { it is IfColorExistsStep && it.color == 0xFFF56042.toInt() }
        )

        val disabled = referencedTemplates(
            flatten(script { runHandbookDailyClaim(MuffinConfig(doHandbookClaim = false)) })
        )
        assertFalse("关闭手册领取不应包含领取按钮", "muffin/btn_claim.png" in disabled)
        assertTrue(MuffinConfig().doHandbookClaim)
    }

    @Test
    fun monthSignin_gatesOnConfigTemplates() {
        val enabledSteps = flatten(script { runMonthSignin(MuffinConfig(doMonthSignin = true, claimMonthSigninMilestone = true)) })
        val enabled = referencedTemplates(enabledSteps)
        assertTrue("开启月签到应包含月签到卡片模板", "muffin/act_card_month_signin.png" in enabled)
        assertTrue("开启月签到应等待签到面板", "muffin/panel_month_signin.png" in enabled)
        assertEquals(
            "开启里程碑领取应以实测红点色相检测 5 个累计签到宝箱",
            5,
            enabledSteps.count { it is IfColorExistsStep && it.color == 0xFFF56042.toInt() }
        )
        assertTrue("开启月签到应包含签到按钮", "muffin/btn_signin.png" in enabled)
        val idxSignin = enabledSteps.indexOfFirst { it is FindImageStep && it.action.templateName == "muffin/btn_signin.png" }
        val idxFirstMilestone = enabledSteps.indexOfFirst { it is IfColorExistsStep && it.color == 0xFFF56042.toInt() }
        assertTrue("应先执行当日签到再检查累计签到宝箱", idxSignin in 0 until idxFirstMilestone)
        assertTrue("月签到关闭弹窗应点右侧空白 (690,600) 而非失效的 (360,1100)", enabledSteps.any { it is TapStep && it.x == 690f && it.y == 600f })
        assertTrue("月签到退出应以旅行活动底栏锚点 panel_activity_hub 门控", "muffin/panel_activity_hub.png" in enabled)

        val noMilestoneSteps = flatten(script { runMonthSignin(MuffinConfig(doMonthSignin = true, claimMonthSigninMilestone = false)) })
        val noMilestone = referencedTemplates(noMilestoneSteps)
        assertEquals(
            "关闭里程碑领取不应检测红点",
            0,
            noMilestoneSteps.count { it is IfColorExistsStep && it.color == 0xFFF56042.toInt() }
        )
        assertTrue("关闭里程碑领取仍应可签到", "muffin/btn_signin.png" in noMilestone)

        val disabled = referencedTemplates(
            flatten(script { runMonthSignin(MuffinConfig(doMonthSignin = false)) })
        )
        assertFalse("关闭月签到不应包含签到按钮", "muffin/btn_signin.png" in disabled)

        assertTrue(MuffinConfig().doMonthSignin)
        assertTrue(MuffinConfig().claimMonthSigninMilestone)
    }

    @Test
    fun muffinConfig_b4DefaultsAndSanitizeBounds() {
        val def = MuffinConfig()
        assertFalse("打工组托管默认关闭", def.autoHosting)
        assertFalse("打工组喊话默认关闭", def.doShout)
        assertFalse("定时自动跑默认关闭", def.autoDaily)
        assertTrue("收尾重开接受邀请固定默认开", def.restoreAcceptInvite)
        assertEquals(1, def.shoutRepeatCount)
        assertEquals(1800, def.shoutIntervalSec)
        assertEquals("", def.shoutPrefix)
        assertTrue(def.enableDetailedLog)

        val clamped = MuffinConfig.sanitize(
            MuffinConfig(
                elongCount = 99,
                mijingCount = -2,
                mijingStaminaBuyCount = 5,
                shoutRepeatCount = 0,
                shoutIntervalSec = 0
            )
        )
        assertEquals(3, clamped.elongCount)
        assertEquals(0, clamped.mijingCount)
        assertEquals(3, clamped.mijingStaminaBuyCount)
        assertEquals(1, clamped.shoutRepeatCount)
        assertEquals(1, clamped.shoutIntervalSec)

        // 打工前端新增字段默认值与边界裁剪
        assertTrue(def.autoAcceptInvite)
        assertFalse(def.continueWorkAfterDaily)
        assertEquals("剑士", def.shoutJob)
        assertEquals("输出", def.shoutRole)
        assertFalse(def.doEnterDungeonShout)
        assertTrue(def.doEndBattleShout)
        val longText = "一二三四五六七八九十一二三四五六七八九十一二三四五六七八九十"
        val workClamped = MuffinConfig.sanitize(
            MuffinConfig(
                shoutPrefix = longText,
                shoutJob = "非法职业",
                shoutRole = "非法职能",
                enterShoutMode = 99,
                enterShoutLine1 = longText
            )
        )
        assertEquals(MuffinConfig.MAX_WORK_SHOUT_LEN, workClamped.shoutPrefix.length)
        assertEquals("剑士", workClamped.shoutJob)
        assertEquals("输出", workClamped.shoutRole)
        assertEquals(4, workClamped.enterShoutMode)
        assertEquals(MuffinConfig.MAX_WORK_SHOUT_LEN, workClamped.enterShoutLine1.length)
    }

    @Test
    fun viewModelFilterLogs_togglesDebugRetention() {
        val entries = listOf(
            ScriptEngine.LogEntry(type = "INFO", message = "start"),
            ScriptEngine.LogEntry(type = "DEBUG", message = "[1/5] step"),
            ScriptEngine.LogEntry(type = "OK", message = "done"),
            ScriptEngine.LogEntry(type = "WARN", message = "warn"),
            ScriptEngine.LogEntry(type = "ERROR", message = "err")
        )
        assertEquals(5, MainViewModel.filterLogs(entries, enableDetailedLog = true).size)
        val filtered = MainViewModel.filterLogs(entries, enableDetailedLog = false)
        assertEquals(4, filtered.size)
        assertFalse(filtered.any { it.type == "DEBUG" })
    }

    @Test
    fun dungeonFlow_inviteAndStartTemplates() {
        val dungeonSteps = flatten(script { runDungeonDaily(MuffinConfig(mijingCount = 1, mijingStaminaBuyCount = 1)) })
        val enabled = referencedTemplates(dungeonSteps)
        assertTrue("秘境应等待邀请弹窗", "muffin/panel_invite.png" in enabled)
        assertTrue("秘境应使用空槽模板门控满员", "muffin/slot_empty_plus.png" in enabled)
        assertTrue("秘境应使用 IfNotExistsStep 确认无空槽", dungeonSteps.any { it is IfNotExistsStep && it.templateName == "muffin/slot_empty_plus.png" })
        assertTrue("大厅按钮点击前应校验亮蓝激活色相 0xFF6C92C2", dungeonSteps.any { it is IfColorExistsStep && it.color == 0xFF6C92C2.toInt() })
        val dungeonLoop = dungeonSteps.filterIsInstance<CountLoopStep>().single()
        val dungeonBefore = flattenSteps(dungeonLoop.beforeRound.steps)
        assertTrue(
            "秘境每轮 beforeRound 内必须包含邀请流程（panel_invite/btn_yaoqing/btn_tianjia_jingxiang）",
            "muffin/panel_invite.png" in referencedTemplates(dungeonBefore) &&
                "muffin/btn_yaoqing.png" in referencedTemplates(dungeonBefore) &&
                "muffin/btn_tianjia_jingxiang.png" in referencedTemplates(dungeonBefore)
        )
        val idxWaitLobby = dungeonBefore.indexOfFirst { it is WaitForImageStep && it.templateName == "muffin/btn_likai_duiwu.png" }
        val idxCheckEmpty = dungeonBefore.indexOfFirst { it is IfExistsStep && it.templateName == "muffin/slot_empty_plus.png" }
        assertTrue("beforeRound 必须先等待大厅锚点 btn_likai_duiwu 再判空槽（防过渡帧误判满员）", idxWaitLobby >= 0 && idxWaitLobby < idxCheckEmpty)
        val dungeonPoll = flattenSteps(dungeonLoop.onPoll.steps)
        assertTrue(
            "onPoll 应在大厅锚点 btn_likai_duiwu 内含空槽自愈邀请与兜底匹配",
            dungeonPoll.any { it is IfExistsStep && it.templateName == "muffin/btn_likai_duiwu.png" } &&
                "muffin/btn_yaoqing.png" in referencedTemplates(dungeonPoll) &&
                "muffin/btn_pipei_lobby.png" in referencedTemplates(dungeonPoll)
        )
        assertTrue("应先关掉野外胜利窗再进组队流程", "muffin/panel_field_victory.png" in enabled)
        assertTrue("可邀请页应以邀请钮验态", "muffin/btn_yaoqing.png" in enabled)
        assertTrue("旅团镜像/佣兵应以添加镜像钮验态", "muffin/btn_tianjia_jingxiang.png" in enabled)
        assertTrue("满员开始钮模板应参与大厅点击", "muffin/btn_kaishi_lobby.png" in enabled)
        assertTrue("未满开始匹配钮模板仍应参与", "muffin/btn_pipei_lobby.png" in enabled)
        assertTrue("佣兵开关复位应以ON态模板门控", "muffin/toggle_youbing_on.png" in enabled)
        assertTrue("体力购买应包含购买钮模板", "muffin/btn_goumai_tili.png" in enabled)
        assertTrue("开箱应包含开启钮与领奖标题模板", "muffin/btn_kaiqi_chest.png" in enabled && "muffin/panel_reward.png" in enabled)
        assertTrue("体力购买应以灰钮专用模板门控（防已开钮误判重复购买）", "muffin/btn_kaiqi_gray.png" in enabled)
        assertTrue("延迟宝箱窗应以窗标题模板门控先行清箱", "muffin/panel_chest_popup.png" in enabled)
        assertTrue("退出确认应以确定钮模板识别并取消", "muffin/btn_queding.png" in enabled)
        assertFalse("买体力无二次确认页，不应再引用 popup_buy_page", "muffin/popup_buy_page.png" in enabled)

        val disabled = flatten(script { runDungeonDaily(MuffinConfig(mijingCount = 0)) })
        assertTrue("mijingCount=0 时秘境段应为空步骤", disabled.isEmpty())

        val dragonSteps = flatten(script { runDragonDaily(MuffinConfig(elongCount = 1)) })
        val dragon = referencedTemplates(dragonSteps)
        assertTrue(
            "创建队伍钮应有 350ms 长按打开弹窗（短点按不响应，2026-12-11 实测）",
            dragonSteps.filterIsInstance<SwipeStep>().any { it.x1 == 205f && it.y1 == 1095f && it.x2 == 205f && it.y2 == 1095f && it.durationMs == 350L }
        )
        assertTrue("恶龙大厅也应点满员开始钮", "muffin/btn_kaishi_lobby.png" in dragon)
        assertTrue("恶龙正常场也应检查空槽与亮蓝按钮", "muffin/slot_empty_plus.png" in dragon && dragonSteps.any { it is IfColorExistsStep && it.color == 0xFF6C92C2.toInt() })
        assertTrue("恶龙轮询/兜底仍应引用开始匹配钮", "muffin/btn_pipei_lobby.png" in dragon)
        assertTrue("恶龙入口应以紧裁试炼图标模板循环重试进选择页", "muffin/icon_trial_a.png" in dragon)
        assertTrue("遮挡兜底应以冒险页签为主城辅门控", "muffin/tab_adventure.png" in dragon)
    }

    @Test
    fun battleToggles_gateDragonMatchDungeonAndStaminaBuy() {
        val def = MuffinConfig()
        assertTrue(def.doElong)
        assertTrue(def.doElongMatch)
        assertTrue(def.doMijing)
        assertTrue(def.doMijingStaminaBuy)

        // 关闭恶龙 / 秘境即使场次 > 0 也应完全跳过
        assertTrue(flatten(script { runDragonDaily(MuffinConfig(doElong = false, elongCount = 3, doElongMatch = true)) }).isEmpty())
        assertTrue(flatten(script { runDungeonDaily(MuffinConfig(doMijing = false, mijingCount = 3)) }).isEmpty())

        // 关闭体力购买即使买体力次数 > 0 也不得引用购买按钮模板
        val dungeonNoBuy = referencedTemplates(
            flatten(script { runDungeonDaily(MuffinConfig(doMijing = true, mijingCount = 1, doMijingStaminaBuy = false, mijingStaminaBuyCount = 3)) })
        )
        assertFalse("关闭体力购买后不应引用 btn_goumai_tili.png", "muffin/btn_goumai_tili.png" in dungeonNoBuy)

        // 开启恶龙匹配：先额外匹配 1 场，再退队走邀请+佣兵打满配置场次 (2 场)；
        // 每阶段已收敛为单一 countLoop（由 beforeRound 内满员门控/邀请统一处理）
        val dragonWithMatch = flatten(
            script { runDragonDaily(MuffinConfig(doElong = true, doElongMatch = true, elongCount = 2)) }
        )
        val matchLoops = dragonWithMatch.filterIsInstance<CountLoopStep>()
        assertEquals("开启匹配+2场正常流程应各有 1 个 countLoop 共 2 个", 2, matchLoops.size)
        assertEquals(listOf(1, 2), matchLoops.map { it.targetCount })
        assertFalse("匹配轮 beforeRound 不应走邀请流程", "muffin/btn_yaoqing.png" in referencedTemplates(flattenSteps(matchLoops[0].beforeRound.steps)))
        assertTrue("恶龙正常阶段 beforeRound 应走邀请+佣兵流程", "muffin/btn_yaoqing.png" in referencedTemplates(flattenSteps(matchLoops[1].beforeRound.steps)))

        // 关闭恶龙匹配：只跑 1 次邀请+佣兵循环（targetCount = 配置场次）
        val dragonInviteOnly = flatten(
            script { runDragonDaily(MuffinConfig(doElong = true, doElongMatch = false, elongCount = 2)) }
        )
        val inviteOnlyLoops = dragonInviteOnly.filterIsInstance<CountLoopStep>()
        assertEquals(1, inviteOnlyLoops.size)
        assertEquals(2, inviteOnlyLoops[0].targetCount)
        assertTrue("关闭匹配仍应执行邀请+佣兵流程", "muffin/panel_invite.png" in referencedTemplates(dragonInviteOnly))

        // 开启恶龙匹配且正常场次=0：仅匹配打 1 场
        val matchOnly = flatten(
            script { runDragonDaily(MuffinConfig(doElong = true, doElongMatch = true, elongCount = 0)) }
        )
        val matchOnlyLoops = matchOnly.filterIsInstance<CountLoopStep>()
        assertEquals(1, matchOnlyLoops.size)
        assertEquals(1, matchOnlyLoops[0].targetCount)
        // 仅匹配场：不应走邀请流程本身（邀请钮模板不引用）；轮询里的残留弹窗关闭检查会引用 panel_invite，属正常
        assertFalse("仅匹配 1 场时不应走邀请流程（邀请钮模板）", "muffin/btn_yaoqing.png" in referencedTemplates(matchOnly))
    }

    @Test
    fun restoreWorkMode_and_boundaryGates_areEnforced() {
        val def = MuffinConfig()
        assertTrue("默认应开启收尾重开接受邀请", def.restoreAcceptInvite)
        assertTrue("默认应开启猫猫烤箱", def.doCatOven)
        assertTrue("仓鼠百货默认开启", def.doHamsterShop)
        assertTrue("装备洗炼默认开启", def.doEquipRefine)
        assertTrue("装备熔炼默认开启", def.doEquipMelt)

        val restoreSteps = flatten(script { runRestoreWorkMode(MuffinConfig(restoreAcceptInvite = true, autoHosting = true)) })
        val restoreTemplates = referencedTemplates(restoreSteps)
        assertTrue("收尾恢复应先检测主城锚点", "muffin/tab_adventure.png" in restoreTemplates)
        assertTrue("收尾恢复应使用全轨关态模板检测接受邀请", "muffin/toggle_jieshou_off.png" in restoreTemplates)
        assertTrue("收尾恢复应复验接受邀请开态模板", "muffin/toggle_jieshou_on.png" in restoreTemplates)
        assertTrue("收尾恢复应重复点击托管直至出现「开始托管」字样", restoreSteps.any { it is RepeatUntilTextStep && it.query == "开始托管" })
        assertTrue("收尾恢复应在弹出层先用 OCR 验证「开始托管」字样", restoreSteps.any { it is IfTextExistsStep && it.query == "开始托管" })
        assertTrue("收尾恢复确认弹窗后应点击开始托管模板", "muffin/btn_kaishi_tuoguan.png" in restoreTemplates)
        val noHostRestore = flatten(script { runRestoreWorkMode(MuffinConfig(restoreAcceptInvite = true, autoHosting = false)) })
        assertFalse("autoHosting=false 时收尾不应点击开始托管", "muffin/btn_kaishi_tuoguan.png" in referencedTemplates(noHostRestore))
        val alwaysInviteRestore = flatten(script { runRestoreWorkMode(MuffinConfig(restoreAcceptInvite = false, autoHosting = false)) })
        val alwaysInviteTemplates = referencedTemplates(alwaysInviteRestore)
        assertTrue("即使 restoreAcceptInvite=false，收尾仍须固定重开接受邀请", "muffin/toggle_jieshou_off.png" in alwaysInviteTemplates)
        assertTrue("即使 restoreAcceptInvite=false，收尾仍须复验接受邀请开态", "muffin/toggle_jieshou_on.png" in alwaysInviteTemplates)
        assertFalse("autoHosting=false 时收尾不应点击开始托管", "muffin/btn_kaishi_tuoguan.png" in alwaysInviteTemplates)

        // 边界锚定验证：旅团/月签到/纸翼/手册/装备全部以主城锚点开头
        for (steps in listOf(
            flatten(script { runGuildWatering(MuffinConfig(doGuildWatering = true)) }),
            flatten(script { runMonthSignin(MuffinConfig(doMonthSignin = true)) }),
            flatten(script { runPaperPlane(MuffinConfig(doPaperPlane = true)) }),
            flatten(script { runHandbookDailyClaim(MuffinConfig(doHandbookClaim = true)) }),
            flatten(script { runEquipUpgrade(MuffinConfig(doEquip = true)) })
        )) {
            assertTrue("模块入口应以 tab_adventure.png 门控", "muffin/tab_adventure.png" in referencedTemplates(steps))
        }
        assertTrue("月签到应增加营地活动图标门控", "muffin/icon_camp_activity.png" in referencedTemplates(flatten(script { runMonthSignin(MuffinConfig(doMonthSignin = true)) })))
        assertTrue("纸翼应增加营地活动图标门控", "muffin/icon_camp_activity.png" in referencedTemplates(flatten(script { runPaperPlane(MuffinConfig(doPaperPlane = true)) })))
    }

    @Test
    fun hamsterShop_catOven_and_equipActions_useMeasuredTargets() {
        val shopSteps = flatten(script { runHamsterShop(MuffinConfig(doHamsterShop = true)) })
        val shopTemplates = referencedTemplates(shopSteps)
        assertTrue("仓鼠百货应点商店气泡模板", "muffin/icon_camp_hamster_shop.png" in shopTemplates)
        assertTrue("仓鼠百货应等待快速购买钮", "muffin/btn_fast_buy.png" in shopTemplates)
        assertTrue("仓鼠百货应等待推荐弹窗门控", "muffin/popup_fast_buy.png" in shopTemplates)
        assertTrue("仓鼠百货应点一键购买按钮模板", "muffin/btn_hamster_onekey_buy.png" in shopTemplates)
        assertFalse("仓鼠百货不设金额限制，不应使用 IfNumberAtMostStep", shopSteps.any { it is IfNumberAtMostStep })
        assertTrue(flatten(script { runHamsterShop(MuffinConfig(doHamsterShop = false)) }).isEmpty())

        val ovenSteps = flatten(script { runCatOven(MuffinConfig(doCatOven = true)) })
        assertTrue("猫猫烤箱应使用实测猫机入口 (35,283)", ovenSteps.any { it is TapStep && it.x == 35f && it.y == 283f })
        assertTrue("猫猫烤箱应匹配底栏猫猫烤箱页签", "muffin/tab_cat_oven.png" in referencedTemplates(ovenSteps))
        assertTrue("猫猫烤箱应识别升温/出炉文字", ovenSteps.any { it is IfTextExistsStep && it.query == "升温" })
        assertTrue("猫猫烤箱应点实测升温/出炉按钮 (360,1029)", ovenSteps.any { it is TapStep && it.x == 360f && it.y == 1029f })

        val equipUpSteps = flatten(script { runEquipUpgrade(MuffinConfig(doEquip = true)) })
        assertTrue("装备强化应点最左上方武器格 (145,179)", equipUpSteps.any { it is TapStep && it.x == 145f && it.y == 179f })
        assertTrue("装备强化应通过 OCR 点击强化/突破钮", equipUpSteps.any { it is FindTextClickStep && it.action.query == "强化" })

        val refineSteps = flatten(script { runEquipRefine(MuffinConfig(doEquipRefine = true)) })
        assertTrue("装备洗炼应切洗炼页签 (440,1072)", refineSteps.any { it is TapStep && it.x == 440f && it.y == 1072f })
        assertTrue("装备洗炼应点保留原有属性", refineSteps.any { it is FindTextClickStep && it.action.query == "保留原有" })

        val meltSteps = flatten(script { runEquipMelt(MuffinConfig(doEquipMelt = true)) })
        val meltTpls = referencedTemplates(meltSteps)
        assertTrue("装备熔炼应以弹窗标题模板验态", "muffin/panel_equip_melt.png" in meltTpls)
        val idxSelectEquip = meltSteps.indexOfFirst { it is TapStep && it.x == 160f && it.y == 355f }
        val idxConvertEquip = meltSteps.indexOfFirst { it is FindImageStep && it.action.templateName == "muffin/btn_equip_melt_convert.png" }
        assertTrue("装备熔炼必须先选中左上第一格装备 (160,355) 再点击转化", idxSelectEquip in 0 until idxConvertEquip)
        assertTrue("装备熔炼应保留转化 OCR 兜底点击 (359,940)", meltSteps.any { it is TapStep && it.x == 359f && it.y == 940f })
    }

    @Test
    fun activeSkillCast_gatesOnConfigAndRestoresAuto() {
        assertTrue("主动释放技能默认必须开启", MuffinConfig().doActiveSkillCast)
        val steps = flatten(script { runActiveSkillCast(MuffinConfig(doActiveSkillCast = true)) })
        assertTrue("应先识别右下角自动齿轮文字", steps.any { it is IfTextExistsStep && it.query == "自动" })
        assertTrue("应点击齿轮 (666,863)", steps.any { it is TapStep && it.x == 666f && it.y == 863f })
        assertTrue("应等待 20s", steps.any { it is WaitStep && it.ms == 20_000L })
        val castLoop = steps.filterIsInstance<LoopStep>().firstOrNull { l ->
            l.times == 20 && flattenSteps(l.inner.steps).any { it is TapStep && it.x == 646f && it.y == 956f }
        }
        assertTrue("应连续点击技能图标 (646,956) 20×500ms=10s", castLoop != null)
        assertTrue("收尾应检查「手动」并切回自动", steps.any { it is IfTextExistsStep && it.query == "手动" })
        assertTrue("关闭主动释放技能时应为空步骤", flatten(script { runActiveSkillCast(MuffinConfig(doActiveSkillCast = false)) }).isEmpty())
    }

    @Test
    fun guildGroupModules_gateAndUseSafeMeasuredTargets() {
        val def = MuffinConfig()
        assertTrue("旅团服务区默认开启", def.doGuildServiceBuy)
        assertTrue("旅团任务默认开启", def.doGuildQuests)
        assertTrue("仓鼠球默认开启推球", def.doGuildHamsterBall)
        assertEquals("仓鼠球礼包星钻阈值默认 0", 0, def.hamsterBallMaxDiamonds)
        assertTrue("许愿墙默认开启", def.doGuildWishWall)
        assertTrue("调查队默认开启", def.doGuildInvestigation)
        assertEquals(2000, MuffinConfig.sanitize(MuffinConfig(hamsterBallMaxDiamonds = 9999)).hamsterBallMaxDiamonds)
        assertEquals(0, MuffinConfig.sanitize(MuffinConfig(hamsterBallMaxDiamonds = -5)).hamsterBallMaxDiamonds)

        val serviceSteps = flatten(script { runGuildServiceBuy(MuffinConfig(doGuildServiceBuy = true)) })
        val serviceTpls = referencedTemplates(serviceSteps)
        assertTrue("服务区应点快速购买", "muffin/btn_fast_buy.png" in serviceTpls)
        assertTrue("服务区应点一键购买", "muffin/btn_hamster_onekey_buy.png" in serviceTpls)
        assertFalse("服务区用树叶不设星钻门控", serviceSteps.any { it is IfNumberAtMostStep })
        assertTrue(flatten(script { runGuildServiceBuy(MuffinConfig(doGuildServiceBuy = false)) }).isEmpty())

        val questsSteps = flatten(script { runGuildQuests(MuffinConfig(doGuildQuests = true)) })
        assertEquals(
            "旅团任务应以红点色相 0xFFF56042 检测 5 个积分宝箱",
            5,
            questsSteps.count { it is IfColorExistsStep && it.color == 0xFFF56042.toInt() }
        )
        assertFalse("旅团任务不应再依赖失效的 dot_red_small.png", "muffin/dot_red_small.png" in referencedTemplates(questsSteps))
        assertTrue("旅团任务应精确点「领取」", questsSteps.any { it is FindTextClickStep && it.action.query == "领取" && it.action.exact })
        val idxAchieveTab = questsSteps.indexOfFirst { it is TapStep && it.x == 538f && it.y == 1108f }
        val idxBackToQuestTab = questsSteps.indexOfFirst { it is TapStep && it.x == 405f && it.y == 1108f }
        val idxFirstQuestChest = questsSteps.indexOfFirst { it is IfColorExistsStep && it.color == 0xFFF56042.toInt() }
        assertTrue("旅团任务应先领任务与成就再切回旅团任务领积分宝箱", idxAchieveTab in 0 until idxBackToQuestTab && idxBackToQuestTab < idxFirstQuestChest)
        assertTrue(flatten(script { runGuildQuests(MuffinConfig(doGuildQuests = false)) }).isEmpty())

        val ballSteps = flatten(script { runGuildHamsterBall(MuffinConfig(doGuildHamsterBall = true, hamsterBallMaxDiamonds = 120)) })
        val numGate = ballSteps.filterIsInstance<IfNumberAtMostStep>().firstOrNull()
        assertTrue("仓鼠球应使用传入星钻上限 <= 120", numGate != null && numGate.maxInclusive == 120)
        assertTrue("仓鼠球 0 钻模板与 OCR 价格门控应通过 IfNotExistsStep 互斥防连点", ballSteps.any { it is IfNotExistsStep && it.templateName == "muffin/price_ball_zero.png" })
        assertTrue("仓鼠球购买礼包应等待并点击二次确认按钮模板", "muffin/btn_ball_buy_confirm.png" in referencedTemplates(ballSteps))
        assertTrue("仓鼠球购买二次确认应复验「购买礼盒」文本防误点", ballSteps.any { it is IfTextExistsStep && it.query == "购买礼盒" })
        assertTrue("仓鼠球推球应使用专用 1/1 模板且阈值 0.92", ballSteps.any { it is IfExistsStep && it.templateName == "muffin/btn_ball_push_1of1.png" && it.threshold == 0.92 })
        assertTrue(flatten(script { runGuildHamsterBall(MuffinConfig(doGuildHamsterBall = false)) }).isEmpty())

        val wishSteps = flatten(script { runGuildWishWall(MuffinConfig(doGuildWishWall = true)) })
        assertTrue("许愿墙应记忆当前许愿图标", wishSteps.any { it is SaveTemplateCropStep && it.key == "guild_wish_item" })
        assertTrue("许愿墙应重选记忆模板并点击商品名区 (+45px)", wishSteps.any { it is ClickSavedTemplateStep && it.key == "guild_wish_item" && it.offsetY == 45 })
        assertTrue("许愿墙应引用领取与空位模板", "muffin/btn_wish_claim.png" in referencedTemplates(wishSteps) && "muffin/panel_wish_empty.png" in referencedTemplates(wishSteps))
        assertTrue(flatten(script { runGuildWishWall(MuffinConfig(doGuildWishWall = false)) }).isEmpty())

        val invSteps = flatten(script { runGuildInvestigation(MuffinConfig(doGuildInvestigation = true)) })
        assertTrue("调查队应等待开启调查按钮", "muffin/btn_investigation_start.png" in referencedTemplates(invSteps))
        assertTrue("调查队应等待邀请弹窗出现", invSteps.any { it is WaitForImageStep && it.templateName == "muffin/panel_invite.png" })
        assertTrue("调查队大厅门控应通过 IfNotExistsStep 保持互斥", invSteps.any { it is IfNotExistsStep && it.templateName == "muffin/btn_pipei_lobby.png" })
        assertTrue("调查队开打前应校验亮蓝激活色相 0xFF6C92C2", invSteps.any { it is IfColorExistsStep && it.color == 0xFF6C92C2.toInt() })
        assertTrue("调查队收尾应支持残留「正在组队」浮窗重开退队", invSteps.any { it is IfTextExistsStep && it.query == "正在组队" })
        assertTrue("调查队应读取 1/7..7/7 秘钥跳过 0/7", invSteps.any { it is IfTextExistsStep && it.query == "1/7" } && invSteps.none { it is IfTextExistsStep && it.query == "0/7" })
        assertTrue(flatten(script { runGuildInvestigation(MuffinConfig(doGuildInvestigation = false)) }).isEmpty())

        val allOffGuildGroup = flatten(
            script {
                runGuildDailyGroup(
                    MuffinConfig(
                        doGuildWatering = false,
                        doGuildServiceBuy = false,
                        doGuildQuests = false,
                        doGuildHamsterBall = false,
                        doGuildWishWall = false,
                        doGuildInvestigation = false
                    )
                )
            }
        )
        assertTrue("旅团六项全关时组入口应为空步骤", allOffGuildGroup.isEmpty())
    }

    @Test
    fun universalTownRecovery_isSymmetricAndProtectsDangerousConfirms() {
        // 亮度门控 + 组队气泡互斥 + 副本战斗旗标互斥 + 单人主城正锚（btn_tuoguan / icon_trial_a）
        assertTrue(PageDetector.isTownLuminanceValid(218.6))
        assertFalse(PageDetector.isTownLuminanceValid(41.2))
        assertFalse(PageDetector.isTownLuminanceValid(2.5))
        assertTrue(PageDetector.isCleanTown(218.6, hasTeamBubble = false, hasBattleTeam = false, hasSoloTownAnchor = true))
        assertFalse(PageDetector.isCleanTown(218.6, hasTeamBubble = true, hasBattleTeam = false, hasSoloTownAnchor = true))
        assertFalse(PageDetector.isCleanTown(218.6, hasTeamBubble = false, hasBattleTeam = true, hasSoloTownAnchor = true))
        assertFalse(PageDetector.isCleanTown(218.6, hasTeamBubble = false, hasBattleTeam = false, hasSoloTownAnchor = false))
        assertFalse(PageDetector.isCleanTown(41.2, hasTeamBubble = false, hasBattleTeam = false, hasSoloTownAnchor = true))

        // 安全退出确认白名单/黑名单（含大暴走实测弹窗文案「是否离开当前队伍？」）
        assertTrue(TaskNav.isSafeExitConfirmText("宝箱尚未开启 是否直接退出？"))
        assertTrue(TaskNav.isSafeExitConfirmText("是否离开当前队伍？"))
        assertTrue(TaskNav.isSafeExitConfirmText("确定离开队伍吗"))
        assertTrue(TaskNav.isSafeExitConfirmText("是否退出战斗并返回"))
        assertFalse(TaskNav.isSafeExitConfirmText("购买礼盒"))
        assertFalse(TaskNav.isSafeExitConfirmText("消耗20星钻直接退出？"))
        assertFalse(TaskNav.isSafeExitConfirmText("是否重置技能？"))
        assertFalse(TaskNav.isSafeExitConfirmText("是否解散旅团？"))
        assertFalse(TaskNav.isSafeExitConfirmText("是否退出？"))

        // 启动校准与模块回城对称复用万能恢复链
        val launchSteps = flatten(script { runLaunchAndHosting(MuffinConfig()) })
        val convergeSteps = flatten(script { convergeToTown("测试回城", rounds = 4) })
        for ((label, steps) in listOf("启动校准" to launchSteps, "convergeToTown" to convergeSteps)) {
            val tpls = referencedTemplates(steps)
            assertTrue("$label 应含万能返回模板", "muffin/btn_back_universal.png" in tpls)
            assertTrue("$label 应含延迟未开箱弹窗检测", "muffin/panel_chest_popup.png" in tpls)
            assertTrue("$label 应含直接离队检测", "muffin/btn_likai_duiwu.png" in tpls)
            assertTrue("$label 应含通用「正在组」气泡离队兜底", "muffin/icon_team_bubble_universal.png" in tpls)
            assertTrue("$label 应含副本战斗「队伍」旗标离队兜底", "muffin/btn_battle_team.png" in tpls)
            assertTrue("$label 应含浅色离线奖励结算卡模板", "muffin/popup_offline_modal.png" in tpls)
            assertTrue(
                "$label 应含暗遮罩「点击空白」OCR 通用关闭兜底",
                steps.any { it is IfTextExistsStep && it.query == "点击空白" }
            )
            assertTrue(
                "$label 应含背景无关的 OCR「队伍」兜底（兼容梦魇暗背景）",
                steps.any { it is IfTextExistsStep && it.query == "队伍" }
            )
            assertTrue("$label 应含组队气泡离队兜底", "muffin/icon_team_bubble.png" in tpls)
            assertTrue("$label 应含共享书本界面收敛", "muffin/panel_book_open.png" in tpls)
            assertTrue("$label 应含旅行活动底栏收敛", "muffin/panel_activity_hub.png" in tpls)
            assertTrue(
                "$label 万能返回模板阈值应为 0.90 且不加亮蓝门控（防暗遮罩误拦截）",
                steps.any { it is IfExistsStep && it.templateName == "muffin/btn_back_universal.png" && it.threshold == 0.90 }
            )
            assertFalse(
                "$label 万能返回不得再被 BACK_PILL_BLUE 门控误拦截暗遮罩",
                steps.any { it is IfColorExistsStep && it.color == TaskNav.BACK_PILL_BLUE }
            )
            assertTrue(
                "$label 非主城终极兜底应点击左下角返回/空白 (88, 1205)",
                steps.any { it is IfNotExistsStep && it.templateName == "muffin/tab_adventure.png" } &&
                    steps.any { it is TapStep && it.x == 88f && it.y == 1205f }
            )
            assertTrue(
                "$label 应包含未知暗遮罩弹窗兜底（暖白底色缺失时点外缘暗区 (690,600)/(360,1100) 安全关窗）",
                steps.any { it is IfColorExistsStep && it.negate && it.color == TaskNav.TOWN_TAB_CREAM && it.tolerance == 28 } &&
                    steps.any { it is TapStep && it.x == 690f && it.y == 600f } &&
                    steps.any { it is TapStep && it.x == 360f && it.y == 1100f }
            )
            val gateSteps = steps.filterIsInstance<IfTextMatchGateStep>()
            assertTrue(
                "$label 退出确认确定按钮前必须经白名单+黑名单安全文案门控",
                gateSteps.any {
                    "宝箱尚未开启" in it.includeKeywords &&
                        "离开当前队伍" in it.includeKeywords &&
                        "离开队伍" in it.includeKeywords &&
                        "购买" in it.excludeKeywords &&
                        "星钻" in it.excludeKeywords
                }
            )
        }
        assertTrue(
            "启动校准退出托管前应包含 OCR 组队气泡兜底（防特效半透明漏检）",
            launchSteps.any { it is IfTextExistsStep && it.query == "正在组队" }
        )

        // 模块入口必须同时校验 tab_adventure.png、暖白高亮色相、且无通用组队气泡
        val entrySteps = flatten(script { withTownEntry("测试模块") { log("entered") } })
        assertTrue(
            "withTownEntry 必须叠加暖白高亮色相门控 TOWN_TAB_CREAM",
            entrySteps.any { it is IfColorExistsStep && it.color == TaskNav.TOWN_TAB_CREAM && it.tolerance == 28 }
        )
        assertTrue(
            "withTownEntry 必须拦截右侧「正在组」气泡",
            entrySteps.any { it is IfNotExistsStep && it.templateName == "muffin/icon_team_bubble_universal.png" }
        )
        assertTrue(
            "withTownEntry 必须拦截副本战斗「队伍」旗标并校验单人主城正锚 btn_tuoguan",
            entrySteps.any { it is IfNotExistsStep && it.templateName == "muffin/btn_battle_team.png" } &&
                entrySteps.any { it is IfExistsStep && it.templateName == "muffin/btn_tuoguan.png" }
        )
    }

    @Test
    fun starPathUpgrade_gatesOnConfigAndColorGate() {
        assertTrue("星途强化默认开启", MuffinConfig().doStarPathUpgrade)
        val disabled = flatten(script { runStarPathUpgrade(MuffinConfig(doStarPathUpgrade = false)) })
        assertTrue("关闭星途强化不应产生任何步骤", disabled.isEmpty())

        val enabled = flatten(script { runStarPathUpgrade(MuffinConfig(doStarPathUpgrade = true)) })
        val tpls = referencedTemplates(enabled)
        assertTrue("应包含旅人页稚星道途入口模板", StarPathTasks.TPL_ENTRY in tpls)
        assertTrue("应包含启明页签锚点模板", StarPathTasks.TPL_PANEL in tpls)
        assertTrue("应包含弹窗最大按钮模板", StarPathTasks.TPL_MAX_BTN in tpls)

        // 校验 6 个星位严格按「从左到右、从上到下」顺序出现
        val slotCoords = StarPathTasks.SLOTS.map { it.x.toFloat() to it.y.toFloat() }
        assertEquals(
            listOf(82f to 402f, 638f to 402f, 82f to 580f, 638f to 580f, 82f to 757f, 638f to 757f),
            slotCoords
        )
        val slotTapIndices = slotCoords.map { (x, y) ->
            enabled.indexOfFirst { it is TapStep && it.x == x && it.y == y }
        }
        assertTrue("6 个星位点击必须全部存在", slotTapIndices.all { it >= 0 })
        assertEquals("6 个星位点击必须按从左到右、从上到下严格递增", slotTapIndices.sorted(), slotTapIndices)

        // 灰度无法区分蓝/灰升级钮，必须叠加 0xFF6C92C2 tol=25 颜色门控
        assertEquals(
            "每个星位最大与升级前后均应受亮蓝门控（6×2=12）",
            12,
            enabled.count {
                it is IfColorExistsStep &&
                    it.color == StarPathTasks.UPGRADE_ACTIVE_BLUE &&
                    it.tolerance == StarPathTasks.UPGRADE_BLUE_TOLERANCE
            }
        )
        // 验证先点最大再点升级
        val idxMax = enabled.indexOfFirst { it is TapStep && it.x == 544f && it.y == 934f }
        val idxUpgrade = enabled.indexOfFirst { it is TapStep && it.x == 360f && it.y == 992f }
        val idxClose = enabled.indexOfFirst { it is TapStep && it.x == 360f && it.y == 120f }
        assertTrue(
            "必须先点最大(544,934)再点升级(360,992)再关弹窗(360,120)",
            idxMax in 0 until idxUpgrade && idxUpgrade < idxClose
        )
        assertTrue("退出应点击左下返回(88,1205)", enabled.any { it is TapStep && it.x == 88f && it.y == 1205f })
    }

    @Test
    fun pureWorkMode_skipsAntiDisturbFixesChatCoordsAndEntersWorkLoop() {
        val pureCfg = MuffinConfig(
            autoHosting = true,
            autoAcceptInvite = true,
            doEndBattleShout = true,
            doShout = true,
            shoutPrefix = "aaa",
            shoutJob = "剑士",
            shoutRole = "输出",
            shoutText = "bbb",
            doEnterDungeonShout = true,
            enterShoutMode = 4,
            enterShoutLine1 = "进1",
            enterShoutLine2 = "进2",
            enterShoutLine3 = "",
            enterShoutLine4 = "",
            doElong = false,
            doMijing = false,
            doGuildWatering = false,
            doGuildServiceBuy = false,
            doGuildQuests = false,
            doGuildHamsterBall = false,
            doGuildWishWall = false,
            doGuildInvestigation = false,
            doResource = false,
            doCatOven = false,
            doHamsterShop = false,
            doEquip = false,
            doEquipRefine = false,
            doEquipMelt = false,
            doMonthSignin = false,
            doHandbookClaim = false,
            doHandbookWeekly = false,
            doMonthCard = false,
            doFreeGift = false,
            doStarCompanion = false,
            doPetEnhance = false,
            doActiveSkillCast = false,
            doSkillResetUpgrade = false,
            doStarPathUpgrade = false,
            doTreasureLake = false,
            doPaperPlane = false,
            doShiGuangQiLv = false,
            doTeamManager = false
        )
        assertTrue("全日常关且打工开时应进入纯打工模式", WorkLoopTasks.isPureWorkMode(pureCfg))
        assertEquals("aaa 剑士输出 bbb", ShoutTasks.buildWorkShoutMessage(pureCfg))
        assertEquals(listOf("进1", "进2"), WorkLoopTasks.resolveEnterShoutLines(pureCfg))

        val steps = flatten(SampleScripts.muffinDailyV3(pureCfg))
        assertFalse(
            "纯打工模式禁止在开局把接受邀请切换为拒绝",
            steps.any { it is LogStep && "切换拒绝邀请" in it.message }
        )
        assertTrue(
            "纯打工模式必须先确认开启接受邀请与系统托管",
            steps.any { it is IfExistsStep && it.templateName == "muffin/toggle_jieshou_off.png" } &&
                steps.any { it is FindImageStep && it.action.templateName == "muffin/btn_kaishi_tuoguan.png" }
        )
        assertTrue("纯打工模式必须进入 WorkLoopStep 持续监听", steps.any { it is WorkLoopStep })
        val tpls = referencedTemplates(steps)
        assertTrue("应包含组队邀请模板", WorkLoopTasks.TPL_TEAM_INVITE in tpls)
        assertTrue("应包含聊天发送蓝钮模板", ShoutTasks.TPL_CHAT_SEND in tpls)
        assertTrue("应包含托管总结弹窗模板", com.yourstudy.fufu.demo.script.tasks.LaunchTasks.TPL_TUOGUAN_SUMMARY in tpls)
        assertTrue("应包含空房等待加入槽位模板", WorkLoopTasks.TPL_EMPTY_SLOT in tpls)
        assertTrue("应包含战斗结算一键全赞模板", WorkLoopTasks.TPL_LIKE_ALL in tpls)
        assertTrue(
            "一键全赞必须叠加亮橙颜色门控并在点赞后点击下方空白处 (360,1165) 提前退出结算",
            steps.any { it is IfColorExistsStep && it.color == WorkLoopTasks.LIKE_ALL_ORANGE && it.tolerance == WorkLoopTasks.LIKE_ALL_ORANGE_TOLERANCE } &&
                steps.any { it is TapStep && it.x == 360f && it.y == 1165f }
        )
        assertTrue("应包含空房离开队伍按钮检查", "muffin/btn_likai_duiwu.png" in tpls)
        assertTrue(
            "空房离队必须叠加房主「开始匹配」亮蓝门控（防 6 人恶龙半满房误退）",
            steps.any { it is IfColorExistsStep && it.color == WorkLoopTasks.MATCH_ACTIVE_BLUE && it.tolerance == WorkLoopTasks.MATCH_BLUE_TOLERANCE }
        )
        assertTrue("应包含主城正在组队 1/4 气泡检查", steps.any { it is IfTextExistsStep && it.query == "1/4" })
        assertTrue(
            "副本大厅兜底应检测万能返回模板 btn_back_universal 并点击 (88,1205)",
            "muffin/btn_back_universal.png" in tpls &&
                steps.any { it is TapStep && it.x == 88f && it.y == 1205f }
        )
        assertTrue(
            "进本喊话必须走通用底部快捷输入框 (121,1117) 并点确定 (616,1216) 直接发送",
            steps.any { it is TapStep && it.x == 121f && it.y == 1117f } &&
                steps.any { it is TapStep && it.x == 616f && it.y == 1216f }
        )
        assertTrue(
            "托管总结弹窗应点击橙色确定按钮 (360,830)",
            steps.any { it is TapStep && it.x == 360f && it.y == 830f }
        )
        assertTrue(
            "聊天发送必须兼容两档实测底栏高度 (1173 / 1209)、世界页签 (202,90) 并动态点击发送蓝钮",
            steps.any { it is TapStep && it.x == 202f && it.y == 90f } &&
                steps.any { it is TapStep && it.x == 283f && it.y == 1173f } &&
                steps.any { it is TapStep && it.x == 283f && it.y == 1209f } &&
                steps.any { it is FindImageStep && it.action.templateName == ShoutTasks.TPL_CHAT_SEND }
        )
        assertTrue(
            "自动同意必须叠加蓝钮门控并点击 (613,663)",
            steps.any { it is IfColorExistsStep && it.color == WorkLoopTasks.AGREE_BLUE && it.tolerance == WorkLoopTasks.AGREE_BLUE_TOLERANCE } &&
                steps.any { it is TapStep && it.x == 613f && it.y == 663f }
        )
    }

    @Test
    fun shiGuangQiLv_gatesOnConfigRedDotAndFreeTrack() {
        assertTrue("拾光奇旅默认开启", MuffinConfig().doShiGuangQiLv)
        val disabled = flatten(script { runShiGuangQiLv(MuffinConfig(doShiGuangQiLv = false)) })
        assertFalse(
            "关闭拾光奇旅不应包含入口模板",
            ShiGuangQiLvTasks.TPL_CAMP_ICON in referencedTemplates(disabled)
        )

        val enabled = flatten(script { runShiGuangQiLv(MuffinConfig(doShiGuangQiLv = true)) })
        val tpls = referencedTemplates(enabled)
        assertTrue("应包含营地拾光奇旅入口模板", ShiGuangQiLvTasks.TPL_CAMP_ICON in tpls)
        assertTrue("应包含拾光奇旅面板栏头模板", ShiGuangQiLvTasks.TPL_PANEL in tpls)
        assertTrue("应包含右上哑铃经验图标模板", ShiGuangQiLvTasks.TPL_EXP_ICON in tpls)
        assertTrue("应包含一键领取按钮模板", ShiGuangQiLvTasks.TPL_CLAIM_ALL in tpls)
        assertTrue("应包含营地页签锚点门控", "muffin/icon_camp_activity.png" in tpls)

        assertEquals(
            "右上经验与左下免费轨一键领取均须叠加红点 0xFFF56042 tol=25 门控",
            2,
            enabled.count {
                it is IfColorExistsStep &&
                    it.color == ShiGuangQiLvTasks.DOT_RED &&
                    it.tolerance == ShiGuangQiLvTasks.DOT_TOLERANCE
            }
        )
        val idxExp = enabled.indexOfFirst { it is FindImageStep && it.action.templateName == ShiGuangQiLvTasks.TPL_EXP_ICON }
        val idxClaim = enabled.indexOfFirst {
            it is TapStep && it.x == ShiGuangQiLvTasks.CLAIM_BTN_X.toFloat() && it.y == ShiGuangQiLvTasks.CLAIM_BTN_Y.toFloat()
        }
        val idxBack = enabled.indexOfLast {
            it is TapStep && it.x == ShiGuangQiLvTasks.BACK_BTN_X.toFloat() && it.y == ShiGuangQiLvTasks.BACK_BTN_Y.toFloat()
        }
        assertTrue(
            "应先领右上经验再点左侧一键领取(248,1129)最后返回(88,1205)",
            idxExp in 0 until idxClaim && idxClaim < idxBack
        )
        assertTrue("左下领取点击坐标必须严格位于左侧免费轨 (x <= 365)", ShiGuangQiLvTasks.CLAIM_BTN_X <= 365)
        assertTrue("右侧黄色激活区不得被任何点击命中", enabled.none { it is TapStep && it.x >= 380f && it.y in 1080f..1175f })
        assertTrue("右上黄色激活圆钮不得被经验 ROI 覆盖", ShiGuangQiLvTasks.expIconRoi.top >= 256f / 1280f)
    }

    @Test
    fun teamManager_gatesOnGreenChecksOrangeDotsAndEarlyEndSkip() {
        assertTrue("战队经理默认开启", MuffinConfig().doTeamManager)
        val disabled = flatten(script { runTeamManager(MuffinConfig(doTeamManager = false)) })
        assertFalse(
            "关闭战队经理不应包含入口模板",
            TeamManagerTasks.TPL_TOWN_ICON in referencedTemplates(disabled)
        )

        val enabled = flatten(script { runTeamManager(MuffinConfig(doTeamManager = true)) })
        val tpls = referencedTemplates(enabled)
        assertTrue("应包含主城战队经理入口模板", TeamManagerTasks.TPL_TOWN_ICON in tpls)
        assertTrue("应包含对局奖励主页锚点模板", TeamManagerTasks.TPL_PANEL in tpls)
        assertTrue("应包含开始匹配按钮模板", TeamManagerTasks.TPL_START_MATCH in tpls)
        assertTrue("应包含比赛结束提前返回模板", TeamManagerTasks.TPL_END_SCREEN in tpls)
        assertTrue("应包含 OCR 入口兜底", enabled.any { it is IfTextExistsStep && it.query == "战队经理" })

        val missingChecks = enabled.filterIsInstance<IfAnyColorMissingStep>()
        assertEquals("应以 5 档绿勾作为继续匹配门控", 1, missingChecks.size)
        assertEquals(5, missingChecks.first().checks.size)
        assertTrue(missingChecks.first().checks.all { it.color == TeamManagerTasks.GREEN_CHECK })

        // 验证匹配等待（主页消失）与比赛等待（主页重现 + 比赛结束提前跳过）
        val polls = enabled.filterIsInstance<WaitForImagePollStep>()
        assertTrue("应有等待主页消失（排队进图）轮询", polls.any { it.negate && it.templateName == TeamManagerTasks.TPL_PANEL })
        assertTrue(
            "应有等待比赛结束并返回主页轮询（最长 >= 240s 覆盖 4 分钟必结束）",
            polls.any { !it.negate && it.templateName == TeamManagerTasks.TPL_PANEL && it.timeoutMs >= 240_000L }
        )

        // 验证领奖顺序：对局奖励循环 → 上方驯兽师总分奖励 → 返回(88,1205)
        val idxLoop = enabled.indexOfFirst { it is LoopStep && it.times == TeamManagerTasks.MAX_MATCH_ROUNDS }
        val idxTopClaim = enabled.indexOfFirst { it is TapStep && it.y == TeamManagerTasks.TOP_REWARD_Y.toFloat() }
        val idxBack = enabled.indexOfLast {
            it is TapStep && it.x == TeamManagerTasks.BACK_BTN_X.toFloat() && it.y == TeamManagerTasks.BACK_BTN_Y.toFloat()
        }
        assertTrue("应先完成每日对局循环，再领上方驯兽师总分奖励，最后返回主城", idxLoop in 0 until idxTopClaim && idxTopClaim < idxBack)
        assertEquals(
            "5 档每日 + 5 档复扫 + 5 档驯兽师总分均须经橙黄圆点门控 (15)",
            15,
            enabled.count { it is IfColorExistsStep && it.color == TeamManagerTasks.CLAIM_DOT_ORANGE }
        )
    }

    @Test
    fun antiDisturbAndRestore_guardProfileRetryAgainstDimmedGuildIcon() {
        val restore = flatten(script { runRestoreWorkMode(MuffinConfig(autoHosting = false)) })
        assertTrue(
            "补点玩家信息 (52,70) 必须被 ifNotExists(btn_profile_settings.png) 包裹，防止暗遮罩下 icon_guild 误命中导致把已打开的玩家信息关掉",
            restore.any {
                it is IfNotExistsStep &&
                    it.templateName == "muffin/btn_profile_settings.png" &&
                    flattenSteps(it.inner.steps).any { s -> s is IfExistsStep && s.templateName == "muffin/icon_guild.png" }
            }
        )
    }
}
