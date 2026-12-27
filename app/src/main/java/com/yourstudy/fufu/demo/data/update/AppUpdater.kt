package com.yourstudy.fufu.demo.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.yourstudy.fufu.demo.data.image.parseJsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long
)

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val htmlUrl: String,
    val body: String,
    val assets: List<ReleaseAsset>,
    val isDraft: Boolean = false,
    val isPreRelease: Boolean = false
)

data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null
) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        return when {
            preRelease == null && other.preRelease == null -> 0
            preRelease == null -> 1 // 正式版 > 预发布版
            other.preRelease == null -> -1
            else -> preRelease.compareTo(other.preRelease)
        }
    }
}

sealed class ReleaseCheckResult {
    data class UpToDate(val currentVersion: String, val latestVersion: String) : ReleaseCheckResult()
    data class UpdateAvailable(
        val currentVersion: String,
        val release: ReleaseInfo,
        val apkAsset: ReleaseAsset?,
        val sha256Asset: ReleaseAsset?
    ) : ReleaseCheckResult()
    data class Error(val message: String) : ReleaseCheckResult()
}

sealed class ApkDownloadResult {
    data class Ready(val apkFile: File, val versionName: String) : ApkDownloadResult()
    data class Failed(val message: String) : ApkDownloadResult()
}

private val SEMVER_REGEX = Regex("""^[vV]?(\d+)\.(\d+)(?:\.(\d+))?(?:-([0-9A-Za-z.-]+))?(?:\+[0-9A-Za-z.-]+)?$""")
private val SHA256_LINE_REGEX = Regex("""^([0-9a-fA-F]{64})\s+\*?(.+)$""")
private val KNOWN_ABI_MARKERS = listOf("x86_64", "arm64-v8a", "armeabi-v7a", "x86")

fun parseSemVer(raw: String): SemVer? {
    val match = SEMVER_REGEX.matchEntire(raw.trim()) ?: return null
    val major = match.groupValues[1].toIntOrNull() ?: return null
    val minor = match.groupValues[2].toIntOrNull() ?: return null
    val patch = match.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
    val pre = match.groupValues[4].takeIf { it.isNotEmpty() }
    return SemVer(major, minor, patch, pre)
}

fun isNewerVersion(current: String, latest: String): Boolean {
    val cur = parseSemVer(current) ?: return false
    val lat = parseSemVer(latest) ?: return false
    return lat > cur
}

fun parseGitHubReleaseObject(obj: Map<*, *>): ReleaseInfo? {
    val tagName = (obj["tag_name"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val versionName = tagName.removePrefix("v").removePrefix("V")
    val htmlUrl = (obj["html_url"] as? String)?.trim()
        ?.takeIf { isHttpsUrl(it) } ?: UpdateConstants.LATEST_RELEASE_PAGE
    val body = (obj["body"] as? String).orEmpty().trim()
    val isDraft = obj["draft"] as? Boolean ?: false
    val isPreRelease = obj["prerelease"] as? Boolean ?: false
    val assetsRaw = obj["assets"] as? List<*> ?: emptyList<Any>()
    val assets = assetsRaw.mapNotNull { item ->
        val a = item as? Map<*, *> ?: return@mapNotNull null
        val name = (a["name"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val url = (a["browser_download_url"] as? String)?.trim() ?: return@mapNotNull null
        if (!isHttpsUrl(url)) return@mapNotNull null
        val size = ((a["size"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L)
        ReleaseAsset(name = name, downloadUrl = url, sizeBytes = size)
    }
    return ReleaseInfo(
        tagName = tagName,
        versionName = versionName,
        htmlUrl = htmlUrl,
        body = body,
        assets = assets,
        isDraft = isDraft,
        isPreRelease = isPreRelease
    )
}

fun parseGitHubReleaseJson(json: String): ReleaseInfo? {
    val obj = parseJsonObject(json) ?: return null
    return parseGitHubReleaseObject(obj)
}

/**
 * 从 Release 列表中挑选最高语义化版本的正式包（自动忽略草稿、预发布和 hotfix-latest 等非版本标签）。
 */
fun selectLatestSemVerRelease(releases: List<ReleaseInfo>): ReleaseInfo? =
    releases
        .filter { !it.isDraft && !it.isPreRelease }
        .mapNotNull { rel -> parseSemVer(rel.tagName)?.let { ver -> ver to rel } }
        .maxByOrNull { it.first }
        ?.second

fun parseGitHubReleaseListJson(json: String): List<ReleaseInfo> {
    val trimmed = json.trim()
    if (!trimmed.startsWith("[")) return emptyList()
    val wrapped = parseJsonObject("{\"items\":$trimmed}") ?: return emptyList()
    val items = wrapped["items"] as? List<*> ?: return emptyList()
    return items.mapNotNull { item -> (item as? Map<*, *>)?.let(::parseGitHubReleaseObject) }
}

/**
 * 按设备 ABI 优先级挑选最合适的 Release APK；未命中分包时回退通用包。
 */
fun selectAbiApkAsset(assets: List<ReleaseAsset>, supportedAbis: List<String>): ReleaseAsset? {
    val apkAssets = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
    if (apkAssets.isEmpty()) return null
    for (abi in supportedAbis) {
        val exact = apkAssets.firstOrNull {
            it.name.contains("-$abi-", ignoreCase = true) ||
                it.name.contains("_${abi}_", ignoreCase = true) ||
                it.name.contains("-$abi.", ignoreCase = true)
        }
        if (exact != null) return exact
    }
    return apkAssets.firstOrNull { asset ->
        KNOWN_ABI_MARKERS.none { marker -> asset.name.contains(marker, ignoreCase = true) }
    }
}

/**
 * 解析标准 `SHA256SUMS.txt` 内容（支持 `hash  file` 与 `hash *file`）。
 */
fun parseSha256Sums(text: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for (line in text.lineSequence()) {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
        val match = SHA256_LINE_REGEX.matchEntire(trimmed) ?: continue
        val hash = match.groupValues[1].lowercase(Locale.ROOT)
        val fileName = match.groupValues[2].trim().substringAfterLast('/').substringAfterLast('\\')
        if (fileName.isNotEmpty()) {
            out[fileName] = hash
        }
    }
    return out
}

/**
 * Layer 2 应用内 GitHub Release 更新器：
 * - 查询 `releases/latest`
 * - 按 ABI 自动选包并强制校验 `SHA256SUMS.txt`
 * - 校验证书与包名后通过 FileProvider 调起系统安装器
 */
class AppUpdater(private val context: Context) {

    private val appContext = context.applicationContext
    private val updateCacheDir = File(appContext.cacheDir, "updates")

    fun getInstalledVersion(): Pair<Int, String> = readInstalledVersion(appContext)

    fun canInstallPackages(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    fun createInstallUnknownAppsIntent(): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun createInstallApkIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun cleanupOldDownloads() {
        runCatching {
            if (!updateCacheDir.isDirectory) return
            val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
            updateCacheDir.listFiles()?.forEach { file ->
                if (file.lastModified() < cutoff || file.name.endsWith(".part")) {
                    file.delete()
                }
            }
        }
    }

    suspend fun checkLatestRelease(): ReleaseCheckResult {
        val (_, currentVersion) = getInstalledVersion()
        val headers = mapOf(
            "Accept" to "application/vnd.github+json",
            "User-Agent" to "MuffinAssistant/$currentVersion"
        )
        return when (val res = UpdateHttp.fetchText(UpdateConstants.LATEST_RELEASE_API, headers = headers)) {
            is HttpTextResult.HttpError -> {
                val msg = when (res.code) {
                    403, 429 -> "GitHub API 访问频率受限，请稍后再试或点击浏览器前往发布页"
                    404 -> "暂未找到已发布的版本"
                    else -> "检查更新失败（HTTP ${res.code}）"
                }
                ReleaseCheckResult.Error(msg)
            }
            is HttpTextResult.Failure ->
                ReleaseCheckResult.Error("连接 GitHub 失败：${res.message}")
            is HttpTextResult.Success -> {
                var release = parseGitHubReleaseJson(res.body)
                if (release == null || parseSemVer(release.tagName) == null) {
                    // 若 latest 恰好指向 hotfix-latest 等非版本标签，回退枚举最近 10 个 Release 挑选最高正式版
                    val listUrl = "https://api.github.com/repos/${UpdateConstants.REPO_OWNER}/${UpdateConstants.REPO_NAME}/releases?per_page=10"
                    val listRes = UpdateHttp.fetchText(listUrl, headers = headers)
                    if (listRes is HttpTextResult.Success) {
                        release = selectLatestSemVerRelease(parseGitHubReleaseListJson(listRes.body))
                    }
                }
                if (release == null) {
                    return ReleaseCheckResult.Error("未解析到有效的正式版 Release")
                }
                if (!isNewerVersion(currentVersion, release.tagName)) {
                    ReleaseCheckResult.UpToDate(currentVersion, release.tagName)
                } else {
                    val abis = Build.SUPPORTED_ABIS.toList()
                    val apkAsset = selectAbiApkAsset(release.assets, abis)
                    val shaAsset = release.assets.firstOrNull {
                        it.name.equals("SHA256SUMS.txt", ignoreCase = true)
                    }
                    ReleaseCheckResult.UpdateAvailable(
                        currentVersion = currentVersion,
                        release = release,
                        apkAsset = apkAsset,
                        sha256Asset = shaAsset
                    )
                }
            }
        }
    }

    suspend fun downloadAndVerifyApk(
        release: ReleaseInfo,
        apkAsset: ReleaseAsset,
        sha256Asset: ReleaseAsset?,
        mirrorPrefix: String = "",
        onProgress: (Int) -> Unit = {}
    ): ApkDownloadResult = withContext(Dispatchers.IO) {
        if (sha256Asset == null) {
            return@withContext ApkDownloadResult.Failed(
                "该版本缺少 SHA256SUMS.txt 校验文件，已禁止自动安装，请使用浏览器前往发布页"
            )
        }
        val shaUrl = applyMirrorPrefix(sha256Asset.downloadUrl, mirrorPrefix)
        if (!isAllowedDownloadUrl(shaUrl, mirrorPrefix)) {
            return@withContext ApkDownloadResult.Failed("校验文件下载地址不在允许的 HTTPS 域名范围内")
        }
        val (_, currentVersion) = getInstalledVersion()
        val headers = mapOf("User-Agent" to "MuffinAssistant/$currentVersion")
        val expectedSha = when (val shaRes = UpdateHttp.fetchText(shaUrl, headers = headers, maxBytes = 256 * 1024L)) {
            is HttpTextResult.HttpError ->
                return@withContext ApkDownloadResult.Failed("获取 SHA256 校验文件失败（HTTP ${shaRes.code}）")
            is HttpTextResult.Failure ->
                return@withContext ApkDownloadResult.Failed("获取 SHA256 校验文件失败：${shaRes.message}")
            is HttpTextResult.Success -> {
                val map = parseSha256Sums(shaRes.body)
                map[apkAsset.name]
                    ?: return@withContext ApkDownloadResult.Failed("SHA256SUMS.txt 中未找到 ${apkAsset.name}")
            }
        }

        val apkUrl = applyMirrorPrefix(apkAsset.downloadUrl, mirrorPrefix)
        if (!isAllowedDownloadUrl(apkUrl, mirrorPrefix)) {
            return@withContext ApkDownloadResult.Failed("APK 下载地址不在允许的 HTTPS 域名范围内")
        }
        val safeName = apkAsset.name.replace(Regex("""[^A-Za-z0-9._-]"""), "_")
        val destFile = File(updateCacheDir, safeName)

        when (val dl = UpdateHttp.downloadToFile(
            url = apkUrl,
            destFile = destFile,
            headers = headers,
            maxBytes = UpdateConstants.MAX_APK_BYTES,
            onProgress = onProgress
        )) {
            is HttpFileResult.HttpError ->
                return@withContext ApkDownloadResult.Failed("下载安装包失败（HTTP ${dl.code}）")
            is HttpFileResult.Failure ->
                return@withContext ApkDownloadResult.Failed("下载安装包失败：${dl.message}")
            is HttpFileResult.Success -> Unit
        }

        if (!verifySha256Hex(destFile, expectedSha)) {
            destFile.delete()
            return@withContext ApkDownloadResult.Failed("安装包 SHA-256 校验失败，已删除文件")
        }

        val verifyMsg = verifyArchivePackage(destFile)
        if (verifyMsg != null) {
            destFile.delete()
            return@withContext ApkDownloadResult.Failed(verifyMsg)
        }

        ApkDownloadResult.Ready(destFile, release.tagName)
    }

    private fun verifyArchivePackage(apkFile: File): String? {
        val pm = appContext.packageManager
        val sigFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, sigFlag)
            ?: return "下载的安装包无法解析，请改用浏览器下载"
        if (archiveInfo.packageName != appContext.packageName) {
            return "安装包应用标识不匹配（${archiveInfo.packageName}），已拒绝安装"
        }
        val (installedCode, _) = getInstalledVersion()
        val archiveCode = extractVersionCode(archiveInfo)
        if (archiveCode < installedCode) {
            return "安装包版本（build $archiveCode）低于当前版本（build $installedCode），已拒绝降级"
        }
        val installedCerts = readCertSha256Set(readPackageInfo(pm, appContext.packageName, sigFlag))
        val archiveCerts = readCertSha256Set(archiveInfo)
        if (installedCerts.isNotEmpty() && archiveCerts.isNotEmpty() && installedCerts != archiveCerts) {
            return "安装包签名与当前版本不一致（可能是测试版与正式版混装），请先备份配置或通过浏览器下载安装"
        }
        return null
    }

    private fun readPackageInfo(pm: PackageManager, pkg: String, flags: Int): PackageInfo? =
        runCatching { pm.getPackageInfo(pkg, flags) }.getOrNull()

    private fun readCertSha256Set(info: PackageInfo?): Set<String> {
        if (info == null) return emptySet()
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
            else signingInfo.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        } ?: return emptySet()
        return sigs.map { sig ->
            val digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
            digest.joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    companion object {
        fun readInstalledVersion(context: Context): Pair<Int, String> = runCatching {
            val pm = context.packageManager
            val info = pm.getPackageInfo(context.packageName, 0)
            val code = extractVersionCode(info)
            val name = info.versionName ?: "0.0.0"
            code to name
        }.getOrDefault(0 to "0.0.0")

        private fun extractVersionCode(info: PackageInfo): Int =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                info.versionCode
            }
    }
}
