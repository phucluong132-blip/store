package com.ldp.store.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.ldp.store.BuildConfig
import com.ldp.store.data.SecurityUtils
import com.ldp.store.data.ThemeMode
import com.ldp.store.data.UpdateCheckInterval
import com.ldp.store.ui.StoreUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: StoreUiState,
    onSaveCatalogUrl: (String) -> Unit,
    onUseSampleCatalog: () -> Unit,
    onRefreshCatalog: () -> Unit,
    onSaveSupabase: (String, String) -> Unit,
    onAdminSignIn: (String, String) -> Unit,
    onAdminSignOut: () -> Unit,
    onOpenAdminStudio: () -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onAllowBetaChange: (Boolean) -> Unit,
    onAutoDeleteChange: (Boolean) -> Unit,
    onUpdateIntervalChange: (UpdateCheckInterval) -> Unit,
    onOpenInstallSettings: () -> Unit,
    onClearCaches: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var catalogUrlInput by remember(state.catalogUrl) { mutableStateOf(state.catalogUrl) }
    var supabaseUrlInput by remember(state.supabaseUrl) { mutableStateOf(state.supabaseUrl) }
    var supabaseKeyInput by remember(state.supabaseAnonKey) { mutableStateOf(state.supabaseAnonKey) }
    var adminEmailInput by remember { mutableStateOf("") }
    var adminPasswordInput by remember { mutableStateOf("") }
    var pendingInterval by remember { mutableStateOf<UpdateCheckInterval?>(null) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingInterval?.let { onUpdateIntervalChange(it) }
        pendingInterval = null
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Cài đặt & Quản lý",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Admin Studio launcher
        item {
            SettingsCard(
                icon = Icons.Outlined.AdminPanelSettings,
                title = "Admin Studio (Quản lý kho ứng dụng)",
                subtitle = "Hoạt động cả khi offline: quét APK lấy SHA-256, soạn/kiểm tra & xuất apps.json."
            ) {
                Button(
                    onClick = onOpenAdminStudio,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_admin_studio_button")
                ) {
                    Text("Mở Admin Studio")
                }
            }
        }

        // Catalog URL
        item {
            SettingsCard(
                icon = Icons.Outlined.Link,
                title = "Nguồn URL apps.json (HTTPS)",
                subtitle = "Kết nối trực tiếp file apps.json tĩnh trên GitHub hoặc server riêng."
            ) {
                OutlinedTextField(
                    value = catalogUrlInput,
                    onValueChange = { catalogUrlInput = it },
                    label = { Text("URL catalog (https://...)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_url_input")
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onSaveCatalogUrl(catalogUrlInput) },
                        modifier = Modifier.testTag("save_catalog_url_button")
                    ) {
                        Text("Lưu & tải")
                    }
                    OutlinedButton(onClick = onRefreshCatalog) {
                        Text("Làm mới")
                    }
                    TextButton(onClick = onUseSampleCatalog) {
                        Text("Dùng dữ liệu mẫu")
                    }
                }
            }
        }

        // Supabase Cloud Backend
        item {
            SettingsCard(
                icon = Icons.Outlined.CloudSync,
                title = "Cloud Backend (Supabase REST)",
                subtitle = if (state.isSupabaseConfigured) {
                    "Đã cấu hình — bật lượt tải, đánh giá sao, bình luận và báo lỗi thật."
                } else {
                    "Tùy chọn: để trống nếu chỉ dùng file JSON tĩnh miễn phí."
                }
            ) {
                OutlinedTextField(
                    value = supabaseUrlInput,
                    onValueChange = { supabaseUrlInput = it },
                    label = { Text("Supabase URL (https://xxx.supabase.co)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = supabaseKeyInput,
                    onValueChange = { supabaseKeyInput = it },
                    label = { Text("Supabase Anon Key (public)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onSaveSupabase(supabaseUrlInput, supabaseKeyInput) }) {
                        Text("Lưu cấu hình")
                    }
                    if (state.isSupabaseConfigured) {
                        TextButton(onClick = {
                            supabaseUrlInput = ""
                            supabaseKeyInput = ""
                            onSaveSupabase("", "")
                        }) {
                            Text("Ngắt kết nối")
                        }
                    }
                }

                if (state.isSupabaseConfigured) {
                    Spacer(Modifier.height(4.dp))
                    if (state.isAdminSignedIn) {
                        Text(
                            text = "Đã đăng nhập Admin: ${state.adminEmail}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedButton(onClick = onAdminSignOut) {
                            Text("Đăng xuất Admin")
                        }
                    } else {
                        Text(
                            text = "Đăng nhập Admin (chỉ tài khoản trong bảng admin_users được sửa catalog):",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = adminEmailInput,
                            onValueChange = { adminEmailInput = it },
                            label = { Text("Email Admin") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = adminPasswordInput,
                            onValueChange = { adminPasswordInput = it },
                            label = { Text("Mật khẩu") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                onAdminSignIn(adminEmailInput, adminPasswordInput)
                                adminPasswordInput = ""
                            },
                            enabled = !state.isAuthLoading
                        ) {
                            Text(if (state.isAuthLoading) "Đang xác thực..." else "Đăng nhập Admin")
                        }
                    }
                }
            }
        }

        // Theme selector
        item {
            SettingsCard(
                icon = Icons.Outlined.Palette,
                title = "Giao diện",
                subtitle = "Tối ưu AMOLED phẳng, không blur/gradient nặng cho máy RAM 2–4GB."
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.themeMode == mode,
                            onClick = { onThemeChange(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("theme_chip_${mode.wireValue}")
                        )
                    }
                }
            }
        }

        // Notifications & Channel
        item {
            SettingsCard(
                icon = Icons.Outlined.NotificationsActive,
                title = "Cập nhật nền & Kênh mặc định",
                subtitle = "Chỉ chạy qua WorkManager khi có mạng."
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    UpdateCheckInterval.entries.forEach { interval ->
                        FilterChip(
                            selected = state.updateInterval == interval,
                            onClick = {
                                if (interval != UpdateCheckInterval.OFF &&
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    pendingInterval = interval
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onUpdateIntervalChange(interval)
                                }
                            },
                            label = { Text(interval.label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Cho phép kênh Beta mặc định", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Ưu tiên hiển thị bản Beta nếu ứng dụng có phát hành",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.defaultAllowBeta,
                        onCheckedChange = onAllowBetaChange
                    )
                }
            }
        }

        // Cache management
        item {
            SettingsCard(
                icon = Icons.Outlined.CleaningServices,
                title = "Bộ nhớ đệm APK & Ảnh",
                subtitle = "APK: ${SecurityUtils.formatBytes(state.apkCacheBytes)} · Ảnh: ${SecurityUtils.formatBytes(state.imageCacheBytes)}"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Tự xóa APK sau khi cài xong", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Chỉ dọn khi xác nhận versionCode mới đã cài",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.autoDeleteApk,
                        onCheckedChange = onAutoDeleteChange
                    )
                }
                OutlinedButton(
                    onClick = onClearCaches,
                    modifier = Modifier.testTag("clear_cache_button")
                ) {
                    Text("Dọn bộ nhớ đệm ngay")
                }
            }
        }

        // Direct install permissions & security info
        item {
            SettingsCard(
                icon = Icons.Outlined.Security,
                title = "Quyền cài đặt APK & Bảo mật",
                subtitle = if (state.canRequestPackageInstalls) {
                    "Đã cấp quyền cài ứng dụng không xác định"
                } else {
                    "Chưa cấp quyền cài ứng dụng không xác định"
                }
            ) {
                Text(
                    text = "Đã bật REQUEST_INSTALL_PACKAGES và QUERY_ALL_PACKAGES để quét động mọi ứng dụng android_apk trong apps.json và mở trình cài đặt trực tiếp. Mọi tệp vẫn bắt buộc tải qua HTTPS và xác minh SHA-256 dạng stream trước khi cài.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    OutlinedButton(
                        onClick = onOpenInstallSettings,
                        modifier = Modifier.testTag("open_unknown_sources_settings_button")
                    ) {
                        Text(
                            if (state.canRequestPackageInstalls) "Xem cài đặt quyền nguồn không xác định"
                            else "Bật quyền cài ứng dụng không xác định"
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "Phiên bản: ${BuildConfig.VERSION_NAME} (b${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun SettingsCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}
