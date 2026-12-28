package com.yourstudy.fufu.demo.script

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.script.tasks.ActivityTasks.runActivityHubClaims
import com.yourstudy.fufu.demo.script.tasks.ActivityTasks.runStarCompanion
import com.yourstudy.fufu.demo.script.tasks.BattleTasks.runDragonDaily
import com.yourstudy.fufu.demo.script.tasks.BattleTasks.runDungeonDaily
import com.yourstudy.fufu.demo.script.tasks.DailyTasks.returnToTown
import com.yourstudy.fufu.demo.script.tasks.DailyTasks.runCatOven
import com.yourstudy.fufu.demo.script.tasks.DailyTasks.runEquipMelt
import com.yourstudy.fufu.demo.script.tasks.DailyTasks.runEquipRefine
import com.yourstudy.fufu.demo.script.tasks.DailyTasks.runEquipUpgrade
import com.yourstudy.fufu.demo.script.tasks.DailyTasks.runHamsterShop
import com.yourstudy.fufu.demo.script.tasks.DailyTasks.runHandbookDailyClaim
import com.yourstudy.fufu.demo.script.tasks.DailyTasks.runResourceDaily
import com.yourstudy.fufu.demo.script.tasks.GuildTasks.runGuildDailyGroup
import com.yourstudy.fufu.demo.script.tasks.LaunchTasks.runAntiDisturb
import com.yourstudy.fufu.demo.script.tasks.LaunchTasks.runLaunchAndHosting
import com.yourstudy.fufu.demo.script.tasks.LaunchTasks.runLaunchToTown
import com.yourstudy.fufu.demo.script.tasks.LaunchTasks.runRestoreWorkMode
import com.yourstudy.fufu.demo.script.tasks.PaperPlaneTasks.runPaperPlane
import com.yourstudy.fufu.demo.script.tasks.PetTasks.runPetEnhance
import com.yourstudy.fufu.demo.script.tasks.ShiGuangQiLvTasks.runShiGuangQiLv
import com.yourstudy.fufu.demo.script.tasks.ShoutTasks.runWorldShout
import com.yourstudy.fufu.demo.script.tasks.SigninTasks.runMonthSignin
import com.yourstudy.fufu.demo.script.tasks.SkillTasks.runActiveSkillCast
import com.yourstudy.fufu.demo.script.tasks.SkillTasks.runSkillResetUpgrade
import com.yourstudy.fufu.demo.script.tasks.StarPathTasks.runStarPathUpgrade
import com.yourstudy.fufu.demo.script.tasks.TeamManagerTasks.runTeamManager
import com.yourstudy.fufu.demo.script.tasks.TreasureTasks.runTreasureLake
import com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.isPureWorkMode
import com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.runPureWorkPrepareAndLoop
import com.yourstudy.fufu.demo.script.tasks.WorkLoopTasks.runWorkLoop

/**
 * 《出发吧麦芬》日常脚本组合根（B4 模块化拆分 + 边界锚定 + 无耦合顺序 + 收尾恢复）。
 * 各段职责位于 script/tasks/，均遵守「主城进 → 主城出」边界契约。
 */
object SampleScripts {

    fun muffinDailyV3(cfg: MuffinConfig = MuffinConfig()): Script = script {
        log("=== 麦芬一键日常 v3.0 ===")
        log(
            "配置: 托管${cfg.autoHosting} / 邀复开${cfg.restoreAcceptInvite}" +
                " / 恶龙${if (cfg.doElong) "${cfg.elongCount}场(匹配=${cfg.doElongMatch})" else "关"}" +
                " / 秘境${if (cfg.doMijing) "${cfg.mijingCount}场" else "关"}" +
                " / 买体力${if (cfg.doMijingStaminaBuy) "${cfg.mijingStaminaBuyCount}" else "关"}" +
                " / 旅团[浇水${cfg.doGuildWatering}/服${cfg.doGuildServiceBuy}/任${cfg.doGuildQuests}/球${cfg.doGuildHamsterBall}(≤${cfg.hamsterBallMaxDiamonds}钻)/愿${cfg.doGuildWishWall}/调${cfg.doGuildInvestigation}]" +
                " / 资源${cfg.doResource} / 烤箱${cfg.doCatOven} / 百货${cfg.doHamsterShop}" +
                " / 拾光${cfg.doShiGuangQiLv}" +
                " / 战队${cfg.doTeamManager}" +
                " / 强洗熔${cfg.doEquip}/${cfg.doEquipRefine}/${cfg.doEquipMelt} / 放技${cfg.doActiveSkillCast} / 星途${cfg.doStarPathUpgrade}" +
                " / 喊话${cfg.doShout}(${cfg.shoutRepeatCount}×${cfg.shoutIntervalSec}s)" +
                " / 打工[同意${cfg.autoAcceptInvite}/回城喊${cfg.doEndBattleShout}/续挂${cfg.continueWorkAfterDaily}/进本喊${cfg.doEnterDungeonShout}/准超${if (cfg.enablePrepTimeout) "${cfg.prepTimeoutSec}s" else "关"}/战超${if (cfg.enableBattleTimeout) "${cfg.battleTimeoutSec}s" else "关"}]"
        )

        // 纯打工模式（未开启任何日常项）：跳过退托管与拒绝邀请，直接开邀请/托管并进入持续监听循环
        if (isPureWorkMode(cfg)) {
            runLaunchToTown(cfg)
            runPureWorkPrepareAndLoop(cfg)
            return@script
        }

        // 1. 启动链与防打扰
        runLaunchAndHosting(cfg)   // 启动链 + 清进城弹窗 + 连续点托管至「开始托管」后再点托管退出
        runAntiDisturb(cfg)        // 防打扰（关闭接受邀请）

        // 2. 战斗组
        runDragonDaily(cfg)        // 恶龙×N（结算计次 + 收尾回主城）
        runDungeonDaily(cfg)       // 秘境×N（结算计次 + 可配置买体力）
        returnToTown()             // 回主界面清理残留结算/延迟宝箱保护

        // 3. 旅团组（浇水 / 服务区 / 旅团任务 / 仓鼠球 / 许愿墙 / 调查队）
        runGuildDailyGroup(cfg)

        // 4. 资源与商店组（麦芬助手收取&购买 → 猫猫烤箱 → 仓鼠百货）
        runResourceDaily(cfg)
        runCatOven(cfg)
        runHamsterShop(cfg)

        // 5. 养成与装备组（装备强化1次 / 洗炼 / 熔炼 / 麦乐兽 / 主动释放技能 / 升级技能 / 星途强化）
        runEquipUpgrade(cfg)
        runEquipRefine(cfg)
        runEquipMelt(cfg)
        runPetEnhance(cfg)
        runActiveSkillCast(cfg)
        runSkillResetUpgrade(cfg)
        runStarPathUpgrade(cfg)

        // 6. 活动与任务领取组（月签到 / 冒险手册 / 活动免费礼包 / 星辰同行 / 宝藏湖 / 纸翼大作战 / 拾光奇旅 / 战队经理）
        runMonthSignin(cfg)
        runHandbookDailyClaim(cfg)
        runActivityHubClaims(cfg)
        runStarCompanion(cfg)
        runTreasureLake(cfg)
        runPaperPlane(cfg)
        runShiGuangQiLv(cfg)
        runTeamManager(cfg)

        // 7. 世界喊话 + 最后固定恢复打工态（重开接受邀请 + 按开关确认开启托管中）
        runWorldShout(cfg)         // 世界频道喊话（含重复与间隔）
        runRestoreWorkMode(cfg)    // 每次结束最后固定重开接受邀请 + 按开关确认开启托管中

        if (cfg.continueWorkAfterDaily) {
            runWorkLoop(cfg)
        }

        log("=== 麦芬日常 v3 完成 ===")
    }
}
