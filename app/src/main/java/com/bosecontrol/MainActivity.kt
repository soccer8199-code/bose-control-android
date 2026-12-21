package com.bosecontrol

import android.Manifest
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
import com.bosecontrol.data.BoseControllerRepository
import com.bosecontrol.ui.BoseControlApp
import com.bosecontrol.ui.theme.BoseControlTheme
import com.bosecontrol.update.FlavorUpdateController

class MainActivity : ComponentActivity() {

    private lateinit var repository: BoseControllerRepository
    private lateinit var updateController: FlavorUpdateController
    private lateinit var adController: FlavorAdController
    private val hasBtPermissionState = mutableStateOf(false)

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
        hasBtPermissionState.value = repository.transportManager.hasBluetoothPermissions()

        setContent {
            val adState by adController.state.collectAsStateWithLifecycle()
            BoseControlTheme {
                BoseControlApp(
                    repository = repository,
                    hasBluetoothPermission = hasBtPermissionState.value,
                    onRequestPermissions = { requestRequiredPermissions() },
                    updateHost = updateController,
                    adState = adState,
                    onWatchRewardedForAdFree = {
                        adController.showRewardedAdForAdFree(this) { msg ->
                            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    onOpenAdPrivacyOptions = {
                        adController.showPrivacyOptionsForm(this) { msg ->
                            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }
        }

        // Silent background check once on startup (GitHub flavor only; No-Op in Play flavor)
        updateController.startBackgroundCheck()
        // Asynchronous UMP consent & MobileAds init (Play flavor only; No-Op in GitHub flavor)
        adController.initialize(this)
    }

    override fun onResume() {
        super.onResume()
        hasBtPermissionState.value = repository.transportManager.hasBluetoothPermissions()
        adController.refreshAdFreeStatus()
        if (hasBtPermissionState.value) {
            repository.warmUpInBackground()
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
}
