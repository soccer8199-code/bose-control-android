package com.bosecontrol.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bosecontrol.BuildConfig
import com.bosecontrol.bmap.diag.PrivacyMasker
import com.bosecontrol.bmap.preset.EqPreset
import com.bosecontrol.bmap.preset.SituationPreset
import com.bosecontrol.bmap.protocol.EqSettings
import com.bosecontrol.bmap.protocol.SpatialMode
import com.bosecontrol.bmap.transport.LinkPolicy
import com.bosecontrol.bmap.widget.AncBarLogic
import com.bosecontrol.data.BoseControllerRepository
import com.bosecontrol.data.HeadphoneUiState
import com.bosecontrol.ui.components.EqPresetEditorDialog
import com.bosecontrol.ui.components.SituationPresetEditorDialog
import com.bosecontrol.update.ReleaseInfo
import com.bosecontrol.update.UpdateChecker
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class CompactTab(val label: String, val icon: ImageVector) {
    HOME("홈·프리셋", Icons.Rounded.Headphones),
    EQ("사운드·EQ", Icons.Rounded.Equalizer),
    DEVICE("기기·진단", Icons.Rounded.Tune)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoseControlApp(
    repository: BoseControllerRepository,
    hasBluetoothPermission: Boolean,
    onRequestPermissions: () -> Unit
) {
    val state by repository.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by remember { mutableStateOf(CompactTab.HOME) }
    var editingPreset by remember { mutableStateOf<SituationPreset?>(null) }
    var showAddPresetDialog by remember { mutableStateOf(false) }
    var editingEqPreset by remember { mutableStateOf<EqPreset?>(null) }
    var showAddEqDialog by remember { mutableStateOf(false) }

    // Update checker state
    var checkingUpdate by remember { mutableStateOf(false) }
    var releaseInfo by remember { mutableStateOf<ReleaseInfo?>(null) }
    var updateError by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableIntStateOf(-1) }

    LaunchedEffect(hasBluetoothPermission) {
        if (hasBluetoothPermission) {
            repository.refreshBondedDevices()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 600.dp

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Headphones,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    "BoseControl",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "QC Ultra 2 로컬 BMAP · v${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    actions = {
                        if (state.isBusy || state.isConnecting) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .size(20.dp),
                                strokeWidth = 2.dp
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    if (state.connected) {
                                        repository.refreshStatus()
                                    } else {
                                        repository.ensureConnected()
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "동기화")
                        }
                    }
                )
            },
            bottomBar = {
                if (!isExpanded) {
                    NavigationBar {
                        CompactTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) }
                            )
                        }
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
                    PermissionBanner(onRequestPermissions)
                }

                state.warningNotice?.let { notice ->
                    WarningNoticeBanner(
                        notice = notice,
                        onDismiss = { repository.clearNotices() }
                    )
                }

                if (isExpanded) {
                    // Adaptive 2-pane layout for Galaxy Z Fold8 unfolded & Galaxy Tab S9 Ultra
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            ConnectionHeroCard(
                                state = state,
                                onConnect = { scope.launch { repository.ensureConnected() } },
                                onDisconnect = { scope.launch { repository.disconnect() } },
                                onRefresh = { scope.launch { repository.refreshStatus() } }
                            )
                            SituationPresetsSection(
                                state = state,
                                onApply = { p -> scope.launch { repository.applySituationPreset(p) } },
                                onOverwriteCurrent = { id ->
                                    repository.overwriteSituationPresetWithCurrent(id)
                                    scope.launch { snackbarHostState.showSnackbar("현재 설정으로 덮어쓰기 완료") }
                                },
                                onEdit = { editingPreset = it },
                                onAdd = { showAddPresetDialog = true },
                                onRestoreDefaults = { repository.restoreDefaultSituationPresets() }
                            )
                            AncAndSpatialCard(
                                state = state,
                                onAncChange = { lvl -> scope.launch { repository.setAncLevel(lvl) } },
                                onSpatialChange = { mode -> scope.launch { repository.setSpatialMode(mode) } },
                                onWindBlockChange = { on -> scope.launch { repository.setWindBlock(on) } },
                                onActiveSenseToggle = { on -> scope.launch { repository.toggleActiveSense(on) } }
                            )
                            Spacer(Modifier.height(16.dp))
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            EqControlSection(
                                state = state,
                                onApplyEq = { eq, id -> scope.launch { repository.applyEq(eq, id) } },
                                onSaveCurrentEq = { showAddEqDialog = true },
                                onEditEqPreset = { editingEqPreset = it },
                                onRestoreDefaults = { repository.restoreDefaultEqPresets() }
                            )
                            DeviceAndTransportSection(
                                state = state,
                                onRefreshBonded = { repository.refreshBondedDevices() },
                                onSelectMac = { mac ->
                                    repository.selectDeviceMac(mac)
                                    scope.launch { repository.ensureConnected(forceReconnect = true) }
                                },
                                onLinkPolicyChange = { repository.setLinkPolicy(it) },
                                onMultipointChange = { on -> scope.launch { repository.setMultipoint(on) } },
                                onSidetoneChange = { lvl -> scope.launch { repository.setSidetone(lvl) } },
                                onRouteAudio = { mac -> scope.launch { repository.routeAudioToDevice(mac) } }
                            )
                            DiagnosticsSection(
                                state = state,
                                onRunAndCopy = {
                                    scope.launch {
                                        val report = repository.runDiagnostics()
                                        copyToClipboard(context, "BoseControl 진단 로그", report)
                                        snackbarHostState.showSnackbar("진단 완료 · 마스킹된 결과가 클립보드에 복사되었습니다.")
                                    }
                                },
                                onCopy = { text ->
                                    copyToClipboard(context, "BoseControl 진단 로그", text)
                                    scope.launch { snackbarHostState.showSnackbar("클립보드에 복사됨") }
                                },
                                onShare = { text -> shareText(context, text) }
                            )
                            UpdateCheckerCard(
                                checking = checkingUpdate,
                                releaseInfo = releaseInfo,
                                error = updateError,
                                downloadProgress = downloadProgress,
                                onCheck = {
                                    scope.launch {
                                        checkingUpdate = true
                                        updateError = null
                                        val res = UpdateChecker.checkLatestRelease()
                                        checkingUpdate = false
                                        res.onSuccess { releaseInfo = it }
                                            .onFailure { updateError = it.message ?: "확인 실패" }
                                    }
                                },
                                onDownloadAndInstall = { info ->
                                    val url = info.apkDownloadUrl ?: return@UpdateCheckerCard
                                    val fileName = info.apkFileName ?: "BoseControl-${info.tagName}.apk"
                                    if (!UpdateChecker.canInstallPackages(context)) {
                                        UpdateChecker.openInstallPermissionSettings(context)
                                        scope.launch {
                                            snackbarHostState.showSnackbar("설치 권한 허용 후 다시 탭하세요.")
                                        }
                                        return@UpdateCheckerCard
                                    }
                                    scope.launch {
                                        downloadProgress = 0
                                        val dl = UpdateChecker.downloadApk(context, url, fileName) { pct ->
                                            downloadProgress = pct
                                        }
                                        downloadProgress = -1
                                        dl.onSuccess { file ->
                                            UpdateChecker.launchApkInstaller(context, file)
                                        }.onFailure { err ->
                                            updateError = err.message ?: "다운로드 실패"
                                        }
                                    }
                                }
                            )
                            Spacer(Modifier.height(16.dp))
                        }
                    }
                } else {
                    // Compact single-column layout (Galaxy Z Fold8 cover screen & standard phones)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        when (selectedTab) {
                            CompactTab.HOME -> {
                                ConnectionHeroCard(
                                    state = state,
                                    onConnect = { scope.launch { repository.ensureConnected() } },
                                    onDisconnect = { scope.launch { repository.disconnect() } },
                                    onRefresh = { scope.launch { repository.refreshStatus() } }
                                )
                                SituationPresetsSection(
                                    state = state,
                                    onApply = { p -> scope.launch { repository.applySituationPreset(p) } },
                                    onOverwriteCurrent = { id ->
                                        repository.overwriteSituationPresetWithCurrent(id)
                                        scope.launch { snackbarHostState.showSnackbar("현재 설정으로 덮어쓰기 완료") }
                                    },
                                    onEdit = { editingPreset = it },
                                    onAdd = { showAddPresetDialog = true },
                                    onRestoreDefaults = { repository.restoreDefaultSituationPresets() }
                                )
                                AncAndSpatialCard(
                                    state = state,
                                    onAncChange = { lvl -> scope.launch { repository.setAncLevel(lvl) } },
                                    onSpatialChange = { mode -> scope.launch { repository.setSpatialMode(mode) } },
                                    onWindBlockChange = { on -> scope.launch { repository.setWindBlock(on) } },
                                    onActiveSenseToggle = { on -> scope.launch { repository.toggleActiveSense(on) } }
                                )
                            }

                            CompactTab.EQ -> {
                                EqControlSection(
                                    state = state,
                                    onApplyEq = { eq, id -> scope.launch { repository.applyEq(eq, id) } },
                                    onSaveCurrentEq = { showAddEqDialog = true },
                                    onEditEqPreset = { editingEqPreset = it },
                                    onRestoreDefaults = { repository.restoreDefaultEqPresets() }
                                )
                            }

                            CompactTab.DEVICE -> {
                                DeviceAndTransportSection(
                                    state = state,
                                    onRefreshBonded = { repository.refreshBondedDevices() },
                                    onSelectMac = { mac ->
                                        repository.selectDeviceMac(mac)
                                        scope.launch { repository.ensureConnected(forceReconnect = true) }
                                    },
                                    onLinkPolicyChange = { repository.setLinkPolicy(it) },
                                    onMultipointChange = { on -> scope.launch { repository.setMultipoint(on) } },
                                    onSidetoneChange = { lvl -> scope.launch { repository.setSidetone(lvl) } },
                                    onRouteAudio = { mac -> scope.launch { repository.routeAudioToDevice(mac) } }
                                )
                                DiagnosticsSection(
                                    state = state,
                                    onRunAndCopy = {
                                        scope.launch {
                                            val report = repository.runDiagnostics()
                                            copyToClipboard(context, "BoseControl 진단 로그", report)
                                            snackbarHostState.showSnackbar("진단 완료 · 마스킹된 결과가 클립보드에 복사되었습니다.")
                                        }
                                    },
                                    onCopy = { text ->
                                        copyToClipboard(context, "BoseControl 진단 로그", text)
                                        scope.launch { snackbarHostState.showSnackbar("클립보드에 복사됨") }
                                    },
                                    onShare = { text -> shareText(context, text) }
                                )
                                UpdateCheckerCard(
                                    checking = checkingUpdate,
                                    releaseInfo = releaseInfo,
                                    error = updateError,
                                    downloadProgress = downloadProgress,
                                    onCheck = {
                                        scope.launch {
                                            checkingUpdate = true
                                            updateError = null
                                            val res = UpdateChecker.checkLatestRelease()
                                            checkingUpdate = false
                                            res.onSuccess { releaseInfo = it }
                                                .onFailure { updateError = it.message ?: "확인 실패" }
                                        }
                                    },
                                    onDownloadAndInstall = { info ->
                                        val url = info.apkDownloadUrl ?: return@UpdateCheckerCard
                                        val fileName = info.apkFileName ?: "BoseControl-${info.tagName}.apk"
                                        if (!UpdateChecker.canInstallPackages(context)) {
                                            UpdateChecker.openInstallPermissionSettings(context)
                                            scope.launch {
                                                snackbarHostState.showSnackbar("설치 권한 허용 후 다시 탭하세요.")
                                            }
                                            return@UpdateCheckerCard
                                        }
                                        scope.launch {
                                            downloadProgress = 0
                                            val dl = UpdateChecker.downloadApk(context, url, fileName) { pct ->
                                                downloadProgress = pct
                                            }
                                            downloadProgress = -1
                                            dl.onSuccess { file ->
                                                UpdateChecker.launchApkInstaller(context, file)
                                            }.onFailure { err ->
                                                updateError = err.message ?: "다운로드 실패"
                                            }
                                        }
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
    }

    if (showAddPresetDialog || editingPreset != null) {
        SituationPresetEditorDialog(
            initial = editingPreset,
            currentAudio = state.audioSettings,
            currentEq = state.eqSettings,
            onDismiss = {
                showAddPresetDialog = false
                editingPreset = null
            },
            onSave = { preset ->
                repository.upsertSituationPreset(preset)
                showAddPresetDialog = false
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

    if (showAddEqDialog || editingEqPreset != null) {
        EqPresetEditorDialog(
            initial = editingEqPreset,
            currentEq = state.eqSettings,
            onDismiss = {
                showAddEqDialog = false
                editingEqPreset = null
            },
            onSave = { eqPreset ->
                repository.upsertEqPreset(eqPreset)
                showAddEqDialog = false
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
}

@Composable
private fun PermissionBanner(onRequest: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "헤드폰 제어를 위해 블루투스 연결 권한이 필요합니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = onRequest) { Text("권한 허용") }
        }
    }
}

@Composable
private fun WarningNoticeBanner(notice: String, onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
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
            IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "닫기", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun ConnectionHeroCard(
    state: HeadphoneUiState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRefresh: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    state.connected -> Color(0xFF34D399)
                                    state.isConnecting -> Color(0xFFFBBF24)
                                    else -> Color(0xFF94A3B8)
                                }
                            )
                    )
                    Column {
                        Text(
                            state.deviceName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            buildString {
                                append(if (state.connected) state.transportKind.label else "미연결")
                                state.firmwareVersion?.let { append(" · FW $it") }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Battery pill
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            if (state.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            state.batteryPercent?.let { "$it%" } ?: "--%",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Live summary badges
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusChip(AncBarLogic.formatAncBadge(state.audioSettings.cncLevel))
                StatusChip("몰입 ${state.audioSettings.spatial.shortLabelKo}")
                if (state.audioSettings.windBlock) StatusChip("바람차단 ON")
                StatusChip("EQ ${state.eqSettings.formatCompact()}")
            }

            state.statusMessage?.let { msg ->
                Text(
                    msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.connected) {
                    FilledTonalButton(onClick = onRefresh, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("상태 동기화")
                    }
                    OutlinedButton(onClick = onDisconnect) {
                        Text("연결 해제")
                    }
                } else {
                    Button(
                        onClick = onConnect,
                        enabled = !state.isConnecting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.BluetoothConnected, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.isConnecting) "연결 중..." else "헤드폰 연결")
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SituationPresetsSection(
    state: HeadphoneUiState,
    onApply: (SituationPreset) -> Unit,
    onOverwriteCurrent: (String) -> Unit,
    onEdit: (SituationPreset) -> Unit,
    onAdd: () -> Unit,
    onRestoreDefaults: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("상황별 1탭 프리셋", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onAdd) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("추가")
                }
                TextButton(onClick = onRestoreDefaults) {
                    Text("기본복원")
                }
            }
        }

        // 2-column grid of situation preset cards
        val rows = state.situationPresets.chunked(2)
        rows.forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { preset ->
                    val isActive = state.activePresetId == preset.id
                    SituationPresetCard(
                        preset = preset,
                        isActive = isActive,
                        onClick = { onApply(preset) },
                        onOverwrite = { onOverwriteCurrent(preset.id) },
                        onEdit = { onEdit(preset) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SituationPresetCard(
    preset: SituationPreset,
    isActive: Boolean,
    onClick: () -> Unit,
    onOverwrite: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        border = if (isActive) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            }
        )
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Icon(
                    presetIcon(preset.iconKey),
                    contentDescription = null,
                    tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "옵션", modifier = Modifier.size(16.dp))
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("현재 설정으로 덮어쓰기") },
                            onClick = {
                                menuExpanded = false
                                onOverwrite()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("편집 / 삭제") },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            }
                        )
                    }
                }
            }

            Text(
                preset.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                preset.description,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                buildString {
                    append("ANC ${preset.ancLevel}")
                    if (preset.windBlock) append(" · 바람차단")
                    if (preset.spatial != SpatialMode.OFF) append(" · ${preset.spatial.shortLabelKo}")
                    if (preset.activeSense) append(" · Aware")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "EQ ${preset.eq.formatCompact()}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun presetIcon(key: String): ImageVector = when (key) {
    "bus" -> Icons.Rounded.DirectionsBus
    "focus" -> Icons.Rounded.SelfImprovement
    "cinema" -> Icons.Rounded.Movie
    "walk" -> Icons.AutoMirrored.Rounded.DirectionsWalk
    "cafe" -> Icons.Rounded.LocalCafe
    "aware" -> Icons.Rounded.Hearing
    else -> Icons.Rounded.Tune
}

@Composable
private fun AncAndSpatialCard(
    state: HeadphoneUiState,
    onAncChange: (Int) -> Unit,
    onSpatialChange: (SpatialMode) -> Unit,
    onWindBlockChange: (Boolean) -> Unit,
    onActiveSenseToggle: (Boolean) -> Unit
) {
    var localAnc by remember(state.audioSettings.cncLevel) {
        mutableFloatStateOf(state.audioSettings.cncLevel.toFloat())
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("노이즈 캔슬링 (ANC)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    AncBarLogic.formatAncBadge(localAnc.roundToInt()),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }

            // Direct clickable 0..10 visual segments + slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                for (lvl in 0..10) {
                    val filled = AncBarLogic.isSegmentFilled(lvl, localAnc.roundToInt())
                    val exact = AncBarLogic.isSegmentExact(lvl, localAnc.roundToInt())
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                when {
                                    exact -> MaterialTheme.colorScheme.primary
                                    filled -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                }
                            )
                            .clickable {
                                localAnc = lvl.toFloat()
                                onAncChange(lvl)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "$lvl",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (exact) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Slider(
                value = localAnc,
                onValueChange = { localAnc = it },
                onValueChangeFinished = { onAncChange(localAnc.roundToInt()) },
                valueRange = 0f..10f,
                steps = 9
            )

            Text("몰입 오디오 (Immersive Audio)", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SpatialMode.entries.forEach { mode ->
                    FilterChip(
                        selected = state.audioSettings.spatial == mode,
                        onClick = { onSpatialChange(mode) },
                        label = { Text(mode.displayNameKo, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("바람 차단 (Wind Block)", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "버스 저주파 공진·야외 바람소리 완화",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = state.audioSettings.windBlock,
                    onCheckedChange = onWindBlockChange
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("ActiveSense (Aware 안전 폴백)", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "QC Ultra 2 펌웨어 Error 8 발생 시 Aware 모드로 안전 전환",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = state.audioSettings.autoCnc,
                    onCheckedChange = onActiveSenseToggle
                )
            }
        }
    }
}

@Composable
private fun EqControlSection(
    state: HeadphoneUiState,
    onApplyEq: (EqSettings, String?) -> Unit,
    onSaveCurrentEq: () -> Unit,
    onEditEqPreset: (EqPreset) -> Unit,
    onRestoreDefaults: () -> Unit
) {
    var bass by remember(state.eqSettings.bass) { mutableFloatStateOf(state.eqSettings.bass.toFloat()) }
    var mid by remember(state.eqSettings.mid) { mutableFloatStateOf(state.eqSettings.mid.toFloat()) }
    var treble by remember(state.eqSettings.treble) { mutableFloatStateOf(state.eqSettings.treble.toFloat()) }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("3밴드 이퀄라이저 (EQ)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    EqSettings(bass.roundToInt(), mid.roundToInt(), treble.roundToInt()).formatCompact(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }

            EqBandSliderRow("저음 (Bass)", bass, { bass = it }) {
                onApplyEq(EqSettings(bass.roundToInt(), mid.roundToInt(), treble.roundToInt()), null)
            }
            EqBandSliderRow("중음 (Mid)", mid, { mid = it }) {
                onApplyEq(EqSettings(bass.roundToInt(), mid.roundToInt(), treble.roundToInt()), null)
            }
            EqBandSliderRow("고음 (Treble)", treble, { treble = it }) {
                onApplyEq(EqSettings(bass.roundToInt(), mid.roundToInt(), treble.roundToInt()), null)
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("최적 EQ 프리셋 (ANC 유지)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row {
                    TextButton(onClick = onSaveCurrentEq) { Text("현재 저장") }
                    TextButton(onClick = onRestoreDefaults) { Text("기본복원") }
                }
            }

            state.eqPresets.forEach { preset ->
                val selected = state.activeEqPresetId == preset.id || state.eqSettings == preset.eq
                Surface(
                    onClick = { onApplyEq(preset.eq, preset.id) },
                    shape = RoundedCornerShape(12.dp),
                    border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    } else {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(preset.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    preset.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    preset.eq.formatCompact(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                IconButton(
                                    onClick = { onEditEqPreset(preset) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "편집", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        if (preset.tip != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "TIP: ${preset.tip}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EqBandSliderRow(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    onFinished: () -> Unit
) {
    val intVal = value.roundToInt()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(
                if (intVal > 0) "+$intVal" else "$intVal",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onFinished,
            valueRange = -10f..10f,
            steps = 19
        )
    }
}

@Composable
private fun DeviceAndTransportSection(
    state: HeadphoneUiState,
    onRefreshBonded: () -> Unit,
    onSelectMac: (String) -> Unit,
    onLinkPolicyChange: (LinkPolicy) -> Unit,
    onMultipointChange: (Boolean) -> Unit,
    onSidetoneChange: (Int) -> Unit,
    onRouteAudio: (String) -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("연결 방식 (Link Policy)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LinkPolicy.entries.forEach { policy ->
                    FilterChip(
                        selected = state.linkPolicy == policy,
                        onClick = { onLinkPolicyChange(policy) },
                        label = { Text(policy.labelKo, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Text(
                state.linkPolicy.descriptionKo,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("멀티포인트 (2기기 동시 연결)", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = state.multipointEnabled == true,
                    onCheckedChange = onMultipointChange
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("통화 내 목소리 (Sidetone)", style = MaterialTheme.typography.bodyMedium)
                val labels = listOf("끔 (0)", "낮음 (1)", "중간 (2)", "높음 (3)")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    labels.forEachIndexed { level, label ->
                        FilterChip(
                            selected = (state.sidetone?.level ?: 0) == level,
                            onClick = { onSidetoneChange(level) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            if (state.pairedDevices.isNotEmpty()) {
                HorizontalDivider()
                Text("헤드폰에 페어링된 소스 기기", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                state.pairedDevices.forEach { dev ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.name ?: PrivacyMasker.maskMac(dev.mac), style = MaterialTheme.typography.bodySmall)
                            Text(
                                PrivacyMasker.maskMac(dev.mac) + if (dev.isActive) " · 활성 소스" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (dev.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { onRouteAudio(dev.mac) }) {
                            Text("오디오 전환")
                        }
                    }
                }
            }

            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("대상 블루투스 기기 선택", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                TextButton(onClick = onRefreshBonded) { Text("목록 갱신") }
            }

            if (state.bondedDevices.isEmpty()) {
                Text(
                    "페어링된 블루투스 기기가 없거나 권한이 필요합니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                state.bondedDevices.take(8).forEach { dev ->
                    val isSelected = dev.mac.equals(state.selectedDeviceMac, ignoreCase = true)
                    Surface(
                        onClick = { onSelectMac(dev.mac) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    dev.name + if (dev.isBoseCandidate) " (Bose)" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (dev.isBoseCandidate) FontWeight.Bold else FontWeight.Normal
                                )
                                Text(
                                    PrivacyMasker.maskMac(dev.mac),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "선택됨",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticsSection(
    state: HeadphoneUiState,
    onRunAndCopy: () -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("1탭 프로토콜 진단 로거 (v0.1)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                "RFCOMM/BLE 연결 이력과 QC Ultra 2 전체 BMAP 블록([0.5]~[31.10]) 원문 HEX를 프로브합니다. MAC 주소와 시리얼 번호는 자동 마스킹됩니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = onRunAndCopy,
                enabled = !state.isRunningDiagnostics,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (state.isRunningDiagnostics) "진단 프로브 실행 중..." else "진단 실행 & 결과 복사")
            }

            state.lastDiagnosticReport?.let { report ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onCopy(report) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("복사")
                    }
                    OutlinedButton(onClick = { onShare(report) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("공유")
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = report,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateCheckerCard(
    checking: Boolean,
    releaseInfo: ReleaseInfo?,
    error: String?,
    downloadProgress: Int,
    onCheck: () -> Unit,
    onDownloadAndInstall: (ReleaseInfo) -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("앱 업데이트 확인", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "현재 버전: v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(onClick = onCheck, enabled = !checking) {
                    Text(if (checking) "확인 중..." else "업데이트 확인")
                }
            }

            error?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            releaseInfo?.let { info ->
                if (info.isNewerThanCurrent) {
                    Text(
                        "새 버전 발견: ${info.title} (${info.tagName})",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (info.releaseNotes.isNotBlank()) {
                        Text(
                            info.releaseNotes.take(400),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (downloadProgress in 0..100) {
                        LinearProgressIndicator(
                            progress = { downloadProgress / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("다운로드 중... $downloadProgress%", style = MaterialTheme.typography.labelSmall)
                    } else if (info.apkDownloadUrl != null) {
                        Button(
                            onClick = { onDownloadAndInstall(info) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("APK 다운로드 및 설치")
                        }
                    }
                } else {
                    Text(
                        "최신 버전(${info.tagName})을 사용 중입니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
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
        putExtra(Intent.EXTRA_SUBJECT, "BoseControl 진단 로그")
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "진단 로그 공유"))
}
