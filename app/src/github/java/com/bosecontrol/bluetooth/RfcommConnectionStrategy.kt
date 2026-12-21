package com.bosecontrol.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import com.bosecontrol.bmap.protocol.BmapFblocks
import java.util.UUID

/**
 * GitHub sideload flavor RFCOMM strategy:
 * Uses reflection channel 2/8 bypass first (for OEM SDP bugs), then Bose UUID SDP, then Standard SPP.
 */
object RfcommConnectionStrategy {
    const val USES_HIDDEN_REFLECTION = true

    @SuppressLint("MissingPermission")
    fun buildSocketAttempts(
        device: BluetoothDevice,
        preferredChannels: List<Int>
    ): List<Pair<String, () -> BluetoothSocket>> {
        val distinctChannels = preferredChannels.distinct()
            .ifEmpty { listOf(BmapFblocks.BOSE_RFCOMM_CHANNEL, BmapFblocks.BOSE_RFCOMM_CHANNEL_LEGACY) }

        val attempts = mutableListOf<Pair<String, () -> BluetoothSocket>>()
        for (channel in distinctChannels) {
            attempts.add(
                "createInsecureRfcommSocket($channel) [reflection]" to {
                    val method = BluetoothDevice::class.java.getMethod(
                        "createInsecureRfcommSocket",
                        Int::class.javaPrimitiveType
                    )
                    method.invoke(device, channel) as BluetoothSocket
                }
            )
        }
        attempts.add(
            "createInsecureRfcommSocketToServiceRecord(Bose UUID)" to {
                device.createInsecureRfcommSocketToServiceRecord(
                    UUID.fromString(BmapFblocks.BOSE_RFCOMM_UUID)
                )
            }
        )
        attempts.add(
            "createInsecureRfcommSocketToServiceRecord(Standard SPP)" to {
                device.createInsecureRfcommSocketToServiceRecord(
                    UUID.fromString(BmapFblocks.STANDARD_SPP_UUID)
                )
            }
        )
        return attempts
    }

    @SuppressLint("MissingPermission")
    fun isDeviceConnectedViaClassic(device: BluetoothDevice, adapter: BluetoothAdapter?): Boolean {
        val deviceConnected = runCatching {
            val m = BluetoothDevice::class.java.getMethod("isConnected")
            (m.invoke(device) as? Boolean) == true
        }.getOrDefault(false)
        if (!deviceConnected) return false

        if (adapter == null) return true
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
