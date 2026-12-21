package com.bosecontrol.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.bosecontrol.BuildConfig
import com.bosecontrol.bmap.update.ReleaseMetadata
import com.bosecontrol.bmap.update.UpdateLogic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * GitHub sideload flavor in-app APK updater (excluded from Google Play flavor at compile time).
 */
object UpdateChecker {
    const val REPO_OWNER = "soccer8199-code"
    const val REPO_NAME = "bose-control-android"
    const val LATEST_RELEASE_API =
        "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val RELEASES_PAGE_URL =
        "https://github.com/$REPO_OWNER/$REPO_NAME/releases"
    const val MIN_VALID_APK_BYTES = 100_000L

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 25_000
    private const val MAX_REDIRECTS = 5

    suspend fun checkLatestRelease(): Result<ReleaseMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val body = fetchText(LATEST_RELEASE_API, acceptHeader = "application/vnd.github+json")
            var info = UpdateLogic.parseReleaseJson(
                jsonString = body,
                currentVersionName = BuildConfig.VERSION_NAME,
                currentVersionCode = BuildConfig.VERSION_CODE,
                defaultReleasesUrl = RELEASES_PAGE_URL
            ).getOrThrow()

            if (info.expectedSha256 == null && !info.sha256SumsUrl.isNullOrBlank()) {
                val sumsText = runCatching { fetchText(info.sha256SumsUrl!!) }.getOrNull()
                if (!sumsText.isNullOrBlank()) {
                    val parsedSha = UpdateLogic.parseSha256Sums(sumsText, info.apkFileName)
                    if (parsedSha != null) {
                        info = info.copy(expectedSha256 = parsedSha)
                    }
                }
            }
            info
        }
    }

    suspend fun downloadApk(
        context: Context,
        release: ReleaseMetadata,
        onProgress: (Int) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val downloadUrl = release.apkDownloadUrl
                ?: throw IllegalStateException("릴리즈에 다운로드 가능한 APK가 없습니다.")
            val fileName = release.apkFileName ?: "BoseControl-${release.tagName}.apk"

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { old ->
                if (old.name.endsWith(".part")) old.delete()
            }

            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val tempFile = File(updatesDir, "$safeName.part")
            val destFile = File(updatesDir, safeName)

            val conn = openFollowingRedirects(downloadUrl, acceptHeader = "application/octet-stream")
            try {
                val code = conn.responseCode
                require(code in 200..299) { "APK 다운로드 실패 (HTTP $code)" }

                val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes
                var readSoFar = 0L
                var lastPct = -1

                BufferedInputStream(conn.inputStream).use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            readSoFar += n
                            if (total > 0) {
                                val pct = ((readSoFar * 100L) / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
            } finally {
                conn.disconnect()
            }

            val fileSize = tempFile.length()
            if (fileSize <= MIN_VALID_APK_BYTES) {
                tempFile.delete()
                throw IllegalStateException("다운로드된 APK 크기가 비정상적입니다 (${fileSize}B).")
            }
            val expectedSha = release.expectedSha256?.trim()?.lowercase()
            if (!expectedSha.isNullOrEmpty() && expectedSha.length == 64) {
                val actualSha = computeSha256(tempFile).lowercase()
                if (actualSha != expectedSha) {
                    tempFile.delete()
                    throw IllegalStateException(
                        "APK SHA-256 무결성 검증 실패 (기대 ${expectedSha.take(10)}…, 실제 ${actualSha.take(10)}…)"
                    )
                }
            }

            if (destFile.exists()) destFile.delete()
            check(tempFile.renameTo(destFile)) { "다운로드 파일 저장에 실패했습니다." }
            onProgress(100)
            destFile
        }
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = fis.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun createInstallPermissionIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    fun createInstallApkIntent(context: Context, apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun openReleasePage(context: Context, url: String = RELEASES_PAGE_URL) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    private fun fetchText(urlString: String, acceptHeader: String = "*/*"): String {
        val conn = openFollowingRedirects(urlString, acceptHeader)
        return try {
            val code = conn.responseCode
            require(code in 200..299) { "GitHub API 응답 오류 (HTTP $code)" }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun openFollowingRedirects(urlString: String, acceptHeader: String): HttpURLConnection {
        var currentUrl = urlString
        repeat(MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", "BoseControl-Android/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", acceptHeader)
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                require(!location.isNullOrBlank()) { "리다이렉트 위치가 비어 있습니다." }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("리다이렉트 횟수 제한을 초과했습니다.")
    }
}
