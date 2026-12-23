package com.bosecontrol.bmap.preset

import com.bosecontrol.bmap.diag.DiagnosticFormatter
import com.bosecontrol.bmap.diag.DiagnosticReport
import com.bosecontrol.bmap.diag.TenBandEqDiagnostic
import com.bosecontrol.bmap.protocol.EqCurveMath
import com.bosecontrol.bmap.transport.LinkPolicy
import com.bosecontrol.bmap.transport.TransportKind
import org.junit.Assert.*
import org.junit.Test

class TenBandEqTest {

    @Test
    fun clampingAndHalfDbSnappingWorkAccurately() {
        assertEquals(0.0f, TenBandEqSpec.roundToHalfDb(-0.1f), 0.0001f)
        assertEquals(0.5f, TenBandEqSpec.roundToHalfDb(0.4f), 0.0001f)
        assertEquals(-2.5f, TenBandEqSpec.roundToHalfDb(-2.6f), 0.0001f)
        assertEquals(12.0f, TenBandEqSpec.roundToHalfDb(20.0f), 0.0001f)
        assertEquals(-12.0f, TenBandEqSpec.roundToHalfDb(-19.5f), 0.0001f)

        assertEquals(6.0f, TenBandEqSpec.clampManualPreamp(9.0f), 0.0001f)
        assertEquals(-12.0f, TenBandEqSpec.clampManualPreamp(-15.0f), 0.0001f)
    }

    @Test
    fun autoPreampPreventsClippingOnlyWhenPositiveBoostExists() {
        // All negative -> 0.0 dB preamp
        val allNeg = TenBandEqSettings.of(-5.5f, -4.0f, -2.0f, -1.0f, 0f, -0.5f, -1.0f, -2.0f, -1.5f, -3.0f)
        assertEquals(0.0f, allNeg.computeAutoPreampDb(), 0.0001f)

        // Max boost +3.5 dB -> -3.5 dB preamp
        val punch = BuiltInTenBandPresets.defaults.first { it.id == BuiltInTenBandPresets.ID_PUNCH }.settings
        assertEquals(-3.5f, punch.computeAutoPreampDb(), 0.0001f)
        assertEquals(-3.5f, punch.effectivePreampDb(autoPreampEnabled = true, manualPreampDb = 2.0f), 0.0001f)
        assertEquals(-2.0f, punch.effectivePreampDb(autoPreampEnabled = false, manualPreampDb = -2.0f), 0.0001f)

        // Flat -> 0.0 dB
        assertEquals(0.0f, TenBandEqSettings.FLAT.computeAutoPreampDb(), 0.0001f)
    }

    @Test
    fun builtInNineTenBandPresetsMatchExactSpecification() {
        val list = BuiltInTenBandPresets.defaults
        assertEquals(9, list.size)
        assertEquals(listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), list[0].settings.gainsDb)
        assertEquals(listOf(-4.0f, -3.5f, -2.0f, -0.5f, 0.0f, 1.5f, 3.0f, 2.5f, -1.0f, -2.5f), list[1].settings.gainsDb)
        assertEquals(listOf(-7.0f, -5.5f, -3.5f, -1.0f, 0.5f, 1.0f, 1.5f, 1.0f, 0.5f, 0.5f), list[2].settings.gainsDb)
        assertEquals(BuiltInTenBandPresets.ID_SUBWAY, list[3].id)
        assertEquals(listOf(-3.0f, -2.5f, -1.5f, 0.0f, 0.5f, 1.5f, 1.0f, -1.5f, -2.0f, -1.0f), list[3].settings.gainsDb)
        assertEquals(listOf(-3.0f, -2.0f, -1.0f, 0.0f, 1.0f, 2.5f, 3.5f, 2.0f, -0.5f, -1.0f), list[4].settings.gainsDb)
        assertEquals(listOf(2.5f, 2.0f, 0.5f, -0.5f, 0.5f, 2.0f, 2.5f, 1.5f, 0.5f, 0.0f), list[5].settings.gainsDb)
        assertEquals(listOf(3.5f, 3.0f, 1.5f, -0.5f, -1.0f, 0.5f, 1.5f, 2.0f, 1.5f, 1.0f), list[6].settings.gainsDb)
        assertEquals(listOf(-1.5f, -1.0f, -0.5f, 0.0f, 0.5f, 1.0f, 1.5f, 2.0f, 1.5f, 2.0f), list[7].settings.gainsDb)
        assertEquals(listOf(3.0f, 2.0f, 0.5f, -0.5f, 0.0f, 0.5f, 1.0f, 1.5f, 2.0f, 1.5f), list[8].settings.gainsDb)
    }

    @Test
    fun customTenBandPresetCrudAndJsonRoundTrip() {
        val base = BuiltInTenBandPresets.defaults
        val custom = TenBandEqPreset(
            id = "eq10_custom_jazz",
            name = "재즈 클럽",
            subtitle = "따뜻한 우드베이스",
            settings = TenBandEqSettings.of(1.5f, 2.0f, 1.0f, 0.0f, 0.5f, 1.0f, 0.5f, -0.5f, 0.5f, 1.0f),
            isBuiltIn = false
        )

        val added = TenBandPresetCodec.upsertPreset(base, custom)
        assertEquals(10, added.size)

        val overwritten = TenBandPresetCodec.overwriteWithCurrent(
            current = added,
            presetId = "eq10_custom_jazz",
            settings = TenBandEqSettings.of(2.5f, 2.0f, 0.5f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        )
        assertEquals(2.5f, overwritten.first { it.id == "eq10_custom_jazz" }.settings.gainsDb[0], 0.0001f)

        val decoded = TenBandPresetCodec.decodePresets(TenBandPresetCodec.encodePresets(overwritten))
        assertEquals(overwritten, decoded)

        val deleted = TenBandPresetCodec.deletePreset(decoded, "eq10_custom_jazz")
        assertEquals(9, deleted.size)
    }

    @Test
    fun situationPresetDecodesLegacyJsonWithoutTenBandPresetIdAndPreservesDefaultMappings() {
        // Legacy v0.1/v0.2 JSON lacking tenBandPresetId key must deserialize cleanly with null link
        val legacyJson = """
            [
              {
                "id": "preset_bus",
                "name": "버스·저주파 완화",
                "shortName": "버스",
                "iconKey": "bus",
                "description": "이압 방지",
                "ancLevel": 6,
                "modeHint": "CUSTOM",
                "windBlock": true,
                "activeSense": false,
                "spatial": "OFF",
                "eqBass": -2,
                "eqMid": 0,
                "eqTreble": 1,
                "isBuiltIn": true
              }
            ]
        """.trimIndent()

        val legacyDecoded = PresetStoreCodec.decodeSituationPresets(legacyJson)
        assertEquals(1, legacyDecoded.size)
        assertNull(legacyDecoded[0].tenBandPresetId)

        // Built-in defaults have all 7 recommended 10-band links and survive JSON round-trip
        val defaults = BuiltInPresets.defaultSituationPresets
        assertEquals(BuiltInTenBandPresets.ID_BUS_RUMBLE, defaults[0].tenBandPresetId)
        assertEquals(BuiltInTenBandPresets.ID_SUBWAY, defaults[1].tenBandPresetId)
        assertEquals(BuiltInTenBandPresets.ID_HARMAN, defaults[2].tenBandPresetId)
        assertEquals(BuiltInTenBandPresets.ID_CINEMA, defaults[3].tenBandPresetId)
        assertEquals(BuiltInTenBandPresets.ID_VOCAL, defaults[4].tenBandPresetId)
        assertEquals(BuiltInTenBandPresets.ID_FLAT, defaults[5].tenBandPresetId)
        assertEquals(BuiltInTenBandPresets.ID_PUNCH, defaults[6].tenBandPresetId)

        val roundTrip = PresetStoreCodec.decodeSituationPresets(PresetStoreCodec.encodeSituationPresets(defaults))
        assertEquals(defaults, roundTrip)
    }

    @Test
    fun tenPointCubicCurveInterpolationAndVerticalTouchMappingWork() {
        val harman = BuiltInTenBandPresets.defaults[1].settings.gainsDb
        val segments = EqCurveMath.buildTenBandCubicSegments(harman)
        assertEquals(9, segments.size)

        for (i in 0 until segments.lastIndex) {
            assertEquals(segments[i].p1, segments[i + 1].p0)
            assertTrue(segments[i].c1.y in 0.02f..0.98f)
            assertTrue(segments[i].c2.y in 0.02f..0.98f)
        }

        assertEquals(12.0f, EqCurveMath.verticalFractionToHalfDb(0.0f), 0.0001f)
        assertEquals(0.0f, EqCurveMath.verticalFractionToHalfDb(0.5f), 0.0001f)
        assertEquals(-12.0f, EqCurveMath.verticalFractionToHalfDb(1.0f), 0.0001f)
    }

    @Test
    fun diagnosticReportIncludesTenBandEngineSection() {
        val report = DiagnosticReport(
            generatedAtIso = "2026-12-21T08:00:00Z",
            appVersionName = "0.3.0",
            appVersionCode = 5,
            deviceModel = "Samsung SM-F966N",
            androidVersion = "15",
            apiLevel = 35,
            grantedPermissions = emptyMap(),
            totalBondedCount = 1,
            boseCandidates = emptyList(),
            selectedDeviceName = null,
            selectedDeviceMac = null,
            linkPolicy = LinkPolicy.AUTO,
            activeTransport = TransportKind.NONE,
            connectionTraces = emptyList(),
            probeResults = emptyList(),
            tenBandEqDiag = TenBandEqDiagnostic(
                apiSupported = true,
                enabled = true,
                activePresetName = "하만 타겟 보정",
                autoPreampEnabled = true,
                effectivePreampDb = -3.0f,
                limiterEnabled = true,
                engineStatus = "Active(session=0)"
            )
        )

        val text = DiagnosticFormatter.formatMasked(report)
        assertTrue(text.contains("--- Android 10-Band EQ Engine ---"))
        assertTrue(text.contains("Active(session=0)"))
        assertTrue(text.contains("-3.0 dB"))
    }
}
