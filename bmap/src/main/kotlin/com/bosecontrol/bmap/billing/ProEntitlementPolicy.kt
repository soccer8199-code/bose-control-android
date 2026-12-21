package com.bosecontrol.bmap.billing

import com.bosecontrol.bmap.ads.AdFreeRewardPolicy

enum class ProFeature(val labelKo: String) {
    TEN_BAND_EQ("10밴드 정밀 EQ"),
    CUSTOM_PRESET_CRUD("커스텀 프리셋 편집 · 10밴드 연동"),
    HOME_WIDGET_AND_TILE("홈 화면 위젯 · 퀵세팅 타일"),
    AD_FREE("광고 영구 제거")
}

data class ProEntitlementState(
    val isPlayFlavor: Boolean,
    val isPurchased: Boolean,
    val trialExpiryMs: Long,
    val nowMs: Long,
    val formattedPrice: String? = null,
    val isStoreReady: Boolean = false
) {
    val isTrialActive: Boolean
        get() = isPlayFlavor && !isPurchased && AdFreeRewardPolicy.isAdFree(trialExpiryMs, nowMs)

    val trialRemainingMs: Long
        get() = if (isTrialActive) AdFreeRewardPolicy.remainingMs(trialExpiryMs, nowMs) else 0L

    val trialRemainingText: String?
        get() = if (isTrialActive) AdFreeRewardPolicy.formatRemainingKo(trialExpiryMs, nowMs) else null

    /**
     * GitHub personal flavor is ALWAYS Pro (free, ad-free, zero locks).
     * Play flavor unlocks Pro via one-time lifetime purchase OR active 24h rewarded trial.
     */
    val hasProAccess: Boolean
        get() = !isPlayFlavor || isPurchased || isTrialActive

    val shouldShowBannerAds: Boolean
        get() = isPlayFlavor && !hasProAccess

    val priceDisplayLabel: String
        get() = formattedPrice?.takeIf { it.isNotBlank() } ?: DEFAULT_PRICE_FALLBACK_KO

    fun canUse(feature: ProFeature): Boolean = hasProAccess

    companion object {
        const val PRO_PRODUCT_ID = "qctap_pro_lifetime"
        const val DEFAULT_PRICE_FALLBACK_KO = "₩5,900 (스토어 연결 대기)"
    }
}

object ProEntitlementPolicy {
    const val PRO_PRODUCT_ID = ProEntitlementState.PRO_PRODUCT_ID

    fun evaluate(
        isPlayFlavor: Boolean,
        isPurchased: Boolean,
        trialExpiryMs: Long,
        nowMs: Long,
        formattedPrice: String? = null,
        isStoreReady: Boolean = false
    ): ProEntitlementState = ProEntitlementState(
        isPlayFlavor = isPlayFlavor,
        isPurchased = if (!isPlayFlavor) true else isPurchased,
        trialExpiryMs = trialExpiryMs,
        nowMs = nowMs,
        formattedPrice = formattedPrice,
        isStoreReady = isStoreReady
    )

    fun grant24hProTrial(nowMs: Long, currentTrialExpiryMs: Long = 0L): Long =
        AdFreeRewardPolicy.grantExpiryMs(nowMs, currentTrialExpiryMs)

    fun canUseFeature(
        feature: ProFeature,
        isPlayFlavor: Boolean,
        isPurchased: Boolean,
        trialExpiryMs: Long,
        nowMs: Long
    ): Boolean = evaluate(isPlayFlavor, isPurchased, trialExpiryMs, nowMs).canUse(feature)

    fun shouldShowBannerAds(
        isPlayFlavor: Boolean,
        isPurchased: Boolean,
        trialExpiryMs: Long,
        nowMs: Long
    ): Boolean = evaluate(isPlayFlavor, isPurchased, trialExpiryMs, nowMs).shouldShowBannerAds
}
