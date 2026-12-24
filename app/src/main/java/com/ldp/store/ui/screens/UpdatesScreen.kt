package com.ldp.store.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ldp.store.data.ImageCacheLoader
import com.ldp.store.data.SecurityUtils
import com.ldp.store.data.StoreApp
import com.ldp.store.ui.StoreUiState
import com.ldp.store.ui.components.AppIconTile
import com.ldp.store.ui.components.EmptyStateView
import com.ldp.store.ui.components.SampleLabelChip

@Composable
fun UpdatesScreen(
    state: StoreUiState,
    imageLoader: ImageCacheLoader,
    onRefresh: () -> Unit,
    onUpdateAll: () -> Unit,
    onContinueInstallQueue: () -> Unit,
    onUpdateSingle: (StoreApp) -> Unit,
    onOpenApp: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onAppClick: (StoreApp) -> Unit,
    modifier: Modifier = Modifier
) {
    val installedCatalogApps = state.catalog.apps.filter { app ->
        app.packageName.isNotBlank() && state.installedMap.containsKey(app.packageName)
    }
    val betaEnabledApps = state.catalog.apps.filter { app ->
        app.beta != null && (state.defaultAllowBeta || app.id in state.betaEnabledAppIds)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("updates_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Cập nhật",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${state.updates.size} bản cập nhật · ${installedCatalogApps.size} ứng dụng đã cài",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("updates_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Kiểm tra lại",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (state.pendingInstallQueueCount > 0) {
            item {
                com.ldp.store.ui.components.InfoBannerCard(
                    icon = Icons.Outlined.SystemUpdate,
                    text = "Còn ${state.pendingInstallQueueCount} APK đã tải sẵn chờ mở hộp thoại cài đặt hệ thống.",
                    actionLabel = "Cài tiếp",
                    onAction = onContinueInstallQueue
                )
            }
        }

        if (state.updates.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = onUpdateAll,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("update_all_button")
                    ) {
                        Icon(Icons.Outlined.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Cập nhật tất cả (${state.updates.size})")
                    }
                    Text(
                        text = "Android không cho ứng dụng thường cài ngầm — từng hộp thoại cài đặt hệ thống sẽ mở lần lượt sau khi tải & xác minh SHA-256.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item {
                Text(
                    text = "Có bản cập nhật",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            items(state.updates, key = { "upd_${it.app.id}" }) { candidate ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onAppClick(candidate.app) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AppIconTile(
                            name = candidate.app.name,
                            iconUrl = candidate.app.iconUrl,
                            appType = candidate.app.type,
                            imageLoader = imageLoader,
                            size = 48.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = candidate.app.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${candidate.installed.versionName} → ${candidate.targetRelease.versionName} (${candidate.channel.label})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = SecurityUtils.formatBytes(candidate.targetRelease.sizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(onClick = { onUpdateSingle(candidate.app) }) {
                            Text("Cập nhật")
                        }
                    }
                }
            }
        } else if (state.catalog.apps.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.SystemUpdate,
                    title = "Chưa có nguồn danh mục apps.json",
                    subtitle = "Vào Cài đặt để nhập URL HTTPS hoặc dùng Admin Studio để tạo danh mục và kiểm tra cập nhật.",
                    actionLabel = "Mở Cài đặt",
                    onAction = onOpenSettings
                )
            }
        } else {
            item {
                EmptyStateView(
                    icon = Icons.Outlined.CheckCircleOutline,
                    title = "Không có bản cập nhật mới",
                    subtitle = "Ứng dụng thuộc danh sách Store hiện đã được cập nhật mới nhất."
                )
            }
        }

        if (installedCatalogApps.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Đã cài từ Store",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            items(installedCatalogApps, key = { "inst_${it.id}" }) { app ->
                val installed = state.installedMap[app.packageName] ?: return@items
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onAppClick(app) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AppIconTile(
                            name = app.name,
                            iconUrl = app.iconUrl,
                            appType = app.type,
                            imageLoader = imageLoader,
                            size = 46.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Đã cài: v${installed.versionName} (b${installed.versionCode})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (installed.canLaunch) {
                            FilledTonalButton(onClick = { onOpenApp(app.packageName) }) {
                                Text("Mở")
                            }
                        }
                    }
                }
            }
        }

        if (betaEnabledApps.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Outlined.Science,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Kênh Beta đang bật",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
            items(betaEnabledApps, key = { "beta_${it.id}" }) { app ->
                val betaRel = app.beta ?: return@items
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onAppClick(app) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Beta v${betaRel.versionName} (b${betaRel.versionCode})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        SampleLabelChip("Beta")
                    }
                }
            }
        }
    }
}
