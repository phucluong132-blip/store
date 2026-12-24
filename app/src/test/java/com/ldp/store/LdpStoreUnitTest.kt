package com.ldp.store

import com.ldp.store.data.AppActionState
import com.ldp.store.data.AppType
import com.ldp.store.data.CatalogParser
import com.ldp.store.data.CompatibilityResolver
import com.ldp.store.data.InstalledAppInfo
import com.ldp.store.data.RangeDownloadHelper
import com.ldp.store.data.ReleaseChannel
import com.ldp.store.data.ReleaseInfo
import com.ldp.store.data.SecurityUtils
import com.ldp.store.data.StoreApp
import com.ldp.store.data.StoreCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LdpStoreUnitTest {

    // 1. Parse apps.json v2 (full fields, missing optional fields, multi-channel, web/windows, broken entry)
    @Test
    fun parseCatalog_handlesFullMinimalMultiChannelAndBrokenEntries() {
        val json = """
            {
              "schemaVersion": 2,
              "storeName": "LDP Store",
              "updatedAt": "2026-12-24T00:00:00Z",
              "apps": [
                {
                  "id": "ldp-vpn",
                  "name": "LDP VPN",
                  "developer": "LDP Studio",
                  "packageName": "com.aistudio.aegisguard.vxkptm",
                  "type": "android_apk",
                  "category": "Công cụ",
                  "featured": true,
                  "bannerUrl": "https://example.com/banner.png",
                  "iconUrl": "http://insecure.example.com/icon.png",
                  "screenshotUrls": ["https://example.com/s1.png", "javascript:alert(1)"],
                  "channels": {
                    "stable": {
                      "versionName": "1.2.0",
                      "versionCode": 120,
                      "minSdk": 24,
                      "supportedAbis": ["arm64-v8a", "armeabi-v7a"],
                      "sizeBytes": 123456,
                      "sha256": "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
                      "downloadUrl": "https://example.com/vpn-1.2.apk"
                    },
                    "beta": {
                      "versionName": "1.3.0-beta1",
                      "versionCode": 130,
                      "downloadUrl": "https://example.com/vpn-1.3-beta.apk"
                    }
                  },
                  "releases": [
                    {
                      "versionName": "1.1.0",
                      "versionCode": 110,
                      "downloadUrl": "https://example.com/vpn-1.1.apk"
                    }
                  ]
                },
                {
                  "id": "minimal-web",
                  "name": "Web Tool",
                  "type": "web_app",
                  "channels": {
                    "stable": {
                      "versionName": "1.0",
                      "versionCode": 1,
                      "downloadUrl": "https://example.com/web"
                    }
                  }
                },
                {
                  "id": "win-exe",
                  "name": "PC Tool",
                  "type": "windows_exe",
                  "channels": {
                    "stable": {
                      "versionName": "0.9",
                      "versionCode": 9,
                      "downloadUrl": "https://example.com/tool.exe"
                    }
                  }
                },
                "not-an-object",
                {
                  "id": "",
                  "name": "Missing ID"
                }
              ]
            }
        """.trimIndent()

        val result = CatalogParser.parseCatalog(json)
        assertTrue(result.isSuccess)
        val catalog = result.getOrThrow()
        assertEquals(3, catalog.apps.size)
        assertEquals(2, catalog.skippedInvalidCount)

        val vpn = catalog.apps[0]
        assertEquals(AppType.ANDROID_APK, vpn.type)
        assertEquals("https://example.com/banner.png", vpn.bannerUrl)
        assertEquals("", vpn.iconUrl) // insecure http stripped
        assertEquals(listOf("https://example.com/s1.png"), vpn.screenshotUrls) // javascript stripped
        assertNotNull(vpn.stable)
        assertNotNull(vpn.beta)
        assertEquals(130L, vpn.releaseFor(ReleaseChannel.BETA)?.versionCode)
        assertEquals(1, vpn.releases.size)
        assertEquals("a".repeat(64), vpn.stable?.sha256)

        assertEquals(AppType.WEB_APP, catalog.apps[1].type)
        assertEquals(AppType.WINDOWS_EXE, catalog.apps[2].type)
    }

    // 2. Compatibility & action state resolution
    @Test
    fun compatibilityResolver_returnsExpectedStates() {
        val baseRelease = ReleaseInfo(
            versionName = "2.0.0",
            versionCode = 20,
            minSdk = 24,
            supportedAbis = listOf("arm64-v8a"),
            downloadUrl = "https://example.com/app.apk"
        )
        val apkApp = StoreApp(id = "app", name = "App", packageName = "com.test.app", stable = baseRelease)

        // Not installed -> INSTALL
        assertEquals(
            AppActionState.INSTALL,
            CompatibilityResolver.resolve(apkApp, baseRelease, null, deviceSdk = 30, deviceAbis = arrayOf("arm64-v8a")).actionState
        )
        // Older installed -> UPDATE
        assertEquals(
            AppActionState.UPDATE,
            CompatibilityResolver.resolve(
                apkApp,
                baseRelease,
                InstalledAppInfo("com.test.app", "1.0.0", 10, true),
                deviceSdk = 30,
                deviceAbis = arrayOf("arm64-v8a")
            ).actionState
        )
        // Same installed -> OPEN
        assertEquals(
            AppActionState.OPEN,
            CompatibilityResolver.resolve(
                apkApp,
                baseRelease,
                InstalledAppInfo("com.test.app", "2.0.0", 20, true),
                deviceSdk = 30,
                deviceAbis = arrayOf("arm64-v8a")
            ).actionState
        )
        // Newer installed -> ROLLBACK_REQUIRED
        assertEquals(
            AppActionState.ROLLBACK_REQUIRED,
            CompatibilityResolver.resolve(
                apkApp,
                baseRelease,
                InstalledAppInfo("com.test.app", "3.0.0", 30, true),
                deviceSdk = 30,
                deviceAbis = arrayOf("arm64-v8a")
            ).actionState
        )
        // SDK too old -> INCOMPATIBLE_SDK
        val sdkCheck = CompatibilityResolver.resolve(apkApp, baseRelease, null, deviceSdk = 21, deviceAbis = arrayOf("arm64-v8a"))
        assertEquals(AppActionState.INCOMPATIBLE_SDK, sdkCheck.actionState)
        assertFalse(sdkCheck.isCompatible)
        // ABI mismatch -> INCOMPATIBLE_ABI
        val abiCheck = CompatibilityResolver.resolve(apkApp, baseRelease, null, deviceSdk = 30, deviceAbis = arrayOf("x86"))
        assertEquals(AppActionState.INCOMPATIBLE_ABI, abiCheck.actionState)
        assertFalse(abiCheck.isCompatible)

        // Web & Windows
        assertEquals(
            AppActionState.LAUNCH_WEB,
            CompatibilityResolver.resolve(StoreApp(id = "w", name = "W", type = AppType.WEB_APP), null, null).actionState
        )
        assertEquals(
            AppActionState.DOWNLOAD_WINDOWS,
            CompatibilityResolver.resolve(StoreApp(id = "p", name = "P", type = AppType.WINDOWS_EXE), null, null).actionState
        )
    }

    // 3. HTTPS URL validation & path traversal sanitization
    @Test
    fun securityUtils_validatesHttpsAndSanitizesIds() {
        assertTrue(SecurityUtils.isValidHttpsUrl("https://raw.githubusercontent.com/user/repo/main/apps.json"))
        assertFalse(SecurityUtils.isValidHttpsUrl("http://example.com/app.apk"))
        assertFalse(SecurityUtils.isValidHttpsUrl("file:///etc/passwd"))
        assertFalse(SecurityUtils.isValidHttpsUrl("javascript:alert(1)"))
        assertFalse(SecurityUtils.isValidHttpsUrl("data:text/html,hi"))
        assertFalse(SecurityUtils.isValidHttpsUrl(""))

        val sanitized = SecurityUtils.sanitizeId("../../evil/path?name=a b")
        assertFalse(sanitized.contains(".."))
        assertFalse(sanitized.contains("/"))
        assertTrue(sanitized.matches(Regex("^[a-zA-Z0-9_-]+$")))

        val baseDir = File.createTempFile("ldp_base", "").apply { delete(); mkdirs() }
        val safe = SecurityUtils.safeChildFile(baseDir, "../escape.apk")
        assertTrue(safe.canonicalPath.startsWith(baseDir.canonicalPath + File.separator))
        baseDir.deleteRecursively()
    }

    // 4. SHA-256 verification & HTTP Range 206 vs 200 handling
    @Test
    fun sha256AndRangeHelpers_workCorrectly() {
        val sampleHash = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824" // sha256("hello")
        assertTrue(SecurityUtils.matchesExpectedSha256(sampleHash, sampleHash))
        assertTrue(SecurityUtils.matchesExpectedSha256(sampleHash.uppercase(), sampleHash))
        assertTrue(SecurityUtils.matchesExpectedSha256("", sampleHash))
        assertFalse(SecurityUtils.matchesExpectedSha256("0".repeat(64), sampleHash))
        assertFalse(SecurityUtils.matchesExpectedSha256("not-a-hash", sampleHash))

        val tmpFile = File.createTempFile("ldp_sha", ".bin")
        tmpFile.writeText("hello", Charsets.UTF_8)
        assertEquals(sampleHash, SecurityUtils.computeFileSha256Streaming(tmpFile))
        assertTrue(SecurityUtils.verifyFileSha256(tmpFile, sampleHash.uppercase()).valid)
        assertFalse(SecurityUtils.verifyFileSha256(tmpFile, "1".repeat(64)).valid)
        tmpFile.delete()

        // Range 206 appends, 200 resets
        assertTrue(RangeDownloadHelper.shouldAppend(206, 1024L))
        assertFalse(RangeDownloadHelper.shouldAppend(206, 0L))
        assertFalse(RangeDownloadHelper.shouldAppend(200, 1024L))
        assertEquals(
            5000L,
            RangeDownloadHelper.resolveTotalBytes(206, 1000L, "bytes 4000-4999/5000", 4000L)
        )
        assertEquals(
            8192L,
            RangeDownloadHelper.resolveTotalBytes(200, 8192L, null, 0L)
        )
    }

    // 5. Admin Studio validation/export & Update discovery (including self-update)
    @Test
    fun adminExportAndFindUpdates_workCorrectly() {
        val badApp = StoreApp(
            id = "bad",
            name = "",
            type = AppType.ANDROID_APK,
            packageName = "",
            stable = ReleaseInfo("1.0", 0L, sha256 = "xyz", downloadUrl = "http://bad.example.com/a.apk")
        )
        val issues = CatalogParser.validateAppEntry(badApp)
        assertTrue(issues.any { it.field == "name" && it.isError })
        assertTrue(issues.any { it.field == "packageName" && it.isError })
        assertTrue(issues.any { it.field == "stable.downloadUrl" && it.isError })
        assertTrue(issues.any { it.field == "stable.sha256" && it.isError })

        val selfUpdateApp = StoreApp(
            id = "ldp-store",
            name = "LDP Store",
            packageName = "com.ldp.store",
            stable = ReleaseInfo("1.1.0", 2L, minSdk = 21, downloadUrl = "https://example.com/ldp-store-1.1.apk")
        )
        val otherApp = StoreApp(
            id = "vpn",
            name = "LDP VPN",
            packageName = "com.aistudio.aegisguard.vxkptm",
            stable = ReleaseInfo("1.0.0", 10L, minSdk = 21, downloadUrl = "https://example.com/vpn-1.0.apk"),
            beta = ReleaseInfo("1.1.0-b1", 11L, minSdk = 21, downloadUrl = "https://example.com/vpn-1.1-b1.apk")
        )

        val serialized = CatalogParser.serializeCatalog(StoreCatalog(apps = listOf(selfUpdateApp, otherApp)))
        val reparsed = CatalogParser.parseCatalog(serialized).getOrThrow()
        assertEquals(2, reparsed.apps.size)

        val updates = CompatibilityResolver.findUpdates(
            catalogApps = reparsed.apps,
            installedMap = mapOf(
                "com.aistudio.aegisguard.vxkptm" to InstalledAppInfo("com.aistudio.aegisguard.vxkptm", "1.0.0", 10L, true)
            ),
            defaultAllowBeta = false,
            betaEnabledAppIds = setOf("vpn"),
            selfPackageName = "com.ldp.store",
            selfVersionCode = 1L,
            selfVersionName = "1.0.0",
            deviceSdk = 34,
            deviceAbis = arrayOf("arm64-v8a")
        )
        assertEquals(2, updates.size)
        assertTrue(updates[0].isSelfUpdate) // self-update sorted first
        assertEquals(11L, updates[1].targetRelease.versionCode) // beta opt-in picked up
    }

    // 6. Verify REQUEST_INSTALL_PACKAGES & QUERY_ALL_PACKAGES are declared in merged manifest
    @Test
    fun manifestPermissions_includeDirectInstallAndQueryAllPackages() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS
        )
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue("Missing REQUEST_INSTALL_PACKAGES", "android.permission.REQUEST_INSTALL_PACKAGES" in perms)
        assertTrue("Missing QUERY_ALL_PACKAGES", "android.permission.QUERY_ALL_PACKAGES" in perms)
    }

    // 7. Verify no sample catalog fallback: returns 0 apps & EMPTY source when no URL and no cache
    @Test
    fun staticJsonBackend_withoutUrlOrCache_returnsZeroApps() = kotlinx.coroutines.test.runTest {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val cacheFile = java.io.File(context.filesDir, "catalog_cache_v2.json")
        cacheFile.delete()
        val prefs = com.ldp.store.data.StorePrefs(context).apply { catalogUrl = "" }
        val backend = com.ldp.store.data.StaticJsonBackend(
            prefs = prefs,
            cache = com.ldp.store.data.LocalCatalogCache(context)
        )
        val loaded = backend.loadCatalog(forceRefresh = false)
        assertEquals(com.ldp.store.data.CatalogSource.EMPTY, loaded.source)
        assertTrue("Expected 0 apps when no URL and no cache exist", loaded.catalog.apps.isEmpty())

        // Also confirm test fixture lives under src/test/resources
        val fixtureJson = javaClass.classLoader!!.getResourceAsStream("test_catalog_v2.json")!!
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        val parsedFixture = CatalogParser.parseCatalog(fixtureJson).getOrThrow()
        assertEquals(1, parsedFixture.apps.size)
        assertEquals("fixture-apk", parsedFixture.apps[0].id)
    }
}
