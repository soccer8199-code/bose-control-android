package com.bosecontrol.data

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.Build
import com.bosecontrol.BuildConfig
import com.bosecontrol.audio.EqEngineStatus
import com.bosecontrol.audio.TenBandEqEngine
import com.bosecontrol.bluetooth.DualTransportManager
import com.bosecontrol.bmap.diag.DiagnosticFormatter
import com.bosecontrol.bmap.diag.DiagnosticReport
import com.bosecontrol.bmap.diag.TenBandEqDiagnostic
import com.bosecontrol.bmap.preset.EqPreset
import com.bosecontrol.bmap.preset.PresetStoreCodec
import com.bosecontrol.bmap.preset.SituationPreset
import com.bosecontrol.bmap.preset.TenBandEqPreset
import com.bosecontrol.bmap.preset.TenBandEqSettings
import com.bosecontrol.bmap.preset.TenBandEqSpec
import com.bosecontrol.bmap.preset.TenBandPresetCodec
import com.bosecontrol.bmap.protocol.*
import com.bosecontrol.bmap.transport.*
import com.bosecontrol.bmap.widget.AncBarLogic
import com.bosecontrol.widget.BoseWidgetUpdater
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class BondedDeviceItem(
    val name: String,
    val mac: String,
    val isBoseCandidate: Boolean
)

data class HeadphoneUiState(
    val connected: Boolean = false,
    val isConnecting: Boolean = false,
    val isBusy: Boolean = false,
    val transportKind: TransportKind = TransportKind.NONE,
    val linkPolicy: LinkPolicy = LinkPolicy.AUTO,
    val deviceName: String = "Bose QC Ultra 2",
    val selectedDeviceMac: String? = null,
    val firmwareVersion: String? = null,
    val batteryPercent: Int? = null,
    val isCharging: Boolean = false,
    val currentMode: HeadphoneMode = HeadphoneMode.UNKNOWN,
    val audioSettings: AudioSettings = AudioSettings(cncLevel = 6),
    val eqSettings: EqSettings = EqSettings.FLAT,
    val multipointEnabled: Boolean? = null,
    val sidetone: SidetoneState? = null,
    val pairedDevices: List<PairedDeviceInfo> = emptyList(),
    val activeSource: ActiveSourceInfo? = null,
    val bondedDevices: List<BondedDeviceItem> = emptyList(),
    val situationPresets: List<SituationPreset> = emptyList(),
    val eqPresets: List<EqPreset> = emptyList(),
    val activePresetId: String? = null,
    val activeEqPresetId: String? = null,
    val statusMessage: String? = null,
    val warningNotice: String? = null,
    val lastDiagnosticReport: String? = null,
    val isRunningDiagnostics: Boolean = false,
    val runtimeNotes: List<String> = emptyList(),
    // 10-Band Precision EQ (Android DynamicsProcessing)
    val tenBandEnabled: Boolean = false,
    val tenBandAutoPreamp: Boolean = true,
    val tenBandManualPreampDb: Float = 0f,
    val tenBandLimiterEnabled: Boolean = true,
    val tenBandSettings: TenBandEqSettings = TenBandEqSettings.FLAT,
    val tenBandPresets: List<TenBandEqPreset> = emptyList(),
    val activeTenBandPresetId: String? = null,
    val tenBandEngineStatus: EqEngineStatus = EqEngineStatus.Disabled
)

class BoseControllerRepository private constructor(private val appContext: Context) {

    val prefs = AppPreferences(appContext)
    val transportManager = DualTransportManager(appContext)
    private val tenBandEngine = TenBandEqEngine()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val opMutex = Mutex()

    @Volatile
    private var activeTransport: BmapTransport? = null

    @Volatile
    private var activeClient: BmapClient? = null

    private var unsolicitedJob: Job? = null
    private var lastConnectionTraces: List<ConnectionAttemptTrace> = emptyList()

    private val _state = MutableStateFlow(buildInitialState())
    val state: StateFlow<HeadphoneUiState> = _state.asStateFlow()

    init {
        // Restore active 10-band DynamicsProcessing DSP session if previously enabled
        val initS = _state.value
        if (initS.tenBandEnabled) {
            val status = tenBandEngine.apply(
                enabled = true,
                settings = initS.tenBandSettings,
                autoPreampEnabled = initS.tenBandAutoPreamp,
                manualPreampDb = initS.tenBandManualPreampDb,
                limiterEnabled = initS.tenBandLimiterEnabled
            )
            _state.update { it.copy(tenBandEngineStatus = status) }
        }
    }

    private fun buildInitialState(): HeadphoneUiState {
        val cached = prefs.loadCachedState()
        val presets = prefs.loadSituationPresets()
        val eqPresets = prefs.loadEqPresets()
        val lastEq = prefs.loadLastEq()
        val tenBandPresets = prefs.loadTenBandPresets()
        val tenBandGains = prefs.loadTenBandGains()
        return HeadphoneUiState(
            connected = false,
            transportKind = cached.transportKind,
            linkPolicy = prefs.getLinkPolicy(),
            deviceName = cached.deviceName,
            selectedDeviceMac = prefs.getSelectedDeviceMac(),
            batteryPercent = cached.batteryPercent,
            isCharging = cached.isCharging,
            currentMode = cached.currentMode,
            audioSettings = AudioSettings(
                cncLevel = cached.ancLevel,
                autoCnc = cached.activeSense,
                spatial = cached.spatial,
                windBlock = cached.windBlock,
                ancToggle = true
            ),
            eqSettings = lastEq,
            situationPresets = presets,
            eqPresets = eqPresets,
            activePresetId = cached.activePresetId,
            statusMessage = cached.statusBadge,
            tenBandEnabled = prefs.isTenBandEnabled(),
            tenBandAutoPreamp = prefs.isTenBandAutoPreamp(),
            tenBandManualPreampDb = prefs.getTenBandManualPreampDb(),
            tenBandLimiterEnabled = prefs.isTenBandLimiterEnabled(),
            tenBandSettings = tenBandGains,
            tenBandPresets = tenBandPresets,
            activeTenBandPresetId = prefs.getTenBandActivePresetId(),
            tenBandEngineStatus = tenBandEngine.status.value
        )
    }

    @SuppressLint("MissingPermission")
    fun refreshBondedDevices() {
        val bonded = transportManager.listBondedDevices().map { dev ->
            val name = runCatching { dev.name }.getOrNull().orEmpty().ifBlank { "Unnamed" }
            val mac = dev.address.orEmpty()
            BondedDeviceItem(
                name = name,
                mac = mac,
                isBoseCandidate = DualTransportManager.isBoseCandidate(name, mac)
            )
        }.sortedByDescending { it.isBoseCandidate }

        _state.update { it.copy(bondedDevices = bonded) }
    }

    fun setLinkPolicy(policy: LinkPolicy) {
        prefs.setLinkPolicy(policy)
        _state.update { it.copy(linkPolicy = policy, statusMessage = "연결 방식: ${policy.labelKo}") }
    }

    fun selectDeviceMac(mac: String?) {
        prefs.setSelectedDeviceMac(mac)
        _state.update { it.copy(selectedDeviceMac = mac) }
    }

    fun clearNotices() {
        _state.update { it.copy(warningNotice = null) }
    }

    private fun appendRuntimeNote(note: String) {
        _state.update { s ->
            val updated = (s.runtimeNotes + note).takeLast(30)
            s.copy(runtimeNotes = updated)
        }
    }

    private fun syncCachedStateAndWidgets(busy: Boolean = false, badgeOverride: String? = null) {
        val s = _state.value
        val activePresetName = s.situationPresets.firstOrNull { it.id == s.activePresetId }?.shortName
        prefs.saveCachedState(
            CachedWidgetState(
                connected = s.connected,
                deviceName = s.deviceName,
                batteryPercent = s.batteryPercent,
                isCharging = s.isCharging,
                ancLevel = s.audioSettings.cncLevel,
                spatial = s.audioSettings.spatial,
                windBlock = s.audioSettings.windBlock,
                activeSense = s.audioSettings.autoCnc,
                currentMode = s.currentMode,
                activePresetId = s.activePresetId,
                activePresetName = activePresetName,
                transportKind = s.transportKind,
                statusBadge = badgeOverride ?: s.statusMessage,
                isBusy = busy
            )
        )
        prefs.saveLastEq(s.eqSettings)
        BoseWidgetUpdater.refreshAll(appContext)
    }

    @SuppressLint("MissingPermission")
    suspend fun ensureConnected(forceReconnect: Boolean = false): Result<BmapClient> = opMutex.withLock {
        val existingTransport = activeTransport
        val existingClient = activeClient
        if (!forceReconnect && existingTransport != null && existingTransport.isConnected && existingClient != null) {
            return@withLock Result.success(existingClient)
        }

        disconnectLocked()

        val target: BluetoothDevice = transportManager.findTargetDevice(prefs.getSelectedDeviceMac())
            ?: run {
                val msg = "페어링된 Bose 헤드폰을 찾지 못했습니다. 블루투스 설정에서 페어링 후 기기를 선택하세요."
                _state.update { it.copy(connected = false, isConnecting = false, statusMessage = msg) }
                syncCachedStateAndWidgets(badgeOverride = "기기 없음")
                return@withLock Result.failure(IllegalStateException(msg))
            }

        val targetName = runCatching { target.name }.getOrNull().orEmpty().ifBlank { "Bose QC Ultra 2" }
        _state.update {
            it.copy(
                isConnecting = true,
                deviceName = targetName,
                selectedDeviceMac = target.address,
                statusMessage = "연결 중..."
            )
        }
        prefs.setSelectedDeviceMac(target.address)
        syncCachedStateAndWidgets(busy = true, badgeOverride = "연결 중...")

        val policy = prefs.getLinkPolicy()
        val outcome = transportManager.connect(target, policy)
        lastConnectionTraces = outcome.traces

        val transport = outcome.transport
        if (transport == null) {
            val errMsg = outcome.errorMessage ?: "연결 실패"
            _state.update {
                it.copy(
                    connected = false,
                    isConnecting = false,
                    transportKind = TransportKind.NONE,
                    statusMessage = errMsg
                )
            }
            syncCachedStateAndWidgets(busy = false, badgeOverride = "연결 실패")
            return@withLock Result.failure(IllegalStateException(errMsg))
        }

        val client = BmapClient(transport)
        activeTransport = transport
        activeClient = client
        startUnsolicitedListener(client)

        val snapshot = runCatching { client.fetchFullSnapshot() }.getOrNull()
        _state.update { cur ->
            cur.copy(
                connected = true,
                isConnecting = false,
                transportKind = transport.kind,
                deviceName = snapshot?.productName?.takeIf { it.isNotBlank() } ?: targetName,
                firmwareVersion = snapshot?.firmwareVersion ?: cur.firmwareVersion,
                batteryPercent = snapshot?.battery?.percent ?: cur.batteryPercent,
                isCharging = snapshot?.isCharging ?: cur.isCharging,
                currentMode = snapshot?.currentMode ?: cur.currentMode,
                audioSettings = snapshot?.audioSettings ?: cur.audioSettings,
                eqSettings = snapshot?.eqSettings ?: cur.eqSettings,
                multipointEnabled = snapshot?.multipointEnabled ?: cur.multipointEnabled,
                sidetone = snapshot?.sidetone ?: cur.sidetone,
                pairedDevices = snapshot?.pairedDevices ?: cur.pairedDevices,
                activeSource = snapshot?.activeSource ?: cur.activeSource,
                statusMessage = "${transport.kind.label} 연결됨"
            )
        }
        syncCachedStateAndWidgets(busy = false, badgeOverride = "연결됨")
        Result.success(client)
    }

    private fun startUnsolicitedListener(client: BmapClient) {
        unsolicitedJob?.cancel()
        unsolicitedJob = scope.launch {
            client.unsolicitedPackets.collect { pkt ->
                handleUnsolicitedPacket(pkt)
            }
        }
    }

    private fun handleUnsolicitedPacket(pkt: BmapPacket) {
        var changed = false
        when {
            pkt.fblock == BmapFblocks.STATUS_FBLOCK && pkt.func == BmapFblocks.BATTERY_FUNC -> {
                QcUltra2Codec.parseBattery(pkt.payload)?.let { bat ->
                    _state.update { it.copy(batteryPercent = bat.percent) }
                    changed = true
                }
            }
            pkt.fblock == BmapFblocks.STATUS_FBLOCK && pkt.func == BmapFblocks.CHARGING_STATE_FUNC -> {
                QcUltra2Codec.parseChargingState(pkt.payload)?.let { chg ->
                    _state.update { it.copy(isCharging = chg) }
                    changed = true
                }
            }
            pkt.fblock == BmapFblocks.AUDIO_CONTROL_FBLOCK && pkt.func == BmapFblocks.AUDIO_SETTINGS_FUNC -> {
                QcUltra2Codec.parseAudioSettings(pkt.payload)?.let { settings ->
                    _state.update { it.copy(audioSettings = settings) }
                    changed = true
                }
            }
            pkt.fblock == BmapFblocks.AUDIO_CONTROL_FBLOCK && pkt.func == BmapFblocks.CURRENT_MODE_FUNC -> {
                QcUltra2Codec.parseCurrentMode(pkt.payload)?.let { mode ->
                    _state.update { it.copy(currentMode = mode) }
                    changed = true
                }
            }
            pkt.fblock == BmapFblocks.SETTINGS_FBLOCK && pkt.func == BmapFblocks.EQ_FUNC -> {
                QcUltra2Codec.parseEqSettings(pkt.payload)?.let { eq ->
                    _state.update { it.copy(eqSettings = eq) }
                    changed = true
                }
            }
        }
        if (changed) {
            syncCachedStateAndWidgets()
        }
    }

    suspend fun disconnect() = opMutex.withLock {
        disconnectLocked()
        _state.update {
            it.copy(
                connected = false,
                isConnecting = false,
                transportKind = TransportKind.NONE,
                statusMessage = "연결 해제됨"
            )
        }
        syncCachedStateAndWidgets(badgeOverride = "미연결")
    }

    private suspend fun disconnectLocked() {
        unsolicitedJob?.cancel()
        unsolicitedJob = null
        activeClient = null
        val t = activeTransport
        activeTransport = null
        if (t != null) {
            runCatching { t.close() }
        }
    }

    suspend fun refreshStatus(): Result<Unit> {
        val client = ensureConnected().getOrElse { return Result.failure(it) }
        _state.update { it.copy(isBusy = true, statusMessage = "상태 새로고침 중...") }
        syncCachedStateAndWidgets(busy = true, badgeOverride = "갱신 중...")
        return try {
            val snap = client.fetchFullSnapshot()
            _state.update { cur ->
                cur.copy(
                    isBusy = false,
                    deviceName = snap.productName?.takeIf { it.isNotBlank() } ?: cur.deviceName,
                    firmwareVersion = snap.firmwareVersion ?: cur.firmwareVersion,
                    batteryPercent = snap.battery?.percent ?: cur.batteryPercent,
                    isCharging = snap.isCharging ?: cur.isCharging,
                    currentMode = snap.currentMode,
                    audioSettings = snap.audioSettings,
                    eqSettings = snap.eqSettings,
                    multipointEnabled = snap.multipointEnabled,
                    sidetone = snap.sidetone,
                    pairedDevices = snap.pairedDevices,
                    activeSource = snap.activeSource,
                    statusMessage = "상태 동기화 완료"
                )
            }
            syncCachedStateAndWidgets(busy = false, badgeOverride = "동기화 완료")
            Result.success(Unit)
        } catch (e: Exception) {
            _state.update { it.copy(isBusy = false, statusMessage = "새로고침 오류: ${e.message}") }
            syncCachedStateAndWidgets(busy = false, badgeOverride = "오류")
            Result.failure(e)
        }
    }

    suspend fun applySituationPreset(presetId: String): Result<Unit> {
        val preset = _state.value.situationPresets.firstOrNull { it.id == presetId }
            ?: return Result.failure(IllegalArgumentException("프리셋을 찾을 수 없습니다: $presetId"))
        return applySituationPreset(preset)
    }

    suspend fun applySituationPreset(preset: SituationPreset): Result<Unit> {
        val client = ensureConnected().getOrElse { return Result.failure(it) }
        _state.update { it.copy(isBusy = true, statusMessage = "${preset.name} 적용 중...") }
        syncCachedStateAndWidgets(busy = true, badgeOverride = "${preset.shortName} 적용...")

        return try {
            var warningNotice: String? = null
            val targetAudio = preset.toAudioSettings()
            val finalAudio: AudioSettings
            val finalMode: HeadphoneMode

            if (preset.activeSense) {
                val res = client.applyActiveSense(enabled = true, baseSettings = targetAudio)
                finalAudio = res.settings
                finalMode = res.mode
                if (res.fallbackTriggered && res.noticeKo != null) {
                    warningNotice = res.noticeKo
                    appendRuntimeNote("ActiveSense fallback on preset '${preset.name}': Error ${res.errorCode}")
                }
            } else {
                if (preset.modeHint == HeadphoneMode.QUIET || preset.modeHint == HeadphoneMode.AWARE) {
                    runCatching { client.setCurrentMode(preset.modeHint) }
                }
                val audioRes = client.setAudioSettingsSafe(targetAudio)
                finalAudio = audioRes.getOrElse { targetAudio.copy(autoCnc = false) }
                finalMode = preset.modeHint
            }

            // Apply 3-band EQ sequentially
            val eqRes = client.setEq(preset.eq)
            val finalEq = eqRes.getOrElse { preset.eq }

            // If 10-Band Precision EQ master switch is ON and situation preset has a linked 10-band preset, apply it too
            val linkedTenBandId = preset.tenBandPresetId
            val currentTenBandOn = _state.value.tenBandEnabled
            var appliedTenBandName: String? = null
            if (currentTenBandOn && !linkedTenBandId.isNullOrBlank()) {
                val targetTenBand = _state.value.tenBandPresets.firstOrNull { it.id == linkedTenBandId }
                if (targetTenBand != null) {
                    applyTenBandPreset(targetTenBand)
                    appliedTenBandName = targetTenBand.name
                }
            }

            _state.update { cur ->
                cur.copy(
                    isBusy = false,
                    audioSettings = finalAudio,
                    currentMode = finalMode,
                    eqSettings = finalEq,
                    activePresetId = preset.id,
                    activeEqPresetId = null,
                    statusMessage = if (appliedTenBandName != null) {
                        "${preset.name} 적용 (+10밴드 $appliedTenBandName)"
                    } else {
                        "${preset.name} 적용 완료"
                    },
                    warningNotice = warningNotice
                )
            }
            syncCachedStateAndWidgets(busy = false, badgeOverride = preset.shortName)
            Result.success(Unit)
        } catch (e: Exception) {
            _state.update { it.copy(isBusy = false, statusMessage = "프리셋 적용 실패: ${e.message}") }
            syncCachedStateAndWidgets(busy = false, badgeOverride = "적용 실패")
            Result.failure(e)
        }
    }

    suspend fun setAncLevel(level: Int): Result<Unit> {
        val clamped = AncBarLogic.clampAnc(level)
        val client = ensureConnected().getOrElse { return Result.failure(it) }
        val updated = _state.value.audioSettings.copy(cncLevel = clamped, autoCnc = false, ancToggle = true)
        _state.update { it.copy(isBusy = true, audioSettings = updated, activePresetId = null) }
        syncCachedStateAndWidgets(busy = true, badgeOverride = "ANC $clamped...")

        return try {
            val res = client.setAudioSettingsSafe(updated).getOrThrow()
            _state.update {
                it.copy(
                    isBusy = false,
                    audioSettings = res,
                    currentMode = if (clamped == 0) HeadphoneMode.AWARE else HeadphoneMode.CUSTOM,
                    statusMessage = AncBarLogic.formatAncBadge(res.cncLevel)
                )
            }
            syncCachedStateAndWidgets(busy = false, badgeOverride = "ANC ${res.cncLevel}")
            Result.success(Unit)
        } catch (e: Exception) {
            _state.update { it.copy(isBusy = false, statusMessage = "ANC 조절 실패: ${e.message}") }
            syncCachedStateAndWidgets(busy = false, badgeOverride = "ANC 오류")
            Result.failure(e)
        }
    }

    suspend fun setSpatialMode(spatial: SpatialMode): Result<Unit> {
        val client = ensureConnected().getOrElse { return Result.failure(it) }
        val updated = _state.value.audioSettings.copy(spatial = spatial, autoCnc = false)
        _state.update { it.copy(isBusy = true, audioSettings = updated, activePresetId = null) }
        return try {
            val res = client.setAudioSettingsSafe(updated).getOrThrow()
            _state.update {
                it.copy(
                    isBusy = false,
                    audioSettings = res,
                    statusMessage = "몰입 오디오: ${res.spatial.displayNameKo}"
                )
            }
            syncCachedStateAndWidgets(busy = false, badgeOverride = "몰입 ${res.spatial.shortLabelKo}")
            Result.success(Unit)
        } catch (e: Exception) {
            _state.update { it.copy(isBusy = false, statusMessage = "몰입 모드 실패: ${e.message}") }
            syncCachedStateAndWidgets(busy = false, badgeOverride = "오류")
            Result.failure(e)
        }
    }

    suspend fun setWindBlock(enabled: Boolean): Result<Unit> {
        val client = ensureConnected().getOrElse { return Result.failure(it) }
        val updated = _state.value.audioSettings.copy(windBlock = enabled, autoCnc = false)
        _state.update { it.copy(isBusy = true, audioSettings = updated, activePresetId = null) }
        return try {
            val res = client.setAudioSettingsSafe(updated).getOrThrow()
            _state.update {
                it.copy(
                    isBusy = false,
                    audioSettings = res,
                    statusMessage = "바람 차단: ${if (res.windBlock) "ON" else "OFF"}"
                )
            }
            syncCachedStateAndWidgets(busy = false, badgeOverride = if (res.windBlock) "바람차단 ON" else "바람차단 OFF")
            Result.success(Unit)
        } catch (e: Exception) {
            _state.update { it.copy(isBusy = false, statusMessage = "바람 차단 실패: ${e.message}") }
            syncCachedStateAndWidgets(busy = false, badgeOverride = "오류")
            Result.failure(e)
        }
    }

    suspend fun toggleActiveSense(enabled: Boolean): Result<Unit> {
        val client = ensureConnected().getOrElse { return Result.failure(it) }
        _state.update { it.copy(isBusy = true, activePresetId = null) }
        return try {
            val res = client.applyActiveSense(enabled, _state.value.audioSettings)
            if (res.fallbackTriggered && res.noticeKo != null) {
                appendRuntimeNote("ActiveSense toggle Error ${res.errorCode} -> Aware safe fallback")
            }
            _state.update {
                it.copy(
                    isBusy = false,
                    audioSettings = res.settings,
                    currentMode = res.mode,
                    statusMessage = if (enabled && !res.fallbackTriggered) "ActiveSense ON" else if (enabled) "Aware 안전 전환" else "ActiveSense OFF",
                    warningNotice = res.noticeKo
                )
            }
            syncCachedStateAndWidgets(busy = false)
            Result.success(Unit)
        } catch (e: Exception) {
            _state.update { it.copy(isBusy = false, statusMessage = "ActiveSense 오류: ${e.message}") }
            syncCachedStateAndWidgets(busy = false)
            Result.failure(e)
        }
    }

    suspend fun applyEq(eq: EqSettings, eqPresetId: String? = null): Result<Unit> {
        val clamped = eq.clamped()
        val client = ensureConnected().getOrElse { return Result.failure(it) }
        _state.update { it.copy(isBusy = true, eqSettings = clamped, activeEqPresetId = eqPresetId) }
        return try {
            val res = client.setEq(clamped).getOrThrow()
            _state.update {
                it.copy(
                    isBusy = false,
                    eqSettings = res,
                    statusMessage = "EQ 적용: ${res.formatCompact()}"
                )
            }
            syncCachedStateAndWidgets(busy = false)
            Result.success(Unit)
        } catch (e: Exception) {
            _state.update { it.copy(isBusy = false, statusMessage = "EQ 적용 실패: ${e.message}") }
            Result.failure(e)
        }
    }

    suspend fun setMultipoint(enabled: Boolean): Result<Unit> {
        val client = ensureConnected().getOrElse { return Result.failure(it) }
        return try {
            val res = client.setMultipoint(enabled).getOrThrow()
            _state.update {
                it.copy(
                    multipointEnabled = res,
                    statusMessage = "멀티포인트 ${if (res) "켜짐" else "꺼짐"}"
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            _state.update { it.copy(statusMessage = "멀티포인트 오류: ${e.message}") }
            Result.failure(e)
        }
    }

    suspend fun setSidetone(level: Int): Result<Unit> {
        val client = ensureConnected().getOrElse { return Result.failure(it) }
        return try {
            val res = client.setSidetone(level).getOrThrow()
            _state.update { it.copy(sidetone = res, statusMessage = "통화 내 목소리(Sidetone): 단계 ${res.level}") }
            Result.success(Unit)
        } catch (e: Exception) {
            _state.update { it.copy(statusMessage = "Sidetone 오류: ${e.message}") }
            Result.failure(e)
        }
    }

    suspend fun routeAudioToDevice(mac: String): Result<Unit> {
        val client = ensureConnected().getOrElse { return Result.failure(it) }
        return try {
            client.routeAudioTo(mac).getOrThrow()
            _state.update { it.copy(statusMessage = "오디오 소스 전환 요청됨") }
            Result.success(Unit)
        } catch (e: Exception) {
            _state.update { it.copy(statusMessage = "오디오 전환 오류: ${e.message}") }
            Result.failure(e)
        }
    }

    suspend fun cycleQuickTilePreset(): Result<SituationPreset> {
        val next = AncBarLogic.nextFavoritePreset(
            presets = _state.value.situationPresets,
            currentPresetId = _state.value.activePresetId
        ) ?: return Result.failure(IllegalStateException("프리셋 없음"))
        val res = applySituationPreset(next)
        return if (res.isSuccess) Result.success(next) else Result.failure(res.exceptionOrNull()!!)
    }

    // --- Preset CRUD ---

    fun upsertSituationPreset(preset: SituationPreset) {
        val updated = PresetStoreCodec.upsertSituationPreset(_state.value.situationPresets, preset)
        prefs.saveSituationPresets(updated)
        _state.update { it.copy(situationPresets = updated, statusMessage = "프리셋 저장: ${preset.name}") }
        syncCachedStateAndWidgets()
    }

    fun overwriteSituationPresetWithCurrent(presetId: String) {
        val s = _state.value
        val updated = PresetStoreCodec.overwriteSituationPresetWithCurrent(
            current = s.situationPresets,
            presetId = presetId,
            audioSettings = s.audioSettings,
            eq = s.eqSettings,
            modeHint = s.currentMode
        )
        prefs.saveSituationPresets(updated)
        val name = updated.firstOrNull { it.id == presetId }?.name ?: presetId
        _state.update {
            it.copy(
                situationPresets = updated,
                activePresetId = presetId,
                statusMessage = "현재 설정으로 '$name' 덮어쓰기 완료"
            )
        }
        syncCachedStateAndWidgets()
    }

    fun deleteSituationPreset(presetId: String) {
        val updated = PresetStoreCodec.deleteSituationPreset(_state.value.situationPresets, presetId)
        prefs.saveSituationPresets(updated)
        _state.update { it.copy(situationPresets = updated, statusMessage = "프리셋 삭제됨") }
        syncCachedStateAndWidgets()
    }

    fun restoreDefaultSituationPresets() {
        val defaults = prefs.resetSituationPresets()
        _state.update { it.copy(situationPresets = defaults, statusMessage = "상황별 프리셋 기본값 복원됨") }
        syncCachedStateAndWidgets()
    }

    fun upsertEqPreset(preset: EqPreset) {
        val updated = PresetStoreCodec.upsertEqPreset(_state.value.eqPresets, preset)
        prefs.saveEqPresets(updated)
        _state.update { it.copy(eqPresets = updated, statusMessage = "EQ 프리셋 저장: ${preset.name}") }
    }

    fun deleteEqPreset(presetId: String) {
        val updated = PresetStoreCodec.deleteEqPreset(_state.value.eqPresets, presetId)
        prefs.saveEqPresets(updated)
        _state.update { it.copy(eqPresets = updated, statusMessage = "EQ 프리셋 삭제됨") }
    }

    fun restoreDefaultEqPresets() {
        val defaults = prefs.resetEqPresets()
        _state.update { it.copy(eqPresets = defaults, statusMessage = "EQ 프리셋 기본값 복원됨") }
    }

    // --- 10-Band Precision EQ Controls & CRUD ---

    private fun pushTenBandToEngine(
        enabled: Boolean = _state.value.tenBandEnabled,
        settings: TenBandEqSettings = _state.value.tenBandSettings,
        autoPreamp: Boolean = _state.value.tenBandAutoPreamp,
        manualPreamp: Float = _state.value.tenBandManualPreampDb,
        limiter: Boolean = _state.value.tenBandLimiterEnabled
    ): EqEngineStatus {
        val status = tenBandEngine.apply(
            enabled = enabled,
            settings = settings,
            autoPreampEnabled = autoPreamp,
            manualPreampDb = manualPreamp,
            limiterEnabled = limiter
        )
        if (status is EqEngineStatus.AttachFailed) {
            appendRuntimeNote("10-Band DynamicsProcessing attach failed: ${status.reason}")
        }
        return status
    }

    fun setTenBandEnabled(enabled: Boolean) {
        prefs.setTenBandEnabled(enabled)
        val status = pushTenBandToEngine(enabled = enabled)
        _state.update {
            it.copy(
                tenBandEnabled = enabled,
                tenBandEngineStatus = status,
                statusMessage = "10밴드 정밀 EQ: ${status.shortLabelKo()}"
            )
        }
    }

    fun setTenBandAutoPreamp(enabled: Boolean) {
        prefs.setTenBandAutoPreamp(enabled)
        val status = pushTenBandToEngine(autoPreamp = enabled)
        _state.update { it.copy(tenBandAutoPreamp = enabled, tenBandEngineStatus = status) }
    }

    fun setTenBandManualPreamp(db: Float) {
        val clamped = TenBandEqSpec.clampManualPreamp(db)
        prefs.setTenBandManualPreampDb(clamped)
        val status = pushTenBandToEngine(manualPreamp = clamped)
        _state.update { it.copy(tenBandManualPreampDb = clamped, tenBandEngineStatus = status) }
    }

    fun setTenBandLimiterEnabled(enabled: Boolean) {
        prefs.setTenBandLimiterEnabled(enabled)
        val status = pushTenBandToEngine(limiter = enabled)
        _state.update { it.copy(tenBandLimiterEnabled = enabled, tenBandEngineStatus = status) }
    }

    fun setTenBandSettings(settings: TenBandEqSettings, presetId: String? = null) {
        val norm = settings.normalized()
        prefs.saveTenBandGains(norm)
        prefs.setTenBandActivePresetId(presetId)
        val status = pushTenBandToEngine(settings = norm)
        _state.update {
            it.copy(
                tenBandSettings = norm,
                activeTenBandPresetId = presetId,
                tenBandEngineStatus = status
            )
        }
    }

    fun applyTenBandPreset(preset: TenBandEqPreset) {
        val norm = preset.settings.normalized()
        prefs.saveTenBandGains(norm)
        prefs.setTenBandActivePresetId(preset.id)
        val status = pushTenBandToEngine(settings = norm)
        _state.update {
            it.copy(
                tenBandSettings = norm,
                activeTenBandPresetId = preset.id,
                tenBandEngineStatus = status,
                statusMessage = "10밴드 EQ: ${preset.name}"
            )
        }
    }

    fun resetTenBandToFlat() {
        val flatPreset = _state.value.tenBandPresets.firstOrNull { it.id == "eq10_flat" }
        setTenBandSettings(TenBandEqSettings.FLAT, presetId = flatPreset?.id)
        _state.update { it.copy(statusMessage = "10밴드 EQ 플랫 초기화") }
    }

    fun upsertTenBandPreset(preset: TenBandEqPreset) {
        val updated = TenBandPresetCodec.upsertPreset(_state.value.tenBandPresets, preset)
        prefs.saveTenBandPresets(updated)
        prefs.saveTenBandGains(preset.settings.normalized())
        prefs.setTenBandActivePresetId(preset.id)
        val status = pushTenBandToEngine(settings = preset.settings.normalized())
        _state.update {
            it.copy(
                tenBandPresets = updated,
                tenBandSettings = preset.settings.normalized(),
                activeTenBandPresetId = preset.id,
                tenBandEngineStatus = status,
                statusMessage = "10밴드 프리셋 저장: ${preset.name}"
            )
        }
    }

    fun overwriteTenBandPresetWithCurrent(presetId: String) {
        val curSettings = _state.value.tenBandSettings
        val updated = TenBandPresetCodec.overwriteWithCurrent(_state.value.tenBandPresets, presetId, curSettings)
        prefs.saveTenBandPresets(updated)
        val name = updated.firstOrNull { it.id == presetId }?.name ?: presetId
        _state.update {
            it.copy(
                tenBandPresets = updated,
                activeTenBandPresetId = presetId,
                statusMessage = "현재 10밴드 설정으로 '$name' 덮어쓰기 완료"
            )
        }
    }

    fun deleteTenBandPreset(presetId: String) {
        val updated = TenBandPresetCodec.deletePreset(_state.value.tenBandPresets, presetId)
        prefs.saveTenBandPresets(updated)
        _state.update { cur ->
            cur.copy(
                tenBandPresets = updated,
                activeTenBandPresetId = if (cur.activeTenBandPresetId == presetId) null else cur.activeTenBandPresetId,
                statusMessage = "10밴드 프리셋 삭제됨"
            )
        }
    }

    fun restoreDefaultTenBandPresets() {
        val defaults = prefs.resetTenBandPresets()
        _state.update { it.copy(tenBandPresets = defaults, statusMessage = "10밴드 EQ 프리셋 기본값 복원됨") }
    }

    // --- 1-Tap Diagnostics Logger ---

    @SuppressLint("MissingPermission")
    suspend fun runDiagnostics(): String {
        _state.update { it.copy(isRunningDiagnostics = true, statusMessage = "1탭 진단 실행 중...") }
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val (totalBonded, boseCandidates) = transportManager.summarizeBondedDevices()
        val permSnap = transportManager.getPermissionSnapshot()
        val target = transportManager.findTargetDevice(prefs.getSelectedDeviceMac())

        // Attempt fresh connection (or reuse active) and probe all BMAP blocks
        val connectRes = ensureConnected(forceReconnect = false)
        val client = connectRes.getOrNull()
        val probes = if (client != null) {
            runCatching { client.runProtocolProbe() }.getOrElse { emptyList() }
        } else {
            emptyList()
        }

        val curState = _state.value
        val activeTenBandName = curState.tenBandPresets
            .firstOrNull { it.id == curState.activeTenBandPresetId }?.name
        val tenBandDiag = TenBandEqDiagnostic(
            apiSupported = tenBandEngine.isApiSupported,
            enabled = curState.tenBandEnabled,
            activePresetName = activeTenBandName,
            autoPreampEnabled = curState.tenBandAutoPreamp,
            effectivePreampDb = curState.tenBandSettings.effectivePreampDb(
                curState.tenBandAutoPreamp,
                curState.tenBandManualPreampDb
            ),
            limiterEnabled = curState.tenBandLimiterEnabled,
            engineStatus = curState.tenBandEngineStatus.diagnosticSummary()
        )

        val report = DiagnosticReport(
            generatedAtIso = isoFormatter.format(Date()),
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidVersion = Build.VERSION.RELEASE,
            apiLevel = Build.VERSION.SDK_INT,
            grantedPermissions = permSnap,
            totalBondedCount = totalBonded,
            boseCandidates = boseCandidates,
            selectedDeviceName = runCatching { target?.name }.getOrNull() ?: _state.value.deviceName,
            selectedDeviceMac = target?.address ?: _state.value.selectedDeviceMac,
            linkPolicy = prefs.getLinkPolicy(),
            activeTransport = activeTransport?.kind ?: TransportKind.NONE,
            connectionTraces = lastConnectionTraces,
            probeResults = probes,
            notes = _state.value.runtimeNotes + listOfNotNull(connectRes.exceptionOrNull()?.message),
            tenBandEqDiag = tenBandDiag
        )

        val formatted = DiagnosticFormatter.formatMasked(report)
        _state.update {
            it.copy(
                isRunningDiagnostics = false,
                lastDiagnosticReport = formatted,
                statusMessage = "진단 완료 (${probes.size}개 블록 프로브)"
            )
        }
        return formatted
    }

    companion object {
        @Volatile
        private var instance: BoseControllerRepository? = null

        fun getInstance(context: Context): BoseControllerRepository =
            instance ?: synchronized(this) {
                instance ?: BoseControllerRepository(context.applicationContext).also { instance = it }
            }
    }
}
