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
import java.util.concurrent.atomic.AtomicReference

class RfcommBmapTransport private constructor(
    private val socket: BluetoothSocket,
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

    private val pendingWaiter = AtomicReference<PendingWaiter?>(null)
    private val pendingDrain = AtomicReference<PendingDrain?>(null)

    @Volatile
    private var lastWriteAtMs: Long = 0L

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
                    val combined = if (remainder.isEmpty()) {
                        readBuf.copyOf(count)
                    } else {
                        ByteArray(remainder.size + count).also { dst ->
                            remainder.copyInto(dst, 0)
                            readBuf.copyInto(dst, remainder.size, 0, count)
                        }
                    }

                    val parsed = BmapCodec.parseAllPackets(combined)
                    remainder = parsed.remainder
                    for (pkt in parsed.packets) {
                        var consumed = false

                        val waiter = pendingWaiter.get()
                        if (waiter != null &&
                            pkt.fblock == waiter.fblock &&
                            pkt.func == waiter.func &&
                            (pkt.op == BmapOp.STATUS || pkt.op == BmapOp.RESULT || pkt.op == BmapOp.ERROR)
                        ) {
                            if (pendingWaiter.compareAndSet(waiter, null)) {
                                waiter.deferred.complete(pkt)
                                consumed = true
                            }
                        }

                        if (!consumed) {
                            val drain = pendingDrain.get()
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
            } catch (_: IOException) {
                // Socket closed or disconnected
            } finally {
                closed.set(true)
                pendingWaiter.getAndSet(null)?.deferred?.completeExceptionally(IOException("RFCOMM disconnected"))
            }
        }
    }

    private suspend fun paceWriteIfNeeded() {
        val elapsed = System.currentTimeMillis() - lastWriteAtMs
        if (elapsed in 0 until MIN_WRITE_SPACING_MS) {
            delay(MIN_WRITE_SPACING_MS - elapsed)
        }
    }

    override suspend fun sendAndReceive(packet: BmapPacket, timeoutMs: Long): BmapPacket = ioMutex.withLock {
        if (!isConnected) throw IOException("RFCOMM socket is not connected")
        paceWriteIfNeeded()

        val deferred = CompletableDeferred<BmapPacket>()
        val waiter = PendingWaiter(packet.fblock, packet.func, deferred)
        pendingWaiter.set(waiter)
        try {
            withContext(Dispatchers.IO) {
                socket.outputStream.write(packet.toBytes())
                socket.outputStream.flush()
            }
            lastWriteAtMs = System.currentTimeMillis()
            // Event-driven wakeup: completes immediately on reader thread receipt (0ms artificial wait)
            withTimeout(timeoutMs) {
                deferred.await()
            }
        } finally {
            pendingWaiter.compareAndSet(waiter, null)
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
        paceWriteIfNeeded()

        val drain = PendingDrain(collectFblock, collectFunc)
        pendingDrain.set(drain)
        try {
            withContext(Dispatchers.IO) {
                socket.outputStream.write(packet.toBytes())
                socket.outputStream.flush()
            }
            lastWriteAtMs = System.currentTimeMillis()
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
            pendingDrain.compareAndSet(drain, null)
        }
    }

    override suspend fun close() {
        if (closed.compareAndSet(false, true)) {
            pendingWaiter.getAndSet(null)?.deferred?.cancel()
            pendingDrain.set(null)
            readerJob?.cancel()
            scope.cancel()
            withContext(Dispatchers.IO) {
                runCatching { socket.close() }
            }
        }
    }

    companion object {
        private const val MIN_WRITE_SPACING_MS = 15L
        private const val GREETING_DRAIN_MAX_MS = 85L
        private const val GREETING_IDLE_EXIT_MS = 30L

        @SuppressLint("MissingPermission")
        suspend fun connect(
            device: BluetoothDevice,
            preferredChannels: List<Int> = listOf(
                BmapFblocks.BOSE_RFCOMM_CHANNEL,
                BmapFblocks.BOSE_RFCOMM_CHANNEL_LEGACY
            )
        ): Pair<RfcommBmapTransport?, List<ConnectionAttemptTrace>> =
            withContext(Dispatchers.IO) {
                val traces = mutableListOf<ConnectionAttemptTrace>()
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
            val start = System.currentTimeMillis()
            val deadline = start + GREETING_DRAIN_MAX_MS
            var lastDataAt = start
            try {
                while (System.currentTimeMillis() < deadline) {
                    val avail = input.available()
                    if (avail > 0) {
                        val n = input.read(buf, 0, minOf(avail, buf.size))
                        if (n > 0) {
                            drained.write(buf, 0, n)
                            lastDataAt = System.currentTimeMillis()
                        }
                    } else {
                        if (System.currentTimeMillis() - lastDataAt >= GREETING_IDLE_EXIT_MS) {
                            break
                        }
                        Thread.sleep(10L)
                    }
                }
            } catch (_: Exception) {
                // Ignore non-fatal greeting drain issues
            }
            return drained.size()
        }
    }
}
