package com.bosecontrol.bmap.ads

import org.junit.Assert.*
import org.junit.Test

class AdPolicyTest {

    @Test
    fun adMobConfigFallsBackToOfficialGoogleTestIdsWhenUnsetOrInvalid() {
        val defaults = AdMobConfig.resolve(null, "", "not-valid")
        assertEquals(AdMobConfig.TEST_APP_ID, defaults.appId)
        assertEquals(AdMobConfig.TEST_BANNER_ID, defaults.bannerUnitId)
        assertEquals(AdMobConfig.TEST_REWARDED_ID, defaults.rewardedUnitId)
        assertTrue(defaults.isUsingTestBanner)
        assertTrue(defaults.isUsingTestRewarded)
        assertTrue(defaults.isValidFormat)
    }

    @Test
    fun adMobConfigAcceptsValidProductionIds() {
        val prod = AdMobConfig.resolve(
            configuredAppId = "ca-app-pub-1234567890123456~1234567890",
            configuredBannerId = "ca-app-pub-1234567890123456/1111111111",
            configuredRewardedId = "ca-app-pub-1234567890123456/2222222222"
        )
        assertFalse(prod.isUsingTestBanner)
        assertFalse(prod.isUsingTestRewarded)
        assertTrue(prod.isValidFormat)
    }

    @Test
    fun adFreeRewardPolicyGrants24HoursCapsAt48HoursAndExpiresCleanly() {
        val t0 = 1_700_000_000_000L
        assertFalse(AdFreeRewardPolicy.isAdFree(0L, t0))
        assertNull(AdFreeRewardPolicy.formatRemainingKo(0L, t0))

        // First reward grants 24 hours
        val expiry1 = AdFreeRewardPolicy.grantExpiryMs(nowMs = t0, currentExpiryMs = 0L)
        assertEquals(t0 + AdFreeRewardPolicy.REWARD_DURATION_MS, expiry1)
        assertTrue(AdFreeRewardPolicy.isAdFree(expiry1, t0))
        assertEquals("24시간 남음", AdFreeRewardPolicy.formatRemainingKo(expiry1, t0))

        // 15 minutes later -> 23h 45m remaining
        val t15m = t0 + 15L * 60_000L
        assertEquals("23시간 45분 남음", AdFreeRewardPolicy.formatRemainingKo(expiry1, t15m))

        // Stacking two more rewards caps at 48 hours from now
        val expiry2 = AdFreeRewardPolicy.grantExpiryMs(nowMs = t0, currentExpiryMs = expiry1)
        val expiry3 = AdFreeRewardPolicy.grantExpiryMs(nowMs = t0, currentExpiryMs = expiry2)
        assertEquals(t0 + 2L * AdFreeRewardPolicy.REWARD_DURATION_MS, expiry2)
        assertEquals(t0 + 2L * AdFreeRewardPolicy.REWARD_DURATION_MS, expiry3)

        // Exact expiry moment is no longer ad-free
        assertFalse(AdFreeRewardPolicy.isAdFree(expiry1, expiry1))
        assertEquals(0L, AdFreeRewardPolicy.remainingMs(expiry1, expiry1 + 1000L))
        assertNull(AdFreeRewardPolicy.formatRemainingKo(expiry1, expiry1 + 1000L))
    }
}
