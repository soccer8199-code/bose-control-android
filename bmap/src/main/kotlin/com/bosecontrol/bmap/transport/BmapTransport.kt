package com.bosecontrol.bmap.transport

import com.bosecontrol.bmap.protocol.*
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class LinkPolicy(val labelKo: String, val descriptionKo: String) {
    AUTO("자동 (권장)", "Classic 오디오 연결 시 RFCOMM 우선, 타 기기 재생 중이거나 실패 시 BLE GATT 폴백"),
    CLASSIC_ONLY("RFCOMM 전용", "Classic Bluetooth (Ch2 / SDP)만 사용"),
    LE_ONLY("BLE GATT 전용", "BLE GATT (BMAP over GATT)만 사용 — 오디오 전환 없음");

    companion object {
        fun fromName(name: String?): LinkPolicy =
            entries.firstOrNull { it.name == name } ?: AUTO
    }
}

enum class TransportKind(val label: String) {
    RFCOMM("RFCOMM (Classic BT)"),
    BLE_GATT("BLE GATT"),
    NONE("미연결")
}

data class ConnectionAttemptTrace(
    val transport: TransportKind,
    val method: String,
    val success: Boolean,
    val elapsedMs: Long,
    val detail: String
)

interface BmapTransport {
    val kind: TransportKind
    val isConnected: Boolean
    val connectionTraces: List<ConnectionAttemptTrace>
    val unsolicitedPackets: SharedFlow<BmapPacket>

    /**
     * Sends a BMAP request packet and waits for the matching response (STATUS / RESULT / ERROR)
     * with the same `(fblock, func)`.
     */
    suspend fun sendAndReceive(
        packet: BmapPacket,
        timeoutMs: Long = 2500L
    ): BmapPacket

    /**
     * Sends a packet and collects multiple matching frames (e.g. `[31.1]` START -> draining `[31.6]` frames)
     * until quiet window or total timeout elapses.
     */
    suspend fun sendAndDrain(
        packet: BmapPacket,
        collectFblock: Int,
        collectFunc: Int,
        totalTimeoutMs: Long = 1500L,
        idleWindowMs: Long = 250L
    ): List<BmapPacket>

    suspend fun close()
}

data class ProbeResult(
    val label: String,
    val fblock: Int,
    val func: Int,
    val requestHex: String,
    val responseHex: String?,
    val parsedSummary: String,
    val errorCode: Int? = null,
    val errorName: String? = null,
    val exceptionMessage: String? = null,
    val elapsedMs: Long = 0L
)

data class ActiveSenseApplyResult(
    val settings: AudioSettings,
    val mode: HeadphoneMode,
    val fallbackTriggered: Boolean,
    val errorCode: Int? = null,
    val noticeKo: String? = null
)

data class HeadphoneSnapshot(
    val productName: String? = null,
    val firmwareVersion: String? = null,
    val battery: BatteryInfo? = null,
    val isCharging: Boolean? = null,
    val currentMode: HeadphoneMode = HeadphoneMode.UNKNOWN,
    val audioSettings: AudioSettings = AudioSettings(),
    val cncState: CncState? = null,
    val anrMode: AnrMode? = null,
    val eqSettings: EqSettings = EqSettings.FLAT,
    val multipointEnabled: Boolean? = null,
    val sidetone: SidetoneState? = null,
    val pairedDevices: List<PairedDeviceInfo> = emptyList(),
    val activeSource: ActiveSourceInfo? = null,
    val modeConfigs: List<ModeConfigItem> = emptyList()
)

data class CapabilityProbeOutcome(
    val profile: BoseDeviceProfile,
    val capabilities: DeviceCapabilities,
    val probeSummary: LiveProbeSummary,
    val productName: String? = null,
    val firmwareVersion: String? = null,
    val battery: BatteryInfo? = null,
    val audioSettings: AudioSettings? = null,
    val cncState: CncState? = null,
    val anrMode: AnrMode? = null,
    val eqSettings: EqSettings? = null,
    val initNote: String? = null
)

class BmapClient(
    private val transport: BmapTransport
) {
    private val mutex = Mutex()

    val kind: TransportKind get() = transport.kind
    val unsolicitedPackets: SharedFlow<BmapPacket> get() = transport.unsolicitedPackets

    suspend fun request(packet: BmapPacket, timeoutMs: Long = 2500L): BmapPacket = mutex.withLock {
        transport.sendAndReceive(packet, timeoutMs)
    }

    suspend fun getBmapVersion(): String? {
        val resp = request(QcUltra2Codec.buildGetBmapVersion())
        return if (!resp.isError) QcUltra2Codec.parseBmapVersion(resp.payload) else null
    }

    suspend fun sendNc700Init(): Result<Unit> {
        val resp = request(QcUltra2Codec.buildNc700InitNotifications())
        return if (resp.isError) Result.failure(BmapProtocolException(resp)) else Result.success(Unit)
    }

    suspend fun getCnc(): CncState? {
        val resp = request(QcUltra2Codec.buildGetCnc())
        return if (!resp.isError) QcUltra2Codec.parseCnc(resp.payload) else null
    }

    suspend fun setCnc(ancLevel: Int, steps: Int = 11, ancEnabled: Boolean = true): Result<CncState> {
        val clamped = ancLevel.coerceIn(0, 10)
        val resp = request(QcUltra2Codec.buildSetCnc(clamped, steps, ancEnabled))
        return if (resp.isError) {
            Result.failure(BmapProtocolException(resp))
        } else {
            val parsed = QcUltra2Codec.parseCnc(resp.payload)
                ?: CncState(
                    steps = steps,
                    step = QcUltra2Codec.ancLevelToCncStep(clamped, steps),
                    ancLevel = clamped,
                    ancEnabled = ancEnabled,
                    flags = if (ancEnabled) 1 else 0
                )
            Result.success(parsed)
        }
    }

    suspend fun getAnr(): AnrMode? {
        val resp = request(QcUltra2Codec.buildGetAnr())
        return if (!resp.isError) QcUltra2Codec.parseAnr(resp.payload) else null
    }

    suspend fun setAnr(mode: AnrMode): Result<AnrMode> {
        val resp = request(QcUltra2Codec.buildSetAnr(mode))
        return if (resp.isError) {
            Result.failure(BmapProtocolException(resp))
        } else {
            Result.success(QcUltra2Codec.parseAnr(resp.payload) ?: mode)
        }
    }

    /**
     * Runs the profile's required initialization sequence and live-probes core BMAP capabilities.
     * Silently treats Error 3 (FblockNotSupp) and Error 4 (FuncNotSupp) as unsupported.
     */
    suspend fun probeCapabilities(
        hintProfile: BoseDeviceProfile,
        manualOverride: Boolean = false
    ): CapabilityProbeOutcome {
        var initNote: String? = null
        var bmapVersion: String? = null

        when (hintProfile.initSequence) {
            InitSequence.GET_0_1_REQUIRED, InitSequence.GET_0_1_OPTIONAL -> {
                val r = runCatching { request(QcUltra2Codec.buildGetBmapVersion(), timeoutMs = 1500L) }.getOrNull()
                if (r != null && !r.isError) {
                    bmapVersion = QcUltra2Codec.parseBmapVersion(r.payload)
                    initNote = "GET [0.1] OK ($bmapVersion)"
                } else {
                    initNote = "GET [0.1] skipped/err (${r?.errorCode()})"
                }
            }
            InitSequence.NC700_NOTIFY_9_2 -> {
                val r = runCatching { request(QcUltra2Codec.buildNc700InitNotifications(), timeoutMs = 1500L) }.getOrNull()
                initNote = if (r != null && !r.isError) "NC700 [9.2] init OK" else "NC700 [9.2] init err=${r?.errorCode()}"
            }
            InitSequence.NONE -> Unit
        }

        val productName = runCatching { getProductName() }.getOrNull()
        val firmware = runCatching { getFirmware() }.getOrNull()

        // Refine hinted profile if BMAP [1.2] ProductName reveals a more specific model than BT alias
        val refinedHint = if (!manualOverride && hintProfile.id == BoseDeviceCatalog.ID_GENERIC_BMAP && !productName.isNullOrBlank()) {
            DeviceProfileResolver.resolveHint(productName)
        } else {
            hintProfile
        }

        val battery = runCatching { getBattery() }.getOrNull()

        // Probe ANC blocks in smart order based on profile
        var supports3110: Boolean? = null
        var supports15: Boolean? = null
        var supports16: Boolean? = null
        var audioSettings: AudioSettings? = null
        var cncState: CncState? = null
        var anrMode: AnrMode? = null

        suspend fun tryProbe3110() {
            val r = runCatching { request(QcUltra2Codec.buildGetAudioSettings(), timeoutMs = 1400L) }.getOrNull()
            if (r != null && !r.isError) {
                audioSettings = QcUltra2Codec.parseAudioSettings(r.payload)
                supports3110 = audioSettings != null
            } else if (r != null && isUnsupportedError(r)) {
                supports3110 = false
            }
        }

        suspend fun tryProbe15() {
            val r = runCatching { request(QcUltra2Codec.buildGetCnc(), timeoutMs = 1400L) }.getOrNull()
            if (r != null && !r.isError) {
                cncState = QcUltra2Codec.parseCnc(r.payload)
                supports15 = cncState != null
            } else if (r != null && isUnsupportedError(r)) {
                supports15 = false
            }
        }

        suspend fun tryProbe16() {
            val r = runCatching { request(QcUltra2Codec.buildGetAnr(), timeoutMs = 1400L) }.getOrNull()
            if (r != null && !r.isError) {
                anrMode = QcUltra2Codec.parseAnr(r.payload)
                supports16 = anrMode != null
            } else if (r != null && isUnsupportedError(r)) {
                supports16 = false
            }
        }

        when (refinedHint.defaultCapabilities.ancControlType) {
            AncControlType.AUDIO_SETTINGS_31_10 -> {
                tryProbe3110()
                if (supports3110 != true && refinedHint.id == BoseDeviceCatalog.ID_GENERIC_BMAP) {
                    tryProbe15()
                    if (supports15 != true) tryProbe16()
                }
            }
            AncControlType.CNC_1_5 -> {
                tryProbe15()
                if (supports15 != true) {
                    tryProbe3110()
                    if (supports3110 != true) tryProbe16()
                }
            }
            AncControlType.ANR_1_6 -> {
                tryProbe16()
            }
            AncControlType.NONE -> {
                supports3110 = false
                supports15 = false
                supports16 = false
            }
        }

        // Probe [1.7] 3-band EQ
        var supportsEq: Boolean? = null
        var eqSettings: EqSettings? = null
        val eqResp = runCatching { request(QcUltra2Codec.buildGetEq(), timeoutMs = 1400L) }.getOrNull()
        if (eqResp != null && !eqResp.isError) {
            eqSettings = QcUltra2Codec.parseEqSettings(eqResp.payload)
            supportsEq = eqSettings != null
        } else if (eqResp != null && isUnsupportedError(eqResp)) {
            supportsEq = false
        }

        // Probe [31.3] CurrentMode if needed for generic_bmap
        var supportsMode313: Boolean? = null
        if (refinedHint.id == BoseDeviceCatalog.ID_GENERIC_BMAP || refinedHint.defaultCapabilities.supportsCurrentMode) {
            val mResp = runCatching { request(QcUltra2Codec.buildGetCurrentMode(), timeoutMs = 1200L) }.getOrNull()
            if (mResp != null && !mResp.isError) {
                supportsMode313 = true
            } else if (mResp != null && isUnsupportedError(mResp)) {
                supportsMode313 = false
            }
        }

        val summary = LiveProbeSummary(
            bmapVersion = bmapVersion,
            supportsAudioSettings3110 = supports3110,
            supportsCnc15 = supports15,
            supportsAnr16 = supports16,
            supportsCurrentMode313 = supportsMode313,
            supportsThreeBandEq17 = supportsEq,
            detectedMultiBattery = battery?.hasEarbudComponents == true
        )

        val (finalProfile, finalCaps) = DeviceProfileResolver.resolveLiveCapabilities(
            baseProfile = refinedHint,
            probe = summary,
            manualOverride = manualOverride
        )

        return CapabilityProbeOutcome(
            profile = finalProfile,
            capabilities = finalCaps,
            probeSummary = summary,
            productName = productName,
            firmwareVersion = firmware,
            battery = battery,
            audioSettings = audioSettings,
            cncState = cncState,
            anrMode = anrMode,
            eqSettings = eqSettings,
            initNote = initNote
        )
    }

    private fun isUnsupportedError(pkt: BmapPacket): Boolean {
        val code = pkt.errorCode()
        return code == BmapError.FBLOCK_NOT_SUPP.code || code == BmapError.FUNC_NOT_SUPP.code
    }

    suspend fun getFirmware(): String? {
        val resp = request(QcUltra2Codec.buildGetFirmware())
        return if (!resp.isError) QcUltra2Codec.parseFirmware(resp.payload) else null
    }

    suspend fun getProductName(): String? {
        val resp = request(QcUltra2Codec.buildGetProductName())
        return if (!resp.isError) QcUltra2Codec.parseProductName(resp.payload) else null
    }

    suspend fun getBattery(): BatteryInfo? {
        val resp = request(QcUltra2Codec.buildGetBattery())
        return if (!resp.isError) QcUltra2Codec.parseBattery(resp.payload) else null
    }

    suspend fun getChargingState(): Boolean? {
        val resp = request(QcUltra2Codec.buildGetChargingState())
        return if (!resp.isError) QcUltra2Codec.parseChargingState(resp.payload) else null
    }

    suspend fun getCurrentMode(): HeadphoneMode? {
        val resp = request(QcUltra2Codec.buildGetCurrentMode())
        return if (!resp.isError) QcUltra2Codec.parseCurrentMode(resp.payload) else null
    }

    suspend fun setCurrentMode(mode: HeadphoneMode): BmapPacket =
        request(QcUltra2Codec.buildSetCurrentMode(mode))

    suspend fun getAudioSettings(): AudioSettings? {
        val resp = request(QcUltra2Codec.buildGetAudioSettings())
        return if (!resp.isError) QcUltra2Codec.parseAudioSettings(resp.payload) else null
    }

    /**
     * Writes `[31.10]` AudioSettings with the QC Ultra 2 `autoCnc=0` safety guard.
     */
    suspend fun setAudioSettingsSafe(settings: AudioSettings): Result<AudioSettings> {
        val safeSettings = settings.clamped().copy(autoCnc = false)
        val resp = request(QcUltra2Codec.buildSetAudioSettings(safeSettings, allowAutoCnc = false))
        return if (resp.isError) {
            Result.failure(BmapProtocolException(resp))
        } else {
            Result.success(QcUltra2Codec.parseAudioSettings(resp.payload) ?: safeSettings)
        }
    }

    /**
     * Handles ActiveSense toggle carefully for QC Ultra 2 HP:
     * 1) If enabling ActiveSense: first switches to Aware mode (`[31.3] START 1`),
     *    then tries `[31.10]` with `autoCnc=1`.
     * 2) If firmware returns Error 8 (Runtime) or any BMAP error, logs/reports it cleanly,
     *    falls back to re-sending `[31.10]` with `autoCnc=0` while preserving Aware mode,
     *    and returns a friendly notice instead of crashing.
     */
    suspend fun applyActiveSense(
        enabled: Boolean,
        baseSettings: AudioSettings
    ): ActiveSenseApplyResult {
        if (!enabled) {
            val safe = baseSettings.clamped().copy(autoCnc = false)
            val resp = request(QcUltra2Codec.buildSetAudioSettings(safe, allowAutoCnc = false))
            val parsed = if (!resp.isError) QcUltra2Codec.parseAudioSettings(resp.payload) ?: safe else safe
            return ActiveSenseApplyResult(
                settings = parsed,
                mode = HeadphoneMode.CUSTOM,
                fallbackTriggered = false
            )
        }

        // Step 1: Switch to Aware mode ([31.3] START 1)
        runCatching { request(QcUltra2Codec.buildSetCurrentMode(HeadphoneMode.AWARE)) }

        // Step 2: Attempt [31.10] with autoCnc = 1
        val desired = baseSettings.clamped().copy(cncLevel = 0, autoCnc = true)
        val attempt = request(QcUltra2Codec.buildSetAudioSettings(desired, allowAutoCnc = true))
        if (!attempt.isError) {
            val parsed = QcUltra2Codec.parseAudioSettings(attempt.payload) ?: desired
            return ActiveSenseApplyResult(
                settings = parsed,
                mode = HeadphoneMode.AWARE,
                fallbackTriggered = false
            )
        }

        // Step 3: Safe fallback (QC Ultra 2 HP Error 8 Runtime protection)
        val errCode = attempt.errorCode()
        val errLabel = attempt.errorType()?.label ?: "Unknown"
        val fallbackSettings = desired.copy(autoCnc = false)
        val fallbackResp = runCatching {
            request(QcUltra2Codec.buildSetAudioSettings(fallbackSettings, allowAutoCnc = false))
        }.getOrNull()
        val finalSettings = fallbackResp?.takeIf { !it.isError }
            ?.let { QcUltra2Codec.parseAudioSettings(it.payload) }
            ?: fallbackSettings

        return ActiveSenseApplyResult(
            settings = finalSettings,
            mode = HeadphoneMode.AWARE,
            fallbackTriggered = true,
            errorCode = errCode,
            noticeKo = "QC Ultra 2 펌웨어가 [31.10] ActiveSense 직접 쓰기를 거부했습니다(Error ${errCode ?: "?"} $errLabel). Aware 모드로 안전 전환했습니다."
        )
    }

    suspend fun getEq(): EqSettings? {
        val resp = request(QcUltra2Codec.buildGetEq())
        return if (!resp.isError) QcUltra2Codec.parseEqSettings(resp.payload) else null
    }

    suspend fun setEq(eq: EqSettings): Result<EqSettings> {
        val clamped = eq.clamped()
        val bands = listOf(
            EqBand.BASS to clamped.bass,
            EqBand.MID to clamped.mid,
            EqBand.TREBLE to clamped.treble
        )
        return setEqBands(bands, clamped)
    }

    suspend fun setEqBands(
        bandsToWrite: List<Pair<EqBand, Int>>,
        targetEq: EqSettings
    ): Result<EqSettings> {
        val clamped = targetEq.clamped()
        if (bandsToWrite.isEmpty()) {
            return Result.success(clamped)
        }
        var lastError: BmapPacket? = null
        for ((band, value) in bandsToWrite) {
            val resp = request(QcUltra2Codec.buildSetEqBand(band, value))
            if (resp.isError) {
                lastError = resp
            }
        }
        return if (lastError != null) {
            Result.failure(BmapProtocolException(lastError))
        } else {
            Result.success(clamped)
        }
    }

    suspend fun getMultipoint(): Boolean? {
        val resp = request(QcUltra2Codec.buildGetMultipoint())
        return if (!resp.isError) QcUltra2Codec.parseMultipoint(resp.payload) else null
    }

    suspend fun setMultipoint(enabled: Boolean): Result<Boolean> {
        val resp = request(QcUltra2Codec.buildSetMultipoint(enabled))
        return if (resp.isError) {
            Result.failure(BmapProtocolException(resp))
        } else {
            Result.success(QcUltra2Codec.parseMultipoint(resp.payload) ?: enabled)
        }
    }

    suspend fun getSidetone(): SidetoneState? {
        val resp = request(QcUltra2Codec.buildGetSidetone())
        return if (!resp.isError) QcUltra2Codec.parseSidetone(resp.payload) else null
    }

    suspend fun setSidetone(level: Int, persist: Int = 1): Result<SidetoneState> {
        val resp = request(QcUltra2Codec.buildSetSidetone(level, persist))
        return if (resp.isError) {
            Result.failure(BmapProtocolException(resp))
        } else {
            Result.success(QcUltra2Codec.parseSidetone(resp.payload) ?: SidetoneState(persist, level))
        }
    }

    suspend fun getPairedDevices(resolveNames: Boolean = true): List<PairedDeviceInfo> {
        val resp = request(QcUltra2Codec.buildGetPairedDevices())
        if (resp.isError) return emptyList()
        val macs = QcUltra2Codec.parsePairedDevices(resp.payload)
        val activeMac = runCatching { getActiveSource()?.mac }.getOrNull()
        return macs.map { mac ->
            val name = if (resolveNames) {
                runCatching {
                    val infoResp = request(QcUltra2Codec.buildGetDeviceInfo(mac), timeoutMs = 1500L)
                    if (!infoResp.isError) QcUltra2Codec.parseDeviceInfoName(infoResp.payload) else null
                }.getOrNull()
            } else null
            PairedDeviceInfo(mac = mac, name = name, isActive = mac.equals(activeMac, ignoreCase = true))
        }
    }

    suspend fun routeAudioTo(mac: String): Result<Unit> {
        val resp = request(QcUltra2Codec.buildAudioRouting(mac))
        return if (resp.isError) Result.failure(BmapProtocolException(resp)) else Result.success(Unit)
    }

    suspend fun getActiveSource(): ActiveSourceInfo? {
        val resp = request(QcUltra2Codec.buildGetActiveSource())
        return if (!resp.isError) QcUltra2Codec.parseActiveSource(resp.payload) else null
    }

    suspend fun subscribeNotifications(): Result<Unit> {
        val resp = request(QcUltra2Codec.buildEnableNotifications())
        return if (resp.isError) Result.failure(BmapProtocolException(resp)) else Result.success(Unit)
    }

    suspend fun getAllModes(): List<ModeConfigItem> = mutex.withLock {
        val frames = transport.sendAndDrain(
            packet = QcUltra2Codec.buildGetAllModes(),
            collectFblock = BmapFblocks.AUDIO_CONTROL_FBLOCK,
            collectFunc = BmapFblocks.MODE_CONFIG_STATUS_FUNC
        )
        frames.mapNotNull { pkt ->
            if (!pkt.isError) QcUltra2Codec.parseModeConfigStatus(pkt.payload) else null
        }
    }

    suspend fun fetchFullSnapshot(): HeadphoneSnapshot =
        fetchSnapshotForCapabilities(BoseDeviceCatalog.QC_ULTRA2.defaultCapabilities)

    suspend fun fetchSnapshotForCapabilities(capabilities: DeviceCapabilities): HeadphoneSnapshot {
        val productName = runCatching { getProductName() }.getOrNull()
        val firmware = runCatching { getFirmware() }.getOrNull()
        val battery = runCatching { getBattery() }.getOrNull()
        val charging = runCatching { getChargingState() }.getOrNull()
        val currentMode = if (capabilities.supportsCurrentMode) {
            runCatching { getCurrentMode() }.getOrNull() ?: HeadphoneMode.UNKNOWN
        } else {
            HeadphoneMode.UNKNOWN
        }

        var audioSettings = AudioSettings()
        var cncState: CncState? = null
        var anrMode: AnrMode? = null

        when (capabilities.ancControlType) {
            AncControlType.AUDIO_SETTINGS_31_10 -> {
                audioSettings = runCatching { getAudioSettings() }.getOrNull() ?: AudioSettings()
            }
            AncControlType.CNC_1_5 -> {
                cncState = runCatching { getCnc() }.getOrNull()
                if (cncState != null) {
                    audioSettings = audioSettings.copy(
                        cncLevel = cncState.ancLevel,
                        ancToggle = cncState.ancEnabled,
                        spatial = SpatialMode.OFF,
                        autoCnc = false
                    )
                }
            }
            AncControlType.ANR_1_6 -> {
                anrMode = runCatching { getAnr() }.getOrNull()
                if (anrMode != null) {
                    audioSettings = audioSettings.copy(
                        cncLevel = UniversalPresetAdapter.anrModeToDisplayAncLevel(anrMode),
                        windBlock = anrMode == AnrMode.WIND,
                        spatial = SpatialMode.OFF,
                        autoCnc = false,
                        ancToggle = anrMode != AnrMode.OFF
                    )
                }
            }
            AncControlType.NONE -> {
                audioSettings = audioSettings.copy(
                    cncLevel = 0,
                    windBlock = false,
                    autoCnc = false,
                    ancToggle = false
                )
            }
        }

        val eq = if (capabilities.supportsThreeBandEq) {
            runCatching { getEq() }.getOrNull() ?: EqSettings.FLAT
        } else {
            EqSettings.FLAT
        }
        val multipoint = if (capabilities.supportsMultipoint) {
            runCatching { getMultipoint() }.getOrNull()
        } else null
        val sidetone = if (capabilities.supportsSidetone) {
            runCatching { getSidetone() }.getOrNull()
        } else null
        val activeSource = runCatching { getActiveSource() }.getOrNull()
        val paired = runCatching { getPairedDevices(resolveNames = true) }.getOrNull().orEmpty()
        runCatching { subscribeNotifications() }

        return HeadphoneSnapshot(
            productName = productName,
            firmwareVersion = firmware,
            battery = battery,
            isCharging = charging,
            currentMode = currentMode,
            audioSettings = audioSettings,
            cncState = cncState,
            anrMode = anrMode,
            eqSettings = eq,
            multipointEnabled = multipoint,
            sidetone = sidetone,
            pairedDevices = paired,
            activeSource = activeSource
        )
    }

    /**
     * Probes BMAP function blocks for diagnostics and returns raw HEX + parsed results.
     * When [includeUniversalBlocks] is true, also probes `[0.1]` BMAP version, `[1.5]` CNC, and `[1.6]` ANR.
     */
    suspend fun runProtocolProbe(
        nowMs: () -> Long = { System.currentTimeMillis() },
        includeUniversalBlocks: Boolean = false
    ): List<ProbeResult> {
        val results = mutableListOf<ProbeResult>()

        suspend fun probeSingle(
            label: String,
            packet: BmapPacket,
            parser: (ByteArray) -> String
        ) {
            val start = nowMs()
            try {
                val resp = request(packet, timeoutMs = 2500L)
                val elapsed = nowMs() - start
                if (resp.isError) {
                    val code = resp.errorCode()
                    val err = resp.errorType()
                    results.add(
                        ProbeResult(
                            label = label,
                            fblock = packet.fblock,
                            func = packet.func,
                            requestHex = packet.toHex(),
                            responseHex = resp.toHex(),
                            parsedSummary = "ERROR ${code ?: "?"} (${err?.label ?: "Unknown"})",
                            errorCode = code,
                            errorName = err?.label,
                            elapsedMs = elapsed
                        )
                    )
                } else {
                    results.add(
                        ProbeResult(
                            label = label,
                            fblock = packet.fblock,
                            func = packet.func,
                            requestHex = packet.toHex(),
                            responseHex = resp.toHex(),
                            parsedSummary = parser(resp.payload),
                            elapsedMs = elapsed
                        )
                    )
                }
            } catch (e: Exception) {
                results.add(
                    ProbeResult(
                        label = label,
                        fblock = packet.fblock,
                        func = packet.func,
                        requestHex = packet.toHex(),
                        responseHex = null,
                        parsedSummary = "EXCEPTION: ${e.javaClass.simpleName}: ${e.message}",
                        exceptionMessage = e.message,
                        elapsedMs = nowMs() - start
                    )
                )
            }
        }

        if (includeUniversalBlocks) {
            probeSingle("[0.1] BmapVersion/Init", QcUltra2Codec.buildGetBmapVersion()) {
                QcUltra2Codec.parseBmapVersion(it)
            }
        }
        probeSingle("[0.5] Firmware", QcUltra2Codec.buildGetFirmware()) { QcUltra2Codec.parseFirmware(it) }
        probeSingle("[1.2] ProductName", QcUltra2Codec.buildGetProductName()) { QcUltra2Codec.parseProductName(it) }
        if (includeUniversalBlocks) {
            probeSingle("[1.5] CNC (NC700/QC45/QC23)", QcUltra2Codec.buildGetCnc()) {
                QcUltra2Codec.parseCnc(it)?.let { c ->
                    "anc=${c.ancLevel} (step=${c.step}/${c.steps}, enabled=${c.ancEnabled})"
                } ?: "unparsed(${it.size}B)"
            }
            probeSingle("[1.6] ANR (QC35/35II)", QcUltra2Codec.buildGetAnr()) {
                QcUltra2Codec.parseAnr(it)?.name ?: "null"
            }
        }
        probeSingle("[1.7] 3-Band EQ", QcUltra2Codec.buildGetEq()) {
            QcUltra2Codec.parseEqSettings(it)?.formatCompact() ?: "unparsed(${it.size}B)"
        }
        probeSingle("[1.10] Multipoint", QcUltra2Codec.buildGetMultipoint()) {
            "enabled=${QcUltra2Codec.parseMultipoint(it)}"
        }
        probeSingle("[1.11] Sidetone", QcUltra2Codec.buildGetSidetone()) {
            QcUltra2Codec.parseSidetone(it)?.let { s -> "persist=${s.persist}, level=${s.level}" } ?: "null"
        }
        probeSingle("[2.2] Battery", QcUltra2Codec.buildGetBattery()) {
            QcUltra2Codec.parseBattery(it)?.let { b ->
                val multi = b.formatEarbudSummary()?.let { s -> " [$s]" } ?: ""
                "${b.percent}%$multi (components=${b.components.size})"
            } ?: "null"
        }
        probeSingle("[2.3] ChargingState", QcUltra2Codec.buildGetChargingState()) {
            "charging=${QcUltra2Codec.parseChargingState(it)}"
        }
        probeSingle("[4.4] PairedDevices", QcUltra2Codec.buildGetPairedDevices()) {
            val macs = QcUltra2Codec.parsePairedDevices(it)
            "count=${macs.size} [${macs.joinToString(", ")}]"
        }
        probeSingle("[5.1] ActiveSource", QcUltra2Codec.buildGetActiveSource()) {
            QcUltra2Codec.parseActiveSource(it)?.let { s ->
                "type=${s.sourceType.label}, mac=${s.mac ?: "none"}"
            } ?: "null"
        }

        // [31.1] GetAllModes draining [31.6]
        val startModes = nowMs()
        val modesReq = QcUltra2Codec.buildGetAllModes()
        try {
            val frames = mutex.withLock {
                transport.sendAndDrain(
                    packet = modesReq,
                    collectFblock = BmapFblocks.AUDIO_CONTROL_FBLOCK,
                    collectFunc = BmapFblocks.MODE_CONFIG_STATUS_FUNC
                )
            }
            val parsed = frames.mapNotNull { QcUltra2Codec.parseModeConfigStatus(it.payload) }
            results.add(
                ProbeResult(
                    label = "[31.1->31.6] GetAllModes",
                    fblock = modesReq.fblock,
                    func = modesReq.func,
                    requestHex = modesReq.toHex(),
                    responseHex = frames.joinToString(" | ") { it.toHex() },
                    parsedSummary = "frames=${frames.size} [${parsed.joinToString(", ") { "${it.index}:${it.name}" }}]",
                    elapsedMs = nowMs() - startModes
                )
            )
        } catch (e: Exception) {
            results.add(
                ProbeResult(
                    label = "[31.1->31.6] GetAllModes",
                    fblock = modesReq.fblock,
                    func = modesReq.func,
                    requestHex = modesReq.toHex(),
                    responseHex = null,
                    parsedSummary = "EXCEPTION: ${e.message}",
                    exceptionMessage = e.message,
                    elapsedMs = nowMs() - startModes
                )
            )
        }

        probeSingle("[31.3] CurrentMode", QcUltra2Codec.buildGetCurrentMode()) {
            QcUltra2Codec.parseCurrentMode(it)?.displayNameKo ?: "null"
        }
        probeSingle("[31.10] AudioSettings", QcUltra2Codec.buildGetAudioSettings()) {
            QcUltra2Codec.parseAudioSettings(it)?.let { a ->
                "anc=${a.cncLevel}, autoCnc=${a.autoCnc}, spatial=${a.spatial.name}, wind=${a.windBlock}, ancToggle=${a.ancToggle}"
            } ?: "unparsed(${it.size}B)"
        }

        return results
    }
}

class BmapProtocolException(
    val packet: BmapPacket
) : Exception("BMAP Error [${packet.fblock}.${packet.func}] code=${packet.errorCode()} (${packet.errorType()?.label})")
