package com.ldp.store.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.Downloading
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ldp.store.data.AppType
import com.ldp.store.data.DownloadStatus
import com.ldp.store.data.DownloadTaskState
import com.ldp.store.data.SecurityUtils
import com.ldp.store.ui.StoreUiState
import com.ldp.store.ui.components.EmptyStateView
import com.ldp.store.ui.components.InfoBannerCard
import com.ldp.store.ui.components.TypeBadge

@Composable
fun DownloadsScreen(
    state: StoreUiState,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onDeleteCompleted: (String) -> Unit,
    onInstallApk: (DownloadTaskState) -> Unit,
    onOpenInstallSettings: () -> Unit,
    onShareFile: (DownloadTaskState) -> Unit,
    onOpenDownloadUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeTasks = state.downloads.filter { it.status != DownloadStatus.COMPLETED }
    val completedTasks = state.downloads.filter { it.status == DownloadStatus.COMPLETED }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("downloads_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Tải xuống",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Hàng đợi tối đa 2 tệp · hỗ trợ tạm dừng / tiếp tục HTTP Range & kiểm tra SHA-256",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!state.canRequestPackageInstalls) {
            item {
                InfoBannerCard(
                    icon = Icons.Outlined.Shield,
                    text = "Chưa bật quyền 'Cài đặt ứng dụng không xác định' cho LDP Store. Hãy cấp quyền để cài APK trực tiếp.",
                    isWarning = true,
                    actionLabel = "Cấp quyền",
                    onAction = onOpenInstallSettings
                )
            }
        }

        if (activeTasks.isEmpty() && completedTasks.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.Downloading,
                    title = "Chưa có tác vụ tải xuống",
                    subtitle = "Tệp APK và Windows (.exe) bạn chọn tải sẽ hiển thị tiến độ và tốc độ thật tại đây."
                )
            }
        }

        if (activeTasks.isNotEmpty()) {
            item {
                Text(
                    text = "Đang tải / Tạm dừng / Lỗi (${activeTasks.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            items(activeTasks, key = { it.taskId }) { task ->
                ActiveDownloadCard(
                    task = task,
                    onPause = { onPause(task.taskId) },
                    onResume = { onResume(task.taskId) },
                    onCancel = { onCancel(task.taskId) }
                )
            }
        }

        if (completedTasks.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Outlined.DownloadDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Đã tải xong (${completedTasks.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
            items(completedTasks, key = { it.taskId }) { task ->
                CompletedDownloadCard(
                    task = task,
                    onInstall = { onInstallApk(task) },
                    onShare = { onShareFile(task) },
                    onOpenLink = { onOpenDownloadUrl(task.downloadUrl) },
                    onDelete = { onDeleteCompleted(task.taskId) }
                )
            }
        }
    }
}

@Composable
private fun ActiveDownloadCard(
    task: DownloadTaskState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (task.status == DownloadStatus.FAILED) MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download_card_${task.taskId}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = task.appName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    TypeBadge(task.appType)
                }
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("cancel_download_${task.taskId}")
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Hủy tải")
                }
            }

            val statusLabel = when (task.status) {
                DownloadStatus.QUEUED -> "Đang chờ hàng đợi..."
                DownloadStatus.DOWNLOADING -> "Đang tải · ${task.progressPercent}% · ${SecurityUtils.formatSpeed(task.speedBytesPerSec)}"
                DownloadStatus.PAUSED -> "Đã tạm dừng · ${task.progressPercent}%"
                DownloadStatus.VERIFYING -> "Đang xác minh SHA-256..."
                DownloadStatus.FAILED -> task.errorMessage ?: "Tải thất bại"
                DownloadStatus.COMPLETED -> "Hoàn tất"
            }

            Text(
                text = statusLabel,
                style = MaterialTheme.typography.bodySmall,
                color = if (task.status == DownloadStatus.FAILED) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.PAUSED || task.status == DownloadStatus.VERIFYING) {
                LinearProgressIndicator(
                    progress = { if (task.totalBytes > 0L) task.progressFraction else 0f },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${SecurityUtils.formatBytes(task.downloadedBytes)} / ${
                            if (task.totalBytes > 0L) SecurityUtils.formatBytes(task.totalBytes) else "?"
                        }",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "v${task.versionName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (task.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                        OutlinedButton(onClick = onPause) {
                            Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tạm dừng")
                        }
                    }
                    DownloadStatus.PAUSED -> {
                        Button(onClick = onResume) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tiếp tục")
                        }
                    }
                    DownloadStatus.FAILED -> {
                        Button(onClick = onResume) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Thử lại")
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun CompletedDownloadCard(
    task: DownloadTaskState,
    onInstall: () -> Unit,
    onShare: () -> Unit,
    onOpenLink: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${task.appName} v${task.versionName}",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    TypeBadge(task.appType)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Xóa file")
                }
            }
            Text(
                text = buildString {
                    append(SecurityUtils.formatBytes(task.downloadedBytes))
                    task.verifiedSha256?.takeIf { it.isNotBlank() }?.let {
                        append(" · SHA-256: ${SecurityUtils.shortHash(it)}")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (task.appType == AppType.ANDROID_APK) {
                    Button(
                        onClick = onInstall,
                        modifier = Modifier.testTag("install_apk_${task.taskId}")
                    ) {
                        Icon(Icons.Outlined.InstallMobile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Cài đặt")
                    }
                    OutlinedButton(onClick = onShare) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Chia sẻ")
                    }
                } else {
                    FilledTonalButton(onClick = onShare) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Chia sẻ tệp")
                    }
                    OutlinedButton(onClick = onOpenLink) {
                        Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mở trang tải")
                    }
                }
            }
        }
    }
}
