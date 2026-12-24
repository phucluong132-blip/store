package com.ldp.store.data

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

data class InspectedApkResult(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int?,
    val supportedAbis: List<String>,
    val sizeBytes: Long,
    val sha256: String
)

object ApkInspector {

    suspend fun inspectFromUri(context: Context, uri: Uri): Result<InspectedApkResult> =
        withContext(Dispatchers.IO) {
            val tempApk = File(context.cacheDir, "inspect_${System.currentTimeMillis()}.apk")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tempApk.outputStream().use { output -> input.copyTo(output) }
                } ?: return@withContext Result.failure(IllegalStateException("Không thể đọc tệp APK đã chọn."))

                val sizeBytes = tempApk.length()
                if (sizeBytes <= 0L) {
                    return@withContext Result.failure(IllegalStateException("Tệp APK rỗng."))
                }

                val pm = context.packageManager
                val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageArchiveInfo(tempApk.absolutePath, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(tempApk.absolutePath, 0)
                } ?: return@withContext Result.failure(IllegalStateException("Tệp không phải APK Android hợp lệ."))

                val appInfo = pkgInfo.applicationInfo
                appInfo?.sourceDir = tempApk.absolutePath
                appInfo?.publicSourceDir = tempApk.absolutePath

                val label = appInfo?.let {
                    runCatching { pm.getApplicationLabel(it).toString() }.getOrNull()
                }.orEmpty().ifBlank { pkgInfo.packageName }

                val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    appInfo?.minSdkVersion
                } else {
                    null
                }

                val abis = readAbisFromApkZip(tempApk)
                val sha256 = SecurityUtils.computeFileSha256Streaming(tempApk)

                Result.success(
                    InspectedApkResult(
                        packageName = pkgInfo.packageName,
                        appLabel = label,
                        versionName = pkgInfo.versionName ?: "1.0.0",
                        versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo),
                        minSdk = minSdk,
                        supportedAbis = abis,
                        sizeBytes = sizeBytes,
                        sha256 = sha256
                    )
                )
            } catch (e: Exception) {
                Result.failure(IllegalStateException("Lỗi phân tích APK: ${e.localizedMessage ?: "không xác định"}"))
            } finally {
                runCatching { tempApk.delete() }
            }
        }

    fun readAbisFromApkZip(apkFile: File): List<String> {
        return try {
            val found = linkedSetOf<String>()
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name
                    if (name.startsWith("lib/") && name.count { it == '/' } >= 2) {
                        val abi = name.substringAfter("lib/").substringBefore("/")
                        if (abi.isNotBlank()) found.add(abi)
                    }
                }
            }
            found.toList().sorted()
        } catch (_: Exception) {
            emptyList()
        }
    }
}
