package com.ldp.store.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ldp.store.BuildConfig
import com.ldp.store.MainActivity
import com.ldp.store.R
import com.ldp.store.data.CompatibilityResolver
import com.ldp.store.data.InstalledAppsScanner
import com.ldp.store.data.LocalCatalogCache
import com.ldp.store.data.StaticJsonBackend
import com.ldp.store.data.StorePrefs
import com.ldp.store.data.SupabaseRestBackend
import com.ldp.store.data.UpdateCheckInterval
import java.util.concurrent.TimeUnit

class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = StorePrefs(applicationContext)
        if (prefs.updateInterval == UpdateCheckInterval.OFF) return Result.success()

        val cache = LocalCatalogCache(applicationContext)
        val staticBackend = StaticJsonBackend(prefs, cache)
        val backend = if (prefs.isSupabaseConfigured) {
            SupabaseRestBackend(prefs, cache, staticBackend)
        } else {
            staticBackend
        }

        val loaded = backend.loadCatalog(forceRefresh = true)
        val apps = loaded.catalog.apps
        if (apps.isEmpty()) return Result.success()

        val installed = InstalledAppsScanner(applicationContext).scanCatalogPackages(apps)
        val updates = CompatibilityResolver.findUpdates(
            catalogApps = apps,
            installedMap = installed,
            defaultAllowBeta = prefs.defaultAllowBeta,
            betaEnabledAppIds = prefs.betaEnabledAppIds,
            selfPackageName = applicationContext.packageName,
            selfVersionCode = BuildConfig.VERSION_CODE.toLong(),
            selfVersionName = BuildConfig.VERSION_NAME
        )

        val newUpdates = updates.filter { candidate ->
            candidate.targetRelease.versionCode > prefs.getLastNotifiedVersion(candidate.app.id)
        }

        if (newUpdates.isNotEmpty()) {
            val posted = postGroupedNotification(applicationContext, newUpdates.map { it.app.name })
            if (posted) {
                newUpdates.forEach { candidate ->
                    prefs.setLastNotifiedVersion(candidate.app.id, candidate.targetRelease.versionCode)
                }
            }
        }
        return Result.success()
    }

    private fun postGroupedNotification(context: Context, appNames: List<String>): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

        ensureNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, 1) // Updates tab
        }
        val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(context, 1001, intent, piFlags)

        val previewNames = appNames.take(3).joinToString(", ")
        val suffix = if (appNames.size > 3) " +${appNames.size - 3}" else ""

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(context.getString(R.string.notif_updates_title, appNames.size))
            .setContentText(context.getString(R.string.notif_updates_body, previewNames + suffix))
            .setStyle(NotificationCompat.BigTextStyle().bigText(appNames.joinToString(", ")))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    companion object {
        const val WORK_NAME = "ldp_store_update_check"
        const val CHANNEL_ID = "ldp_store_updates"
        const val NOTIFICATION_ID = 4201
        const val EXTRA_OPEN_TAB = "open_tab"

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notif_channel_updates),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.notif_channel_updates_desc)
                }
                manager.createNotificationChannel(channel)
            }
        }

        fun schedule(context: Context, interval: UpdateCheckInterval) {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (interval == UpdateCheckInterval.OFF) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(
                interval.hours,
                TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
