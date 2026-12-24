package com.ldp.store.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ldp.store.BuildConfig
import com.ldp.store.data.ApkInspector
import com.ldp.store.data.AppReview
import com.ldp.store.data.AppType
import com.ldp.store.data.BugReport
import com.ldp.store.data.CatalogParser
import com.ldp.store.data.CatalogSource
import com.ldp.store.data.CompatibilityResolver
import com.ldp.store.data.DownloadEngine
import com.ldp.store.data.DownloadStatus
import com.ldp.store.data.DownloadTaskState
import com.ldp.store.data.ImageCacheLoader
import com.ldp.store.data.InstalledAppInfo
import com.ldp.store.data.InstalledAppsScanner
import com.ldp.store.data.LocalCatalogCache
import com.ldp.store.data.ReleaseChannel
import com.ldp.store.data.ReleaseInfo
import com.ldp.store.data.SecurityUtils
import com.ldp.store.data.StaticJsonBackend
import com.ldp.store.data.StoreApp
import com.ldp.store.data.StoreCatalog
import com.ldp.store.data.StoreCategories
import com.ldp.store.data.StorePrefs
import com.ldp.store.data.SupabaseRestBackend
import com.ldp.store.data.ThemeMode
import com.ldp.store.data.UpdateCheckInterval
import com.ldp.store.worker.UpdateCheckWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class StoreUiState(
    val selectedTab: Int = 0,
    val isRefreshing: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val catalog: StoreCatalog = StoreCatalog(),
    val catalogSource: CatalogSource = CatalogSource.BUNDLED_SAMPLE,
    val statusBanner: String? = null,
    val snackbarMessage: String? = null,
    val searchQuery: String = "",
    val selectedCategory: String = StoreCategories.ALL,
    val installedMap: Map<String, InstalledAppInfo> = emptyMap(),
    val updates: List<CompatibilityResolver.UpdateCandidate> = emptyList(),
    val downloads: List<DownloadTaskState> = emptyList(),
    val selectedAppId: String? = null,
    val showAdminStudio: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.AMOLED,
    val catalogUrl: String = "",
    val defaultAllowBeta: Boolean = false,
    val betaEnabledAppIds: Set<String> = emptySet(),
    val autoDeleteApk: Boolean = true,
    val updateInterval: UpdateCheckInterval = UpdateCheckInterval.OFF,
    val supabaseUrl: String = "",
    val supabaseAnonKey: String = "",
    val isSupabaseConfigured: Boolean = false,
    val isAdminSignedIn: Boolean = false,
    val adminEmail: String = "",
    val isAuthLoading: Boolean = false,
    val apkCacheBytes: Long = 0L,
    val imageCacheBytes: Long = 0L,
    val reviews: List<AppReview> = emptyList(),
    val isReviewsLoading: Boolean = false,
    val reviewsError: String? = null,
    val isInspectingApk: Boolean = false,
    val adminDraftApps: List<StoreApp> = emptyList(),
    val canRequestPackageInstalls: Boolean = true,
    val pendingInstallQueueCount: Int = 0
) {
    val selectedApp: StoreApp?
        get() = selectedAppId?.let { id -> catalog.apps.firstOrNull { it.id == id } }
}

class StoreViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext: Context = application.applicationContext
    val prefs = StorePrefs(appContext)
    private val cache = LocalCatalogCache(appContext)
    private val staticBackend = StaticJsonBackend(prefs, cache)
    private val supabaseBackend = SupabaseRestBackend(prefs, cache, staticBackend)
    private val scanner = InstalledAppsScanner(appContext)
    val imageLoader = ImageCacheLoader(appContext)

    private val batchExpectedTaskIds = mutableSetOf<String>()
    private val readyToInstallQueue = ArrayDeque<String>()
    private var isInstallerPromptActive = false
    private var waitingPermissionTaskId: String? = null
    private var pendingAutoInstallTaskId: String? = null

    val downloadEngine = DownloadEngine(
        context = appContext,
        onDownloadVerified = { task ->
            if (activeBackend().isCloudCommunityEnabled) {
                activeBackend().incrementDownload(task.appId).onSuccess { newCount ->
                    _uiState.update { state ->
                        val updatedApps = state.catalog.apps.map {
                            if (it.id == task.appId) it.copy(downloadCount = newCount) else it
                        }
                        state.copy(catalog = state.catalog.copy(apps = updatedApps))
                    }
                }
            }
            refreshCacheSizes()
            if (task.appType == AppType.ANDROID_APK) {
                val enqueueBatch = synchronized(this@StoreViewModel) {
                    if (batchExpectedTaskIds.remove(task.taskId)) {
                        if (!readyToInstallQueue.contains(task.taskId)) {
                            readyToInstallQueue.addLast(task.taskId)
                        }
                        updatePendingQueueCount()
                        true
                    } else {
                        false
                    }
                }
                if (enqueueBatch) {
                    withContext(Dispatchers.Main) {
                        if (!isInstallerPromptActive) {
                            launchNextFromInstallQueue()
                        }
                    }
                } else if (pendingAutoInstallTaskId == task.taskId) {
                    pendingAutoInstallTaskId = null
                    withContext(Dispatchers.Main) {
                        installApk(task)
                    }
                }
            }
        }
    )

    private val _uiState = MutableStateFlow(
        StoreUiState(
            themeMode = prefs.themeMode,
            catalogUrl = prefs.catalogUrl,
            defaultAllowBeta = prefs.defaultAllowBeta,
            betaEnabledAppIds = prefs.betaEnabledAppIds,
            autoDeleteApk = prefs.autoDeleteApk,
            updateInterval = prefs.updateInterval,
            supabaseUrl = prefs.supabaseUrl,
            supabaseAnonKey = prefs.supabaseAnonKey,
            isSupabaseConfigured = prefs.isSupabaseConfigured,
            isAdminSignedIn = prefs.isAdminSignedIn,
            adminEmail = prefs.adminEmail,
            canRequestPackageInstalls = checkCanRequestPackageInstalls()
        )
    )
    val uiState: StateFlow<StoreUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            downloadEngine.tasks.collect { tasks ->
                _uiState.update { it.copy(downloads = tasks) }
            }
        }
    }

    private fun activeBackend() =
        if (prefs.isSupabaseConfigured) supabaseBackend else staticBackend

    /**
     * Called after first Compose frame renders so launch is instant (zero-splash).
     */
    fun bootstrapAsync() {
        if (_uiState.value.hasLoadedOnce) return
        viewModelScope.launch {
            loadCatalogInternal(forceRefresh = false)
            refreshCacheSizes()
        }
    }

    fun refreshCatalog() {
        viewModelScope.launch {
            loadCatalogInternal(forceRefresh = true)
            refreshCacheSizes()
        }
    }

    private suspend fun loadCatalogInternal(forceRefresh: Boolean) {
        _uiState.update { it.copy(isRefreshing = true) }
        val result = activeBackend().loadCatalog(forceRefresh)
        val installed = withContext(Dispatchers.IO) {
            scanner.scanCatalogPackages(result.catalog.apps)
        }
        val updates = computeUpdates(result.catalog.apps, installed)

        _uiState.update { state ->
            state.copy(
                isRefreshing = false,
                hasLoadedOnce = true,
                catalog = result.catalog,
                catalogSource = result.source,
                statusBanner = result.errorMessage,
                installedMap = installed,
                updates = updates,
                adminDraftApps = if (state.adminDraftApps.isEmpty()) result.catalog.apps else state.adminDraftApps
            )
        }
    }

    fun refreshInstalledApps() {
        val canInstall = checkCanRequestPackageInstalls()
        _uiState.update { it.copy(canRequestPackageInstalls = canInstall) }
        viewModelScope.launch(Dispatchers.IO) {
            val apps = _uiState.value.catalog.apps
            val installed = scanner.scanCatalogPackages(apps)
            if (prefs.autoDeleteApk) {
                installed.forEach { (pkg, info) ->
                    val match = apps.firstOrNull { it.packageName == pkg }
                    if (match != null) {
                        downloadEngine.cleanupInstalledApkIfMatches(match.id, info.versionCode)
                    }
                }
            }
            val updates = computeUpdates(apps, installed)
            _uiState.update { it.copy(installedMap = installed, updates = updates) }
            refreshCacheSizes()

            withContext(Dispatchers.Main) {
                // Resume single pending install after returning from unknown sources settings
                val waitingId = waitingPermissionTaskId
                if (waitingId != null && canInstall) {
                    waitingPermissionTaskId = null
                    val task = _uiState.value.downloads.firstOrNull {
                        it.taskId == waitingId && it.status == DownloadStatus.COMPLETED
                    }
                    if (task != null) {
                        installApk(task)
                        return@withContext
                    }
                }

                // Advance sequential "Cập nhật tất cả" install queue when returning from system installer
                if (isInstallerPromptActive) {
                    isInstallerPromptActive = false
                    if (canInstall && readyToInstallQueue.isNotEmpty()) {
                        launchNextFromInstallQueue()
                    }
                }
            }
        }
    }

    private fun computeUpdates(
        apps: List<StoreApp>,
        installed: Map<String, InstalledAppInfo>
    ): List<CompatibilityResolver.UpdateCandidate> {
        return CompatibilityResolver.findUpdates(
            catalogApps = apps,
            installedMap = installed,
            defaultAllowBeta = prefs.defaultAllowBeta,
            betaEnabledAppIds = prefs.betaEnabledAppIds,
            selfPackageName = appContext.packageName,
            selfVersionCode = BuildConfig.VERSION_CODE.toLong(),
            selfVersionName = BuildConfig.VERSION_NAME
        )
    }

    fun selectTab(index: Int) {
        _uiState.update {
            it.copy(
                selectedTab = index.coerceIn(0, 3),
                selectedAppId = null,
                showAdminStudio = false
            )
        }
    }

    fun openAppDetail(appId: String) {
        _uiState.update { it.copy(selectedAppId = appId, showAdminStudio = false) }
        loadReviews(appId)
    }

    fun closeSubScreen() {
        _uiState.update { it.copy(selectedAppId = null, showAdminStudio = false) }
    }

    fun openAdminStudio() {
        _uiState.update {
            it.copy(
                showAdminStudio = true,
                selectedAppId = null,
                adminDraftApps = it.adminDraftApps.ifEmpty { it.catalog.apps }
            )
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setSelectedCategory(category: String) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.themeMode = mode
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun saveCatalogUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isNotEmpty() && !SecurityUtils.isValidHttpsUrl(trimmed)) {
            showMessage("URL catalog phải bắt đầu bằng https://")
            return
        }
        prefs.catalogUrl = trimmed
        _uiState.update { it.copy(catalogUrl = trimmed) }
        refreshCatalog()
    }

    fun useBundledSampleCatalog() {
        prefs.catalogUrl = ""
        _uiState.update { it.copy(catalogUrl = "") }
        viewModelScope.launch {
            val raw = cache.readBundledSample()
            val parsed = CatalogParser.parseCatalog(raw).getOrDefault(StoreCatalog())
            val installed = withContext(Dispatchers.IO) { scanner.scanCatalogPackages(parsed.apps) }
            _uiState.update {
                it.copy(
                    catalog = parsed,
                    catalogSource = CatalogSource.BUNDLED_SAMPLE,
                    statusBanner = null,
                    installedMap = installed,
                    updates = computeUpdates(parsed.apps, installed),
                    adminDraftApps = parsed.apps
                )
            }
            showMessage("Đã nạp dữ liệu mẫu.")
        }
    }

    fun setDefaultAllowBeta(allow: Boolean) {
        prefs.defaultAllowBeta = allow
        _uiState.update { state ->
            state.copy(
                defaultAllowBeta = allow,
                updates = computeUpdates(state.catalog.apps, state.installedMap)
            )
        }
    }

    fun toggleAppBeta(appId: String, enabled: Boolean) {
        prefs.toggleBetaForApp(appId, enabled)
        _uiState.update { state ->
            val nextSet = prefs.betaEnabledAppIds
            state.copy(
                betaEnabledAppIds = nextSet,
                updates = computeUpdates(state.catalog.apps, state.installedMap)
            )
        }
    }

    fun setAutoDeleteApk(enabled: Boolean) {
        prefs.autoDeleteApk = enabled
        _uiState.update { it.copy(autoDeleteApk = enabled) }
    }

    fun setUpdateInterval(interval: UpdateCheckInterval) {
        prefs.updateInterval = interval
        UpdateCheckWorker.schedule(appContext, interval)
        _uiState.update { it.copy(updateInterval = interval) }
        showMessage(
            if (interval == UpdateCheckInterval.OFF) "Đã tắt thông báo cập nhật nền."
            else "Đã bật kiểm tra nền mỗi ${interval.label}."
        )
    }

    fun saveSupabaseConfig(url: String, anonKey: String) {
        val cleanUrl = url.trim().trimEnd('/')
        val cleanKey = anonKey.trim()
        if (cleanUrl.isNotEmpty() && !SecurityUtils.isValidHttpsUrl(cleanUrl)) {
            showMessage("Supabase URL phải dùng https://")
            return
        }
        prefs.supabaseUrl = cleanUrl
        prefs.supabaseAnonKey = cleanKey
        if (!prefs.isSupabaseConfigured) {
            prefs.clearAdminSession()
        }
        _uiState.update {
            it.copy(
                supabaseUrl = cleanUrl,
                supabaseAnonKey = cleanKey,
                isSupabaseConfigured = prefs.isSupabaseConfigured,
                isAdminSignedIn = prefs.isAdminSignedIn,
                adminEmail = prefs.adminEmail
            )
        }
        showMessage(
            if (prefs.isSupabaseConfigured) "Đã lưu cấu hình Supabase. Đang đồng bộ..."
            else "Đã tắt kết nối Supabase — quay về chế độ JSON tĩnh."
        )
        refreshCatalog()
    }

    fun signInAdmin(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthLoading = true) }
            val result = supabaseBackend.signInAdmin(email, password)
            _uiState.update {
                it.copy(
                    isAuthLoading = false,
                    isAdminSignedIn = prefs.isAdminSignedIn,
                    adminEmail = prefs.adminEmail
                )
            }
            result.fold(
                onSuccess = { showMessage("Đăng nhập Admin thành công: $it") },
                onFailure = { showMessage(it.message ?: "Đăng nhập thất bại.") }
            )
        }
    }

    fun signOutAdmin() {
        viewModelScope.launch {
            supabaseBackend.signOutAdmin()
            _uiState.update { it.copy(isAdminSignedIn = false, adminEmail = "") }
            showMessage("Đã đăng xuất tài khoản Admin.")
        }
    }

    fun startDownload(app: StoreApp, release: ReleaseInfo, autoInstallWhenReady: Boolean = true) {
        if (app.type == AppType.WEB_APP) {
            openExternalHttpsUrl(release.downloadUrl)
            return
        }
        val key = downloadEngine.taskKey(app.id, release.versionCode)
        val existingCompleted = _uiState.value.downloads.firstOrNull {
            it.taskId == key && it.status == DownloadStatus.COMPLETED && !it.localFilePath.isNullOrBlank()
        }
        if (app.type == AppType.ANDROID_APK && existingCompleted != null && File(existingCompleted.localFilePath!!).exists()) {
            installApk(existingCompleted)
            return
        }
        if (app.type == AppType.ANDROID_APK && autoInstallWhenReady) {
            pendingAutoInstallTaskId = key
        }
        downloadEngine.enqueue(app, release)
        showMessage("Đã thêm ${app.name} (${release.versionName}) vào hàng đợi tải.")
    }

    fun updateAll() {
        val candidates = _uiState.value.updates
        if (candidates.isEmpty()) {
            showMessage("Tất cả ứng dụng đã ở phiên bản mới nhất.")
            return
        }
        synchronized(this) {
            batchExpectedTaskIds.clear()
            readyToInstallQueue.clear()
            candidates.forEach { candidate ->
                val taskId = downloadEngine.taskKey(candidate.app.id, candidate.targetRelease.versionCode)
                val alreadyDone = _uiState.value.downloads.firstOrNull {
                    it.taskId == taskId && it.status == DownloadStatus.COMPLETED && !it.localFilePath.isNullOrBlank()
                }
                if (alreadyDone != null && File(alreadyDone.localFilePath!!).exists()) {
                    readyToInstallQueue.addLast(taskId)
                } else {
                    batchExpectedTaskIds.add(taskId)
                    downloadEngine.enqueue(candidate.app, candidate.targetRelease)
                }
            }
            updatePendingQueueCount()
        }
        selectTab(2)
        showMessage(
            "Đã xếp hàng ${candidates.size} bản cập nhật. Do giới hạn Android, từng hộp thoại cài đặt hệ thống sẽ mở lần lượt để bạn xác nhận."
        )
        if (!isInstallerPromptActive && readyToInstallQueue.isNotEmpty()) {
            launchNextFromInstallQueue()
        }
    }

    fun launchNextFromInstallQueue() {
        val nextTaskId = synchronized(this) {
            if (readyToInstallQueue.isEmpty()) null else readyToInstallQueue.removeFirst().also {
                updatePendingQueueCount()
            }
        } ?: return
        val task = _uiState.value.downloads.firstOrNull {
            it.taskId == nextTaskId && it.status == DownloadStatus.COMPLETED
        } ?: run {
            launchNextFromInstallQueue()
            return
        }
        installApk(task)
    }

    private fun updatePendingQueueCount() {
        val count = readyToInstallQueue.size
        _uiState.update { it.copy(pendingInstallQueueCount = count) }
    }

    fun loadReviews(appId: String) {
        if (!activeBackend().isCloudCommunityEnabled) {
            _uiState.update { it.copy(reviews = emptyList(), isReviewsLoading = false, reviewsError = null) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isReviewsLoading = true, reviewsError = null) }
            activeBackend().fetchReviews(appId).fold(
                onSuccess = { list ->
                    _uiState.update { it.copy(reviews = list, isReviewsLoading = false) }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(isReviewsLoading = false, reviewsError = err.message) }
                }
            )
        }
    }

    fun submitReview(appId: String, authorName: String, rating: Int, comment: String) {
        viewModelScope.launch {
            val review = AppReview(
                appId = appId,
                authorName = authorName.ifBlank { "Người dùng" },
                rating = rating,
                comment = comment
            )
            activeBackend().submitReview(review).fold(
                onSuccess = {
                    showMessage("Đã gửi đánh giá.")
                    loadReviews(appId)
                },
                onFailure = { showMessage(it.message ?: "Không gửi được đánh giá.") }
            )
        }
    }

    fun submitBugReport(app: StoreApp, releaseVersion: String, description: String) {
        val report = BugReport(
            appId = app.id,
            appVersion = releaseVersion,
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            description = description
        )
        viewModelScope.launch {
            activeBackend().submitBugReport(report).fold(
                onSuccess = { showMessage("Đã gửi báo lỗi lên Supabase.") },
                onFailure = { showMessage(it.message ?: "Không gửi được báo lỗi.") }
            )
        }
    }

    fun shareBugReport(app: StoreApp, releaseVersion: String, description: String) {
        val text = buildString {
            appendLine("[Báo lỗi LDP Store] ${app.name} ($releaseVersion)")
            appendLine("Thiết bị: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Hệ điều hành: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Mô tả: $description")
        }
        sharePlainText(text, "Báo lỗi ${app.name}")
    }

    fun clearAllCaches() {
        viewModelScope.launch(Dispatchers.IO) {
            downloadEngine.clearAllCachedApks()
            imageLoader.clearAll()
            refreshCacheSizes()
            showMessage("Đã dọn bộ nhớ đệm APK và ảnh.")
        }
    }

    fun refreshCacheSizes() {
        viewModelScope.launch(Dispatchers.IO) {
            val apkBytes = SecurityUtils.folderSizeBytes(downloadEngine.downloadsDir)
            val imgBytes = imageLoader.diskCacheSizeBytes()
            _uiState.update { it.copy(apkCacheBytes = apkBytes, imageCacheBytes = imgBytes) }
        }
    }

    // ---- Admin Studio helpers ----
    fun saveAdminDraftApp(app: StoreApp) {
        val sanitized = app.copy(id = SecurityUtils.sanitizeId(app.id))
        _uiState.update { state ->
            val list = state.adminDraftApps.toMutableList()
            val idx = list.indexOfFirst { it.id == sanitized.id }
            if (idx >= 0) list[idx] = sanitized else list.add(0, sanitized)
            state.copy(adminDraftApps = list)
        }
        showMessage("Đã lưu mục '${sanitized.name}' vào bản nháp Admin Studio.")
    }

    fun deleteAdminDraftApp(appId: String) {
        _uiState.update { state ->
            state.copy(adminDraftApps = state.adminDraftApps.filterNot { it.id == appId })
        }
        showMessage("Đã xóa mục khỏi bản nháp.")
    }

    fun buildExportCatalogJson(): String {
        val catalog = StoreCatalog(
            schemaVersion = 2,
            storeName = _uiState.value.catalog.storeName.ifBlank { "LDP Store" },
            updatedAt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
                .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
                .format(java.util.Date()),
            apps = _uiState.value.adminDraftApps
        )
        return CatalogParser.serializeCatalog(catalog)
    }

    fun applyDraftToLocalCatalog() {
        val json = buildExportCatalogJson()
        cache.save(json)
        val parsed = CatalogParser.parseCatalog(json).getOrNull() ?: return
        _uiState.update { it.copy(catalog = parsed, catalogSource = CatalogSource.OFFLINE_CACHE) }
        refreshInstalledApps()
        showMessage("Đã áp dụng bản nháp vào kho cục bộ.")
    }

    fun pushDraftAppToSupabase(app: StoreApp) {
        viewModelScope.launch {
            supabaseBackend.upsertApp(app).fold(
                onSuccess = {
                    showMessage("Đã đẩy '${app.name}' lên Supabase.")
                    refreshCatalog()
                },
                onFailure = { showMessage(it.message ?: "Đẩy lên Supabase thất bại.") }
            )
        }
    }

    fun deleteAppFromSupabase(appId: String) {
        viewModelScope.launch {
            supabaseBackend.deleteApp(appId).fold(
                onSuccess = {
                    showMessage("Đã xóa ứng dụng trên Supabase.")
                    refreshCatalog()
                },
                onFailure = { showMessage(it.message ?: "Xóa trên Supabase thất bại.") }
            )
        }
    }

    fun inspectLocalApk(uri: Uri, onResult: (com.ldp.store.data.InspectedApkResult) -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isInspectingApk = true) }
            val result = ApkInspector.inspectFromUri(appContext, uri)
            _uiState.update { it.copy(isInspectingApk = false) }
            result.fold(
                onSuccess = {
                    showMessage("Đã quét APK: ${it.packageName} (${it.versionName})")
                    onResult(it)
                },
                onFailure = { showMessage(it.message ?: "Không quét được APK.") }
            )
        }
    }

    fun exportJsonToUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val json = buildExportCatalogJson()
                appContext.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                showMessage("Đã lưu apps.json thành công.")
            } catch (_: Exception) {
                showMessage("Không thể lưu file apps.json.")
            }
        }
    }

    // ---- Android Direct Installer & Intent Helpers ----
    fun checkCanRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
    }

    fun openInstallUnknownAppsSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${appContext.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(intent)
            } catch (_: Exception) {
                showMessage("Không thể mở cài đặt nguồn không xác định.")
            }
        }
    }

    fun installApk(task: DownloadTaskState) {
        if (task.appType != AppType.ANDROID_APK) {
            shareDownloadedFile(task)
            return
        }
        val path = task.localFilePath
        if (path.isNullOrBlank()) {
            showMessage("Không tìm thấy tệp APK đã tải.")
            return
        }
        val file = File(path)
        if (!file.exists()) {
            showMessage("Tệp APK đã bị xóa. Vui lòng tải lại.")
            return
        }

        // Verify file remains strictly inside app downloads directory
        val basePath = downloadEngine.downloadsDir.canonicalPath.let {
            if (it.endsWith(File.separator)) it else it + File.separator
        }
        if (!file.canonicalPath.startsWith(basePath)) {
            showMessage("Đường dẫn APK không hợp lệ.")
            return
        }

        // Re-verify expected SHA-256 before handing file to Android package installer
        if (task.expectedSha256.isNotBlank() &&
            !SecurityUtils.matchesExpectedSha256(task.expectedSha256, task.verifiedSha256.orEmpty())
        ) {
            runCatching { file.delete() }
            showMessage("Mã SHA-256 không khớp — đã xóa APK và chặn cài đặt.")
            return
        }

        if (!checkCanRequestPackageInstalls()) {
            waitingPermissionTaskId = task.taskId
            _uiState.update { it.copy(canRequestPackageInstalls = false) }
            showMessage("Hãy bật quyền 'Cài đặt ứng dụng không xác định' cho LDP Store rồi quay lại.")
            openInstallUnknownAppsSettings()
            return
        }

        try {
            val contentUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            isInstallerPromptActive = true
            appContext.startActivity(installIntent)
        } catch (_: Exception) {
            isInstallerPromptActive = false
            showMessage("Không thể mở trình cài đặt APK hệ thống.")
        }
    }

    fun openExternalHttpsUrl(rawUrl: String) {
        if (!SecurityUtils.isValidHttpsUrl(rawUrl)) {
            showMessage("Liên kết không hợp lệ (chỉ hỗ trợ https://).")
            return
        }
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        } catch (_: Exception) {
            showMessage("Không tìm thấy trình duyệt để mở liên kết.")
        }
    }

    fun openInstalledApp(packageName: String) {
        try {
            val launch = appContext.packageManager.getLaunchIntentForPackage(packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(launch)
            } else {
                showMessage("Không tìm thấy giao diện mở ứng dụng.")
            }
        } catch (_: Exception) {
            showMessage("Không thể mở ứng dụng.")
        }
    }

    fun requestUninstallPackage(packageName: String) {
        try {
            val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        } catch (_: Exception) {
            showMessage("Không thể mở trình gỡ cài đặt.")
        }
    }

    fun shareDownloadedFile(task: DownloadTaskState) {
        try {
            val uri: Uri? = when {
                !task.contentUriString.isNullOrBlank() -> Uri.parse(task.contentUriString)
                !task.localFilePath.isNullOrBlank() -> {
                    val file = File(task.localFilePath)
                    if (!file.exists()) null
                    else FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
                }
                else -> null
            }
            if (uri == null) {
                sharePlainText(task.downloadUrl, "Chia sẻ liên kết tải ${task.appName}")
                return
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "${task.appName} ${task.versionName}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, "Chia sẻ tệp ${task.appName}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(chooser)
        } catch (_: Exception) {
            showMessage("Không thể chia sẻ tệp.")
        }
    }

    fun sharePlainText(text: String, title: String) {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                putExtra(Intent.EXTRA_SUBJECT, title)
            }
            val chooser = Intent.createChooser(intent, title).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(chooser)
        } catch (_: Exception) {
            showMessage("Không thể mở hộp thoại chia sẻ.")
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        showMessage("Đã sao chép $label.")
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }
}
