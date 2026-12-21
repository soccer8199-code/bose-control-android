package com.bosecontrol.bmap.billing

import org.junit.Assert.*
import org.junit.Test

class ProEntitlementPolicyTest {

    @Test
    fun githubFlavorIsAlwaysProWithZeroAdsAndZeroLocks() {
        val now = 1_750_000_000_000L
        val state = ProEntitlementPolicy.evaluate(
            isPlayFlavor = false,
            isPurchased = false,
            trialExpiryMs = 0L,
            nowMs = now
        )
        assertTrue("github flavor must always be treated as purchased/Pro", state.isPurchased)
        assertTrue(state.hasProAccess)
        assertFalse(state.isTrialActive)
        assertFalse("github flavor must never show banner ads", state.shouldShowBannerAds)
        ProFeature.entries.forEach { feature ->
            assertTrue("github flavor must unlock $feature", state.canUse(feature))
        }
    }

    @Test
    fun playFreeUserSeesAdsAndProFeaturesAreLockedWithPriceFallback() {
        val now = 1_750_000_000_000L
        val state = ProEntitlementPolicy.evaluate(
            isPlayFlavor = true,
            isPurchased = false,
            trialExpiryMs = 0L,
            nowMs = now,
            formattedPrice = null,
            isStoreReady = false
        )
        assertFalse(state.isPurchased)
        assertFalse(state.isTrialActive)
        assertFalse(state.hasProAccess)
        assertTrue(state.shouldShowBannerAds)
        assertEquals(ProEntitlementState.DEFAULT_PRICE_FALLBACK_KO, state.priceDisplayLabel)
        assertEquals("qctap_pro_lifetime", ProEntitlementPolicy.PRO_PRODUCT_ID)
        ProFeature.entries.forEach { feature ->
            assertFalse("Play free user must have $feature gated", state.canUse(feature))
        }
    }

    @Test
    fun play24hRewardedTrialUnlocksAllProFeaturesAndHidesAdsUntilExpiry() {
        val start = 1_750_000_000_000L
        val expiry = ProEntitlementPolicy.grant24hProTrial(start)

        // 1 hour later: active trial
        val activeState = ProEntitlementPolicy.evaluate(
            isPlayFlavor = true,
            isPurchased = false,
            trialExpiryMs = expiry,
            nowMs = start + 60L * 60_000L,
            formattedPrice = "₩5,900",
            isStoreReady = true
        )
        assertFalse(activeState.isPurchased)
        assertTrue(activeState.isTrialActive)
        assertTrue(activeState.hasProAccess)
        assertFalse(activeState.shouldShowBannerAds)
        assertEquals("₩5,900", activeState.priceDisplayLabel)
        assertNotNull(activeState.trialRemainingText)
        assertTrue(activeState.trialRemainingText!!.contains("23시간"))
        ProFeature.entries.forEach { feature ->
            assertTrue("Active 24h trial must unlock $feature", activeState.canUse(feature))
        }

        // After expiry: reverts cleanly to Free
        val expiredState = ProEntitlementPolicy.evaluate(
            isPlayFlavor = true,
            isPurchased = false,
            trialExpiryMs = expiry,
            nowMs = expiry + 1L
        )
        assertFalse(expiredState.isTrialActive)
        assertFalse(expiredState.hasProAccess)
        assertTrue(expiredState.shouldShowBannerAds)
        assertNull(expiredState.trialRemainingText)
        assertFalse(expiredState.canUse(ProFeature.TEN_BAND_EQ))
        assertFalse(expiredState.canUse(ProFeature.HOME_WIDGET_AND_TILE))
    }

    @Test
    fun playLifetimePurchaseOverridesTrialAndUnlocksEverythingPermanently() {
        val now = 1_750_000_000_000L
        val state = ProEntitlementPolicy.evaluate(
            isPlayFlavor = true,
            isPurchased = true,
            trialExpiryMs = now + 10_000L,
            nowMs = now,
            formattedPrice = "$4.99",
            isStoreReady = true
        )
        assertTrue(state.isPurchased)
        assertFalse("Purchased user should not show trial active state", state.isTrialActive)
        assertTrue(state.hasProAccess)
        assertFalse(state.shouldShowBannerAds)
        assertEquals("$4.99", state.priceDisplayLabel)
        ProFeature.entries.forEach { feature ->
            assertTrue("Lifetime Pro must unlock $feature", state.canUse(feature))
        }
    }
}
