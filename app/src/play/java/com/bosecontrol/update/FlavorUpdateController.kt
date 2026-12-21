package com.bosecontrol.update

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import com.bosecontrol.BuildConfig
import com.bosecontrol.bmap.update.ReleaseMetadata
import com.bosecontrol.bmap.update.UpdateUiState

/**
 * Google Play Store compliant updater:
 * Contains ZERO self-APK download/install code and zero REQUEST_INSTALL_PACKAGES usage.
 * Redirects users cleanly to the Google Play Store listing (with HTTPS web fallback).
 */
class FlavorUpdateController(private val activity: ComponentActivity) : AppUpdateHost {

    override val supportsInAppApkInstall: Boolean = false

    private val _state = mutableStateOf(
        UpdateUiState(
            statusMessage = "Google Play 스토어에서 최신 버전을 확인하세요 (v${BuildConfig.VERSION_NAME})"
        )
    )
    override val state: State<UpdateUiState> = _state

    private val _showUpdateSheet = mutableStateOf(false)
    override val showUpdateSheet: State<Boolean> = _showUpdateSheet

    override fun startBackgroundCheck() {
        // Play Store manages app updates automatically; no external GitHub polling needed
    }

    override fun onTopBarUpdateClicked() {
        openPlayStoreListing()
    }

    override fun onManualCheckRequested() {
        openPlayStoreListing()
    }

    override fun onDownloadAndInstall(release: ReleaseMetadata) {
        openPlayStoreListing()
    }

    override fun onOpenStoreOrReleasePage(url: String?) {
        openPlayStoreListing()
    }

    override fun dismissSheet() {
        _showUpdateSheet.value = false
    }

    private fun openPlayStoreListing() {
        val pkg = activity.packageName
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val openedMarket = runCatching {
            activity.startActivity(marketIntent)
            true
        }.getOrDefault(false)

        if (!openedMarket) {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=$pkg")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { activity.startActivity(webIntent) }.onFailure {
                Toast.makeText(activity, "Play 스토어를 열 수 없습니다.", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
