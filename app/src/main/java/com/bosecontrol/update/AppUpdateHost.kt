package com.bosecontrol.update

import androidx.compose.runtime.State
import com.bosecontrol.bmap.update.ReleaseMetadata
import com.bosecontrol.bmap.update.UpdateUiState

interface AppUpdateHost {
    val supportsInAppApkInstall: Boolean
    val state: State<UpdateUiState>
    val showUpdateSheet: State<Boolean>

    fun startBackgroundCheck()
    fun onTopBarUpdateClicked()
    fun onManualCheckRequested()
    fun onDownloadAndInstall(release: ReleaseMetadata)
    fun onOpenStoreOrReleasePage(url: String?)
    fun dismissSheet()
}
