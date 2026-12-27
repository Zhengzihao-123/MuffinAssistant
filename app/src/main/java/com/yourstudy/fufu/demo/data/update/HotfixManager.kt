package com.yourstudy.fufu.demo.data.update

import android.content.Context
import android.util.Log
import com.yourstudy.fufu.demo.data.image.RecognitionRegistry
import com.yourstudy.fufu.demo.data.image.parseJsonObject
import com.yourstudy.fufu.demo.data.image.parseRecognitionJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Layer 1 资源补丁清单（对应 GitHub `hotfix-latest/manifest.json`）。
 */
data class HotfixManifest(
    val baseVersionCode: Int,
    val patchVersion: Int,
    val sha256: String,
    val url: String,
    val note: String = "",
    val sizeBytes: Long = 0L
)

/**
 * 已安装在本地的补丁元数据（`filesDir/hotfix/meta.json`）。
 */
data class HotfixMeta(
    val baseVersionCode: Int,
    val patchVersion: Int,
    val sha256: String,
    val note: String = "",
    val updatedAt: Long = 0L
)

sealed class HotfixCheckResult {
    data object NoHotfixPublished : HotfixCheckResult()
    data class UpToDate(val activePatchVersion: Int) : HotfixCheckResult()
    data class IncompatibleBase(
        val manifest: HotfixManifest,
        val installedVersionCode: Int
    ) : HotfixCheckResult()
    data class Available(
        val manifest: HotfixManifest,
        val activePatchVersion: Int
    ) : HotfixCheckResult()
    data class Error(val message: String) : HotfixCheckResult()
}

sealed class HotfixApplyResult {
    data class Applied(val meta: HotfixMeta, val fileCount: Int) : HotfixApplyResult()
    data class Failed(val message: String) : HotfixApplyResult()
}

/**
 * 纯 Kotlin 热补丁清单解析器（JVM 单测可直接验证）。
 */
fun parseHotfixManifest(json: String): HotfixManifest? {
    val obj = parseJsonObject(json) ?: return null
    val baseVersionCode = (obj["baseVersionCode"] as? Number)?.toInt() ?: return null
    val patchVersion = (obj["patchVersion"] as? Number)?.toInt() ?: return null
    val sha256 = (obj["sha256"] as? String)?.trim()?.lowercase(Locale.ROOT) ?: return null
    val url = (obj["url"] as? String)?.trim() ?: return null
    if (baseVersionCode <= 0 || patchVersion <= 0) return null
    if (!isValidSha256Hex(sha256) || !isHttpsUrl(url)) return null
    val note = (obj["note"] as? String)?.trim().orEmpty().take(300)
    val sizeBytes = ((obj["sizeBytes"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L)
    return HotfixManifest(
        baseVersionCode = baseVersionCode,
        patchVersion = patchVersion,
        sha256 = sha256,
        url = url,
        note = note,
        sizeBytes = sizeBytes
    )
}

fun parseHotfixMeta(json: String): HotfixMeta? {
    val obj = parseJsonObject(json) ?: return null
    val baseVersionCode = (obj["baseVersionCode"] as? Number)?.toInt() ?: return null
    val patchVersion = (obj["patchVersion"] as? Number)?.toInt() ?: return null
    val sha256 = (obj["sha256"] as? String)?.trim()?.lowercase(Locale.ROOT) ?: return null
    if (baseVersionCode <= 0 || patchVersion <= 0 || !isValidSha256Hex(sha256)) return null
    val note = (obj["note"] as? String)?.trim().orEmpty().take(300)
    val updatedAt = ((obj["updatedAt"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L)
    return HotfixMeta(
        baseVersionCode = baseVersionCode,
        patchVersion = patchVersion,
        sha256 = sha256,
        note = note,
        updatedAt = updatedAt
    )
}

fun serializeHotfixMeta(meta: HotfixMeta): String = buildString {
    append("{\n")
    append("  \"baseVersionCode\": ").append(meta.baseVersionCode).append(",\n")
    append("  \"patchVersion\": ").append(meta.patchVersion).append(",\n")
    append("  \"sha256\": \"").append(jsonEscape(meta.sha256)).append("\",\n")
    append("  \"note\": \"").append(jsonEscape(meta.note)).append("\",\n")
    append("  \"updatedAt\": ").append(meta.updatedAt).append("\n")
    append("}")
}

fun shouldApplyHotfix(
    installedVersionCode: Int,
    currentPatchVersion: Int,
    manifest: HotfixManifest
): Boolean = manifest.baseVersionCode == installedVersionCode &&
    manifest.patchVersion > currentPatchVersion &&
    isValidSha256Hex(manifest.sha256) &&
    isHttpsUrl(manifest.url)

fun shouldClearHotfixOnUpgrade(installedVersionCode: Int, meta: HotfixMeta?): Boolean =
    meta != null && meta.baseVersionCode != installedVersionCode

private val ALLOWED_TEMPLATE_EXTS = setOf("png", "webp", "jpg", "jpeg")

/**
 * 规范化并校验补丁 zip 条目路径（防 Zip Slip、绝对路径、盘符与非白名单目录）。
 * 仅允许：
 * - `templates/<相对路径>.{png,webp,jpg,jpeg}`
 * - `recognition/muffin_recognition.json`
 */
fun normalizeZipEntryPath(entryName: String): String? {
    var normalized = entryName.replace('\\', '/').trim()
    while (normalized.startsWith("./")) {
        normalized = normalized.removePrefix("./")
    }
    if (normalized.isEmpty() || normalized.endsWith("/")) return null
    if (normalized.startsWith("/") || normalized.contains(':')) return null
    val segments = normalized.split('/')
    if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null

    if (normalized == "recognition/muffin_recognition.json") {
        return normalized
    }
    if (normalized.startsWith("templates/") && segments.size >= 2) {
        val fileName = segments.last()
        val dot = fileName.lastIndexOf('.')
        if (dot > 0 && dot < fileName.lastIndex) {
            val ext = fileName.substring(dot + 1).lowercase(Locale.ROOT)
            if (ext in ALLOWED_TEMPLATE_EXTS) {
                return normalized
            }
        }
    }
    return null
}

fun isSafeZipEntryPath(entryName: String): Boolean = normalizeZipEntryPath(entryName) != null

fun resolveSafeTargetFile(baseDir: File, normalizedEntryPath: String): File? {
    val clean = normalizeZipEntryPath(normalizedEntryPath) ?: return null
    return runCatching {
        val baseCanonical = baseDir.canonicalPath
        val target = File(baseDir, clean)
        val targetCanonical = target.canonicalPath
        if (targetCanonical.startsWith(baseCanonical + File.separator)) target else null
    }.getOrNull()
}

fun isSafeTemplateRelativeName(name: String): Boolean {
    val normalized = name.replace('\\', '/').trim()
    if (normalized.isEmpty() || normalized.startsWith("/") || normalized.contains(':')) return false
    val segments = normalized.split('/')
    return segments.none { it.isEmpty() || it == "." || it == ".." }
}

/**
 * Layer 1 资源与识别配置热更管理器：
 * - 模板 PNG 与 `muffin_recognition.json` 覆盖至 `filesDir/hotfix/`
 * - APK 升级导致 `versionCode != meta.baseVersionCode` 时自动清空旧补丁
 * - 任一补丁文件缺失或损坏时自动回退 APK 内置 `assets/`
 */
class HotfixManager private constructor(private val context: Context) {

    private val appContext = context.applicationContext
    private val hotfixDir = File(appContext.filesDir, "hotfix")
    private val metaFile = File(hotfixDir, "meta.json")
    private val templatesDir = File(hotfixDir, "templates")
    private val recognitionFile = File(hotfixDir, "recognition/muffin_recognition.json")
    private val lock = Any()

    @Volatile
    private var metaLoaded = false

    @Volatile
    private var cachedMeta: HotfixMeta? = null

    fun getActiveMeta(installedVersionCode: Int): HotfixMeta? {
        synchronized(lock) {
            ensureMetaLoadedLocked()
            val meta = cachedMeta
            if (shouldClearHotfixOnUpgrade(installedVersionCode, meta)) {
                Log.i(TAG, "检测到应用版本变化($installedVersionCode != ${meta?.baseVersionCode})，自动清理旧热补丁")
                clearHotfixLocked()
                return null
            }
            return meta
        }
    }

    fun cleanupIfOutdated(installedVersionCode: Int): Boolean {
        synchronized(lock) {
            ensureMetaLoadedLocked()
            val meta = cachedMeta ?: return false
            if (shouldClearHotfixOnUpgrade(installedVersionCode, meta)) {
                clearHotfixLocked()
                return true
            }
            return false
        }
    }

    /**
     * 解析热更模板文件；无补丁或文件非法/不存在时返回 null（调用方回退 APK assets）。
     */
    fun resolveTemplateFile(name: String): File? {
        if (!isSafeTemplateRelativeName(name)) return null
        val meta = synchronized(lock) {
            ensureMetaLoadedLocked()
            cachedMeta
        } ?: return null
        val installedCode = AppUpdater.readInstalledVersion(appContext).first
        if (shouldClearHotfixOnUpgrade(installedCode, meta)) {
            cleanupIfOutdated(installedCode)
            return null
        }
        return runCatching {
            val baseCanonical = templatesDir.canonicalPath
            val file = File(templatesDir, name.replace('\\', '/'))
            val canonical = file.canonicalPath
            if (canonical.startsWith(baseCanonical + File.separator) && file.isFile && file.length() > 0L) {
                file
            } else {
                null
            }
        }.getOrNull()
    }

    /**
     * 读取热更版 `muffin_recognition.json`；若缺失或解析为空则返回 null（调用方回退 APK assets）。
     */
    fun resolveRecognitionJsonText(): String? {
        val meta = synchronized(lock) {
            ensureMetaLoadedLocked()
            cachedMeta
        } ?: return null
        val installedCode = AppUpdater.readInstalledVersion(appContext).first
        if (shouldClearHotfixOnUpgrade(installedCode, meta)) {
            cleanupIfOutdated(installedCode)
            return null
        }
        if (!recognitionFile.isFile || recognitionFile.length() <= 0L) return null
        return runCatching {
            val text = recognitionFile.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (parseRecognitionJson(text).isNotEmpty()) text else {
                Log.w(TAG, "热更识别配置为空或非法，回退内置 assets")
                null
            }
        }.getOrNull()
    }

    suspend fun checkManifest(
        installedVersionCode: Int,
        mirrorPrefix: String = "",
        manifestUrl: String = UpdateConstants.HOTFIX_MANIFEST_URL
    ): HotfixCheckResult {
        val activeMeta = getActiveMeta(installedVersionCode)
        val activePatch = activeMeta?.patchVersion ?: 0
        val effectiveUrl = applyMirrorPrefix(manifestUrl, mirrorPrefix)
        if (!isAllowedDownloadUrl(effectiveUrl, mirrorPrefix)) {
            return HotfixCheckResult.Error("热补丁清单地址不在允许的 HTTPS 域名范围内")
        }
        val headers = mapOf("User-Agent" to "MuffinAssistant/$installedVersionCode")
        return when (val res = UpdateHttp.fetchText(effectiveUrl, headers = headers)) {
            is HttpTextResult.HttpError -> {
                if (res.code == 404) HotfixCheckResult.NoHotfixPublished
                else HotfixCheckResult.Error("检查资源补丁失败（HTTP ${res.code}）")
            }
            is HttpTextResult.Failure -> HotfixCheckResult.Error("检查资源补丁失败：${res.message}")
            is HttpTextResult.Success -> {
                val manifest = parseHotfixManifest(res.body)
                    ?: return HotfixCheckResult.Error("资源补丁清单格式无效")
                when {
                    manifest.baseVersionCode != installedVersionCode ->
                        HotfixCheckResult.IncompatibleBase(manifest, installedVersionCode)
                    manifest.patchVersion <= activePatch ->
                        HotfixCheckResult.UpToDate(activePatch)
                    else -> HotfixCheckResult.Available(manifest, activePatch)
                }
            }
        }
    }

    suspend fun downloadAndApply(
        manifest: HotfixManifest,
        installedVersionCode: Int,
        mirrorPrefix: String = "",
        onProgress: (Int) -> Unit = {}
    ): HotfixApplyResult = withContext(Dispatchers.IO) {
        if (manifest.baseVersionCode != installedVersionCode) {
            return@withContext HotfixApplyResult.Failed(
                "补丁基于 build ${manifest.baseVersionCode}，当前应用为 build $installedVersionCode"
            )
        }
        val downloadUrl = applyMirrorPrefix(manifest.url, mirrorPrefix)
        if (!isAllowedDownloadUrl(downloadUrl, mirrorPrefix)) {
            return@withContext HotfixApplyResult.Failed("补丁下载地址不在允许的 HTTPS 域名范围内")
        }
        val dlDir = File(appContext.cacheDir, "hotfix_dl")
        val zipFile = File(dlDir, "patch_${manifest.baseVersionCode}_${manifest.patchVersion}.zip")
        val stagingDir = File(appContext.filesDir, "hotfix_staging")
        val backupDir = File(appContext.filesDir, "hotfix_backup")
        try {
            val dl = UpdateHttp.downloadToFile(
                url = downloadUrl,
                destFile = zipFile,
                headers = mapOf("User-Agent" to "MuffinAssistant/$installedVersionCode"),
                maxBytes = UpdateConstants.MAX_HOTFIX_ZIP_BYTES,
                onProgress = onProgress
            )
            when (dl) {
                is HttpFileResult.HttpError ->
                    return@withContext HotfixApplyResult.Failed("下载补丁失败（HTTP ${dl.code}）")
                is HttpFileResult.Failure ->
                    return@withContext HotfixApplyResult.Failed("下载补丁失败：${dl.message}")
                is HttpFileResult.Success -> Unit
            }

            if (!verifySha256Hex(zipFile, manifest.sha256)) {
                return@withContext HotfixApplyResult.Failed("补丁 SHA-256 校验未通过，已放弃安装")
            }

            if (stagingDir.exists()) stagingDir.deleteRecursively()
            if (!stagingDir.mkdirs()) {
                return@withContext HotfixApplyResult.Failed("无法创建热补丁暂存目录")
            }

            val extractedCount = extractAndValidateZip(zipFile, stagingDir)
                ?: return@withContext HotfixApplyResult.Failed("补丁包内无有效资源文件")

            val stagedJson = File(stagingDir, "recognition/muffin_recognition.json")
            if (stagedJson.isFile) {
                val text = stagedJson.bufferedReader(Charsets.UTF_8).use { it.readText() }
                if (parseRecognitionJson(text).isEmpty()) {
                    return@withContext HotfixApplyResult.Failed("补丁内识别配置解析失败，已放弃安装")
                }
            }

            val meta = HotfixMeta(
                baseVersionCode = manifest.baseVersionCode,
                patchVersion = manifest.patchVersion,
                sha256 = manifest.sha256.lowercase(Locale.ROOT),
                note = manifest.note,
                updatedAt = System.currentTimeMillis()
            )
            File(stagingDir, "meta.json").writeText(serializeHotfixMeta(meta), Charsets.UTF_8)

            // 原子替换并保留回滚
            synchronized(lock) {
                if (backupDir.exists()) backupDir.deleteRecursively()
                val hadOld = hotfixDir.exists()
                if (hadOld && !hotfixDir.renameTo(backupDir)) {
                    throw IllegalStateException("无法备份现有热补丁目录")
                }
                if (!stagingDir.renameTo(hotfixDir)) {
                    if (hadOld) backupDir.renameTo(hotfixDir)
                    throw IllegalStateException("切换新热补丁目录失败，已回滚")
                }
                if (backupDir.exists()) backupDir.deleteRecursively()
                cachedMeta = meta
                metaLoaded = true
                RecognitionRegistry.clearCache()
            }

            Log.i(TAG, "已应用资源热补丁 #${meta.patchVersion}（$extractedCount 个文件）")
            HotfixApplyResult.Applied(meta, extractedCount)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            HotfixApplyResult.Failed("应用补丁失败：${t.message ?: t::class.java.simpleName}")
        } finally {
            zipFile.delete()
            if (stagingDir.exists()) stagingDir.deleteRecursively()
        }
    }

    fun clearHotfix() {
        synchronized(lock) {
            clearHotfixLocked()
        }
    }

    private fun ensureMetaLoadedLocked() {
        if (metaLoaded) return
        metaLoaded = true
        cachedMeta = if (metaFile.isFile && metaFile.length() > 0L) {
            runCatching {
                parseHotfixMeta(metaFile.bufferedReader(Charsets.UTF_8).use { it.readText() })
            }.getOrNull()
        } else {
            null
        }
    }

    private fun clearHotfixLocked() {
        if (hotfixDir.exists()) hotfixDir.deleteRecursively()
        cachedMeta = null
        metaLoaded = true
        RecognitionRegistry.clearCache()
    }

    private fun extractAndValidateZip(zipFile: File, targetDir: File): Int? {
        var entryCount = 0
        var totalBytes = 0L
        var fileCount = 0
        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val entry = zis.nextEntry ?: break
                entryCount++
                if (entryCount > UpdateConstants.MAX_HOTFIX_ENTRIES) {
                    throw IllegalStateException("补丁包文件数超出安全上限")
                }
                if (entry.isDirectory) {
                    zis.closeEntry()
                    continue
                }
                val normalized = normalizeZipEntryPath(entry.name)
                    ?: throw IllegalStateException("补丁包包含非法或非白名单路径: ${entry.name}")
                val outFile = resolveSafeTargetFile(targetDir, normalized)
                    ?: throw IllegalStateException("补丁包路径越界: ${entry.name}")
                outFile.parentFile?.mkdirs()
                FileOutputStream(outFile).buffered().use { output ->
                    while (true) {
                        val n = zis.read(buf)
                        if (n <= 0) break
                        totalBytes += n
                        if (totalBytes > UpdateConstants.MAX_HOTFIX_EXTRACTED_BYTES) {
                            throw IllegalStateException("补丁包解压体积超出安全上限")
                        }
                        output.write(buf, 0, n)
                    }
                    output.flush()
                }
                fileCount++
                zis.closeEntry()
            }
        }
        return if (fileCount > 0) fileCount else null
    }

    companion object {
        private const val TAG = "HotfixManager"

        @Volatile
        private var instance: HotfixManager? = null

        fun get(context: Context): HotfixManager {
            return instance ?: synchronized(this) {
                instance ?: HotfixManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
