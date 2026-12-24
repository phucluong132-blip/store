package com.ldp.store.data

enum class AppType(val wireValue: String, val badgeLabel: String) {
    ANDROID_APK("android_apk", "APK"),
    WEB_APP("web_app", "WEB"),
    WINDOWS_EXE("windows_exe", "PC");

    companion object {
        fun fromWire(value: String?): AppType = when (value?.trim()?.lowercase()) {
            "web_app", "web" -> WEB_APP
            "windows_exe", "windows", "exe", "pc" -> WINDOWS_EXE
            else -> ANDROID_APK
        }
    }
}

enum class ReleaseChannel(val wireValue: String, val label: String) {
    STABLE("stable", "Ổn định"),
    BETA("beta", "Beta");

    companion object {
        fun fromWire(value: String?): ReleaseChannel = when (value?.trim()?.lowercase()) {
            "beta" -> BETA
            else -> STABLE
        }
    }
}

enum class ThemeMode(val wireValue: String, val label: String) {
    AMOLED("amoled", "AMOLED Đen"),
    DARK("dark", "Tối"),
    LIGHT("light", "Sáng"),
    SYSTEM("system", "Theo hệ thống");

    companion object {
        fun fromWire(value: String?): ThemeMode = entries.firstOrNull { it.wireValue == value } ?: AMOLED
    }
}

enum class UpdateCheckInterval(val hours: Long, val label: String) {
    OFF(0L, "Tắt"),
    EVERY_6H(6L, "6 giờ"),
    EVERY_12H(12L, "12 giờ"),
    EVERY_24H(24L, "24 giờ");

    companion object {
        fun fromHours(hours: Long): UpdateCheckInterval =
            entries.firstOrNull { it.hours == hours } ?: OFF
    }
}

data class ReleaseInfo(
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int = 21,
    val supportedAbis: List<String> = emptyList(),
    val sizeBytes: Long = 0L,
    val sha256: String = "",
    val downloadUrl: String = "",
    val changelog: String = "",
    val releasedAt: String = ""
)

data class StoreApp(
    val id: String,
    val name: String,
    val developer: String = "",
    val packageName: String = "",
    val type: AppType = AppType.ANDROID_APK,
    val category: String = "Khác",
    val shortDescription: String = "",
    val description: String = "",
    val featured: Boolean = false,
    val bannerUrl: String = "",
    val iconUrl: String = "",
    val screenshotUrls: List<String> = emptyList(),
    val shareUrl: String = "",
    val supportContact: String = "",
    val tags: List<String> = emptyList(),
    val stable: ReleaseInfo? = null,
    val beta: ReleaseInfo? = null,
    val releases: List<ReleaseInfo> = emptyList(),
    val downloadCount: Long? = null
) {
    fun releaseFor(channel: ReleaseChannel): ReleaseInfo? = when (channel) {
        ReleaseChannel.BETA -> beta ?: stable
        ReleaseChannel.STABLE -> stable ?: beta
    }

    val allHistoryReleases: List<ReleaseInfo>
        get() {
            val combined = mutableListOf<ReleaseInfo>()
            stable?.let { combined.add(it) }
            beta?.let { if (combined.none { r -> r.versionCode == it.versionCode }) combined.add(it) }
            releases.forEach { rel ->
                if (combined.none { r -> r.versionCode == rel.versionCode && r.versionName == rel.versionName }) {
                    combined.add(rel)
                }
            }
            return combined.sortedByDescending { it.versionCode }
        }
}

data class StoreCatalog(
    val schemaVersion: Int = 2,
    val storeName: String = "LDP Store",
    val updatedAt: String = "",
    val apps: List<StoreApp> = emptyList(),
    val skippedInvalidCount: Int = 0
)

data class InstalledAppInfo(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val canLaunch: Boolean
)

enum class AppActionState {
    INSTALL,
    UPDATE,
    OPEN,
    LAUNCH_WEB,
    DOWNLOAD_WINDOWS,
    INCOMPATIBLE_SDK,
    INCOMPATIBLE_ABI,
    ROLLBACK_REQUIRED
}

data class AppCompatibilityResult(
    val actionState: AppActionState,
    val isCompatible: Boolean,
    val reason: String? = null
)

data class AppReview(
    val id: String = "",
    val appId: String,
    val authorName: String,
    val rating: Int,
    val comment: String,
    val createdAt: String = ""
)

data class BugReport(
    val appId: String,
    val appVersion: String,
    val deviceModel: String,
    val androidVersion: String,
    val description: String
)

data class ValidationIssue(
    val field: String,
    val message: String,
    val isError: Boolean = true
)

object StoreCategories {
    const val ALL = "Tất cả"
    val ALL_FILTERS = listOf(
        ALL,
        "Công cụ",
        "Tiện ích",
        "Game",
        "Mạng xã hội",
        "Web App",
        "PC Windows",
        "Khác"
    )
    val APP_CATEGORIES = ALL_FILTERS.drop(1)
}
