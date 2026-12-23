package com.bosecontrol.bmap.preset

import com.bosecontrol.bmap.diag.*
import com.bosecontrol.bmap.protocol.AudioSettings
import com.bosecontrol.bmap.protocol.EqSettings
import com.bosecontrol.bmap.protocol.HeadphoneMode
import com.bosecontrol.bmap.protocol.SpatialMode
import com.bosecontrol.bmap.transport.LinkPolicy
import com.bosecontrol.bmap.transport.ProbeResult
import com.bosecontrol.bmap.transport.TransportKind
import org.junit.Assert.*
import org.junit.Test

class PresetsAndDiagnosticsTest {

    @Test
    fun builtInSituationPresetsMatchExactSpecification() {
        val list = BuiltInPresets.defaultSituationPresets
        assertEquals(7, list.size)

        // 1. 버스·차량: ANC 4, Wind ON, ActiveSense OFF, Off, EQ -4/+1/+1
        val bus = list[0]
        assertEquals(BuiltInPresets.ID_BUS, bus.id)
        assertEquals(4, bus.ancLevel)
        assertTrue(bus.windBlock)
        assertFalse(bus.activeSense)
        assertEquals(SpatialMode.OFF, bus.spatial)
        assertEquals(EqSettings(-4, 1, 1), bus.eq)
        assertEquals(BuiltInTenBandPresets.ID_BUS_RUMBLE, bus.tenBandPresetId)

        // 2. 지하철: ANC 9, Wind ON, ActiveSense OFF, Off, EQ -1/+1/-1
        val subway = list[1]
        assertEquals(BuiltInPresets.ID_SUBWAY, subway.id)
        assertEquals("지하철", subway.name)
        assertEquals("지하철", subway.shortName)
        assertEquals("subway", subway.iconKey)
        assertEquals(9, subway.ancLevel)
        assertTrue(subway.windBlock)
        assertFalse(subway.activeSense)
        assertEquals(SpatialMode.OFF, subway.spatial)
        assertEquals(EqSettings(-1, 1, -1), subway.eq)
        assertEquals(BuiltInTenBandPresets.ID_SUBWAY, subway.tenBandPresetId)

        // 3. 집중: ANC 10, Wind OFF, ActiveSense OFF, Off, EQ 0/0/0
        val focus = list[2]
        assertEquals(10, focus.ancLevel)
        assertFalse(focus.windBlock)
        assertFalse(focus.activeSense)
        assertEquals(SpatialMode.OFF, focus.spatial)
        assertEquals(EqSettings(0, 0, 0), focus.eq)

        // 4. 영화: ANC 9, Wind OFF, ActiveSense OFF, Still, EQ +1/0/+1
        val cinema = list[3]
        assertEquals(9, cinema.ancLevel)
        assertFalse(cinema.windBlock)
        assertEquals(SpatialMode.STILL, cinema.spatial)
        assertEquals(EqSettings(1, 0, 1), cinema.eq)

        // 5. 카페: ANC 4, Wind OFF, ActiveSense OFF, Off, EQ 0/+1/0
        val cafe = list[4]
        assertEquals(4, cafe.ancLevel)
        assertFalse(cafe.windBlock)
        assertEquals(SpatialMode.OFF, cafe.spatial)
        assertEquals(EqSettings(0, 1, 0), cafe.eq)

        // 6. 주변 소리: ANC 0, Wind OFF, ActiveSense ON, Off, EQ 0/0/0
        val aware = list[5]
        assertEquals(0, aware.ancLevel)
        assertEquals(HeadphoneMode.AWARE, aware.modeHint)
        assertTrue(aware.activeSense)
        assertEquals(SpatialMode.OFF, aware.spatial)
        assertEquals(EqSettings(0, 0, 0), aware.eq)

        // 7. 산책·도보: ANC 9, Wind ON, ActiveSense OFF, Motion, EQ +1/0/0
        val walk = list[6]
        assertEquals(BuiltInPresets.ID_WALK_SUBWAY, walk.id)
        assertEquals("산책·도보", walk.name)
        assertEquals("도보", walk.shortName)
        assertEquals(9, walk.ancLevel)
        assertTrue(walk.windBlock)
        assertEquals(SpatialMode.MOTION, walk.spatial)
        assertEquals(EqSettings(1, 0, 0), walk.eq)
    }

    @Test
    fun builtInEqPresetsMatchExactSpecification() {
        val list = BuiltInPresets.defaultEqPresets
        assertEquals(7, list.size)
        assertEquals(EqSettings(0, 0, 0), list[0].eq)
        assertEquals(EqSettings(-2, 0, 2), list[1].eq)
        assertEquals(EqSettings(-1, 1, -1), list[2].eq)
        assertEquals(EqSettings(-2, 3, 1), list[3].eq)
        assertEquals(EqSettings(3, -1, 2), list[4].eq)
        assertEquals(EqSettings(3, 2, 1), list[5].eq)
        assertNotNull(list[5].tip) // Cinema Immersion Treble -1 tip
        assertEquals(EqSettings(-3, 0, 1), list[6].eq)
    }

    @Test
    fun presetCrudAndJsonRoundTrip() {
        val initial = BuiltInPresets.defaultSituationPresets
        val custom = SituationPreset(
            id = "custom_flight",
            name = "비행기 기내",
            shortName = "기내",
            iconKey = "custom",
            description = "기내 엔진 저음 차단",
            ancLevel = 10,
            modeHint = HeadphoneMode.QUIET,
            windBlock = true,
            activeSense = false,
            spatial = SpatialMode.STILL,
            eq = EqSettings(-2, 1, 1),
            isBuiltIn = false
        )

        val added = PresetStoreCodec.upsertSituationPreset(initial, custom)
        assertEquals(8, added.size)

        val overwritten = PresetStoreCodec.overwriteSituationPresetWithCurrent(
            current = added,
            presetId = BuiltInPresets.ID_BUS,
            audioSettings = AudioSettings(cncLevel = 7, autoCnc = false, spatial = SpatialMode.OFF, windBlock = true),
            eq = EqSettings(-3, 0, 1),
            modeHint = HeadphoneMode.CUSTOM
        )
        assertEquals(7, overwritten.first { it.id == BuiltInPresets.ID_BUS }.ancLevel)
        assertEquals(EqSettings(-3, 0, 1), overwritten.first { it.id == BuiltInPresets.ID_BUS }.eq)

        val encoded = PresetStoreCodec.encodeSituationPresets(overwritten)
        val decoded = PresetStoreCodec.decodeSituationPresets(encoded)
        assertEquals(overwritten, decoded)

        val deleted = PresetStoreCodec.deleteSituationPreset(decoded, "custom_flight")
        assertEquals(7, deleted.size)

        // EQ CRUD round-trip
        val eqAdded = PresetStoreCodec.upsertEqPreset(
            BuiltInPresets.defaultEqPresets,
            EqPreset("eq_custom_1", "재즈 나이트", "따뜻한 중저역", EqSettings(1, 2, -1), isBuiltIn = false)
        )
        val eqDecoded = PresetStoreCodec.decodeEqPresets(PresetStoreCodec.encodeEqPresets(eqAdded))
        assertEquals(eqAdded, eqDecoded)
        assertEquals(7, PresetStoreCodec.deleteEqPreset(eqDecoded, "eq_custom_1").size)
    }

    @Test
    fun diagnosticLoggerMasksMacAddressesAndSerialNumbersCompletely() {
        assertEquals("2C:41:A1:**:**:**", PrivacyMasker.maskMac("2c:41:a1:de:ad:be"))
        assertEquals("AA-BB-CC-**-**-**", PrivacyMasker.maskText("Target AA-BB-CC-11-22-33").removePrefix("Target "))

        val report = DiagnosticReport(
            generatedAtIso = "2026-12-21T05:00:00Z",
            appVersionName = "0.1.0",
            appVersionCode = 1,
            deviceModel = "Samsung SM-F966N",
            androidVersion = "15",
            apiLevel = 35,
            grantedPermissions = mapOf("BLUETOOTH_CONNECT" to true),
            totalBondedCount = 4,
            boseCandidates = listOf(BondedDeviceSummary("Bose QC Ultra 2", "2C:41:A1:99:88:77", true)),
            selectedDeviceName = "Bose QC Ultra 2",
            selectedDeviceMac = "2C:41:A1:99:88:77",
            linkPolicy = LinkPolicy.AUTO,
            activeTransport = TransportKind.BLE_GATT,
            connectionTraces = emptyList(),
            probeResults = listOf(
                ProbeResult(
                    label = "[4.4] PairedDevices",
                    fblock = 4,
                    func = 4,
                    requestHex = "04 04 01 00",
                    responseHex = "04 04 03 06 2C 41 A1 99 88 77",
                    parsedSummary = "count=1 [2C:41:A1:99:88:77]"
                ),
                ProbeResult(
                    label = "[5.1] ActiveSource",
                    fblock = 5,
                    func = 1,
                    requestHex = "05 01 01 00",
                    responseHex = "05 01 03 09 00 00 01 2C 41 A1 99 88 77",
                    parsedSummary = "type=Bluetooth, mac=2C:41:A1:99:88:77"
                )
            ),
            notes = listOf("Serial: 084712Z41234567AE connected to 11:22:33:44:55:66")
        )

        val formatted = DiagnosticFormatter.formatMasked(report)

        assertFalse("Raw MAC leaked!", formatted.contains("99:88:77"))
        assertFalse("Raw MAC hex leaked!", formatted.contains("99 88 77"))
        assertFalse("Secondary MAC leaked!", formatted.contains("44:55:66"))
        assertFalse("Serial leaked!", formatted.contains("1234567AE"))
        assertTrue(formatted.contains("2C:41:A1:**:**:**"))
        assertTrue(formatted.contains("11:22:33:**:**:**"))
        assertTrue(formatted.contains("2C 41 A1 ** ** **"))
    }
}
