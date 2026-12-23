package com.bosecontrol.bmap.protocol

import com.bosecontrol.bmap.preset.SituationPreset

enum class DeviceCategory(val labelKo: String) {
    HEADPHONES("헤드폰"),
    EARBUDS("이어버드"),
    OPEN_EAR("오픈 이어버드")
}

enum class AncControlType(val labelKo: String) {
    AUDIO_SETTINGS_31_10("단계 조절"),
    CNC_1_5("단계 조절"),
    ANR_1_6("모드 선택"),
    NONE("미지원")
}

enum class BatteryLayout(val labelKo: String) {
    SINGLE("단일 배터리"),
    MULTI_COMPONENT("다중 배터리 (L/R/케이스)"),
    AUTO("자동 감지")
}

enum class InitSequence(val label: String) {
    NONE("None"),
    GET_0_1_OPTIONAL("Optional GET [0.1]"),
    GET_0_1_REQUIRED("Mandatory GET [0.1]"),
    NC700_NOTIFY_9_2("NC700 SETGET [9.2] 01 00 05 02 37")
}

data class DeviceCapabilities(
    val ancControlType: AncControlType = AncControlType.AUDIO_SETTINGS_31_10,
    val supportsCurrentMode: Boolean = true,
    val supportsSpatial: Boolean = true,
    val supportsWindBlock: Boolean = true,
    val windBlockMayReject: Boolean = false,
    val supportsActiveSense: Boolean = true,
    val supportsAncToggle: Boolean = false,
    val supportsThreeBandEq: Boolean = true,
    val supportsMultipoint: Boolean = true,
    val supportsSidetone: Boolean = true,
    val batteryLayout: BatteryLayout = BatteryLayout.SINGLE
) {
    val supportsContinuousAnc: Boolean
        get() = ancControlType == AncControlType.AUDIO_SETTINGS_31_10 || ancControlType == AncControlType.CNC_1_5

    val supportsDiscreteAnr: Boolean
        get() = ancControlType == AncControlType.ANR_1_6

    val supportsAnyAnc: Boolean
        get() = ancControlType != AncControlType.NONE

    fun compactMatrix(): String = buildString {
        append("ANC=${ancControlType.name}")
        append(", Mode31.3=$supportsCurrentMode")
        append(", Spatial=$supportsSpatial")
        append(", Wind=$supportsWindBlock")
        if (windBlockMayReject) append("(soft)")
        append(", ActiveSense=$supportsActiveSense")
        append(", AncToggle=$supportsAncToggle")
        append(", EQ3=$supportsThreeBandEq")
        append(", Bat=${batteryLayout.name}")
    }
}

data class BoseDeviceProfile(
    val id: String,
    val displayName: String,
    val shortBadge: String,
    val category: DeviceCategory,
    val productIds: Set<Int>,
    val preferredRfcommChannels: List<Int>,
    val supportsBleGatt: Boolean = true,
    val initSequence: InitSequence = InitSequence.NONE,
    val defaultCapabilities: DeviceCapabilities
)

object BoseDeviceCatalog {
    const val ID_QC_ULTRA2 = "qc_ultra2"
    const val ID_QC_ULTRA2_EARBUDS = "qc_ultra2_earbuds"
    const val ID_ULTRA_OPEN = "ultra_open"
    const val ID_QC_PRINCE = "qc_prince"
    const val ID_QC45 = "qc45"
    const val ID_QC_EARBUDS = "qc_earbuds"
    const val ID_NC700 = "nc700"
    const val ID_QC35 = "qc35"
    const val ID_GENERIC_BMAP = "generic_bmap"

    val QC_ULTRA2 = BoseDeviceProfile(
        id = ID_QC_ULTRA2,
        displayName = "QC Ultra / Ultra 2 HP",
        shortBadge = "QC Ultra 2 HP",
        category = DeviceCategory.HEADPHONES,
        productIds = setOf(
            BmapFblocks.QC_ULTRA_2_HP_PID,
            BmapFblocks.QC_HP_GEN2_PID,
            BmapFblocks.QC_ULTRA_1_HP_PID
        ),
        preferredRfcommChannels = listOf(BmapFblocks.BOSE_RFCOMM_CHANNEL, BmapFblocks.BOSE_RFCOMM_CHANNEL_LEGACY),
        supportsBleGatt = true,
        initSequence = InitSequence.NONE,
        defaultCapabilities = DeviceCapabilities(
            ancControlType = AncControlType.AUDIO_SETTINGS_31_10,
            supportsCurrentMode = true,
            supportsSpatial = true,
            supportsWindBlock = true,
            windBlockMayReject = false,
            supportsActiveSense = true,
            supportsAncToggle = false,
            supportsThreeBandEq = true,
            supportsMultipoint = true,
            supportsSidetone = true,
            batteryLayout = BatteryLayout.SINGLE
        )
    )

    val QC_ULTRA2_EARBUDS = BoseDeviceProfile(
        id = ID_QC_ULTRA2_EARBUDS,
        displayName = "QC Ultra Earbuds (1/2) · Earbuds II",
        shortBadge = "QC Ultra Earbuds",
        category = DeviceCategory.EARBUDS,
        productIds = setOf(
            BmapFblocks.QC_ULTRA_2_EARBUDS_PID,
            BmapFblocks.QC_ULTRA_1_EARBUDS_PID,
            BmapFblocks.QC_EARBUDS_2_PID
        ),
        preferredRfcommChannels = listOf(BmapFblocks.BOSE_RFCOMM_CHANNEL, BmapFblocks.BOSE_RFCOMM_CHANNEL_LEGACY),
        supportsBleGatt = true,
        initSequence = InitSequence.NONE,
        defaultCapabilities = DeviceCapabilities(
            ancControlType = AncControlType.AUDIO_SETTINGS_31_10,
            supportsCurrentMode = true,
            supportsSpatial = true,
            supportsWindBlock = true,
            windBlockMayReject = true,
            supportsActiveSense = true,
            supportsAncToggle = false,
            supportsThreeBandEq = true,
            supportsMultipoint = true,
            supportsSidetone = true,
            batteryLayout = BatteryLayout.MULTI_COMPONENT
        )
    )

    val ULTRA_OPEN = BoseDeviceProfile(
        id = ID_ULTRA_OPEN,
        displayName = "Ultra Open Earbuds",
        shortBadge = "Ultra Open",
        category = DeviceCategory.OPEN_EAR,
        productIds = setOf(BmapFblocks.ULTRA_OPEN_EARBUDS_PID),
        preferredRfcommChannels = listOf(BmapFblocks.BOSE_RFCOMM_CHANNEL, BmapFblocks.BOSE_RFCOMM_CHANNEL_LEGACY),
        supportsBleGatt = true,
        initSequence = InitSequence.NONE,
        defaultCapabilities = DeviceCapabilities(
            ancControlType = AncControlType.NONE,
            supportsCurrentMode = true,
            supportsSpatial = true,
            supportsWindBlock = false,
            windBlockMayReject = false,
            supportsActiveSense = false,
            supportsAncToggle = false,
            supportsThreeBandEq = true,
            supportsMultipoint = true,
            supportsSidetone = true,
            batteryLayout = BatteryLayout.MULTI_COMPONENT
        )
    )

    val QC_PRINCE = BoseDeviceProfile(
        id = ID_QC_PRINCE,
        displayName = "QuietComfort Headphones (2023/SC)",
        shortBadge = "QC Headphones",
        category = DeviceCategory.HEADPHONES,
        productIds = setOf(BmapFblocks.QC_PRINCE_2023_PID),
        preferredRfcommChannels = listOf(BmapFblocks.BOSE_RFCOMM_CHANNEL_LEGACY, BmapFblocks.BOSE_RFCOMM_CHANNEL),
        supportsBleGatt = true,
        initSequence = InitSequence.NONE,
        defaultCapabilities = DeviceCapabilities(
            ancControlType = AncControlType.CNC_1_5,
            supportsCurrentMode = true,
            supportsSpatial = false,
            supportsWindBlock = true,
            windBlockMayReject = true,
            supportsActiveSense = false,
            supportsAncToggle = false,
            supportsThreeBandEq = true,
            supportsMultipoint = true,
            supportsSidetone = true,
            batteryLayout = BatteryLayout.SINGLE
        )
    )

    val QC45 = BoseDeviceProfile(
        id = ID_QC45,
        displayName = "QuietComfort 45",
        shortBadge = "QC 45",
        category = DeviceCategory.HEADPHONES,
        productIds = setOf(BmapFblocks.QC45_PID),
        preferredRfcommChannels = listOf(BmapFblocks.BOSE_RFCOMM_CHANNEL_LEGACY, BmapFblocks.BOSE_RFCOMM_CHANNEL),
        supportsBleGatt = true,
        initSequence = InitSequence.GET_0_1_OPTIONAL,
        defaultCapabilities = DeviceCapabilities(
            ancControlType = AncControlType.CNC_1_5,
            supportsCurrentMode = true,
            supportsSpatial = false,
            supportsWindBlock = false,
            windBlockMayReject = false,
            supportsActiveSense = false,
            supportsAncToggle = false,
            supportsThreeBandEq = true,
            supportsMultipoint = true,
            supportsSidetone = true,
            batteryLayout = BatteryLayout.SINGLE
        )
    )

    val QC_EARBUDS = BoseDeviceProfile(
        id = ID_QC_EARBUDS,
        displayName = "QuietComfort Earbuds (Gen 1)",
        shortBadge = "QC Earbuds",
        category = DeviceCategory.EARBUDS,
        productIds = setOf(BmapFblocks.QC_EARBUDS_1_PID),
        preferredRfcommChannels = listOf(BmapFblocks.BOSE_RFCOMM_CHANNEL_LEGACY, BmapFblocks.BOSE_RFCOMM_CHANNEL),
        supportsBleGatt = true,
        initSequence = InitSequence.NONE,
        defaultCapabilities = DeviceCapabilities(
            ancControlType = AncControlType.CNC_1_5,
            supportsCurrentMode = true,
            supportsSpatial = false,
            supportsWindBlock = false,
            windBlockMayReject = false,
            supportsActiveSense = false,
            supportsAncToggle = false,
            supportsThreeBandEq = true,
            supportsMultipoint = false,
            supportsSidetone = true,
            batteryLayout = BatteryLayout.MULTI_COMPONENT
        )
    )

    val NC700 = BoseDeviceProfile(
        id = ID_NC700,
        displayName = "Noise Cancelling Headphones 700",
        shortBadge = "NC 700",
        category = DeviceCategory.HEADPHONES,
        productIds = setOf(BmapFblocks.NC700_PID),
        preferredRfcommChannels = listOf(BmapFblocks.BOSE_RFCOMM_CHANNEL_LEGACY, BmapFblocks.BOSE_RFCOMM_CHANNEL),
        supportsBleGatt = true,
        initSequence = InitSequence.NC700_NOTIFY_9_2,
        defaultCapabilities = DeviceCapabilities(
            ancControlType = AncControlType.CNC_1_5,
            supportsCurrentMode = false,
            supportsSpatial = false,
            supportsWindBlock = false,
            windBlockMayReject = false,
            supportsActiveSense = false,
            supportsAncToggle = true,
            supportsThreeBandEq = true,
            supportsMultipoint = true,
            supportsSidetone = true,
            batteryLayout = BatteryLayout.SINGLE
        )
    )

    val QC35 = BoseDeviceProfile(
        id = ID_QC35,
        displayName = "QuietComfort 35 / 35 II",
        shortBadge = "QC 35",
        category = DeviceCategory.HEADPHONES,
        productIds = setOf(BmapFblocks.QC35_PID, BmapFblocks.QC35_II_PID),
        preferredRfcommChannels = listOf(BmapFblocks.BOSE_RFCOMM_CHANNEL_LEGACY, BmapFblocks.BOSE_RFCOMM_CHANNEL),
        supportsBleGatt = true,
        initSequence = InitSequence.GET_0_1_REQUIRED,
        defaultCapabilities = DeviceCapabilities(
            ancControlType = AncControlType.ANR_1_6,
            supportsCurrentMode = false,
            supportsSpatial = false,
            supportsWindBlock = true, // via ANR WIND mode
            windBlockMayReject = false,
            supportsActiveSense = false,
            supportsAncToggle = false,
            supportsThreeBandEq = false, // 10-band Android precision EQ only
            supportsMultipoint = true,
            supportsSidetone = true,
            batteryLayout = BatteryLayout.SINGLE
        )
    )

    val GENERIC_BMAP = BoseDeviceProfile(
        id = ID_GENERIC_BMAP,
        displayName = "기타 Bose 기기",
        shortBadge = "Bose 기기",
        category = DeviceCategory.HEADPHONES,
        productIds = emptySet(),
        preferredRfcommChannels = listOf(BmapFblocks.BOSE_RFCOMM_CHANNEL, BmapFblocks.BOSE_RFCOMM_CHANNEL_LEGACY),
        supportsBleGatt = true,
        initSequence = InitSequence.GET_0_1_OPTIONAL,
        defaultCapabilities = DeviceCapabilities(
            ancControlType = AncControlType.AUDIO_SETTINGS_31_10,
            supportsCurrentMode = true,
            supportsSpatial = true,
            supportsWindBlock = true,
            windBlockMayReject = true,
            supportsActiveSense = true,
            supportsAncToggle = false,
            supportsThreeBandEq = true,
            supportsMultipoint = true,
            supportsSidetone = true,
            batteryLayout = BatteryLayout.AUTO
        )
    )

    val allProfiles: List<BoseDeviceProfile> = listOf(
        QC_ULTRA2,
        QC_ULTRA2_EARBUDS,
        ULTRA_OPEN,
        QC_PRINCE,
        QC45,
        QC_EARBUDS,
        NC700,
        QC35,
        GENERIC_BMAP
    )

    fun byId(id: String?): BoseDeviceProfile? =
        if (id.isNullOrBlank()) null else allProfiles.firstOrNull { it.id == id }
}

data class LiveProbeSummary(
    val bmapVersion: String? = null,
    val supportsAudioSettings3110: Boolean? = null,
    val supportsCnc15: Boolean? = null,
    val supportsAnr16: Boolean? = null,
    val supportsCurrentMode313: Boolean? = null,
    val supportsThreeBandEq17: Boolean? = null,
    val detectedMultiBattery: Boolean = false
)

object DeviceProfileResolver {

    private val BOSE_OUI_PREFIXES = setOf(
        "04:52:C7", "08:DF:1F", "2C:41:A1", "4C:87:5D",
        "60:AB:D2", "78:2B:64", "C8:7B:23", "E4:58:BC"
    )

    fun isBoseCandidate(name: String, mac: String): Boolean {
        val u = name.uppercase()
        if (u.contains("BOSE") ||
            u.contains("QUIETCOMFORT") ||
            u.contains("QC ULTRA") ||
            u.contains("QC35") ||
            u.contains("QC 35") ||
            u.contains("QC45") ||
            u.contains("QC 45") ||
            u.contains("QC SC") ||
            u.contains("QC EARBUDS") ||
            u.contains("QC HEADPHONES") ||
            u.contains("NC 700") ||
            u.contains("NC700") ||
            u.contains("700 HP") ||
            u.contains("ULTRA OPEN") ||
            u.contains("ULTRA EARBUDS") ||
            u.contains("WOLVERINE")
        ) {
            return true
        }
        val oui = mac.uppercase().take(8)
        return oui in BOSE_OUI_PREFIXES
    }

    fun resolveByProductId(productId: Int): BoseDeviceProfile? =
        BoseDeviceCatalog.allProfiles.firstOrNull { productId in it.productIds }

    /**
     * Resolves a device profile before/during connect using:
     * 1) Manual profile override (if user pinned a profile)
     * 2) Hardware Product ID match
     * 3) Bluetooth / BMAP product name heuristics
     * 4) Fallback to [BoseDeviceCatalog.GENERIC_BMAP]
     */
    fun resolveHint(
        deviceName: String?,
        productId: Int? = null,
        manualOverrideId: String? = null
    ): BoseDeviceProfile {
        BoseDeviceCatalog.byId(manualOverrideId)?.let { return it }
        if (productId != null) {
            resolveByProductId(productId)?.let { return it }
        }
        val name = deviceName?.trim().orEmpty()
        if (name.isEmpty()) return BoseDeviceCatalog.GENERIC_BMAP
        val u = name.uppercase()

        return when {
            u.contains("ULTRA OPEN") -> BoseDeviceCatalog.ULTRA_OPEN
            (u.contains("ULTRA") && (u.contains("EARBUD") || u.contains("BUD"))) ||
                u.contains("EARBUDS II") || u.contains("EARBUDS 2") -> BoseDeviceCatalog.QC_ULTRA2_EARBUDS
            u.contains("QC ULTRA") || u.contains("QUIETCOMFORT ULTRA") || u.contains("WOLVERINE") ->
                BoseDeviceCatalog.QC_ULTRA2
            u.contains("NC 700") || u.contains("NC700") || u.contains("HEADPHONES 700") || u.contains("700 HP") ->
                BoseDeviceCatalog.NC700
            u.contains("QC35") || u.contains("QC 35") || u.contains("QUIETCOMFORT 35") ->
                BoseDeviceCatalog.QC35
            u.contains("QC45") || u.contains("QC 45") || u.contains("QUIETCOMFORT 45") ->
                BoseDeviceCatalog.QC45
            u.contains("EARBUD") || u.contains("BUDS") ->
                BoseDeviceCatalog.QC_EARBUDS
            u.contains("QC SC") || u.contains("QUIETCOMFORT SC") ||
                u.contains("QC HEADPHONES") || u.contains("QUIETCOMFORT HEADPHONES") ||
                u.contains("QUIETCOMFORT 2023") || u == "BOSE QC" || u == "BOSE QUIETCOMFORT" ->
                BoseDeviceCatalog.QC_PRINCE
            else -> BoseDeviceCatalog.GENERIC_BMAP
        }
    }

    /**
     * Combines the hinted (or manually chosen) profile with live BMAP probe answers.
     * Silently marks blocks returning Error 3/4 as unsupported.
     */
    fun resolveLiveCapabilities(
        baseProfile: BoseDeviceProfile,
        probe: LiveProbeSummary,
        manualOverride: Boolean = false
    ): Pair<BoseDeviceProfile, DeviceCapabilities> {
        val baseCaps = baseProfile.defaultCapabilities
        if (manualOverride && baseProfile.id != BoseDeviceCatalog.ID_GENERIC_BMAP) {
            val batteryLayout = if (probe.detectedMultiBattery) {
                BatteryLayout.MULTI_COMPONENT
            } else {
                baseCaps.batteryLayout
            }
            return baseProfile to baseCaps.copy(batteryLayout = batteryLayout)
        }

        val detectedAnc: AncControlType = when {
            probe.supportsAudioSettings3110 == true -> AncControlType.AUDIO_SETTINGS_31_10
            probe.supportsCnc15 == true -> AncControlType.CNC_1_5
            probe.supportsAnr16 == true -> AncControlType.ANR_1_6
            probe.supportsAudioSettings3110 == false &&
                probe.supportsCnc15 == false &&
                probe.supportsAnr16 == false -> AncControlType.NONE
            else -> baseCaps.ancControlType
        }

        val supportsEq = probe.supportsThreeBandEq17 ?: baseCaps.supportsThreeBandEq
        val supportsMode313 = probe.supportsCurrentMode313 ?: baseCaps.supportsCurrentMode
        val batteryLayout = when {
            probe.detectedMultiBattery -> BatteryLayout.MULTI_COMPONENT
            baseCaps.batteryLayout == BatteryLayout.AUTO -> BatteryLayout.SINGLE
            else -> baseCaps.batteryLayout
        }

        val supportsSpatial = when (detectedAnc) {
            AncControlType.AUDIO_SETTINGS_31_10 -> true
            AncControlType.NONE -> baseProfile.id == BoseDeviceCatalog.ID_ULTRA_OPEN || supportsMode313
            AncControlType.CNC_1_5, AncControlType.ANR_1_6 -> false
        }

        val supportsWind = when (detectedAnc) {
            AncControlType.AUDIO_SETTINGS_31_10 -> baseCaps.supportsWindBlock
            AncControlType.ANR_1_6 -> true
            AncControlType.CNC_1_5 -> baseCaps.supportsWindBlock
            AncControlType.NONE -> false
        }

        val supportsActiveSense = detectedAnc == AncControlType.AUDIO_SETTINGS_31_10 && baseCaps.supportsActiveSense

        val resolvedCategory = when {
            baseProfile.id != BoseDeviceCatalog.ID_GENERIC_BMAP -> baseProfile.category
            detectedAnc == AncControlType.NONE && probe.detectedMultiBattery -> DeviceCategory.OPEN_EAR
            probe.detectedMultiBattery -> DeviceCategory.EARBUDS
            else -> DeviceCategory.HEADPHONES
        }

        val resolvedProfile = if (baseProfile.id == BoseDeviceCatalog.ID_GENERIC_BMAP) {
            baseProfile.copy(category = resolvedCategory)
        } else {
            baseProfile
        }

        val resolvedCaps = baseCaps.copy(
            ancControlType = detectedAnc,
            supportsCurrentMode = supportsMode313,
            supportsSpatial = supportsSpatial,
            supportsWindBlock = supportsWind,
            supportsActiveSense = supportsActiveSense,
            supportsThreeBandEq = supportsEq,
            batteryLayout = batteryLayout
        )
        return resolvedProfile to resolvedCaps
    }
}

sealed class PresetAncAction {
    data class AudioSettings3110(
        val settings: AudioSettings,
        val modeHint: HeadphoneMode,
        val tryActiveSense: Boolean
    ) : PresetAncAction()

    data class Cnc15(
        val ancLevel: Int,
        val ancEnabled: Boolean,
        val modeHint: HeadphoneMode?
    ) : PresetAncAction()

    data class Anr16(
        val anrMode: AnrMode
    ) : PresetAncAction()

    data class ModeOnly313(
        val mode: HeadphoneMode
    ) : PresetAncAction()

    data object None : PresetAncAction()
}

data class UniversalPresetPlan(
    val ancAction: PresetAncAction,
    val threeBandEq: EqSettings?,
    val tenBandPresetId: String?,
    val displaySummaryKo: String
)

/**
 * Translates any [SituationPreset] or widget ANC bar tap into the exact BMAP dialect
 * supported by the connected Bose model's [DeviceCapabilities].
 */
object UniversalPresetAdapter {

    fun mapPresetToAnrMode(ancLevel: Int, windBlock: Boolean): AnrMode {
        val lvl = ancLevel.coerceIn(0, 10)
        return when {
            lvl >= 8 -> AnrMode.HIGH
            lvl >= 3 -> if (windBlock) AnrMode.WIND else AnrMode.LOW
            else -> AnrMode.OFF
        }
    }

    /**
     * Maps continuous 0..10 widget ANC bar taps onto QC35/QC35 II discrete ANR modes:
     * 0..2 -> OFF, 3..7 -> LOW, 8..10 -> HIGH.
     */
    fun mapWidgetAncToAnrMode(ancLevel: Int): AnrMode {
        val lvl = ancLevel.coerceIn(0, 10)
        return when {
            lvl <= 2 -> AnrMode.OFF
            lvl <= 7 -> AnrMode.LOW
            else -> AnrMode.HIGH
        }
    }

    fun anrModeToDisplayAncLevel(mode: AnrMode): Int = when (mode) {
        AnrMode.OFF -> 0
        AnrMode.LOW -> 5
        AnrMode.WIND -> 6
        AnrMode.HIGH -> 10
    }

    fun adaptPreset(
        preset: SituationPreset,
        capabilities: DeviceCapabilities,
        tenBandEnabled: Boolean
    ): UniversalPresetPlan {
        val clampedAnc = preset.ancLevel.coerceIn(0, 10)
        val ancAction: PresetAncAction = when (capabilities.ancControlType) {
            AncControlType.AUDIO_SETTINGS_31_10 -> {
                val settings = preset.toAudioSettings().copy(
                    spatial = if (capabilities.supportsSpatial) preset.spatial else SpatialMode.OFF,
                    windBlock = if (capabilities.supportsWindBlock) preset.windBlock else false
                )
                PresetAncAction.AudioSettings3110(
                    settings = settings,
                    modeHint = preset.modeHint,
                    tryActiveSense = capabilities.supportsActiveSense && preset.activeSense
                )
            }
            AncControlType.CNC_1_5 -> {
                val modeHint = if (capabilities.supportsCurrentMode) {
                    when {
                        clampedAnc == 0 -> HeadphoneMode.AWARE
                        clampedAnc == 10 -> HeadphoneMode.QUIET
                        else -> null
                    }
                } else null
                PresetAncAction.Cnc15(
                    ancLevel = clampedAnc,
                    ancEnabled = true,
                    modeHint = modeHint
                )
            }
            AncControlType.ANR_1_6 -> {
                val anr = mapPresetToAnrMode(clampedAnc, preset.windBlock)
                PresetAncAction.Anr16(anr)
            }
            AncControlType.NONE -> {
                if (capabilities.supportsSpatial && capabilities.supportsCurrentMode) {
                    val mode = if (preset.spatial != SpatialMode.OFF) HeadphoneMode.IMMERSION else HeadphoneMode.QUIET
                    PresetAncAction.ModeOnly313(mode)
                } else {
                    PresetAncAction.None
                }
            }
        }

        val eq3 = if (capabilities.supportsThreeBandEq) preset.eq.clamped() else null
        val eq10Id = if (tenBandEnabled && !preset.tenBandPresetId.isNullOrBlank()) {
            preset.tenBandPresetId
        } else null

        val summary = when (ancAction) {
            is PresetAncAction.AudioSettings3110 -> "노캔 ${ancAction.settings.cncLevel}"
            is PresetAncAction.Cnc15 -> "노캔 ${ancAction.ancLevel}"
            is PresetAncAction.Anr16 -> "노캔 ${ancAction.anrMode.shortLabelKo}"
            is PresetAncAction.ModeOnly313 -> if (preset.spatial != SpatialMode.OFF) "공간 ${preset.spatial.shortLabelKo}" else "기본"
            PresetAncAction.None -> "EQ 적용"
        }

        return UniversalPresetPlan(
            ancAction = ancAction,
            threeBandEq = eq3,
            tenBandPresetId = eq10Id,
            displaySummaryKo = summary
        )
    }

    fun formatPresetMetadataSummary(preset: SituationPreset, capabilities: DeviceCapabilities): String {
        return when (capabilities.ancControlType) {
            AncControlType.AUDIO_SETTINGS_31_10 -> buildString {
                append("노캔 ${preset.ancLevel}")
                when {
                    capabilities.supportsActiveSense && preset.activeSense -> append(" · 주변 소리")
                    capabilities.supportsSpatial && preset.spatial != SpatialMode.OFF -> append(" · ${preset.spatial.shortLabelKo}")
                    capabilities.supportsWindBlock && preset.windBlock -> append(" · 바람 차단")
                    preset.ancLevel >= 10 -> append(" · 최대")
                    else -> append(" · 대화")
                }
            }
            AncControlType.CNC_1_5 -> buildString {
                append("노캔 ${preset.ancLevel}")
                if (capabilities.supportsWindBlock && preset.windBlock) append(" · 바람 차단")
                else append(" · EQ ${preset.eq.formatCompact()}")
            }
            AncControlType.ANR_1_6 -> {
                val anr = mapPresetToAnrMode(preset.ancLevel, preset.windBlock)
                "노캔 ${anr.shortLabelKo} · 세부 EQ"
            }
            AncControlType.NONE -> buildString {
                if (capabilities.supportsSpatial && preset.spatial != SpatialMode.OFF) {
                    append("공간 ${preset.spatial.shortLabelKo} · ")
                }
                append("EQ ${preset.eq.formatCompact()}")
            }
        }
    }
}
