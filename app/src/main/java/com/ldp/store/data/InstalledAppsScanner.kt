package com.ldp.store.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat

class InstalledAppsScanner(private val context: Context) {

    /**
     * Only inspects packages listed in the catalog (lightweight and compliant with <queries>).
     * Uses PackageInfoCompat.getLongVersionCode() across Android 5.0–16.
     */
    fun scanCatalogPackages(catalogApps: List<StoreApp>): Map<String, InstalledAppInfo> {
        val pm = context.packageManager
        val result = mutableMapOf<String, InstalledAppInfo>()
        val targetPackages = catalogApps
            .asSequence()
            .filter { it.type == AppType.ANDROID_APK && it.packageName.isNotBlank() }
            .map { it.packageName.trim() }
            .toSet()

        for (pkg in targetPackages) {
            try {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                val canLaunch = pm.getLaunchIntentForPackage(pkg) != null
                result[pkg] = InstalledAppInfo(
                    packageName = pkg,
                    versionName = info.versionName ?: "?",
                    versionCode = PackageInfoCompat.getLongVersionCode(info),
                    canLaunch = canLaunch
                )
            } catch (_: PackageManager.NameNotFoundException) {
                // Not installed or not visible via <queries>
            } catch (_: Exception) {
                // Ignore safely
            }
        }
        return result
    }
}
