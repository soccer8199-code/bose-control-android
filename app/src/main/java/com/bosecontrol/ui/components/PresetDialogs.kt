package com.bosecontrol.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bosecontrol.bmap.diag.PrivacyMasker
import com.bosecontrol.bmap.preset.EqPreset
import com.bosecontrol.bmap.preset.SituationPreset
import com.bosecontrol.bmap.preset.TenBandEqPreset
import com.bosecontrol.bmap.protocol.AudioSettings
import com.bosecontrol.bmap.protocol.EqSettings
import com.bosecontrol.bmap.protocol.HeadphoneMode
import com.bosecontrol.bmap.protocol.SpatialMode
import com.bosecontrol.bmap.transport.LinkPolicy
import com.bosecontrol.data.BondedDeviceItem
import com.bosecontrol.ui.theme.OneUiTheme
import com.bosecontrol.ui.theme.OneUiTokens
import com.bosecontrol.ui.theme.tabular
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SituationPresetEditorSheet(
    initial: SituationPreset?,
    currentAudio: AudioSettings,
    currentEq: EqSettings,
    tenBandPresets: List<TenBandEqPreset>,
    currentTenBandPresetId: String?,
    onDismiss: () -> Unit,
    onSave: (SituationPreset) -> Unit,
    onDelete: ((String) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember { mutableStateOf(initial?.name ?: "") }
    var shortName by remember { mutableStateOf(initial?.shortName ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }
    var ancLevel by remember { mutableIntStateOf(initial?.ancLevel ?: currentAudio.cncLevel) }
    var windBlock by remember { mutableStateOf(initial?.windBlock ?: currentAudio.windBlock) }
    var activeSense by remember { mutableStateOf(initial?.activeSense ?: currentAudio.autoCnc) }
    var spatial by remember { mutableStateOf(initial?.spatial ?: currentAudio.spatial) }
    var bass by remember { mutableIntStateOf(initial?.eq?.bass ?: currentEq.bass) }
    var mid by remember { mutableIntStateOf(initial?.eq?.mid ?: currentEq.mid) }
    var treble by remember { mutableIntStateOf(initial?.eq?.treble ?: currentEq.treble) }
    var linkedTenBandId by remember { mutableStateOf(initial?.tenBandPresetId ?: currentTenBandPresetId) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = OneUiTokens.SheetTopCorner, topEnd = OneUiTokens.SheetTopCorner),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (initial == null) "새 프리셋" else "프리셋 편집",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                FilledTonalButton(
                    onClick = {
                        ancLevel = currentAudio.cncLevel
                        windBlock = currentAudio.windBlock
                        activeSense = currentAudio.autoCnc
                        spatial = currentAudio.spatial
                        bass = currentEq.bass
                        mid = currentEq.mid
                        treble = currentEq.treble
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("현재 값 적용", style = MaterialTheme.typography.labelMedium)
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("프리셋 이름") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = shortName,
                    onValueChange = { shortName = it.take(4) },
                    label = { Text("위젯 이름") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(0.45f)
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("한 줄 설명") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(0.55f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("노이즈 캔슬링", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "$ancLevel / 10",
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            OneUiAncCapsuleSlider(
                level = ancLevel,
                onPreviewChanged = { ancLevel = it },
                onLevelCommitted = { ancLevel = it },
                height = 46.dp
            )

            Text("공간 음향", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            OneUiSpatialSegmentedPill(selected = spatial, onSelect = { spatial = it })

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OneUiTogglePill(
                    title = "바람 소리 줄이기",
                    subtitle = "꺼짐",
                    checked = windBlock,
                    icon = Icons.Rounded.Air,
                    onCheckedChange = { windBlock = it },
                    modifier = Modifier.weight(1f)
                )
                OneUiTogglePill(
                    title = "큰 소리 자동 조절",
                    subtitle = "꺼짐",
                    checked = activeSense,
                    icon = Icons.Rounded.Hearing,
                    onCheckedChange = { activeSense = it },
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("간편 EQ", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    EqSettings(bass, mid, treble).formatCompact(),
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            OneUiBandCapsuleSlider(label = "저음", value = bass, onPreviewChanged = { bass = it }, onValueCommitted = { bass = it })
            OneUiBandCapsuleSlider(label = "중음", value = mid, onPreviewChanged = { mid = it }, onValueCommitted = { mid = it })
            OneUiBandCapsuleSlider(label = "고음", value = treble, onPreviewChanged = { treble = it }, onValueCommitted = { treble = it })

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "함께 적용할 세부 EQ",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = linkedTenBandId == null,
                            onClick = { linkedTenBandId = null },
                            label = { Text("사용 안 함") }
                        )
                    }
                    items(tenBandPresets, key = { it.id }) { p10 ->
                        FilterChip(
                            selected = linkedTenBandId == p10.id,
                            onClick = { linkedTenBandId = p10.id },
                            label = { Text(p10.name, maxLines = 1) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (initial != null && onDelete != null) {
                    OutlinedButton(
                        onClick = { onDelete(initial.id) },
                        shape = CircleShape,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("삭제")
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) {
                    Text("취소")
                }
                Button(
                    enabled = name.isNotBlank(),
                    shape = CircleShape,
                    onClick = {
                        val trimmed = name.trim()
                        val short = shortName.trim().ifBlank { trimmed.take(4) }
                        val modeHint = when {
                            ancLevel == 0 || activeSense -> HeadphoneMode.AWARE
                            ancLevel == 10 && !windBlock && spatial == SpatialMode.OFF -> HeadphoneMode.QUIET
                            else -> HeadphoneMode.CUSTOM
                        }
                        onSave(
                            SituationPreset(
                                id = initial?.id ?: "custom_${UUID.randomUUID().toString().take(8)}",
                                name = trimmed,
                                shortName = short,
                                iconKey = initial?.iconKey ?: "custom",
                                description = description.trim().ifBlank { "내 프리셋" },
                                ancLevel = ancLevel,
                                modeHint = modeHint,
                                windBlock = windBlock,
                                activeSense = activeSense,
                                spatial = spatial,
                                eq = EqSettings(bass, mid, treble).clamped(),
                                isBuiltIn = initial?.isBuiltIn ?: false,
                                tenBandPresetId = linkedTenBandId
                            )
                        )
                    }
                ) {
                    Text("저장")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqPresetEditorSheet(
    initial: EqPreset?,
    currentEq: EqSettings,
    onDismiss: () -> Unit,
    onSave: (EqPreset) -> Unit,
    onDelete: ((String) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember { mutableStateOf(initial?.name ?: "") }
    var subtitle by remember { mutableStateOf(initial?.subtitle ?: "") }
    var bass by remember { mutableIntStateOf(initial?.eq?.bass ?: currentEq.bass) }
    var mid by remember { mutableIntStateOf(initial?.eq?.mid ?: currentEq.mid) }
    var treble by remember { mutableIntStateOf(initial?.eq?.treble ?: currentEq.treble) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = OneUiTokens.SheetTopCorner, topEnd = OneUiTokens.SheetTopCorner),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (initial == null) "새 EQ 저장" else "EQ 편집",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            OneUiEqCurveVisualizer(eq = EqSettings(bass, mid, treble), height = 128.dp)

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("이름") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = subtitle,
                onValueChange = { subtitle = it },
                label = { Text("설명 (선택)") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OneUiBandCapsuleSlider(label = "저음", value = bass, onPreviewChanged = { bass = it }, onValueCommitted = { bass = it })
            OneUiBandCapsuleSlider(label = "중음", value = mid, onPreviewChanged = { mid = it }, onValueCommitted = { mid = it })
            OneUiBandCapsuleSlider(label = "고음", value = treble, onPreviewChanged = { treble = it }, onValueCommitted = { treble = it })

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (initial != null && onDelete != null) {
                    OutlinedButton(
                        onClick = { onDelete(initial.id) },
                        shape = CircleShape,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("삭제")
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("취소") }
                Button(
                    enabled = name.isNotBlank(),
                    shape = CircleShape,
                    onClick = {
                        onSave(
                            EqPreset(
                                id = initial?.id ?: "eq_custom_${UUID.randomUUID().toString().take(8)}",
                                name = name.trim(),
                                subtitle = subtitle.trim().ifBlank { "내 EQ" },
                                eq = EqSettings(bass, mid, treble).clamped(),
                                tip = initial?.tip,
                                isBuiltIn = initial?.isBuiltIn ?: false
                            )
                        )
                    }
                ) {
                    Text("저장")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicePickerSheet(
    bondedDevices: List<BondedDeviceItem>,
    selectedMac: String?,
    linkPolicy: LinkPolicy,
    onRefreshBonded: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onLinkPolicyChange: (LinkPolicy) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val chrome = OneUiTheme.chrome

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = OneUiTokens.SheetTopCorner, topEnd = OneUiTokens.SheetTopCorner),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("기기 선택", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                TextButton(onClick = onRefreshBonded) { Text("새로고침") }
            }

            Text("연결 방식", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                LinkPolicy.entries.forEach { policy ->
                    FilterChip(
                        selected = linkPolicy == policy,
                        onClick = { onLinkPolicyChange(policy) },
                        label = { Text(policy.labelKo, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Text(
                linkPolicy.descriptionKo,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Text("등록된 블루투스 기기", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            if (bondedDevices.isEmpty()) {
                Text(
                    "연결할 수 있는 기기가 없어요. 블루투스 설정을 확인해 주세요.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                bondedDevices.take(10).forEach { dev ->
                    val selected = dev.mac.equals(selectedMac, ignoreCase = true)
                    Surface(
                        onClick = {
                            onSelectDevice(dev.mac)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            } else {
                                chrome.cardBorder
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    if (dev.isBoseCandidate) Icons.Rounded.Headphones else Icons.Rounded.Bluetooth,
                                    contentDescription = null,
                                    tint = if (selected || dev.isBoseCandidate) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                Column {
                                    Text(
                                        text = dev.name + if (dev.isBoseCandidate) " · Bose" else "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (dev.isBoseCandidate || selected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                    Text(
                                        text = PrivacyMasker.maskMac(dev.mac),
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (selected) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "선택됨",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
