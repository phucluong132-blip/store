package com.ldp.store.data

import android.os.Build

object CompatibilityResolver {

    fun resolve(
        app: StoreApp,
        targetRelease: ReleaseInfo?,
        installed: InstalledAppInfo?,
        deviceSdk: Int = Build.VERSION.SDK_INT,
        deviceAbis: Array<String> = Build.SUPPORTED_ABIS
    ): AppCompatibilityResult {
        when (app.type) {
            AppType.WEB_APP -> {
                return AppCompatibilityResult(AppActionState.LAUNCH_WEB, isCompatible = true)
            }
            AppType.WINDOWS_EXE -> {
                return AppCompatibilityResult(AppActionState.DOWNLOAD_WINDOWS, isCompatible = true)
            }
            AppType.ANDROID_APK -> {
                if (targetRelease == null) {
                    return AppCompatibilityResult(
                        AppActionState.INSTALL,
                        isCompatible = false,
                        reason = "Chưa có bản phát hành hợp lệ."
                    )
                }

                // Check minSdk compatibility
                if (deviceSdk < targetRelease.minSdk) {
                    return AppCompatibilityResult(
                        actionState = AppActionState.INCOMPATIBLE_SDK,
                        isCompatible = false,
                        reason = "Yêu cầu Android API ${targetRelease.minSdk}+ (thiết bị hiện tại API $deviceSdk)."
                    )
                }

                // Check CPU ABI compatibility
                val requiredAbis = targetRelease.supportedAbis.filter { it.isNotBlank() }
                if (requiredAbis.isNotEmpty()) {
                    val hasMatch = requiredAbis.any { req ->
                        deviceAbis.any { dev -> dev.equals(req, ignoreCase = true) }
                    }
                    if (!hasMatch) {
                        return AppCompatibilityResult(
                            actionState = AppActionState.INCOMPATIBLE_ABI,
                            isCompatible = false,
                            reason = "CPU máy (${deviceAbis.joinToString()}) không tương thích với ${requiredAbis.joinToString()}."
                        )
                    }
                }

                if (installed != null) {
                    return when {
                        targetRelease.versionCode > installed.versionCode ->
                            AppCompatibilityResult(AppActionState.UPDATE, isCompatible = true)
                        targetRelease.versionCode < installed.versionCode ->
                            AppCompatibilityResult(
                                actionState = AppActionState.ROLLBACK_REQUIRED,
                                isCompatible = true,
                                reason = "Android không cho cài đè phiên bản cũ hơn — cần gỡ bản hiện tại trước."
                            )
                        else ->
                            AppCompatibilityResult(AppActionState.OPEN, isCompatible = true)
                    }
                }

                return AppCompatibilityResult(AppActionState.INSTALL, isCompatible = true)
            }
        }
    }

    data class UpdateCandidate(
        val app: StoreApp,
        val channel: ReleaseChannel,
        val targetRelease: ReleaseInfo,
        val installed: InstalledAppInfo,
        val isSelfUpdate: Boolean
    )

    fun findUpdates(
        catalogApps: List<StoreApp>,
        installedMap: Map<String, InstalledAppInfo>,
        defaultAllowBeta: Boolean,
        betaEnabledAppIds: Set<String>,
        selfPackageName: String,
        selfVersionCode: Long,
        selfVersionName: String,
        deviceSdk: Int = Build.VERSION.SDK_INT,
        deviceAbis: Array<String> = Build.SUPPORTED_ABIS
    ): List<UpdateCandidate> {
        val candidates = mutableListOf<UpdateCandidate>()
        for (app in catalogApps) {
            if (app.type != AppType.ANDROID_APK || app.packageName.isBlank()) continue
            val isSelf = app.packageName == selfPackageName
            val installed = if (isSelf) {
                InstalledAppInfo(
                    packageName = selfPackageName,
                    versionName = selfVersionName,
                    versionCode = selfVersionCode,
                    canLaunch = true
                )
            } else {
                installedMap[app.packageName]
            } ?: continue

            val useBeta = (defaultAllowBeta || app.id in betaEnabledAppIds) && app.beta != null
            val channel = if (useBeta) ReleaseChannel.BETA else ReleaseChannel.STABLE
            val target = app.releaseFor(channel) ?: continue
            val compat = resolve(app, target, installed, deviceSdk, deviceAbis)
            if (compat.actionState == AppActionState.UPDATE) {
                candidates.add(
                    UpdateCandidate(
                        app = app,
                        channel = channel,
                        targetRelease = target,
                        installed = installed,
                        isSelfUpdate = isSelf
                    )
                )
            }
        }
        return candidates.sortedByDescending { it.isSelfUpdate }
    }
}
