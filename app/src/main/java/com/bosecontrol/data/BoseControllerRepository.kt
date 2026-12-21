package com.bosecontrol.data

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable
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

@Immutable
data class BondedDeviceItem(
    val name: String,
    val mac: String,
    val isBoseCandidate: Boolean
)

@Immutable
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
    private val connectMutex = Mutex()

    // Latest-Wins coalescers so rapid taps/drags cancel superseded commands and only send the latest value
    private val controlCoalescer = LatestWinsCoalescer<Unit>(scope)
    private val eqCoalescer = LatestWinsCoalescer<EqSettings>(scope)
    private val widgetSyncCoalescer = LatestWinsCoalescer<Pair<Boolean, String?>>(scope)
    private val tenBandPersistCoalescer = LatestWinsCoalescer<TenBandEqSettings>(scope)

    @Volatile
    private var activeTransport: BmapTransport? = null

    @Volatile
    private var activeClient: BmapClient? = null

    // Confirmed hardware state for Diff-Only BMAP packet minimization
    @Volatile
    private var confirmedAudio: AudioSettings? = null
    @Volatile
    private var confirmedEq: EqSettings? = null
    @Volatile
    private var confirmedMode: HeadphoneMode? = null

    private var unsolicitedJob: Job? = null
    private var warmupJob: Job? = null
    private var lastConnectionTraces: List<ConnectionAttemptTrace> = emptyList()

    private val _state = MutableStateFlow(buildInitialState())
    val state: StateFlow<HeadphoneUiState> = _state.asStateFlow()

    init {
        // Hydrate SharedPreferences JSON & restore DynamicsProcessing asynchronously off the main thread
        scope.launch {
            val presets = prefs.loadSituationPresets()
            val eqPresets = prefs.loadEqPresets()
            val tenBandPresets = prefs.loadTenBandPresets()
            val tenBandGains = prefs.loadTenBandGains()
            val tenBandOn = prefs.isTenBandEnabled()
            val autoPreamp = prefs.isTenBandAutoPreamp()
            val manualPreamp = prefs.getTenBandManualPreampDb()
            val limiter = prefs.isTenBandLimiterEnabled()

            val engineStatus = if (tenBandOn) {
                tenBandEngine.apply(
                    enabled = true,
                    settings = tenBandGains,
                    autoPreampEnabled = autoPreamp,
                    manualPreampDb = manualPreamp,
                    limiterEnabled = limiter
                )
            } else {
                tenBandEngine.status.value
            }

            _state.update { cur ->
                cur.copy(
                    situationPresets = presets,
                    eqPresets = eqPresets,
                    tenBandPresets = tenBandPresets,
                    tenBandSettings = tenBandGains,
                    tenBandEnabled = tenBandOn,
                    tenBandAutoPreamp = autoPreamp,
                    tenBandManualPreampDb = manualPreamp,
                    tenBandLimiterEnabled = limiter,
                    activeTenBandPresetId = prefs.getTenBandActivePresetId(),
                    tenBandEngineStatus = engineStatus
                )
            }
        }
    }

    private fun buildInitialState(): HeadphoneUiState {
        // Fast primitive-only SharedPreferences reads so app cold start never blocks Main Thread on JSON parsing
        val cached = prefs.loadCachedState()
        val lastEq = prefs.loadLastEq()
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
            activePresetId = cached.activePresetId,
            statusMessage = cached.statusBadge,
            tenBandEngineStatus = tenBandEngine.status.value
        )
    }

    /**
     * Non-blocking IO refresh of bonded devices (never runs Bluetooth IPC on Main Thread).
     */
    @SuppressLint("MissingPermission")
    fun refreshBondedDevices() {
        scope.launch {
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
    }

    /**
     * Background foreground-resume warm-up: refreshes bonded devices off Main Thread and
     * quietly pre-connects an idle session if a Bose headphone is bonded and Bluetooth is on.
     */
    fun warmUpInBackground() {
        refreshBondedDevices()
        if (activeTransport?.isConnected == true) return
        if (!transportManager.hasBluetoothPermissions()) return
        if (warmupJob?.isActive == true) return

        warmupJob = scope.launch {
            val target = transportManager.findTargetDevice(prefs.getSelectedDeviceMac()) ?: return@launch
            if (transportManager.isClassicAudioConnectedToThisDevice(target)) {
                ensureConnected(forceReconnect = false, fetchSnapshotImmediately = true)
            }
        }
    }

    fun setLinkPolicy(policy: LinkPolicy) {
        _state.update { it.copy(linkPolicy = policy, statusMessage = "연결 방식: ${policy.labelKo}") }
        scope.launch { prefs.setLinkPolicy(policy) }
    }

    fun selectDeviceMac(mac: String?) {
        _state.update { it.copy(selectedDeviceMac = mac) }
        scope.launch { prefs.setSelectedDeviceMac(mac) }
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

    private fun syncCachedStateAndWidgetsAsync(
        busy: Boolean = false,
        badgeOverride: String? = null,
        debounceMs: Long = 60L
    ) {
        widgetSyncCoalescer.submit(busy to badgeOverride, debounceMs = debounceMs) { (b, badge) ->
            syncCachedStateAndWidgetsNow(b, badge)
        }
    }

    private fun syncCachedStateAndWidgetsNow(busy: Boolean = false, badgeOverride: String? = null) {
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

    /**
     * Ensures an active BMAP connection (reusing keep-alive transport when connected).
     * When [fetchSnapshotImmediately] is false (control actions like ANC/Preset tap), returns immediately
     * after transport connect so the user's command executes first without waiting for 11 snapshot queries;
     * the snapshot hydrates asynchronously in the background right after.
     */
    @SuppressLint("MissingPermission")
    suspend fun ensureConnected(
        forceReconnect: Boolean = false,
        fetchSnapshotImmediately: Boolean = true
    ): Result<BmapClient> = connectMutex.withLock {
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
                syncCachedStateAndWidgetsAsync(badgeOverride = "기기 없음")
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
            syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = "연결 실패")
            return@withLock Result.failure(IllegalStateException(errMsg))
        }

        val client = BmapClient(transport)
        activeTransport = transport
        activeClient = client
        startUnsolicitedListener(client)

        _state.update { cur ->
            cur.copy(
                connected = true,
                isConnecting = false,
                transportKind = transport.kind,
                deviceName = targetName,
                statusMessage = "${transport.kind.label} 연결됨"
            )
        }

        if (fetchSnapshotImmediately) {
            hydrateSnapshot(client, targetName)
        } else {
            // Defer non-urgent metadata queries so user control command runs first with minimum latency
            scope.launch {
                delay(220L)
                if (activeClient === client) {
                    hydrateSnapshot(client, targetName)
                }
            }
        }
        Result.success(client)
    }

    private suspend fun hydrateSnapshot(client: BmapClient, fallbackName: String) {
        val snapshot = runCatching { client.fetchFullSnapshot() }.getOrNull() ?: return
        confirmedAudio = snapshot.audioSettings
        confirmedEq = snapshot.eqSettings
        confirmedMode = snapshot.currentMode
        _state.update { cur ->
            cur.copy(
                deviceName = snapshot.productName?.takeIf { it.isNotBlank() } ?: fallbackName,
                firmwareVersion = snapshot.firmwareVersion ?: cur.firmwareVersion,
                batteryPercent = snapshot.battery?.percent ?: cur.batteryPercent,
                isCharging = snapshot.isCharging ?: cur.isCharging,
                currentMode = snapshot.currentMode,
                audioSettings = snapshot.audioSettings,
                eqSettings = snapshot.eqSettings,
                multipointEnabled = snapshot.multipointEnabled ?: cur.multipointEnabled,
                sidetone = snapshot.sidetone ?: cur.sidetone,
                pairedDevices = snapshot.pairedDevices,
                activeSource = snapshot.activeSource ?: cur.activeSource
            )
        }
        syncCachedStateAndWidgetsAsync(busy = false)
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
                    confirmedAudio = settings
                    _state.update { it.copy(audioSettings = settings) }
                    changed = true
                }
            }
            pkt.fblock == BmapFblocks.AUDIO_CONTROL_FBLOCK && pkt.func == BmapFblocks.CURRENT_MODE_FUNC -> {
                QcUltra2Codec.parseCurrentMode(pkt.payload)?.let { mode ->
                    confirmedMode = mode
                    _state.update { it.copy(currentMode = mode) }
                    changed = true
                }
            }
            pkt.fblock == BmapFblocks.SETTINGS_FBLOCK && pkt.func == BmapFblocks.EQ_FUNC -> {
                QcUltra2Codec.parseEqSettings(pkt.payload)?.let { eq ->
                    confirmedEq = eq
                    _state.update { it.copy(eqSettings = eq) }
                    changed = true
                }
            }
        }
        if (changed) {
            syncCachedStateAndWidgetsAsync()
        }
    }

    suspend fun disconnect() = connectMutex.withLock {
        controlCoalescer.cancelPending()
        eqCoalescer.cancelPending()
        disconnectLocked()
        _state.update {
            it.copy(
                connected = false,
                isConnecting = false,
                transportKind = TransportKind.NONE,
                statusMessage = "연결 해제됨"
            )
        }
        syncCachedStateAndWidgetsAsync(badgeOverride = "미연결")
    }

    private suspend fun disconnectLocked() {
        unsolicitedJob?.cancel()
        unsolicitedJob = null
        activeClient = null
        confirmedAudio = null
        confirmedEq = null
        confirmedMode = null
        val t = activeTransport
        activeTransport = null
        if (t != null) {
            runCatching { t.close() }
        }
    }

    suspend fun refreshStatus(): Result<Unit> {
        val client = ensureConnected(forceReconnect = false, fetchSnapshotImmediately = false).getOrElse {
            return Result.failure(it)
        }
        _state.update { it.copy(isBusy = true, statusMessage = "상태 새로고침 중...") }
        return try {
            val snap = client.fetchFullSnapshot()
            confirmedAudio = snap.audioSettings
            confirmedEq = snap.eqSettings
            confirmedMode = snap.currentMode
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
            syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = "동기화 완료")
            Result.success(Unit)
        } catch (e: Exception) {
            _state.update { it.copy(isBusy = false, statusMessage = "새로고침 오류: ${e.message}") }
            syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = "오류")
            Result.failure(e)
        }
    }

    // --- 0ms Optimistic + Latest-Wins Coalesced UI Entrypoints ---

    fun submitSituationPreset(preset: SituationPreset, onFailure: (String) -> Unit = {}) {
        val prev = _state.value
        val targetAudio = preset.toAudioSettings()

        // 0ms Optimistic UI + immediate linked 10-band DSP application
        val linkedTenBand = if (prev.tenBandEnabled && !preset.tenBandPresetId.isNullOrBlank()) {
            prev.tenBandPresets.firstOrNull { it.id == preset.tenBandPresetId }
        } else null
        if (linkedTenBand != null) {
            applyTenBandPreset(linkedTenBand)
        }

        _state.update { cur ->
            cur.copy(
                audioSettings = targetAudio,
                currentMode = preset.modeHint,
                eqSettings = preset.eq,
                activePresetId = preset.id,
                activeEqPresetId = null,
                statusMessage = if (linkedTenBand != null) "${preset.name} (+10밴드 ${linkedTenBand.name})" else preset.name
            )
        }
        syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = preset.shortName)

        controlCoalescer.submit(Unit) {
            val res = executeSituationPresetBmap(preset, prev)
            if (res.isFailure) {
                val msg = res.exceptionOrNull()?.message ?: "전송 실패"
                onFailure(msg)
            }
        }
    }

    fun submitAncLevel(level: Int, debounceMs: Long = 0L, onFailure: (String) -> Unit = {}) {
        val clamped = AncBarLogic.clampAnc(level)
        val prev = _state.value
        val targetAudio = prev.audioSettings.copy(cncLevel = clamped, autoCnc = false, ancToggle = true)

        // 0ms Optimistic UI update
        _state.update { cur ->
            cur.copy(
                audioSettings = targetAudio,
                currentMode = if (clamped == 0) HeadphoneMode.AWARE else HeadphoneMode.CUSTOM,
                activePresetId = null,
                statusMessage = AncBarLogic.formatAncBadge(clamped)
            )
        }
        syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = "ANC $clamped")

        controlCoalescer.submit(Unit, debounceMs = debounceMs) {
            val res = executeAncLevelBmap(clamped, targetAudio, prev)
            if (res.isFailure) {
                onFailure(res.exceptionOrNull()?.message ?: "ANC 조절 실패")
            }
        }
    }

    fun submitSpatialMode(spatial: SpatialMode, onFailure: (String) -> Unit = {}) {
        val prev = _state.value
        val targetAudio = prev.audioSettings.copy(spatial = spatial, autoCnc = false)

        _state.update { cur ->
            cur.copy(
                audioSettings = targetAudio,
                activePresetId = null,
                statusMessage = "몰입 오디오: ${spatial.displayNameKo}"
            )
        }
        syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = "몰입 ${spatial.shortLabelKo}")

        controlCoalescer.submit(Unit) {
            val res = executeAudioSettingsBmap(targetAudio, prev, "몰입 오디오: ${spatial.displayNameKo}")
            if (res.isFailure) onFailure(res.exceptionOrNull()?.message ?: "몰입 모드 실패")
        }
    }

    fun submitWindBlock(enabled: Boolean, onFailure: (String) -> Unit = {}) {
        val prev = _state.value
        val targetAudio = prev.audioSettings.copy(windBlock = enabled, autoCnc = false)

        _state.update { cur ->
            cur.copy(
                audioSettings = targetAudio,
                activePresetId = null,
                statusMessage = "바람 차단: ${if (enabled) "ON" else "OFF"}"
            )
        }
        syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = if (enabled) "바람 ON" else "바람 OFF")

        controlCoalescer.submit(Unit) {
            val res = executeAudioSettingsBmap(targetAudio, prev, "바람 차단: ${if (enabled) "ON" else "OFF"}")
            if (res.isFailure) onFailure(res.exceptionOrNull()?.message ?: "바람 차단 실패")
        }
    }

    fun submitActiveSense(enabled: Boolean, onFailure: (String) -> Unit = {}) {
        val prev = _state.value
        val targetAudio = prev.audioSettings.copy(
            cncLevel = if (enabled) 0 else prev.audioSettings.cncLevel,
            autoCnc = enabled
        )
        _state.update { cur ->
            cur.copy(
                audioSettings = targetAudio,
                currentMode = if (enabled) HeadphoneMode.AWARE else cur.currentMode,
                activePresetId = null
            )
        }

        controlCoalescer.submit(Unit) {
            val res = toggleActiveSense(enabled)
            if (res.isFailure) {
                rollbackAudio(prev, "ActiveSense 오류: ${res.exceptionOrNull()?.message}")
                onFailure(res.exceptionOrNull()?.message ?: "ActiveSense 오류")
            }
        }
    }

    fun submitEq(eq: EqSettings, eqPresetId: String? = null, debounceMs: Long = 0L, onFailure: (String) -> Unit = {}) {
        val clamped = eq.clamped()
        val prev = _state.value

        // 0ms Optimistic UI update
        _state.update { cur ->
            cur.copy(
                eqSettings = clamped,
                activeEqPresetId = eqPresetId,
                statusMessage = "EQ: ${clamped.formatCompact()}"
            )
        }

        eqCoalescer.submit(clamped, debounceMs = debounceMs) { target ->
            val res = executeDiffEqBmap(target, prev)
            if (res.isFailure) {
                onFailure(res.exceptionOrNull()?.message ?: "EQ 적용 실패")
            }
        }
    }

    // --- Suspend BMAP Executions (used by both UI coalescers & BoseActionService widgets/tile) ---

    suspend fun applySituationPreset(presetId: String): Result<Unit> {
        val preset = _state.value.situationPresets.firstOrNull { it.id == presetId }
            ?: return Result.failure(IllegalArgumentException("프리셋을 찾을 수 없습니다: $presetId"))
        return applySituationPreset(preset)
    }

    suspend fun applySituationPreset(preset: SituationPreset): Result<Unit> {
        val prev = _state.value
        val linkedTenBand = if (prev.tenBandEnabled && !preset.tenBandPresetId.isNullOrBlank()) {
            prev.tenBandPresets.firstOrNull { it.id == preset.tenBandPresetId }
        } else null
        if (linkedTenBand != null) {
            applyTenBandPreset(linkedTenBand)
        }
        _state.update { cur ->
            cur.copy(
                audioSettings = preset.toAudioSettings(),
                currentMode = preset.modeHint,
                eqSettings = preset.eq,
                activePresetId = preset.id,
                activeEqPresetId = null
            )
        }
        val res = executeSituationPresetBmap(preset, prev)
        syncCachedStateAndWidgetsNow(busy = false, badgeOverride = if (res.isSuccess) preset.shortName else "적용 실패")
        return res
    }

    private suspend fun executeSituationPresetBmap(preset: SituationPreset, rollbackSnap: HeadphoneUiState): Result<Unit> {
        val client = ensureConnected(fetchSnapshotImmediately = false).getOrElse {
            rollbackAll(rollbackSnap, it.message ?: "연결 실패")
            return Result.failure(it)
        }

        return try {
            var warningNotice: String? = null
            val targetAudio = preset.toAudioSettings()
            val finalAudio: AudioSettings
            val finalMode: HeadphoneMode

            if (preset.activeSense) {
                val res = client.applyActiveSense(enabled = true, baseSettings = targetAudio)
                finalAudio = res.settings
                finalMode = res.mode
                confirmedAudio = finalAudio
                confirmedMode = finalMode
                if (res.fallbackTriggered && res.noticeKo != null) {
                    warningNotice = res.noticeKo
                    appendRuntimeNote("ActiveSense fallback on preset '${preset.name}': Error ${res.errorCode}")
                }
            } else {
                if (DiffWritePlanner.shouldWriteModeHint(confirmedMode, preset.modeHint)) {
                    runCatching { client.setCurrentMode(preset.modeHint) }
                    confirmedMode = preset.modeHint
                }
                if (DiffWritePlanner.shouldWriteAudioSettings(confirmedAudio, targetAudio)) {
                    val audioRes = client.setAudioSettingsSafe(targetAudio)
                    finalAudio = audioRes.getOrElse { targetAudio.copy(autoCnc = false) }
                    confirmedAudio = finalAudio
                } else {
                    finalAudio = targetAudio.copy(autoCnc = false)
                }
                finalMode = preset.modeHint
            }

            // Diff-only 3-band EQ writes (0..3 packets instead of always 3!)
            val diffBands = DiffWritePlanner.planEqBandsToWrite(confirmedEq, preset.eq)
            val eqRes = client.setEqBands(diffBands, preset.eq)
            val finalEq = eqRes.getOrElse { preset.eq }
            if (eqRes.isSuccess) {
                confirmedEq = finalEq
            }

            _state.update { cur ->
                cur.copy(
                    isBusy = false,
                    audioSettings = finalAudio,
                    currentMode = finalMode,
                    eqSettings = finalEq,
                    activePresetId = preset.id,
                    activeEqPresetId = null,
                    warningNotice = warningNotice
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            rollbackAll(rollbackSnap, "프리셋 적용 실패: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun setAncLevel(level: Int): Result<Unit> {
        val clamped = AncBarLogic.clampAnc(level)
        val prev = _state.value
        val target = prev.audioSettings.copy(cncLevel = clamped, autoCnc = false, ancToggle = true)
        _state.update { it.copy(audioSettings = target, activePresetId = null) }
        val res = executeAncLevelBmap(clamped, target, prev)
        syncCachedStateAndWidgetsNow(busy = false, badgeOverride = if (res.isSuccess) "ANC $clamped" else "ANC 오류")
        return res
    }

    private suspend fun executeAncLevelBmap(
        clamped: Int,
        target: AudioSettings,
        rollbackSnap: HeadphoneUiState
    ): Result<Unit> {
        val client = ensureConnected(fetchSnapshotImmediately = false).getOrElse {
            rollbackAudio(rollbackSnap, it.message ?: "연결 실패")
            return Result.failure(it)
        }
        return try {
            val res = if (DiffWritePlanner.shouldWriteAudioSettings(confirmedAudio, target)) {
                client.setAudioSettingsSafe(target).getOrThrow().also { confirmedAudio = it }
            } else {
                target
            }
            _state.update {
                it.copy(
                    isBusy = false,
                    audioSettings = res,
                    currentMode = if (clamped == 0) HeadphoneMode.AWARE else HeadphoneMode.CUSTOM,
                    statusMessage = AncBarLogic.formatAncBadge(res.cncLevel)
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            rollbackAudio(rollbackSnap, "ANC 조절 실패: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun setSpatialMode(spatial: SpatialMode): Result<Unit> {
        val prev = _state.value
        val target = prev.audioSettings.copy(spatial = spatial, autoCnc = false)
        _state.update { it.copy(audioSettings = target, activePresetId = null) }
        val res = executeAudioSettingsBmap(target, prev, "몰입 오디오: ${spatial.displayNameKo}")
        syncCachedStateAndWidgetsNow(busy = false, badgeOverride = if (res.isSuccess) "몰입 ${spatial.shortLabelKo}" else "오류")
        return res
    }

    suspend fun setWindBlock(enabled: Boolean): Result<Unit> {
        val prev = _state.value
        val target = prev.audioSettings.copy(windBlock = enabled, autoCnc = false)
        _state.update { it.copy(audioSettings = target, activePresetId = null) }
        val res = executeAudioSettingsBmap(target, prev, "바람 차단: ${if (enabled) "ON" else "OFF"}")
        syncCachedStateAndWidgetsNow(busy = false, badgeOverride = if (res.isSuccess) (if (enabled) "바람 ON" else "바람 OFF") else "오류")
        return res
    }

    private suspend fun executeAudioSettingsBmap(
        target: AudioSettings,
        rollbackSnap: HeadphoneUiState,
        successStatus: String
    ): Result<Unit> {
        val client = ensureConnected(fetchSnapshotImmediately = false).getOrElse {
            rollbackAudio(rollbackSnap, it.message ?: "연결 실패")
            return Result.failure(it)
        }
        return try {
            val res = if (DiffWritePlanner.shouldWriteAudioSettings(confirmedAudio, target)) {
                client.setAudioSettingsSafe(target).getOrThrow().also { confirmedAudio = it }
            } else {
                target
            }
            _state.update { it.copy(isBusy = false, audioSettings = res, statusMessage = successStatus) }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            rollbackAudio(rollbackSnap, "설정 적용 실패: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun toggleActiveSense(enabled: Boolean): Result<Unit> {
        val client = ensureConnected(fetchSnapshotImmediately = false).getOrElse { return Result.failure(it) }
        return try {
            val res = client.applyActiveSense(enabled, _state.value.audioSettings)
            confirmedAudio = res.settings
            confirmedMode = res.mode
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
            syncCachedStateAndWidgetsAsync(busy = false)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(isBusy = false, statusMessage = "ActiveSense 오류: ${e.message}") }
            Result.failure(e)
        }
    }

    suspend fun applyEq(eq: EqSettings, eqPresetId: String? = null): Result<Unit> {
        val prev = _state.value
        val clamped = eq.clamped()
        _state.update { it.copy(eqSettings = clamped, activeEqPresetId = eqPresetId) }
        return executeDiffEqBmap(clamped, prev)
    }

    private suspend fun executeDiffEqBmap(clamped: EqSettings, rollbackSnap: HeadphoneUiState): Result<Unit> {
        val client = ensureConnected(fetchSnapshotImmediately = false).getOrElse {
            rollbackEq(rollbackSnap, it.message ?: "연결 실패")
            return Result.failure(it)
        }
        return try {
            val diffBands = DiffWritePlanner.planEqBandsToWrite(confirmedEq, clamped)
            val res = client.setEqBands(diffBands, clamped).getOrThrow()
            confirmedEq = res
            _state.update { it.copy(isBusy = false, eqSettings = res, statusMessage = "EQ 적용: ${res.formatCompact()}") }
            syncCachedStateAndWidgetsAsync(busy = false)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            rollbackEq(rollbackSnap, "EQ 적용 실패: ${e.message}")
            Result.failure(e)
        }
    }

    private fun rollbackAll(prev: HeadphoneUiState, errorMsg: String) {
        _state.update { cur ->
            cur.copy(
                isBusy = false,
                audioSettings = prev.audioSettings,
                currentMode = prev.currentMode,
                eqSettings = prev.eqSettings,
                activePresetId = prev.activePresetId,
                activeEqPresetId = prev.activeEqPresetId,
                statusMessage = errorMsg
            )
        }
        syncCachedStateAndWidgetsAsync(busy = false)
    }

    private fun rollbackAudio(prev: HeadphoneUiState, errorMsg: String) {
        _state.update { cur ->
            cur.copy(
                isBusy = false,
                audioSettings = prev.audioSettings,
                currentMode = prev.currentMode,
                activePresetId = prev.activePresetId,
                statusMessage = errorMsg
            )
        }
        syncCachedStateAndWidgetsAsync(busy = false)
    }

    private fun rollbackEq(prev: HeadphoneUiState, errorMsg: String) {
        _state.update { cur ->
            cur.copy(
                isBusy = false,
                eqSettings = prev.eqSettings,
                activeEqPresetId = prev.activeEqPresetId,
                statusMessage = errorMsg
            )
        }
    }

    suspend fun setMultipoint(enabled: Boolean): Result<Unit> {
        val prev = _state.value.multipointEnabled
        _state.update { it.copy(multipointEnabled = enabled) }
        val client = ensureConnected(fetchSnapshotImmediately = false).getOrElse {
            _state.update { cur -> cur.copy(multipointEnabled = prev, statusMessage = it.message) }
            return Result.failure(it)
        }
        return try {
            val res = client.setMultipoint(enabled).getOrThrow()
            _state.update { it.copy(multipointEnabled = res, statusMessage = "멀티포인트 ${if (res) "켜짐" else "꺼짐"}") }
            Result.success(Unit)
        } catch (e: Exception) {
            _state.update { it.copy(multipointEnabled = prev, statusMessage = "멀티포인트 오류: ${e.message}") }
            Result.failure(e)
        }
    }

    suspend fun setSidetone(level: Int): Result<Unit> {
        val prev = _state.value.sidetone
        _state.update { it.copy(sidetone = SidetoneState(1, level)) }
        val client = ensureConnected(fetchSnapshotImmediately = false).getOrElse {
            _state.update { cur -> cur.copy(sidetone = prev, statusMessage = it.message) }
            return Result.failure(it)
        }
        return try {
            val res = client.setSidetone(level).getOrThrow()
            _state.update { it.copy(sidetone = res, statusMessage = "통화 내 목소리(Sidetone): 단계 ${res.level}") }
            Result.success(Unit)
        } catch (e: Exception) {
            _state.update { it.copy(sidetone = prev, statusMessage = "Sidetone 오류: ${e.message}") }
            Result.failure(e)
        }
    }

    suspend fun routeAudioToDevice(mac: String): Result<Unit> {
        val client = ensureConnected(fetchSnapshotImmediately = false).getOrElse { return Result.failure(it) }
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

    // --- Preset CRUD (offloaded SharedPreferences IO) ---

    fun upsertSituationPreset(preset: SituationPreset) {
        val updated = PresetStoreCodec.upsertSituationPreset(_state.value.situationPresets, preset)
        _state.update { it.copy(situationPresets = updated, statusMessage = "프리셋 저장: ${preset.name}") }
        scope.launch { prefs.saveSituationPresets(updated) }
        syncCachedStateAndWidgetsAsync()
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
        val name = updated.firstOrNull { it.id == presetId }?.name ?: presetId
        _state.update {
            it.copy(
                situationPresets = updated,
                activePresetId = presetId,
                statusMessage = "현재 설정으로 '$name' 덮어쓰기 완료"
            )
        }
        scope.launch { prefs.saveSituationPresets(updated) }
        syncCachedStateAndWidgetsAsync()
    }

    fun deleteSituationPreset(presetId: String) {
        val updated = PresetStoreCodec.deleteSituationPreset(_state.value.situationPresets, presetId)
        _state.update { it.copy(situationPresets = updated, statusMessage = "프리셋 삭제됨") }
        scope.launch { prefs.saveSituationPresets(updated) }
        syncCachedStateAndWidgetsAsync()
    }

    fun restoreDefaultSituationPresets() {
        val defaults = com.bosecontrol.bmap.preset.BuiltInPresets.defaultSituationPresets
        _state.update { it.copy(situationPresets = defaults, statusMessage = "상황별 프리셋 기본값 복원됨") }
        scope.launch { prefs.resetSituationPresets() }
        syncCachedStateAndWidgetsAsync()
    }

    fun upsertEqPreset(preset: EqPreset) {
        val updated = PresetStoreCodec.upsertEqPreset(_state.value.eqPresets, preset)
        _state.update { it.copy(eqPresets = updated, statusMessage = "EQ 프리셋 저장: ${preset.name}") }
        scope.launch { prefs.saveEqPresets(updated) }
    }

    fun deleteEqPreset(presetId: String) {
        val updated = PresetStoreCodec.deleteEqPreset(_state.value.eqPresets, presetId)
        _state.update { it.copy(eqPresets = updated, statusMessage = "EQ 프리셋 삭제됨") }
        scope.launch { prefs.saveEqPresets(updated) }
    }

    fun restoreDefaultEqPresets() {
        val defaults = com.bosecontrol.bmap.preset.BuiltInPresets.defaultEqPresets
        _state.update { it.copy(eqPresets = defaults, statusMessage = "EQ 프리셋 기본값 복원됨") }
        scope.launch { prefs.resetEqPresets() }
    }

    // --- 10-Band Precision EQ Controls & Incremental Live DSP Updates ---

    private fun pushTenBandFullAsync(
        enabled: Boolean,
        settings: TenBandEqSettings,
        autoPreamp: Boolean,
        manualPreamp: Float,
        limiter: Boolean,
        updateStatusMsg: Boolean = false
    ) {
        scope.launch {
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
            _state.update { cur ->
                cur.copy(
                    tenBandEngineStatus = status,
                    statusMessage = if (updateStatusMsg) "10밴드 정밀 EQ: ${status.shortLabelKo()}" else cur.statusMessage
                )
            }
        }
    }

    fun setTenBandEnabled(enabled: Boolean) {
        val s = _state.value
        _state.update { it.copy(tenBandEnabled = enabled) }
        scope.launch { prefs.setTenBandEnabled(enabled) }
        pushTenBandFullAsync(
            enabled = enabled,
            settings = s.tenBandSettings,
            autoPreamp = s.tenBandAutoPreamp,
            manualPreamp = s.tenBandManualPreampDb,
            limiter = s.tenBandLimiterEnabled,
            updateStatusMsg = true
        )
    }

    fun setTenBandAutoPreamp(enabled: Boolean) {
        val s = _state.value
        _state.update { it.copy(tenBandAutoPreamp = enabled) }
        scope.launch { prefs.setTenBandAutoPreamp(enabled) }
        pushTenBandFullAsync(s.tenBandEnabled, s.tenBandSettings, enabled, s.tenBandManualPreampDb, s.tenBandLimiterEnabled)
    }

    fun setTenBandManualPreamp(db: Float) {
        val clamped = TenBandEqSpec.clampManualPreamp(db)
        val s = _state.value
        _state.update { it.copy(tenBandManualPreampDb = clamped) }
        scope.launch { prefs.setTenBandManualPreampDb(clamped) }
        pushTenBandFullAsync(s.tenBandEnabled, s.tenBandSettings, s.tenBandAutoPreamp, clamped, s.tenBandLimiterEnabled)
    }

    fun setTenBandLimiterEnabled(enabled: Boolean) {
        val s = _state.value
        _state.update { it.copy(tenBandLimiterEnabled = enabled) }
        scope.launch { prefs.setTenBandLimiterEnabled(enabled) }
        pushTenBandFullAsync(s.tenBandEnabled, s.tenBandSettings, s.tenBandAutoPreamp, s.tenBandManualPreampDb, enabled)
    }

    /**
     * Incremental 1-band update for zero-lag live fader dragging:
     * updates UI at 0ms, pushes only the single changed band + preamp to DynamicsProcessing on IO,
     * and debounces SharedPreferences JSON writes by 150ms.
     */
    fun updateTenBandSingleBand(bandIndex: Int, gainDb: Float) {
        val snapped = TenBandEqSpec.roundToHalfDb(gainDb)
        val cur = _state.value
        if (cur.tenBandSettings.gainsDb.getOrNull(bandIndex) == snapped) return

        val next = cur.tenBandSettings.withBand(bandIndex, snapped)
        _state.update { it.copy(tenBandSettings = next, activeTenBandPresetId = null) }

        scope.launch {
            val status = tenBandEngine.updateSingleBand(
                enabled = cur.tenBandEnabled,
                bandIndex = bandIndex,
                gainDb = snapped,
                fullSettings = next,
                autoPreampEnabled = cur.tenBandAutoPreamp,
                manualPreampDb = cur.tenBandManualPreampDb,
                limiterEnabled = cur.tenBandLimiterEnabled
            )
            if (status != _state.value.tenBandEngineStatus) {
                _state.update { it.copy(tenBandEngineStatus = status) }
            }
        }
        tenBandPersistCoalescer.submit(next, debounceMs = 150L) { toSave ->
            prefs.saveTenBandGains(toSave)
            prefs.setTenBandActivePresetId(null)
        }
    }

    fun setTenBandSettings(settings: TenBandEqSettings, presetId: String? = null) {
        val norm = settings.normalized()
        val s = _state.value
        _state.update { it.copy(tenBandSettings = norm, activeTenBandPresetId = presetId) }
        pushTenBandFullAsync(s.tenBandEnabled, norm, s.tenBandAutoPreamp, s.tenBandManualPreampDb, s.tenBandLimiterEnabled)
        tenBandPersistCoalescer.submit(norm, debounceMs = 80L) { toSave ->
            prefs.saveTenBandGains(toSave)
            prefs.setTenBandActivePresetId(presetId)
        }
    }

    fun applyTenBandPreset(preset: TenBandEqPreset) {
        val norm = preset.settings.normalized()
        val s = _state.value
        _state.update {
            it.copy(
                tenBandSettings = norm,
                activeTenBandPresetId = preset.id,
                statusMessage = "10밴드 EQ: ${preset.name}"
            )
        }
        pushTenBandFullAsync(s.tenBandEnabled, norm, s.tenBandAutoPreamp, s.tenBandManualPreampDb, s.tenBandLimiterEnabled)
        scope.launch {
            prefs.saveTenBandGains(norm)
            prefs.setTenBandActivePresetId(preset.id)
        }
    }

    fun resetTenBandToFlat() {
        val flatPreset = _state.value.tenBandPresets.firstOrNull { it.id == "eq10_flat" }
        setTenBandSettings(TenBandEqSettings.FLAT, presetId = flatPreset?.id)
        _state.update { it.copy(statusMessage = "10밴드 EQ 플랫 초기화") }
    }

    fun upsertTenBandPreset(preset: TenBandEqPreset) {
        val norm = preset.settings.normalized()
        val updated = TenBandPresetCodec.upsertPreset(_state.value.tenBandPresets, preset)
        val s = _state.value
        _state.update {
            it.copy(
                tenBandPresets = updated,
                tenBandSettings = norm,
                activeTenBandPresetId = preset.id,
                statusMessage = "10밴드 프리셋 저장: ${preset.name}"
            )
        }
        pushTenBandFullAsync(s.tenBandEnabled, norm, s.tenBandAutoPreamp, s.tenBandManualPreampDb, s.tenBandLimiterEnabled)
        scope.launch {
            prefs.saveTenBandPresets(updated)
            prefs.saveTenBandGains(norm)
            prefs.setTenBandActivePresetId(preset.id)
        }
    }

    fun overwriteTenBandPresetWithCurrent(presetId: String) {
        val curSettings = _state.value.tenBandSettings
        val updated = TenBandPresetCodec.overwriteWithCurrent(_state.value.tenBandPresets, presetId, curSettings)
        val name = updated.firstOrNull { it.id == presetId }?.name ?: presetId
        _state.update {
            it.copy(
                tenBandPresets = updated,
                activeTenBandPresetId = presetId,
                statusMessage = "현재 10밴드 설정으로 '$name' 덮어쓰기 완료"
            )
        }
        scope.launch { prefs.saveTenBandPresets(updated) }
    }

    fun deleteTenBandPreset(presetId: String) {
        val updated = TenBandPresetCodec.deletePreset(_state.value.tenBandPresets, presetId)
        _state.update { cur ->
            cur.copy(
                tenBandPresets = updated,
                activeTenBandPresetId = if (cur.activeTenBandPresetId == presetId) null else cur.activeTenBandPresetId,
                statusMessage = "10밴드 프리셋 삭제됨"
            )
        }
        scope.launch { prefs.saveTenBandPresets(updated) }
    }

    fun restoreDefaultTenBandPresets() {
        val defaults = com.bosecontrol.bmap.preset.BuiltInTenBandPresets.defaults
        _state.update { it.copy(tenBandPresets = defaults, statusMessage = "10밴드 EQ 프리셋 기본값 복원됨") }
        scope.launch { prefs.resetTenBandPresets() }
    }

    // --- 1-Tap Diagnostics Logger ---

    @SuppressLint("MissingPermission")
    suspend fun runDiagnostics(): String = withContext(Dispatchers.IO) {
        _state.update { it.copy(isRunningDiagnostics = true, statusMessage = "1탭 진단 실행 중...") }
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val (totalBonded, boseCandidates) = transportManager.summarizeBondedDevices()
        val permSnap = transportManager.getPermissionSnapshot()
        val target = transportManager.findTargetDevice(prefs.getSelectedDeviceMac())

        val connectRes = ensureConnected(forceReconnect = false, fetchSnapshotImmediately = false)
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
        formatted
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
