package com.bosecontrol.bmap.protocol

import com.bosecontrol.bmap.diag.DeviceProfileDiagnostic
import com.bosecontrol.bmap.diag.DiagnosticFormatter
import com.bosecontrol.bmap.diag.DiagnosticReport
import com.bosecontrol.bmap.preset.BuiltInPresets
import com.bosecontrol.bmap.transport.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class UniversalBoseProfileTest {

    @Test
    fun catalogResolvesAllBoseModelsByNameAndProductId() {
        assertEquals(BoseDeviceCatalog.ID_QC_ULTRA2, DeviceProfileResolver.resolveHint("Bose QC Ultra 2").id)
        assertEquals(BoseDeviceCatalog.ID_QC_ULTRA2, DeviceProfileResolver.resolveHint("QuietComfort Ultra Headphones").id)
        assertEquals(BoseDeviceCatalog.ID_QC_ULTRA2, DeviceProfileResolver.resolveByProductId(0x4082)?.id)
        assertEquals(BoseDeviceCatalog.ID_QC_ULTRA2, DeviceProfileResolver.resolveByProductId(0x4066)?.id)

        assertEquals(BoseDeviceCatalog.ID_QC_ULTRA2_EARBUDS, DeviceProfileResolver.resolveHint("Bose QC Ultra Earbuds").id)
        assertEquals(BoseDeviceCatalog.ID_QC_ULTRA2_EARBUDS, DeviceProfileResolver.resolveHint("Bose QC Earbuds II").id)
        assertEquals(BoseDeviceCatalog.ID_QC_ULTRA2_EARBUDS, DeviceProfileResolver.resolveByProductId(0x4062)?.id)

        assertEquals(BoseDeviceCatalog.ID_ULTRA_OPEN, DeviceProfileResolver.resolveHint("Bose Ultra Open Earbuds").id)
        assertEquals(BoseDeviceCatalog.ID_ULTRA_OPEN, DeviceProfileResolver.resolveByProductId(0x4068)?.id)

        assertEquals(BoseDeviceCatalog.ID_QC_PRINCE, DeviceProfileResolver.resolveHint("Bose QuietComfort Headphones").id)
        assertEquals(BoseDeviceCatalog.ID_QC_PRINCE, DeviceProfileResolver.resolveHint("Bose QC SC").id)
        assertEquals(BoseDeviceCatalog.ID_QC_PRINCE, DeviceProfileResolver.resolveByProductId(0x4075)?.id)

        assertEquals(BoseDeviceCatalog.ID_QC45, DeviceProfileResolver.resolveHint("Bose QC45").id)
        assertEquals(BoseDeviceCatalog.ID_QC45, DeviceProfileResolver.resolveByProductId(0x4039)?.id)

        assertEquals(BoseDeviceCatalog.ID_QC_EARBUDS, DeviceProfileResolver.resolveHint("Bose QC Earbuds").id)
        assertEquals(BoseDeviceCatalog.ID_QC_EARBUDS, DeviceProfileResolver.resolveByProductId(0x402F)?.id)

        assertEquals(BoseDeviceCatalog.ID_NC700, DeviceProfileResolver.resolveHint("Bose NC 700 Headphones").id)
        assertEquals(BoseDeviceCatalog.ID_NC700, DeviceProfileResolver.resolveByProductId(0x4024)?.id)

        assertEquals(BoseDeviceCatalog.ID_QC35, DeviceProfileResolver.resolveHint("Bose QC35 II").id)
        assertEquals(BoseDeviceCatalog.ID_QC35, DeviceProfileResolver.resolveByProductId(0x4020)?.id)
        assertEquals(BoseDeviceCatalog.ID_QC35, DeviceProfileResolver.resolveByProductId(0x400C)?.id)

        assertEquals(BoseDeviceCatalog.ID_GENERIC_BMAP, DeviceProfileResolver.resolveHint("Bose Unknown Future Model").id)

        // Manual override takes highest precedence
        val forced = DeviceProfileResolver.resolveHint(
            deviceName = "Bose QC Ultra 2",
            productId = 0x4082,
            manualOverrideId = BoseDeviceCatalog.ID_NC700
        )
        assertEquals(BoseDeviceCatalog.ID_NC700, forced.id)
    }

    @Test
    fun cncCodecInvertsStepsAndSupportsNc700AncToggle() {
        // GET [1.5] response: [steps=11 (0x0B), step=0 (max ANC 10), flags=1 (enabled)]
        val parsedMax = QcUltra2Codec.parseCnc(byteArrayOf(0x0B, 0x00, 0x01))
        assertNotNull(parsedMax)
        assertEquals(11, parsedMax!!.steps)
        assertEquals(0, parsedMax.step)
        assertEquals(10, parsedMax.ancLevel)
        assertTrue(parsedMax.ancEnabled)

        // step=10 -> ANC 0, flags=0 -> ANC disabled (NC700 OFF)
        val parsedOff = QcUltra2Codec.parseCnc(byteArrayOf(0x0B, 0x0A, 0x00))
        assertNotNull(parsedOff)
        assertEquals(0, parsedOff!!.ancLevel)
        assertFalse(parsedOff.ancEnabled)

        // SETGET [1.5]: ANC 6 -> step 4, enabled=1
        val pktSet6 = QcUltra2Codec.buildSetCnc(ancLevel = 6, steps = 11, ancEnabled = true)
        assertEquals(1, pktSet6.fblock)
        assertEquals(5, pktSet6.func)
        assertEquals(BmapOp.SETGET, pktSet6.op)
        assertArrayEquals(byteArrayOf(4, 1), pktSet6.payload)

        // NC700 ANC OFF -> enabled=0
        val pktAncOff = QcUltra2Codec.buildSetCnc(ancLevel = 10, steps = 11, ancEnabled = false)
        assertArrayEquals(byteArrayOf(0, 0), pktAncOff.payload)

        // NC700 mandatory [9.2] init packet
        val nc700Init = QcUltra2Codec.buildNc700InitNotifications()
        assertEquals(9, nc700Init.fblock)
        assertEquals(2, nc700Init.func)
        assertEquals(BmapOp.SETGET, nc700Init.op)
        assertArrayEquals(byteArrayOf(0x01, 0x00, 0x05, 0x02, 0x37), nc700Init.payload)
    }

    @Test
    fun anrCodecEncodesAndDecodesAllFourQc35Modes() {
        assertEquals(AnrMode.OFF, QcUltra2Codec.parseAnr(byteArrayOf(0x00)))
        assertEquals(AnrMode.HIGH, QcUltra2Codec.parseAnr(byteArrayOf(0x01)))
        assertEquals(AnrMode.WIND, QcUltra2Codec.parseAnr(byteArrayOf(0x02)))
        assertEquals(AnrMode.LOW, QcUltra2Codec.parseAnr(byteArrayOf(0x03)))

        for (mode in AnrMode.entries) {
            val pkt = QcUltra2Codec.buildSetAnr(mode)
            assertEquals(1, pkt.fblock)
            assertEquals(6, pkt.func)
            assertEquals(BmapOp.SETGET, pkt.op)
            assertArrayEquals(byteArrayOf(mode.wireByte), pkt.payload)
        }
    }

    @Test
    fun earbudMultiComponentBatteryDecodesLeftRightCaseAndCombined() {
        // [level, 0xFF, 0xFF, compId]: 0x01=Right (85%), 0x02=Left (80%), 0x03=Case (90%)
        val payload = byteArrayOf(
            85, 0xFF.toByte(), 0xFF.toByte(), 0x01,
            80, 0xFF.toByte(), 0xFF.toByte(), 0x02,
            90, 0xFF.toByte(), 0xFF.toByte(), 0x03
        )
        val info = QcUltra2Codec.parseBattery(payload)
        assertNotNull(info)
        assertTrue(info!!.hasEarbudComponents)
        assertEquals(80, info.leftPercent)
        assertEquals(85, info.rightPercent)
        assertEquals(90, info.casePercent)
        assertEquals(80, info.percent) // min of L/R when no Combined record
        assertEquals("L 80% · R 85% · 케이스 90%", info.formatEarbudSummary())

        // With Combined record (0x04 = 83%) and unavailable Left bud (0xFF)
        val payloadWithCombined = byteArrayOf(
            85, 0xFF.toByte(), 0xFF.toByte(), 0x01,
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x02,
            83, 0xFF.toByte(), 0xFF.toByte(), 0x04
        )
        val info2 = QcUltra2Codec.parseBattery(payloadWithCombined)
        assertNotNull(info2)
        assertNull(info2!!.leftPercent)
        assertEquals(85, info2.rightPercent)
        assertEquals(83, info2.percent)
    }

    @Test
    fun universalPresetAdapterTranslatesPresetsAcrossDeviceCapabilities() {
        val busPreset = BuiltInPresets.defaultSituationPresets.first { it.id == BuiltInPresets.ID_BUS }
        val focusPreset = BuiltInPresets.defaultSituationPresets.first { it.id == BuiltInPresets.ID_FOCUS }
        val awarePreset = BuiltInPresets.defaultSituationPresets.first { it.id == BuiltInPresets.ID_AWARE }
        val cinemaPreset = BuiltInPresets.defaultSituationPresets.first { it.id == BuiltInPresets.ID_CINEMA }

        // 1) QC Ultra 2 HP -> [31.10] AudioSettings + 3-band EQ
        val ultraBus = UniversalPresetAdapter.adaptPreset(busPreset, BoseDeviceCatalog.QC_ULTRA2.defaultCapabilities, tenBandEnabled = true)
        assertTrue(ultraBus.ancAction is PresetAncAction.AudioSettings3110)
        assertEquals(4, (ultraBus.ancAction as PresetAncAction.AudioSettings3110).settings.cncLevel)
        assertNotNull(ultraBus.threeBandEq)
        assertNotNull(ultraBus.tenBandPresetId)

        // 2) NC700 -> [1.5] CNC + 3-band EQ, no mode hint ([31.3] unsupported)
        val nc700Focus = UniversalPresetAdapter.adaptPreset(focusPreset, BoseDeviceCatalog.NC700.defaultCapabilities, tenBandEnabled = false)
        assertTrue(nc700Focus.ancAction is PresetAncAction.Cnc15)
        assertEquals(10, (nc700Focus.ancAction as PresetAncAction.Cnc15).ancLevel)
        assertNull((nc700Focus.ancAction as PresetAncAction.Cnc15).modeHint)
        assertNotNull(nc700Focus.threeBandEq)

        // 3) QC35 II -> [1.6] ANR mapping (Bus wind+6 -> WIND, Focus 10 -> HIGH, Aware 0 -> OFF), NO 3-band EQ
        val qc35Caps = BoseDeviceCatalog.QC35.defaultCapabilities
        val qc35Bus = UniversalPresetAdapter.adaptPreset(busPreset, qc35Caps, tenBandEnabled = true)
        assertEquals(AnrMode.WIND, (qc35Bus.ancAction as PresetAncAction.Anr16).anrMode)
        assertNull(qc35Bus.threeBandEq)
        assertNotNull(qc35Bus.tenBandPresetId)

        val qc35Focus = UniversalPresetAdapter.adaptPreset(focusPreset, qc35Caps, tenBandEnabled = true)
        assertEquals(AnrMode.HIGH, (qc35Focus.ancAction as PresetAncAction.Anr16).anrMode)

        val qc35Aware = UniversalPresetAdapter.adaptPreset(awarePreset, qc35Caps, tenBandEnabled = true)
        assertEquals(AnrMode.OFF, (qc35Aware.ancAction as PresetAncAction.Anr16).anrMode)

        // QC35 widget ANC bar mapping: 0-2=OFF, 3-7=LOW, 8-10=HIGH
        assertEquals(AnrMode.OFF, UniversalPresetAdapter.mapWidgetAncToAnrMode(0))
        assertEquals(AnrMode.OFF, UniversalPresetAdapter.mapWidgetAncToAnrMode(2))
        assertEquals(AnrMode.LOW, UniversalPresetAdapter.mapWidgetAncToAnrMode(3))
        assertEquals(AnrMode.LOW, UniversalPresetAdapter.mapWidgetAncToAnrMode(7))
        assertEquals(AnrMode.HIGH, UniversalPresetAdapter.mapWidgetAncToAnrMode(8))
        assertEquals(AnrMode.HIGH, UniversalPresetAdapter.mapWidgetAncToAnrMode(10))

        // 4) Ultra Open Earbuds -> ANC NONE, Cinema uses [31.3] IMMERSION + 3-band EQ
        val openCinema = UniversalPresetAdapter.adaptPreset(cinemaPreset, BoseDeviceCatalog.ULTRA_OPEN.defaultCapabilities, tenBandEnabled = false)
        assertTrue(openCinema.ancAction is PresetAncAction.ModeOnly313)
        assertEquals(HeadphoneMode.IMMERSION, (openCinema.ancAction as PresetAncAction.ModeOnly313).mode)
        assertNotNull(openCinema.threeBandEq)
    }

    @Test
    fun genericBmapLiveProbeDetectsCapabilitiesSilentlyIgnoringError3And4() = runTest {
        val sent = mutableListOf<BmapPacket>()
        // Simulate a QC35-like device discovered as generic_bmap:
        // [0.1] OK, [31.10] Error 3 (FblockNotSupp), [1.5] Error 4 (FuncNotSupp), [1.6] ANR HIGH, [1.7] Error 4, [2.2] 78%
        val fake = FakeTransport { req ->
            sent.add(req)
            when (req.fblock to req.func) {
                0 to 1 -> BmapPacket(0, 1, BmapOp.STATUS, "2.5.1".toByteArray())
                1 to 2 -> BmapPacket(1, 2, BmapOp.STATUS, byteArrayOf(0) + "Bose Legacy".toByteArray())
                0 to 5 -> BmapPacket(0, 5, BmapOp.STATUS, "4.8.1".toByteArray())
                2 to 2 -> BmapPacket(2, 2, BmapOp.STATUS, byteArrayOf(78))
                31 to 10 -> BmapPacket(31, 10, BmapOp.ERROR, byteArrayOf(BmapError.FBLOCK_NOT_SUPP.code.toByte()))
                1 to 5 -> BmapPacket(1, 5, BmapOp.ERROR, byteArrayOf(BmapError.FUNC_NOT_SUPP.code.toByte()))
                1 to 6 -> BmapPacket(1, 6, BmapOp.STATUS, byteArrayOf(AnrMode.HIGH.wireByte))
                1 to 7 -> BmapPacket(1, 7, BmapOp.ERROR, byteArrayOf(BmapError.FUNC_NOT_SUPP.code.toByte()))
                31 to 3 -> BmapPacket(31, 3, BmapOp.ERROR, byteArrayOf(BmapError.FBLOCK_NOT_SUPP.code.toByte()))
                else -> BmapPacket(req.fblock, req.func, BmapOp.ERROR, byteArrayOf(4))
            }
        }

        val outcome = BmapClient(fake).probeCapabilities(BoseDeviceCatalog.GENERIC_BMAP)
        assertEquals(AncControlType.ANR_1_6, outcome.capabilities.ancControlType)
        assertFalse(outcome.capabilities.supportsThreeBandEq)
        assertFalse(outcome.capabilities.supportsSpatial)
        assertTrue(outcome.capabilities.supportsWindBlock)
        assertEquals(AnrMode.HIGH, outcome.anrMode)
        assertEquals(78, outcome.battery?.percent)
        assertEquals("2.5.1", outcome.probeSummary.bmapVersion)
        assertTrue(sent.any { it.fblock == 0 && it.func == 1 })
    }

    @Test
    fun diagnosticReportIncludesDeviceProfileAndCapabilitiesSection() {
        val report = DiagnosticReport(
            generatedAtIso = "2026-12-21T12:00:00Z",
            appVersionName = "0.4.0",
            appVersionCode = 7,
            deviceModel = "Samsung SM-F966N",
            androidVersion = "15",
            apiLevel = 35,
            grantedPermissions = mapOf("BLUETOOTH_CONNECT" to true),
            totalBondedCount = 3,
            boseCandidates = emptyList(),
            selectedDeviceName = "Bose NC 700",
            selectedDeviceMac = "2C:41:A1:AA:BB:CC",
            linkPolicy = LinkPolicy.AUTO,
            activeTransport = TransportKind.RFCOMM,
            connectionTraces = emptyList(),
            probeResults = emptyList(),
            deviceProfileDiag = DeviceProfileDiagnostic(
                profileId = BoseDeviceCatalog.ID_NC700,
                profileName = BoseDeviceCatalog.NC700.displayName,
                category = DeviceCategory.HEADPHONES.name,
                overrideMode = "AUTO",
                transportDetail = "RFCOMM (Classic BT) / createInsecureRfcommSocket(8) [reflection]",
                initSequence = InitSequence.NC700_NOTIFY_9_2.label,
                capabilityMatrix = BoseDeviceCatalog.NC700.defaultCapabilities.compactMatrix(),
                probeSummary = "v0.1=n/a, 31.10=null, 1.5=true, 1.6=null, 1.7=true"
            )
        )
        val formatted = DiagnosticFormatter.formatMasked(report)
        assertTrue(formatted.contains("--- Device Profile & Capabilities ---"))
        assertTrue(formatted.contains("nc700"))
        assertTrue(formatted.contains("createInsecureRfcommSocket(8)"))
        assertTrue(formatted.contains("2C:41:A1:**:**:**"))
        assertFalse(formatted.contains("AA:BB:CC"))
    }

    private class FakeTransport(
        private val responder: (BmapPacket) -> BmapPacket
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
        ): List<BmapPacket> = emptyList()

        override suspend fun close() = Unit
    }
}
