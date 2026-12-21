package com.bosecontrol.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.bosecontrol.bmap.diag.BondedDeviceSummary
import com.bosecontrol.bmap.transport.BmapTransport
import com.bosecontrol.bmap.transport.ConnectionAttemptTrace
import com.bosecontrol.bmap.transport.LinkPolicy
import com.bosecontrol.bmap.transport.TransportKind

data class ConnectOutcome(
    val transport: BmapTransport?,
    val traces: List<ConnectionAttemptTrace>,
    val errorMessage: String? = null
)

class DualTransportManager(private val context: Context) {

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    fun hasBluetoothPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun getPermissionSnapshot(): Map<String, Boolean> {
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
        return perms.associateWith { p ->
            ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun listBondedDevices(): List<BluetoothDevice> {
        if (!hasBluetoothPermissions()) return emptyList()
        val adapter = bluetoothAdapter ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        return runCatching { adapter.bondedDevices.orEmpty().toList() }.getOrDefault(emptyList())
    }

    @SuppressLint("MissingPermission")
    fun summarizeBondedDevices(): Pair<Int, List<BondedDeviceSummary>> {
        val bonded = listBondedDevices()
        val summaries = bonded.map { dev ->
            val name = runCatching { dev.name }.getOrNull().orEmpty().ifBlank { "Unnamed" }
            val mac = dev.address.orEmpty()
            BondedDeviceSummary(
                name = name,
                mac = mac,
                isBoseCandidate = isBoseCandidate(name, mac)
            )
        }
        return bonded.size to summaries.filter { it.isBoseCandidate }
    }

    @SuppressLint("MissingPermission")
    fun findTargetDevice(preferredMac: String?): BluetoothDevice? {
        val bonded = listBondedDevices()
        if (bonded.isEmpty()) return null
        if (!preferredMac.isNullOrBlank()) {
            bonded.firstOrNull { it.address.equals(preferredMac, ignoreCase = true) }?.let { return it }
        }
        // Prefer QC Ultra specifically, then any Bose device
        bonded.firstOrNull { dev ->
            val n = runCatching { dev.name }.getOrNull().orEmpty()
            n.contains("QC Ultra", ignoreCase = true) || n.contains("QuietComfort Ultra", ignoreCase = true)
        }?.let { return it }

        return bonded.firstOrNull { dev ->
            val n = runCatching { dev.name }.getOrNull().orEmpty()
            isBoseCandidate(n, dev.address.orEmpty())
        }
    }

    @SuppressLint("MissingPermission")
    fun isClassicAudioConnectedToThisDevice(device: BluetoothDevice): Boolean {
        // Check hidden BluetoothDevice.isConnected() AND A2DP/HFP profile connection state
        val deviceConnected = runCatching {
            val m = BluetoothDevice::class.java.getMethod("isConnected")
            (m.invoke(device) as? Boolean) == true
        }.getOrDefault(false)

        if (!deviceConnected) return false

        val adapter = bluetoothAdapter ?: return true
        val a2dpState = runCatching {
            adapter.getProfileConnectionState(BluetoothProfile.A2DP)
        }.getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
        val headsetState = runCatching {
            adapter.getProfileConnectionState(BluetoothProfile.HEADSET)
        }.getOrDefault(BluetoothProfile.STATE_DISCONNECTED)

        return a2dpState == BluetoothProfile.STATE_CONNECTED ||
            headsetState == BluetoothProfile.STATE_CONNECTED
    }

    /**
     * Connects to [device] obeying [LinkPolicy]:
     * - AUTO:
     *   - If Classic BT audio is actively connected to THIS phone -> RFCOMM first, BLE GATT fallback.
     *   - Otherwise (e.g. headphones playing on PC/tablet) -> BLE GATT first to avoid hijacking Classic audio, RFCOMM fallback.
     * - CLASSIC_ONLY: RFCOMM only.
     * - LE_ONLY: BLE GATT only.
     */
    @SuppressLint("MissingPermission")
    suspend fun connect(device: BluetoothDevice, policy: LinkPolicy): ConnectOutcome {
        if (!hasBluetoothPermissions()) {
            return ConnectOutcome(null, emptyList(), "블루투스 연결 권한(BLUETOOTH_CONNECT)이 필요합니다.")
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            return ConnectOutcome(null, emptyList(), "블루투스가 꺼져 있습니다.")
        }

        val allTraces = mutableListOf<ConnectionAttemptTrace>()

        val order: List<TransportKind> = when (policy) {
            LinkPolicy.CLASSIC_ONLY -> listOf(TransportKind.RFCOMM)
            LinkPolicy.LE_ONLY -> listOf(TransportKind.BLE_GATT)
            LinkPolicy.AUTO -> {
                val classicLocal = isClassicAudioConnectedToThisDevice(device)
                allTraces.add(
                    ConnectionAttemptTrace(
                        transport = TransportKind.NONE,
                        method = "LinkPolicy.AUTO decision",
                        success = true,
                        elapsedMs = 0L,
                        detail = if (classicLocal) {
                            "Classic audio connected locally -> RFCOMM first, BLE fallback"
                        } else {
                            "Classic audio NOT active locally -> BLE GATT first (non-intrusive), RFCOMM fallback"
                        }
                    )
                )
                if (classicLocal) {
                    listOf(TransportKind.RFCOMM, TransportKind.BLE_GATT)
                } else {
                    listOf(TransportKind.BLE_GATT, TransportKind.RFCOMM)
                }
            }
        }

        for (kind in order) {
            when (kind) {
                TransportKind.RFCOMM -> {
                    val (transport, traces) = RfcommBmapTransport.connect(device)
                    allTraces.addAll(traces)
                    if (transport != null) {
                        return ConnectOutcome(transport, allTraces)
                    }
                }
                TransportKind.BLE_GATT -> {
                    val (transport, traces) = BleGattBmapTransport.connect(context, device)
                    allTraces.addAll(traces)
                    if (transport != null) {
                        return ConnectOutcome(transport, allTraces)
                    }
                }
                TransportKind.NONE -> Unit
            }
        }

        return ConnectOutcome(
            transport = null,
            traces = allTraces,
            errorMessage = "헤드폰 연결 실패 (${policy.labelKo}). 전원이 켜져 있고 블루투스 페어링되어 있는지 확인하세요."
        )
    }

    companion object {
        private val BOSE_OUI_PREFIXES = setOf(
            "04:52:C7", "08:DF:1F", "2C:41:A1", "4C:87:5D",
            "60:AB:D2", "78:2B:64", "C8:7B:23", "E4:58:BC"
        )

        fun isBoseCandidate(name: String, mac: String): Boolean {
            val upperName = name.uppercase()
            if (upperName.contains("BOSE") ||
                upperName.contains("QC ULTRA") ||
                upperName.contains("QUIETCOMFORT") ||
                upperName.contains("WOLVERINE")
            ) {
                return true
            }
            val oui = mac.uppercase().take(8)
            return oui in BOSE_OUI_PREFIXES
        }
    }
}
