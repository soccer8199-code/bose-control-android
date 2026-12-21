package com.bosecontrol.bmap.ads

import kotlin.math.ceil

data class AdMobConfig(
    val appId: String,
    val bannerUnitId: String,
    val rewardedUnitId: String
) {
    val isUsingTestBanner: Boolean
        get() = bannerUnitId == TEST_BANNER_ID

    val isUsingTestRewarded: Boolean
        get() = rewardedUnitId == TEST_REWARDED_ID

    val isValidFormat: Boolean
        get() = APP_ID_REGEX.matches(appId) &&
            AD_UNIT_REGEX.matches(bannerUnitId) &&
            AD_UNIT_REGEX.matches(rewardedUnitId)

    companion object {
        // Google official sample/test AdMob IDs (safe during development & Play review testing)
        const val TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
        const val TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"
        const val TEST_REWARDED_ID = "ca-app-pub-3940256099942544/5224354917"

        private val APP_ID_REGEX = Regex("""^ca-app-pub-\d{16}~\d{10}$""")
        private val AD_UNIT_REGEX = Regex("""^ca-app-pub-\d{16}/\d{10}$""")

        fun resolve(
            configuredAppId: String?,
            configuredBannerId: String?,
            configuredRewardedId: String?
        ): AdMobConfig {
            val app = configuredAppId?.trim()?.takeIf { APP_ID_REGEX.matches(it) } ?: TEST_APP_ID
            val banner = configuredBannerId?.trim()?.takeIf { AD_UNIT_REGEX.matches(it) } ?: TEST_BANNER_ID
            val rewarded = configuredRewardedId?.trim()?.takeIf { AD_UNIT_REGEX.matches(it) } ?: TEST_REWARDED_ID
            return AdMobConfig(
                appId = app,
                bannerUnitId = banner,
                rewardedUnitId = rewarded
            )
        }
    }
}

/**
 * Pure policy for the voluntary Rewarded Ad -> 24-hour ad-free banner pass.
 */
object AdFreeRewardPolicy {
    const val REWARD_DURATION_HOURS = 24L
    const val REWARD_DURATION_MS = REWARD_DURATION_HOURS * 60L * 60L * 1000L

    fun grantExpiryMs(nowMs: Long, currentExpiryMs: Long = 0L): Long {
        val base = maxOf(nowMs, currentExpiryMs)
        // Cap maximum stacked pass to 48 hours to stay clean & predictable
        val maxCap = nowMs + REWARD_DURATION_MS * 2L
        return minOf(base + REWARD_DURATION_MS, maxCap)
    }

    fun isAdFree(expiryMs: Long, nowMs: Long): Boolean = expiryMs > nowMs

    fun remainingMs(expiryMs: Long, nowMs: Long): Long = (expiryMs - nowMs).coerceAtLeast(0L)

    fun formatRemainingKo(expiryMs: Long, nowMs: Long): String? {
        val rem = remainingMs(expiryMs, nowMs)
        if (rem <= 0L) return null
        val totalMinutes = ceil(rem / 60_000.0).toLong().coerceAtLeast(1L)
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return when {
            hours > 0L && mins > 0L -> "${hours}시간 ${mins}분 남음"
            hours > 0L -> "${hours}시간 남음"
            else -> "${mins}분 남음"
        }
    }
}
