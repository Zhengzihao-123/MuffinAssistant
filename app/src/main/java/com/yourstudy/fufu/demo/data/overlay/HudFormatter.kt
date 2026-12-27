package com.yourstudy.fufu.demo.data.overlay

import com.yourstudy.fufu.demo.script.ScriptEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 面向玩家的透明悬浮 HUD 摘要器：
 * 将 ScriptEngine / 各任务模块的底层日志提炼为简短、易懂的进度文案，
 * 过滤坐标、模板文件名、相似度分数、DEBUG 调试参数等技术细节，并对连续重复状态去重。
 */
object HudFormatter {

    private val sectionStartRegex = Regex("""【([^】]+)】开始""")
    private val sectionDoneRegex = Regex("""【([^】]+)】(?:已)?完成""")
    private val sectionSkipRegex = Regex("""【([^】]+)】.*跳过""")
    private val sectionBodyRegex = Regex("""^【([^】]+)】(.+)$""")
    private val parenDetailRegex = Regex("""[（(][^）)]*[）)]""")
    private val techNoiseRegex = Regex("""(score\s*=|threshold\s*=|ROI\s*=|\.png|\.jpg|\[PERF\]|@ \()""", RegexOption.IGNORE_CASE)

    /** 根据真实脚本日志识别当前执行环节，供透明 HUD 顶部单行指示实时切换 */
    fun detectStageLabel(message: String): String? = when {
        "脚本完成" in message || "日常 v3 完成" in message -> "已完成"
        "脚本异常" in message -> "执行异常"
        "脚本已停止" in message -> "已停止"
        "自动打工" in message || "组队邀请" in message -> "自动打工"
        "收尾恢复" in message || "接受邀请" in message -> "收尾恢复"
        "喊话" in message -> "世界喊话"
        "调查队" in message -> "旅团调查队"
        "仓鼠球" in message -> "旅团仓鼠球"
        "许愿墙" in message -> "旅团许愿墙"
        "旅团服务区" in message -> "旅团服务区"
        "旅团任务" in message -> "旅团任务"
        "浇水" in message -> "旅团浇水"
        "纸翼" in message -> "纸翼大作战"
        "星辰同行" in message -> "星辰同行"
        "月月卡" in message -> "月月卡领取"
        "免费礼包" in message -> "免费礼包"
        "月签到" in message -> "月签到"
        "宝藏湖" in message -> "宝藏湖"
        "每周任务" in message -> "每周活跃"
        "冒险手册" in message || "每日任务" in message -> "冒险手册"
        "星途" in message || "稚星道途" in message -> "星途强化"
        "重置" in message && "技能" in message -> "升级技能"
        "战术技能" in message || "主动释放技能" in message -> "释放技能"
        "麦乐兽" in message -> "麦乐兽强化"
        "熔炼" in message -> "装备熔炼"
        "洗炼" in message -> "装备洗炼"
        "猫猫烤箱" in message || "猫包" in message -> "猫猫烤箱"
        "仓鼠百货" in message -> "仓鼠百货"
        "资源" in message || "麦芬助手" in message -> "资源领取"
        "体力" in message -> "秘境体力"
        "秘境" in message -> "秘境之间"
        "恶龙" in message -> "恶龙大通缉"
        "托管" in message || "启动" in message -> "启动准备"
        else -> null
    }

    /** 将单条底层日志转为面向玩家的简洁文案；返回 null 表示该条属于技术细节，不在 HUD 展示 */
    fun summarizeMessage(entry: ScriptEngine.LogEntry): Pair<String, String>? {
        val msg = entry.message.trim()
        if (msg.isEmpty() || entry.type == "DEBUG") return null

        // 纯底层操作 / 参数日志：直接隐藏，避免刷屏
        if (msg.startsWith("点击 (") ||
            msg.startsWith("滑动 (") ||
            msg.startsWith("长按 (") ||
            msg.startsWith("共 ") && msg.endsWith(" 步") ||
            msg.startsWith("循环 ") ||
            msg.startsWith("失败截图") ||
            msg.startsWith("条件不满足") ||
            msg.startsWith("条件满足 (不存在") ||
            msg.startsWith("颜色条件") ||
            "0x-" in msg ||
            msg.startsWith("喊话内容:") ||
            msg.startsWith("配置:") ||
            "[PERF]" in msg ||
            "参数：" in msg ||
            "threshold=" in msg ||
            "ROI=" in msg
        ) {
            return null
        }

        // 脚本生命周期
        if ("脚本开始" in msg) return "INF" to "正在启动日常流程…"
        if ("脚本完成" in msg || "日常 v3 完成" in msg) return "OK" to "全部任务已完成"
        if ("脚本已停止" in msg) return "WRN" to "脚本已停止"
        if ("脚本异常" in msg || "脚本失败" in msg) return "ERR" to "执行异常，请查看详细日志"
        if ("已在运行中" in msg) return "WRN" to "脚本已在运行中"

        // 模板匹配 / 页面识别
        if (msg.startsWith("等待图片") && "成功" in msg) return "OK" to "匹配模板成功…"
        if (msg.startsWith("条件满足 (找到")) return "OK" to "匹配模板成功…"
        if (msg.startsWith("等待图片超时") || msg.startsWith("模板未找到") || msg.startsWith("未找到图片") || msg.startsWith("模板图片未找到")) {
            return "WRN" to "未匹配到目标，继续检测…"
        }
        if (msg.startsWith("等待颜色") && "成功" in msg) return "OK" to "识别界面状态成功"
        if (msg.startsWith("等待颜色超时") || msg.startsWith("未找到颜色")) return "WRN" to "等待界面变化…"
        if (msg.startsWith("已到达页面")) return "OK" to "已进入目标页面"
        if (msg.startsWith("等待页面超时")) return "WRN" to "等待页面加载超时"
        if (msg.startsWith("启动应用:")) return "INF" to "正在启动游戏…"
        if (msg.startsWith("输入文字成功")) return "OK" to "已输入文字内容"
        if (msg.startsWith("输入文字失败")) return "WRN" to "输入文字失败，已跳过"

        // 任务分段标记：【xxx】开始 / 完成 / 跳过
        sectionStartRegex.find(msg)?.let {
            return "INF" to "正在执行${it.groupValues[1]}…"
        }
        sectionDoneRegex.find(msg)?.let {
            return "OK" to "${it.groupValues[1]}已完成"
        }
        sectionSkipRegex.find(msg)?.let {
            return "WRN" to "${it.groupValues[1]}已跳过"
        }
        sectionBodyRegex.find(msg)?.let {
            val sec = it.groupValues[1]
            val body = cleanText(it.groupValues[2])
            if (body.isNotEmpty() && !techNoiseRegex.containsMatchIn(body)) {
                return (if (entry.type == "WARN") "WRN" else "INF") to "${sec}：$body"
            }
            return "INF" to "正在执行${sec}…"
        }

        // 其余含明显技术特征的行过滤掉
        if (techNoiseRegex.containsMatchIn(msg)) return null

        val cleaned = cleanText(msg)
        if (cleaned.isEmpty()) return null
        val lvl = when (entry.type) {
            "ERROR" -> "ERR"
            "WARN" -> "WRN"
            "OK" -> "OK"
            else -> "INF"
        }
        return lvl to cleaned
    }

    /** 构建最近 maxLines 条玩家可读的 HUD 状态行（连续重复文案自动合并更新时间，避免刷屏） */
    fun buildHudLines(
        entries: List<ScriptEngine.LogEntry>,
        maxLines: Int = 4,
        timeFormatter: (Long) -> String = defaultTimeFormatter()
    ): List<FloatingWindowService.HudLine> {
        val out = mutableListOf<FloatingWindowService.HudLine>()
        for (entry in entries) {
            val (lvl, text) = summarizeMessage(entry) ?: continue
            val t = timeFormatter(entry.timestamp)
            val prev = out.lastOrNull()
            if (prev != null && prev.text == text) {
                out[out.lastIndex] = prev.copy(time = t, level = lvl)
            } else {
                out.add(FloatingWindowService.HudLine(time = t, level = lvl, text = text))
            }
        }
        return out.takeLast(maxLines)
    }

    /** 提取当前阶段名（扫描全部非 DEBUG 条目，优先最新命中） */
    fun resolveCurrentStage(entries: List<ScriptEngine.LogEntry>, fallback: String = "启动准备"): String {
        for (entry in entries.asReversed()) {
            if (entry.type == "DEBUG") continue
            val stage = detectStageLabel(entry.message)
            if (stage != null) return stage
        }
        return fallback
    }

    private fun cleanText(raw: String): String {
        var s = raw.replace("===", "").trim()
        s = parenDetailRegex.replace(s, "").trim()
        s = s.replace("：", ": ").trim()
        if (s.length > 18) s = s.take(17) + "…"
        return s
    }

    private fun defaultTimeFormatter(): (Long) -> String {
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        return { ts -> fmt.format(Date(ts)) }
    }
}
