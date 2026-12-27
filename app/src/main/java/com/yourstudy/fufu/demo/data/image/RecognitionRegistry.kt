package com.yourstudy.fufu.demo.data.image

import android.content.Context
import android.util.Log
import com.yourstudy.fufu.demo.data.update.HotfixManager
import java.util.concurrent.ConcurrentHashMap

/** 声明式识别条目模式。 */
enum class RecognitionMode {
    TEMPLATE,
    OCR,
    COLOR
}

/**
 * 声明式识别目标规格（对应 assets/recognition/muffin_recognition.json 的单条目）。
 */
data class RecognitionTarget(
    val id: String,
    val mode: RecognitionMode,
    val template: String? = null,
    val text: String? = null,
    val color: Int? = null,
    val roi: RelativeRect? = null,
    val threshold: Double = 0.8,
    val method: MatchMethod = MatchMethod.CCOEFF_NORMED,
    val useMask: Boolean = false,
    val exact: Boolean = false,
    val minScore: Float = 0f,
    val maxMatches: Int = 1,
    val iouThreshold: Double = 0.5,
    val tolerance: Int = 30
) {
    fun toRecognitionSpec(): RecognitionSpec? =
        template?.takeIf { it.isNotBlank() }?.let { tpl ->
            RecognitionSpec(
                templateName = tpl,
                threshold = threshold,
                roi = roi,
                method = method,
                useMask = useMask,
                maxMatches = maxMatches,
                iouThreshold = iouThreshold
            )
        }
}

/**
 * 声明式识别注册表：集中维护模板、OCR 与找色目标规格。
 */
class RecognitionRegistry(private val targets: Map<String, RecognitionTarget>) {

    fun get(id: String): RecognitionTarget? = targets[id]

    fun all(): Map<String, RecognitionTarget> = targets

    fun size(): Int = targets.size

    companion object {
        const val DEFAULT_ASSET_PATH = "recognition/muffin_recognition.json"
        private const val TAG = "RecognitionRegistry"
        private val cache = ConcurrentHashMap<String, RecognitionRegistry>()

        /**
         * 从 APK assets 懒加载并缓存注册表（单实例期内只需读取一次 JSON）。
         */
        fun fromAssets(
            context: Context,
            assetPath: String = DEFAULT_ASSET_PATH
        ): RecognitionRegistry {
            cache[assetPath]?.let { return it }
            val loaded = try {
                val hotfixText = if (assetPath == DEFAULT_ASSET_PATH) {
                    runCatching { HotfixManager.get(context).resolveRecognitionJsonText() }.getOrNull()
                } else {
                    null
                }
                val parsed = if (hotfixText != null) {
                    val hotParsed = parseRecognitionJson(hotfixText)
                    if (hotParsed.isNotEmpty()) {
                        Log.i(TAG, "已加载热更识别注册表: ${hotParsed.size} 条目")
                        hotParsed
                    } else {
                        val fallbackText = context.assets.open(assetPath).bufferedReader().use { it.readText() }
                        parseRecognitionJson(fallbackText)
                    }
                } else {
                    val jsonText = context.assets.open(assetPath).bufferedReader().use { it.readText() }
                    val assetParsed = parseRecognitionJson(jsonText)
                    Log.i(TAG, "已加载识别注册表 $assetPath: ${assetParsed.size} 条目")
                    assetParsed
                }
                RecognitionRegistry(parsed)
            } catch (t: Throwable) {
                Log.w(TAG, "加载识别注册表失败($assetPath)，回退空表: ${t.message}")
                RecognitionRegistry(emptyMap())
            }
            return cache.putIfAbsent(assetPath, loaded) ?: loaded
        }

        fun clearCache() {
            cache.clear()
        }
    }
}

/**
 * 纯 Kotlin 注册表 JSON 解析器（无 android.util.Log / org.json Stub 依赖，JVM 单测可直接验证）。
 * 支持两种顶层形式：
 * 1. `{ "targets": { "id": { ... } } }` 或 `{ "targets": [ { "id": "...", ... } ] }`
 * 2. 直接条目映射 `{ "id": { ... } }`
 * 对非法 JSON 返回空映射；单条目非法字段安全回退默认值。
 */
internal fun parseJsonObject(json: String): Map<String, Any?>? {
    if (json.isBlank()) return null
    return runCatching { SimpleJsonParser(json).parseRootObject() }.getOrNull()
}

fun parseRecognitionJson(json: String): Map<String, RecognitionTarget> {
    if (json.isBlank()) return emptyMap()
    val root = parseJsonObject(json) ?: return emptyMap()
    val out = LinkedHashMap<String, RecognitionTarget>()

    val targetsNode = root["targets"]
    when (targetsNode) {
        is Map<*, *> -> {
            for ((k, v) in targetsNode) {
                val id = k as? String ?: continue
                val obj = v as? Map<*, *> ?: continue
                parseTargetEntry(id, obj)?.let { out[id] = it }
            }
        }
        is List<*> -> {
            for (item in targetsNode) {
                val obj = item as? Map<*, *> ?: continue
                val id = (obj["id"] as? String)?.takeIf { it.isNotBlank() } ?: continue
                parseTargetEntry(id, obj)?.let { out[id] = it }
            }
        }
        null -> {
            for ((k, v) in root) {
                val id = k as? String ?: continue
                val obj = v as? Map<*, *> ?: continue
                parseTargetEntry(id, obj)?.let { out[id] = it }
            }
        }
    }
    return out
}

private fun parseTargetEntry(id: String, raw: Map<*, *>): RecognitionTarget? {
    if (id.isBlank()) return null
    val template = (raw["template"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
    val text = (raw["text"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
    val color = parseColorInt(raw["color"])

    val mode = when ((raw["mode"] as? String)?.trim()?.lowercase()) {
        "template" -> RecognitionMode.TEMPLATE
        "ocr" -> RecognitionMode.OCR
        "color" -> RecognitionMode.COLOR
        else -> when {
            template != null -> RecognitionMode.TEMPLATE
            text != null -> RecognitionMode.OCR
            color != null -> RecognitionMode.COLOR
            else -> return null
        }
    }

    when (mode) {
        RecognitionMode.TEMPLATE -> if (template == null) return null
        RecognitionMode.OCR -> if (text == null) return null
        RecognitionMode.COLOR -> if (color == null) return null
    }

    val roi = parseRoi(raw["roi"], raw["base720"])
    val rawThreshold = (raw["threshold"] as? Number)?.toDouble()
    val threshold = if (rawThreshold != null && rawThreshold.isFinite() && rawThreshold > 0.0 && rawThreshold <= 1.0) {
        rawThreshold
    } else {
        0.8
    }
    val useMask = raw["useMask"] as? Boolean ?: false
    val method = when ((raw["method"] as? String)?.trim()?.uppercase()) {
        "CCOEFF_NORMED" -> MatchMethod.CCOEFF_NORMED
        "CCORR_NORMED" -> MatchMethod.CCORR_NORMED
        "SQDIFF_NORMED" -> MatchMethod.SQDIFF_NORMED
        else -> if (useMask) MatchMethod.CCORR_NORMED else MatchMethod.CCOEFF_NORMED
    }
    val exact = raw["exact"] as? Boolean ?: false
    val rawMinScore = (raw["minScore"] as? Number)?.toFloat()
    val minScore = if (rawMinScore != null && rawMinScore.isFinite() && rawMinScore in 0f..1f) {
        rawMinScore
    } else {
        0f
    }
    val rawMaxMatches = (raw["maxMatches"] as? Number)?.toInt() ?: 1
    val maxMatches = rawMaxMatches.coerceAtLeast(1)
    val rawIou = (raw["iouThreshold"] as? Number)?.toDouble()
    val iouThreshold = if (rawIou != null && rawIou.isFinite() && rawIou > 0.0 && rawIou <= 1.0) {
        rawIou
    } else {
        0.5
    }
    val rawTol = (raw["tolerance"] as? Number)?.toInt() ?: 30
    val tolerance = rawTol.coerceIn(0, 255)

    return RecognitionTarget(
        id = id,
        mode = mode,
        template = template,
        text = text,
        color = color,
        roi = roi,
        threshold = threshold,
        method = method,
        useMask = useMask,
        exact = exact,
        minScore = minScore,
        maxMatches = maxMatches,
        iouThreshold = iouThreshold,
        tolerance = tolerance
    )
}

private fun parseRoi(roiNode: Any?, base720Node: Any?): RelativeRect? {
    when (roiNode) {
        is List<*> -> {
            if (roiNode.size == 4) {
                val nums = roiNode.mapNotNull { (it as? Number)?.toFloat() }
                if (nums.size == 4 && nums.all { it.isFinite() }) {
                    val left = nums[0].coerceIn(0f, 1f)
                    val top = nums[1].coerceIn(0f, 1f)
                    val width = nums[2].coerceIn(0f, 1f - left)
                    val height = nums[3].coerceIn(0f, 1f - top)
                    if (width > 0f && height > 0f) {
                        return RelativeRect(left, top, width, height)
                    }
                }
            }
        }
        is Map<*, *> -> {
            val nested720 = parseBase720Array(roiNode["base720"])
            if (nested720 != null) return nested720
        }
    }
    return parseBase720Array(base720Node)
}

private fun parseBase720Array(node: Any?): RelativeRect? {
    val arr = node as? List<*> ?: return null
    if (arr.size != 4) return null
    val ints = arr.mapNotNull { (it as? Number)?.toInt() }
    if (ints.size != 4 || ints[2] <= 0 || ints[3] <= 0) return null
    return RelativeRect.fromBase720(ints[0], ints[1], ints[2], ints[3])
}

private fun parseColorInt(node: Any?): Int? = when (node) {
    is Number -> node.toLong().toInt()
    is String -> {
        val trimmed = node.trim()
        when {
            trimmed.startsWith("#") -> {
                val hex = trimmed.substring(1)
                when (hex.length) {
                    6 -> hex.toLongOrNull(16)?.let { (0xFF000000L or it).toInt() }
                    8 -> hex.toLongOrNull(16)?.toInt()
                    else -> null
                }
            }
            trimmed.startsWith("0x", ignoreCase = true) -> {
                val hex = trimmed.substring(2)
                when (hex.length) {
                    6 -> hex.toLongOrNull(16)?.let { (0xFF000000L or it).toInt() }
                    8 -> hex.toLongOrNull(16)?.toInt()
                    else -> null
                }
            }
            else -> trimmed.toIntOrNull()
        }
    }
    else -> null
}

/**
 * 极简 RFC 8259 JSON 递归下降解析器（纯 Kotlin，零外部依赖且绕开 android.jar org.json Stub）。
 */
private class SimpleJsonParser(private val src: String) {
    private var pos = 0

    fun parseRootObject(): Map<String, Any?> {
        skipWs()
        val obj = readObject()
        skipWs()
        require(pos == src.length) { "Unexpected trailing characters at $pos" }
        return obj
    }

    private fun readValue(): Any? {
        skipWs()
        require(pos < src.length) { "Unexpected EOF" }
        return when (src[pos]) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> readString()
            't' -> readLiteral("true", true)
            'f' -> readLiteral("false", false)
            'n' -> readLiteral("null", null)
            '-', in '0'..'9' -> readNumber()
            else -> error("Unexpected char '${src[pos]}' at $pos")
        }
    }

    private fun readObject(): Map<String, Any?> {
        expect('{')
        skipWs()
        val map = LinkedHashMap<String, Any?>()
        if (peek('}')) {
            pos++
            return map
        }
        while (true) {
            skipWs()
            val key = readString()
            skipWs()
            expect(':')
            val value = readValue()
            map[key] = value
            skipWs()
            if (peek(',')) {
                pos++
            } else {
                expect('}')
                break
            }
        }
        return map
    }

    private fun readArray(): List<Any?> {
        expect('[')
        skipWs()
        val list = ArrayList<Any?>()
        if (peek(']')) {
            pos++
            return list
        }
        while (true) {
            list.add(readValue())
            skipWs()
            if (peek(',')) {
                pos++
            } else {
                expect(']')
                break
            }
        }
        return list
    }

    private fun readString(): String {
        expect('"')
        val sb = StringBuilder()
        while (pos < src.length) {
            val ch = src[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    require(pos < src.length) { "Unterminated escape" }
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            require(pos + 4 <= src.length) { "Bad unicode escape" }
                            val code = src.substring(pos, pos + 4).toInt(16)
                            sb.append(code.toChar())
                            pos += 4
                        }
                        else -> error("Unknown escape \\$esc")
                    }
                }
                else -> sb.append(ch)
            }
        }
        error("Unterminated string")
    }

    private fun readNumber(): Number {
        val start = pos
        if (src[pos] == '-') pos++
        require(pos < src.length && src[pos] in '0'..'9') { "Bad number at $start" }
        while (pos < src.length && src[pos] in '0'..'9') pos++
        var isFloat = false
        if (pos < src.length && src[pos] == '.') {
            isFloat = true
            pos++
            require(pos < src.length && src[pos] in '0'..'9') { "Bad fraction at $pos" }
            while (pos < src.length && src[pos] in '0'..'9') pos++
        }
        if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
            isFloat = true
            pos++
            if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
            require(pos < src.length && src[pos] in '0'..'9') { "Bad exponent at $pos" }
            while (pos < src.length && src[pos] in '0'..'9') pos++
        }
        val token = src.substring(start, pos)
        return if (isFloat) token.toDouble() else token.toLong()
    }

    private fun readLiteral(expected: String, result: Any?): Any? {
        require(src.startsWith(expected, pos)) { "Expected '$expected' at $pos" }
        pos += expected.length
        return result
    }

    private fun skipWs() {
        while (pos < src.length && src[pos].isWhitespace()) pos++
    }

    private fun peek(c: Char): Boolean = pos < src.length && src[pos] == c

    private fun expect(c: Char) {
        require(pos < src.length && src[pos] == c) { "Expected '$c' at $pos" }
        pos++
    }
}
