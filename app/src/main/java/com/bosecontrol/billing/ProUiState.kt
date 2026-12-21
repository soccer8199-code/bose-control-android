package com.bosecontrol.billing

import androidx.compose.runtime.Immutable
import com.bosecontrol.bmap.billing.ProEntitlementState

@Immutable
data class ProUiState(
    val isPlayFlavor: Boolean = false,
    val isPurchased: Boolean = true,
    val isTrialActive: Boolean = false,
    val trialRemainingText: String? = null,
    val hasProAccess: Boolean = true,
    val formattedPrice: String? = null,
    val isStoreReady: Boolean = false,
    val isPurchasing: Boolean = false
) {
    val ctaPriceText: String
        get() = formattedPrice?.takeIf { it.isNotBlank() } ?: ProEntitlementState.DEFAULT_PRICE_FALLBACK_KO
}
