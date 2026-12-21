package com.bosecontrol.billing

import android.app.Activity
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * GitHub personal sideload flavor Billing controller:
 * Always Pro (100% free, ad-free, zero locks) and zero Google Play Billing SDK dependencies.
 */
class FlavorBillingController(@Suppress("UNUSED_PARAMETER") context: Context) {
    private val _state = MutableStateFlow(
        ProUiState(
            isPlayFlavor = false,
            isPurchased = true,
            isTrialActive = false,
            trialRemainingText = null,
            hasProAccess = true,
            formattedPrice = null,
            isStoreReady = false,
            isPurchasing = false
        )
    )
    val state: StateFlow<ProUiState> = _state.asStateFlow()

    fun initialize() = Unit
    fun onResume() = Unit
    fun syncTrialState() = Unit
    fun launchPurchase(activity: Activity, onMessage: (String) -> Unit) = Unit
    fun restorePurchases(onMessage: (String) -> Unit) = Unit
    fun destroy() = Unit
}
