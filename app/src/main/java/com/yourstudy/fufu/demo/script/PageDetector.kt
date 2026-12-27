package com.yourstudy.fufu.demo.script

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.yourstudy.fufu.demo.data.image.GrayFrame
import com.yourstudy.fufu.demo.data.image.MatchResult
import com.yourstudy.fufu.demo.data.image.RecognitionRegistry
import com.yourstudy.fufu.demo.data.image.RecognitionSpec
import com.yourstudy.fufu.demo.data.image.RelativeRect

/** 启动链页面枚举（B1 页面识别，只覆盖启动→主城→托管确认段） */
enum class LaunchPage { POWER_SAVE, HOSTING_POPUP, ANNOUNCE, TITLE, CHAR_SELECT, TOWN, UNKNOWN }

/**
 * 纯检测：对一帧截图依次用锚点规格试探，返回命中的页面。不做动作、不睡眠。
 * 锚点顺序即优先级：弹窗类（省电/托管确认/公告）会叠加在其它页面上，必须先查。
 * 支持从 [RecognitionRegistry] 加载锚点规格并共享单帧 [GrayFrame]，避免同帧 6 次全图灰度化。
 */
class PageDetector(
    private val finder: ImageFinder,
    private val templateLoader: (String) -> Bitmap?,
    private val registry: RecognitionRegistry? = null
) {
    private data class Anchor(
        val id: String,
        val page: LaunchPage,
        val defaultTemplate: String,
        val defaultThreshold: Double,
        val defaultRoi: RelativeRect?
    ) {
        fun resolveSpec(registry: RecognitionRegistry?): RecognitionSpec {
            val fromReg = registry?.get(id)?.toRecognitionSpec()
            return fromReg ?: RecognitionSpec(
                templateName = defaultTemplate,
                threshold = defaultThreshold,
                roi = defaultRoi
            )
        }
    }

    private val anchors = listOf(
        Anchor("page_powersave", LaunchPage.POWER_SAVE, "muffin/page_powersave.png", 0.8, null),
        Anchor("page_hosting_popup", LaunchPage.HOSTING_POPUP, "muffin/popup_tuoguo.png", 0.8, RelativeRect(0.1f, 0.25f, 0.8f, 0.5f)),
        Anchor("page_announce", LaunchPage.ANNOUNCE, "muffin/popup_gonggao.png", 0.8, RelativeRect(0.05f, 0.15f, 0.9f, 0.7f)),
        Anchor("page_title_start", LaunchPage.TITLE, "muffin/btn_title_start.png", 0.8, RelativeRect(0.15f, 0.6f, 0.7f, 0.35f)),
        Anchor("page_char_select", LaunchPage.CHAR_SELECT, "muffin/btn_char_start.png", 0.8, RelativeRect(0.15f, 0.75f, 0.7f, 0.25f)),
        Anchor("page_town", LaunchPage.TOWN, "muffin/tab_adventure.png", 0.8, RelativeRect(0f, 0.85f, 1f, 0.15f))
    )

    fun detect(bitmap: Bitmap): LaunchPage = detect(bitmap, grayFrame = null)

    /**
     * 共享单帧灰度检测：若调用方已构建 [grayFrame] 则直接复用，否则仅在本次检测周期内创建并在 finally 释放。
     */
    fun detect(bitmap: Bitmap, grayFrame: GrayFrame?): LaunchPage {
        val localGray = if (grayFrame == null) finder.openGrayFrame(bitmap) else null
        val sharedGray = grayFrame ?: localGray
        return try {
            for (anchor in anchors) {
                val spec = anchor.resolveSpec(registry)
                val template = templateLoader(spec.templateName) ?: continue
                val hit = finder.findImageMatches(bitmap, template, spec, sharedGray).firstOrNull() ?: continue
                // 灰度 TM_CCOEFF_NORMED 对线性压暗不敏感，且秘境战斗/组队态底栏「冒险」仍高亮（score=0.992–1.000）：
                // 须同时满足四道门控才算真正的单人主城 TOWN：
                // 1) 平均亮度 >= 120（排除暗遮罩弹窗）；
                // 2) 右侧无「正在组」气泡（排除大暴走/恶龙/秘境/调查队挂队态）；
                // 3) 右侧无「队伍」旗标（排除秘境/恶龙副本战斗态，实测正样本 1.000 / 负样本 ≤0.354）；
                // 4) 存在单人主城右侧正锚（btn_tuoguan 0.941–0.996 或 icon_trial_a 0.852–0.977）。
                if (anchor.page == LaunchPage.TOWN) {
                    val luma = sampleMeanLuma(bitmap, hit.rect)
                    val inTeam = hasTemplate(bitmap, sharedGray, TEAM_BUBBLE_UNIVERSAL_TEMPLATE, TEAM_BUBBLE_THRESHOLD, teamBubbleRoi)
                    val inBattle = hasTemplate(bitmap, sharedGray, BATTLE_TEAM_TEMPLATE, BATTLE_TEAM_THRESHOLD, battleTeamRoi)
                    val hasSoloAnchor =
                        hasTemplate(bitmap, sharedGray, TOWN_HOSTING_TEMPLATE, TOWN_HOSTING_THRESHOLD, hostingBtnRoi) ||
                            hasTemplate(bitmap, sharedGray, TOWN_TRIAL_TEMPLATE, TOWN_TRIAL_THRESHOLD, trialIconRoi)
                    if (!isCleanTown(luma, inTeam, inBattle, hasSoloAnchor)) {
                        continue
                    }
                }
                return anchor.page
            }
            LaunchPage.UNKNOWN
        } finally {
            localGray?.release()
        }
    }

    private fun hasTemplate(
        bitmap: Bitmap,
        sharedGray: GrayFrame?,
        templateName: String,
        threshold: Double,
        roi: RelativeRect
    ): Boolean {
        val tpl = templateLoader(templateName) ?: return false
        val spec = RecognitionSpec(templateName = templateName, threshold = threshold, roi = roi)
        return finder.findImageMatches(bitmap, tpl, spec, sharedGray).isNotEmpty()
    }

    /** 按 8×8 网格采样命中框平均 BT.601 亮度（约 64 次像素读取，零 JNI 开销）。 */
    private fun sampleMeanLuma(bitmap: Bitmap, rect: Rect): Double {
        val left = rect.left.coerceIn(0, bitmap.width - 1)
        val top = rect.top.coerceIn(0, bitmap.height - 1)
        val right = (rect.right - 1).coerceIn(left, bitmap.width - 1)
        val bottom = (rect.bottom - 1).coerceIn(top, bitmap.height - 1)
        val grid = 8
        var sum = 0.0
        var count = 0
        for (gy in 0 until grid) {
            val y = if (bottom == top) top else top + (bottom - top) * gy / (grid - 1)
            for (gx in 0 until grid) {
                val x = if (right == left) left else left + (right - left) * gx / (grid - 1)
                val px = bitmap.getPixel(x, y)
                sum += 0.299 * Color.red(px) + 0.587 * Color.green(px) + 0.114 * Color.blue(px)
                count++
            }
        }
        return if (count > 0) sum / count else 0.0
    }

    companion object {
        const val TOWN_MIN_LUMA = 120.0
        const val TEAM_BUBBLE_UNIVERSAL_TEMPLATE = "muffin/icon_team_bubble_universal.png"
        const val TEAM_BUBBLE_THRESHOLD = 0.85
        const val BATTLE_TEAM_TEMPLATE = "muffin/btn_battle_team.png"
        const val BATTLE_TEAM_THRESHOLD = 0.78
        const val TOWN_HOSTING_TEMPLATE = "muffin/btn_tuoguan.png"
        const val TOWN_HOSTING_THRESHOLD = 0.82
        const val TOWN_TRIAL_TEMPLATE = "muffin/icon_trial_a.png"
        const val TOWN_TRIAL_THRESHOLD = 0.78
        val teamBubbleRoi = RelativeRect.fromBase720(560, 460, 160, 280)
        // 严格收紧到右上「队伍」按钮区（y=250..390），排除下方 y=397 同形旗标的「结伴」图标
        val battleTeamRoi = RelativeRect.fromBase720(625, 250, 95, 140)
        val hostingBtnRoi = RelativeRect(0.75f, 0.55f, 0.25f, 0.35f)
        val trialIconRoi = RelativeRect(0.88f, 0.355f, 0.12f, 0.066f)
        fun isTownLuminanceValid(meanLuma: Double): Boolean = meanLuma >= TOWN_MIN_LUMA
        fun isCleanTown(
            meanLuma: Double,
            hasTeamBubble: Boolean,
            hasBattleTeam: Boolean = false,
            hasSoloTownAnchor: Boolean = true
        ): Boolean = isTownLuminanceValid(meanLuma) && !hasTeamBubble && !hasBattleTeam && hasSoloTownAnchor
    }

    /** 按规格在当前帧找一个锚点并返回完整结果（供脚本取命中点点击） */
    fun findAnchor(
        bitmap: Bitmap,
        templateName: String,
        threshold: Double = 0.8,
        roi: RelativeRect? = null,
        grayFrame: GrayFrame? = null
    ): MatchResult? {
        val template = templateLoader(templateName) ?: return null
        val spec = RecognitionSpec(templateName = templateName, threshold = threshold, roi = roi)
        return finder.findImageMatches(bitmap, template, spec, grayFrame).firstOrNull()
    }
}
