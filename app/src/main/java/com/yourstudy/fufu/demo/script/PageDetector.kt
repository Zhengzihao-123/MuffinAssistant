package com.yourstudy.fufu.demo.script

import android.graphics.Bitmap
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
                if (finder.findImageMatches(bitmap, template, spec, sharedGray).isNotEmpty()) {
                    return anchor.page
                }
            }
            LaunchPage.UNKNOWN
        } finally {
            localGray?.release()
        }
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
