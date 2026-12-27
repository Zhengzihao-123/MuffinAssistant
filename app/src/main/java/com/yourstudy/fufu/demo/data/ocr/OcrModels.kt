package com.yourstudy.fufu.demo.data.ocr

import com.yourstudy.fufu.demo.data.image.RelativeRect

/**
 * 单条 OCR 识别区域（全画幅设备像素坐标，B5）。
 * 中心点已是设备像素，严禁再经 CoordinateMapper 缩放。
 */
data class OcrTextRegion(
    val text: String,
    val rawText: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val centerX: Int = (left + right) / 2,
    val centerY: Int = (top + bottom) / 2,
    val score: Float = 1.0f
) {
    fun toAndroidRect(): android.graphics.Rect = android.graphics.Rect(left, top, right, bottom)
    fun toAndroidCenter(): android.graphics.Point = android.graphics.Point(centerX, centerY)
}

/** 纯 Kotlin 像素矩形（供 JVM 单测验证 ROI 偏移，不依赖 android.graphics.Rect） */
data class OcrBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}

private val INVISIBLE_SPACE_REGEX = Regex("[\\u200B\\uFEFF]")
private val MULTI_SPACE_REGEX = Regex("\\s+")
private val CJK_INNER_SPACE_REGEX = Regex("(?<=[\\u4E00-\\u9FFF])\\s+(?=[\\u4E00-\\u9FFF])")
private val DIGIT_SLASH_SPACE_REGEX = Regex("(?<=\\d)\\s*/\\s*(?=\\d)")

/** 常见游戏 UI / CJK OCR 错字与全角符号规范化映射表 */
val DEFAULT_OCR_REPLACEMENTS: Map<String, String> = mapOf(
    "０" to "0",
    "１" to "1",
    "２" to "2",
    "３" to "3",
    "４" to "4",
    "５" to "5",
    "６" to "6",
    "７" to "7",
    "８" to "8",
    "９" to "9",
    "／" to "/",
    "：" to ":",
    "（" to "(",
    "）" to ")",
    "％" to "%",
    "＋" to "+",
    "－" to "-",
    "＝" to "=",
    "岀" to "出",
    "団" to "团",
    "冐" to "冒",
    "己售" to "已售",
    "售磬" to "售罄",
    "售馨" to "售罄",
    "售磐" to "售罄",
    "重新登陆" to "重新登录",
    "重亲登录" to "重新登录",
    "冒俭" to "冒险",
    "休力" to "体力",
    "秘镜" to "秘境",
    "兔费" to "免费",
    "每曰" to "每日",
    "今曰" to "今日",
    "开后" to "开启",
    "取肖" to "取消",
    "镜象" to "镜像",
    "奖劢" to "奖励",
    "麦芳" to "麦芬",
    "好惑度" to "好感度",
    "领収" to "领取",
    "领职" to "领取",
    "队五" to "队伍",
    "四配" to "匹配",
    "星镄" to "星钻",
    "星站" to "星钻",
    "星砖" to "星钻",
    "限贝" to "限购",
    "限勾" to "限购",
    "巳售" to "已售",
    "重直" to "重置",
    "重罝" to "重置",
    "确队" to "确认",
    "确论" to "确认",
    "确从" to "确认",
    "确人" to "确认",
    "旅団" to "旅团",
    "试练" to "试炼",
    "洗练" to "洗炼",
    "讨代" to "讨伐",
    "体カ" to "体力",
    "挑占" to "挑战",
    "等汲" to "等级"
)

/** 规范化 OCR 文本：去零宽空白、折叠汉字间字距空格、应用错字替换并统一数字斜杠间距 */
fun normalizeOcrText(
    raw: String,
    replacements: Map<String, String> = DEFAULT_OCR_REPLACEMENTS
): String {
    var result = raw
        .replace(INVISIBLE_SPACE_REGEX, "")
        .replace('\u00A0', ' ')
        .replace('\u3000', ' ')
        .replace(MULTI_SPACE_REGEX, " ")
        .trim()
        .replace(CJK_INNER_SPACE_REGEX, "")
    if (result.isEmpty()) return result
    if (replacements.isNotEmpty()) {
        for ((from, to) in replacements.entries.sortedByDescending { it.key.length }) {
            if (from.isNotEmpty() && result.contains(from)) {
                result = result.replace(from, to)
            }
        }
    }
    return result.replace(DIGIT_SLASH_SPACE_REGEX, "/")
}

/** 按与 RelativeRect.toPixels 一致的规则把相对 ROI 转为像素矩形（纯 Kotlin，JVM 可测） */
fun computeRoiBounds(roi: RelativeRect, srcW: Int, srcH: Int): OcrBounds {
    val safeW = srcW.coerceAtLeast(1)
    val safeH = srcH.coerceAtLeast(1)
    val l = (roi.left * safeW).toInt().coerceIn(0, (safeW - 1).coerceAtLeast(0))
    val t = (roi.top * safeH).toInt().coerceIn(0, (safeH - 1).coerceAtLeast(0))
    val r = ((roi.left + roi.width) * safeW).toInt().coerceIn(l + 1, safeW)
    val b = ((roi.top + roi.height) * safeH).toInt().coerceIn(t + 1, safeH)
    return OcrBounds(l, t, r, b)
}

/** 将局部 ROI 内的识别框坐标平移回全画幅设备像素坐标 */
fun translateOcrBounds(
    localLeft: Int,
    localTop: Int,
    localRight: Int,
    localBottom: Int,
    offsetX: Int = 0,
    offsetY: Int = 0
): OcrBounds = OcrBounds(
    left = localLeft + offsetX,
    top = localTop + offsetY,
    right = localRight + offsetX,
    bottom = localBottom + offsetY
)

fun translateOcrBounds(local: OcrBounds, roiOrigin: OcrBounds?): OcrBounds =
    if (roiOrigin == null) {
        local
    } else {
        translateOcrBounds(local.left, local.top, local.right, local.bottom, roiOrigin.left, roiOrigin.top)
    }

fun translateOcrBounds(
    localLeft: Int,
    localTop: Int,
    localRight: Int,
    localBottom: Int,
    roi: RelativeRect?,
    srcW: Int,
    srcH: Int
): OcrBounds {
    val roiOrigin = roi?.let { computeRoiBounds(it, srcW, srcH) }
    return translateOcrBounds(
        localLeft,
        localTop,
        localRight,
        localBottom,
        roiOrigin?.left ?: 0,
        roiOrigin?.top ?: 0
    )
}

/**
 * 从识别区域列表中筛选最佳匹配：
 * - 过滤 NaN / 低于 minScore 的条目
 * - exact=true 要求规范化后全文相等；exact=false 要求包含子串
 * - 按 score 降序选最高分；同分时优先精确匹配、较短文本，最后保持原顺序
 */
fun selectOcrMatch(
    regions: List<OcrTextRegion>,
    query: String,
    exact: Boolean = false,
    minScore: Float = 0f,
    replacements: Map<String, String> = DEFAULT_OCR_REPLACEMENTS
): OcrTextRegion? {
    val normalizedQuery = normalizeOcrText(query, replacements)
    if (normalizedQuery.isEmpty()) return null

    var best: OcrTextRegion? = null
    for (region in regions) {
        if (region.score.isNaN() || region.score < minScore) continue
        val candidateText = normalizeOcrText(region.text, replacements)
        val matched = if (exact) {
            candidateText == normalizedQuery
        } else {
            candidateText.contains(normalizedQuery)
        }
        if (!matched) continue

        if (best == null || isBetterMatch(region, candidateText, best, normalizedQuery, replacements)) {
            best = region
        }
    }
    return best
}

private fun isBetterMatch(
    candidate: OcrTextRegion,
    candidateText: String,
    currentBest: OcrTextRegion,
    normalizedQuery: String,
    replacements: Map<String, String>
): Boolean {
    if (candidate.score != currentBest.score) {
        return candidate.score > currentBest.score
    }
    val currentText = normalizeOcrText(currentBest.text, replacements)
    val candidateExact = candidateText == normalizedQuery
    val currentExact = currentText == normalizedQuery
    if (candidateExact != currentExact) {
        return candidateExact
    }
    if (candidateText.length != currentText.length) {
        return candidateText.length < currentText.length
    }
    return false
}

private val OCR_FRACTION_REGEX = Regex("(\\d+)\\s*/\\s*(\\d+)")
private val OCR_NUMBER_REGEX = Regex("\\d+(?:,\\d{3})*")

/**
 * OCR 识别出的比值/进度条目（如 `38/40` 体力、`2/3` 每日限购），纯 Kotlin，JVM 可测。
 */
data class OcrFraction(
    val current: Int,
    val max: Int,
    val region: OcrTextRegion
)

/**
 * OCR 识别出的整数条目（如 `120` 星钻、`710` 等级），纯 Kotlin，JVM 可测。
 */
data class OcrNumberMatch(
    val value: Int,
    val region: OcrTextRegion
)

/**
 * 从 OCR 区域列表中提取形如 `cur/max` 的分数/比值。
 */
fun extractOcrFractions(
    regions: List<OcrTextRegion>,
    minScore: Float = 0f,
    keyword: String? = null,
    replacements: Map<String, String> = DEFAULT_OCR_REPLACEMENTS
): List<OcrFraction> {
    if (regions.isEmpty()) return emptyList()
    val normalizedKeyword = keyword?.let { normalizeOcrText(it, replacements) }.orEmpty()
    val out = ArrayList<OcrFraction>()
    for (region in regions) {
        if (region.score.isNaN() || region.score < minScore) continue
        val text = normalizeOcrText(region.text, replacements)
        if (text.isEmpty()) continue
        if (normalizedKeyword.isNotEmpty() && !text.contains(normalizedKeyword)) continue

        for (match in OCR_FRACTION_REGEX.findAll(text)) {
            val cur = match.groupValues[1].toIntOrNull() ?: continue
            val maxVal = match.groupValues[2].toIntOrNull() ?: continue
            out.add(OcrFraction(current = cur, max = maxVal, region = region))
        }
    }
    return out
}

/**
 * 从 OCR 区域列表中提取非负整数；指定 [keyword] 时仅匹配包含关键字的行，
 * 同一行若有多个数字则按与关键字的距离由近到远排序。
 */
fun extractOcrNumbers(
    regions: List<OcrTextRegion>,
    keyword: String? = null,
    minScore: Float = 0f,
    replacements: Map<String, String> = DEFAULT_OCR_REPLACEMENTS
): List<OcrNumberMatch> {
    if (regions.isEmpty()) return emptyList()
    val normalizedKeyword = keyword?.let { normalizeOcrText(it, replacements) }.orEmpty()
    val out = ArrayList<OcrNumberMatch>()
    for (region in regions) {
        if (region.score.isNaN() || region.score < minScore) continue
        val text = normalizeOcrText(region.text, replacements)
        if (text.isEmpty()) continue

        val keyIdx = if (normalizedKeyword.isNotEmpty()) {
            val idx = text.indexOf(normalizedKeyword)
            if (idx < 0) continue
            idx
        } else {
            -1
        }

        val lineMatches = ArrayList<Pair<Int, Int>>()
        for (match in OCR_NUMBER_REGEX.findAll(text)) {
            val parsed = match.value.replace(",", "").toIntOrNull() ?: continue
            val dist = if (keyIdx >= 0) {
                val keyCenter = keyIdx + normalizedKeyword.length / 2
                val numCenter = (match.range.first + match.range.last) / 2
                kotlin.math.abs(numCenter - keyCenter)
            } else {
                match.range.first
            }
            lineMatches.add(parsed to dist)
        }
        if (keyIdx >= 0 && lineMatches.size > 1) {
            lineMatches.sortBy { it.second }
        }
        for ((value, _) in lineMatches) {
            out.add(OcrNumberMatch(value = value, region = region))
        }
    }
    return out
}

private val BATTLE_DURATION_REGEX = Regex("""(?<!\d)([0-9OoIl]{1,2})\s*[:：;]\s*([0-9OoIl]{2})(?!\d)""")

/**
 * 解析游戏内左侧统计面板顶部「战斗耗时 MM:SS」为总秒数（纯 Kotlin，JVM 单测可直接验证）。
 * - 归一化全角冒号、常见 OCR 混淆字符（仅限时间段 token 内：`O/o→0`、`l/I→1`）
 * - 校验秒数在 `0..59`、分钟在 `0..99`，避免把 DPS 小数、等级或乱码误认成耗时
 */
fun parseBattleDurationSeconds(raw: String): Int? {
    if (raw.isBlank()) return null
    val normalized = normalizeOcrText(raw)
    val match = BATTLE_DURATION_REGEX.find(normalized) ?: return null
    val minStr = match.groupValues[1]
        .replace('O', '0').replace('o', '0')
        .replace('l', '1').replace('I', '1')
    val secStr = match.groupValues[2]
        .replace('O', '0').replace('o', '0')
        .replace('l', '1').replace('I', '1')
    val minutes = minStr.toIntOrNull() ?: return null
    val seconds = secStr.toIntOrNull() ?: return null
    if (minutes !in 0..99 || seconds !in 0..59) return null
    return minutes * 60 + seconds
}

/**
 * 从 OCR 区域列表提取「战斗耗时 MM:SS」秒数：优先包含「战斗/耗时」关键字的行，否则扫描全部有效行。
 */
fun parseBattleDurationSeconds(
    regions: List<OcrTextRegion>,
    minScore: Float = 0f
): Int? {
    val valid = regions.filter { !it.score.isNaN() && it.score >= minScore }
    if (valid.isEmpty()) return null
    val prioritized = valid.filter { r ->
        val t = normalizeOcrText(r.text)
        t.contains("战斗") || t.contains("耗时")
    }
    for (r in prioritized) {
        parseBattleDurationSeconds(r.text)?.let { return it }
    }
    val combined = valid.joinToString(" ") { it.text }
    return parseBattleDurationSeconds(combined)
}

/** 将秒数格式化为 `MM:SS` 便于日志展示。 */
fun formatDurationMmSs(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    return "%02d:%02d".format(safe / 60, safe % 60)
}
