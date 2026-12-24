package com.ldp.store.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.ldp.store.data.AppType
import com.ldp.store.data.CatalogParser
import com.ldp.store.data.InspectedApkResult
import com.ldp.store.data.ReleaseInfo
import com.ldp.store.data.SecurityUtils
import com.ldp.store.data.StoreApp
import com.ldp.store.data.StoreCategories
import com.ldp.store.ui.StoreUiState
import com.ldp.store.ui.components.InfoBannerCard
import com.ldp.store.ui.components.TypeBadge

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdminStudioScreen(
    state: StoreUiState,
    onBack: () -> Unit,
    onInspectApkUri: (Uri, (InspectedApkResult) -> Unit) -> Unit,
    onSaveDraftApp: (StoreApp) -> Unit,
    onDeleteDraftApp: (String) -> Unit,
    onApplyLocal: () -> Unit,
    onCopyJson: () -> Unit,
    onShareJson: () -> Unit,
    onExportJsonToUri: (Uri) -> Unit,
    onPushToSupabase: (StoreApp) -> Unit,
    onDeleteFromSupabase: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var idInput by remember { mutableStateOf("") }
    var nameInput by remember { mutableStateOf("") }
    var devInput by remember { mutableStateOf("LDP Studio") }
    var packageInput by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(AppType.ANDROID_APK) }
    var selectedCategory by remember { mutableStateOf("Công cụ") }
    var shortDescInput by remember { mutableStateOf("") }
    var descInput by remember { mutableStateOf("") }
    var featured by remember { mutableStateOf(false) }
    var iconUrlInput by remember { mutableStateOf("") }
    var bannerUrlInput by remember { mutableStateOf("") }
    var screenshotsInput by remember { mutableStateOf("") }
    var versionNameInput by remember { mutableStateOf("1.0.0") }
    var versionCodeInput by remember { mutableStateOf("1") }
    var minSdkInput by remember { mutableStateOf("21") }
    var abisInput by remember { mutableStateOf("arm64-v8a,armeabi-v7a") }
    var sizeBytesInput by remember { mutableStateOf("0") }
    var sha256Input by remember { mutableStateOf("") }
    var downloadUrlInput by remember { mutableStateOf("") }
    var changelogInput by remember { mutableStateOf("") }
    var releasedAtInput by remember { mutableStateOf("2026-12-24") }
    var betaVersionNameInput by remember { mutableStateOf("") }
    var betaVersionCodeInput by remember { mutableStateOf("") }
    var betaDownloadUrlInput by remember { mutableStateOf("") }
    var minSdkNote by remember { mutableStateOf<String?>(null) }

    val apkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onInspectApkUri(uri) { result ->
                if (idInput.isBlank()) {
                    idInput = SecurityUtils.sanitizeId(result.packageName.substringAfterLast('.'))
                }
                if (nameInput.isBlank()) nameInput = result.appLabel
                packageInput = result.packageName
                selectedType = AppType.ANDROID_APK
                versionNameInput = result.versionName
                versionCodeInput = result.versionCode.toString()
                if (result.minSdk != null) {
                    minSdkInput = result.minSdk.toString()
                    minSdkNote = null
                } else {
                    minSdkNote = "Không đọc được minSdk trên máy Android cũ (< API 24), hãy nhập thủ công."
                }
                abisInput = result.supportedAbis.joinToString(",")
                sizeBytesInput = result.sizeBytes.toString()
                sha256Input = result.sha256
            }
        }
    }

    val saveJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) onExportJsonToUri(uri)
    }

    val currentDraft = buildDraftApp(
        idInput, nameInput, devInput, packageInput, selectedType, selectedCategory,
        shortDescInput, descInput, featured, iconUrlInput, bannerUrlInput, screenshotsInput,
        versionNameInput, versionCodeInput, minSdkInput, abisInput, sizeBytesInput, sha256Input,
        downloadUrlInput, changelogInput, releasedAtInput,
        betaVersionNameInput, betaVersionCodeInput, betaDownloadUrlInput
    )
    val validationIssues = remember(currentDraft) { CatalogParser.validateAppEntry(currentDraft) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Admin Studio") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("admin_back_button")) {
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
                .testTag("admin_studio_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // APK Inspector CTA
            item {
                Button(
                    onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                    enabled = !state.isInspectingApk,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_scan_apk_button")
                ) {
                    Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.isInspectingApk) "Đang quét APK & tính SHA-256..." else "Quét file .apk từ máy (tự lấy SHA-256)")
                }
            }

            minSdkNote?.let { note ->
                item {
                    InfoBannerCard(
                        icon = Icons.Outlined.FileOpen,
                        text = note,
                        isWarning = true
                    )
                }
            }

            // Form Card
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
                        Text("Thêm / Sửa mục ứng dụng", style = MaterialTheme.typography.titleMedium)

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppType.entries.forEach { t ->
                                FilterChip(
                                    selected = selectedType == t,
                                    onClick = { selectedType = t },
                                    label = { Text(t.badgeLabel) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = idInput,
                            onValueChange = { idInput = it },
                            label = { Text("ID (a-z, 0-9, -, _)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it },
                            label = { Text("Tên ứng dụng") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = devInput,
                            onValueChange = { devInput = it },
                            label = { Text("Nhà phát triển") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (selectedType == AppType.ANDROID_APK) {
                            OutlinedTextField(
                                value = packageInput,
                                onValueChange = { packageInput = it },
                                label = { Text("packageName (vd com.ldp.vpn)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Text("Danh mục", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StoreCategories.APP_CATEGORIES.forEach { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(cat) }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Nổi bật (hiển thị Banner)", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = featured, onCheckedChange = { featured = it })
                        }

                        OutlinedTextField(
                            value = shortDescInput,
                            onValueChange = { shortDescInput = it },
                            label = { Text("Mô tả ngắn") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = descInput,
                            onValueChange = { descInput = it },
                            label = { Text("Mô tả chi tiết") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = iconUrlInput,
                            onValueChange = { iconUrlInput = it },
                            label = { Text("URL Icon (https://)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = bannerUrlInput,
                            onValueChange = { bannerUrlInput = it },
                            label = { Text("URL Banner (https://)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = screenshotsInput,
                            onValueChange = { screenshotsInput = it },
                            label = { Text("Screenshot URLs (phân cách dấu phẩy)") },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text("Kênh Stable", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = versionNameInput,
                                onValueChange = { versionNameInput = it },
                                label = { Text("versionName") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = versionCodeInput,
                                onValueChange = { versionCodeInput = it },
                                label = { Text("versionCode") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = minSdkInput,
                                onValueChange = { minSdkInput = it },
                                label = { Text("minSdk") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = sizeBytesInput,
                                onValueChange = { sizeBytesInput = it },
                                label = { Text("sizeBytes") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = abisInput,
                            onValueChange = { abisInput = it },
                            label = { Text("supportedAbis (vd arm64-v8a,armeabi-v7a)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = sha256Input,
                            onValueChange = { sha256Input = it },
                            label = { Text("SHA-256 (64 ký tự hex)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = downloadUrlInput,
                            onValueChange = { downloadUrlInput = it },
                            label = { Text("downloadUrl (https://)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = changelogInput,
                            onValueChange = { changelogInput = it },
                            label = { Text("Changelog") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = releasedAtInput,
                            onValueChange = { releasedAtInput = it },
                            label = { Text("Ngày phát hành (YYYY-MM-DD)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text("Kênh Beta (Tùy chọn)", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = betaVersionNameInput,
                                onValueChange = { betaVersionNameInput = it },
                                label = { Text("Beta versionName") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = betaVersionCodeInput,
                                onValueChange = { betaVersionCodeInput = it },
                                label = { Text("Beta versionCode") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = betaDownloadUrlInput,
                            onValueChange = { betaDownloadUrlInput = it },
                            label = { Text("Beta downloadUrl (https://)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Live Schema Validation
                        if (validationIssues.isNotEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Kiểm tra hợp lệ schema:", style = MaterialTheme.typography.labelLarge)
                                    validationIssues.forEach { issue ->
                                        Text(
                                            text = "${if (issue.isError) "✖" else "⚠"} ${issue.field}: ${issue.message}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (issue.isError) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onSaveDraftApp(currentDraft) },
                                enabled = validationIssues.none { it.isError },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Lưu vào bản nháp")
                            }
                            if (state.isAdminSignedIn) {
                                OutlinedButton(
                                    onClick = { onPushToSupabase(currentDraft) },
                                    enabled = validationIssues.none { it.isError }
                                ) {
                                    Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Đẩy cloud")
                                }
                            }
                        }
                    }
                }
            }

            // Export tools
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Xuất apps.json (${state.adminDraftApps.size} mục)", style = MaterialTheme.typography.titleMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(onClick = onApplyLocal) {
                                Text("Áp dụng cục bộ")
                            }
                            OutlinedButton(onClick = onCopyJson) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Sao chép")
                            }
                            OutlinedButton(onClick = { saveJsonLauncher.launch("apps.json") }) {
                                Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Lưu file")
                            }
                            OutlinedButton(onClick = onShareJson) {
                                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Chia sẻ")
                            }
                        }
                    }
                }
            }

            // Existing Draft Apps
            item {
                Text("Danh sách trong bản nháp", style = MaterialTheme.typography.titleMedium)
            }
            items(state.adminDraftApps, key = { "draft_${it.id}" }) { app ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(app.name, style = MaterialTheme.typography.titleSmall)
                                TypeBadge(app.type)
                            }
                            Text(
                                "${app.id} · v${app.stable?.versionName ?: "?"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            idInput = app.id
                            nameInput = app.name
                            devInput = app.developer
                            packageInput = app.packageName
                            selectedType = app.type
                            selectedCategory = app.category
                            shortDescInput = app.shortDescription
                            descInput = app.description
                            featured = app.featured
                            iconUrlInput = app.iconUrl
                            bannerUrlInput = app.bannerUrl
                            screenshotsInput = app.screenshotUrls.joinToString(",")
                            app.stable?.let { s ->
                                versionNameInput = s.versionName
                                versionCodeInput = s.versionCode.toString()
                                minSdkInput = s.minSdk.toString()
                                abisInput = s.supportedAbis.joinToString(",")
                                sizeBytesInput = s.sizeBytes.toString()
                                sha256Input = s.sha256
                                downloadUrlInput = s.downloadUrl
                                changelogInput = s.changelog
                                releasedAtInput = s.releasedAt
                            }
                            betaVersionNameInput = app.beta?.versionName.orEmpty()
                            betaVersionCodeInput = app.beta?.versionCode?.toString().orEmpty()
                            betaDownloadUrlInput = app.beta?.downloadUrl.orEmpty()
                        }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Sửa mục")
                        }
                        IconButton(onClick = {
                            onDeleteDraftApp(app.id)
                            if (state.isAdminSignedIn) onDeleteFromSupabase(app.id)
                        }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Xóa mục", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

private fun buildDraftApp(
    id: String,
    name: String,
    developer: String,
    packageName: String,
    type: AppType,
    category: String,
    shortDesc: String,
    desc: String,
    featured: Boolean,
    iconUrl: String,
    bannerUrl: String,
    screenshots: String,
    versionName: String,
    versionCode: String,
    minSdk: String,
    abis: String,
    sizeBytes: String,
    sha256: String,
    downloadUrl: String,
    changelog: String,
    releasedAt: String,
    betaVersionName: String,
    betaVersionCode: String,
    betaDownloadUrl: String
): StoreApp {
    val stable = ReleaseInfo(
        versionName = versionName.trim(),
        versionCode = versionCode.trim().toLongOrNull() ?: 0L,
        minSdk = minSdk.trim().toIntOrNull() ?: 21,
        supportedAbis = abis.split(",").map { it.trim() }.filter { it.isNotEmpty() },
        sizeBytes = sizeBytes.trim().toLongOrNull() ?: 0L,
        sha256 = sha256.trim(),
        downloadUrl = downloadUrl.trim(),
        changelog = changelog.trim(),
        releasedAt = releasedAt.trim()
    )
    val beta = if (betaVersionName.isNotBlank() || betaDownloadUrl.isNotBlank()) {
        ReleaseInfo(
            versionName = betaVersionName.trim(),
            versionCode = betaVersionCode.trim().toLongOrNull() ?: (stable.versionCode + 1L),
            minSdk = stable.minSdk,
            supportedAbis = stable.supportedAbis,
            sizeBytes = stable.sizeBytes,
            downloadUrl = betaDownloadUrl.trim(),
            releasedAt = releasedAt.trim()
        )
    } else null

    return StoreApp(
        id = id.trim(),
        name = name.trim(),
        developer = developer.trim(),
        packageName = packageName.trim(),
        type = type,
        category = category,
        shortDescription = shortDesc.trim(),
        description = desc.trim(),
        featured = featured,
        bannerUrl = bannerUrl.trim(),
        iconUrl = iconUrl.trim(),
        screenshotUrls = screenshots.split(",").map { it.trim() }.filter { it.isNotEmpty() },
        stable = stable,
        beta = beta
    )
}
