package com.bosecontrol.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import com.bosecontrol.bmap.protocol.BmapCodec
import com.bosecontrol.bmap.protocol.BmapFblocks
import com.bosecontrol.bmap.protocol.BmapOp
import com.bosecontrol.bmap.protocol.BmapPacket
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
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class RfcommBmapTransport private constructor(
    private val socket: BluetoothSocket,
    override val connectionTraces: List<ConnectionAttemptTrace>
) : BmapTransport {

    override val kind: TransportKind = TransportKind.RFCOMM
    private val closed = AtomicBoolean(false)
    override val isConnected: Boolean get() = !closed.get() && socket.isConnected

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioMutex = Mutex()
    private val _unsolicited = MutableSharedFlow<BmapPacket>(
        replay = 0,
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    override val unsolicitedPackets: SharedFlow<BmapPacket> = _unsolicited.asSharedFlow()

    private val incomingPackets = MutableSharedFlow<BmapPacket>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    @Volatile
    private var activeWaitKey: Pair<Int, Int>? = null

    @Volatile
    private var activeDrainKey: Pair<Int, Int>? = null

    private var readerJob: Job? = null

    init {
        startReaderLoop()
    }

    private fun startReaderLoop() {
        readerJob = scope.launch {
            val input = socket.inputStream
            val readBuf = ByteArray(1024)
            var remainder = ByteArray(0)
            try {
                while (isActive && !closed.get()) {
                    val count = input.read(readBuf)
                    if (count <= 0) break
                    val combined = ByteArray(remainder.size + count)
                    remainder.copyInto(combined, 0)
                    readBuf.copyInto(combined, remainder.size, 0, count)

                    val parsed = BmapCodec.parseAllPackets(combined)
                    remainder = parsed.remainder
                    for (pkt in parsed.packets) {
                        incomingPackets.tryEmit(pkt)
                        val key = pkt.fblock to pkt.func
                        val isExpected = (key == activeWaitKey) || (key == activeDrainKey)
                        if (!isExpected && pkt.op == BmapOp.STATUS) {
                            _unsolicited.tryEmit(pkt)
                        }
                    }
                }
            } catch (_: IOException) {
                // Socket closed or disconnected
            } finally {
                closed.set(true)
            }
        }
    }

    override suspend fun sendAndReceive(packet: BmapPacket, timeoutMs: Long): BmapPacket = ioMutex.withLock {
        if (!isConnected) throw IOException("RFCOMM socket is not connected")
        val targetKey = packet.fblock to packet.func
        val deferred = CompletableDeferred<BmapPacket>()

        val collectorJob = scope.launch {
            incomingPackets.collect { pkt ->
                if (pkt.fblock == targetKey.first && pkt.func == targetKey.second &&
                    (pkt.op == BmapOp.STATUS || pkt.op == BmapOp.RESULT || pkt.op == BmapOp.ERROR)
                ) {
                    deferred.complete(pkt)
                }
            }
        }

        activeWaitKey = targetKey
        try {
            withContext(Dispatchers.IO) {
                socket.outputStream.write(packet.toBytes())
                socket.outputStream.flush()
            }
            delay(WRITE_SETTLE_MS)
            withTimeout(timeoutMs) {
                deferred.await()
            }
        } finally {
            activeWaitKey = null
            collectorJob.cancel()
        }
    }

    override suspend fun sendAndDrain(
        packet: BmapPacket,
        collectFblock: Int,
        collectFunc: Int,
        totalTimeoutMs: Long,
        idleWindowMs: Long
    ): List<BmapPacket> = ioMutex.withLock {
        if (!isConnected) throw IOException("RFCOMM socket is not connected")
        val collected = mutableListOf<BmapPacket>()
        var lastReceivedAt = System.currentTimeMillis()
        val drainKey = collectFblock to collectFunc

        val collectorJob = scope.launch {
            incomingPackets.collect { pkt ->
                if (pkt.fblock == collectFblock && pkt.func == collectFunc) {
                    synchronized(collected) {
                        collected.add(pkt)
                        lastReceivedAt = System.currentTimeMillis()
                    }
                }
            }
        }

        activeDrainKey = drainKey
        try {
            withContext(Dispatchers.IO) {
                socket.outputStream.write(packet.toBytes())
                socket.outputStream.flush()
            }
            delay(WRITE_SETTLE_MS)
            val deadline = System.currentTimeMillis() + totalTimeoutMs
            while (System.currentTimeMillis() < deadline) {
                delay(50L)
                val now = System.currentTimeMillis()
                val hasAny = synchronized(collected) { collected.isNotEmpty() }
                if (hasAny && (now - lastReceivedAt) >= idleWindowMs) {
                    break
                }
            }
            synchronized(collected) { collected.toList() }
        } finally {
            activeDrainKey = null
            collectorJob.cancel()
        }
    }

    override suspend fun close() {
        if (closed.compareAndSet(false, true)) {
            readerJob?.cancel()
            scope.cancel()
            withContext(Dispatchers.IO) {
                runCatching { socket.close() }
            }
        }
    }

    companion object {
        private const val WRITE_SETTLE_MS = 25L
        private const val GREETING_DRAIN_MS = 160L

        @SuppressLint("MissingPermission")
        suspend fun connect(device: BluetoothDevice): Pair<RfcommBmapTransport?, List<ConnectionAttemptTrace>> =
            withContext(Dispatchers.IO) {
                val traces = mutableListOf<ConnectionAttemptTrace>()

                val attempts: List<Pair<String, () -> BluetoothSocket>> = listOf(
                    "createInsecureRfcommSocket(${BmapFblocks.BOSE_RFCOMM_CHANNEL}) [reflection]" to {
                        val method = BluetoothDevice::class.java.getMethod(
                            "createInsecureRfcommSocket",
                            Int::class.javaPrimitiveType
                        )
                        method.invoke(device, BmapFblocks.BOSE_RFCOMM_CHANNEL) as BluetoothSocket
                    },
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

                for ((methodName, socketFactory) in attempts) {
                    val start = System.currentTimeMillis()
                    var sock: BluetoothSocket? = null
                    try {
                        sock = socketFactory()
                        sock.connect()
                        val drained = drainGreetingBytes(sock)
                        val elapsed = System.currentTimeMillis() - start
                        traces.add(
                            ConnectionAttemptTrace(
                                transport = TransportKind.RFCOMM,
                                method = methodName,
                                success = true,
                                elapsedMs = elapsed,
                                detail = "Connected, drained $drained greeting bytes"
                            )
                        )
                        return@withContext RfcommBmapTransport(sock, traces.toList()) to traces
                    } catch (e: Exception) {
                        val elapsed = System.currentTimeMillis() - start
                        runCatching { sock?.close() }
                        traces.add(
                            ConnectionAttemptTrace(
                                transport = TransportKind.RFCOMM,
                                method = methodName,
                                success = false,
                                elapsedMs = elapsed,
                                detail = "${e.javaClass.simpleName}: ${e.message}"
                            )
                        )
                    }
                }

                null to traces
            }

        private fun drainGreetingBytes(socket: BluetoothSocket): Int {
            val input = socket.inputStream
            val drained = ByteArrayOutputStream()
            val buf = ByteArray(256)
            val deadline = System.currentTimeMillis() + GREETING_DRAIN_MS
            try {
                while (System.currentTimeMillis() < deadline) {
                    val avail = input.available()
                    if (avail > 0) {
                        val n = input.read(buf, 0, minOf(avail, buf.size))
                        if (n > 0) drained.write(buf, 0, n)
                    } else {
                        Thread.sleep(25L)
                    }
                }
            } catch (_: Exception) {
                // Ignore non-fatal greeting drain issues
            }
            return drained.size()
        }
    }
}
