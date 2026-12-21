package com.bosecontrol.billing

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.bosecontrol.bmap.billing.ProEntitlementPolicy
import com.bosecontrol.data.AppPreferences
import com.bosecontrol.tile.BoseQuickTileService
import com.bosecontrol.widget.BoseWidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicInteger

/**
 * Google Play Billing Library v7 controller for one-time lifetime unlock (`qctap_pro_lifetime`).
 * - Exponential backoff reconnect
 * - Automatic purchase restore + mandatory `acknowledgePurchase` (prevents 3-day auto-refund)
 * - Offline SharedPreferences cache so Pro works seamlessly in airplane mode
 * - Graceful fallback when Play Console product is not yet published or device is offline
 */
class FlavorBillingController(context: Context) : PurchasesUpdatedListener {

    private val appContext = context.applicationContext
    private val prefs = AppPreferences(appContext)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val retryCount = AtomicInteger(0)

    private var productDetails: ProductDetails? = null
    private var pendingMessageCallback: ((String) -> Unit)? = null
    private var destroyed = false

    private val billingClient: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
        )
        .build()

    private val _state = MutableStateFlow(buildUiState(isStoreReady = false, isPurchasing = false))
    val state: StateFlow<ProUiState> = _state.asStateFlow()

    fun initialize() {
        syncTrialState()
        connectWithBackoff()
    }

    fun onResume() {
        syncTrialState()
        if (billingClient.isReady) {
            queryActivePurchases(userInitiated = false, onMessage = null)
            if (productDetails == null) {
                queryProProductDetails()
            }
        } else {
            retryCount.set(0)
            connectWithBackoff()
        }
    }

    fun syncTrialState() {
        val fresh = buildUiState(
            isStoreReady = _state.value.isStoreReady,
            isPurchasing = _state.value.isPurchasing
        )
        val accessChanged = fresh.hasProAccess != _state.value.hasProAccess
        _state.value = fresh
        if (accessChanged) {
            refreshExternalSurfaces()
        }
    }

    fun launchPurchase(activity: Activity, onMessage: (String) -> Unit) {
        if (_state.value.isPurchased) {
            onMessage("이미 QCTap Pro 평생 라이선스가 활성화되어 있습니다.")
            return
        }
        if (!billingClient.isReady) {
            connectWithBackoff()
            onMessage("Google Play 스토어에 연결 중입니다. 잠시 후 다시 시도해 주세요.")
            return
        }
        val details = productDetails
        if (details == null) {
            queryProProductDetails()
            onMessage("스토어 상품 정보를 불러오는 중입니다. Play Console에 상품이 게시된 후 결제할 수 있습니다.")
            return
        }

        pendingMessageCallback = onMessage
        _state.update { it.copy(isPurchasing = true) }

        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .build()
                )
            )
            .build()

        val result = billingClient.launchBillingFlow(activity, params)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _state.update { it.copy(isPurchasing = false) }
            pendingMessageCallback = null
            onMessage("결제 창을 열지 못했습니다 (${result.debugMessage.ifBlank { "코드 ${result.responseCode}" }}).")
        }
    }

    fun restorePurchases(onMessage: (String) -> Unit) {
        if (!billingClient.isReady) {
            connectWithBackoff()
            onMessage("Google Play 스토어에 연결 중입니다. 잠시 후 다시 눌러 주세요.")
            return
        }
        queryActivePurchases(userInitiated = true, onMessage = onMessage)
    }

    fun destroy() {
        destroyed = true
        mainHandler.removeCallbacksAndMessages(null)
        pendingMessageCallback = null
        runCatching { billingClient.endConnection() }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        _state.update { it.copy(isPurchasing = false) }
        val cb = pendingMessageCallback
        pendingMessageCallback = null

        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (!purchases.isNullOrEmpty()) {
                    handlePurchases(purchases, userInitiated = true, onMessage = cb)
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                cb?.let { postMain { it("결제가 취소되었습니다.") } }
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                queryActivePurchases(userInitiated = true, onMessage = cb)
            }
            else -> {
                val msg = billingResult.debugMessage.ifBlank { "코드 ${billingResult.responseCode}" }
                cb?.let { postMain { it("결제를 완료하지 못했습니다 ($msg).") } }
            }
        }
    }

    private fun connectWithBackoff() {
        if (destroyed || billingClient.isReady) return
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (destroyed) return
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    retryCount.set(0)
                    _state.update { it.copy(isStoreReady = true) }
                    queryProProductDetails()
                    queryActivePurchases(userInitiated = false, onMessage = null)
                } else {
                    _state.update { it.copy(isStoreReady = false) }
                    scheduleReconnect()
                }
            }

            override fun onBillingServiceDisconnected() {
                if (destroyed) return
                _state.update { it.copy(isStoreReady = false) }
                scheduleReconnect()
            }
        })
    }

    private fun scheduleReconnect() {
        val attempt = retryCount.incrementAndGet()
        if (attempt > MAX_RETRIES || destroyed) return
        val delayMs = (1000L shl (attempt - 1)).coerceAtMost(16_000L)
        mainHandler.postDelayed({ connectWithBackoff() }, delayMs)
    }

    private fun queryProProductDetails() {
        if (!billingClient.isReady) return
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(ProEntitlementPolicy.PRO_PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                )
            )
            .build()

        billingClient.queryProductDetailsAsync(params) { result, detailsList ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK && detailsList.isNotEmpty()) {
                val found = detailsList.firstOrNull { it.productId == ProEntitlementPolicy.PRO_PRODUCT_ID }
                productDetails = found
                val price = found?.oneTimePurchaseOfferDetails?.formattedPrice
                _state.update { cur ->
                    cur.copy(
                        formattedPrice = price ?: cur.formattedPrice,
                        isStoreReady = found != null
                    )
                }
            }
        }
    }

    private fun queryActivePurchases(userInitiated: Boolean, onMessage: ((String) -> Unit)?) {
        if (!billingClient.isReady) return
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()

        billingClient.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                handlePurchases(purchases, userInitiated = userInitiated, onMessage = onMessage)
            } else if (userInitiated && onMessage != null) {
                postMain { onMessage("구매 내역을 확인하지 못했습니다 (코드 ${result.responseCode}).") }
            }
        }
    }

    private fun handlePurchases(
        purchases: List<Purchase>,
        userInitiated: Boolean,
        onMessage: ((String) -> Unit)?
    ) {
        val proPurchase = purchases.firstOrNull { p ->
            ProEntitlementPolicy.PRO_PRODUCT_ID in p.products
        }

        if (proPurchase == null) {
            if (userInitiated && onMessage != null) {
                postMain { onMessage("복원할 QCTap Pro 구매 내역이 없습니다.") }
            }
            return
        }

        when (proPurchase.purchaseState) {
            Purchase.PurchaseState.PURCHASED -> {
                prefs.setProPurchasedCached(true)
                _state.value = buildUiState(isStoreReady = true, isPurchasing = false)
                refreshExternalSurfaces()

                // Mandatory Google Play Billing policy: acknowledge within 3 days or Play auto-refunds
                if (!proPurchase.isAcknowledged) {
                    val ackParams = AcknowledgePurchaseParams.newBuilder()
                        .setPurchaseToken(proPurchase.purchaseToken)
                        .build()
                    billingClient.acknowledgePurchase(ackParams) { _ ->
                        // Entitlement is already active & cached
                    }
                }

                if (userInitiated && onMessage != null) {
                    postMain { onMessage("QCTap Pro 평생 잠금이 해제되었습니다! 감사합니다.") }
                }
            }
            Purchase.PurchaseState.PENDING -> {
                if (userInitiated && onMessage != null) {
                    postMain { onMessage("결제가 대기 중입니다. 승인 완료 시 QCTap Pro가 자동 활성화됩니다.") }
                }
            }
            else -> Unit
        }
    }

    private fun buildUiState(isStoreReady: Boolean, isPurchasing: Boolean): ProUiState {
        val eval = ProEntitlementPolicy.evaluate(
            isPlayFlavor = true,
            isPurchased = prefs.isProPurchasedCached(),
            trialExpiryMs = prefs.getAdFreeUntilMs(),
            nowMs = System.currentTimeMillis(),
            formattedPrice = productDetails?.oneTimePurchaseOfferDetails?.formattedPrice,
            isStoreReady = isStoreReady
        )
        return ProUiState(
            isPlayFlavor = true,
            isPurchased = eval.isPurchased,
            isTrialActive = eval.isTrialActive,
            trialRemainingText = eval.trialRemainingText,
            hasProAccess = eval.hasProAccess,
            formattedPrice = eval.formattedPrice,
            isStoreReady = eval.isStoreReady,
            isPurchasing = isPurchasing
        )
    }

    private fun refreshExternalSurfaces() {
        runCatching { BoseWidgetUpdater.refreshAll(appContext) }
        runCatching { BoseQuickTileService.requestTileUpdate(appContext) }
    }

    private fun postMain(block: () -> Unit) {
        mainHandler.post(block)
    }

    companion object {
        private const val MAX_RETRIES = 5
    }
}
