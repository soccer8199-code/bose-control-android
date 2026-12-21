package com.bosecontrol.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import com.bosecontrol.bmap.protocol.BmapFblocks
import java.util.UUID

/**
 * Google Play flavor RFCOMM strategy:
 * Strictly uses public Android SDK Bluetooth APIs only (zero hidden Non-SDK reflection).
 * Connects via Bose BMAP Service UUID SDP, then Standard SPP UUID (with BLE GATT 0000febe fallback).
 */
object RfcommConnectionStrategy {
    const val USES_HIDDEN_REFLECTION = false

    @SuppressLint("MissingPermission")
    fun buildSocketAttempts(
        device: BluetoothDevice,
        @Suppress("UNUSED_PARAMETER") preferredChannels: List<Int>
    ): List<Pair<String, () -> BluetoothSocket>> {
        return listOf(
            "createInsecureRfcommSocketToServiceRecord(Bose UUID)" to {
                device.createInsecureRfcommSocketToServiceRecord(
                    UUID.fromString(BmapFblocks.BOSE_RFCOMM_UUID)
                )
            },
            "createInsecureRfcommSocketToServiceRecord(Standard SPP)" to {
                device.createInsecureRfcommSocketToServiceRecord(
                    UUID.fromString(BmapFblocks.STANDARD_SPP_UUID)
                )
            }
        )
    }

    @SuppressLint("MissingPermission")
    fun isDeviceConnectedViaClassic(
        @Suppress("UNUSED_PARAMETER") device: BluetoothDevice,
        adapter: BluetoothAdapter?
    ): Boolean {
        if (adapter == null) return false
        val a2dpState = runCatching {
            adapter.getProfileConnectionState(BluetoothProfile.A2DP)
        }.getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
        val headsetState = runCatching {
            adapter.getProfileConnectionState(BluetoothProfile.HEADSET)
        }.getOrDefault(BluetoothProfile.STATE_DISCONNECTED)

        return a2dpState == BluetoothProfile.STATE_CONNECTED ||
            headsetState == BluetoothProfile.STATE_CONNECTED
    }
}
