package com.ldp.store.data

import org.json.JSONArray
import org.json.JSONObject

object CatalogParser {

    fun parseCatalog(jsonText: String): Result<StoreCatalog> {
        return try {
            val trimmed = jsonText.trim()
            if (trimmed.isEmpty()) {
                return Result.failure(IllegalArgumentException("Nội dung JSON trống."))
            }
            val root = JSONObject(trimmed)
            val schemaVersion = root.optInt("schemaVersion", 2)
            val storeName = root.optString("storeName", "LDP Store").ifBlank { "LDP Store" }
            val updatedAt = root.optString("updatedAt", "")
            val appsArray = root.optJSONArray("apps") ?: JSONArray()

            val apps = mutableListOf<StoreApp>()
            var skipped = 0
            for (i in 0 until appsArray.length()) {
                val item = appsArray.optJSONObject(i)
                if (item == null) {
                    skipped++
                    continue
                }
                val parsed = parseApp(item)
                if (parsed != null) {
                    apps.add(parsed)
                } else {
                    skipped++
                }
            }

            Result.success(
                StoreCatalog(
                    schemaVersion = schemaVersion,
                    storeName = storeName,
                    updatedAt = updatedAt,
                    apps = apps,
                    skippedInvalidCount = skipped
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun parseApp(obj: JSONObject): StoreApp? {
        return try {
            val rawId = obj.optString("id", "").trim()
            val name = obj.optString("name", "").trim()
            if (rawId.isEmpty() || name.isEmpty()) return null

            val safeId = SecurityUtils.sanitizeId(rawId)
            val type = AppType.fromWire(obj.optString("type", "android_apk"))
            val developer = obj.optString("developer", "").trim()
            val packageName = obj.optString("packageName", obj.optString("package_name", "")).trim()
            val category = obj.optString("category", "Khác").trim().ifEmpty { "Khác" }
            val shortDescription = obj.optString("shortDescription", obj.optString("short_description", "")).trim()
            val description = obj.optString("description", "").trim()
            val featured = obj.optBoolean("featured", false)

            val bannerUrl = cleanHttpsOrEmpty(obj.optString("bannerUrl", obj.optString("banner_url", "")))
            val iconUrl = cleanHttpsOrEmpty(obj.optString("iconUrl", obj.optString("icon_url", "")))
            val shareUrl = cleanHttpsOrEmpty(obj.optString("shareUrl", obj.optString("share_url", "")))
            val supportContact = obj.optString("supportContact", obj.optString("support_contact", "")).trim()

            val screenshotUrls = readStringList(obj.optJSONArray("screenshotUrls") ?: obj.optJSONArray("screenshot_urls"))
                .filter { SecurityUtils.isValidHttpsUrl(it) }
            val tags = readStringList(obj.optJSONArray("tags"))

            val channelsObj = obj.optJSONObject("channels")
            val stable = channelsObj?.optJSONObject("stable")?.let { parseRelease(it) }
                ?: obj.optString("downloadUrl", "").takeIf { it.isNotBlank() }?.let {
                    parseRelease(obj)
                }
            val beta = channelsObj?.optJSONObject("beta")?.let { parseRelease(it) }

            val releases = mutableListOf<ReleaseInfo>()
            val releasesArray = obj.optJSONArray("releases")
            if (releasesArray != null) {
                for (i in 0 until releasesArray.length()) {
                    val relObj = releasesArray.optJSONObject(i) ?: continue
                    parseRelease(relObj)?.let { releases.add(it) }
                }
            }

            val downloadCount = if (obj.has("download_count") && !obj.isNull("download_count")) {
                obj.optLong("download_count", 0L).coerceAtLeast(0L)
            } else null

            StoreApp(
                id = safeId,
                name = name,
                developer = developer,
                packageName = packageName,
                type = type,
                category = category,
                shortDescription = shortDescription,
                description = description,
                featured = featured,
                bannerUrl = bannerUrl,
                iconUrl = iconUrl,
                screenshotUrls = screenshotUrls,
                shareUrl = shareUrl,
                supportContact = supportContact,
                tags = tags,
                stable = stable,
                beta = beta,
                releases = releases,
                downloadCount = downloadCount
            )
        } catch (_: Exception) {
            null
        }
    }

    fun parseRelease(obj: JSONObject): ReleaseInfo? {
        return try {
            val versionName = obj.optString("versionName", "").trim()
            val versionCode = obj.optLong("versionCode", 0L)
            val downloadUrl = cleanHttpsOrEmpty(obj.optString("downloadUrl", ""))
            if (versionName.isEmpty() && versionCode <= 0L && downloadUrl.isEmpty()) {
                return null
            }
            val minSdk = obj.optInt("minSdk", 21).coerceAtLeast(1)
            val supportedAbis = readStringList(obj.optJSONArray("supportedAbis"))
            val sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L)
            val sha256 = SecurityUtils.normalizeSha256(obj.optString("sha256", ""))
            val changelog = obj.optString("changelog", "").trim()
            val releasedAt = obj.optString("releasedAt", "").trim()

            ReleaseInfo(
                versionName = versionName.ifEmpty { "0.0.0" },
                versionCode = versionCode.coerceAtLeast(0L),
                minSdk = minSdk,
                supportedAbis = supportedAbis,
                sizeBytes = sizeBytes,
                sha256 = sha256,
                downloadUrl = downloadUrl,
                changelog = changelog,
                releasedAt = releasedAt
            )
        } catch (_: Exception) {
            null
        }
    }

    fun serializeCatalog(catalog: StoreCatalog): String {
        val root = JSONObject()
        root.put("schemaVersion", catalog.schemaVersion)
        root.put("storeName", catalog.storeName)
        root.put("updatedAt", catalog.updatedAt)
        val appsArray = JSONArray()
        catalog.apps.forEach { appsArray.put(serializeApp(it)) }
        root.put("apps", appsArray)
        return root.toString(2)
    }

    fun serializeApp(app: StoreApp): JSONObject {
        val obj = JSONObject()
        obj.put("id", SecurityUtils.sanitizeId(app.id))
        obj.put("name", app.name.trim())
        obj.put("developer", app.developer.trim())
        obj.put("packageName", app.packageName.trim())
        obj.put("type", app.type.wireValue)
        obj.put("category", app.category.trim())
        obj.put("shortDescription", app.shortDescription.trim())
        obj.put("description", app.description.trim())
        obj.put("featured", app.featured)
        obj.put("bannerUrl", app.bannerUrl.trim())
        obj.put("iconUrl", app.iconUrl.trim())
        obj.put("screenshotUrls", JSONArray(app.screenshotUrls))
        obj.put("shareUrl", app.shareUrl.trim())
        obj.put("supportContact", app.supportContact.trim())
        obj.put("tags", JSONArray(app.tags))

        val channels = JSONObject()
        app.stable?.let { channels.put("stable", serializeRelease(it)) }
        app.beta?.let { channels.put("beta", serializeRelease(it)) }
        obj.put("channels", channels)

        val releasesArray = JSONArray()
        app.releases.forEach { releasesArray.put(serializeRelease(it)) }
        obj.put("releases", releasesArray)
        return obj
    }

    fun serializeRelease(release: ReleaseInfo): JSONObject {
        val obj = JSONObject()
        obj.put("versionName", release.versionName.trim())
        obj.put("versionCode", release.versionCode)
        obj.put("minSdk", release.minSdk)
        obj.put("supportedAbis", JSONArray(release.supportedAbis))
        obj.put("sizeBytes", release.sizeBytes)
        obj.put("sha256", SecurityUtils.normalizeSha256(release.sha256))
        obj.put("downloadUrl", release.downloadUrl.trim())
        obj.put("changelog", release.changelog.trim())
        obj.put("releasedAt", release.releasedAt.trim())
        return obj
    }

    fun validateAppEntry(app: StoreApp): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        if (app.id.isBlank()) {
            issues.add(ValidationIssue("id", "Thiếu ID định danh ứng dụng."))
        }
        if (app.name.isBlank()) {
            issues.add(ValidationIssue("name", "Thiếu tên ứng dụng."))
        }
        if (app.type == AppType.ANDROID_APK && app.packageName.isBlank()) {
            issues.add(ValidationIssue("packageName", "Ứng dụng APK cần có packageName."))
        }
        if (app.bannerUrl.isNotBlank() && !SecurityUtils.isValidHttpsUrl(app.bannerUrl)) {
            issues.add(ValidationIssue("bannerUrl", "bannerUrl phải dùng https://."))
        }
        if (app.iconUrl.isNotBlank() && !SecurityUtils.isValidHttpsUrl(app.iconUrl)) {
            issues.add(ValidationIssue("iconUrl", "iconUrl phải dùng https://."))
        }
        if (app.shareUrl.isNotBlank() && !SecurityUtils.isValidHttpsUrl(app.shareUrl)) {
            issues.add(ValidationIssue("shareUrl", "shareUrl phải dùng https://."))
        }
        app.screenshotUrls.forEachIndexed { idx, url ->
            if (!SecurityUtils.isValidHttpsUrl(url)) {
                issues.add(ValidationIssue("screenshotUrls[$idx]", "Ảnh chụp màn hình phải dùng https://."))
            }
        }
        val stable = app.stable
        if (stable == null) {
            issues.add(ValidationIssue("channels.stable", "Thiếu bản phát hành kênh stable."))
        } else {
            validateRelease("stable", stable, issues)
        }
        app.beta?.let { validateRelease("beta", it, issues) }
        app.releases.forEachIndexed { idx, rel ->
            validateRelease("releases[$idx]", rel, issues)
        }
        return issues
    }

    private fun validateRelease(prefix: String, release: ReleaseInfo, issues: MutableList<ValidationIssue>) {
        if (release.downloadUrl.isBlank()) {
            issues.add(ValidationIssue("$prefix.downloadUrl", "Thiếu đường dẫn tải HTTPS."))
        } else if (!SecurityUtils.isValidHttpsUrl(release.downloadUrl)) {
            issues.add(ValidationIssue("$prefix.downloadUrl", "downloadUrl phải dùng https:// (từ chối http/file/javascript)."))
        }
        if (release.versionName.isBlank()) {
            issues.add(ValidationIssue("$prefix.versionName", "Thiếu versionName."))
        }
        if (release.versionCode <= 0L) {
            issues.add(ValidationIssue("$prefix.versionCode", "versionCode phải lớn hơn 0."))
        }
        if (release.sha256.isNotBlank() && !SecurityUtils.isValidSha256Format(release.sha256)) {
            issues.add(ValidationIssue("$prefix.sha256", "SHA-256 phải gồm đúng 64 ký tự hex (0-9, a-f)."))
        } else if (release.sha256.isBlank()) {
            issues.add(ValidationIssue("$prefix.sha256", "Khuyến nghị bổ sung SHA-256 để xác minh file tải.", isError = false))
        }
    }

    private fun cleanHttpsOrEmpty(raw: String): String {
        val trimmed = raw.trim()
        return if (SecurityUtils.isValidHttpsUrl(trimmed)) trimmed else ""
    }

    private fun readStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val value = arr.optString(i, "").trim()
            if (value.isNotEmpty()) list.add(value)
        }
        return list
    }
}
