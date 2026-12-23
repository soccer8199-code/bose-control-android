package com.bosecontrol.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bosecontrol.BuildConfig
import com.bosecontrol.ads.AdUiState
import com.bosecontrol.ads.FlavorAdaptiveBannerSlot
import com.bosecontrol.billing.ProUiState
import com.bosecontrol.bmap.diag.PrivacyMasker
import com.bosecontrol.bmap.preset.EqPreset
import com.bosecontrol.bmap.preset.SituationPreset
import com.bosecontrol.bmap.preset.TenBandEqPreset
import com.bosecontrol.bmap.protocol.AncControlType
import com.bosecontrol.bmap.protocol.AnrMode
import com.bosecontrol.bmap.protocol.BoseDeviceCatalog
import com.bosecontrol.bmap.protocol.EqCurveMath
import com.bosecontrol.bmap.protocol.EqSettings
import com.bosecontrol.bmap.protocol.SpatialMode
import com.bosecontrol.bmap.protocol.UniversalPresetAdapter
import com.bosecontrol.bmap.theme.ThemeMode
import com.bosecontrol.bmap.transport.LinkPolicy
import com.bosecontrol.bmap.transport.TransportKind
import com.bosecontrol.bmap.update.ReleaseMetadata
import com.bosecontrol.bmap.update.UpdateUiState
import com.bosecontrol.data.BoseControllerRepository
import com.bosecontrol.data.HeadphoneUiState
import com.bosecontrol.ui.components.*
import com.bosecontrol.ui.theme.OneUiTheme
import com.bosecontrol.ui.theme.OneUiTokens
import com.bosecontrol.ui.theme.tabular
import com.bosecontrol.update.AppUpdateHost
import kotlinx.coroutines.launch

private enum class CompactTab(val label: String, val icon: ImageVector) {
    CONTROL("홈", Icons.Rounded.Headphones),
    EQ("사운드", Icons.Rounded.GraphicEq),
    DEVICE("설정", Icons.Rounded.Tune)
}

@Composable
fun BoseControlApp(
    repository: BoseControllerRepository,
    hasBluetoothPermission: Boolean,
    onRequestPermissions: () -> Unit,
    updateHost: AppUpdateHost,
    adState: AdUiState,
    proState: ProUiState,
    pendingPaywallFeature: String?,
    onConsumePendingPaywall: () -> Unit,
    onPurchasePro: () -> Unit,
    onRestorePro: () -> Unit,
    onWatchRewardedForProTrial: () -> Unit,
    onOpenAdPrivacyOptions: () -> Unit
) {
    val state by repository.state.collectAsStateWithLifecycle()
    val updateState by updateHost.state
    val showUpdateSheet by updateHost.showUpdateSheet
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by remember { mutableStateOf(CompactTab.CONTROL) }
    var editingPreset by remember { mutableStateOf<SituationPreset?>(null) }
    var showAddPresetSheet by remember { mutableStateOf(false) }
    var editingEqPreset by remember { mutableStateOf<EqPreset?>(null) }
    var showAddEqSheet by remember { mutableStateOf(false) }
    var editingTenBandPreset by remember { mutableStateOf<TenBandEqPreset?>(null) }
    var showAddTenBandSheet by remember { mutableStateOf(false) }
    var eqPanelMode by remember { mutableStateOf(EqPanelMode.HEADPHONE_3_BAND) }
    var showDevicePickerSheet by remember { mutableStateOf(false) }
    var showProPaywall by remember { mutableStateOf(false) }
    var paywallFeatureLabel by remember { mutableStateOf<String?>(null) }

    val proUnlocked = proState.hasProAccess
    fun openPaywall(featureLabel: String? = null) {
        paywallFeatureLabel = featureLabel
        showProPaywall = true
    }

    // Shared Pro-gated actions (github flavor is always unlocked; play Free users see clean One UI 7 Paywall)
    val gatedAddPreset: () -> Unit = {
        if (proUnlocked) showAddPresetSheet = true else openPaywall("나만의 프리셋 추가")
    }
    val gatedEditPreset: (SituationPreset) -> Unit = { preset ->
        if (proUnlocked) editingPreset = preset else openPaywall("프리셋 편집")
    }
    val gatedOverwritePreset: (String) -> Unit = { id ->
        if (proUnlocked) {
            repository.overwriteSituationPresetWithCurrent(id)
            scope.launch { snackbarHostState.showSnackbar("현재 설정으로 저장했어요") }
        } else {
            openPaywall("프리셋 수정")
        }
    }
    val gatedSaveCurrentEq: () -> Unit = {
        if (proUnlocked) showAddEqSheet = true else openPaywall("나만의 EQ 저장")
    }
    val gatedEditEqPreset: (EqPreset) -> Unit = { preset ->
        if (proUnlocked) editingEqPreset = preset else openPaywall("EQ 프리셋 편집")
    }
    val gatedTenBandEnabled: (Boolean) -> Unit = { enabled ->
        if (!enabled || proUnlocked) repository.setTenBandEnabled(enabled) else openPaywall("세부 10밴드 EQ")
    }
    val gatedTenBandAutoPreamp: (Boolean) -> Unit = { enabled ->
        if (proUnlocked) repository.setTenBandAutoPreamp(enabled) else openPaywall("세부 10밴드 EQ")
    }
    val gatedTenBandManualPreamp: (Float) -> Unit = { db ->
        if (proUnlocked) repository.setTenBandManualPreamp(db) else openPaywall("세부 10밴드 EQ")
    }
    val gatedTenBandLimiter: (Boolean) -> Unit = { enabled ->
        if (proUnlocked) repository.setTenBandLimiterEnabled(enabled) else openPaywall("세부 10밴드 EQ")
    }
    val gatedTenBandBandChanged: (Int, Float) -> Unit = { idx, db ->
        if (proUnlocked) repository.updateTenBandSingleBand(idx, db) else openPaywall("세부 10밴드 EQ")
    }
    val gatedSelectTenBandPreset: (TenBandEqPreset) -> Unit = { preset ->
        if (proUnlocked) repository.applyTenBandPreset(preset) else openPaywall("세부 10밴드 EQ")
    }
    val gatedEditTenBandPreset: (TenBandEqPreset) -> Unit = { preset ->
        if (proUnlocked) editingTenBandPreset = preset else openPaywall("세부 EQ 편집")
    }
    val gatedSaveNewTenBandPreset: () -> Unit = {
        if (proUnlocked) showAddTenBandSheet = true else openPaywall("세부 EQ 저장")
    }
    val gatedOverwriteTenBandPreset: (String) -> Unit = { id ->
        if (proUnlocked) {
            repository.overwriteTenBandPresetWithCurrent(id)
            scope.launch { snackbarHostState.showSnackbar("현재 EQ 설정으로 저장했어요") }
        } else {
            openPaywall("세부 EQ 수정")
        }
    }
    val gatedResetTenBandFlat: () -> Unit = {
        if (proUnlocked) repository.resetTenBandToFlat() else openPaywall("세부 10밴드 EQ")
    }

    LaunchedEffect(pendingPaywallFeature) {
        if (pendingPaywallFeature != null) {
            if (proState.isPlayFlavor && !proState.hasProAccess) {
                openPaywall(pendingPaywallFeature)
            }
            onConsumePendingPaywall()
        }
    }

    // Automatically default to Android 10-band precision EQ on devices without [1.7] 3-band EQ (e.g. QC35 / QC35 II)
    LaunchedEffect(state.capabilities.supportsThreeBandEq) {
        if (!state.capabilities.supportsThreeBandEq) {
            eqPanelMode = EqPanelMode.PRECISION_10_BAND
        }
    }

    LaunchedEffect(hasBluetoothPermission) {
        if (hasBluetoothPermission) {
            repository.refreshBondedDevices()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .displayCutoutPadding()
    ) {
        val isExpanded = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                OneUiAiryHeader(
                    isBusy = state.isBusy || state.isConnecting,
                    connected = state.connected,
                    proState = proState,
                    onProClick = { openPaywall(null) },
                    showUpdateButton = updateHost.supportsInAppApkInstall,
                    updateState = updateState,
                    onUpdateClick = { updateHost.onTopBarUpdateClicked() },
                    onDeviceClick = {
                        repository.refreshBondedDevices()
                        showDevicePickerSheet = true
                    },
                    onSyncClick = {
                        scope.launch {
                            if (state.connected) {
                                repository.refreshStatus()
                            } else {
                                repository.ensureConnected()
                            }
                        }
                    }
                )
            },
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    FlavorAdaptiveBannerSlot(
                        adState = adState,
                        hasProAccess = proState.hasProAccess,
                        onHideAdsClicked = { openPaywall("광고 제거") },
                        modifier = if (isExpanded) Modifier.navigationBarsPadding() else Modifier
                    )
                    if (!isExpanded) {
                        OneUiMinimalBottomBar(
                            selected = selectedTab,
                            onSelect = { selectedTab = it }
                        )
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                if (!hasBluetoothPermission) {
                    OneUiPermissionCard(onRequestPermissions)
                }

                state.warningNotice?.let { notice ->
                    OneUiNoticeBanner(
                        notice = notice,
                        onDismiss = { repository.clearNotices() }
                    )
                }

                if (isExpanded) {
                    // Fold8 unfolded / Tab S9 Ultra: Adaptive 2-pane One UI 7 dashboard
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1.05f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(top = 6.dp, bottom = 28.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OneUiSectionHeader("연결 기기")
                                HeroDeviceCard(
                                    state = state,
                                    onConnect = { scope.launch { repository.ensureConnected() } },
                                    onDisconnect = { scope.launch { repository.disconnect() } },
                                    onRefresh = { scope.launch { repository.refreshStatus() } },
                                    onOpenDevicePicker = {
                                        repository.refreshBondedDevices()
                                        showDevicePickerSheet = true
                                    }
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OneUiSectionHeader("노이즈 캔슬링")
                                AncAndSpatialControlCard(
                                    state = state,
                                    onAncCommit = { lvl ->
                                        repository.submitAncLevel(lvl) { err ->
                                            scope.launch { snackbarHostState.showSnackbar(err) }
                                        }
                                    },
                                    onAnrSelect = { mode ->
                                        repository.submitAnrMode(mode) { err ->
                                            scope.launch { snackbarHostState.showSnackbar(err) }
                                        }
                                    },
                                    onAncToggle = { on ->
                                        repository.submitAncToggle(on) { err ->
                                            scope.launch { snackbarHostState.showSnackbar(err) }
                                        }
                                    },
                                    onSpatialSelect = { mode ->
                                        repository.submitSpatialMode(mode) { err ->
                                            scope.launch { snackbarHostState.showSnackbar(err) }
                                        }
                                    },
                                    onWindToggle = { on ->
                                        repository.submitWindBlock(on) { err ->
                                            scope.launch { snackbarHostState.showSnackbar(err) }
                                        }
                                    },
                                    onActiveSenseToggle = { on ->
                                        repository.submitActiveSense(on) { err ->
                                            scope.launch { snackbarHostState.showSnackbar(err) }
                                        }
                                    }
                                )
                            }
                            SituationPresetsSection(
                                state = state,
                                columns = 3,
                                proUnlocked = proUnlocked,
                                onApply = { p ->
                                    repository.submitSituationPreset(p) { err ->
                                        scope.launch { snackbarHostState.showSnackbar(err) }
                                    }
                                },
                                onOverwriteCurrent = gatedOverwritePreset,
                                onEdit = gatedEditPreset,
                                onAdd = gatedAddPreset,
                                onRestoreDefaults = { repository.restoreDefaultSituationPresets() }
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(0.95f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(top = 6.dp, bottom = 28.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            AppearanceGroupedSection(
                                themeMode = state.themeMode,
                                onThemeModeChange = { repository.setThemeMode(it) }
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OneUiSectionHeader("사운드")
                                SoundEqSection(
                                    state = state,
                                    eqPanelMode = eqPanelMode,
                                    proUnlocked = proUnlocked,
                                    onOpenProPaywall = { openPaywall("세부 10밴드 EQ") },
                                    onEqPanelModeChange = { eqPanelMode = it },
                                    onApplyEq = { eq, id ->
                                        repository.submitEq(eq, id) { err ->
                                            scope.launch { snackbarHostState.showSnackbar(err) }
                                        }
                                    },
                                    onSaveCurrentEq = gatedSaveCurrentEq,
                                    onEditEqPreset = gatedEditEqPreset,
                                    onRestoreDefaults = { repository.restoreDefaultEqPresets() },
                                    onTenBandEnabledChange = gatedTenBandEnabled,
                                    onTenBandAutoPreampChange = gatedTenBandAutoPreamp,
                                    onTenBandManualPreampChange = gatedTenBandManualPreamp,
                                    onTenBandLimiterChange = gatedTenBandLimiter,
                                    onTenBandBandChanged = gatedTenBandBandChanged,
                                    onSelectTenBandPreset = gatedSelectTenBandPreset,
                                    onEditTenBandPreset = gatedEditTenBandPreset,
                                    onSaveNewTenBandPreset = gatedSaveNewTenBandPreset,
                                    onOverwriteTenBandPreset = gatedOverwriteTenBandPreset,
                                    onResetTenBandFlat = gatedResetTenBandFlat,
                                    onRestoreTenBandDefaults = { repository.restoreDefaultTenBandPresets() }
                                )
                            }
                            DeviceSettingsGroupedSection(
                                state = state,
                                onOpenDevicePicker = {
                                    repository.refreshBondedDevices()
                                    showDevicePickerSheet = true
                                },
                                onProfileOverrideChange = { repository.setManualProfileOverride(it) },
                                onLinkPolicyChange = { repository.setLinkPolicy(it) },
                                onMultipointChange = { on -> scope.launch { repository.setMultipoint(on) } },
                                onSidetoneChange = { lvl -> scope.launch { repository.setSidetone(lvl) } },
                                onRouteAudio = { mac -> scope.launch { repository.routeAudioToDevice(mac) } }
                            )
                            if (proState.isPlayFlavor) {
                                ProAndAdGroupedSection(
                                    proState = proState,
                                    adState = adState,
                                    onOpenPaywall = { openPaywall(null) },
                                    onWatchRewarded = onWatchRewardedForProTrial,
                                    onRestorePro = onRestorePro,
                                    onOpenPrivacyOptions = onOpenAdPrivacyOptions
                                )
                            }
                            UpdateGroupedSection(
                                updateState = updateState,
                                supportsInAppApkInstall = updateHost.supportsInAppApkInstall,
                                onCheck = { updateHost.onManualCheckRequested() },
                                onDownloadAndInstall = { updateHost.onDownloadAndInstall(it) },
                                onOpenReleasePage = { updateHost.onOpenStoreOrReleasePage(it) }
                            )
                            DiagnosticsGroupedSection(
                                state = state,
                                onRunAndCopy = {
                                    scope.launch {
                                        val report = repository.runDiagnostics()
                                        copyToClipboard(context, "${BuildConfig.APP_DISPLAY_NAME} 연결 로그", report)
                                        snackbarHostState.showSnackbar("연결 로그를 복사했어요 (기기 고유번호 제외)")
                                    }
                                },
                                onCopy = { text ->
                                    copyToClipboard(context, "${BuildConfig.APP_DISPLAY_NAME} 연결 로그", text)
                                    scope.launch { snackbarHostState.showSnackbar("로그를 복사했어요") }
                                },
                                onShare = { text -> shareText(context, text) }
                            )
                        }
                    }
                } else {
                    // Fold8 cover / phone: Single-column One UI 7 layout
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp)
                            .padding(top = 4.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        when (selectedTab) {
                            CompactTab.CONTROL -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OneUiSectionHeader("연결 기기")
                                    HeroDeviceCard(
                                        state = state,
                                        onConnect = { scope.launch { repository.ensureConnected() } },
                                        onDisconnect = { scope.launch { repository.disconnect() } },
                                        onRefresh = { scope.launch { repository.refreshStatus() } },
                                        onOpenDevicePicker = {
                                            repository.refreshBondedDevices()
                                            showDevicePickerSheet = true
                                        }
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OneUiSectionHeader("노이즈 캔슬링")
                                    AncAndSpatialControlCard(
                                        state = state,
                                        onAncCommit = { lvl ->
                                            repository.submitAncLevel(lvl) { err ->
                                                scope.launch { snackbarHostState.showSnackbar(err) }
                                            }
                                        },
                                        onAnrSelect = { mode ->
                                            repository.submitAnrMode(mode) { err ->
                                                scope.launch { snackbarHostState.showSnackbar(err) }
                                            }
                                        },
                                        onAncToggle = { on ->
                                            repository.submitAncToggle(on) { err ->
                                                scope.launch { snackbarHostState.showSnackbar(err) }
                                            }
                                        },
                                        onSpatialSelect = { mode ->
                                            repository.submitSpatialMode(mode) { err ->
                                                scope.launch { snackbarHostState.showSnackbar(err) }
                                            }
                                        },
                                        onWindToggle = { on ->
                                            repository.submitWindBlock(on) { err ->
                                                scope.launch { snackbarHostState.showSnackbar(err) }
                                            }
                                        },
                                        onActiveSenseToggle = { on ->
                                            repository.submitActiveSense(on) { err ->
                                                scope.launch { snackbarHostState.showSnackbar(err) }
                                            }
                                        }
                                    )
                                }
                                SituationPresetsSection(
                                    state = state,
                                    columns = 2,
                                    proUnlocked = proUnlocked,
                                    onApply = { p ->
                                        repository.submitSituationPreset(p) { err ->
                                            scope.launch { snackbarHostState.showSnackbar(err) }
                                        }
                                    },
                                    onOverwriteCurrent = gatedOverwritePreset,
                                    onEdit = gatedEditPreset,
                                    onAdd = gatedAddPreset,
                                    onRestoreDefaults = { repository.restoreDefaultSituationPresets() }
                                )
                            }

                            CompactTab.EQ -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OneUiSectionHeader("사운드")
                                    SoundEqSection(
                                        state = state,
                                        eqPanelMode = eqPanelMode,
                                        proUnlocked = proUnlocked,
                                        onOpenProPaywall = { openPaywall("세부 10밴드 EQ") },
                                        onEqPanelModeChange = { eqPanelMode = it },
                                        onApplyEq = { eq, id ->
                                            repository.submitEq(eq, id) { err ->
                                                scope.launch { snackbarHostState.showSnackbar(err) }
                                            }
                                        },
                                        onSaveCurrentEq = gatedSaveCurrentEq,
                                        onEditEqPreset = gatedEditEqPreset,
                                        onRestoreDefaults = { repository.restoreDefaultEqPresets() },
                                        onTenBandEnabledChange = gatedTenBandEnabled,
                                        onTenBandAutoPreampChange = gatedTenBandAutoPreamp,
                                        onTenBandManualPreampChange = gatedTenBandManualPreamp,
                                        onTenBandLimiterChange = gatedTenBandLimiter,
                                        onTenBandBandChanged = gatedTenBandBandChanged,
                                        onSelectTenBandPreset = gatedSelectTenBandPreset,
                                        onEditTenBandPreset = gatedEditTenBandPreset,
                                        onSaveNewTenBandPreset = gatedSaveNewTenBandPreset,
                                        onOverwriteTenBandPreset = gatedOverwriteTenBandPreset,
                                        onResetTenBandFlat = gatedResetTenBandFlat,
                                        onRestoreTenBandDefaults = { repository.restoreDefaultTenBandPresets() }
                                    )
                                }
                            }

                            CompactTab.DEVICE -> {
                                AppearanceGroupedSection(
                                    themeMode = state.themeMode,
                                    onThemeModeChange = { repository.setThemeMode(it) }
                                )
                                DeviceSettingsGroupedSection(
                                    state = state,
                                    onOpenDevicePicker = {
                                        repository.refreshBondedDevices()
                                        showDevicePickerSheet = true
                                    },
                                    onProfileOverrideChange = { repository.setManualProfileOverride(it) },
                                    onLinkPolicyChange = { repository.setLinkPolicy(it) },
                                    onMultipointChange = { on -> scope.launch { repository.setMultipoint(on) } },
                                    onSidetoneChange = { lvl -> scope.launch { repository.setSidetone(lvl) } },
                                    onRouteAudio = { mac -> scope.launch { repository.routeAudioToDevice(mac) } }
                                )
                                if (proState.isPlayFlavor) {
                                    ProAndAdGroupedSection(
                                        proState = proState,
                                        adState = adState,
                                        onOpenPaywall = { openPaywall(null) },
                                        onWatchRewarded = onWatchRewardedForProTrial,
                                        onRestorePro = onRestorePro,
                                        onOpenPrivacyOptions = onOpenAdPrivacyOptions
                                    )
                                }
                                UpdateGroupedSection(
                                    updateState = updateState,
                                    supportsInAppApkInstall = updateHost.supportsInAppApkInstall,
                                    onCheck = { updateHost.onManualCheckRequested() },
                                    onDownloadAndInstall = { updateHost.onDownloadAndInstall(it) },
                                    onOpenReleasePage = { updateHost.onOpenStoreOrReleasePage(it) }
                                )
                                DiagnosticsGroupedSection(
                                    state = state,
                                    onRunAndCopy = {
                                        scope.launch {
                                            val report = repository.runDiagnostics()
                                            copyToClipboard(context, "${BuildConfig.APP_DISPLAY_NAME} 연결 로그", report)
                                            snackbarHostState.showSnackbar("연결 로그를 복사했어요 (기기 고유번호 제외)")
                                        }
                                    },
                                    onCopy = { text ->
                                        copyToClipboard(context, "${BuildConfig.APP_DISPLAY_NAME} 연결 로그", text)
                                        scope.launch { snackbarHostState.showSnackbar("로그를 복사했어요") }
                                    },
                                    onShare = { text -> shareText(context, text) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // One UI 7 ModalBottomSheets
    if (showAddPresetSheet || editingPreset != null) {
        SituationPresetEditorSheet(
            initial = editingPreset,
            currentAudio = state.audioSettings,
            currentEq = state.eqSettings,
            tenBandPresets = state.tenBandPresets,
            currentTenBandPresetId = state.activeTenBandPresetId,
            onDismiss = {
                showAddPresetSheet = false
                editingPreset = null
            },
            onSave = { preset ->
                repository.upsertSituationPreset(preset)
                showAddPresetSheet = false
                editingPreset = null
            },
            onDelete = editingPreset?.let {
                { id ->
                    repository.deleteSituationPreset(id)
                    editingPreset = null
                }
            }
        )
    }

    if (showAddTenBandSheet || editingTenBandPreset != null) {
        TenBandPresetEditorSheet(
            initial = editingTenBandPreset,
            currentSettings = state.tenBandSettings,
            onDismiss = {
                showAddTenBandSheet = false
                editingTenBandPreset = null
            },
            onSave = { preset ->
                repository.upsertTenBandPreset(preset)
                showAddTenBandSheet = false
                editingTenBandPreset = null
            },
            onDelete = editingTenBandPreset?.let {
                { id ->
                    repository.deleteTenBandPreset(id)
                    editingTenBandPreset = null
                }
            }
        )
    }

    if (showAddEqSheet || editingEqPreset != null) {
        EqPresetEditorSheet(
            initial = editingEqPreset,
            currentEq = state.eqSettings,
            onDismiss = {
                showAddEqSheet = false
                editingEqPreset = null
            },
            onSave = { eqPreset ->
                repository.upsertEqPreset(eqPreset)
                showAddEqSheet = false
                editingEqPreset = null
            },
            onDelete = editingEqPreset?.let {
                { id ->
                    repository.deleteEqPreset(id)
                    editingEqPreset = null
                }
            }
        )
    }

    if (showDevicePickerSheet) {
        DevicePickerSheet(
            bondedDevices = state.bondedDevices,
            selectedMac = state.selectedDeviceMac,
            linkPolicy = state.linkPolicy,
            onRefreshBonded = { repository.refreshBondedDevices() },
            onSelectDevice = { mac ->
                repository.selectDeviceMac(mac)
                scope.launch { repository.ensureConnected(forceReconnect = true) }
            },
            onLinkPolicyChange = { repository.setLinkPolicy(it) },
            onDismiss = { showDevicePickerSheet = false }
        )
    }

    if (showUpdateSheet && updateHost.supportsInAppApkInstall) {
        AppUpdateDialog(
            updateState = updateState,
            onDismiss = { updateHost.dismissSheet() },
            onRecheck = { updateHost.onManualCheckRequested() },
            onDownloadAndInstall = { updateHost.onDownloadAndInstall(it) },
            onOpenReleasePage = { updateHost.onOpenStoreOrReleasePage(it) }
        )
    }

    if (showProPaywall && proState.isPlayFlavor) {
        QctapProPaywallSheet(
            proState = proState,
            triggeredFeatureLabel = paywallFeatureLabel,
            onPurchaseClick = { onPurchasePro() },
            onWatchTrialAdClick = {
                showProPaywall = false
                onWatchRewardedForProTrial()
            },
            onRestoreClick = { onRestorePro() },
            onDismiss = {
                showProPaywall = false
                paywallFeatureLabel = null
            }
        )
    }
}

@Composable
private fun OneUiAiryHeader(
    isBusy: Boolean,
    connected: Boolean,
    proState: ProUiState,
    onProClick: () -> Unit,
    showUpdateButton: Boolean,
    updateState: UpdateUiState,
    onUpdateClick: () -> Unit,
    onDeviceClick: () -> Unit,
    onSyncClick: () -> Unit
) {
    val chrome = OneUiTheme.chrome
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QcBoldMarkMiniSymbol(modifier = Modifier.size(26.dp))
            val primaryColor = MaterialTheme.colorScheme.primary
            val baseColor = MaterialTheme.colorScheme.onBackground
            val wordmark = remember(primaryColor, baseColor) {
                buildAnnotatedString {
                    if (BuildConfig.IS_PLAY_FLAVOR) {
                        withStyle(SpanStyle(color = baseColor, fontWeight = FontWeight.ExtraBold)) {
                            append("QC")
                        }
                        withStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.SemiBold)) {
                            append("Tap")
                        }
                    } else {
                        withStyle(SpanStyle(color = baseColor, fontWeight = FontWeight.ExtraBold)) {
                            append("Bose")
                        }
                        withStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.SemiBold)) {
                            append("Control")
                        }
                    }
                }
            }
            Text(
                text = wordmark,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (proState.isPlayFlavor) {
                val proBg = when {
                    proState.isPurchased -> MaterialTheme.colorScheme.secondaryContainer
                    proState.isTrialActive -> MaterialTheme.colorScheme.tertiaryContainer
                    else -> MaterialTheme.colorScheme.primaryContainer
                }
                val proFg = when {
                    proState.isPurchased -> MaterialTheme.colorScheme.onSecondaryContainer
                    proState.isTrialActive -> MaterialTheme.colorScheme.onTertiaryContainer
                    else -> MaterialTheme.colorScheme.onPrimaryContainer
                }
                Surface(
                    onClick = onProClick,
                    shape = CircleShape,
                    color = proBg,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (proState.isPurchased) Icons.Rounded.Verified else Icons.Rounded.WorkspacePremium,
                            contentDescription = "QCTap Pro",
                            tint = proFg,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = when {
                                proState.isPurchased -> "Pro"
                                proState.isTrialActive -> "체험 중"
                                else -> "Pro"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = proFg,
                            maxLines = 1
                        )
                    }
                }
            }

            if (showUpdateButton) {
                TopBarUpdateButton(
                    updateState = updateState,
                    onClick = onUpdateClick
                )
            }

            Surface(
                onClick = onDeviceClick,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, chrome.cardBorder),
                shadowElevation = chrome.tileShadowElevation,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (connected) Icons.Rounded.BluetoothConnected else Icons.Rounded.Bluetooth,
                        contentDescription = "기기 변경",
                        tint = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Surface(
                onClick = onSyncClick,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, chrome.cardBorder),
                shadowElevation = chrome.tileShadowElevation,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "새로고침",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OneUiMinimalBottomBar(
    selected: CompactTab,
    onSelect: (CompactTab) -> Unit
) {
    val chrome = OneUiTheme.chrome
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = if (chrome.isDark) 0.dp else 8.dp,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            HorizontalDivider(color = chrome.bottomBarBorder, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompactTab.entries.forEach { tab ->
                    val isSelected = tab == selected
                    val pillColor by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "navPill_${tab.name}"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "navContent_${tab.name}"
                    )

                    Surface(
                        onClick = { onSelect(tab) },
                        shape = CircleShape,
                        color = pillColor,
                        border = if (isSelected) {
                            BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = if (chrome.isDark) 0.40f else 0.28f)
                            )
                        } else null,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(tab.icon, contentDescription = tab.label, tint = contentColor, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = contentColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OneUiPermissionCard(onRequest: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "기기를 연결하려면 블루투스 권한이 필요해요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(10.dp))
            Button(onClick = onRequest, shape = CircleShape) {
                Text("허용")
            }
        }
    }
}

@Composable
private fun OneUiNoticeBanner(notice: String, onDismiss: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                notice,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "닫기", modifier = Modifier.size(16.dp))
            }
        }
    }
}

/**
 * Signature Galaxy Wearable / SmartThings-inspired Hero Device Card (28.dp corners)
 * with custom Bose QC Ultra 2 over-ear headphone silhouette, tabular battery gauge, and calm actions.
 */
@Composable
private fun HeroDeviceCard(
    state: HeadphoneUiState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRefresh: () -> Unit,
    onOpenDevicePicker: () -> Unit
) {
    val chrome = OneUiTheme.chrome
    Surface(
        shape = RoundedCornerShape(OneUiTokens.HeroCorner),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, chrome.cardBorder),
        shadowElevation = chrome.cardShadowElevation,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Adaptive custom Bose silhouette (Over-Ear Headphones / In-Ear Earbuds / Open-Ear Cuffs)
                BoseDeviceSilhouetteCanvas(
                    category = state.resolvedProfile.category,
                    connected = state.connected,
                    ancLevel = state.audioSettings.cncLevel,
                    modifier = Modifier.size(84.dp)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = state.deviceName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    // Connection status badge
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        state.connected -> MaterialTheme.colorScheme.secondary
                                        state.isConnecting -> MaterialTheme.colorScheme.tertiary
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                    }
                                )
                        )
                        Text(
                            text = when {
                                state.connected -> "연결됨"
                                state.isConnecting -> "연결 중..."
                                else -> "연결 안 됨"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Large tabular battery readout + slim gauge bar
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = state.batteryPercent?.let { "$it%" } ?: "--%",
                            style = MaterialTheme.typography.headlineSmall.tabular(),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (state.isCharging) {
                            Icon(
                                Icons.Rounded.Bolt,
                                contentDescription = "충전 중",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        val pct = (state.batteryPercent ?: 0).coerceIn(0, 100) / 100f
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(chrome.trackStrong)
                        ) {
                            if (state.batteryPercent != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(pct)
                                        .clip(CircleShape)
                                        .background(
                                            if (pct <= 0.15f) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.secondary
                                        )
                                )
                            }
                        }
                    }

                    // Multi-component earbud battery breakdown (L / R / Case)
                    val batInfo = state.batteryInfo
                    if (batInfo != null && batInfo.hasEarbudComponents) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            batInfo.leftPercent?.let { l ->
                                EarbudBatteryMiniPill("L $l%")
                            }
                            batInfo.rightPercent?.let { r ->
                                EarbudBatteryMiniPill("R $r%")
                            }
                            batInfo.casePercent?.let { c ->
                                EarbudBatteryMiniPill("케이스 $c%")
                            }
                        }
                    }
                }
            }

            // Clean capsule action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state.connected) {
                    FilledTonalButton(
                        onClick = onRefresh,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("새로고침")
                    }
                    OutlinedButton(
                        onClick = onDisconnect,
                        shape = CircleShape
                    ) {
                        Text("연결 끊기")
                    }
                } else {
                    Button(
                        onClick = onConnect,
                        enabled = !state.isConnecting,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.BluetoothConnected, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.isConnecting) "연결 중..." else "연결")
                    }
                    FilledTonalButton(
                        onClick = onOpenDevicePicker,
                        shape = CircleShape
                    ) {
                        Text("기기 변경")
                    }
                }
            }

            state.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AncAndSpatialControlCard(
    state: HeadphoneUiState,
    onAncCommit: (Int) -> Unit,
    onAnrSelect: (AnrMode) -> Unit,
    onAncToggle: (Boolean) -> Unit,
    onSpatialSelect: (SpatialMode) -> Unit,
    onWindToggle: (Boolean) -> Unit,
    onActiveSenseToggle: (Boolean) -> Unit
) {
    val caps = state.capabilities
    val showAncSection = caps.supportsAnyAnc
    val showSpatialSection = caps.supportsSpatial
    val showWindToggle = caps.supportsWindBlock && !caps.supportsDiscreteAnr
    val showActiveSenseToggle = caps.supportsActiveSense

    if (!showAncSection && !showSpatialSection && !showWindToggle && !showActiveSenseToggle) {
        return
    }

    var previewAnc by remember(state.audioSettings.cncLevel) {
        mutableIntStateOf(state.audioSettings.cncLevel)
    }
    val activePresetName = state.situationPresets
        .firstOrNull { it.id == state.activePresetId }?.name
        ?: when {
            caps.supportsDiscreteAnr -> state.anrMode.shortLabelKo
            previewAnc == 0 -> "주변 소리 듣기"
            previewAnc == 10 -> "최대 차단"
            else -> "노이즈 캔슬링"
        }

    OneUiGroupedCard {
        if (showAncSection) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "노이즈 캔슬링",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = activePresetName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (caps.supportsContinuousAnc) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = if (caps.supportsAncToggle && !state.cncAncEnabled) "꺼짐" else "$previewAnc",
                            style = MaterialTheme.typography.headlineMedium.tabular(),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.alignByBaseline()
                        )
                        if (!caps.supportsAncToggle || state.cncAncEnabled) {
                            Text(
                                text = " / 10",
                                style = MaterialTheme.typography.labelLarge.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.alignByBaseline()
                            )
                        }
                    }
                } else if (caps.supportsDiscreteAnr) {
                    Text(
                        text = state.anrMode.shortLabelKo,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (caps.supportsContinuousAnc) {
                OneUiAncCapsuleSlider(
                    level = state.audioSettings.cncLevel,
                    onPreviewChanged = { previewAnc = it },
                    onLevelCommitted = { lvl ->
                        previewAnc = lvl
                        onAncCommit(lvl)
                    },
                    height = 50.dp
                )
            } else if (caps.supportsDiscreteAnr) {
                OneUiAnrSegmentedPill(
                    selected = state.anrMode,
                    onSelect = onAnrSelect
                )
            }

            if (caps.supportsAncToggle) {
                OneUiTogglePill(
                    title = "노이즈 캔슬링",
                    subtitle = "꺼짐",
                    checked = state.cncAncEnabled,
                    icon = Icons.Rounded.NoiseControlOff,
                    onCheckedChange = onAncToggle,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (showSpatialSection) {
            if (showAncSection) Spacer(Modifier.height(2.dp))
            Text(
                text = "공간 음향",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OneUiSpatialSegmentedPill(
                selected = state.audioSettings.spatial,
                onSelect = onSpatialSelect
            )
        }

        if (showWindToggle || showActiveSenseToggle) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (showWindToggle) {
                    OneUiTogglePill(
                        title = "바람 소리 줄이기",
                        subtitle = "꺼짐",
                        checked = state.audioSettings.windBlock,
                        icon = Icons.Rounded.Air,
                        onCheckedChange = onWindToggle,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (showActiveSenseToggle) {
                    OneUiTogglePill(
                        title = "큰 소리 자동 조절",
                        subtitle = "꺼짐",
                        checked = state.audioSettings.autoCnc,
                        icon = Icons.Rounded.Hearing,
                        onCheckedChange = onActiveSenseToggle,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun EarbudBatteryMiniPill(text: String) {
    val chrome = OneUiTheme.chrome
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.75.dp, chrome.cardBorder)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.tabular(),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

/**
 * Focal Point #2: One UI 7 Quick Panel Squircle Grid for 6+ Situation Presets.
 */
@Composable
private fun SituationPresetsSection(
    state: HeadphoneUiState,
    columns: Int,
    proUnlocked: Boolean,
    onApply: (SituationPreset) -> Unit,
    onOverwriteCurrent: (String) -> Unit,
    onEdit: (SituationPreset) -> Unit,
    onAdd: () -> Unit,
    onRestoreDefaults: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OneUiSectionHeader(
            title = "프리셋",
            trailing = {
                TextButton(
                    onClick = onAdd,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        if (proUnlocked) Icons.Rounded.Add else Icons.Rounded.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text("추가", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(
                    onClick = onRestoreDefaults,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        "기본 복원",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )

        val rows = state.situationPresets.chunked(columns)
        rows.forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowItems.forEach { preset ->
                    SituationSquircleTile(
                        preset = preset,
                        metadataSummary = UniversalPresetAdapter.formatPresetMetadataSummary(preset, state.capabilities),
                        isActive = state.activePresetId == preset.id,
                        onClick = { onApply(preset) },
                        onOverwrite = { onOverwriteCurrent(preset.id) },
                        onEdit = { onEdit(preset) },
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(columns - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SituationSquircleTile(
    preset: SituationPreset,
    metadataSummary: String,
    isActive: Boolean,
    onClick: () -> Unit,
    onOverwrite: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val chrome = OneUiTheme.chrome

    val bgColor by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "presetTileBg_${preset.id}"
    )
    val iconCircleBg by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "presetIconBg_${preset.id}"
    )
    val iconTint by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "presetIconTint_${preset.id}"
    )

    Surface(
        shape = RoundedCornerShape(OneUiTokens.TileCorner),
        color = bgColor,
        border = if (isActive) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
        } else {
            BorderStroke(1.dp, chrome.cardBorder)
        },
        shadowElevation = if (isActive) 0.dp else chrome.tileShadowElevation,
        tonalElevation = 0.dp,
        modifier = modifier
            .clip(RoundedCornerShape(OneUiTokens.TileCorner))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { onEdit() }
            )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(iconCircleBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = presetIcon(preset.iconKey),
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = if (isActive) Icons.Rounded.CheckCircle else Icons.Rounded.MoreHoriz,
                            contentDescription = "프리셋 메뉴",
                            tint = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("현재 설정으로 저장") },
                            onClick = {
                                menuExpanded = false
                                onOverwrite()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("편집") },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            }
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = preset.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = metadataSummary,
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = if (isActive) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun presetIcon(key: String): ImageVector = when (key) {
    "bus" -> Icons.Rounded.DirectionsBus
    "subway" -> Icons.Rounded.Subway
    "focus" -> Icons.Rounded.SelfImprovement
    "cinema" -> Icons.Rounded.Movie
    "walk" -> Icons.AutoMirrored.Rounded.DirectionsWalk
    "cafe" -> Icons.Rounded.LocalCafe
    "aware" -> Icons.Rounded.Hearing
    else -> Icons.Rounded.Tune
}

/**
 * Focal Point #3: Live Cubic Bézier EQ Curve + Horizontal 7 Optimal EQ Filter Pills + 3-Band Capsule Sliders.
 */
@Composable
private fun SoundEqSection(
    state: HeadphoneUiState,
    eqPanelMode: EqPanelMode,
    proUnlocked: Boolean,
    onOpenProPaywall: () -> Unit,
    onEqPanelModeChange: (EqPanelMode) -> Unit,
    onApplyEq: (EqSettings, String?) -> Unit,
    onSaveCurrentEq: () -> Unit,
    onEditEqPreset: (EqPreset) -> Unit,
    onRestoreDefaults: () -> Unit,
    onTenBandEnabledChange: (Boolean) -> Unit,
    onTenBandAutoPreampChange: (Boolean) -> Unit,
    onTenBandManualPreampChange: (Float) -> Unit,
    onTenBandLimiterChange: (Boolean) -> Unit,
    onTenBandBandChanged: (Int, Float) -> Unit,
    onSelectTenBandPreset: (TenBandEqPreset) -> Unit,
    onEditTenBandPreset: (TenBandEqPreset) -> Unit,
    onSaveNewTenBandPreset: () -> Unit,
    onOverwriteTenBandPreset: (String) -> Unit,
    onResetTenBandFlat: () -> Unit,
    onRestoreTenBandDefaults: () -> Unit
) {
    var previewEq by remember(state.eqSettings) { mutableStateOf(state.eqSettings) }
    val selectedPreset = state.eqPresets.firstOrNull {
        state.activeEqPresetId == it.id || previewEq == it.eq
    }
    val showCinemaTip = EqCurveMath.shouldShowCinemaSpatialTip(
        activeEqPresetId = selectedPreset?.id ?: state.activeEqPresetId,
        eq = previewEq,
        spatial = state.audioSettings.spatial
    )

    val chrome = OneUiTheme.chrome
    OneUiGroupedCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "이퀄라이저",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (eqPanelMode == EqPanelMode.HEADPHONE_3_BAND) {
                        selectedPreset?.name ?: "직접 설정"
                    } else {
                        if (state.tenBandEnabled) "켜짐" else "꺼짐"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (eqPanelMode == EqPanelMode.HEADPHONE_3_BAND) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(
                        onClick = onSaveCurrentEq,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("저장", style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(
                        onClick = onRestoreDefaults,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            "기본 복원",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        val supportsThreeBand = state.capabilities.supportsThreeBandEq
        val effectiveMode = if (supportsThreeBand) eqPanelMode else EqPanelMode.PRECISION_10_BAND

        if (supportsThreeBand) {
            OneUiEqModeSegmentedSwitch(
                selected = effectiveMode,
                tenBandActive = state.tenBandEnabled,
                onSelect = onEqPanelModeChange
            )
        } else {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "${state.resolvedProfile.shortBadge}는 세부 10밴드 EQ만 사용할 수 있어요.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        if (effectiveMode == EqPanelMode.PRECISION_10_BAND) {
            if (!proUnlocked) {
                Surface(
                    onClick = onOpenProPaywall,
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WorkspacePremium,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(19.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "세부 10밴드 EQ · Pro",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "탭해서 자세히 보기 (24시간 무료 체험)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            TenBandPrecisionEqPanel(
                enabled = state.tenBandEnabled,
                autoPreamp = state.tenBandAutoPreamp,
                manualPreampDb = state.tenBandManualPreampDb,
                limiterEnabled = state.tenBandLimiterEnabled,
                settings = state.tenBandSettings,
                presets = state.tenBandPresets,
                activePresetId = state.activeTenBandPresetId,
                engineStatus = state.tenBandEngineStatus,
                onEnabledChange = onTenBandEnabledChange,
                onAutoPreampChange = onTenBandAutoPreampChange,
                onManualPreampChange = onTenBandManualPreampChange,
                onLimiterChange = onTenBandLimiterChange,
                onBandChanged = onTenBandBandChanged,
                onSelectPreset = onSelectTenBandPreset,
                onEditPreset = onEditTenBandPreset,
                onSaveNewPreset = onSaveNewTenBandPreset,
                onOverwriteActivePreset = onOverwriteTenBandPreset,
                onResetFlat = onResetTenBandFlat,
                onRestoreDefaults = onRestoreTenBandDefaults
            )
        } else {
        // Live Cubic Bézier Curve Visualizer (156.dp)
        OneUiEqCurveVisualizer(eq = previewEq, height = 156.dp)

        // Horizontal scrollable 7 Optimal EQ Presets
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(state.eqPresets, key = { it.id }) { preset ->
                val isSelected = selectedPreset?.id == preset.id
                val chipBg by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "eqChip_${preset.id}"
                )
                val chipFg by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "eqChipFg_${preset.id}"
                )

                Surface(
                    onClick = {
                        previewEq = preset.eq
                        onApplyEq(preset.eq, preset.id)
                    },
                    shape = CircleShape,
                    color = chipBg,
                    contentColor = chipFg,
                    border = if (!isSelected) BorderStroke(0.75.dp, chrome.cardBorder) else null
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = preset.name,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                        Text(
                            text = preset.eq.formatCompact(),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = chipFg.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }

        // Active EQ preset subtitle + edit shortcut
        selectedPreset?.let { preset ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = preset.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = { onEditEqPreset(preset) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text("편집", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // Conditional Cinema + Spatial inline tip banner
        AnimatedVisibility(visible = showCinemaTip) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.TipsAndUpdates,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "공간 음향이 켜져 있어요. 고음을 1단계 낮추면 더 부드럽게 들려요.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // 3-Band One UI Capsule Sliders
        OneUiBandCapsuleSlider(
            label = "저음",
            value = previewEq.bass,
            onPreviewChanged = { previewEq = previewEq.copy(bass = it) },
            onValueCommitted = {
                val updated = previewEq.copy(bass = it)
                previewEq = updated
                onApplyEq(updated, null)
            }
        )
        OneUiBandCapsuleSlider(
            label = "중음",
            value = previewEq.mid,
            onPreviewChanged = { previewEq = previewEq.copy(mid = it) },
            onValueCommitted = {
                val updated = previewEq.copy(mid = it)
                previewEq = updated
                onApplyEq(updated, null)
            }
        )
        OneUiBandCapsuleSlider(
            label = "고음",
            value = previewEq.treble,
            onPreviewChanged = { previewEq = previewEq.copy(treble = it) },
            onValueCommitted = {
                val updated = previewEq.copy(treble = it)
                previewEq = updated
                onApplyEq(updated, null)
            }
        )
        }
    }
}

/**
 * Top Settings card: One UI 7 3-way Theme Mode selector (시스템 | 라이트 | 다크).
 */
@Composable
private fun AppearanceGroupedSection(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = themeMode.resolveDarkTheme(systemDark)
    val badgeText = when (themeMode) {
        ThemeMode.SYSTEM -> if (effectiveDark) "자동 · 다크" else "자동 · 라이트"
        ThemeMode.LIGHT -> "라이트 고정"
        ThemeMode.DARK -> "다크 고정"
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OneUiSectionHeader("화면 테마")

        OneUiGroupedCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "앱 테마",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            OneUiThemeModeSegmentedPill(
                selected = themeMode,
                onSelect = onThemeModeChange
            )

            Text(
                text = themeMode.descriptionKo,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * One UI 7 Grouped Settings List for Device, Multipoint, Sidetone, Paired Sources,
 * and collapsible Advanced Connection Settings (Model & Link Policy).
 */
@Composable
private fun DeviceSettingsGroupedSection(
    state: HeadphoneUiState,
    onOpenDevicePicker: () -> Unit,
    onProfileOverrideChange: (String?) -> Unit,
    onLinkPolicyChange: (LinkPolicy) -> Unit,
    onMultipointChange: (Boolean) -> Unit,
    onSidetoneChange: (Int) -> Unit,
    onRouteAudio: (String) -> Unit
) {
    var advancedExpanded by remember { mutableStateOf(false) }
    val chrome = OneUiTheme.chrome

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OneUiSectionHeader("내 기기")

        OneUiGroupedCard {
            // Target device row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("연결된 기기", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(
                        text = state.deviceName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(onClick = onOpenDevicePicker, shape = CircleShape) {
                    Text("변경")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Multipoint switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("멀티포인트", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(
                        "2대 기기에 동시 연결",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = state.multipointEnabled == true,
                    onCheckedChange = onMultipointChange
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Sidetone pills
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("통화 중 내 목소리", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                val labels = listOf("끔", "약하게", "보통", "크게")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    labels.forEachIndexed { level, label ->
                        val active = (state.sidetone?.level ?: 0) == level
                        Surface(
                            onClick = { onSidetoneChange(level) },
                            shape = CircleShape,
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            border = if (!active) BorderStroke(0.75.dp, chrome.cardBorder) else null,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            if (state.pairedDevices.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("연결된 기기 목록", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    state.pairedDevices.forEach { dev ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    dev.name ?: PrivacyMasker.maskMac(dev.mac),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (dev.isActive) FontWeight.SemiBold else FontWeight.Normal
                                )
                                Text(
                                    if (dev.isActive) "사용 중" else "대기 중",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (dev.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(onClick = { onRouteAudio(dev.mac) }, shape = CircleShape) {
                                Text("전환", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Collapsible Advanced Connection Settings (keeps casual UI calm and jargon-free)
            Surface(
                onClick = { advancedExpanded = !advancedExpanded },
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "고급 연결 설정",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${if (state.manualProfileOverrideId == null) "자동" else state.resolvedProfile.shortBadge} · ${state.linkPolicy.labelKo}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = if (advancedExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(visible = advancedExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Device model selector
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("기기 모델", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                text = if (state.manualProfileOverrideId == null) {
                                    "자동 · ${state.resolvedProfile.shortBadge}"
                                } else {
                                    state.resolvedProfile.shortBadge
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            item(key = "profile_auto") {
                                val isAuto = state.manualProfileOverrideId == null
                                Surface(
                                    onClick = { onProfileOverrideChange(null) },
                                    shape = CircleShape,
                                    color = if (isAuto) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (isAuto) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    border = if (!isAuto) BorderStroke(0.75.dp, chrome.cardBorder) else null
                                ) {
                                    Text(
                                        text = "자동",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isAuto) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                    )
                                }
                            }
                            items(BoseDeviceCatalog.allProfiles, key = { it.id }) { prof ->
                                val active = state.manualProfileOverrideId == prof.id
                                Surface(
                                    onClick = { onProfileOverrideChange(prof.id) },
                                    shape = CircleShape,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    border = if (!active) BorderStroke(0.75.dp, chrome.cardBorder) else null
                                ) {
                                    Text(
                                        text = prof.shortBadge,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Link Policy selector
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("연결 방식", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LinkPolicy.entries.forEach { policy ->
                                val active = state.linkPolicy == policy
                                Surface(
                                    onClick = { onLinkPolicyChange(policy) },
                                    shape = CircleShape,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    border = if (!active) BorderStroke(0.75.dp, chrome.cardBorder) else null,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            policy.labelKo,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            state.linkPolicy.descriptionKo,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticsGroupedSection(
    state: HeadphoneUiState,
    onRunAndCopy: () -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit
) {
    var expandedReport by remember { mutableStateOf(false) }
    val chrome = OneUiTheme.chrome

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OneUiSectionHeader("문제 해결")

        OneUiGroupedCard {
            Text("연결 로그 복사", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                "연결이 안 될 때 문의용 기록을 복사해요. 기기 고유번호는 자동으로 가려져요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FilledTonalButton(
                onClick = onRunAndCopy,
                enabled = !state.isRunningDiagnostics,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (state.isRunningDiagnostics) "로그 만드는 중..." else "연결 로그 복사")
            }

            state.lastDiagnosticReport?.let { report ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(onClick = { onCopy(report) }, shape = CircleShape, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("복사")
                    }
                    FilledTonalButton(onClick = { onShare(report) }, shape = CircleShape, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("공유")
                    }
                    TextButton(onClick = { expandedReport = !expandedReport }) {
                        Text(if (expandedReport) "닫기" else "로그 보기")
                    }
                }

                AnimatedVisibility(visible = expandedReport) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, chrome.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = report,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProAndAdGroupedSection(
    proState: ProUiState,
    adState: AdUiState,
    onOpenPaywall: () -> Unit,
    onWatchRewarded: () -> Unit,
    onRestorePro: () -> Unit,
    onOpenPrivacyOptions: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OneUiSectionHeader("QCTap Pro")

        OneUiGroupedCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            proState.isPurchased -> "QCTap Pro 사용 중"
                            proState.isTrialActive -> "Pro 무료 체험 중"
                            else -> "QCTap Pro"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = when {
                            proState.isPurchased -> "모든 기능을 광고 없이 사용할 수 있어요."
                            proState.isTrialActive -> proState.trialRemainingText
                                ?: "24시간 동안 광고 없이 모든 기능을 사용할 수 있어요."
                            else -> "한 번 결제로 광고 제거 · 세부 EQ · 위젯 평생 사용"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (proState.hasProAccess) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            if (!proState.isPurchased) {
                Button(
                    onClick = onOpenPaywall,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.WorkspacePremium, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("평생 사용하기 · ${proState.ctaPriceText}")
                }

                FilledTonalButton(
                    onClick = onWatchRewarded,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.PlayCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (proState.isTrialActive) "광고 보고 24시간 더 쓰기"
                        else "짧은 광고 보고 24시간 무료 체험"
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "이전에 구매했다면 내역을 불러올 수 있어요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onRestorePro) {
                    Text("구매 내역 복원", style = MaterialTheme.typography.labelMedium)
                }
            }

            if (adState.adsEnabled && !proState.isPurchased) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("맞춤 광고 설정", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(
                            text = "광고 표시 설정을 변경해요.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(onClick = onOpenPrivacyOptions, shape = CircleShape) {
                        Text("설정")
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateGroupedSection(
    updateState: UpdateUiState,
    supportsInAppApkInstall: Boolean,
    onCheck: () -> Unit,
    onDownloadAndInstall: (ReleaseMetadata) -> Unit,
    onOpenReleasePage: (String?) -> Unit
) {
    val releaseInfo = updateState.latestRelease

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OneUiSectionHeader("앱 정보")

        OneUiGroupedCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("앱 버전", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = onCheck,
                    enabled = !updateState.checking && !updateState.downloading,
                    shape = CircleShape
                ) {
                    Text(
                        when {
                            !supportsInAppApkInstall -> "스토어 열기"
                            updateState.checking -> "확인 중..."
                            else -> "업데이트 확인"
                        }
                    )
                }
            }

            if (!supportsInAppApkInstall) {
                Text(
                    text = "Play 스토어에서 최신 버전을 확인해요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                updateState.errorMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                updateState.statusMessage?.let { msg ->
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (updateState.updateAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                    )
                }

                if (updateState.updateAvailable && releaseInfo != null) {
                    if (releaseInfo.releaseNotes.isNotBlank()) {
                        Text(
                            releaseInfo.releaseNotes.take(400),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (updateState.downloading) {
                        LinearProgressIndicator(
                            progress = { updateState.downloadProgress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                        Text(
                            "다운로드 중... ${updateState.downloadProgress}%",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (releaseInfo.apkDownloadUrl != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onDownloadAndInstall(releaseInfo) },
                                shape = CircleShape,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("지금 업데이트")
                            }
                            OutlinedButton(onClick = { onOpenReleasePage(releaseInfo.htmlUrl) }, shape = CircleShape) {
                                Text("변경 내용")
                            }
                        }
                    }
                } else if (releaseInfo != null && !updateState.checking) {
                    TextButton(onClick = { onOpenReleasePage(releaseInfo.htmlUrl) }) {
                        Text("변경 내용 보기 (${releaseInfo.tagName})")
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun shareText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "${BuildConfig.APP_DISPLAY_NAME} 연결 로그")
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "연결 로그 공유"))
}
