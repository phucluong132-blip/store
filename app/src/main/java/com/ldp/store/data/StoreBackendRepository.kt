package com.ldp.store.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class CatalogLoadResult(
    val catalog: StoreCatalog,
    val source: CatalogSource,
    val errorMessage: String? = null
)

enum class CatalogSource {
    REMOTE_GITHUB,
    REMOTE_SUPABASE,
    OFFLINE_CACHE,
    BUNDLED_SAMPLE
}

interface StoreBackendRepository {
    val isCloudCommunityEnabled: Boolean
    val isAdminAuthenticated: Boolean
    suspend fun loadCatalog(forceRefresh: Boolean): CatalogLoadResult
    suspend fun fetchReviews(appId: String): Result<List<AppReview>>
    suspend fun submitReview(review: AppReview): Result<Unit>
    suspend fun submitBugReport(report: BugReport): Result<Unit>
    suspend fun incrementDownload(appId: String): Result<Long>
    suspend fun signInAdmin(email: String, password: String): Result<String>
    suspend fun signOutAdmin()
    suspend fun upsertApp(app: StoreApp): Result<Unit>
    suspend fun deleteApp(appId: String): Result<Unit>
}

object StoreHttpClient {
    val shared: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}

class LocalCatalogCache(private val context: Context) {
    private val cacheFile: File
        get() = File(context.filesDir, "catalog_cache_v2.json")

    fun save(rawJson: String) {
        try {
            val tmp = File(context.filesDir, "catalog_cache_v2.json.tmp")
            tmp.writeText(rawJson, Charsets.UTF_8)
            tmp.renameTo(cacheFile)
        } catch (_: Exception) {
            // Ignore disk write failure on full storage
        }
    }

    fun read(): String? = try {
        if (cacheFile.exists()) cacheFile.readText(Charsets.UTF_8) else null
    } catch (_: Exception) {
        null
    }

    fun readBundledSample(): String = try {
        context.assets.open("sample_catalog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
    } catch (_: Exception) {
        """{"schemaVersion":2,"storeName":"LDP Store","apps":[]}"""
    }
}

class StaticJsonBackend(
    private val prefs: StorePrefs,
    private val cache: LocalCatalogCache,
    private val client: OkHttpClient = StoreHttpClient.shared
) : StoreBackendRepository {

    override val isCloudCommunityEnabled: Boolean = false
    override val isAdminAuthenticated: Boolean = false

    override suspend fun loadCatalog(forceRefresh: Boolean): CatalogLoadResult =
        withContext(Dispatchers.IO) {
            val url = prefs.catalogUrl.trim()
            if (url.isNotEmpty()) {
                if (!SecurityUtils.isValidHttpsUrl(url)) {
                    return@withContext loadOfflineFallback("URL catalog không hợp lệ (chỉ chấp nhận https://).")
                }
                val fetched = fetchRemoteJson(url)
                if (fetched != null) {
                    val parsed = CatalogParser.parseCatalog(fetched)
                    if (parsed.isSuccess) {
                        cache.save(fetched)
                        prefs.lastCatalogUpdatedAt = System.currentTimeMillis()
                        return@withContext CatalogLoadResult(
                            catalog = parsed.getOrThrow(),
                            source = CatalogSource.REMOTE_GITHUB
                        )
                    } else {
                        return@withContext loadOfflineFallback("Không đọc được JSON từ server.")
                    }
                } else {
                    return@withContext loadOfflineFallback("Mất kết nối — đang xem bản lưu offline.")
                }
            }
            loadOfflineFallback(null)
        }

    private fun loadOfflineFallback(error: String?): CatalogLoadResult {
        val cachedRaw = cache.read()
        if (!cachedRaw.isNullOrBlank()) {
            val cached = CatalogParser.parseCatalog(cachedRaw).getOrNull()
            if (cached != null) {
                return CatalogLoadResult(cached, CatalogSource.OFFLINE_CACHE, error)
            }
        }
        val sampleRaw = cache.readBundledSample()
        val sample = CatalogParser.parseCatalog(sampleRaw).getOrDefault(StoreCatalog())
        return CatalogLoadResult(sample, CatalogSource.BUNDLED_SAMPLE, error)
    }

    private fun fetchRemoteJson(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                // Enforce HTTPS even after redirects
                if (!SecurityUtils.isValidHttpsUrl(resp.request.url.toString())) return null
                resp.body?.string()
            }
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun fetchReviews(appId: String): Result<List<AppReview>> =
        Result.failure(IllegalStateException("Chưa kết nối máy chủ cộng đồng."))

    override suspend fun submitReview(review: AppReview): Result<Unit> =
        Result.failure(IllegalStateException("Chưa kết nối Supabase trong Cài đặt."))

    override suspend fun submitBugReport(report: BugReport): Result<Unit> =
        Result.failure(IllegalStateException("Chưa kết nối Supabase."))

    override suspend fun incrementDownload(appId: String): Result<Long> =
        Result.failure(IllegalStateException("Chưa kết nối Supabase."))

    override suspend fun signInAdmin(email: String, password: String): Result<String> =
        Result.failure(IllegalStateException("Hãy cấu hình Supabase URL và Anon Key trước."))

    override suspend fun signOutAdmin() = Unit

    override suspend fun upsertApp(app: StoreApp): Result<Unit> =
        Result.failure(IllegalStateException("Chưa kết nối Supabase."))

    override suspend fun deleteApp(appId: String): Result<Unit> =
        Result.failure(IllegalStateException("Chưa kết nối Supabase."))
}

class SupabaseRestBackend(
    private val prefs: StorePrefs,
    private val cache: LocalCatalogCache,
    private val staticFallback: StaticJsonBackend,
    private val client: OkHttpClient = StoreHttpClient.shared
) : StoreBackendRepository {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override val isCloudCommunityEnabled: Boolean
        get() = prefs.isSupabaseConfigured

    override val isAdminAuthenticated: Boolean
        get() = prefs.isAdminSignedIn

    private fun baseUrl(): String = prefs.supabaseUrl.trimEnd('/')
    private fun anonKey(): String = prefs.supabaseAnonKey

    private fun Request.Builder.withSupabaseHeaders(useAdminToken: Boolean = false): Request.Builder {
        header("apikey", anonKey())
        val bearer = if (useAdminToken && prefs.adminAccessToken.isNotBlank()) {
            prefs.adminAccessToken
        } else {
            anonKey()
        }
        header("Authorization", "Bearer $bearer")
        header("Accept", "application/json")
        return this
    }

    override suspend fun loadCatalog(forceRefresh: Boolean): CatalogLoadResult =
        withContext(Dispatchers.IO) {
            if (!prefs.isSupabaseConfigured) {
                return@withContext staticFallback.loadCatalog(forceRefresh)
            }
            val endpoint = "${baseUrl()}/rest/v1/apps?select=*&order=featured.desc,updated_at.desc"
            if (!SecurityUtils.isValidHttpsUrl(endpoint)) {
                return@withContext staticFallback.loadCatalog(forceRefresh)
            }
            try {
                val req = Request.Builder()
                    .url(endpoint)
                    .withSupabaseHeaders()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext staticFallback.loadCatalog(forceRefresh).copy(
                            errorMessage = "Không tải được catalog từ Supabase (HTTP ${resp.code})."
                        )
                    }
                    val body = resp.body?.string().orEmpty()
                    val wrapped = JSONObject()
                        .put("schemaVersion", 2)
                        .put("storeName", "LDP Store")
                        .put("apps", JSONArray(body))
                        .toString()
                    val parsed = CatalogParser.parseCatalog(wrapped)
                    if (parsed.isSuccess) {
                        cache.save(wrapped)
                        prefs.lastCatalogUpdatedAt = System.currentTimeMillis()
                        CatalogLoadResult(parsed.getOrThrow(), CatalogSource.REMOTE_SUPABASE)
                    } else {
                        staticFallback.loadCatalog(forceRefresh)
                    }
                }
            } catch (_: Exception) {
                staticFallback.loadCatalog(forceRefresh).copy(
                    errorMessage = "Mất kết nối Supabase — đang xem bản lưu offline."
                )
            }
        }

    override suspend fun fetchReviews(appId: String): Result<List<AppReview>> =
        withContext(Dispatchers.IO) {
            if (!prefs.isSupabaseConfigured) {
                return@withContext Result.failure(IllegalStateException("Chưa cấu hình Supabase."))
            }
            try {
                val safeId = URLEncoder.encode(SecurityUtils.sanitizeId(appId), "UTF-8")
                val url = "${baseUrl()}/rest/v1/app_reviews?app_id=eq.$safeId&select=*&order=created_at.desc&limit=50"
                val req = Request.Builder().url(url).withSupabaseHeaders().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(IllegalStateException("Lỗi tải đánh giá (HTTP ${resp.code})."))
                    }
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    val list = mutableListOf<AppReview>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        list.add(
                            AppReview(
                                id = obj.optString("id"),
                                appId = obj.optString("app_id"),
                                authorName = obj.optString("author_name", "Người dùng"),
                                rating = obj.optInt("rating", 5).coerceIn(1, 5),
                                comment = obj.optString("comment", ""),
                                createdAt = obj.optString("created_at", "")
                            )
                        )
                    }
                    Result.success(list)
                }
            } catch (e: Exception) {
                Result.failure(IllegalStateException("Không thể tải đánh giá: ${e.localizedMessage ?: "lỗi mạng"}"))
            }
        }

    override suspend fun submitReview(review: AppReview): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!prefs.isSupabaseConfigured) {
                return@withContext Result.failure(IllegalStateException("Chưa cấu hình Supabase."))
            }
            try {
                val payload = JSONObject()
                    .put("app_id", SecurityUtils.sanitizeId(review.appId))
                    .put("author_name", review.authorName.trim().ifEmpty { "Người dùng" }.take(60))
                    .put("rating", review.rating.coerceIn(1, 5))
                    .put("comment", review.comment.trim().take(1000))
                val req = Request.Builder()
                    .url("${baseUrl()}/rest/v1/app_reviews")
                    .withSupabaseHeaders()
                    .header("Prefer", "return=minimal")
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) Result.success(Unit)
                    else Result.failure(IllegalStateException("Không gửi được đánh giá (HTTP ${resp.code})."))
                }
            } catch (_: Exception) {
                Result.failure(IllegalStateException("Lỗi mạng khi gửi đánh giá."))
            }
        }

    override suspend fun submitBugReport(report: BugReport): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!prefs.isSupabaseConfigured) {
                return@withContext Result.failure(IllegalStateException("Chưa cấu hình Supabase."))
            }
            try {
                val payload = JSONObject()
                    .put("app_id", SecurityUtils.sanitizeId(report.appId))
                    .put("app_version", report.appVersion.take(40))
                    .put("device_model", report.deviceModel.take(80))
                    .put("android_version", report.androidVersion.take(40))
                    .put("description", report.description.trim().take(2000))
                val req = Request.Builder()
                    .url("${baseUrl()}/rest/v1/bug_reports")
                    .withSupabaseHeaders()
                    .header("Prefer", "return=minimal")
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) Result.success(Unit)
                    else Result.failure(IllegalStateException("Không gửi được báo lỗi (HTTP ${resp.code})."))
                }
            } catch (_: Exception) {
                Result.failure(IllegalStateException("Lỗi mạng khi gửi báo lỗi."))
            }
        }

    override suspend fun incrementDownload(appId: String): Result<Long> =
        withContext(Dispatchers.IO) {
            if (!prefs.isSupabaseConfigured) {
                return@withContext Result.failure(IllegalStateException("Chưa cấu hình Supabase."))
            }
            try {
                val payload = JSONObject().put("target_app_id", SecurityUtils.sanitizeId(appId))
                val req = Request.Builder()
                    .url("${baseUrl()}/rest/v1/rpc/increment_download")
                    .withSupabaseHeaders()
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                    }
                    val count = resp.body?.string()?.trim()?.toLongOrNull() ?: 0L
                    Result.success(count)
                }
            } catch (_: Exception) {
                Result.failure(IllegalStateException("Lỗi cập nhật lượt tải."))
            }
        }

    override suspend fun signInAdmin(email: String, password: String): Result<String> =
        withContext(Dispatchers.IO) {
            if (!prefs.isSupabaseConfigured) {
                return@withContext Result.failure(IllegalStateException("Hãy nhập Supabase URL và Anon Key trước."))
            }
            if (email.isBlank() || password.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Vui lòng nhập đủ email và mật khẩu."))
            }
            try {
                val payload = JSONObject()
                    .put("email", email.trim())
                    .put("password", password)
                val req = Request.Builder()
                    .url("${baseUrl()}/auth/v1/token?grant_type=password")
                    .header("apikey", anonKey())
                    .header("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(IllegalStateException("Đăng nhập thất bại (HTTP ${resp.code}). Kiểm tra email/mật khẩu."))
                    }
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val token = json.optString("access_token", "")
                    val userEmail = json.optJSONObject("user")?.optString("email", email.trim()) ?: email.trim()
                    if (token.isBlank()) {
                        return@withContext Result.failure(IllegalStateException("Phản hồi đăng nhập thiếu token."))
                    }
                    prefs.adminAccessToken = token
                    prefs.adminEmail = userEmail
                    Result.success(userEmail)
                }
            } catch (_: Exception) {
                Result.failure(IllegalStateException("Không thể kết nối máy chủ xác thực Supabase."))
            }
        }

    override suspend fun signOutAdmin() {
        prefs.clearAdminSession()
    }

    override suspend fun upsertApp(app: StoreApp): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!isAdminAuthenticated) {
                return@withContext Result.failure(IllegalStateException("Cần đăng nhập tài khoản Admin trước."))
            }
            try {
                val channels = JSONObject()
                app.stable?.let { channels.put("stable", CatalogParser.serializeRelease(it)) }
                app.beta?.let { channels.put("beta", CatalogParser.serializeRelease(it)) }
                val releasesArr = JSONArray()
                app.releases.forEach { releasesArr.put(CatalogParser.serializeRelease(it)) }

                val row = JSONObject()
                    .put("id", SecurityUtils.sanitizeId(app.id))
                    .put("name", app.name.trim())
                    .put("developer", app.developer.trim())
                    .put("package_name", app.packageName.trim())
                    .put("type", app.type.wireValue)
                    .put("category", app.category.trim())
                    .put("short_description", app.shortDescription.trim())
                    .put("description", app.description.trim())
                    .put("featured", app.featured)
                    .put("banner_url", app.bannerUrl.trim())
                    .put("icon_url", app.iconUrl.trim())
                    .put("screenshot_urls", JSONArray(app.screenshotUrls))
                    .put("share_url", app.shareUrl.trim())
                    .put("support_contact", app.supportContact.trim())
                    .put("tags", JSONArray(app.tags))
                    .put("channels", channels)
                    .put("releases", releasesArr)

                val req = Request.Builder()
                    .url("${baseUrl()}/rest/v1/apps?on_conflict=id")
                    .withSupabaseHeaders(useAdminToken = true)
                    .header("Prefer", "resolution=merge-duplicates,return=minimal")
                    .post(row.toString().toRequestBody(jsonMedia))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) Result.success(Unit)
                    else Result.failure(IllegalStateException("Đẩy ứng dụng thất bại (HTTP ${resp.code}). Kiểm tra quyền Admin RLS."))
                }
            } catch (_: Exception) {
                Result.failure(IllegalStateException("Lỗi mạng khi đẩy lên Supabase."))
            }
        }

    override suspend fun deleteApp(appId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!isAdminAuthenticated) {
                return@withContext Result.failure(IllegalStateException("Cần đăng nhập Admin trước."))
            }
            try {
                val safeId = URLEncoder.encode(SecurityUtils.sanitizeId(appId), "UTF-8")
                val req = Request.Builder()
                    .url("${baseUrl()}/rest/v1/apps?id=eq.$safeId")
                    .withSupabaseHeaders(useAdminToken = true)
                    .delete()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) Result.success(Unit)
                    else Result.failure(IllegalStateException("Xóa thất bại (HTTP ${resp.code})."))
                }
            } catch (_: Exception) {
                Result.failure(IllegalStateException("Lỗi mạng khi xóa ứng dụng."))
            }
        }
}
