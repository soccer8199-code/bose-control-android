package com.bosecontrol

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bosecontrol.ads.FlavorAdController
import com.bosecontrol.billing.FlavorBillingController
import com.bosecontrol.data.BoseControllerRepository
import com.bosecontrol.ui.BoseControlApp
import com.bosecontrol.ui.theme.BoseControlTheme
import com.bosecontrol.update.FlavorUpdateController

class MainActivity : ComponentActivity() {

    private lateinit var repository: BoseControllerRepository
    private lateinit var updateController: FlavorUpdateController
    private lateinit var adController: FlavorAdController
    private lateinit var billingController: FlavorBillingController
    private val hasBtPermissionState = mutableStateOf(false)
    private val pendingPaywallFeature = mutableStateOf<String?>(null)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val granted = repository.transportManager.hasBluetoothPermissions()
        hasBtPermissionState.value = granted
        if (granted) {
            repository.refreshBondedDevices()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        repository = BoseControllerRepository.getInstance(applicationContext)
        updateController = FlavorUpdateController(this)
        adController = FlavorAdController(applicationContext)
        billingController = FlavorBillingController(applicationContext)
        hasBtPermissionState.value = repository.transportManager.hasBluetoothPermissions()
        consumePaywallIntent(intent)

        setContent {
            val adState by adController.state.collectAsStateWithLifecycle()
            val proState by billingController.state.collectAsStateWithLifecycle()
            BoseControlTheme {
                BoseControlApp(
                    repository = repository,
                    hasBluetoothPermission = hasBtPermissionState.value,
                    onRequestPermissions = { requestRequiredPermissions() },
                    updateHost = updateController,
                    adState = adState,
                    proState = proState,
                    pendingPaywallFeature = pendingPaywallFeature.value,
                    onConsumePendingPaywall = { pendingPaywallFeature.value = null },
                    onPurchasePro = {
                        billingController.launchPurchase(this) { msg ->
                            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    onRestorePro = {
                        billingController.restorePurchases { msg ->
                            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    onWatchRewardedForProTrial = {
                        adController.showRewardedAdForProTrial(
                            activity = this,
                            onRewardGranted = { billingController.syncTrialState() },
                            onMessage = { msg -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
                        )
                    },
                    onOpenAdPrivacyOptions = {
                        adController.showPrivacyOptionsForm(this) { msg ->
                            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }
        }

        updateController.startBackgroundCheck()
        adController.initialize(this)
        billingController.initialize()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consumePaywallIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        hasBtPermissionState.value = repository.transportManager.hasBluetoothPermissions()
        adController.refreshAdFreeStatus()
        billingController.onResume()
        if (hasBtPermissionState.value) {
            repository.warmUpInBackground()
        }
    }

    override fun onDestroy() {
        billingController.destroy()
        super.onDestroy()
    }

    private fun consumePaywallIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_PRO_PAYWALL, false) == true) {
            pendingPaywallFeature.value =
                intent.getStringExtra(EXTRA_PAYWALL_FEATURE_LABEL) ?: "홈 화면 위젯 · 퀵세팅 타일"
        }
    }

    private fun requestRequiredPermissions() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
            perms.add(Manifest.permission.BLUETOOTH_SCAN)
        } else {
            perms.add(Manifest.permission.BLUETOOTH)
            perms.add(Manifest.permission.BLUETOOTH_ADMIN)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(perms.toTypedArray())
    }

    companion object {
        const val EXTRA_OPEN_PRO_PAYWALL = "com.bosecontrol.extra.OPEN_PRO_PAYWALL"
        const val EXTRA_PAYWALL_FEATURE_LABEL = "com.bosecontrol.extra.PAYWALL_FEATURE_LABEL"
    }
}
