package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.LaunchTasks.dismissTownPopups
import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown
import com.yourstudy.fufu.demo.script.tasks.TaskNav.withTownEntry

/**
 * 技能相关日常任务：
 * - [runActiveSkillCast]（默认开）：右下角齿轮切手动 → 等待 20s → 连点右侧战术技能图标 10s → 切回自动。
 * - [runSkillResetUpgrade]（B6，破坏性，默认关）：重置「无畏」技能再用返还材料回升完成升级计数。
 */
object SkillTasks {

    // 720×1280 像素量测：
    // 自动/手动齿轮图标中心 (666,863)，下方标签文字在 x=650..684, y=883..899；
    // 三枚战术技能图标中心分别为 (542,873)、(542,971)、(646,956)。
    private val autoGearTextRoi = RelativeRect.fromBase720(632, 876, 68, 36)

    /** 主动释放战术技能日常（完成「主动释放1次战术技能」每日任务，完成后自动恢复「自动」状态） */
    fun ScriptBuilder.runActiveSkillCast(cfg: MuffinConfig) {
        if (!cfg.doActiveSkillCast) return

        withTownEntry("主动释放技能") {
            log("【主动释放技能】开始（切手动 → 等20s → 连点10s → 恢复自动）")
            dismissTownPopups(actionSleepMs = 600, logActivity = false)
            loop(2) {
                ifTextExists("自动", roi = autoGearTextRoi) {
                    tap(666, 863)
                    log("主动释放技能：点击右下角齿轮切换为手动")
                    sleep(600)
                }
            }
            sleep(20_000L)
            log("主动释放技能：连续点击战术技能图标 10s")
            loop(20) {
                tap(646, 956)
                sleep(500L)
            }
            // 收尾幂等恢复为「自动」模式，避免弹窗吞掉点击把玩家留在手动状态
            loop(2) {
                dismissTownPopups(actionSleepMs = 600, logActivity = false)
                ifTextExists("手动", roi = autoGearTextRoi) {
                    tap(666, 863)
                    log("主动释放技能：恢复为自动模式")
                    sleep(800L)
                }
            }
            log("【主动释放技能】完成")
        }
    }

    fun ScriptBuilder.runSkillResetUpgrade(cfg: MuffinConfig) {
        if (!cfg.doSkillResetUpgrade) return

        withTownEntry("升级技能") {
            log("【升级技能】开始（固定点击重置左上技能后回升）")
            // 跨账号/职业兼容：不做技能名或弹窗图片匹配，按固定坐标依次完成「选技能 → 重置 → 确认 → 确认重置 → 升级」
            loop(2) {
                tap(460, 1200); sleep(900)           // 底部旅人页签（双击幂等防吞）
            }
            sleep(800)
            tap(228, 753); sleep(1500)               // 技能树最左上技能（实测新号为炽渊之凝，旧号为无畏，坐标恒定）
            tap(139, 988); sleep(1200)               // 左下圆形重置钮
            tap(481, 780); sleep(1200)               // 弹窗一「确认」（bbox x386-576/y755-805）
            tap(473, 776); sleep(1200)               // 弹窗二「重置」（bbox x386-561/y751-801）
            log("升级技能：已执行固定点击重置，连点升级回升")
            loop(5) {
                tap(360, 983); sleep(200)            // 升级钮连点（返还提示顺带点掉）
            }
            sleep(1200)
            loop(5) {
                tap(360, 1205); sleep(200)           // 连点冒险页签回主城
            }
            sleep(1000)
            convergeToTown("升级技能-回城", rounds = 2)
            log("【升级技能】完成")
        }
    }
}
