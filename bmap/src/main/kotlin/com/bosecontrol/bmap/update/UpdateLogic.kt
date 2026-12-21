package com.bosecontrol.bmap.update

import org.json.JSONObject

data class ReleaseMetadata(
    val tagName: String,
    val versionName: String,
    val versionCode: Int?,
    val title: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long,
    val expectedSha256: String?,
    val sha256SumsUrl: String?,
    val isNewerThanCurrent: Boolean
)

data class UpdateUiState(
    val checking: Boolean = false,
    val downloading: Boolean = false,
    val downloadProgress: Int = 0,
    val updateAvailable: Boolean = false,
    val latestRelease: ReleaseMetadata? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val hasCheckedOnce: Boolean = false
)

object UpdateLogic {
    private val VERSION_CODE_REGEX = Regex("""(?im)\bversionCode\s*[:=]\s*(\d+)""")
    private val SHA256_BODY_REGEX = Regex("""(?im)\bSHA-?256\s*[:=]\s*`?([a-fA-F0-9]{64})`?""")
    private val SHA256_LINE_REGEX = Regex("""^\s*([a-fA-F0-9]{64})\s+\*?(.+?)\s*$""")

    fun isUpdateAvailable(
        currentVersionName: String,
        currentVersionCode: Int,
        latestTagName: String,
        latestVersionCode: Int?
    ): Boolean {
        if (SemVer.isNewer(latestTagName, currentVersionName)) {
            return true
        }
        val candSemVer = SemVer.parse(latestTagName)
        val currSemVer = SemVer.parse(currentVersionName)
        // If semver is equal (or unparseable), fall back to versionCode if provided
        if (latestVersionCode != null && (candSemVer == null || currSemVer == null || candSemVer == currSemVer)) {
            return latestVersionCode > currentVersionCode
        }
        return false
    }

    fun parseReleaseJson(
        jsonString: String,
        currentVersionName: String,
        currentVersionCode: Int,
        defaultReleasesUrl: String = "https://github.com/soccer8199-code/bose-control-android/releases"
    ): Result<ReleaseMetadata> = runCatching {
        val root = JSONObject(jsonString)
        val tagName = root.optString("tag_name", "").trim()
        require(tagName.isNotEmpty()) { "릴리즈 태그(tag_name)가 비어 있습니다." }

        val title = root.optString("name", tagName).trim().ifEmpty { tagName }
        val body = root.optString("body", "").trim()
        val htmlUrl = root.optString("html_url", defaultReleasesUrl).trim().ifEmpty { defaultReleasesUrl }

        val parsedVersionCode = VERSION_CODE_REGEX.find(body)?.groupValues?.get(1)?.toIntOrNull()
        val shaFromBody = SHA256_BODY_REGEX.find(body)?.groupValues?.get(1)?.lowercase()

        var apkUrl: String? = null
        var apkName: String? = null
        var apkSize = 0L
        var shaSumsUrl: String? = null

        val assets = root.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "").trim()
                val url = asset.optString("browser_download_url", "").trim()
                if (name.endsWith(".apk", ignoreCase = true) && apkUrl == null && url.isNotEmpty()) {
                    apkName = name
                    apkUrl = url
                    apkSize = asset.optLong("size", 0L)
                } else if (name.equals("SHA256SUMS.txt", ignoreCase = true) && url.isNotEmpty()) {
                    shaSumsUrl = url
                }
            }
        }

        val versionName = tagName.removePrefix("v").removePrefix("V")
        val isNewer = isUpdateAvailable(
            currentVersionName = currentVersionName,
            currentVersionCode = currentVersionCode,
            latestTagName = tagName,
            latestVersionCode = parsedVersionCode
        )

        ReleaseMetadata(
            tagName = tagName,
            versionName = versionName,
            versionCode = parsedVersionCode,
            title = title,
            releaseNotes = body,
            htmlUrl = htmlUrl,
            apkDownloadUrl = apkUrl,
            apkFileName = apkName,
            apkSizeBytes = apkSize,
            expectedSha256 = shaFromBody,
            sha256SumsUrl = shaSumsUrl,
            isNewerThanCurrent = isNewer
        )
    }

    fun parseSha256Sums(content: String, apkFileName: String? = null): String? {
        val parsed = content.lineSequence()
            .mapNotNull { line ->
                val m = SHA256_LINE_REGEX.find(line) ?: return@mapNotNull null
                m.groupValues[1].lowercase() to m.groupValues[2].trim()
            }
            .toList()
        if (parsed.isEmpty()) return null

        if (!apkFileName.isNullOrBlank()) {
            parsed.firstOrNull { (_, file) ->
                file.equals(apkFileName, ignoreCase = true) ||
                    file.endsWith("/$apkFileName", ignoreCase = true)
            }?.let { return it.first }
        }

        parsed.firstOrNull { (_, file) -> file.endsWith(".apk", ignoreCase = true) }
            ?.let { return it.first }

        return parsed.first().first
    }

    fun onCheckStarted(current: UpdateUiState, silent: Boolean): UpdateUiState = current.copy(
        checking = true,
        errorMessage = if (silent) current.errorMessage else null,
        statusMessage = if (silent) current.statusMessage else "최신 버전을 확인하는 중..."
    )

    fun onCheckSucceeded(
        current: UpdateUiState,
        release: ReleaseMetadata,
        currentVersionName: String,
        silent: Boolean
    ): UpdateUiState = current.copy(
        checking = false,
        hasCheckedOnce = true,
        updateAvailable = release.isNewerThanCurrent,
        latestRelease = release,
        errorMessage = null,
        statusMessage = when {
            release.isNewerThanCurrent -> "새 버전 ${release.tagName}을 설치할 수 있습니다."
            !silent -> "현재 최신 버전(v$currentVersionName)입니다."
            else -> current.statusMessage
        }
    )

    fun onCheckFailed(
        current: UpdateUiState,
        reason: String?,
        silent: Boolean
    ): UpdateUiState = if (silent) {
        // Silent background check failures are intentionally ignored without user-facing errors
        current.copy(checking = false)
    } else {
        current.copy(
            checking = false,
            errorMessage = reason?.takeIf { it.isNotBlank() } ?: "업데이트 확인에 실패했습니다.",
            statusMessage = null
        )
    }
}
