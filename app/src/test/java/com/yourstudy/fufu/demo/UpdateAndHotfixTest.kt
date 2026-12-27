package com.yourstudy.fufu.demo

import com.yourstudy.fufu.demo.data.config.MuffinConfig
import com.yourstudy.fufu.demo.data.update.HotfixMeta
import com.yourstudy.fufu.demo.data.update.ReleaseAsset
import com.yourstudy.fufu.demo.data.update.ReleaseInfo
import com.yourstudy.fufu.demo.data.update.applyMirrorPrefix
import com.yourstudy.fufu.demo.data.update.computeSha256Hex
import com.yourstudy.fufu.demo.data.update.isAllowedDownloadUrl
import com.yourstudy.fufu.demo.data.update.isNewerVersion
import com.yourstudy.fufu.demo.data.update.isSafeZipEntryPath
import com.yourstudy.fufu.demo.data.update.normalizeZipEntryPath
import com.yourstudy.fufu.demo.data.update.parseGitHubReleaseJson
import com.yourstudy.fufu.demo.data.update.parseGitHubReleaseListJson
import com.yourstudy.fufu.demo.data.update.parseHotfixManifest
import com.yourstudy.fufu.demo.data.update.parseHotfixMeta
import com.yourstudy.fufu.demo.data.update.parseSemVer
import com.yourstudy.fufu.demo.data.update.parseSha256Sums
import com.yourstudy.fufu.demo.data.update.resolveSafeTargetFile
import com.yourstudy.fufu.demo.data.update.sanitizeMirrorPrefix
import com.yourstudy.fufu.demo.data.update.selectAbiApkAsset
import com.yourstudy.fufu.demo.data.update.selectLatestSemVerRelease
import com.yourstudy.fufu.demo.data.update.serializeHotfixMeta
import com.yourstudy.fufu.demo.data.update.shouldApplyHotfix
import com.yourstudy.fufu.demo.data.update.shouldClearHotfixOnUpgrade
import com.yourstudy.fufu.demo.data.update.verifySha256Hex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UpdateAndHotfixTest {

    private val sampleHash = "0f3b5e91fed7612b9d3f101937cf8e9914f31e021116b113ecd3bc55967037ed"

    @Test
    fun semVer_parsingAndComparison() {
        val v200 = parseSemVer("v2.0.0")
        assertNotNull(v200)
        assertEquals(2, v200!!.major)
        assertEquals(0, v200.minor)
        assertEquals(0, v200.patch)
        assertNull(parseSemVer("hotfix-latest"))
        assertEquals(parseSemVer("2.1.0"), parseSemVer("V2.1"))

        assertFalse(isNewerVersion("2.0.0", "v2.0.0"))
        assertTrue(isNewerVersion("2.0.0", "v2.0.1"))
        assertFalse(isNewerVersion("2.0.0", "v1.9.9"))
        assertTrue(isNewerVersion("2.0.0-beta.1", "2.0.0"))
        assertFalse(isNewerVersion("2.0.0", "2.0.0-beta.1"))
    }

    @Test
    fun releaseJson_parsesAndFiltersNonSemVerTags() {
        val listJson = """
            [
              {
                "tag_name": "hotfix-latest",
                "html_url": "https://github.com/Zhengzihao-123/MuffinAssistant/releases/tag/hotfix-latest",
                "draft": false,
                "prerelease": false,
                "assets": []
              },
              {
                "tag_name": "v2.1.0-rc.1",
                "draft": false,
                "prerelease": true,
                "assets": []
              },
              {
                "tag_name": "v2.0.1",
                "html_url": "https://github.com/Zhengzihao-123/MuffinAssistant/releases/tag/v2.0.1",
                "body": "修复识别模板",
                "draft": false,
                "prerelease": false,
                "assets": [
                  {
                    "name": "MuffinAssistant-v2.0.1-x86_64-release.apk",
                    "browser_download_url": "https://github.com/Zhengzihao-123/MuffinAssistant/releases/download/v2.0.1/MuffinAssistant-v2.0.1-x86_64-release.apk",
                    "size": 82663759
                  },
                  {
                    "name": "evil-http.apk",
                    "browser_download_url": "http://example.com/evil.apk",
                    "size": 123
                  }
                ]
              }
            ]
        """.trimIndent()

        val releases = parseGitHubReleaseListJson(listJson)
        assertEquals(3, releases.size)
        val best = selectLatestSemVerRelease(releases)
        assertNotNull(best)
        assertEquals("v2.0.1", best!!.tagName)
        assertEquals(1, best.assets.size) // http 资产被过滤

        val single = parseGitHubReleaseJson("""{"tag_name":"v2.0.0","assets":[]}""")
        assertEquals("2.0.0", single!!.versionName)
    }

    @Test
    fun abiSelection_prefersMatchingAbiAndFallsBackUniversal() {
        val x86 = ReleaseAsset("MuffinAssistant-v2.0.0-x86_64-release.apk", "https://github.com/a", 10)
        val arm = ReleaseAsset("MuffinAssistant-v2.0.0-arm64-v8a-release.apk", "https://github.com/b", 10)
        val univ = ReleaseAsset("MuffinAssistant-v2.0.0-release.apk", "https://github.com/c", 10)

        assertEquals(x86, selectAbiApkAsset(listOf(arm, x86), listOf("x86_64", "x86")))
        assertEquals(arm, selectAbiApkAsset(listOf(x86, arm), listOf("arm64-v8a", "armeabi-v7a")))
        assertEquals(univ, selectAbiApkAsset(listOf(x86, univ), listOf("armeabi-v7a")))
        assertNull(selectAbiApkAsset(listOf(x86), listOf("armeabi-v7a")))
    }

    @Test
    fun sha256Sums_parsesStandardFormats() {
        val text = """
            # comment line
            ${sampleHash.uppercase()}  MuffinAssistant-v2.0.0-x86_64-release.apk
            9f0480229ffdb76a9073d832e5a2c0931ac354cb7ebc4af42b450f51e123277b *./MuffinAssistant-v2.0.0-arm64-v8a-release.apk
        """.trimIndent()
        val map = parseSha256Sums(text)
        assertEquals(sampleHash, map["MuffinAssistant-v2.0.0-x86_64-release.apk"])
        assertEquals(
            "9f0480229ffdb76a9073d832e5a2c0931ac354cb7ebc4af42b450f51e123277b",
            map["MuffinAssistant-v2.0.0-arm64-v8a-release.apk"]
        )
    }

    @Test
    fun mirrorPrefix_onlyAllowsHttpsAndGitHubUrls() {
        assertEquals("", sanitizeMirrorPrefix("http://insecure.mirror/"))
        assertEquals("https://gh.example.com/", sanitizeMirrorPrefix("https://gh.example.com"))

        val ghUrl = "https://github.com/Zhengzihao-123/MuffinAssistant/releases/download/v2.0.0/a.apk"
        val mirrored = applyMirrorPrefix(ghUrl, "https://gh.example.com")
        assertEquals("https://gh.example.com/$ghUrl", mirrored)
        assertEquals(mirrored, applyMirrorPrefix(mirrored, "https://gh.example.com/"))

        val apiUrl = "https://api.github.com/repos/Zhengzihao-123/MuffinAssistant/releases/latest"
        assertEquals(apiUrl, applyMirrorPrefix(apiUrl, "https://gh.example.com"))

        assertTrue(isAllowedDownloadUrl(ghUrl))
        assertTrue(isAllowedDownloadUrl(mirrored, "https://gh.example.com"))
        assertFalse(isAllowedDownloadUrl("https://evil.example.com/a.apk", "https://gh.example.com"))
        assertFalse(isAllowedDownloadUrl("http://github.com/a.apk"))
    }

    @Test
    fun hotfixManifest_andMetaRoundTrip() {
        val manifestJson = """
            {
              "baseVersionCode": 5,
              "patchVersion": 2,
              "sha256": "$sampleHash",
              "url": "https://github.com/Zhengzihao-123/MuffinAssistant/releases/download/hotfix-latest/patch.zip",
              "note": "修复\"仓鼠球\"识别模板",
              "sizeBytes": 12345
            }
        """.trimIndent()
        val manifest = parseHotfixManifest(manifestJson)
        assertNotNull(manifest)
        assertEquals(5, manifest!!.baseVersionCode)
        assertEquals(2, manifest.patchVersion)
        assertTrue(shouldApplyHotfix(installedVersionCode = 5, currentPatchVersion = 1, manifest = manifest))
        assertFalse(shouldApplyHotfix(installedVersionCode = 5, currentPatchVersion = 2, manifest = manifest))
        assertFalse(shouldApplyHotfix(installedVersionCode = 6, currentPatchVersion = 0, manifest = manifest))

        // HTTP URL or short SHA must be rejected
        assertNull(
            parseHotfixManifest(
                """{"baseVersionCode":5,"patchVersion":2,"sha256":"abc","url":"https://github.com/a.zip"}"""
            )
        )
        assertNull(
            parseHotfixManifest(
                """{"baseVersionCode":5,"patchVersion":2,"sha256":"$sampleHash","url":"http://github.com/a.zip"}"""
            )
        )

        val meta = HotfixMeta(
            baseVersionCode = 5,
            patchVersion = 2,
            sha256 = sampleHash,
            note = "修复\"弹窗\"\n换行测试",
            updatedAt = 1798379000L
        )
        val parsedMeta = parseHotfixMeta(serializeHotfixMeta(meta))
        assertEquals(meta, parsedMeta)
        assertFalse(shouldClearHotfixOnUpgrade(5, parsedMeta))
        assertTrue(shouldClearHotfixOnUpgrade(6, parsedMeta))
    }

    @Test
    fun zipEntryGuard_blocksZipSlipAndDisallowedTypes() {
        assertEquals("templates/muffin/btn_ok.png", normalizeZipEntryPath("./templates\\muffin/btn_ok.png"))
        assertEquals("recognition/muffin_recognition.json", normalizeZipEntryPath("recognition/muffin_recognition.json"))
        assertTrue(isSafeZipEntryPath("templates/muffin/test.webp"))

        assertFalse(isSafeZipEntryPath("../evil.png"))
        assertFalse(isSafeZipEntryPath("templates/../../evil.png"))
        assertFalse(isSafeZipEntryPath("/etc/passwd"))
        assertFalse(isSafeZipEntryPath("C:/windows/a.png"))
        assertFalse(isSafeZipEntryPath("classes.dex"))
        assertFalse(isSafeZipEntryPath("templates/evil.sh"))
        assertFalse(isSafeZipEntryPath("recognition/other.json"))

        val tempBase = File(System.getProperty("java.io.tmpdir"), "fufu_hotfix_guard_test")
        assertNotNull(resolveSafeTargetFile(tempBase, "templates/muffin/btn_ok.png"))
        assertNull(resolveSafeTargetFile(tempBase, "templates/../evil.png"))
    }

    @Test
    fun sha256FileVerification_detectsTampering() {
        val temp = File.createTempFile("fufu_sha_test", ".bin")
        try {
            temp.writeBytes("muffin-hotfix-payload".toByteArray(Charsets.UTF_8))
            val actual = computeSha256Hex(temp)
            assertTrue(verifySha256Hex(temp, actual))
            assertTrue(verifySha256Hex(temp, actual.uppercase()))
            assertFalse(verifySha256Hex(temp, "0".repeat(64)))
            assertFalse(verifySha256Hex(temp, "short"))
        } finally {
            temp.delete()
        }
    }

    @Test
    fun muffinConfig_updateFieldsDefaultAndSanitize() {
        val def = MuffinConfig()
        assertFalse(def.autoCheckUpdate)
        assertEquals("", def.githubMirrorPrefix)

        val sanitized = MuffinConfig.sanitize(
            def.copy(githubMirrorPrefix = "  https://mirror.example.com/" + "a".repeat(250))
        )
        assertFalse(sanitized.githubMirrorPrefix.startsWith(" "))
        assertEquals(200, sanitized.githubMirrorPrefix.length)
    }
}
