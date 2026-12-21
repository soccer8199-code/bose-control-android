package com.bosecontrol

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import com.bosecontrol.bmap.update.ReleaseMetadata
import com.bosecontrol.bmap.update.UpdateLogic
import com.bosecontrol.bmap.update.UpdateUiState
import com.bosecontrol.data.BoseControllerRepository
import com.bosecontrol.ui.BoseControlApp
import com.bosecontrol.ui.theme.BoseControlTheme
import com.bosecontrol.update.UpdateChecker
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {

    private lateinit var repository: BoseControllerRepository
    private val mainHandler = Handler(Looper.getMainLooper())
    private val hasBtPermissionState = mutableStateOf(false)
    private val updateUiState = mutableStateOf(UpdateUiState())
    private var pendingInstallApk: File? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val granted = repository.transportManager.hasBluetoothPermissions()
        hasBtPermissionState.value = granted
        if (granted) {
            repository.refreshBondedDevices()
        }
    }

    private val installPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val apk = pendingInstallApk
        if (apk != null && apk.exists() && UpdateChecker.canInstallPackages(this)) {
            pendingInstallApk = null
            launchApkInstaller(apk)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        repository = BoseControllerRepository.getInstance(applicationContext)
        hasBtPermissionState.value = repository.transportManager.hasBluetoothPermissions()

        setContent {
            BoseControlTheme {
                BoseControlApp(
                    repository = repository,
                    hasBluetoothPermission = hasBtPermissionState.value,
                    onRequestPermissions = { requestRequiredPermissions() },
                    updateState = updateUiState.value,
                    onCheckUpdate = { silent -> checkForUpdates(silent = silent) },
                    onDownloadAndInstallUpdate = { release -> downloadAndInstallUpdate(release) },
                    onOpenReleasePage = { url ->
                        UpdateChecker.openReleasePage(this, url ?: UpdateChecker.RELEASES_PAGE_URL)
                    }
                )
            }
        }

        // Silent background check once on startup (failures ignored silently)
        checkForUpdates(silent = true)
    }

    override fun onResume() {
        super.onResume()
        hasBtPermissionState.value = repository.transportManager.hasBluetoothPermissions()
        if (hasBtPermissionState.value) {
            repository.refreshBondedDevices()
        }
    }

    private fun checkForUpdates(silent: Boolean) {
        val cur = updateUiState.value
        if (cur.checking || cur.downloading) return

        updateUiState.value = UpdateLogic.onCheckStarted(cur, silent = silent)
        lifecycleScope.launch {
            val result = UpdateChecker.checkLatestRelease()
            result.onSuccess { release ->
                updateUiState.value = UpdateLogic.onCheckSucceeded(
                    current = updateUiState.value,
                    release = release,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    silent = silent
                )
            }.onFailure { err ->
                updateUiState.value = UpdateLogic.onCheckFailed(
                    current = updateUiState.value,
                    reason = err.message,
                    silent = silent
                )
            }
        }
    }

    private fun downloadAndInstallUpdate(release: ReleaseMetadata) {
        if (updateUiState.value.downloading) return
        updateUiState.value = updateUiState.value.copy(
            downloading = true,
            downloadProgress = 0,
            errorMessage = null,
            statusMessage = "APK 다운로드 시작..."
        )

        lifecycleScope.launch {
            val res = UpdateChecker.downloadApk(this@MainActivity, release) { pct ->
                mainHandler.post {
                    updateUiState.value = updateUiState.value.copy(downloadProgress = pct)
                }
            }
            res.onSuccess { apkFile ->
                updateUiState.value = updateUiState.value.copy(
                    downloading = false,
                    downloadProgress = 100,
                    statusMessage = "검증 완료! 설치 화면을 엽니다."
                )
                if (UpdateChecker.canInstallPackages(this@MainActivity)) {
                    launchApkInstaller(apkFile)
                } else {
                    pendingInstallApk = apkFile
                    Toast.makeText(
                        this@MainActivity,
                        "'출처를 알 수 없는 앱 설치'를 허용해 주세요.",
                        Toast.LENGTH_LONG
                    ).show()
                    installPermissionLauncher.launch(
                        UpdateChecker.createInstallPermissionIntent(this@MainActivity)
                    )
                }
            }.onFailure { err ->
                updateUiState.value = updateUiState.value.copy(
                    downloading = false,
                    errorMessage = "다운로드 실패: ${err.message}",
                    statusMessage = null
                )
                Toast.makeText(
                    this@MainActivity,
                    "업데이트 실패: ${err.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun launchApkInstaller(apkFile: File) {
        runCatching {
            startActivity(UpdateChecker.createInstallApkIntent(this, apkFile))
        }.onFailure { err ->
            Toast.makeText(this, "설치 화면 열기 실패: ${err.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestRequiredPermissions() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
            perms.add(Manifest.permission.BLUETOOTH_SCAN)
        } else {
            perms.add(Manifest.permission.BLUETOOTH)
            perms.add(Manifest.permission.BLUETOOTH_ADMIN)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(perms.toTypedArray())
    }
}
