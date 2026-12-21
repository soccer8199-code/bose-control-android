package com.bosecontrol.update

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import com.bosecontrol.BuildConfig
import com.bosecontrol.bmap.update.ReleaseMetadata
import com.bosecontrol.bmap.update.UpdateLogic
import com.bosecontrol.bmap.update.UpdateUiState
import kotlinx.coroutines.launch
import java.io.File

/**
 * GitHub sideload flavor updater: checks GitHub Releases, verifies SHA-256, downloads & installs APK.
 */
class FlavorUpdateController(private val activity: ComponentActivity) : AppUpdateHost {

    override val supportsInAppApkInstall: Boolean = true

    private val mainHandler = Handler(Looper.getMainLooper())
    private val _state = mutableStateOf(UpdateUiState())
    override val state: State<UpdateUiState> = _state

    private val _showUpdateSheet = mutableStateOf(false)
    override val showUpdateSheet: State<Boolean> = _showUpdateSheet

    private var pendingInstallApk: File? = null

    private val installPermissionLauncher = activity.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val apk = pendingInstallApk
        if (apk != null && apk.exists() && UpdateChecker.canInstallPackages(activity)) {
            pendingInstallApk = null
            launchApkInstaller(apk)
        }
    }

    override fun startBackgroundCheck() {
        checkForUpdates(silent = true)
    }

    override fun onTopBarUpdateClicked() {
        _showUpdateSheet.value = true
        val cur = _state.value
        if (!cur.updateAvailable && !cur.checking && !cur.downloading) {
            checkForUpdates(silent = false)
        }
    }

    override fun onManualCheckRequested() {
        checkForUpdates(silent = false)
    }

    override fun onDownloadAndInstall(release: ReleaseMetadata) {
        if (_state.value.downloading) return
        _state.value = _state.value.copy(
            downloading = true,
            downloadProgress = 0,
            errorMessage = null,
            statusMessage = "APK 다운로드 시작..."
        )

        activity.lifecycleScope.launch {
            val res = UpdateChecker.downloadApk(activity, release) { pct ->
                mainHandler.post {
                    _state.value = _state.value.copy(downloadProgress = pct)
                }
            }
            res.onSuccess { apkFile ->
                _state.value = _state.value.copy(
                    downloading = false,
                    downloadProgress = 100,
                    statusMessage = "검증 완료! 설치 화면을 엽니다."
                )
                if (UpdateChecker.canInstallPackages(activity)) {
                    launchApkInstaller(apkFile)
                } else {
                    pendingInstallApk = apkFile
                    Toast.makeText(
                        activity,
                        "'출처를 알 수 없는 앱 설치'를 허용해 주세요.",
                        Toast.LENGTH_LONG
                    ).show()
                    installPermissionLauncher.launch(
                        UpdateChecker.createInstallPermissionIntent(activity)
                    )
                }
            }.onFailure { err ->
                _state.value = _state.value.copy(
                    downloading = false,
                    errorMessage = "다운로드 실패: ${err.message}",
                    statusMessage = null
                )
                Toast.makeText(
                    activity,
                    "업데이트 실패: ${err.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    override fun onOpenStoreOrReleasePage(url: String?) {
        UpdateChecker.openReleasePage(activity, url ?: UpdateChecker.RELEASES_PAGE_URL)
    }

    override fun dismissSheet() {
        _showUpdateSheet.value = false
    }

    private fun checkForUpdates(silent: Boolean) {
        val cur = _state.value
        if (cur.checking || cur.downloading) return

        _state.value = UpdateLogic.onCheckStarted(cur, silent = silent)
        activity.lifecycleScope.launch {
            val result = UpdateChecker.checkLatestRelease()
            result.onSuccess { release ->
                _state.value = UpdateLogic.onCheckSucceeded(
                    current = _state.value,
                    release = release,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    silent = silent
                )
            }.onFailure { err ->
                _state.value = UpdateLogic.onCheckFailed(
                    current = _state.value,
                    reason = err.message,
                    silent = silent
                )
            }
        }
    }

    private fun launchApkInstaller(apkFile: File) {
        runCatching {
            activity.startActivity(UpdateChecker.createInstallApkIntent(activity, apkFile))
        }.onFailure { err ->
            Toast.makeText(activity, "설치 화면 열기 실패: ${err.message}", Toast.LENGTH_LONG).show()
        }
    }
}
