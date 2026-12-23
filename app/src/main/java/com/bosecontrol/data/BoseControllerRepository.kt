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
import com.bosecontrol.bmap.diag.DeviceProfileDiagnostic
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
import com.bosecontrol.bmap.theme.ThemeMode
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
    val batteryInfo: BatteryInfo? = null,
    val isCharging: Boolean = false,
    val resolvedProfile: BoseDeviceProfile = BoseDeviceCatalog.QC_ULTRA2,
    val capabilities: DeviceCapabilities = BoseDeviceCatalog.QC_ULTRA2.defaultCapabilities,
    val manualProfileOverrideId: String? = null,
    val anrMode: AnrMode = AnrMode.HIGH,
    val cncAncEnabled: Boolean = true,
    val cncSteps: Int = 11,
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
    val errorMessage: String? = null,
    val warningNotice: String? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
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
    @Volatile
    private var confirmedCnc: CncState? = null
    @Volatile
    private var confirmedAnr: AnrMode? = null
    @Volatile
    private var lastLiveProbeSummary: LiveProbeSummary? = null

    private var unsolicitedJob: Job? = null
    private var warmupJob: Job? = null
    private var lastConnectionTraces: List<ConnectionAttemptTrace> = emptyList()

    private val _state = MutableStateFlow(buildInitialState())
    val state: StateFlow<HeadphoneUiState> = _state.asStateFlow()

    init {
        // Hydrate SharedPreferences JSON & restore DynamicsProcessing asynchronously off the main thread
        scope.launch {
            prefs.migrateBuiltInCopyV061IfNeeded()
            val presets = prefs.loadSituationPresets()
            val eqPresets = prefs.loadEqPresets()
            val tenBandPresets = prefs.loadTenBandPresets()
            val tenBandGains = prefs.loadTenBandGains()
            val tenBandOn = prefs.isTenBandEnabled() && prefs.hasProAccessNow(BuildConfig.IS_PLAY_FLAVOR)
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
        val manualId = prefs.getManualProfileId()
        val initialProfile = BoseDeviceCatalog.byId(manualId)
            ?: BoseDeviceCatalog.byId(cached.profileId)
            ?: DeviceProfileResolver.resolveHint(cached.deviceName)
        val initialCaps = initialProfile.defaultCapabilities.copy(
            ancControlType = cached.ancControlType,
            supportsSpatial = cached.supportsSpatial,
            supportsWindBlock = cached.supportsWindBlock
        )
        val cachedBatteryInfo = cached.batteryPercent?.let { pct ->
            BatteryInfo(
                percent = pct,
                leftPercent = cached.leftBatteryPercent,
                rightPercent = cached.rightBatteryPercent,
                casePercent = cached.caseBatteryPercent,
                isCharging = cached.isCharging
            )
        }
        return HeadphoneUiState(
            connected = false,
            transportKind = cached.transportKind,
            linkPolicy = prefs.getLinkPolicy(),
            deviceName = cached.deviceName,
            selectedDeviceMac = prefs.getSelectedDeviceMac(),
            batteryPercent = cached.batteryPercent,
            batteryInfo = cachedBatteryInfo,
            isCharging = cached.isCharging,
            resolvedProfile = initialProfile,
            capabilities = initialCaps,
            manualProfileOverrideId = manualId,
            anrMode = cached.anrMode,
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
            themeMode = prefs.getThemeMode(),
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

    fun setThemeMode(mode: ThemeMode) {
        if (_state.value.themeMode == mode) return
        _state.update { it.copy(themeMode = mode) }
        scope.launch { prefs.setThemeMode(mode) }
    }

    fun setLinkPolicy(policy: LinkPolicy) {
        _state.update { it.copy(linkPolicy = policy, errorMessage = null) }
        scope.launch { prefs.setLinkPolicy(policy) }
    }

    fun selectDeviceMac(mac: String?) {
        _state.update { it.copy(selectedDeviceMac = mac) }
        scope.launch { prefs.setSelectedDeviceMac(mac) }
    }

    fun setManualProfileOverride(profileId: String?) {
        val normalized = profileId?.takeIf { BoseDeviceCatalog.byId(it) != null }
        val targetProfile = if (normalized != null) {
            BoseDeviceCatalog.byId(normalized)!!
        } else {
            DeviceProfileResolver.resolveHint(_state.value.deviceName)
        }
        val targetCaps = targetProfile.defaultCapabilities
        _state.update { cur ->
            cur.copy(
                manualProfileOverrideId = normalized,
                resolvedProfile = targetProfile,
                capabilities = targetCaps,
                statusMessage = if (normalized == null) {
                    "기기 모델: 자동"
                } else {
                    "기기 모델: ${targetProfile.shortBadge}"
                }
            )
        }
        scope.launch {
            prefs.setManualProfileId(normalized)
            val client = activeClient
            if (client != null && activeTransport?.isConnected == true) {
                runCatching {
                    val outcome = client.probeCapabilities(targetProfile, manualOverride = normalized != null)
                    applyProbeOutcome(outcome, _state.value.deviceName)
                }
            }
            syncCachedStateAndWidgetsAsync()
        }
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
        val batInfo = s.batteryInfo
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
                isBusy = busy,
                profileId = s.resolvedProfile.id,
                ancControlType = s.capabilities.ancControlType,
                anrMode = s.anrMode,
                supportsSpatial = s.capabilities.supportsSpatial,
                supportsWindBlock = s.capabilities.supportsWindBlock,
                leftBatteryPercent = batInfo?.leftPercent,
                rightBatteryPercent = batInfo?.rightPercent,
                caseBatteryPercent = batInfo?.casePercent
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
                val msg = "연결할 Bose 기기가 없어요. 블루투스 설정에서 먼저 연결해 주세요."
                _state.update { it.copy(connected = false, isConnecting = false, statusMessage = msg, errorMessage = msg) }
                syncCachedStateAndWidgetsAsync(badgeOverride = "기기 없음")
                return@withLock Result.failure(IllegalStateException(msg))
            }

        val targetName = runCatching { target.name }.getOrNull().orEmpty().ifBlank { "Bose 기기" }
        val manualProfileId = prefs.getManualProfileId()
        val hintProfile = DeviceProfileResolver.resolveHint(
            deviceName = targetName,
            manualOverrideId = manualProfileId
        )
        _state.update {
            it.copy(
                isConnecting = true,
                deviceName = targetName,
                selectedDeviceMac = target.address,
                resolvedProfile = hintProfile,
                capabilities = hintProfile.defaultCapabilities,
                manualProfileOverrideId = manualProfileId,
                statusMessage = "연결 중...",
                errorMessage = null
            )
        }
        prefs.setSelectedDeviceMac(target.address)

        val policy = prefs.getLinkPolicy()
        val outcome = transportManager.connect(
            device = target,
            policy = policy,
            preferredRfcommChannels = hintProfile.preferredRfcommChannels
        )
        lastConnectionTraces = outcome.traces

        val transport = outcome.transport
        if (transport == null) {
            val errMsg = outcome.errorMessage ?: "기기에 연결하지 못했어요."
            _state.update {
                it.copy(
                    connected = false,
                    isConnecting = false,
                    transportKind = TransportKind.NONE,
                    statusMessage = errMsg,
                    errorMessage = errMsg
                )
            }
            syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = "연결 실패")
            return@withLock Result.failure(IllegalStateException(errMsg))
        }

        val client = BmapClient(transport)
        activeTransport = transport
        activeClient = client
        startUnsolicitedListener(client)

        // Run required profile init sequence & live capability probe
        val probeOutcome = runCatching {
            client.probeCapabilities(hintProfile, manualOverride = manualProfileId != null)
        }.getOrNull()

        val resolvedCaps = probeOutcome?.capabilities ?: hintProfile.defaultCapabilities
        val resolvedProf = probeOutcome?.profile ?: hintProfile

        if (probeOutcome != null) {
            applyProbeOutcome(probeOutcome, targetName)
        } else {
            _state.update { cur ->
                cur.copy(
                    connected = true,
                    isConnecting = false,
                    transportKind = transport.kind,
                    deviceName = targetName,
                    resolvedProfile = resolvedProf,
                    capabilities = resolvedCaps,
                    statusMessage = "연결됨",
                    errorMessage = null
                )
            }
        }

        if (fetchSnapshotImmediately) {
            hydrateSnapshot(client, targetName, resolvedCaps)
        } else {
            // Defer non-urgent metadata queries so user control command runs first with minimum latency
            scope.launch {
                delay(220L)
                if (activeClient === client) {
                    hydrateSnapshot(client, targetName, resolvedCaps)
                }
            }
        }
        Result.success(client)
    }

    private fun applyProbeOutcome(probe: CapabilityProbeOutcome, fallbackName: String) {
        lastLiveProbeSummary = probe.probeSummary
        probe.initNote?.let { appendRuntimeNote("Profile init (${probe.profile.id}): $it") }
        probe.audioSettings?.let { confirmedAudio = it }
        probe.cncState?.let { confirmedCnc = it }
        probe.anrMode?.let { confirmedAnr = it }
        probe.eqSettings?.let { confirmedEq = it }

        val transportKind = activeTransport?.kind ?: TransportKind.NONE
        _state.update { cur ->
            val updatedAudio = when {
                probe.audioSettings != null -> probe.audioSettings!!
                probe.cncState != null -> cur.audioSettings.copy(
                    cncLevel = probe.cncState!!.ancLevel,
                    ancToggle = probe.cncState!!.ancEnabled,
                    spatial = SpatialMode.OFF,
                    autoCnc = false
                )
                probe.anrMode != null -> cur.audioSettings.copy(
                    cncLevel = UniversalPresetAdapter.anrModeToDisplayAncLevel(probe.anrMode!!),
                    windBlock = probe.anrMode == AnrMode.WIND,
                    spatial = SpatialMode.OFF,
                    autoCnc = false,
                    ancToggle = probe.anrMode != AnrMode.OFF
                )
                else -> cur.audioSettings
            }
            cur.copy(
                connected = true,
                isConnecting = false,
                transportKind = transportKind,
                deviceName = probe.productName?.takeIf { it.isNotBlank() } ?: fallbackName,
                firmwareVersion = probe.firmwareVersion ?: cur.firmwareVersion,
                batteryPercent = probe.battery?.percent ?: cur.batteryPercent,
                batteryInfo = probe.battery ?: cur.batteryInfo,
                resolvedProfile = probe.profile,
                capabilities = probe.capabilities,
                audioSettings = updatedAudio,
                anrMode = probe.anrMode ?: cur.anrMode,
                cncAncEnabled = probe.cncState?.ancEnabled ?: cur.cncAncEnabled,
                cncSteps = probe.cncState?.steps ?: cur.cncSteps,
                eqSettings = probe.eqSettings ?: cur.eqSettings,
                statusMessage = "연결됨",
                errorMessage = null
            )
        }
    }

    private suspend fun hydrateSnapshot(
        client: BmapClient,
        fallbackName: String,
        capabilities: DeviceCapabilities = _state.value.capabilities
    ) {
        val snapshot = runCatching { client.fetchSnapshotForCapabilities(capabilities) }.getOrNull() ?: return
        confirmedAudio = snapshot.audioSettings
        confirmedEq = snapshot.eqSettings
        confirmedMode = snapshot.currentMode
        snapshot.cncState?.let { confirmedCnc = it }
        snapshot.anrMode?.let { confirmedAnr = it }
        _state.update { cur ->
            cur.copy(
                deviceName = snapshot.productName?.takeIf { it.isNotBlank() } ?: fallbackName,
                firmwareVersion = snapshot.firmwareVersion ?: cur.firmwareVersion,
                batteryPercent = snapshot.battery?.percent ?: cur.batteryPercent,
                batteryInfo = snapshot.battery ?: cur.batteryInfo,
                isCharging = snapshot.isCharging ?: cur.isCharging,
                currentMode = snapshot.currentMode,
                audioSettings = snapshot.audioSettings,
                anrMode = snapshot.anrMode ?: cur.anrMode,
                cncAncEnabled = snapshot.cncState?.ancEnabled ?: cur.cncAncEnabled,
                cncSteps = snapshot.cncState?.steps ?: cur.cncSteps,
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
                    _state.update { it.copy(batteryPercent = bat.percent, batteryInfo = bat) }
                    changed = true
                }
            }
            pkt.fblock == BmapFblocks.STATUS_FBLOCK && pkt.func == BmapFblocks.CHARGING_STATE_FUNC -> {
                QcUltra2Codec.parseChargingState(pkt.payload)?.let { chg ->
                    _state.update { it.copy(isCharging = chg) }
                    changed = true
                }
            }
            pkt.fblock == BmapFblocks.SETTINGS_FBLOCK && pkt.func == BmapFblocks.CNC_FUNC -> {
                QcUltra2Codec.parseCnc(pkt.payload)?.let { cnc ->
                    confirmedCnc = cnc
                    _state.update { cur ->
                        cur.copy(
                            cncAncEnabled = cnc.ancEnabled,
                            cncSteps = cnc.steps,
                            audioSettings = cur.audioSettings.copy(
                                cncLevel = cnc.ancLevel,
                                ancToggle = cnc.ancEnabled
                            )
                        )
                    }
                    changed = true
                }
            }
            pkt.fblock == BmapFblocks.SETTINGS_FBLOCK && pkt.func == BmapFblocks.ANR_FUNC -> {
                QcUltra2Codec.parseAnr(pkt.payload)?.let { anr ->
                    confirmedAnr = anr
                    _state.update { cur ->
                        cur.copy(
                            anrMode = anr,
                            audioSettings = cur.audioSettings.copy(
                                cncLevel = UniversalPresetAdapter.anrModeToDisplayAncLevel(anr),
                                windBlock = anr == AnrMode.WIND,
                                ancToggle = anr != AnrMode.OFF
                            )
                        )
                    }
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
                statusMessage = "연결 안 됨",
                errorMessage = null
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
        confirmedCnc = null
        confirmedAnr = null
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
            val caps = _state.value.capabilities
            val snap = client.fetchSnapshotForCapabilities(caps)
            confirmedAudio = snap.audioSettings
            confirmedEq = snap.eqSettings
            confirmedMode = snap.currentMode
            snap.cncState?.let { confirmedCnc = it }
            snap.anrMode?.let { confirmedAnr = it }
            _state.update { cur ->
                cur.copy(
                    isBusy = false,
                    deviceName = snap.productName?.takeIf { it.isNotBlank() } ?: cur.deviceName,
                    firmwareVersion = snap.firmwareVersion ?: cur.firmwareVersion,
                    batteryPercent = snap.battery?.percent ?: cur.batteryPercent,
                    batteryInfo = snap.battery ?: cur.batteryInfo,
                    isCharging = snap.isCharging ?: cur.isCharging,
                    currentMode = snap.currentMode,
                    audioSettings = snap.audioSettings,
                    anrMode = snap.anrMode ?: cur.anrMode,
                    cncAncEnabled = snap.cncState?.ancEnabled ?: cur.cncAncEnabled,
                    cncSteps = snap.cncState?.steps ?: cur.cncSteps,
                    eqSettings = snap.eqSettings,
                    multipointEnabled = snap.multipointEnabled,
                    sidetone = snap.sidetone,
                    pairedDevices = snap.pairedDevices,
                    activeSource = snap.activeSource,
                    statusMessage = "연결됨",
                    errorMessage = null
                )
            }
            syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = "연결됨")
            Result.success(Unit)
        } catch (e: Exception) {
            appendRuntimeNote("refreshStatus failed: ${e.message}")
            val friendly = "상태를 불러오지 못했어요. 다시 시도해 주세요."
            _state.update { it.copy(isBusy = false, statusMessage = friendly, errorMessage = friendly) }
            syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = "오류")
            Result.failure(e)
        }
    }

    // --- 0ms Optimistic + Latest-Wins Coalesced UI Entrypoints ---

    fun submitSituationPreset(preset: SituationPreset, onFailure: (String) -> Unit = {}) {
        val prev = _state.value
        val canUseTenBand = prev.tenBandEnabled && prefs.hasProAccessNow(BuildConfig.IS_PLAY_FLAVOR)
        val plan = UniversalPresetAdapter.adaptPreset(preset, prev.capabilities, canUseTenBand)

        // 0ms Optimistic UI + immediate linked 10-band DSP application (Pro-only on Play flavor)
        val linkedTenBand = plan.tenBandPresetId?.let { id ->
            prev.tenBandPresets.firstOrNull { it.id == id }
        }
        if (linkedTenBand != null) {
            applyTenBandPreset(linkedTenBand)
        }

        _state.update { cur ->
            val optAudio = when (val a = plan.ancAction) {
                is PresetAncAction.AudioSettings3110 -> a.settings
                is PresetAncAction.Cnc15 -> cur.audioSettings.copy(cncLevel = a.ancLevel, ancToggle = a.ancEnabled)
                is PresetAncAction.Anr16 -> cur.audioSettings.copy(
                    cncLevel = UniversalPresetAdapter.anrModeToDisplayAncLevel(a.anrMode),
                    windBlock = a.anrMode == AnrMode.WIND,
                    ancToggle = a.anrMode != AnrMode.OFF
                )
                else -> cur.audioSettings
            }
            val optAnr = (plan.ancAction as? PresetAncAction.Anr16)?.anrMode ?: cur.anrMode
            cur.copy(
                audioSettings = optAudio,
                anrMode = optAnr,
                cncAncEnabled = (plan.ancAction as? PresetAncAction.Cnc15)?.ancEnabled ?: cur.cncAncEnabled,
                currentMode = preset.modeHint,
                eqSettings = plan.threeBandEq ?: cur.eqSettings,
                activePresetId = preset.id,
                activeEqPresetId = null,
                statusMessage = if (linkedTenBand != null) "${preset.name} (+10밴드 ${linkedTenBand.name})" else "${preset.name} (${plan.displaySummaryKo})"
            )
        }
        syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = preset.shortName)

        controlCoalescer.submit(Unit) {
            val res = executeSituationPresetBmap(preset, prev)
            if (res.isFailure) {
                onFailure("설정을 적용하지 못했어요. 기기 연결을 확인해 주세요.")
            }
        }
    }

    fun submitAncLevel(level: Int, debounceMs: Long = 0L, onFailure: (String) -> Unit = {}) {
        val clamped = AncBarLogic.clampAnc(level)
        val prev = _state.value
        val caps = prev.capabilities

        if (caps.ancControlType == AncControlType.ANR_1_6) {
            submitAnrMode(UniversalPresetAdapter.mapWidgetAncToAnrMode(clamped), onFailure)
            return
        }
        if (caps.ancControlType == AncControlType.NONE) {
            return
        }

        val targetAudio = prev.audioSettings.copy(cncLevel = clamped, autoCnc = false, ancToggle = true)

        // 0ms Optimistic UI update
        _state.update { cur ->
            cur.copy(
                audioSettings = targetAudio,
                cncAncEnabled = true,
                currentMode = if (clamped == 0) HeadphoneMode.AWARE else HeadphoneMode.CUSTOM,
                activePresetId = null,
                statusMessage = AncBarLogic.formatAncBadge(clamped),
                errorMessage = null
            )
        }
        syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = "노캔 $clamped")

        controlCoalescer.submit(Unit, debounceMs = debounceMs) {
            val res = executeAncLevelBmap(clamped, targetAudio, prev)
            if (res.isFailure) {
                onFailure("노이즈 캔슬링을 조절하지 못했어요.")
            }
        }
    }

    fun submitAnrMode(mode: AnrMode, onFailure: (String) -> Unit = {}) {
        val prev = _state.value
        val displayLvl = UniversalPresetAdapter.anrModeToDisplayAncLevel(mode)
        _state.update { cur ->
            cur.copy(
                anrMode = mode,
                audioSettings = cur.audioSettings.copy(
                    cncLevel = displayLvl,
                    windBlock = mode == AnrMode.WIND,
                    ancToggle = mode != AnrMode.OFF
                ),
                activePresetId = null,
                statusMessage = "노이즈 캔슬링: ${mode.displayNameKo}",
                errorMessage = null
            )
        }
        syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = "노캔 ${mode.shortLabelKo}")

        controlCoalescer.submit(Unit) {
            val res = executeAnrModeBmap(mode, prev)
            if (res.isFailure) {
                onFailure("노이즈 캔슬링을 변경하지 못했어요.")
            }
        }
    }

    fun submitAncToggle(enabled: Boolean, onFailure: (String) -> Unit = {}) {
        val prev = _state.value
        val level = prev.audioSettings.cncLevel
        _state.update { cur ->
            cur.copy(
                cncAncEnabled = enabled,
                audioSettings = cur.audioSettings.copy(ancToggle = enabled),
                activePresetId = null,
                statusMessage = if (enabled) "노이즈 캔슬링 켜짐 ($level)" else "노이즈 캔슬링 꺼짐",
                errorMessage = null
            )
        }
        syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = if (enabled) "노캔 $level" else "노캔 꺼짐")

        controlCoalescer.submit(Unit) {
            val client = ensureConnected(fetchSnapshotImmediately = false).getOrElse {
                val msg = it.message ?: "기기에 연결하지 못했어요."
                rollbackAudio(prev, msg)
                onFailure(msg)
                return@submit
            }
            try {
                val cnc = client.setCnc(level, steps = prev.cncSteps, ancEnabled = enabled).getOrThrow()
                confirmedCnc = cnc
                _state.update { cur ->
                    cur.copy(
                        cncAncEnabled = cnc.ancEnabled,
                        audioSettings = cur.audioSettings.copy(cncLevel = cnc.ancLevel, ancToggle = cnc.ancEnabled),
                        statusMessage = if (cnc.ancEnabled) "노이즈 캔슬링 켜짐 (${cnc.ancLevel})" else "노이즈 캔슬링 꺼짐",
                        errorMessage = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                appendRuntimeNote("submitAncToggle failed: ${e.message}")
                val friendly = "설정을 적용하지 못했어요. 다시 시도해 주세요."
                rollbackAudio(prev, friendly)
                onFailure(friendly)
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
                statusMessage = "공간 음향: ${spatial.displayNameKo}",
                errorMessage = null
            )
        }
        syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = "공간 ${spatial.widgetShortLabelKo}")

        controlCoalescer.submit(Unit) {
            val res = executeAudioSettingsBmap(targetAudio, prev, "공간 음향: ${spatial.displayNameKo}")
            if (res.isFailure) onFailure("공간 음향을 변경하지 못했어요.")
        }
    }

    fun submitWindBlock(enabled: Boolean, onFailure: (String) -> Unit = {}) {
        val prev = _state.value
        val targetAudio = prev.audioSettings.copy(windBlock = enabled, autoCnc = false)

        _state.update { cur ->
            cur.copy(
                audioSettings = targetAudio,
                activePresetId = null,
                statusMessage = "바람 소리 줄이기: ${if (enabled) "켜짐" else "꺼짐"}",
                errorMessage = null
            )
        }
        syncCachedStateAndWidgetsAsync(busy = false, badgeOverride = if (enabled) "바람 차단" else "바람 꺼짐")

        controlCoalescer.submit(Unit) {
            val res = executeAudioSettingsBmap(targetAudio, prev, "바람 소리 줄이기: ${if (enabled) "켜짐" else "꺼짐"}")
            if (res.isFailure) onFailure("바람 소리 줄이기를 변경하지 못했어요.")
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
                activePresetId = null,
                errorMessage = null
            )
        }

        controlCoalescer.submit(Unit) {
            val res = toggleActiveSense(enabled)
            if (res.isFailure) {
                appendRuntimeNote("submitActiveSense failed: ${res.exceptionOrNull()?.message}")
                val friendly = "설정을 적용하지 못했어요. 다시 시도해 주세요."
                rollbackAudio(prev, friendly)
                onFailure(friendly)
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
                statusMessage = "EQ: ${clamped.formatCompact()}",
                errorMessage = null
            )
        }

        eqCoalescer.submit(clamped, debounceMs = debounceMs) { target ->
            val res = executeDiffEqBmap(target, prev)
            if (res.isFailure) {
                onFailure("이퀄라이저를 적용하지 못했어요.")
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
        val canUseTenBand = prev.tenBandEnabled && prefs.hasProAccessNow(BuildConfig.IS_PLAY_FLAVOR)
        val linkedTenBand = if (canUseTenBand && !preset.tenBandPresetId.isNullOrBlank()) {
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

        val caps = _state.value.capabilities
        val plan = UniversalPresetAdapter.adaptPreset(preset, caps, _state.value.tenBandEnabled)

        return try {
            var warningNotice: String? = null
            var finalAudio = _state.value.audioSettings
            var finalMode = _state.value.currentMode
            var finalAnr = _state.value.anrMode
            var finalCncEnabled = _state.value.cncAncEnabled

            when (val action = plan.ancAction) {
                is PresetAncAction.AudioSettings3110 -> {
                    if (action.tryActiveSense) {
                        val res = client.applyActiveSense(enabled = true, baseSettings = action.settings)
                        finalAudio = res.settings
                        finalMode = res.mode
                        confirmedAudio = finalAudio
                        confirmedMode = finalMode
                        if (res.fallbackTriggered && res.noticeKo != null) {
                            warningNotice = res.noticeKo
                            appendRuntimeNote("ActiveSense fallback on preset '${preset.name}': Error ${res.errorCode}")
                        }
                    } else {
                        if (caps.supportsCurrentMode && DiffWritePlanner.shouldWriteModeHint(confirmedMode, action.modeHint)) {
                            runCatching { client.setCurrentMode(action.modeHint) }
                            confirmedMode = action.modeHint
                        }
                        if (DiffWritePlanner.shouldWriteAudioSettings(confirmedAudio, action.settings)) {
                            val audioRes = writeAudioSettingsWithWindGuard(client, action.settings, caps)
                            finalAudio = audioRes.first
                            if (audioRes.second != null) warningNotice = audioRes.second
                            confirmedAudio = finalAudio
                        } else {
                            finalAudio = action.settings.copy(autoCnc = false)
                        }
                        finalMode = action.modeHint
                    }
                }
                is PresetAncAction.Cnc15 -> {
                    action.modeHint?.let { hint ->
                        if (caps.supportsCurrentMode && DiffWritePlanner.shouldWriteModeHint(confirmedMode, hint)) {
                            runCatching { client.setCurrentMode(hint) }
                            confirmedMode = hint
                            finalMode = hint
                        }
                    }
                    val cnc = client.setCnc(action.ancLevel, steps = _state.value.cncSteps, ancEnabled = action.ancEnabled).getOrThrow()
                    confirmedCnc = cnc
                    finalCncEnabled = cnc.ancEnabled
                    finalAudio = finalAudio.copy(cncLevel = cnc.ancLevel, ancToggle = cnc.ancEnabled)
                }
                is PresetAncAction.Anr16 -> {
                    val anr = if (confirmedAnr != action.anrMode) {
                        client.setAnr(action.anrMode).getOrThrow().also { confirmedAnr = it }
                    } else {
                        action.anrMode
                    }
                    finalAnr = anr
                    finalAudio = finalAudio.copy(
                        cncLevel = UniversalPresetAdapter.anrModeToDisplayAncLevel(anr),
                        windBlock = anr == AnrMode.WIND,
                        ancToggle = anr != AnrMode.OFF
                    )
                }
                is PresetAncAction.ModeOnly313 -> {
                    if (confirmedMode != action.mode) {
                        runCatching { client.setCurrentMode(action.mode) }
                        confirmedMode = action.mode
                    }
                    finalMode = action.mode
                }
                PresetAncAction.None -> Unit
            }

            // Diff-only 3-band EQ writes ONLY when device supports [1.7]
            val finalEq = if (plan.threeBandEq != null) {
                val diffBands = DiffWritePlanner.planEqBandsToWrite(confirmedEq, plan.threeBandEq!!)
                val eqRes = client.setEqBands(diffBands, plan.threeBandEq!!)
                eqRes.getOrElse { plan.threeBandEq!! }.also {
                    if (eqRes.isSuccess) confirmedEq = it
                }
            } else {
                _state.value.eqSettings
            }

            _state.update { cur ->
                cur.copy(
                    isBusy = false,
                    audioSettings = finalAudio,
                    anrMode = finalAnr,
                    cncAncEnabled = finalCncEnabled,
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
            appendRuntimeNote("executeSituationPresetBmap failed: ${e.message}")
            rollbackAll(rollbackSnap, "설정을 적용하지 못했어요. 다시 시도해 주세요.")
            Result.failure(e)
        }
    }

    /**
     * Writes `[31.10]` AudioSettings; on models where Wind Block may be rejected by firmware
     * (e.g., QC Ultra Earbuds), retries cleanly with `windBlock = false` instead of failing.
     */
    private suspend fun writeAudioSettingsWithWindGuard(
        client: BmapClient,
        target: AudioSettings,
        caps: DeviceCapabilities
    ): Pair<AudioSettings, String?> {
        val firstTry = client.setAudioSettingsSafe(target)
        if (firstTry.isSuccess) return firstTry.getOrThrow() to null
        if (caps.windBlockMayReject && target.windBlock) {
            val fallbackTarget = target.copy(windBlock = false)
            val retry = client.setAudioSettingsSafe(fallbackTarget)
            if (retry.isSuccess) {
                appendRuntimeNote("Wind Block rejected on ${ _state.value.resolvedProfile.id }; retried safely with windBlock=false")
                return retry.getOrThrow() to "이 기기에서는 바람 소리 줄이기를 지원하지 않아 끄고 적용했어요."
            }
        }
        throw firstTry.exceptionOrNull() ?: IllegalStateException("설정을 적용하지 못했어요.")
    }

    suspend fun setAncLevel(level: Int): Result<Unit> {
        val clamped = AncBarLogic.clampAnc(level)
        val prev = _state.value
        if (prev.capabilities.ancControlType == AncControlType.ANR_1_6) {
            return setAnrMode(UniversalPresetAdapter.mapWidgetAncToAnrMode(clamped))
        }
        if (prev.capabilities.ancControlType == AncControlType.NONE) {
            return Result.success(Unit)
        }
        val target = prev.audioSettings.copy(cncLevel = clamped, autoCnc = false, ancToggle = true)
        _state.update { it.copy(audioSettings = target, cncAncEnabled = true, activePresetId = null) }
        val res = executeAncLevelBmap(clamped, target, prev)
        syncCachedStateAndWidgetsNow(busy = false, badgeOverride = if (res.isSuccess) "ANC $clamped" else "ANC 오류")
        return res
    }

    suspend fun setAnrMode(mode: AnrMode): Result<Unit> {
        val prev = _state.value
        val displayLvl = UniversalPresetAdapter.anrModeToDisplayAncLevel(mode)
        _state.update { cur ->
            cur.copy(
                anrMode = mode,
                audioSettings = cur.audioSettings.copy(
                    cncLevel = displayLvl,
                    windBlock = mode == AnrMode.WIND,
                    ancToggle = mode != AnrMode.OFF
                ),
                activePresetId = null
            )
        }
        val res = executeAnrModeBmap(mode, prev)
        syncCachedStateAndWidgetsNow(busy = false, badgeOverride = if (res.isSuccess) "ANR ${mode.shortLabelKo}" else "ANR 오류")
        return res
    }

    private suspend fun executeAnrModeBmap(mode: AnrMode, rollbackSnap: HeadphoneUiState): Result<Unit> {
        val client = ensureConnected(fetchSnapshotImmediately = false).getOrElse {
            rollbackAudio(rollbackSnap, it.message ?: "연결 실패")
            return Result.failure(it)
        }
        return try {
            val applied = if (confirmedAnr != mode) {
                client.setAnr(mode).getOrThrow().also { confirmedAnr = it }
            } else {
                mode
            }
            val displayLvl = UniversalPresetAdapter.anrModeToDisplayAncLevel(applied)
            _state.update { cur ->
                cur.copy(
                    isBusy = false,
                    anrMode = applied,
                    audioSettings = cur.audioSettings.copy(
                        cncLevel = displayLvl,
                        windBlock = applied == AnrMode.WIND,
                        ancToggle = applied != AnrMode.OFF
                    ),
                    statusMessage = "ANR: ${applied.displayNameKo}"
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            appendRuntimeNote("executeAnrModeBmap failed: ${e.message}")
            rollbackAudio(rollbackSnap, "설정을 적용하지 못했어요. 다시 시도해 주세요.")
            Result.failure(e)
        }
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
        val caps = _state.value.capabilities
        return try {
            when (caps.ancControlType) {
                AncControlType.CNC_1_5 -> {
                    val cnc = client.setCnc(clamped, steps = _state.value.cncSteps, ancEnabled = true).getOrThrow()
                    confirmedCnc = cnc
                    _state.update { cur ->
                        cur.copy(
                            isBusy = false,
                            cncAncEnabled = cnc.ancEnabled,
                            audioSettings = cur.audioSettings.copy(cncLevel = cnc.ancLevel, ancToggle = cnc.ancEnabled),
                            currentMode = if (cnc.ancLevel == 0) HeadphoneMode.AWARE else HeadphoneMode.CUSTOM,
                            statusMessage = AncBarLogic.formatAncBadge(cnc.ancLevel)
                        )
                    }
                }
                AncControlType.ANR_1_6 -> {
                    val mode = UniversalPresetAdapter.mapWidgetAncToAnrMode(clamped)
                    return executeAnrModeBmap(mode, rollbackSnap)
                }
                AncControlType.NONE -> Unit
                AncControlType.AUDIO_SETTINGS_31_10 -> {
                    val res = if (DiffWritePlanner.shouldWriteAudioSettings(confirmedAudio, target)) {
                        writeAudioSettingsWithWindGuard(client, target, caps).first.also { confirmedAudio = it }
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
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            appendRuntimeNote("executeAncLevelBmap failed: ${e.message}")
            rollbackAudio(rollbackSnap, "설정을 적용하지 못했어요. 다시 시도해 주세요.")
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
        val caps = _state.value.capabilities
        return try {
            if (caps.ancControlType == AncControlType.NONE && caps.supportsSpatial && caps.supportsCurrentMode) {
                val mode = if (target.spatial != SpatialMode.OFF) HeadphoneMode.IMMERSION else HeadphoneMode.QUIET
                runCatching { client.setCurrentMode(mode) }
                confirmedMode = mode
                _state.update { it.copy(isBusy = false, audioSettings = target, currentMode = mode, statusMessage = successStatus) }
                return Result.success(Unit)
            }
            var notice: String? = null
            val res = if (DiffWritePlanner.shouldWriteAudioSettings(confirmedAudio, target)) {
                val guarded = writeAudioSettingsWithWindGuard(client, target, caps)
                notice = guarded.second
                guarded.first.also { confirmedAudio = it }
            } else {
                target
            }
            _state.update { it.copy(isBusy = false, audioSettings = res, statusMessage = successStatus, warningNotice = notice ?: it.warningNotice) }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            appendRuntimeNote("executeAudioSettingsBmap failed: ${e.message}")
            rollbackAudio(rollbackSnap, "설정을 적용하지 못했어요. 다시 시도해 주세요.")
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
                    statusMessage = if (enabled && !res.fallbackTriggered) "큰 소리 자동 조절 켜짐" else if (enabled) "주변 소리 모드 전환" else "큰 소리 자동 조절 꺼짐",
                    errorMessage = null,
                    warningNotice = res.noticeKo
                )
            }
            syncCachedStateAndWidgetsAsync(busy = false)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            appendRuntimeNote("toggleActiveSense failed: ${e.message}")
            val friendly = "설정을 적용하지 못했어요. 다시 시도해 주세요."
            _state.update { it.copy(isBusy = false, statusMessage = friendly, errorMessage = friendly) }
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
            appendRuntimeNote("executeDiffEqBmap failed: ${e.message}")
            rollbackEq(rollbackSnap, "이퀄라이저를 적용하지 못했어요. 다시 시도해 주세요.")
            Result.failure(e)
        }
    }

    private fun rollbackAll(prev: HeadphoneUiState, errorMsg: String) {
        _state.update { cur ->
            cur.copy(
                isBusy = false,
                audioSettings = prev.audioSettings,
                anrMode = prev.anrMode,
                cncAncEnabled = prev.cncAncEnabled,
                currentMode = prev.currentMode,
                eqSettings = prev.eqSettings,
                activePresetId = prev.activePresetId,
                activeEqPresetId = prev.activeEqPresetId,
                statusMessage = errorMsg,
                errorMessage = errorMsg
            )
        }
        syncCachedStateAndWidgetsAsync(busy = false)
    }

    private fun rollbackAudio(prev: HeadphoneUiState, errorMsg: String) {
        _state.update { cur ->
            cur.copy(
                isBusy = false,
                audioSettings = prev.audioSettings,
                anrMode = prev.anrMode,
                cncAncEnabled = prev.cncAncEnabled,
                currentMode = prev.currentMode,
                activePresetId = prev.activePresetId,
                statusMessage = errorMsg,
                errorMessage = errorMsg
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
                statusMessage = errorMsg,
                errorMessage = errorMsg
            )
        }
    }

    suspend fun setMultipoint(enabled: Boolean): Result<Unit> {
        val prev = _state.value.multipointEnabled
        _state.update { it.copy(multipointEnabled = enabled) }
        val client = ensureConnected(fetchSnapshotImmediately = false).getOrElse {
            _state.update { cur -> cur.copy(multipointEnabled = prev, errorMessage = it.message) }
            return Result.failure(it)
        }
        return try {
            val res = client.setMultipoint(enabled).getOrThrow()
            _state.update { it.copy(multipointEnabled = res, errorMessage = null) }
            Result.success(Unit)
        } catch (e: Exception) {
            appendRuntimeNote("setMultipoint failed: ${e.message}")
            _state.update { it.copy(multipointEnabled = prev, errorMessage = "멀티포인트 설정을 바꾸지 못했어요.") }
            Result.failure(e)
        }
    }

    suspend fun setSidetone(level: Int): Result<Unit> {
        val prev = _state.value.sidetone
        _state.update { it.copy(sidetone = SidetoneState(1, level)) }
        val client = ensureConnected(fetchSnapshotImmediately = false).getOrElse {
            _state.update { cur -> cur.copy(sidetone = prev, errorMessage = it.message) }
            return Result.failure(it)
        }
        return try {
            val res = client.setSidetone(level).getOrThrow()
            _state.update { it.copy(sidetone = res, errorMessage = null) }
            Result.success(Unit)
        } catch (e: Exception) {
            appendRuntimeNote("setSidetone failed: ${e.message}")
            _state.update { it.copy(sidetone = prev, errorMessage = "통화 중 내 목소리 설정을 바꾸지 못했어요.") }
            Result.failure(e)
        }
    }

    suspend fun routeAudioToDevice(mac: String): Result<Unit> {
        val client = ensureConnected(fetchSnapshotImmediately = false).getOrElse { return Result.failure(it) }
        return try {
            client.routeAudioTo(mac).getOrThrow()
            _state.update { it.copy(errorMessage = null) }
            Result.success(Unit)
        } catch (e: Exception) {
            appendRuntimeNote("routeAudioToDevice failed: ${e.message}")
            _state.update { it.copy(errorMessage = "연결 기기를 전환하지 못했어요.") }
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
                statusMessage = "'$name'에 저장했어요"
            )
        }
        scope.launch { prefs.saveSituationPresets(updated) }
        syncCachedStateAndWidgetsAsync()
    }

    fun deleteSituationPreset(presetId: String) {
        val updated = PresetStoreCodec.deleteSituationPreset(_state.value.situationPresets, presetId)
        _state.update { it.copy(situationPresets = updated, statusMessage = "프리셋을 삭제했어요") }
        scope.launch { prefs.saveSituationPresets(updated) }
        syncCachedStateAndWidgetsAsync()
    }

    fun restoreDefaultSituationPresets() {
        val defaults = com.bosecontrol.bmap.preset.BuiltInPresets.defaultSituationPresets
        _state.update { it.copy(situationPresets = defaults, statusMessage = "기본 프리셋으로 복원했어요") }
        scope.launch { prefs.resetSituationPresets() }
        syncCachedStateAndWidgetsAsync()
    }

    fun upsertEqPreset(preset: EqPreset) {
        val updated = PresetStoreCodec.upsertEqPreset(_state.value.eqPresets, preset)
        _state.update { it.copy(eqPresets = updated, statusMessage = "'${preset.name}' EQ를 저장했어요") }
        scope.launch { prefs.saveEqPresets(updated) }
    }

    fun deleteEqPreset(presetId: String) {
        val updated = PresetStoreCodec.deleteEqPreset(_state.value.eqPresets, presetId)
        _state.update { it.copy(eqPresets = updated, statusMessage = "EQ 프리셋을 삭제했어요") }
        scope.launch { prefs.saveEqPresets(updated) }
    }

    fun restoreDefaultEqPresets() {
        val defaults = com.bosecontrol.bmap.preset.BuiltInPresets.defaultEqPresets
        _state.update { it.copy(eqPresets = defaults, statusMessage = "기본 EQ로 복원했어요") }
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
        _state.update { it.copy(statusMessage = "EQ를 모두 0으로 맞췄어요") }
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
                statusMessage = "'${preset.name}' EQ를 저장했어요"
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
                statusMessage = "'$name'에 저장했어요"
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
                statusMessage = "EQ 프리셋을 삭제했어요"
            )
        }
        scope.launch { prefs.saveTenBandPresets(updated) }
    }

    fun restoreDefaultTenBandPresets() {
        val defaults = com.bosecontrol.bmap.preset.BuiltInTenBandPresets.defaults
        _state.update { it.copy(tenBandPresets = defaults, statusMessage = "기본 EQ로 복원했어요") }
        scope.launch { prefs.resetTenBandPresets() }
    }

    // --- 1-Tap Diagnostics Logger ---

    @SuppressLint("MissingPermission")
    suspend fun runDiagnostics(): String = withContext(Dispatchers.IO) {
        _state.update { it.copy(isRunningDiagnostics = true, statusMessage = "연결 로그를 만드는 중...") }
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val (totalBonded, boseCandidates) = transportManager.summarizeBondedDevices()
        val permSnap = transportManager.getPermissionSnapshot()
        val target = transportManager.findTargetDevice(prefs.getSelectedDeviceMac())

        val connectRes = ensureConnected(forceReconnect = false, fetchSnapshotImmediately = false)
        val client = connectRes.getOrNull()
        val probes = if (client != null) {
            runCatching { client.runProtocolProbe(includeUniversalBlocks = true) }.getOrElse { emptyList() }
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

        val winningTrace = lastConnectionTraces.lastOrNull { it.success && it.transport != TransportKind.NONE }
        val transportDetail = winningTrace?.let { "${it.transport.label} / ${it.method}" }
            ?: (activeTransport?.kind?.label ?: "Not connected")
        val liveSummary = lastLiveProbeSummary
        val probeSummaryStr = if (liveSummary != null) {
            "v0.1=${liveSummary.bmapVersion ?: "n/a"}, 31.10=${liveSummary.supportsAudioSettings3110}, 1.5=${liveSummary.supportsCnc15}, 1.6=${liveSummary.supportsAnr16}, 1.7=${liveSummary.supportsThreeBandEq17}, 31.3=${liveSummary.supportsCurrentMode313}, multiBat=${liveSummary.detectedMultiBattery}"
        } else {
            "not probed yet"
        }
        val profileDiag = DeviceProfileDiagnostic(
            profileId = curState.resolvedProfile.id,
            profileName = curState.resolvedProfile.displayName,
            category = curState.resolvedProfile.category.name,
            overrideMode = curState.manualProfileOverrideId?.let { "MANUAL ($it)" } ?: "AUTO",
            transportDetail = transportDetail,
            initSequence = curState.resolvedProfile.initSequence.label,
            capabilityMatrix = curState.capabilities.compactMatrix(),
            probeSummary = probeSummaryStr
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
            tenBandEqDiag = tenBandDiag,
            deviceProfileDiag = profileDiag,
            appDisplayName = BuildConfig.APP_DISPLAY_NAME
        )

        val formatted = DiagnosticFormatter.formatMasked(report)
        _state.update {
            it.copy(
                isRunningDiagnostics = false,
                lastDiagnosticReport = formatted,
                statusMessage = "연결 로그를 만들었어요"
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
