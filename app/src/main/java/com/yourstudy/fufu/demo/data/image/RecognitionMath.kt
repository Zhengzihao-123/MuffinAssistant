package com.yourstudy.fufu.demo.data.image

import kotlin.math.max
import kotlin.math.min

/**
 * 纯 Kotlin 候选框（无 Android/OpenCV 依赖），用于 JVM 单元测试与 NMS 去重。
 */
data class NmsCandidate(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val score: Float
) {
    val right: Int get() = left + width
    val bottom: Int get() = top + height
    val centerX: Int get() = left + width / 2
    val centerY: Int get() = top + height / 2
}

/**
 * 将 OpenCV 原始匹配输出归一化为“越高越相似”的分数语义；
 * 对 NaN/Infinity 返回 [Float.NEGATIVE_INFINITY] 以防脏矩阵误命中。
 */
fun normalizeTemplateScore(rawValue: Float, method: MatchMethod): Float {
    if (!rawValue.isFinite()) return Float.NEGATIVE_INFINITY
    val sim = when (method) {
        MatchMethod.SQDIFF_NORMED -> 1f - rawValue
        MatchMethod.CCOEFF_NORMED, MatchMethod.CCORR_NORMED -> rawValue
    }
    if (!sim.isFinite() || sim > 1.0005f || sim < -1.0005f) return Float.NEGATIVE_INFINITY
    return if (sim > 1f) 1f else sim
}

/** 计算两候选框的交并比 IoU ∈ [0.0, 1.0]。 */
fun computeIoU(a: NmsCandidate, b: NmsCandidate): Double {
    if (a.width <= 0 || a.height <= 0 || b.width <= 0 || b.height <= 0) return 0.0
    val interLeft = max(a.left, b.left)
    val interTop = max(a.top, b.top)
    val interRight = min(a.right, b.right)
    val interBottom = min(a.bottom, b.bottom)
    val interW = (interRight - interLeft).coerceAtLeast(0)
    val interH = (interBottom - interTop).coerceAtLeast(0)
    val interArea = interW.toDouble() * interH.toDouble()
    if (interArea <= 0.0) return 0.0
    val areaA = a.width.toDouble() * a.height.toDouble()
    val areaB = b.width.toDouble() * b.height.toDouble()
    val unionArea = areaA + areaB - interArea
    return if (unionArea <= 0.0) 0.0 else interArea / unionArea
}

/**
 * 非极大值抑制（NMS）：按分数降序选取互不高度重叠（IoU < [iouThreshold]）的最多 [maxMatches] 个峰值。
 */
fun selectPeaksWithNms(
    candidates: List<NmsCandidate>,
    maxMatches: Int,
    iouThreshold: Double = 0.5
): List<NmsCandidate> {
    if (maxMatches <= 0 || candidates.isEmpty()) return emptyList()
    val sorted = candidates
        .filter { it.score.isFinite() }
        .sortedByDescending { it.score }
    if (sorted.isEmpty()) return emptyList()

    val limit = maxMatches.coerceAtLeast(1)
    val clampedIou = iouThreshold.coerceIn(0.0, 1.0)
    val kept = ArrayList<NmsCandidate>(min(limit, sorted.size))
    for (candidate in sorted) {
        var suppressed = false
        for (existing in kept) {
            if (computeIoU(candidate, existing) >= clampedIou) {
                suppressed = true
                break
            }
        }
        if (!suppressed) {
            kept.add(candidate)
            if (kept.size >= limit) break
        }
    }
    return kept
}

/**
 * 从 row-major 的 OpenCV matchTemplate 结果扁平数组中提取过阈值候选并执行 NMS。
 */
fun extractScoreCandidates(
    scores: FloatArray,
    cols: Int,
    rows: Int,
    templateWidth: Int,
    templateHeight: Int,
    originX: Int,
    originY: Int,
    threshold: Double,
    method: MatchMethod,
    maxMatches: Int = 8,
    iouThreshold: Double = 0.5,
    maxRawCandidates: Int = 512
): List<NmsCandidate> {
    if (cols <= 0 || rows <= 0 || scores.size < cols * rows || maxMatches <= 0) return emptyList()
    val raw = ArrayList<NmsCandidate>(min(maxRawCandidates, 64))
    var effectiveMin = threshold
    val largeGrid = rows > 2 && cols > 2

    for (r in 0 until rows) {
        val rowOffset = r * cols
        for (c in 0 until cols) {
            val score = normalizeTemplateScore(scores[rowOffset + c], method)
            if (!score.isFinite() || score < effectiveMin) continue

            // 大矩阵过滤严格被上下左右紧邻更高峰压制的斜坡像素，不影响平顶峰值且大幅减少 NMS 输入
            if (largeGrid) {
                if (c > 0 && normalizeTemplateScore(scores[rowOffset + c - 1], method) > score) continue
                if (c + 1 < cols && normalizeTemplateScore(scores[rowOffset + c + 1], method) > score) continue
                if (r > 0 && normalizeTemplateScore(scores[(r - 1) * cols + c], method) > score) continue
                if (r + 1 < rows && normalizeTemplateScore(scores[(r + 1) * cols + c], method) > score) continue
            }

            raw.add(
                NmsCandidate(
                    left = originX + c,
                    top = originY + r,
                    width = templateWidth,
                    height = templateHeight,
                    score = score
                )
            )
            if (raw.size >= maxRawCandidates * 2) {
                raw.sortByDescending { it.score }
                while (raw.size > maxRawCandidates) {
                    raw.removeAt(raw.lastIndex)
                }
                effectiveMin = max(effectiveMin, raw.last().score.toDouble())
            }
        }
    }
    return selectPeaksWithNms(raw, maxMatches = maxMatches, iouThreshold = iouThreshold)
}
