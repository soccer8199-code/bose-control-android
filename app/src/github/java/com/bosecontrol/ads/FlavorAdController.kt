package com.bosecontrol.ads

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * GitHub personal sideload flavor AdController: strict No-Op (zero AdMob/UMP dependencies).
 */
class FlavorAdController(@Suppress("UNUSED_PARAMETER") context: Context) {
    private val _state = MutableStateFlow(AdUiState(adsEnabled = false))
    val state: StateFlow<AdUiState> = _state.asStateFlow()

    fun initialize(activity: Activity) = Unit
    fun refreshAdFreeStatus() = Unit
    fun showRewardedAdForProTrial(activity: Activity, onRewardGranted: () -> Unit, onMessage: (String) -> Unit) = Unit
    fun showPrivacyOptionsForm(activity: Activity, onMessage: (String) -> Unit) = Unit
}

@Composable
fun FlavorAdaptiveBannerSlot(
    adState: AdUiState,
    hasProAccess: Boolean,
    onHideAdsClicked: () -> Unit,
    modifier: Modifier = Modifier
) {
    // No-Op in github personal flavor
}
