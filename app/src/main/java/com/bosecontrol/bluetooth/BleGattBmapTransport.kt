package com.bosecontrol.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.os.Build
import com.bosecontrol.bmap.protocol.*
import com.bosecontrol.bmap.transport.BmapTransport
import com.bosecontrol.bmap.transport.ConnectionAttemptTrace
import com.bosecontrol.bmap.transport.TransportKind
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class BleGattBmapTransport private constructor(
    private val gatt: BluetoothGatt,
    private val rwCharacteristic: BluetoothGattCharacteristic,
    private val callbackHandler: GattCallbackBridge,
    private val negotiatedMtu: Int,
    override val connectionTraces: List<ConnectionAttemptTrace>
) : BmapTransport {

    private data class PendingWaiter(
        val fblock: Int,
        val func: Int,
        val deferred: CompletableDeferred<BmapPacket>
    )

    private class PendingDrain(
        val fblock: Int,
        val func: Int,
        val items: MutableList<BmapPacket> = mutableListOf(),
        @Volatile var lastReceivedAt: Long = 0L
    )

    override val kind: TransportKind = TransportKind.BLE_GATT
    private val closed = AtomicBoolean(false)
    override val isConnected: Boolean get() = !closed.get() && callbackHandler.connected.get()

    private val ioMutex = Mutex()
    private val _unsolicited = MutableSharedFlow<BmapPacket>(
        replay = 0,
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    override val unsolicitedPackets: SharedFlow<BmapPacket> = _unsolicited.asSharedFlow()

    init {
        callbackHandler.onPacketReceived = { pkt ->
            var consumed = false
            val waiter = callbackHandler.pendingWaiter.get()
            if (waiter != null &&
                pkt.fblock == waiter.fblock &&
                pkt.func == waiter.func &&
                (pkt.op == BmapOp.STATUS || pkt.op == BmapOp.RESULT || pkt.op == BmapOp.ERROR)
            ) {
                if (callbackHandler.pendingWaiter.compareAndSet(waiter, null)) {
                    waiter.deferred.complete(pkt)
                    consumed = true
                }
            }

            if (!consumed) {
                val drain = callbackHandler.pendingDrain.get()
                if (drain != null && pkt.fblock == drain.fblock && pkt.func == drain.func) {
                    synchronized(drain) {
                        drain.items.add(pkt)
                        drain.lastReceivedAt = System.currentTimeMillis()
                    }
                    consumed = true
                }
            }

            if (!consumed && pkt.op == BmapOp.STATUS) {
                _unsolicited.tryEmit(pkt)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun writeFrame(frame: ByteArray) {
        val writeDeferred = CompletableDeferred<Int>()
        callbackHandler.pendingCharWrite = writeDeferred

        val initiatedOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val statusCode = gatt.writeCharacteristic(
                rwCharacteristic,
                frame,
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            )
            if (statusCode != BluetoothStatusCodes.SUCCESS) {
                callbackHandler.pendingCharWrite = null
                throw IOException("BLE writeCharacteristic failed immediately with BluetoothStatusCode=$statusCode")
            }
            true
        } else {
            @Suppress("DEPRECATION")
            rwCharacteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            rwCharacteristic.value = frame
            @Suppress("DEPRECATION")
            val ok = gatt.writeCharacteristic(rwCharacteristic)
            if (!ok) {
                callbackHandler.pendingCharWrite = null
                throw IOException("BLE writeCharacteristic returned false (legacy API)")
            }
            true
        }

        if (initiatedOk) {
            val cbStatus = withTimeout(2500L) { writeDeferred.await() }
            if (cbStatus != BluetoothGatt.GATT_SUCCESS) {
                throw IOException("BLE onCharacteristicWrite callback error status=$cbStatus")
            }
        }
    }

    override suspend fun sendAndReceive(packet: BmapPacket, timeoutMs: Long): BmapPacket = ioMutex.withLock {
        if (!isConnected) throw IOException("BLE GATT is not connected")
        val deferred = CompletableDeferred<BmapPacket>()
        val waiter = PendingWaiter(packet.fblock, packet.func, deferred)
        callbackHandler.pendingWaiter.set(waiter)
        try {
            val segments = BleFramer.segmentForBle(packet.toBytes(), negotiatedMtu)
            for (seg in segments) {
                writeFrame(seg)
            }
            withTimeout(timeoutMs) {
                deferred.await()
            }
        } finally {
            callbackHandler.pendingWaiter.compareAndSet(waiter, null)
        }
    }

    override suspend fun sendAndDrain(
        packet: BmapPacket,
        collectFblock: Int,
        collectFunc: Int,
        totalTimeoutMs: Long,
        idleWindowMs: Long
    ): List<BmapPacket> = ioMutex.withLock {
        if (!isConnected) throw IOException("BLE GATT is not connected")
        val drain = PendingDrain(collectFblock, collectFunc)
        callbackHandler.pendingDrain.set(drain)
        try {
            val segments = BleFramer.segmentForBle(packet.toBytes(), negotiatedMtu)
            for (seg in segments) {
                writeFrame(seg)
            }
            val deadline = System.currentTimeMillis() + totalTimeoutMs
            while (System.currentTimeMillis() < deadline) {
                delay(25L)
                val now = System.currentTimeMillis()
                val done = synchronized(drain) {
                    drain.items.isNotEmpty() && (now - drain.lastReceivedAt) >= idleWindowMs
                }
                if (done) break
            }
            synchronized(drain) { drain.items.toList() }
        } finally {
            callbackHandler.pendingDrain.compareAndSet(drain, null)
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun close() {
        if (closed.compareAndSet(false, true)) {
            callbackHandler.pendingWaiter.getAndSet(null)?.deferred?.cancel()
            callbackHandler.pendingDrain.set(null)
            runCatching { gatt.disconnect() }
            runCatching { gatt.close() }
        }
    }

    private class GattCallbackBridge : BluetoothGattCallback() {
        val connected = AtomicBoolean(false)
        val connectionDeferred = CompletableDeferred<Boolean>()
        val mtuDeferred = CompletableDeferred<Int>()
        val servicesDeferred = CompletableDeferred<Int>()
        @Volatile
        var pendingDescriptorWrite: CompletableDeferred<Int>? = null
        @Volatile
        var pendingCharWrite: CompletableDeferred<Int>? = null

        val pendingWaiter = AtomicReference<PendingWaiter?>(null)
        val pendingDrain = AtomicReference<PendingDrain?>(null)
        @Volatile
        var onPacketReceived: ((BmapPacket) -> Unit)? = null

        private val reassembler = BleReassembler()

        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                connected.set(true)
                connectionDeferred.complete(true)
            } else {
                connected.set(false)
                if (!connectionDeferred.isCompleted) {
                    connectionDeferred.complete(false)
                }
                pendingCharWrite?.complete(status)
                pendingDescriptorWrite?.complete(status)
                pendingWaiter.getAndSet(null)?.deferred?.completeExceptionally(
                    IOException("BLE GATT disconnected (status=$status)")
                )
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            val resolved = if (status == BluetoothGatt.GATT_SUCCESS && mtu >= BleFramer.DEFAULT_FALLBACK_MTU) {
                mtu
            } else {
                BleFramer.DEFAULT_FALLBACK_MTU
            }
            if (!mtuDeferred.isCompleted) {
                mtuDeferred.complete(resolved)
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (!servicesDeferred.isCompleted) {
                servicesDeferred.complete(status)
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            pendingDescriptorWrite?.complete(status)
            pendingDescriptorWrite = null
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            pendingCharWrite?.complete(status)
            pendingCharWrite = null
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleNotificationFrame(value)
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                @Suppress("DEPRECATION")
                val value = characteristic.value ?: return
                handleNotificationFrame(value)
            }
        }

        private fun handleNotificationFrame(frame: ByteArray) {
            val packets = synchronized(reassembler) {
                reassembler.feedAndParse(frame)
            } ?: return
            val listener = onPacketReceived ?: return
            for (pkt in packets) {
                listener(pkt)
            }
        }
    }

    companion object {
        private val SERVICE_UUID = UUID.fromString(BmapFblocks.BLE_BMAP_SERVICE_UUID)
        private val SECURE_CHAR_UUID = UUID.fromString(BmapFblocks.BLE_SECURE_RWN_CHAR_UUID)
        private val UNSECURE_CHAR_UUID = UUID.fromString(BmapFblocks.BLE_UNSECURE_RWN_CHAR_UUID)
        private val CCCD_UUID = UUID.fromString(BmapFblocks.BLE_CCCD_UUID)

        @SuppressLint("MissingPermission")
        suspend fun connect(
            context: Context,
            device: BluetoothDevice
        ): Pair<BleGattBmapTransport?, List<ConnectionAttemptTrace>> = withContext(Dispatchers.IO) {
            val traces = mutableListOf<ConnectionAttemptTrace>()
            val start = System.currentTimeMillis()
            val bridge = GattCallbackBridge()
            var gatt: BluetoothGatt? = null

            try {
                gatt = device.connectGatt(context, false, bridge, BluetoothDevice.TRANSPORT_LE)
                if (gatt == null) {
                    traces.add(
                        ConnectionAttemptTrace(
                            TransportKind.BLE_GATT,
                            "connectGatt(TRANSPORT_LE)",
                            false,
                            System.currentTimeMillis() - start,
                            "connectGatt returned null"
                        )
                    )
                    return@withContext null to traces
                }

                val connected = withTimeoutOrNull(6500L) { bridge.connectionDeferred.await() } ?: false
                if (!connected) {
                    runCatching { gatt.close() }
                    traces.add(
                        ConnectionAttemptTrace(
                            TransportKind.BLE_GATT,
                            "connectGatt(TRANSPORT_LE)",
                            false,
                            System.currentTimeMillis() - start,
                            "GATT connection failed or timed out"
                        )
                    )
                    return@withContext null to traces
                }

                // Request MTU 247 (fast timeout so we don't stall on non-responding stacks)
                val mtuStart = System.currentTimeMillis()
                gatt.requestMtu(BleFramer.DEFAULT_REQUESTED_MTU)
                val negotiatedMtu = withTimeoutOrNull(1800L) { bridge.mtuDeferred.await() }
                    ?: BleFramer.DEFAULT_FALLBACK_MTU
                traces.add(
                    ConnectionAttemptTrace(
                        TransportKind.BLE_GATT,
                        "requestMtu(${BleFramer.DEFAULT_REQUESTED_MTU})",
                        true,
                        System.currentTimeMillis() - mtuStart,
                        "Negotiated MTU=$negotiatedMtu (chunkSize=${BleFramer.chunkSizeForMtu(negotiatedMtu)})"
                    )
                )

                // Discover services
                val discStart = System.currentTimeMillis()
                gatt.discoverServices()
                val discStatus = withTimeoutOrNull(4500L) { bridge.servicesDeferred.await() } ?: -1
                if (discStatus != BluetoothGatt.GATT_SUCCESS) {
                    runCatching { gatt.close() }
                    traces.add(
                        ConnectionAttemptTrace(
                            TransportKind.BLE_GATT,
                            "discoverServices",
                            false,
                            System.currentTimeMillis() - discStart,
                            "Service discovery failed status=$discStatus"
                        )
                    )
                    return@withContext null to traces
                }

                val service = gatt.getService(SERVICE_UUID)
                if (service == null) {
                    val found = gatt.services.joinToString(",") { it.uuid.toString().take(8) }
                    runCatching { gatt.close() }
                    traces.add(
                        ConnectionAttemptTrace(
                            TransportKind.BLE_GATT,
                            "getService(0000febe)",
                            false,
                            System.currentTimeMillis() - discStart,
                            "BMAP GATT service not found; discovered=[$found]"
                        )
                    )
                    return@withContext null to traces
                }

                val secureChar = service.getCharacteristic(SECURE_CHAR_UUID)
                val unsecureChar = service.getCharacteristic(UNSECURE_CHAR_UUID)
                val chosenChar = secureChar ?: unsecureChar
                val chosenLabel = when {
                    secureChar != null -> "Secure RWN (c65b8f2f)"
                    unsecureChar != null -> "Unsecure RWN (d417c028)"
                    else -> null
                }

                if (chosenChar == null || chosenLabel == null) {
                    runCatching { gatt.close() }
                    traces.add(
                        ConnectionAttemptTrace(
                            TransportKind.BLE_GATT,
                            "selectCharacteristic",
                            false,
                            System.currentTimeMillis() - discStart,
                            "Neither Secure nor Unsecure BMAP RWN characteristic found"
                        )
                    )
                    return@withContext null to traces
                }

                // Enable notifications via CCCD
                gatt.setCharacteristicNotification(chosenChar, true)
                val cccd = chosenChar.getDescriptor(CCCD_UUID)
                if (cccd != null) {
                    val descDeferred = CompletableDeferred<Int>()
                    bridge.pendingDescriptorWrite = descDeferred

                    val writeInitiated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val code = gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                        code == BluetoothStatusCodes.SUCCESS
                    } else {
                        @Suppress("DEPRECATION")
                        cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        gatt.writeDescriptor(cccd)
                    }

                    if (!writeInitiated) {
                        bridge.pendingDescriptorWrite = null
                        runCatching { gatt.close() }
                        traces.add(
                            ConnectionAttemptTrace(
                                TransportKind.BLE_GATT,
                                "writeDescriptor(CCCD)",
                                false,
                                System.currentTimeMillis() - start,
                                "Failed to initiate CCCD notification write on $chosenLabel"
                            )
                        )
                        return@withContext null to traces
                    }

                    val descStatus = withTimeoutOrNull(2500L) { descDeferred.await() } ?: -1
                    if (descStatus != BluetoothGatt.GATT_SUCCESS) {
                        runCatching { gatt.close() }
                        traces.add(
                            ConnectionAttemptTrace(
                                TransportKind.BLE_GATT,
                                "onDescriptorWrite(CCCD)",
                                false,
                                System.currentTimeMillis() - start,
                                "CCCD callback error status=$descStatus on $chosenLabel"
                            )
                        )
                        return@withContext null to traces
                    }
                }

                traces.add(
                    ConnectionAttemptTrace(
                        TransportKind.BLE_GATT,
                        "ready($chosenLabel)",
                        true,
                        System.currentTimeMillis() - start,
                        "Connected BLE GATT with $chosenLabel, MTU=$negotiatedMtu"
                    )
                )

                BleGattBmapTransport(
                    gatt = gatt,
                    rwCharacteristic = chosenChar,
                    callbackHandler = bridge,
                    negotiatedMtu = negotiatedMtu,
                    connectionTraces = traces.toList()
                ) to traces
            } catch (e: Exception) {
                runCatching { gatt?.close() }
                traces.add(
                    ConnectionAttemptTrace(
                        TransportKind.BLE_GATT,
                        "connectGatt",
                        false,
                        System.currentTimeMillis() - start,
                        "${e.javaClass.simpleName}: ${e.message}"
                    )
                )
                null to traces
            }
        }
    }
}
