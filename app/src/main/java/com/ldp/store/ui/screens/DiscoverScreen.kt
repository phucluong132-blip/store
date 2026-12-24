package com.ldp.store.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ldp.store.data.AppActionState
import com.ldp.store.data.AppType
import com.ldp.store.data.CatalogSource
import com.ldp.store.data.CompatibilityResolver
import com.ldp.store.data.ImageCacheLoader
import com.ldp.store.data.ReleaseChannel
import com.ldp.store.data.SecurityUtils
import com.ldp.store.data.StoreApp
import com.ldp.store.data.StoreCategories
import com.ldp.store.ui.StoreUiState
import com.ldp.store.ui.components.AppIconTile
import com.ldp.store.ui.components.EmptyStateView
import com.ldp.store.ui.components.InfoBannerCard
import com.ldp.store.ui.components.LdpCachedImage
import com.ldp.store.ui.components.SampleLabelChip
import com.ldp.store.ui.components.TypeBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    state: StoreUiState,
    imageLoader: ImageCacheLoader,
    onSearchChange: (String) -> Unit,
    onCategorySelect: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onAppClick: (StoreApp) -> Unit,
    onQuickAction: (StoreApp, AppActionState) -> Unit,
    modifier: Modifier = Modifier
) {
    val featuredApps = remember(state.catalog.apps) {
        state.catalog.apps.filter { it.featured }
    }

    val filteredApps = remember(state.catalog.apps, state.searchQuery, state.selectedCategory) {
        val q = state.searchQuery.trim().lowercase()
        state.catalog.apps.filter { app ->
            val matchCat = state.selectedCategory == StoreCategories.ALL ||
                app.category.equals(state.selectedCategory, ignoreCase = true) ||
                (state.selectedCategory == "Web App" && app.type == AppType.WEB_APP) ||
                (state.selectedCategory == "PC Windows" && app.type == AppType.WINDOWS_EXE)
            val matchQuery = q.isEmpty() ||
                app.name.lowercase().contains(q) ||
                app.developer.lowercase().contains(q) ||
                app.shortDescription.lowercase().contains(q) ||
                app.tags.any { it.lowercase().contains(q) }
            matchCat && matchQuery
        }
    }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("discover_list"),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "LDP Store",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = when (state.catalogSource) {
                                    CatalogSource.REMOTE_GITHUB -> "Nguồn: GitHub JSON"
                                    CatalogSource.REMOTE_SUPABASE -> "Nguồn: Supabase Cloud"
                                    CatalogSource.OFFLINE_CACHE -> "Bản lưu offline"
                                    CatalogSource.EMPTY -> "Chưa cấu hình nguồn danh mục"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.testTag("discover_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Làm mới danh sách",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("Tìm ứng dụng, Web App, PC Windows...") },
                        leadingIcon = {
                            Icon(Icons.Outlined.Search, contentDescription = null)
                        },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Outlined.Clear, contentDescription = "Xóa tìm kiếm")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("discover_search_input")
                    )
                }
            }

            state.statusBanner?.let { banner ->
                item {
                    InfoBannerCard(
                        icon = Icons.Outlined.CloudOff,
                        text = banner,
                        isWarning = false,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            if (featuredApps.isNotEmpty() && state.searchQuery.isBlank() && state.selectedCategory == StoreCategories.ALL) {
                item {
                    Text(
                        text = "Nổi bật",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(featuredApps, key = { "featured_${it.id}" }) { app ->
                            FeaturedBannerCard(
                                app = app,
                                imageLoader = imageLoader,
                                onClick = { onAppClick(app) }
                            )
                        }
                    }
                }
            }

            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(StoreCategories.ALL_FILTERS, key = { it }) { category ->
                        FilterChip(
                            selected = state.selectedCategory == category,
                            onClick = { onCategorySelect(category) },
                            label = { Text(category) },
                            modifier = Modifier.testTag("filter_chip_${SecurityUtils.sanitizeId(category)}")
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Danh sách (${filteredApps.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            if (state.catalog.apps.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Outlined.Storefront,
                        title = "Chưa có nguồn danh mục apps.json",
                        subtitle = "Vào Cài đặt để nhập URL HTTPS của file apps.json hoặc dùng Admin Studio để tạo danh mục.",
                        actionLabel = "Mở Cài đặt",
                        onAction = onOpenSettings
                    )
                }
            } else if (filteredApps.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Outlined.Storefront,
                        title = "Không tìm thấy ứng dụng",
                        subtitle = "Thử từ khóa khác hoặc chọn danh mục Tất cả.",
                        actionLabel = "Xóa bộ lọc",
                        onAction = {
                            onSearchChange("")
                            onCategorySelect(StoreCategories.ALL)
                        }
                    )
                }
            } else {
                items(filteredApps, key = { it.id }) { app ->
                    val useBeta = (state.defaultAllowBeta || app.id in state.betaEnabledAppIds) && app.beta != null
                    val target = app.releaseFor(if (useBeta) ReleaseChannel.BETA else ReleaseChannel.STABLE)
                    val installed = state.installedMap[app.packageName]
                    val compat = CompatibilityResolver.resolve(app, target, installed)
                    AppRowCard(
                        app = app,
                        versionLabel = target?.versionName ?: "?",
                        sizeLabel = if (app.type == AppType.WEB_APP) "Trực tuyến"
                        else SecurityUtils.formatBytes(target?.sizeBytes ?: 0L),
                        actionState = compat.actionState,
                        isCompatible = compat.isCompatible,
                        imageLoader = imageLoader,
                        onClick = { onAppClick(app) },
                        onAction = { onQuickAction(app, compat.actionState) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FeaturedBannerCard(
    app: StoreApp,
    imageLoader: ImageCacheLoader,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .width(276.dp)
            .clickable(onClick = onClick)
            .testTag("featured_card_${app.id}")
    ) {
        Column {
            LdpCachedImage(
                url = app.bannerUrl,
                loader = imageLoader,
                contentDescription = "Banner ${app.name}",
                contentScale = ContentScale.Crop,
                reqSizePx = 640,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(116.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                placeholder = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.align(Alignment.CenterStart)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.StarOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(30.dp)
                            )
                            Column {
                                Text(
                                    text = app.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = app.category,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppIconTile(
                    name = app.name,
                    iconUrl = app.iconUrl,
                    appType = app.type,
                    imageLoader = imageLoader,
                    size = 40.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = app.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        TypeBadge(app.type)
                    }
                    Text(
                        text = app.shortDescription.ifBlank { app.developer },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun AppRowCard(
    app: StoreApp,
    versionLabel: String,
    sizeLabel: String,
    actionState: AppActionState,
    isCompatible: Boolean,
    imageLoader: ImageCacheLoader,
    onClick: () -> Unit,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("app_card_${app.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AppIconTile(
                name = app.name,
                iconUrl = app.iconUrl,
                appType = app.type,
                imageLoader = imageLoader,
                size = 52.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = app.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    TypeBadge(app.type)
                }
                Text(
                    text = app.developer.ifBlank { app.category },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SampleLabelChip("v$versionLabel")
                    SampleLabelChip(sizeLabel)
                }
            }

            val buttonLabel = when (actionState) {
                AppActionState.UPDATE -> "Cập nhật"
                AppActionState.OPEN -> "Mở"
                AppActionState.LAUNCH_WEB -> "Mở web"
                AppActionState.DOWNLOAD_WINDOWS -> "Tải PC"
                AppActionState.INCOMPATIBLE_SDK, AppActionState.INCOMPATIBLE_ABI -> "Không hỗ trợ"
                AppActionState.ROLLBACK_REQUIRED -> "Bản cũ"
                AppActionState.INSTALL -> "Cài đặt"
            }

            FilledTonalButton(
                onClick = onAction,
                enabled = isCompatible,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (actionState == AppActionState.UPDATE) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = if (actionState == AppActionState.UPDATE) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    }
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .testTag("quick_action_${app.id}")
            ) {
                if (actionState == AppActionState.LAUNCH_WEB) {
                    Icon(
                        imageVector = Icons.Outlined.OpenInBrowser,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                } else if (actionState == AppActionState.INSTALL || actionState == AppActionState.DOWNLOAD_WINDOWS) {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = buttonLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1
                )
            }
        }
    }
}
