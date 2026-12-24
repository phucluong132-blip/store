package com.ldp.store.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ldp.store.data.AppActionState
import com.ldp.store.data.AppType
import com.ldp.store.data.CompatibilityResolver
import com.ldp.store.data.ImageCacheLoader
import com.ldp.store.data.ReleaseChannel
import com.ldp.store.data.ReleaseInfo
import com.ldp.store.data.SecurityUtils
import com.ldp.store.data.StoreApp
import com.ldp.store.ui.StoreUiState
import com.ldp.store.ui.components.AppIconTile
import com.ldp.store.ui.components.BugReportDialog
import com.ldp.store.ui.components.FullScreenImageDialog
import com.ldp.store.ui.components.InfoBannerCard
import com.ldp.store.ui.components.LdpCachedImage
import com.ldp.store.ui.components.RollbackWarningDialog
import com.ldp.store.ui.components.SampleLabelChip
import com.ldp.store.ui.components.TypeBadge

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppDetailScreen(
    app: StoreApp,
    state: StoreUiState,
    imageLoader: ImageCacheLoader,
    onBack: () -> Unit,
    onDownload: (StoreApp, ReleaseInfo) -> Unit,
    onOpenWeb: (String) -> Unit,
    onOpenInstalled: (String) -> Unit,
    onUninstall: (String) -> Unit,
    onToggleBeta: (Boolean) -> Unit,
    onShare: (String, String) -> Unit,
    onCopy: (String, String) -> Unit,
    onSubmitReview: (String, String, Int, String) -> Unit,
    onSubmitBugReportCloud: (StoreApp, String, String) -> Unit,
    onShareBugReport: (StoreApp, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val isBetaEnabled = (state.defaultAllowBeta || app.id in state.betaEnabledAppIds) && app.beta != null
    var selectedChannel by remember(app.id, isBetaEnabled) {
        mutableStateOf(if (isBetaEnabled) ReleaseChannel.BETA else ReleaseChannel.STABLE)
    }
    val targetRelease = app.releaseFor(selectedChannel)
    val installed = state.installedMap[app.packageName]
    val compat = CompatibilityResolver.resolve(app, targetRelease, installed)

    var fullScreenImageUrl by remember { mutableStateOf<String?>(null) }
    var showBugDialog by remember { mutableStateOf(false) }
    var pendingRollbackRelease by remember { mutableStateOf<ReleaseInfo?>(null) }

    var reviewAuthor by remember { mutableStateOf("") }
    var reviewComment by remember { mutableStateOf("") }
    var reviewRating by remember { mutableIntStateOf(5) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(app.name, maxLines = 1) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("detail_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    AppIconTile(
                        name = app.name,
                        iconUrl = app.iconUrl,
                        appType = app.type,
                        imageLoader = imageLoader,
                        size = 72.dp
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(app.name, style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = app.developer.ifBlank { "Không rõ nhà phát triển" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TypeBadge(app.type)
                            SampleLabelChip(app.category)
                            app.downloadCount?.let { SampleLabelChip("$it lượt tải") }
                        }
                    }
                }
            }

            // Compatibility Card
            if (app.type == AppType.ANDROID_APK && targetRelease != null) {
                item {
                    InfoBannerCard(
                        icon = if (compat.isCompatible && compat.actionState != AppActionState.ROLLBACK_REQUIRED) {
                            Icons.Outlined.CheckCircleOutline
                        } else {
                            Icons.Outlined.WarningAmber
                        },
                        isWarning = !compat.isCompatible || compat.actionState == AppActionState.ROLLBACK_REQUIRED,
                        text = compat.reason ?: buildString {
                            append("Tương thích thiết bị · Yêu cầu Android API ${targetRelease.minSdk}+ (máy API ${Build.VERSION.SDK_INT})")
                            if (targetRelease.supportedAbis.isNotEmpty()) {
                                append(" · ABI: ${targetRelease.supportedAbis.joinToString()}")
                            }
                        }
                    )
                }
            }

            // Primary action & Share / Bug Report
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val alreadyDownloaded = targetRelease != null && state.downloads.any {
                        it.appId == app.id &&
                            it.versionCode == targetRelease.versionCode &&
                            it.status == com.ldp.store.data.DownloadStatus.COMPLETED &&
                            !it.localFilePath.isNullOrBlank()
                    }
                    val primaryText = when (compat.actionState) {
                        AppActionState.INSTALL -> if (alreadyDownloaded) "Cài đặt ngay (đã tải)"
                        else "Cài đặt (${SecurityUtils.formatBytes(targetRelease?.sizeBytes ?: 0L)})"
                        AppActionState.UPDATE -> if (alreadyDownloaded) "Cập nhật ngay (đã tải)"
                        else "Cập nhật lên v${targetRelease?.versionName}"
                        AppActionState.OPEN -> "Mở ứng dụng"
                        AppActionState.LAUNCH_WEB -> "Mở Web App"
                        AppActionState.DOWNLOAD_WINDOWS -> "Tải Windows EXE (${SecurityUtils.formatBytes(targetRelease?.sizeBytes ?: 0L)})"
                        AppActionState.INCOMPATIBLE_SDK -> "Không tương thích phiên bản Android"
                        AppActionState.INCOMPATIBLE_ABI -> "Không tương thích CPU thiết bị"
                        AppActionState.ROLLBACK_REQUIRED -> "Lùi về bản v${targetRelease?.versionName}"
                    }

                    Button(
                        onClick = {
                            val rel = targetRelease ?: return@Button
                            when (compat.actionState) {
                                AppActionState.LAUNCH_WEB -> onOpenWeb(rel.downloadUrl)
                                AppActionState.OPEN -> onOpenInstalled(app.packageName)
                                AppActionState.ROLLBACK_REQUIRED -> pendingRollbackRelease = rel
                                AppActionState.INSTALL, AppActionState.UPDATE, AppActionState.DOWNLOAD_WINDOWS ->
                                    onDownload(app, rel)
                                else -> Unit
                            }
                        },
                        enabled = compat.isCompatible && targetRelease != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("detail_primary_action_button")
                    ) {
                        Icon(
                            imageVector = if (compat.actionState == AppActionState.LAUNCH_WEB) Icons.Outlined.OpenInBrowser
                            else Icons.Outlined.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(primaryText)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val link = app.shareUrl.ifBlank { targetRelease?.downloadUrl.orEmpty() }
                                onShare("${app.name} — $link", "Chia sẻ ${app.name}")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("detail_share_button")
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Chia sẻ")
                        }
                        OutlinedButton(
                            onClick = { showBugDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("detail_bug_report_button")
                        ) {
                            Icon(Icons.Outlined.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Báo lỗi")
                        }
                    }
                }
            }

            // Screenshots
            if (app.screenshotUrls.isNotEmpty()) {
                item {
                    Text("Ảnh chụp màn hình", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(app.screenshotUrls, key = { it }) { url ->
                            LdpCachedImage(
                                url = url,
                                loader = imageLoader,
                                contentDescription = "Ảnh chụp màn hình ${app.name}",
                                contentScale = ContentScale.Crop,
                                reqSizePx = 640,
                                modifier = Modifier
                                    .width(180.dp)
                                    .height(300.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { fullScreenImageUrl = url }
                            )
                        }
                    }
                }
            }

            // Description & Changelog
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Giới thiệu", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = app.description.ifBlank { app.shortDescription.ifBlank { "Chưa có mô tả chi tiết." } },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!targetRelease?.changelog.isNullOrBlank()) {
                            val rel = targetRelease!!
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Có gì mới (v${rel.versionName})",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = rel.changelog,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Channel selector & Release history (Rollback)
            if (app.beta != null || app.allHistoryReleases.size > 1) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Kênh phát hành & Lịch sử phiên bản", style = MaterialTheme.typography.titleMedium)
                            if (app.beta != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = selectedChannel == ReleaseChannel.STABLE,
                                        onClick = { selectedChannel = ReleaseChannel.STABLE },
                                        label = { Text("Ổn định (${app.stable?.versionName ?: "-"})") }
                                    )
                                    FilterChip(
                                        selected = selectedChannel == ReleaseChannel.BETA,
                                        onClick = { selectedChannel = ReleaseChannel.BETA },
                                        label = { Text("Beta (${app.beta.versionName})") }
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Nhận thông báo kênh Beta cho app này",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(
                                        checked = app.id in state.betaEnabledAppIds,
                                        onCheckedChange = onToggleBeta
                                    )
                                }
                            }
                            app.allHistoryReleases.forEach { rel ->
                                val isOlderThanInstalled = installed != null && rel.versionCode < installed.versionCode
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "v${rel.versionName} (b${rel.versionCode})",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                        Text(
                                            text = listOfNotNull(
                                                rel.releasedAt.takeIf { it.isNotBlank() },
                                                SecurityUtils.formatBytes(rel.sizeBytes).takeIf { rel.sizeBytes > 0L }
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            if (isOlderThanInstalled) pendingRollbackRelease = rel
                                            else onDownload(app, rel)
                                        }
                                    ) {
                                        Text(if (isOlderThanInstalled) "Rollback" else "Tải")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Technical Info
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Thông tin kỹ thuật", style = MaterialTheme.typography.titleMedium)
                        if (app.packageName.isNotBlank()) {
                            TechRow("Package", app.packageName)
                        }
                        targetRelease?.let { rel ->
                            TechRow("Phiên bản", "${rel.versionName} (b${rel.versionCode})")
                            TechRow("minSdk", "API ${rel.minSdk}")
                            if (rel.supportedAbis.isNotEmpty()) {
                                TechRow("CPU ABI", rel.supportedAbis.joinToString(", "))
                            }
                            if (rel.sha256.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "SHA-256",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = SecurityUtils.shortHash(rel.sha256),
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                                        )
                                    }
                                    IconButton(onClick = { onCopy("SHA-256", rel.sha256) }) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Sao chép SHA-256")
                                    }
                                }
                            }
                        }
                        if (installed != null && app.packageName.isNotBlank()) {
                            OutlinedButton(
                                onClick = { onUninstall(app.packageName) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Gỡ cài đặt (v${installed.versionName})")
                            }
                        }
                    }
                }
            }

            // Community Reviews & Ratings (honest backend status)
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Forum,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text("Đánh giá & Bình luận", style = MaterialTheme.typography.titleMedium)
                        }

                        if (!state.isSupabaseConfigured) {
                            Text(
                                text = "Chưa kết nối máy chủ cộng đồng — bật Supabase trong Cài đặt để dùng lượt tải, đánh giá và bình luận thật.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            // Rating selector
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Chấm sao:", style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.width(8.dp))
                                for (star in 1..5) {
                                    IconButton(onClick = { reviewRating = star }) {
                                        Icon(
                                            imageVector = if (star <= reviewRating) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                            contentDescription = "$star sao",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = reviewAuthor,
                                onValueChange = { reviewAuthor = it },
                                label = { Text("Tên hiển thị") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = reviewComment,
                                onValueChange = { reviewComment = it },
                                label = { Text("Nhận xét của bạn") },
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    onSubmitReview(app.id, reviewAuthor, reviewRating, reviewComment)
                                    reviewComment = ""
                                },
                                enabled = reviewComment.isNotBlank()
                            ) {
                                Text("Gửi đánh giá")
                            }

                            state.reviewsError?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                            if (state.reviews.isEmpty() && !state.isReviewsLoading) {
                                Text(
                                    "Chưa có đánh giá nào cho ứng dụng này.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                state.reviews.forEach { r ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text(
                                                "${r.authorName} · ${"★".repeat(r.rating)}${"☆".repeat(5 - r.rating)}",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            if (r.comment.isNotBlank()) {
                                                Text(r.comment, style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fullScreenImageUrl?.let { url ->
        FullScreenImageDialog(
            url = url,
            imageLoader = imageLoader,
            onDismiss = { fullScreenImageUrl = null }
        )
    }

    if (showBugDialog) {
        BugReportDialog(
            appName = app.name,
            isSupabaseConnected = state.isSupabaseConfigured,
            onSubmitCloud = { desc ->
                onSubmitBugReportCloud(app, targetRelease?.versionName ?: "?", desc)
            },
            onShareReport = { desc ->
                onShareBugReport(app, targetRelease?.versionName ?: "?", desc)
            },
            onDismiss = { showBugDialog = false }
        )
    }

    pendingRollbackRelease?.let { oldRel ->
        RollbackWarningDialog(
            appName = app.name,
            targetVersionName = oldRel.versionName,
            onUninstallCurrent = { onUninstall(app.packageName) },
            onDownloadOldVersion = { onDownload(app, oldRel) },
            onDismiss = { pendingRollbackRelease = null }
        )
    }
}

@Composable
private fun TechRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
