package com.bosecontrol.bmap.update

import org.junit.Assert.*
import org.junit.Test

class UpdateLogicTest {

    @Test
    fun detectsUpdateBySemVerAndVersionCode() {
        assertTrue(UpdateLogic.isUpdateAvailable("0.1.0", 1, "v0.1.1", 2))
        assertTrue(UpdateLogic.isUpdateAvailable("0.1.0", 1, "v0.1.1", null))
        assertTrue(UpdateLogic.isUpdateAvailable("0.1.1", 2, "v0.1.1", 3))
        assertFalse(UpdateLogic.isUpdateAvailable("0.1.1", 2, "v0.1.1", 2))
        assertFalse(UpdateLogic.isUpdateAvailable("0.1.1", 2, "v0.1.0", 1))
        assertFalse(UpdateLogic.isUpdateAvailable("0.2.0", 5, "v0.1.9", 99))
    }

    @Test
    fun parsesGithubReleaseJsonWithApkAndSha256() {
        val sha = "66d020aaedace7e311334f02b789bb82fd3b58377ca7f18fa160c614752fc70c"
        val json = """
            {
              "tag_name": "v0.1.1",
              "name": "BoseControl v0.1.1",
              "html_url": "https://github.com/soccer8199-code/bose-control-android/releases/tag/v0.1.1",
              "body": "상단 AppBar 업데이트 버튼 추가\nversionCode: 2\nSHA-256: `$sha`",
              "assets": [
                {
                  "name": "BoseControl-v0.1.1-signed.apk",
                  "size": 13900000,
                  "browser_download_url": "https://example.com/BoseControl-v0.1.1-signed.apk"
                },
                {
                  "name": "SHA256SUMS.txt",
                  "size": 97,
                  "browser_download_url": "https://example.com/SHA256SUMS.txt"
                }
              ]
            }
        """.trimIndent()

        val parsed = UpdateLogic.parseReleaseJson(json, currentVersionName = "0.1.0", currentVersionCode = 1)
        assertTrue(parsed.isSuccess)
        val meta = parsed.getOrThrow()
        assertEquals("v0.1.1", meta.tagName)
        assertEquals("0.1.1", meta.versionName)
        assertEquals(2, meta.versionCode)
        assertEquals("BoseControl-v0.1.1-signed.apk", meta.apkFileName)
        assertEquals("https://example.com/BoseControl-v0.1.1-signed.apk", meta.apkDownloadUrl)
        assertEquals("https://example.com/SHA256SUMS.txt", meta.sha256SumsUrl)
        assertEquals(sha, meta.expectedSha256)
        assertTrue(meta.isNewerThanCurrent)
    }

    @Test
    fun parsesSha256SumsMatchingApkName() {
        val sha = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"
        val sums = """
            1111111111111111111111111111111111111111111111111111111111111111  other.zip
            $sha  BoseControl-v0.1.1-signed.apk
        """.trimIndent()
        assertEquals(sha, UpdateLogic.parseSha256Sums(sums, "BoseControl-v0.1.1-signed.apk"))
        assertEquals(sha, UpdateLogic.parseSha256Sums(sums, null))
    }

    @Test
    fun silentAutoCheckFailureDoesNotSurfaceErrorWhileManualCheckDoes() {
        val initial = UpdateUiState()
        val silentStart = UpdateLogic.onCheckStarted(initial, silent = true)
        assertTrue(silentStart.checking)
        assertNull(silentStart.statusMessage)

        val silentFail = UpdateLogic.onCheckFailed(silentStart, "Unable to resolve host", silent = true)
        assertFalse(silentFail.checking)
        assertNull(silentFail.errorMessage)
        assertNull(silentFail.statusMessage)

        val manualStart = UpdateLogic.onCheckStarted(silentFail, silent = false)
        assertTrue(manualStart.checking)
        assertNotNull(manualStart.statusMessage)

        val manualFail = UpdateLogic.onCheckFailed(manualStart, "HTTP 503", silent = false)
        assertFalse(manualFail.checking)
        assertEquals("HTTP 503", manualFail.errorMessage)
    }

    @Test
    fun stateTransitionsReflectUpToDateAndNewReleaseAccurately() {
        val currentRelease = ReleaseMetadata(
            tagName = "v0.1.1",
            versionName = "0.1.1",
            versionCode = 2,
            title = "BoseControl v0.1.1",
            releaseNotes = "",
            htmlUrl = "https://github.com/soccer8199-code/bose-control-android/releases/tag/v0.1.1",
            apkDownloadUrl = "https://example.com/a.apk",
            apkFileName = "BoseControl-v0.1.1-signed.apk",
            apkSizeBytes = 13900000L,
            expectedSha256 = null,
            sha256SumsUrl = null,
            isNewerThanCurrent = false
        )

        val upToDateManual = UpdateLogic.onCheckSucceeded(
            current = UpdateUiState(checking = true),
            release = currentRelease,
            currentVersionName = "0.1.1",
            silent = false
        )
        assertFalse(upToDateManual.checking)
        assertFalse(upToDateManual.updateAvailable)
        assertTrue(upToDateManual.statusMessage!!.contains("0.1.1"))

        val newerRelease = currentRelease.copy(tagName = "v0.2.0", versionName = "0.2.0", versionCode = 3, isNewerThanCurrent = true)
        val silentFound = UpdateLogic.onCheckSucceeded(
            current = UpdateUiState(checking = true),
            release = newerRelease,
            currentVersionName = "0.1.1",
            silent = true
        )
        assertTrue(silentFound.updateAvailable)
        assertEquals("v0.2.0", silentFound.latestRelease?.tagName)
        assertTrue(silentFound.statusMessage!!.contains("v0.2.0"))
    }
}
