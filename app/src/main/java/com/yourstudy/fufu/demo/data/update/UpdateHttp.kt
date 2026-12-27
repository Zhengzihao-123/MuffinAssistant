package com.yourstudy.fufu.demo.data.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/**
 * 更新与热更常量（托管源：GitHub Releases）。
 */
object UpdateConstants {
    const val REPO_OWNER = "Zhengzihao-123"
    const val REPO_NAME = "MuffinAssistant"
    const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val LATEST_RELEASE_PAGE = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/latest"

    /**
     * Layer 1 资源补丁清单地址：使用独立的 GitHub Release tag `hotfix-latest`，
     * 避免把 zip 补丁提交进主仓库 git 历史。若未发布该 tag，HTTP 404 视为「暂无可用热补丁」。
     */
    const val HOTFIX_MANIFEST_URL =
        "https://github.com/$REPO_OWNER/$REPO_NAME/releases/download/hotfix-latest/manifest.json"

    const val MAX_TEXT_BYTES = 2 * 1024 * 1024L
    const val MAX_HOTFIX_ZIP_BYTES = 25 * 1024 * 1024L
    const val MAX_HOTFIX_EXTRACTED_BYTES = 60 * 1024 * 1024L
    const val MAX_HOTFIX_ENTRIES = 500
    const val MAX_APK_BYTES = 200 * 1024 * 1024L

    val ALLOWED_GITHUB_HOSTS = setOf(
        "github.com",
        "api.github.com",
        "raw.githubusercontent.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )
}

fun isHttpsUrl(raw: String): Boolean {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("https://", ignoreCase = true)) return false
    return runCatching {
        val uri = URI(trimmed)
        uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
    }.getOrDefault(false)
}

/**
 * 清洗用户填写的 GitHub 下载加速前缀：
 * - 留空表示直连 GitHub
 * - 仅允许 `https://`，拒绝 `http://` 与非法 URL
 * - 规范化结尾斜杠 `/`
 */
fun sanitizeMirrorPrefix(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    if (!isHttpsUrl(trimmed)) return ""
    return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
}

/**
 * 仅对 `github.com` / `raw.githubusercontent.com` 的 HTTPS 下载地址附加加速前缀。
 */
fun applyMirrorPrefix(url: String, mirrorPrefix: String): String {
    val trimmedUrl = url.trim()
    val cleanPrefix = sanitizeMirrorPrefix(mirrorPrefix)
    if (cleanPrefix.isEmpty()) return trimmedUrl
    if (trimmedUrl.startsWith(cleanPrefix, ignoreCase = true)) return trimmedUrl
    val isGitHubFileUrl = trimmedUrl.startsWith("https://github.com/", ignoreCase = true) ||
        trimmedUrl.startsWith("https://raw.githubusercontent.com/", ignoreCase = true)
    return if (isGitHubFileUrl) "$cleanPrefix$trimmedUrl" else trimmedUrl
}

/**
 * 校验下载 URL 是否为允许的 HTTPS 来源（GitHub 官方域名或用户配置的 HTTPS 加速域名）。
 */
fun isAllowedDownloadUrl(url: String, mirrorPrefix: String = ""): Boolean {
    if (!isHttpsUrl(url)) return false
    val host = runCatching { URI(url.trim()).host?.lowercase(Locale.ROOT) }.getOrNull() ?: return false
    if (host in UpdateConstants.ALLOWED_GITHUB_HOSTS) return true
    val cleanPrefix = sanitizeMirrorPrefix(mirrorPrefix)
    if (cleanPrefix.isNotEmpty()) {
        val mirrorHost = runCatching { URI(cleanPrefix).host?.lowercase(Locale.ROOT) }.getOrNull()
        if (mirrorHost != null && host == mirrorHost) return true
    }
    return false
}

fun computeSha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            digest.update(buf, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

fun verifySha256Hex(file: File, expectedHex: String): Boolean {
    val normalized = expectedHex.trim().lowercase(Locale.ROOT)
    if (!isValidSha256Hex(normalized)) return false
    if (!file.isFile || file.length() <= 0L) return false
    return runCatching { computeSha256Hex(file) == normalized }.getOrDefault(false)
}

fun isValidSha256Hex(hex: String): Boolean {
    val s = hex.trim()
    return s.length == 64 && s.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
}

fun jsonEscape(raw: String): String = buildString(raw.length + 8) {
    for (ch in raw) {
        when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
        }
    }
}

sealed class HttpTextResult {
    data class Success(val body: String) : HttpTextResult()
    data class HttpError(val code: Int, val message: String) : HttpTextResult()
    data class Failure(val message: String) : HttpTextResult()
}

sealed class HttpFileResult {
    data class Success(val file: File, val bytesWritten: Long) : HttpFileResult()
    data class HttpError(val code: Int, val message: String) : HttpFileResult()
    data class Failure(val message: String) : HttpFileResult()
}

/**
 * 基于标准库 HttpURLConnection 的轻量 HTTPS 客户端（零额外三方依赖）。
 * 手动跟踪最多 5 次重定向，强制每一跳均为 HTTPS。
 */
object UpdateHttp {
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 25_000
    private const val MAX_REDIRECTS = 5

    suspend fun fetchText(
        url: String,
        headers: Map<String, String> = emptyMap(),
        maxBytes: Long = UpdateConstants.MAX_TEXT_BYTES
    ): HttpTextResult = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val opened = openFollowingHttpsRedirects(url, headers)
                ?: return@withContext HttpTextResult.Failure("非法或非 HTTPS 请求地址")
            conn = opened.first
            val code = opened.second
            if (code !in 200..299) {
                return@withContext HttpTextResult.HttpError(code, "HTTP $code")
            }
            val declaredLen = conn.contentLengthLong
            if (declaredLen > maxBytes) {
                return@withContext HttpTextResult.Failure("响应体积超出上限（$declaredLen 字节）")
            }
            val out = ByteArrayOutputStream()
            conn.inputStream.buffered().use { input ->
                val buf = ByteArray(8 * 1024)
                var total = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > maxBytes) {
                        return@withContext HttpTextResult.Failure("响应体积超出上限")
                    }
                    out.write(buf, 0, n)
                }
            }
            HttpTextResult.Success(out.toString(Charsets.UTF_8.name()))
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            HttpTextResult.Failure(t.message ?: t::class.java.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadToFile(
        url: String,
        destFile: File,
        headers: Map<String, String> = emptyMap(),
        maxBytes: Long,
        onProgress: (Int) -> Unit = {}
    ): HttpFileResult = withContext(Dispatchers.IO) {
        val parent = destFile.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val partFile = File(destFile.parentFile, "${destFile.name}.part")
        if (partFile.exists()) partFile.delete()

        var conn: HttpURLConnection? = null
        try {
            val opened = openFollowingHttpsRedirects(url, headers)
                ?: return@withContext HttpFileResult.Failure("非法或非 HTTPS 下载地址")
            conn = opened.first
            val code = opened.second
            if (code !in 200..299) {
                return@withContext HttpFileResult.HttpError(code, "HTTP $code")
            }
            val totalExpected = conn.contentLengthLong
            if (totalExpected > maxBytes) {
                return@withContext HttpFileResult.Failure("文件体积超出安全上限（${totalExpected / 1024 / 1024} MB）")
            }
            var written = 0L
            var lastReportedPct = -1
            conn.inputStream.buffered().use { input ->
                FileOutputStream(partFile).buffered().use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n <= 0) break
                        written += n
                        if (written > maxBytes) {
                            throw IllegalStateException("下载体积超出安全上限")
                        }
                        output.write(buf, 0, n)
                        if (totalExpected > 0L) {
                            val pct = ((written * 100L) / totalExpected).toInt().coerceIn(0, 100)
                            if (pct != lastReportedPct) {
                                lastReportedPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                    output.flush()
                }
            }
            if (destFile.exists() && !destFile.delete()) {
                return@withContext HttpFileResult.Failure("无法覆盖旧临时文件: ${destFile.name}")
            }
            if (!partFile.renameTo(destFile)) {
                return@withContext HttpFileResult.Failure("写入目标文件失败: ${destFile.name}")
            }
            onProgress(100)
            HttpFileResult.Success(destFile, written)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            partFile.delete()
            throw ce
        } catch (t: Throwable) {
            partFile.delete()
            HttpFileResult.Failure(t.message ?: t::class.java.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    private fun openFollowingHttpsRedirects(
        startUrl: String,
        headers: Map<String, String>
    ): Pair<HttpURLConnection, Int>? {
        var current = startUrl.trim()
        repeat(MAX_REDIRECTS + 1) {
            if (!isHttpsUrl(current)) return null
            val conn = (URL(current).openConnection() as? HttpURLConnection) ?: return null
            conn.instanceFollowRedirects = false
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept-Encoding", "identity")
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) return null
                val nextUrl = runCatching { URL(URL(current), location).toString() }.getOrNull() ?: return null
                if (!isHttpsUrl(nextUrl)) return null
                current = nextUrl
            } else {
                return conn to code
            }
        }
        return null
    }
}
