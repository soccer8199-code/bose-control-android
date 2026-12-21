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
    val eqSettings: EqSettings = EqSettings.FLAT,
    val multipointEnabled: Boolean? = null,
    val sidetone: SidetoneState? = null,
    val pairedDevices: List<PairedDeviceInfo> = emptyList(),
    val activeSource: ActiveSourceInfo? = null,
    val modeConfigs: List<ModeConfigItem> = emptyList()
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

    suspend fun fetchFullSnapshot(): HeadphoneSnapshot {
        val productName = runCatching { getProductName() }.getOrNull()
        val firmware = runCatching { getFirmware() }.getOrNull()
        val battery = runCatching { getBattery() }.getOrNull()
        val charging = runCatching { getChargingState() }.getOrNull()
        val currentMode = runCatching { getCurrentMode() }.getOrNull() ?: HeadphoneMode.UNKNOWN
        val audioSettings = runCatching { getAudioSettings() }.getOrNull() ?: AudioSettings()
        val eq = runCatching { getEq() }.getOrNull() ?: EqSettings.FLAT
        val multipoint = runCatching { getMultipoint() }.getOrNull()
        val sidetone = runCatching { getSidetone() }.getOrNull()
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
            eqSettings = eq,
            multipointEnabled = multipoint,
            sidetone = sidetone,
            pairedDevices = paired,
            activeSource = activeSource
        )
    }

    /**
     * Probes every BMAP function block specified for QC Ultra 2 HP diagnostics and returns raw HEX + parsed results.
     */
    suspend fun runProtocolProbe(nowMs: () -> Long = { System.currentTimeMillis() }): List<ProbeResult> {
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

        probeSingle("[0.5] Firmware", QcUltra2Codec.buildGetFirmware()) { QcUltra2Codec.parseFirmware(it) }
        probeSingle("[1.2] ProductName", QcUltra2Codec.buildGetProductName()) { QcUltra2Codec.parseProductName(it) }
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
                "${b.percent}% (components=${b.components.size})"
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
