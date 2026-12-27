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
    // 打工组
    val autoHosting: Boolean = true,            // 日常完成后开启系统托管（启动时会先确保退出托管）
    val restoreAcceptInvite: Boolean = true,    // 收尾自动重开「接受邀请」，恢复打工状态
    val doShout: Boolean = true,                // 收尾世界喊话开关
    val shoutRepeatCount: Int = 1,              // 喊话重复次数 1-20
    val shoutIntervalSec: Int = 1800,           // 多次喊话间隔（秒，1-86400；建议 >=1800）
    val shoutPrefix: String = "",               // 可选喊话前缀（拼接在正文前）
    val shoutText: String = "日常打卡完成，祝大家出金！",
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
    val doHamsterShop: Boolean = false,         // 仓鼠百货快速购买（按玩家先前自选清单一键购买，默认关）
    val doMoyu: Boolean = true,
    val doEquip: Boolean = true,
    val doEquipRefine: Boolean = false,         // 装备洗炼（最左武器洗炼1次并保留原有，默认关）
    val doEquipMelt: Boolean = false,           // 装备熔炼（低阶套装转化，默认关）
    val doGuildWatering: Boolean = true,        // B6：旅团浇水（每日免费1次 + 可选付费）
    val guildWaterPaidCount: Int = 0,           // B6：付费浇水次数 0-4（免费次数不计在内）
    val doGuildServiceBuy: Boolean = false,     // 旅团服务区快速购买（按上次自选清单，花旅团树叶，默认关）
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
    val doMonthCard: Boolean = true,            // B6：月月卡每日领取（未激活自动跳过，绝不购买）
    val doFreeGift: Boolean = true,             // B6：活动中心免费礼包（免费星钻）
    val doStarCompanion: Boolean = true,        // B6：星辰同行免费轨一键领取（绝不点付费解锁）
    val doPetEnhance: Boolean = true,           // B6：麦乐兽强化（左宠固定点按，升1级×2，耗金币材料）
    val doActiveSkillCast: Boolean = true,      // 主动释放技能（切手动→等20s→连点技能10s→切回自动）
    val doSkillResetUpgrade: Boolean = false,   // B6：升级技能（重置无畏再回升，破坏性动作，默认关）
    val doStarPathUpgrade: Boolean = false,     // 星途强化（稚星道途6星位依次最大升级，耗金币星材，默认关）
    val autoDaily: Boolean = false,             // D5：每天 05:30 自动跑
    // 其他组
    val enableDetailedLog: Boolean = true,      // B4：控制 DEBUG 详细日志展示与保留
) {
    companion object {
        const val MIN_SHOUT_INTERVAL_SEC = 1
        const val MAX_SHOUT_INTERVAL_SEC = 86400
        const val MIN_SHOUT_REPEAT = 1
        const val MAX_SHOUT_REPEAT = 20

        fun sanitize(c: MuffinConfig): MuffinConfig = c.copy(
            elongCount = c.elongCount.coerceIn(0, 3),
            mijingCount = c.mijingCount.coerceIn(0, 3),
            mijingStaminaBuyCount = c.mijingStaminaBuyCount.coerceIn(0, 3),
            guildWaterPaidCount = c.guildWaterPaidCount.coerceIn(0, 4),
            hamsterBallMaxDiamonds = c.hamsterBallMaxDiamonds.coerceIn(0, 2000),
            shoutRepeatCount = c.shoutRepeatCount.coerceIn(MIN_SHOUT_REPEAT, MAX_SHOUT_REPEAT),
            shoutIntervalSec = c.shoutIntervalSec.coerceIn(MIN_SHOUT_INTERVAL_SEC, MAX_SHOUT_INTERVAL_SEC)
        )
    }
}

private val Context.dataStore by preferencesDataStore(name = "muffin_config")

class MuffinConfigRepo(private val context: Context) {
    private object K {
        val autoHosting = booleanPreferencesKey("auto_hosting")
        val restoreAcceptInvite = booleanPreferencesKey("restore_accept_invite")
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
        val moyu = booleanPreferencesKey("do_moyu")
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
        val shoutText = stringPreferencesKey("shout_text")
        val auto = booleanPreferencesKey("auto_daily")
        val enableDetailedLog = booleanPreferencesKey("enable_detailed_log")
    }

    val flow: Flow<MuffinConfig> = context.dataStore.data.map { p ->
        MuffinConfig.sanitize(
            MuffinConfig(
                autoHosting = p[K.autoHosting] ?: true,
                restoreAcceptInvite = p[K.restoreAcceptInvite] ?: true,
                doShout = p[K.shout] ?: true,
                shoutRepeatCount = p[K.shoutRepeatCount] ?: 1,
                shoutIntervalSec = p[K.shoutIntervalSec] ?: 1800,
                shoutPrefix = p[K.shoutPrefix] ?: "",
                shoutText = p[K.shoutText] ?: "日常打卡完成，祝大家出金！",
                doElong = p[K.doElong] ?: true,
                elongCount = p[K.elong] ?: 3,
                doElongMatch = p[K.doElongMatch] ?: true,
                doMijing = p[K.doMijing] ?: true,
                mijingCount = p[K.mijing] ?: 3,
                doMijingStaminaBuy = p[K.doMijingStaminaBuy] ?: true,
                mijingStaminaBuyCount = p[K.mijingStamina] ?: 0,
                doResource = p[K.res] ?: true,
                doCatOven = p[K.doCatOven] ?: true,
                doHamsterShop = p[K.doHamsterShop] ?: false,
                doMoyu = p[K.moyu] ?: true,
                doEquip = p[K.equip] ?: true,
                doEquipRefine = p[K.doEquipRefine] ?: false,
                doEquipMelt = p[K.doEquipMelt] ?: false,
                doGuildWatering = p[K.doGuildWatering] ?: true,
                guildWaterPaidCount = p[K.guildWaterPaidCount] ?: 0,
                doGuildServiceBuy = p[K.doGuildServiceBuy] ?: false,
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
                doMonthCard = p[K.doMonthCard] ?: true,
                doFreeGift = p[K.doFreeGift] ?: true,
                doStarCompanion = p[K.doStarCompanion] ?: true,
                doPetEnhance = p[K.doPetEnhance] ?: true,
                doActiveSkillCast = p[K.doActiveSkillCast] ?: true,
                doSkillResetUpgrade = p[K.doSkillResetUpgrade] ?: false,
                doStarPathUpgrade = p[K.doStarPathUpgrade] ?: false,
                autoDaily = p[K.auto] ?: false,
                enableDetailedLog = p[K.enableDetailedLog] ?: true,
            )
        )
    }

    suspend fun save(c: MuffinConfig) {
        val safe = MuffinConfig.sanitize(c)
        context.dataStore.edit { p ->
            p[K.autoHosting] = safe.autoHosting
            p[K.restoreAcceptInvite] = safe.restoreAcceptInvite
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
            p[K.moyu] = safe.doMoyu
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
            p[K.shoutText] = safe.shoutText
            p[K.auto] = safe.autoDaily
            p[K.enableDetailedLog] = safe.enableDetailedLog
        }
    }
}
