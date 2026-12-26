package com.yourstudy.fufu.demo.script.tasks

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.image.RelativeRect
import com.yourstudy.fufu.demo.script.ScriptBuilder
import com.yourstudy.fufu.demo.script.tasks.TaskNav.convergeToTown
import com.yourstudy.fufu.demo.script.tasks.TaskNav.withTownEntry

/**
 * 麦乐兽强化（B6）：主城门控 → 点底部麦乐兽页签 → 点上方三宠位最左卡 → 「升1级」×2 → 收敛回主城。
 */
object PetTasks {

    private val up1TextRoi = RelativeRect.fromBase720(280, 1010, 180, 90)

    fun ScriptBuilder.runPetEnhance(cfg: MuffinConfig) {
        if (!cfg.doPetEnhance) return

        withTownEntry("麦乐兽强化") {
            log("【麦乐兽强化】开始")
            loop(2) {
                tap(561, 1200); sleep(900)           // 底部麦乐兽页签（双击幂等防吞）
            }
            waitTarget("pet_page_anchor", timeoutMs = 4_000L, intervalMs = 600L, required = false)
            ifTarget("pet_page_anchor") {
                tap(245, 350); sleep(1500)           // 三宠位最左卡（固定坐标，不匹配图片）
                waitTarget("pet_up1_text", timeoutMs = 4_000L, intervalMs = 600L, required = false)
                ifTarget("pet_up1_text") {
                    loop(2) {
                        ifTextExists("升1级", roi = up1TextRoi) {
                            tap(360, 1051)           // 升1级钮（耗金币+材料）
                            log("麦乐兽强化：升1级")
                            sleep(1200)
                        }
                    }
                }
            }
            loop(2) {
                tap(360, 1205); sleep(800)           // 冒险页签回主城
            }
            convergeToTown("麦乐兽强化-回城", rounds = 2)
            log("【麦乐兽强化】完成")
        }
    }
}
