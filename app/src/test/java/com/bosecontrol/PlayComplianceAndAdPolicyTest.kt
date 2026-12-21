package com.bosecontrol

import com.bosecontrol.bluetooth.RfcommConnectionStrategy
import com.bosecontrol.bmap.ads.AdFreeRewardPolicy
import com.bosecontrol.bmap.ads.AdMobConfig
import com.bosecontrol.bmap.billing.ProEntitlementPolicy
import com.bosecontrol.bmap.billing.ProFeature
import org.junit.Assert.*
import org.junit.Test

class PlayComplianceAndAdPolicyTest {

    @Test
    fun flavorConfigurationEnforcesStrictPlayVsGithubSeparation() {
        if (BuildConfig.IS_PLAY_FLAVOR) {
            // Play Store compliance & finalized QCTap branding invariants
            assertEquals("com.qctap.app", BuildConfig.APPLICATION_ID)
            assertEquals("QCTap", BuildConfig.APP_DISPLAY_NAME)
            assertFalse(
                "Play flavor MUST NOT use hidden Non-SDK reflection",
                RfcommConnectionStrategy.USES_HIDDEN_REFLECTION
            )
            assertFalse(
                "Play applicationId must not contain trademark 'bose'",
                BuildConfig.APPLICATION_ID.contains("bose", ignoreCase = true)
            )
            assertFalse(
                "Play display name must not contain trademark 'bose'",
                BuildConfig.APP_DISPLAY_NAME.contains("bose", ignoreCase = true)
            )
            val resolved = AdMobConfig.resolve(
                configuredAppId = null,
                configuredBannerId = BuildConfig.ADMOB_BANNER_ID,
                configuredRewardedId = BuildConfig.ADMOB_REWARDED_ID
            )
            assertTrue("Play flavor must resolve valid AdMob unit IDs", resolved.isValidFormat)
        } else {
            // GitHub personal sideload flavor invariants
            assertEquals("com.bosecontrol", BuildConfig.APPLICATION_ID)
            assertEquals("BoseControl", BuildConfig.APP_DISPLAY_NAME)
            assertTrue(RfcommConnectionStrategy.USES_HIDDEN_REFLECTION)
            assertTrue("GitHub flavor must bundle zero AdMob banner ID", BuildConfig.ADMOB_BANNER_ID.isEmpty())
            assertTrue("GitHub flavor must bundle zero AdMob rewarded ID", BuildConfig.ADMOB_REWARDED_ID.isEmpty())
        }
    }

    @Test
    fun rewardedAdFreePassLasts24HoursAndExpiresAccurately() {
        val now = 1_750_000_000_000L
        val until = AdFreeRewardPolicy.grantExpiryMs(now)
        assertTrue(AdFreeRewardPolicy.isAdFree(until, now + 1_000L))
        assertFalse(AdFreeRewardPolicy.isAdFree(until, until + 1L))
        assertEquals("45분 남음", AdFreeRewardPolicy.formatRemainingKo(now + 45L * 60_000L, now))
    }

    @Test
    fun proEntitlementPolicyMatchesCurrentFlavorContract() {
        assertEquals("qctap_pro_lifetime", ProEntitlementPolicy.PRO_PRODUCT_ID)
        val now = 1_750_000_000_000L
        val state = ProEntitlementPolicy.evaluate(
            isPlayFlavor = BuildConfig.IS_PLAY_FLAVOR,
            isPurchased = false,
            trialExpiryMs = 0L,
            nowMs = now
        )
        if (BuildConfig.IS_PLAY_FLAVOR) {
            assertFalse(state.hasProAccess)
            assertTrue(state.shouldShowBannerAds)
            assertFalse(state.canUse(ProFeature.TEN_BAND_EQ))
        } else {
            assertTrue("GitHub personal flavor must ALWAYS have full Pro access", state.hasProAccess)
            assertFalse("GitHub personal flavor must NEVER show banner ads", state.shouldShowBannerAds)
            assertTrue(state.canUse(ProFeature.TEN_BAND_EQ))
            assertTrue(state.canUse(ProFeature.HOME_WIDGET_AND_TILE))
        }
    }
}
