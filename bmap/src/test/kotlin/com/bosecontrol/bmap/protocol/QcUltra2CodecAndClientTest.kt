package com.bosecontrol.bmap.protocol

import com.bosecontrol.bmap.transport.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class QcUltra2CodecAndClientTest {

    @Test
    fun audioSettingsPayloadEnforcesAutoCncZeroGuardByDefault() {
        val input = AudioSettings(
            cncLevel = 6,
            autoCnc = true, // requested true, must be forced to 0 unless allowAutoCnc=true
            spatial = SpatialMode.STILL,
            windBlock = true,
            ancToggle = true
        )
        val safePayload = QcUltra2Codec.encodeAudioSettingsPayload(input, allowAutoCnc = false)
        assertArrayEquals(byteArrayOf(6, 0, 1, 1, 1), safePayload)

        val explicitPayload = QcUltra2Codec.encodeAudioSettingsPayload(input, allowAutoCnc = true)
        assertArrayEquals(byteArrayOf(6, 1, 1, 1, 1), explicitPayload)

        val parsed = QcUltra2Codec.parseAudioSettings(explicitPayload)
        assertEquals(input, parsed)
    }

    @Test
    fun activeSenseError8TriggersSafeAwareFallbackWithoutCrash() = runTest {
        val sent = mutableListOf<BmapPacket>()
        val fakeTransport = FakeBmapTransport(responder = { req ->
            sent.add(req)
            when {
                req.fblock == 31 && req.func == 3 && req.op == BmapOp.START ->
                    BmapPacket(31, 3, BmapOp.STATUS, byteArrayOf(1))
                req.fblock == 31 && req.func == 10 && req.op == BmapOp.SETGET && req.payload[1].toInt() == 1 ->
                    // QC Ultra 2 HP firmware returning Runtime Error 8
                    BmapPacket(31, 10, BmapOp.ERROR, byteArrayOf(BmapError.RUNTIME.code.toByte()))
                req.fblock == 31 && req.func == 10 && req.op == BmapOp.SETGET && req.payload[1].toInt() == 0 ->
                    BmapPacket(31, 10, BmapOp.STATUS, req.payload)
                else -> BmapPacket(req.fblock, req.func, BmapOp.STATUS)
            }
        })

        val client = BmapClient(fakeTransport)
        val res = client.applyActiveSense(
            enabled = true,
            baseSettings = AudioSettings(cncLevel = 0, autoCnc = true, spatial = SpatialMode.OFF, windBlock = false)
        )

        assertTrue(res.fallbackTriggered)
        assertEquals(8, res.errorCode)
        assertEquals(HeadphoneMode.AWARE, res.mode)
        assertFalse(res.settings.autoCnc)
        assertNotNull(res.noticeKo)
        // Verified exact sequence: [31.3] START Aware -> [31.10] autoCnc=1 -> [31.10] autoCnc=0 fallback
        assertEquals(3, sent.size)
        assertEquals(1, sent[1].payload[1].toInt())
        assertEquals(0, sent[2].payload[1].toInt())
    }

    @Test
    fun eqSignedNegativeAndPositiveEncodingAndParsing() {
        val eq = EqSettings(bass = -3, mid = 2, treble = -1)
        val pkts = QcUltra2Codec.buildSetAllEqBands(eq)
        assertEquals(3, pkts.size)
        assertArrayEquals(byteArrayOf((-3).toByte(), 0), pkts[0].payload)
        assertArrayEquals(byteArrayOf(2, 1), pkts[1].payload)
        assertArrayEquals(byteArrayOf((-1).toByte(), 2), pkts[2].payload)

        // Response: 4-byte repeating [min, max, current, bandId]
        val respPayload = byteArrayOf(
            (-10).toByte(), 10, (-3).toByte(), 0,
            (-10).toByte(), 10, 2, 1,
            (-10).toByte(), 10, (-1).toByte(), 2
        )
        val parsed = QcUltra2Codec.parseEqSettings(respPayload)
        assertEquals(eq, parsed)
    }

    @Test
    fun batteryParsesSingleByteAndComponentFormatsSafely() {
        assertEquals(85, QcUltra2Codec.parseBattery(byteArrayOf(85))?.percent)
        assertEquals(72, QcUltra2Codec.parseBattery(byteArrayOf(72, 0, 0, 0))?.percent)

        val singleComp = QcUltra2Codec.parseBattery(byteArrayOf(1, 90, 0, 0))
        assertNotNull(singleComp)
        assertEquals(90, singleComp!!.percent)
        assertEquals(1, singleComp.components.size)

        val dualComp = QcUltra2Codec.parseBattery(byteArrayOf(1, 80, 0, 0, 2, 85, 0, 0))
        assertNotNull(dualComp)
        assertEquals(80, dualComp!!.percent)
        assertEquals(2, dualComp.components.size)
    }

    @Test
    fun multipointSidetonePairedDevicesAndRoutingParse() {
        assertEquals(true, QcUltra2Codec.parseMultipoint(byteArrayOf(0x02)))
        assertEquals(false, QcUltra2Codec.parseMultipoint(byteArrayOf(0x00)))
        assertArrayEquals(byteArrayOf(1), QcUltra2Codec.buildSetMultipoint(true).payload)

        assertEquals(SidetoneState(1, 2), QcUltra2Codec.parseSidetone(byteArrayOf(1, 2)))

        val macBytes = byteArrayOf(0x2C, 0x41, 0xA1.toByte(), 0x11, 0x22, 0x33)
        val paired = QcUltra2Codec.parsePairedDevices(macBytes)
        assertEquals(listOf("2C:41:A1:11:22:33"), paired)

        val infoPayload = byteArrayOf(0x00, 0x01, 0x03) + "Galaxy Z Fold8".toByteArray()
        assertEquals("Galaxy Z Fold8", QcUltra2Codec.parseDeviceInfoName(infoPayload))

        val routePkt = QcUltra2Codec.buildAudioRouting("2C:41:A1:11:22:33")
        assertEquals(BmapOp.START, routePkt.op)
        assertEquals(0x82, routePkt.payload[0].toInt() and 0xFF)
        assertEquals(7, routePkt.payload.size)

        val activeSrcPayload = byteArrayOf(0x00, 0x00, 0x01) + macBytes
        val activeSrc = QcUltra2Codec.parseActiveSource(activeSrcPayload)
        assertEquals(SourceType.BLUETOOTH, activeSrc?.sourceType)
        assertEquals("2C:41:A1:11:22:33", activeSrc?.mac)
    }

    @Test
    fun protocolProbeDrainsModesAndCollectsAll12Blocks() = runTest {
        val fake = FakeBmapTransport(
            responder = { req ->
                when (req.fblock to req.func) {
                    0 to 5 -> BmapPacket(0, 5, BmapOp.STATUS, "4.5.30".toByteArray())
                    1 to 2 -> BmapPacket(1, 2, BmapOp.STATUS, byteArrayOf(0) + "QC Ultra 2".toByteArray())
                    1 to 7 -> BmapPacket(1, 7, BmapOp.STATUS, byteArrayOf((-10).toByte(), 10, (-2).toByte(), 0, (-10).toByte(), 10, 0, 1, (-10).toByte(), 10, 1, 2))
                    1 to 10 -> BmapPacket(1, 10, BmapOp.STATUS, byteArrayOf(0x02))
                    1 to 11 -> BmapPacket(1, 11, BmapOp.STATUS, byteArrayOf(1, 1))
                    2 to 2 -> BmapPacket(2, 2, BmapOp.STATUS, byteArrayOf(92))
                    2 to 3 -> BmapPacket(2, 3, BmapOp.STATUS, byteArrayOf(0))
                    4 to 4 -> BmapPacket(4, 4, BmapOp.STATUS, byteArrayOf(0x2C, 0x41, 0xA1.toByte(), 0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte()))
                    5 to 1 -> BmapPacket(5, 1, BmapOp.STATUS, byteArrayOf(0, 0, 1, 0x2C, 0x41, 0xA1.toByte(), 0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte()))
                    31 to 3 -> BmapPacket(31, 3, BmapOp.STATUS, byteArrayOf(0))
                    31 to 10 -> BmapPacket(31, 10, BmapOp.STATUS, byteArrayOf(6, 0, 0, 1, 1))
                    else -> BmapPacket(req.fblock, req.func, BmapOp.ERROR, byteArrayOf(4))
                }
            },
            drainResponder = { _, _, _ ->
                listOf(
                    BmapPacket(31, 6, BmapOp.STATUS, byteArrayOf(0, 0) + "Quiet".toByteArray()),
                    BmapPacket(31, 6, BmapOp.STATUS, byteArrayOf(1, 0) + "Aware".toByteArray())
                )
            }
        )

        val probes = BmapClient(fake).runProtocolProbe()
        assertEquals(12, probes.size)
        assertTrue(probes.any { it.fblock == 0 && it.func == 5 && it.parsedSummary == "4.5.30" })
        assertTrue(probes.any { it.fblock == 31 && it.func == 1 && it.parsedSummary.contains("frames=2") })
        assertTrue(probes.any { it.fblock == 31 && it.func == 10 && it.parsedSummary.contains("anc=6") })
    }

    private class FakeBmapTransport(
        private val responder: (BmapPacket) -> BmapPacket,
        private val drainResponder: (BmapPacket, Int, Int) -> List<BmapPacket> = { _, _, _ -> emptyList() }
    ) : BmapTransport {
        override val kind: TransportKind = TransportKind.RFCOMM
        override val isConnected: Boolean = true
        override val connectionTraces: List<ConnectionAttemptTrace> = emptyList()
        override val unsolicitedPackets: SharedFlow<BmapPacket> = MutableSharedFlow()

        override suspend fun sendAndReceive(packet: BmapPacket, timeoutMs: Long): BmapPacket = responder(packet)

        override suspend fun sendAndDrain(
            packet: BmapPacket,
            collectFblock: Int,
            collectFunc: Int,
            totalTimeoutMs: Long,
            idleWindowMs: Long
        ): List<BmapPacket> = drainResponder(packet, collectFblock, collectFunc)

        override suspend fun close() = Unit
    }
}
