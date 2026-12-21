package com.bosecontrol

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import com.bosecontrol.data.BoseControllerRepository
import com.bosecontrol.ui.BoseControlApp
import com.bosecontrol.ui.theme.BoseControlTheme

class MainActivity : ComponentActivity() {

    private lateinit var repository: BoseControllerRepository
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
        hasBtPermissionState.value = repository.transportManager.hasBluetoothPermissions()

        setContent {
            BoseControlTheme {
                BoseControlApp(
                    repository = repository,
                    hasBluetoothPermission = hasBtPermissionState.value,
                    onRequestPermissions = { requestRequiredPermissions() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasBtPermissionState.value = repository.transportManager.hasBluetoothPermissions()
        if (hasBtPermissionState.value) {
            repository.refreshBondedDevices()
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
