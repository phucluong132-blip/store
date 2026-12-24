package com.ldp.store.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class StorePrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var catalogUrl: String
        get() = prefs.getString(KEY_CATALOG_URL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CATALOG_URL, value.trim()).apply()

    var themeMode: ThemeMode
        get() = ThemeMode.fromWire(prefs.getString(KEY_THEME_MODE, ThemeMode.AMOLED.wireValue))
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value.wireValue).apply()

    var defaultAllowBeta: Boolean
        get() = prefs.getBoolean(KEY_ALLOW_BETA, false)
        set(value) = prefs.edit().putBoolean(KEY_ALLOW_BETA, value).apply()

    var betaEnabledAppIds: Set<String>
        get() = prefs.getStringSet(KEY_BETA_APPS, emptySet())?.toSet().orEmpty()
        set(value) = prefs.edit().putStringSet(KEY_BETA_APPS, value).apply()

    var autoDeleteApk: Boolean
        get() = prefs.getBoolean(KEY_AUTO_DELETE_APK, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_DELETE_APK, value).apply()

    var updateInterval: UpdateCheckInterval
        get() = UpdateCheckInterval.fromHours(prefs.getLong(KEY_UPDATE_INTERVAL_HOURS, 0L))
        set(value) = prefs.edit().putLong(KEY_UPDATE_INTERVAL_HOURS, value.hours).apply()

    var supabaseUrl: String
        get() = prefs.getString(KEY_SUPABASE_URL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SUPABASE_URL, value.trim().trimEnd('/')).apply()

    var supabaseAnonKey: String
        get() = prefs.getString(KEY_SUPABASE_ANON_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SUPABASE_ANON_KEY, value.trim()).apply()

    var adminEmail: String
        get() = prefs.getString(KEY_ADMIN_EMAIL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_ADMIN_EMAIL, value.trim()).apply()

    var adminAccessToken: String
        get() = decryptSecret(prefs.getString(KEY_ADMIN_TOKEN_ENC, "").orEmpty())
        set(value) {
            if (value.isBlank()) {
                prefs.edit().remove(KEY_ADMIN_TOKEN_ENC).apply()
            } else {
                prefs.edit().putString(KEY_ADMIN_TOKEN_ENC, encryptSecret(value)).apply()
            }
        }

    var lastCatalogUpdatedAt: Long
        get() = prefs.getLong(KEY_LAST_CATALOG_SYNC, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_CATALOG_SYNC, value).apply()

    val isSupabaseConfigured: Boolean
        get() = SecurityUtils.isValidHttpsUrl(supabaseUrl) && supabaseAnonKey.isNotBlank()

    val isAdminSignedIn: Boolean
        get() = isSupabaseConfigured && adminAccessToken.isNotBlank()

    fun getLastNotifiedVersion(appId: String): Long =
        prefs.getLong(KEY_NOTIFIED_PREFIX + SecurityUtils.sanitizeId(appId), 0L)

    fun setLastNotifiedVersion(appId: String, versionCode: Long) {
        prefs.edit().putLong(KEY_NOTIFIED_PREFIX + SecurityUtils.sanitizeId(appId), versionCode).apply()
    }

    fun clearAdminSession() {
        prefs.edit().remove(KEY_ADMIN_TOKEN_ENC).remove(KEY_ADMIN_EMAIL).apply()
    }

    fun toggleBetaForApp(appId: String, enabled: Boolean) {
        val next = betaEnabledAppIds.toMutableSet()
        if (enabled) next.add(appId) else next.remove(appId)
        betaEnabledAppIds = next
    }

    private fun encryptSecret(plain: String): String {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
                val iv = cipher.iv
                val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
                val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
                val dataB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
                "gcm:$ivB64:$dataB64"
            } else {
                // Keep private-only session token on API 21-22 devices without Keystore AES-GCM
                "raw:" + Base64.encodeToString(plain.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun decryptSecret(stored: String): String {
        if (stored.isBlank()) return ""
        return try {
            when {
                stored.startsWith("gcm:") && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M -> {
                    val parts = stored.split(":")
                    if (parts.size != 3) return ""
                    val iv = Base64.decode(parts[1], Base64.NO_WRAP)
                    val data = Base64.decode(parts[2], Base64.NO_WRAP)
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
                    String(cipher.doFinal(data), Charsets.UTF_8)
                }
                stored.startsWith("raw:") -> {
                    String(Base64.decode(stored.removePrefix("raw:"), Base64.NO_WRAP), Charsets.UTF_8)
                }
                else -> ""
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val PREFS_NAME = "ldp_store_prefs"
        private const val KEYSTORE_ALIAS = "ldp_store_admin_token_key"
        private const val KEY_CATALOG_URL = "catalog_url"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_ALLOW_BETA = "allow_beta"
        private const val KEY_BETA_APPS = "beta_apps"
        private const val KEY_AUTO_DELETE_APK = "auto_delete_apk"
        private const val KEY_UPDATE_INTERVAL_HOURS = "update_interval_hours"
        private const val KEY_SUPABASE_URL = "supabase_url"
        private const val KEY_SUPABASE_ANON_KEY = "supabase_anon_key"
        private const val KEY_ADMIN_EMAIL = "admin_email"
        private const val KEY_ADMIN_TOKEN_ENC = "admin_token_enc"
        private const val KEY_LAST_CATALOG_SYNC = "last_catalog_sync"
        private const val KEY_NOTIFIED_PREFIX = "notified_ver_"
    }
}
