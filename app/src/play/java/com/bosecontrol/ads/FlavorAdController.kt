package com.bosecontrol.ads

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bosecontrol.BuildConfig
import com.bosecontrol.bmap.ads.AdFreeRewardPolicy
import com.bosecontrol.bmap.ads.AdMobConfig
import com.bosecontrol.data.AppPreferences
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Google Play flavor AdMob + UMP Consent controller:
 * - Asynchronous UMP consent check at startup (never blocks offline/app usage on error)
 * - Anchored Adaptive Banner strictly placed in dedicated bottom slot (never covering controls/widgets)
 * - Voluntary Rewarded Ad ("짧은 광고 1회 보고 24시간 광고 숨기기") with persisted 24h expiry
 */
class FlavorAdController(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = AppPreferences(appContext)
    private val adConfig = AdMobConfig.resolve(
        configuredAppId = null,
        configuredBannerId = BuildConfig.ADMOB_BANNER_ID,
        configuredRewardedId = BuildConfig.ADMOB_REWARDED_ID
    )

    private val sdkInitStarted = AtomicBoolean(false)
    private var consentInformation: ConsentInformation? = null
    private var rewardedAd: RewardedAd? = null

    private val _state = MutableStateFlow(
        buildAdState(
            sdkInitialized = false,
            rewardedReady = false,
            loadingRewarded = false,
            privacyOptionsRequired = false,
            notice = null
        )
    )
    val state: StateFlow<AdUiState> = _state.asStateFlow()

    fun initialize(activity: Activity) {
        refreshAdFreeStatus()
        val consentInfo = runCatching {
            UserMessagingPlatform.getConsentInformation(activity)
        }.getOrNull()
        consentInformation = consentInfo

        if (consentInfo == null) {
            initializeMobileAdsIfAllowed(canRequest = true)
            return
        }

        val params = ConsentRequestParameters.Builder().build()
        consentInfo.requestConsentInfoUpdate(
            activity,
            params,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { _ ->
                    updatePrivacyRequirement(consentInfo)
                    if (consentInfo.canRequestAds()) {
                        initializeMobileAdsIfAllowed(canRequest = true)
                    }
                }
            },
            {
                // Offline or UMP error: never block app usage; initialize if prior consent permits
                updatePrivacyRequirement(consentInfo)
                if (consentInfo.canRequestAds()) {
                    initializeMobileAdsIfAllowed(canRequest = true)
                }
            }
        )

        if (consentInfo.canRequestAds()) {
            initializeMobileAdsIfAllowed(canRequest = true)
        }
    }

    private fun updatePrivacyRequirement(info: ConsentInformation) {
        val required = info.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        _state.update { it.copy(privacyOptionsRequired = required) }
    }

    private fun initializeMobileAdsIfAllowed(canRequest: Boolean) {
        if (!canRequest) return
        if (sdkInitStarted.compareAndSet(false, true)) {
            runCatching {
                MobileAds.initialize(appContext) {
                    _state.update { it.copy(sdkInitialized = true) }
                    preloadRewardedAd()
                }
            }.onFailure {
                sdkInitStarted.set(false)
            }
        }
    }

    fun refreshAdFreeStatus() {
        val now = System.currentTimeMillis()
        val expiry = prefs.getAdFreeUntilMs()
        val adFree = AdFreeRewardPolicy.isAdFree(expiry, now)
        val remaining = AdFreeRewardPolicy.formatRemainingKo(expiry, now)
        _state.update {
            it.copy(
                adsEnabled = true,
                isAdFree = adFree,
                adFreeRemainingText = remaining
            )
        }
    }

    private fun preloadRewardedAd() {
        if (rewardedAd != null || _state.value.loadingRewarded) return
        _state.update { it.copy(loadingRewarded = true) }
        val request = AdRequest.Builder().build()
        RewardedAd.load(
            appContext,
            adConfig.rewardedUnitId,
            request,
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    _state.update { it.copy(rewardedReady = true, loadingRewarded = false) }
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedAd = null
                    _state.update { it.copy(rewardedReady = false, loadingRewarded = false) }
                }
            }
        )
    }

    fun showRewardedAdForProTrial(
        activity: Activity,
        onRewardGranted: () -> Unit,
        onMessage: (String) -> Unit
    ) {
        val ad = rewardedAd
        if (ad == null) {
            preloadRewardedAd()
            onMessage("광고를 불러오는 중이에요. 잠시 후 다시 눌러 주세요.")
            return
        }

        rewardedAd = null
        _state.update { it.copy(rewardedReady = false) }

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                preloadRewardedAd()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                preloadRewardedAd()
                onMessage("광고를 열지 못했어요. 다시 시도해 주세요.")
            }
        }

        ad.show(activity) {
            val now = System.currentTimeMillis()
            val newExpiry = AdFreeRewardPolicy.grantExpiryMs(now, prefs.getAdFreeUntilMs())
            prefs.setAdFreeUntilMs(newExpiry)
            refreshAdFreeStatus()
            onRewardGranted()
            onMessage("24시간 동안 QCTap Pro를 자유롭게 사용할 수 있어요!")
        }
    }

    fun showPrivacyOptionsForm(activity: Activity, onMessage: (String) -> Unit) {
        runCatching {
            UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
                consentInformation?.let { updatePrivacyRequirement(it) }
                if (formError != null) {
                    onMessage("맞춤 광고 설정을 열지 못했어요.")
                } else {
                    onMessage("맞춤 광고 설정을 저장했어요.")
                }
            }
        }.onFailure {
            onMessage("현재 지역에서는 추가 광고 설정이 필요하지 않아요.")
        }
    }

    private fun buildAdState(
        sdkInitialized: Boolean,
        rewardedReady: Boolean,
        loadingRewarded: Boolean,
        privacyOptionsRequired: Boolean,
        notice: String?
    ): AdUiState {
        val now = System.currentTimeMillis()
        val expiry = prefs.getAdFreeUntilMs()
        return AdUiState(
            adsEnabled = true,
            sdkInitialized = sdkInitialized,
            isAdFree = AdFreeRewardPolicy.isAdFree(expiry, now),
            adFreeRemainingText = AdFreeRewardPolicy.formatRemainingKo(expiry, now),
            rewardedReady = rewardedReady,
            loadingRewarded = loadingRewarded,
            privacyOptionsRequired = privacyOptionsRequired,
            isTestMode = adConfig.isUsingTestBanner,
            statusNotice = notice
        )
    }
}

/**
 * Layout 1 (finalized):
 * Fixed bottom 50dp Anchored Adaptive Banner directly above the bottom navigation bar across all tabs,
 * cleanly separated from interactive sliders/presets, with a compact 24h ad-hide rewarded chip.
 * Never overlays AdView and never renders inside home widgets or notifications.
 */
@Composable
fun FlavorAdaptiveBannerSlot(
    adState: AdUiState,
    hasProAccess: Boolean,
    onHideAdsClicked: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!adState.adsEnabled || !adState.sdkInitialized || hasProAccess || adState.isAdFree) return

    val context = LocalContext.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.coerceAtLeast(320)
    val useSideChip = screenWidthDp >= 430
    val bannerWidthDp = if (useSideChip) (screenWidthDp - 104).coerceAtLeast(320) else screenWidthDp
    val bannerUnitId = remember {
        AdMobConfig.resolve(null, BuildConfig.ADMOB_BANNER_ID, BuildConfig.ADMOB_REWARDED_ID).bannerUnitId
    }
    val adView = remember(bannerUnitId, bannerWidthDp) {
        AdView(context).apply {
            adUnitId = bannerUnitId
            setAdSize(
                AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, bannerWidthDp)
            )
            loadAd(AdRequest.Builder().build())
        }
    }

    DisposableEffect(adView) {
        onDispose { adView.destroy() }
    }

    val chrome = com.bosecontrol.ui.theme.OneUiTheme.chrome
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = chrome.bottomBarBorder, thickness = 1.dp)
            if (useSideChip) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        AndroidView(factory = { adView })
                    }
                    Surface(
                        onClick = onHideAdsClicked,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = androidx.compose.foundation.BorderStroke(0.75.dp, chrome.cardBorder)
                    ) {
                        Text(
                            text = "Pro 체험",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "광고",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        onClick = onHideAdsClicked,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = androidx.compose.foundation.BorderStroke(0.75.dp, chrome.cardBorder)
                    ) {
                        Text(
                            text = "Pro 체험",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(factory = { adView })
                }
            }
        }
    }
}
