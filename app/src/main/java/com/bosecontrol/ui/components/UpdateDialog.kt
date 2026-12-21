package com.bosecontrol.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bosecontrol.BuildConfig
import com.bosecontrol.bmap.update.ReleaseMetadata
import com.bosecontrol.bmap.update.UpdateUiState
import com.bosecontrol.ui.theme.OneUiTokens
import com.bosecontrol.ui.theme.tabular

/**
 * Refined Samsung One UI 7 capsule button for TopAppBar:
 * - Calm subtle pill when up-to-date (90/10 accent restraint)
 * - Highlighted accent pill with NEW indicator dot when a newer GitHub release is available
 */
@Composable
fun TopBarUpdateButton(
    updateState: UpdateUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isNew = updateState.updateAvailable && updateState.latestRelease != null
    val isDownloading = updateState.downloading
    val isChecking = updateState.checking

    val containerColor = when {
        isDownloading -> MaterialTheme.colorScheme.primaryContainer
        isNew -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.surface
    }
    val contentColor = when {
        isDownloading -> MaterialTheme.colorScheme.onPrimaryContainer
        isNew -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            when {
                isChecking || isDownloading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = contentColor
                    )
                }
                isNew -> {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary)
                    )
                    Icon(
                        Icons.Rounded.SystemUpdate,
                        contentDescription = "새 업데이트",
                        modifier = Modifier.size(16.dp)
                    )
                }
                else -> {
                    Icon(
                        Icons.Rounded.SystemUpdateAlt,
                        contentDescription = "업데이트 확인",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val label = when {
                isDownloading -> "${updateState.downloadProgress}%"
                isChecking -> "확인중"
                isNew -> "NEW ${updateState.latestRelease!!.tagName}"
                else -> "업데이트"
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.tabular(),
                fontWeight = if (isNew || isDownloading) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

/**
 * One UI 7 ModalBottomSheet for in-app GitHub Releases update checking & installation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUpdateDialog(
    updateState: UpdateUiState,
    onDismiss: () -> Unit,
    onRecheck: () -> Unit,
    onDownloadAndInstall: (ReleaseMetadata) -> Unit,
    onOpenReleasePage: (String?) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val release = updateState.latestRelease
    val statusMsg = updateState.statusMessage
    val errorMsg = updateState.errorMessage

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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                updateState.updateAvailable -> MaterialTheme.colorScheme.primaryContainer
                                errorMsg != null -> MaterialTheme.colorScheme.errorContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            updateState.updateAvailable -> Icons.Rounded.SystemUpdate
                            errorMsg != null -> Icons.Rounded.ErrorOutline
                            else -> Icons.Rounded.CheckCircleOutline
                        },
                        contentDescription = null,
                        tint = when {
                            updateState.updateAvailable -> MaterialTheme.colorScheme.primary
                            errorMsg != null -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.secondary
                        }
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            updateState.checking -> "업데이트 확인 중"
                            updateState.updateAvailable && release != null -> "새 버전 ${release.tagName} 출시"
                            errorMsg != null -> "업데이트 확인 실패"
                            else -> "앱 업데이트"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "현재 설치 버전 v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            when {
                updateState.checking -> {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Text(
                                "GitHub Releases에서 최신 버전을 확인하고 있습니다...",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                updateState.updateAvailable && release != null -> {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = release.title.ifBlank { "BoseControl ${release.tagName}" },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (release.releaseNotes.isNotBlank()) {
                                Text(
                                    text = release.releaseNotes.take(900),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .heightIn(max = 220.dp)
                                        .verticalScroll(rememberScrollState())
                                )
                            }
                        }
                    }

                    if (updateState.downloading) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                progress = { updateState.downloadProgress / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(CircleShape)
                            )
                            Text(
                                "APK 다운로드 및 SHA-256 무결성 검증 중... ${updateState.downloadProgress}%",
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else if (!statusMsg.isNullOrBlank()) {
                        Text(
                            statusMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }

                errorMsg != null -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            errorMsg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                else -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = statusMsg ?: "현재 최신 버전(v${BuildConfig.VERSION_NAME})입니다.",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            if (release != null) {
                                Text(
                                    text = "최신 배포 태그: ${release.tagName}",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Action buttons
            if (updateState.updateAvailable && release != null && release.apkDownloadUrl != null) {
                Button(
                    onClick = { onDownloadAndInstall(release) },
                    enabled = !updateState.downloading,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (updateState.downloading) "다운로드 중... ${updateState.downloadProgress}%" else "1탭 다운로드 및 설치",
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onOpenReleasePage(release?.htmlUrl) },
                    shape = CircleShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("릴리즈 보기")
                }
                if (!updateState.updateAvailable) {
                    Button(
                        onClick = onRecheck,
                        enabled = !updateState.checking && !updateState.downloading,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("다시 확인")
                    }
                } else {
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text("닫기")
                    }
                }
            }
        }
    }
}
