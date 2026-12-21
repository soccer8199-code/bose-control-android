package com.bosecontrol.ui.components

import androidx.compose.foundation.BorderStroke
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
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
    }
    val contentColor = when {
        isDownloading -> MaterialTheme.colorScheme.onPrimaryContainer
        isNew -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = when {
        isNew -> null
        isDownloading -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        contentColor = contentColor,
        border = border,
        modifier = modifier.padding(end = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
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
                        modifier = Modifier.size(15.dp)
                    )
                }
                else -> {
                    Icon(
                        Icons.Rounded.SystemUpdateAlt,
                        contentDescription = "업데이트 확인",
                        modifier = Modifier.size(15.dp)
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
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isNew || isDownloading) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun AppUpdateDialog(
    updateState: UpdateUiState,
    onDismiss: () -> Unit,
    onRecheck: () -> Unit,
    onDownloadAndInstall: (ReleaseMetadata) -> Unit,
    onOpenReleasePage: (String?) -> Unit
) {
    val release = updateState.latestRelease
    val statusMsg = updateState.statusMessage
    val errorMsg = updateState.errorMessage

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = when {
                    updateState.updateAvailable -> Icons.Rounded.SystemUpdate
                    updateState.errorMessage != null -> Icons.Rounded.ErrorOutline
                    else -> Icons.Rounded.CheckCircleOutline
                },
                contentDescription = null,
                tint = when {
                    updateState.updateAvailable -> MaterialTheme.colorScheme.primary
                    updateState.errorMessage != null -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.secondary
                }
            )
        },
        title = {
            Text(
                text = when {
                    updateState.checking -> "업데이트 확인 중"
                    updateState.updateAvailable && release != null -> "새 버전 ${release.tagName} 출시"
                    updateState.errorMessage != null -> "업데이트 확인 실패"
                    else -> "앱 업데이트"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("현재 설치 버전", style = MaterialTheme.typography.labelMedium)
                        Text(
                            "v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                when {
                    updateState.checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Text(
                                "GitHub Releases에서 최신 버전을 확인하고 있습니다...",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }

                    updateState.updateAvailable && release != null -> {
                        Text(
                            text = release.title.ifBlank { "BoseControl ${release.tagName}" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )

                        if (release.releaseNotes.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 200.dp)
                            ) {
                                Text(
                                    text = release.releaseNotes.take(900),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .verticalScroll(rememberScrollState())
                                )
                            }
                        }

                        if (updateState.downloading) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                LinearProgressIndicator(
                                    progress = { updateState.downloadProgress / 100f },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                )
                                Text(
                                    "APK 다운로드 및 무결성 검증 중... ${updateState.downloadProgress}%",
                                    style = MaterialTheme.typography.labelSmall,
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
                        Text(
                            errorMsg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    else -> {
                        Text(
                            text = updateState.statusMessage
                                ?: "현재 최신 버전(v${BuildConfig.VERSION_NAME})입니다.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.Medium
                        )
                        if (release != null) {
                            Text(
                                "최신 배포 태그: ${release.tagName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (updateState.updateAvailable && release != null && release.apkDownloadUrl != null) {
                Button(
                    onClick = { onDownloadAndInstall(release) },
                    enabled = !updateState.downloading
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (updateState.downloading) "다운로드 중..." else "다운로드 및 설치")
                }
            } else {
                Button(
                    onClick = onRecheck,
                    enabled = !updateState.checking && !updateState.downloading
                ) {
                    Text("다시 확인")
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onOpenReleasePage(release?.htmlUrl) }) {
                    Text("릴리즈 보기")
                }
                TextButton(onClick = onDismiss) {
                    Text("닫기")
                }
            }
        }
    )
}
