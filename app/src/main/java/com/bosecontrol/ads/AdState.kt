package com.bosecontrol.ads

import androidx.compose.runtime.Immutable

@Immutable
data class AdUiState(
    val adsEnabled: Boolean = false,
    val sdkInitialized: Boolean = false,
    val isAdFree: Boolean = false,
    val adFreeRemainingText: String? = null,
    val rewardedReady: Boolean = false,
    val loadingRewarded: Boolean = false,
    val privacyOptionsRequired: Boolean = false,
    val isTestMode: Boolean = true,
    val statusNotice: String? = null
)
