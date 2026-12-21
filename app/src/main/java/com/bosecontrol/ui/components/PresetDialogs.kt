package com.bosecontrol.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bosecontrol.bmap.preset.EqPreset
import com.bosecontrol.bmap.preset.SituationPreset
import com.bosecontrol.bmap.protocol.AudioSettings
import com.bosecontrol.bmap.protocol.EqSettings
import com.bosecontrol.bmap.protocol.HeadphoneMode
import com.bosecontrol.bmap.protocol.SpatialMode
import java.util.UUID
import kotlin.math.roundToInt

@Composable
fun SituationPresetEditorDialog(
    initial: SituationPreset?,
    currentAudio: AudioSettings,
    currentEq: EqSettings,
    onDismiss: () -> Unit,
    onSave: (SituationPreset) -> Unit,
    onDelete: ((String) -> Unit)? = null
) {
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initial == null) "새 상황별 프리셋 추가" else "프리셋 편집")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        ancLevel = currentAudio.cncLevel
                        windBlock = currentAudio.windBlock
                        activeSense = currentAudio.autoCnc
                        spatial = currentAudio.spatial
                        bass = currentEq.bass
                        mid = currentEq.mid
                        treble = currentEq.treble
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("현재 헤드폰 설정으로 채우기")
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("프리셋 이름") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = shortName,
                    onValueChange = { shortName = it.take(6) },
                    label = { Text("위젯 짧은 이름 (최대 6자)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("설명") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("노캔 강도 (ANC): $ancLevel / 10", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = ancLevel.toFloat(),
                    onValueChange = { ancLevel = it.roundToInt().coerceIn(0, 10) },
                    valueRange = 0f..10f,
                    steps = 9
                )

                Text("몰입 오디오", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SpatialMode.entries.forEach { mode ->
                        FilterChip(
                            selected = spatial == mode,
                            onClick = { spatial = mode },
                            label = { Text(mode.shortLabelKo) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("바람 차단 (Wind Block)")
                    Switch(checked = windBlock, onCheckedChange = { windBlock = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("ActiveSense (Aware)")
                    Switch(checked = activeSense, onCheckedChange = { activeSense = it })
                }

                HorizontalDivider()
                Text("3밴드 EQ (${EqSettings(bass, mid, treble).formatCompact()})", style = MaterialTheme.typography.labelLarge)
                EqMiniSlider("저음 (Bass)", bass) { bass = it }
                EqMiniSlider("중음 (Mid)", mid) { mid = it }
                EqMiniSlider("고음 (Treble)", treble) { treble = it }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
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
                            description = description.trim().ifBlank { "사용자 프리셋" },
                            ancLevel = ancLevel,
                            modeHint = modeHint,
                            windBlock = windBlock,
                            activeSense = activeSense,
                            spatial = spatial,
                            eq = EqSettings(bass, mid, treble).clamped(),
                            isBuiltIn = initial?.isBuiltIn ?: false
                        )
                    )
                }
            ) {
                Text("저장")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (initial != null && onDelete != null) {
                    TextButton(
                        onClick = { onDelete(initial.id) },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("삭제")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("취소")
                }
            }
        }
    )
}

@Composable
fun EqPresetEditorDialog(
    initial: EqPreset?,
    currentEq: EqSettings,
    onDismiss: () -> Unit,
    onSave: (EqPreset) -> Unit,
    onDelete: ((String) -> Unit)? = null
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var subtitle by remember { mutableStateOf(initial?.subtitle ?: "") }
    var bass by remember { mutableIntStateOf(initial?.eq?.bass ?: currentEq.bass) }
    var mid by remember { mutableIntStateOf(initial?.eq?.mid ?: currentEq.mid) }
    var treble by remember { mutableIntStateOf(initial?.eq?.treble ?: currentEq.treble) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initial == null) "현재 EQ를 프리셋으로 저장" else "EQ 프리셋 편집")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("EQ 프리셋 이름") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text("메모 / 설명") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                EqMiniSlider("저음 (Bass)", bass) { bass = it }
                EqMiniSlider("중음 (Mid)", mid) { mid = it }
                EqMiniSlider("고음 (Treble)", treble) { treble = it }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        EqPreset(
                            id = initial?.id ?: "eq_custom_${UUID.randomUUID().toString().take(8)}",
                            name = name.trim(),
                            subtitle = subtitle.trim().ifBlank { "사용자 커스텀 EQ" },
                            eq = EqSettings(bass, mid, treble).clamped(),
                            tip = initial?.tip,
                            isBuiltIn = initial?.isBuiltIn ?: false
                        )
                    )
                }
            ) {
                Text("저장")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (initial != null && onDelete != null) {
                    TextButton(
                        onClick = { onDelete(initial.id) },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("삭제")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("취소")
                }
            }
        }
    )
}

@Composable
private fun EqMiniSlider(label: String, value: Int, onChange: (Int) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(
                if (value > 0) "+$value" else "$value",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt().coerceIn(-10, 10)) },
            valueRange = -10f..10f,
            steps = 19
        )
    }
}
