package com.yourstudy.fufu.demo.data.config

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 麦芬日常配置（DataStore 持久化，重启保留；B4 分组整理）
 */
data class MuffinConfig(
    // 打工组（除固定收尾重开接受邀请与自动同意邀请外默认关）
    val autoHosting: Boolean = false,           // 日常完成后开启系统托管（启动时会先确保退出托管）
    val restoreAcceptInvite: Boolean = true,    // 收尾自动重开「接受邀请」，恢复打工状态（固定开）
    val autoAcceptInvite: Boolean = true,       // 检测到「组队邀请」弹窗自动点击同意（前端预留，待接后台循环）
    val continueWorkAfterDaily: Boolean = false,// 日常完成后继续打工循环（前端预留）
    val doShout: Boolean = false,               // 收尾世界喊话开关
    val shoutRepeatCount: Int = 1,              // 喊话重复次数 1-20
    val shoutIntervalSec: Int = 1800,           // 多次喊话间隔（秒，1-86400；建议 >=1800）
    val shoutPrefix: String = "",               // 世界喊话自定义内容（0-25字，拼接职业+职能）
    val shoutJob: String = "剑士",              // 职业：剑士/游侠/法师/刺客/服事
    val shoutRole: String = "输出",             // 职能：输出/坦克/治疗/辅助
    val shoutText: String = "日常打卡完成，祝大家出金！",
    val doEnterDungeonShout: Boolean = false,   // 进本喊话开关（前端预留，待接后台循环）
    val enterShoutMode: Int = 0,                // 0-3 对应第1-4条，4 为顺序轮换
    val enterShoutLine1: String = "麦芬小助手为您服务",
    val enterShoutLine2: String = "麦芬小助手为您服务",
    val enterShoutLine3: String = "麦芬小助手为您服务",
    val enterShoutLine4: String = "麦芬小助手为您服务",
    val doEndBattleShout: Boolean = true,       // 战斗结束回主页后自动发送上方「世界喊话」招人
    val enablePrepTimeout: Boolean = false,     // 准备阶段超时退队（默认关，开启默认 120s）
    val prepTimeoutSec: Int = DEFAULT_TIMEOUT_SEC,
    val enableBattleTimeout: Boolean = false,   // 战斗阶段超时退队（默认关，开启默认 120s，优先读游戏「战斗耗时」）
    val battleTimeoutSec: Int = DEFAULT_TIMEOUT_SEC,
    // 战斗组
    val doElong: Boolean = true,                // 开启恶龙日常
    val elongCount: Int = 3,                    // 恶龙场次 0-3（正常邀请+佣兵流程场次）
    val doElongMatch: Boolean = true,           // 开启恶龙匹配（先额外匹配完成1场，再走正常流程）
    val doMijing: Boolean = true,               // 开启秘境日常
    val mijingCount: Int = 3,                   // 秘境场次 0-3
    val doMijingStaminaBuy: Boolean = true,     // 开启秘境体力购买
    val mijingStaminaBuyCount: Int = 0,         // B3：秘境买体力次数 0-3
    // 日常组
    val doResource: Boolean = true,
    val doCatOven: Boolean = true,              // 猫猫烤箱（每日烘焙1次猫包，耗果木不耗星钻）
    val doHamsterShop: Boolean = true,          // 仓鼠百货快速购买（按玩家先前自选清单一键购买）
    val doEquip: Boolean = true,
    val doEquipRefine: Boolean = true,          // 装备洗炼（最左武器洗炼1次并保留原有）
    val doEquipMelt: Boolean = true,            // 装备熔炼（低阶套装转化）
    val doGuildWatering: Boolean = true,        // B6：旅团浇水（每日免费1次 + 可选付费）
    val guildWaterPaidCount: Int = 0,           // B6：付费浇水次数 0-4（免费次数不计在内）
    val doGuildServiceBuy: Boolean = true,      // 旅团服务区快速购买（按上次自选清单，花旅团树叶）
    val doGuildQuests: Boolean = true,          // 旅团任务与成就领取
    val doGuildHamsterBall: Boolean = true,     // 旅团仓鼠球计划（每日免费推球）
    val hamsterBallMaxDiamonds: Int = 0,        // 仓鼠球顶部礼包购买星钻阈值（<=此值才买，0=仅免费）
    val doGuildWishWall: Boolean = true,        // 旅团许愿墙（领取满愿奖励并自动重选上次所选道具）
    val guildWishItemName: String = "",         // 许愿道具名称（可选，留空则自动记忆/延续当前所选图标）
    val doGuildInvestigation: Boolean = true,   // 旅团调查队（有秘钥时镜像组队清钥匙，默认开）
    val doMonthSignin: Boolean = true,          // B6：月签到（营地旅行活动）每日签到
    val claimMonthSigninMilestone: Boolean = true, // B6：签到里程碑箱有红点时领取
    val doHandbookClaim: Boolean = true,        // B6：冒险手册每日任务领取（已完成行）
    val doHandbookWeekly: Boolean = true,       // 冒险手册每周任务领取
    val doTreasureLake: Boolean = true,         // B6：宝藏湖收物进度领取 + 充磁收集
    val doPaperPlane: Boolean = true,           // B6：纸翼大作战积分里程碑一键领取
    val doShiGuangQiLv: Boolean = true,         // 营地拾光奇旅（基础日程免费轨 + 右上经验红点领取）
    val doTeamManager: Boolean = true,          // 主城麦乐兽战队经理（自动匹配→提前跳过结算→领每日与总分奖励）
    val doMonthCard: Boolean = false,           // B6：月月卡每日领取（未激活自动跳过，默认关）
    val doFreeGift: Boolean = true,             // B6：活动中心免费礼包（免费星钻）
    val doStarCompanion: Boolean = true,        // B6：星辰同行免费轨一键领取（绝不点付费解锁）
    val doPetEnhance: Boolean = true,           // B6：麦乐兽强化（左宠固定点按，升1级×2，耗金币材料）
    val doActiveSkillCast: Boolean = true,      // 主动释放技能（切手动→等20s→连点技能10s→切回自动）
    val doSkillResetUpgrade: Boolean = true,    // B6：升级技能（固定点击重置左上技能再回升）
    val doStarPathUpgrade: Boolean = true,      // 星途强化（稚星道途6星位依次最大升级，耗金币星材）
    val autoDaily: Boolean = false,             // D5：每天 05:30 自动跑
    // 其他组
    val enableDetailedLog: Boolean = true,      // B4：控制 DEBUG 详细日志展示与保留
    val autoCheckUpdate: Boolean = false,       // 启动时自动检查 GitHub 更新与资源补丁（默认关）
    val githubMirrorPrefix: String = "",        // 可选 GitHub HTTPS 下载加速前缀（留空直连）
) {
    companion object {
        const val MIN_SHOUT_INTERVAL_SEC = 1
        const val MAX_SHOUT_INTERVAL_SEC = 86400
        const val MIN_SHOUT_REPEAT = 1
        const val MAX_SHOUT_REPEAT = 20
        const val MAX_WORK_SHOUT_LEN = 25
        const val MIN_TIMEOUT_SEC = 10
        const val MAX_TIMEOUT_SEC = 3600
        const val DEFAULT_TIMEOUT_SEC = 120

        val SHOUT_JOBS = listOf("剑士", "游侠", "法师", "刺客", "服事")
        val SHOUT_ROLES = listOf("输出", "坦克", "治疗", "辅助")
        val ENTER_SHOUT_MODES = listOf("第1条", "第2条", "第3条", "第4条", "轮换")

        fun sanitize(c: MuffinConfig): MuffinConfig = c.copy(
            elongCount = c.elongCount.coerceIn(0, 3),
            mijingCount = c.mijingCount.coerceIn(0, 3),
            mijingStaminaBuyCount = c.mijingStaminaBuyCount.coerceIn(0, 3),
            guildWaterPaidCount = c.guildWaterPaidCount.coerceIn(0, 4),
            hamsterBallMaxDiamonds = c.hamsterBallMaxDiamonds.coerceIn(0, 2000),
            shoutRepeatCount = c.shoutRepeatCount.coerceIn(MIN_SHOUT_REPEAT, MAX_SHOUT_REPEAT),
            shoutIntervalSec = c.shoutIntervalSec.coerceIn(MIN_SHOUT_INTERVAL_SEC, MAX_SHOUT_INTERVAL_SEC),
            shoutPrefix = c.shoutPrefix.take(MAX_WORK_SHOUT_LEN),
            shoutJob = if (c.shoutJob in SHOUT_JOBS) c.shoutJob else SHOUT_JOBS.first(),
            shoutRole = if (c.shoutRole in SHOUT_ROLES) c.shoutRole else SHOUT_ROLES.first(),
            enterShoutMode = c.enterShoutMode.coerceIn(0, ENTER_SHOUT_MODES.lastIndex),
            enterShoutLine1 = c.enterShoutLine1.take(MAX_WORK_SHOUT_LEN),
            enterShoutLine2 = c.enterShoutLine2.take(MAX_WORK_SHOUT_LEN),
            enterShoutLine3 = c.enterShoutLine3.take(MAX_WORK_SHOUT_LEN),
            enterShoutLine4 = c.enterShoutLine4.take(MAX_WORK_SHOUT_LEN),
            prepTimeoutSec = c.prepTimeoutSec.coerceIn(MIN_TIMEOUT_SEC, MAX_TIMEOUT_SEC),
            battleTimeoutSec = c.battleTimeoutSec.coerceIn(MIN_TIMEOUT_SEC, MAX_TIMEOUT_SEC),
            githubMirrorPrefix = c.githubMirrorPrefix.trim().take(200)
        )
    }
}

private val Context.dataStore by preferencesDataStore(name = "muffin_config")

class MuffinConfigRepo(private val context: Context) {
    private object K {
        val autoHosting = booleanPreferencesKey("auto_hosting")
        val restoreAcceptInvite = booleanPreferencesKey("restore_accept_invite")
        val autoAcceptInvite = booleanPreferencesKey("auto_accept_invite")
        val continueWorkAfterDaily = booleanPreferencesKey("continue_work_after_daily")
        val doElong = booleanPreferencesKey("do_elong")
        val elong = intPreferencesKey("elong_count")
        val doElongMatch = booleanPreferencesKey("do_elong_match")
        val doMijing = booleanPreferencesKey("do_mijing")
        val mijing = intPreferencesKey("mijing_count")
        val doMijingStaminaBuy = booleanPreferencesKey("do_mijing_stamina_buy")
        val mijingStamina = intPreferencesKey("mijing_stamina_buy_count")
        val res = booleanPreferencesKey("do_resource")
        val doCatOven = booleanPreferencesKey("do_cat_oven")
        val doHamsterShop = booleanPreferencesKey("do_hamster_shop")
        val equip = booleanPreferencesKey("do_equip")
        val doEquipRefine = booleanPreferencesKey("do_equip_refine")
        val doEquipMelt = booleanPreferencesKey("do_equip_melt")
        val doGuildWatering = booleanPreferencesKey("do_guild_watering")
        val guildWaterPaidCount = intPreferencesKey("guild_water_paid_count")
        val doGuildServiceBuy = booleanPreferencesKey("do_guild_service_buy")
        val doGuildQuests = booleanPreferencesKey("do_guild_quests")
        val doGuildHamsterBall = booleanPreferencesKey("do_guild_hamster_ball")
        val hamsterBallMaxDiamonds = intPreferencesKey("hamster_ball_max_diamonds")
        val doGuildWishWall = booleanPreferencesKey("do_guild_wish_wall")
        val guildWishItemName = stringPreferencesKey("guild_wish_item_name")
        val doGuildInvestigation = booleanPreferencesKey("do_guild_investigation")
        val doMonthSignin = booleanPreferencesKey("do_month_signin")
        val claimMonthSigninMilestone = booleanPreferencesKey("claim_month_signin_milestone")
        val doHandbookClaim = booleanPreferencesKey("do_handbook_claim")
        val doHandbookWeekly = booleanPreferencesKey("do_handbook_weekly")
        val doTreasureLake = booleanPreferencesKey("do_treasure_lake")
        val doPaperPlane = booleanPreferencesKey("do_paper_plane")
        val doShiGuangQiLv = booleanPreferencesKey("do_shiguang_qilv")
        val doTeamManager = booleanPreferencesKey("do_team_manager")
        val doMonthCard = booleanPreferencesKey("do_month_card")
        val doFreeGift = booleanPreferencesKey("do_free_gift")
        val doStarCompanion = booleanPreferencesKey("do_star_companion")
        val doPetEnhance = booleanPreferencesKey("do_pet_enhance")
        val doActiveSkillCast = booleanPreferencesKey("do_active_skill_cast")
        val doSkillResetUpgrade = booleanPreferencesKey("do_skill_reset_upgrade")
        val doStarPathUpgrade = booleanPreferencesKey("do_star_path_upgrade")
        val shout = booleanPreferencesKey("do_shout")
        val shoutRepeatCount = intPreferencesKey("shout_repeat_count")
        val shoutIntervalSec = intPreferencesKey("shout_interval_sec")
        val shoutPrefix = stringPreferencesKey("shout_prefix")
        val shoutJob = stringPreferencesKey("shout_job")
        val shoutRole = stringPreferencesKey("shout_role")
        val shoutText = stringPreferencesKey("shout_text")
        val doEnterDungeonShout = booleanPreferencesKey("do_enter_dungeon_shout")
        val enterShoutMode = intPreferencesKey("enter_shout_mode")
        val enterShoutLine1 = stringPreferencesKey("enter_shout_line_1")
        val enterShoutLine2 = stringPreferencesKey("enter_shout_line_2")
        val enterShoutLine3 = stringPreferencesKey("enter_shout_line_3")
        val enterShoutLine4 = stringPreferencesKey("enter_shout_line_4")
        val doEndBattleShout = booleanPreferencesKey("do_end_battle_shout")
        val enablePrepTimeout = booleanPreferencesKey("enable_prep_timeout")
        val prepTimeoutSec = intPreferencesKey("prep_timeout_sec")
        val enableBattleTimeout = booleanPreferencesKey("enable_battle_timeout")
        val battleTimeoutSec = intPreferencesKey("battle_timeout_sec")
        val auto = booleanPreferencesKey("auto_daily")
        val enableDetailedLog = booleanPreferencesKey("enable_detailed_log")
        val autoCheckUpdate = booleanPreferencesKey("auto_check_update")
        val githubMirrorPrefix = stringPreferencesKey("github_mirror_prefix")
    }

    val flow: Flow<MuffinConfig> = context.dataStore.data.map { p ->
        MuffinConfig.sanitize(
            MuffinConfig(
                autoHosting = p[K.autoHosting] ?: false,
                restoreAcceptInvite = p[K.restoreAcceptInvite] ?: true,
                autoAcceptInvite = p[K.autoAcceptInvite] ?: true,
                continueWorkAfterDaily = p[K.continueWorkAfterDaily] ?: false,
                doShout = p[K.shout] ?: false,
                shoutRepeatCount = p[K.shoutRepeatCount] ?: 1,
                shoutIntervalSec = p[K.shoutIntervalSec] ?: 1800,
                shoutPrefix = p[K.shoutPrefix] ?: "",
                shoutJob = p[K.shoutJob] ?: MuffinConfig.SHOUT_JOBS.first(),
                shoutRole = p[K.shoutRole] ?: MuffinConfig.SHOUT_ROLES.first(),
                shoutText = p[K.shoutText] ?: "日常打卡完成，祝大家出金！",
                doEnterDungeonShout = p[K.doEnterDungeonShout] ?: false,
                enterShoutMode = p[K.enterShoutMode] ?: 0,
                enterShoutLine1 = p[K.enterShoutLine1] ?: "麦芬小助手为您服务",
                enterShoutLine2 = p[K.enterShoutLine2] ?: "麦芬小助手为您服务",
                enterShoutLine3 = p[K.enterShoutLine3] ?: "麦芬小助手为您服务",
                enterShoutLine4 = p[K.enterShoutLine4] ?: "麦芬小助手为您服务",
                doEndBattleShout = p[K.doEndBattleShout] ?: true,
                enablePrepTimeout = p[K.enablePrepTimeout] ?: false,
                prepTimeoutSec = p[K.prepTimeoutSec] ?: MuffinConfig.DEFAULT_TIMEOUT_SEC,
                enableBattleTimeout = p[K.enableBattleTimeout] ?: false,
                battleTimeoutSec = p[K.battleTimeoutSec] ?: MuffinConfig.DEFAULT_TIMEOUT_SEC,
                doElong = p[K.doElong] ?: true,
                elongCount = p[K.elong] ?: 3,
                doElongMatch = p[K.doElongMatch] ?: true,
                doMijing = p[K.doMijing] ?: true,
                mijingCount = p[K.mijing] ?: 3,
                doMijingStaminaBuy = p[K.doMijingStaminaBuy] ?: true,
                mijingStaminaBuyCount = p[K.mijingStamina] ?: 0,
                doResource = p[K.res] ?: true,
                doCatOven = p[K.doCatOven] ?: true,
                doHamsterShop = p[K.doHamsterShop] ?: true,
                doEquip = p[K.equip] ?: true,
                doEquipRefine = p[K.doEquipRefine] ?: true,
                doEquipMelt = p[K.doEquipMelt] ?: true,
                doGuildWatering = p[K.doGuildWatering] ?: true,
                guildWaterPaidCount = p[K.guildWaterPaidCount] ?: 0,
                doGuildServiceBuy = p[K.doGuildServiceBuy] ?: true,
                doGuildQuests = p[K.doGuildQuests] ?: true,
                doGuildHamsterBall = p[K.doGuildHamsterBall] ?: true,
                hamsterBallMaxDiamonds = p[K.hamsterBallMaxDiamonds] ?: 0,
                doGuildWishWall = p[K.doGuildWishWall] ?: true,
                guildWishItemName = p[K.guildWishItemName] ?: "",
                doGuildInvestigation = p[K.doGuildInvestigation] ?: true,
                doMonthSignin = p[K.doMonthSignin] ?: true,
                claimMonthSigninMilestone = p[K.claimMonthSigninMilestone] ?: true,
                doHandbookClaim = p[K.doHandbookClaim] ?: true,
                doHandbookWeekly = p[K.doHandbookWeekly] ?: true,
                doTreasureLake = p[K.doTreasureLake] ?: true,
                doPaperPlane = p[K.doPaperPlane] ?: true,
                doShiGuangQiLv = p[K.doShiGuangQiLv] ?: true,
                doTeamManager = p[K.doTeamManager] ?: true,
                doMonthCard = p[K.doMonthCard] ?: false,
                doFreeGift = p[K.doFreeGift] ?: true,
                doStarCompanion = p[K.doStarCompanion] ?: true,
                doPetEnhance = p[K.doPetEnhance] ?: true,
                doActiveSkillCast = p[K.doActiveSkillCast] ?: true,
                doSkillResetUpgrade = p[K.doSkillResetUpgrade] ?: true,
                doStarPathUpgrade = p[K.doStarPathUpgrade] ?: true,
                autoDaily = p[K.auto] ?: false,
                enableDetailedLog = p[K.enableDetailedLog] ?: true,
                autoCheckUpdate = p[K.autoCheckUpdate] ?: false,
                githubMirrorPrefix = p[K.githubMirrorPrefix] ?: "",
            )
        )
    }

    suspend fun save(c: MuffinConfig) {
        val safe = MuffinConfig.sanitize(c)
        context.dataStore.edit { p ->
            p[K.autoHosting] = safe.autoHosting
            p[K.restoreAcceptInvite] = safe.restoreAcceptInvite
            p[K.autoAcceptInvite] = safe.autoAcceptInvite
            p[K.continueWorkAfterDaily] = safe.continueWorkAfterDaily
            p[K.doElong] = safe.doElong
            p[K.elong] = safe.elongCount
            p[K.doElongMatch] = safe.doElongMatch
            p[K.doMijing] = safe.doMijing
            p[K.mijing] = safe.mijingCount
            p[K.doMijingStaminaBuy] = safe.doMijingStaminaBuy
            p[K.mijingStamina] = safe.mijingStaminaBuyCount
            p[K.res] = safe.doResource
            p[K.doCatOven] = safe.doCatOven
            p[K.doHamsterShop] = safe.doHamsterShop
            p[K.equip] = safe.doEquip
            p[K.doEquipRefine] = safe.doEquipRefine
            p[K.doEquipMelt] = safe.doEquipMelt
            p[K.doGuildWatering] = safe.doGuildWatering
            p[K.guildWaterPaidCount] = safe.guildWaterPaidCount
            p[K.doGuildServiceBuy] = safe.doGuildServiceBuy
            p[K.doGuildQuests] = safe.doGuildQuests
            p[K.doGuildHamsterBall] = safe.doGuildHamsterBall
            p[K.hamsterBallMaxDiamonds] = safe.hamsterBallMaxDiamonds
            p[K.doGuildWishWall] = safe.doGuildWishWall
            p[K.guildWishItemName] = safe.guildWishItemName
            p[K.doGuildInvestigation] = safe.doGuildInvestigation
            p[K.doMonthSignin] = safe.doMonthSignin
            p[K.claimMonthSigninMilestone] = safe.claimMonthSigninMilestone
            p[K.doHandbookClaim] = safe.doHandbookClaim
            p[K.doHandbookWeekly] = safe.doHandbookWeekly
            p[K.doTreasureLake] = safe.doTreasureLake
            p[K.doPaperPlane] = safe.doPaperPlane
            p[K.doShiGuangQiLv] = safe.doShiGuangQiLv
            p[K.doTeamManager] = safe.doTeamManager
            p[K.doMonthCard] = safe.doMonthCard
            p[K.doFreeGift] = safe.doFreeGift
            p[K.doStarCompanion] = safe.doStarCompanion
            p[K.doPetEnhance] = safe.doPetEnhance
            p[K.doActiveSkillCast] = safe.doActiveSkillCast
            p[K.doSkillResetUpgrade] = safe.doSkillResetUpgrade
            p[K.doStarPathUpgrade] = safe.doStarPathUpgrade
            p[K.shout] = safe.doShout
            p[K.shoutRepeatCount] = safe.shoutRepeatCount
            p[K.shoutIntervalSec] = safe.shoutIntervalSec
            p[K.shoutPrefix] = safe.shoutPrefix
            p[K.shoutJob] = safe.shoutJob
            p[K.shoutRole] = safe.shoutRole
            p[K.shoutText] = safe.shoutText
            p[K.doEnterDungeonShout] = safe.doEnterDungeonShout
            p[K.enterShoutMode] = safe.enterShoutMode
            p[K.enterShoutLine1] = safe.enterShoutLine1
            p[K.enterShoutLine2] = safe.enterShoutLine2
            p[K.enterShoutLine3] = safe.enterShoutLine3
            p[K.enterShoutLine4] = safe.enterShoutLine4
            p[K.doEndBattleShout] = safe.doEndBattleShout
            p[K.enablePrepTimeout] = safe.enablePrepTimeout
            p[K.prepTimeoutSec] = safe.prepTimeoutSec
            p[K.enableBattleTimeout] = safe.enableBattleTimeout
            p[K.battleTimeoutSec] = safe.battleTimeoutSec
            p[K.auto] = safe.autoDaily
            p[K.enableDetailedLog] = safe.enableDetailedLog
            p[K.autoCheckUpdate] = safe.autoCheckUpdate
            p[K.githubMirrorPrefix] = safe.githubMirrorPrefix
        }
    }
}
