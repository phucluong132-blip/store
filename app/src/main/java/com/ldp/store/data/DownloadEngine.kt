package com.ldp.store.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    COMPLETED,
    FAILED
}

data class DownloadTaskState(
    val taskId: String,
    val appId: String,
    val appName: String,
    val appType: AppType,
    val versionName: String,
    val versionCode: Long,
    val downloadUrl: String,
    val expectedSha256: String,
    val totalBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val localFilePath: String? = null,
    val contentUriString: String? = null,
    val verifiedSha256: String? = null,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val progressPercent: Int
        get() = (progressFraction * 100f).toInt().coerceIn(0, 100)
}

object RangeDownloadHelper {
    /**
     * Decides whether to append to existing partial file or reset to byte 0.
     * - HTTP 206 Partial Content with existing offset > 0 -> append
     * - HTTP 200 OK -> server ignored Range, must truncate/reset from 0
     */
    fun shouldAppend(httpCode: Int, existingOffsetBytes: Long): Boolean {
        return httpCode == 206 && existingOffsetBytes > 0L
    }

    fun resolveTotalBytes(httpCode: Int, contentLength: Long, contentRangeHeader: String?, existingOffset: Long): Long {
        if (httpCode == 206 && !contentRangeHeader.isNullOrBlank()) {
            // Format: "bytes 100-199/500"
            val slashIdx = contentRangeHeader.lastIndexOf('/')
            if (slashIdx >= 0 && slashIdx + 1 < contentRangeHeader.length) {
                val totalStr = contentRangeHeader.substring(slashIdx + 1).trim()
                totalStr.toLongOrNull()?.let { if (it > 0L) return it }
            }
        }
        return if (contentLength > 0L) {
            if (httpCode == 206) existingOffset + contentLength else contentLength
        } else {
            0L
        }
    }
}

class DownloadEngine(
    private val context: Context,
    private val client: OkHttpClient = StoreHttpClient.shared,
    private val onDownloadVerified: (suspend (DownloadTaskState) -> Unit)? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Max 2 concurrent downloads for 4G stability & low-RAM phones
    private val queueSemaphore = Semaphore(2)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _tasks = MutableStateFlow<List<DownloadTaskState>>(emptyList())
    val tasks: StateFlow<List<DownloadTaskState>> = _tasks.asStateFlow()

    val downloadsDir: File
        get() = File(context.cacheDir, "downloads").apply { if (!exists()) mkdirs() }

    fun taskKey(appId: String, versionCode: Long): String =
        "${SecurityUtils.sanitizeId(appId)}-$versionCode"

    fun enqueue(app: StoreApp, release: ReleaseInfo): String? {
        val url = release.downloadUrl.trim()
        if (!SecurityUtils.isValidHttpsUrl(url)) {
            val badId = taskKey(app.id, release.versionCode)
            upsertTask(
                DownloadTaskState(
                    taskId = badId,
                    appId = app.id,
                    appName = app.name,
                    appType = app.type,
                    versionName = release.versionName,
                    versionCode = release.versionCode,
                    downloadUrl = url,
                    expectedSha256 = release.sha256,
                    totalBytes = release.sizeBytes,
                    status = DownloadStatus.FAILED,
                    errorMessage = "Chỉ chấp nhận đường dẫn tải HTTPS an toàn."
                )
            )
            return badId
        }

        val id = taskKey(app.id, release.versionCode)
        val existing = _tasks.value.firstOrNull { it.taskId == id }
        if (existing?.status == DownloadStatus.DOWNLOADING || existing?.status == DownloadStatus.QUEUED) {
            return id
        }

        if (!SecurityUtils.hasEnoughDiskSpace(downloadsDir, release.sizeBytes)) {
            val required = SecurityUtils.formatBytes(SecurityUtils.requiredBytesForInstall(release.sizeBytes))
            upsertTask(
                DownloadTaskState(
                    taskId = id,
                    appId = app.id,
                    appName = app.name,
                    appType = app.type,
                    versionName = release.versionName,
                    versionCode = release.versionCode,
                    downloadUrl = url,
                    expectedSha256 = release.sha256,
                    totalBytes = release.sizeBytes,
                    status = DownloadStatus.FAILED,
                    errorMessage = "Không đủ dung lượng trống (cần ít nhất $required)."
                )
            )
            return id
        }

        val partFile = partFileFor(id, app.type)
        val initialOffset = if (partFile.exists()) partFile.length() else 0L

        val task = DownloadTaskState(
            taskId = id,
            appId = app.id,
            appName = app.name,
            appType = app.type,
            versionName = release.versionName,
            versionCode = release.versionCode,
            downloadUrl = url,
            expectedSha256 = release.sha256,
            totalBytes = release.sizeBytes,
            downloadedBytes = initialOffset,
            status = DownloadStatus.QUEUED
        )
        upsertTask(task)
        startJob(task)
        return id
    }

    fun pause(taskId: String) {
        activeJobs.remove(taskId)?.cancel()
        updateTask(taskId) {
            it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L)
        }
    }

    fun resume(taskId: String) {
        val current = _tasks.value.firstOrNull { it.taskId == taskId } ?: return
        if (current.status == DownloadStatus.DOWNLOADING || current.status == DownloadStatus.QUEUED) return
        val resumed = current.copy(status = DownloadStatus.QUEUED, errorMessage = null, speedBytesPerSec = 0L)
        upsertTask(resumed)
        startJob(resumed)
    }

    fun cancel(taskId: String) {
        activeJobs.remove(taskId)?.cancel()
        val task = _tasks.value.firstOrNull { it.taskId == taskId }
        if (task != null) {
            runCatching { partFileFor(task.taskId, task.appType).delete() }
            runCatching { finalFileFor(task.taskId, task.appType).delete() }
        }
        _tasks.update { list -> list.filterNot { it.taskId == taskId } }
    }

    fun deleteCompletedFile(taskId: String) {
        val task = _tasks.value.firstOrNull { it.taskId == taskId } ?: return
        task.localFilePath?.let { path -> runCatching { File(path).delete() } }
        runCatching { partFileFor(task.taskId, task.appType).delete() }
        _tasks.update { list -> list.filterNot { it.taskId == taskId } }
    }

    fun clearAllCachedApks() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        downloadsDir.listFiles()?.forEach { file ->
            if (file.isFile) runCatching { file.delete() }
        }
        _tasks.update { list -> list.filterNot { it.localFilePath?.startsWith(downloadsDir.path) == true || it.status == DownloadStatus.FAILED } }
    }

    fun cleanupInstalledApkIfMatches(appId: String, installedVersionCode: Long) {
        val matching = _tasks.value.filter {
            it.appId == appId &&
                it.appType == AppType.ANDROID_APK &&
                it.status == DownloadStatus.COMPLETED &&
                it.versionCode <= installedVersionCode
        }
        matching.forEach { task ->
            task.localFilePath?.let { runCatching { File(it).delete() } }
        }
    }

    private fun startJob(task: DownloadTaskState) {
        activeJobs[task.taskId]?.cancel()
        val job = scope.launch {
            queueSemaphore.withPermit {
                executeDownload(task)
            }
        }
        activeJobs[task.taskId] = job
    }

    private suspend fun executeDownload(initialTask: DownloadTaskState) {
        val partFile = partFileFor(initialTask.taskId, initialTask.appType)
        val finalFile = finalFileFor(initialTask.taskId, initialTask.appType)
        var existingBytes = if (partFile.exists()) partFile.length() else 0L

        updateTask(initialTask.taskId) {
            it.copy(status = DownloadStatus.DOWNLOADING, downloadedBytes = existingBytes, errorMessage = null)
        }

        try {
            val reqBuilder = Request.Builder().url(initialTask.downloadUrl)
            if (existingBytes > 0L) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!SecurityUtils.isValidHttpsUrl(resp.request.url.toString())) {
                    updateTask(initialTask.taskId) {
                        it.copy(
                            status = DownloadStatus.FAILED,
                            speedBytesPerSec = 0L,
                            errorMessage = "Máy chủ chuyển hướng sang URL không an toàn (không phải HTTPS)."
                        )
                    }
                    return
                }

                if (resp.code == 416) {
                    // Range not satisfiable -> restart cleanly
                    partFile.delete()
                    existingBytes = 0L
                    updateTask(initialTask.taskId) {
                        it.copy(status = DownloadStatus.FAILED, downloadedBytes = 0L, errorMessage = "Cần tải lại từ đầu (HTTP 416).")
                    }
                    return
                }

                if (!resp.isSuccessful) {
                    updateTask(initialTask.taskId) {
                        it.copy(
                            status = DownloadStatus.FAILED,
                            speedBytesPerSec = 0L,
                            errorMessage = "Lỗi tải từ máy chủ (HTTP ${resp.code})."
                        )
                    }
                    return
                }

                val append = RangeDownloadHelper.shouldAppend(resp.code, existingBytes)
                if (!append && existingBytes > 0L) {
                    // Server returned 200 OK instead of 206 -> reset file cleanly
                    existingBytes = 0L
                }
                val contentLength = resp.body?.contentLength() ?: -1L
                val total = RangeDownloadHelper.resolveTotalBytes(
                    httpCode = resp.code,
                    contentLength = contentLength,
                    contentRangeHeader = resp.header("Content-Range"),
                    existingOffset = existingBytes
                ).takeIf { it > 0L } ?: initialTask.totalBytes

                val input: InputStream = resp.body?.byteStream()
                    ?: throw IllegalStateException("Phản hồi máy chủ rỗng.")

                var downloaded = existingBytes
                var lastEmitTime = System.currentTimeMillis()
                var bytesSinceLastEmit = 0L
                val buffer = ByteArray(16 * 1024)

                FileOutputStream(partFile, append).use { output ->
                    input.use { stream ->
                        while (true) {
                            val read = stream.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            bytesSinceLastEmit += read

                            val now = System.currentTimeMillis()
                            val elapsed = now - lastEmitTime
                            if (elapsed >= 300L) {
                                val speed = (bytesSinceLastEmit * 1000L) / elapsed.coerceAtLeast(1L)
                                updateTask(initialTask.taskId) {
                                    it.copy(
                                        downloadedBytes = downloaded,
                                        totalBytes = maxOf(total, downloaded),
                                        speedBytesPerSec = speed
                                    )
                                }
                                lastEmitTime = now
                                bytesSinceLastEmit = 0L
                            }
                        }
                    }
                }

                // Verify SHA-256 streaming before finalizing
                updateTask(initialTask.taskId) {
                    it.copy(
                        status = DownloadStatus.VERIFYING,
                        downloadedBytes = downloaded,
                        totalBytes = maxOf(total, downloaded),
                        speedBytesPerSec = 0L
                    )
                }

                val check = SecurityUtils.verifyFileSha256(partFile, initialTask.expectedSha256)
                if (!check.valid) {
                    runCatching { partFile.delete() }
                    updateTask(initialTask.taskId) {
                        it.copy(
                            status = DownloadStatus.FAILED,
                            downloadedBytes = 0L,
                            speedBytesPerSec = 0L,
                            errorMessage = check.error ?: "Xác minh SHA-256 thất bại."
                        )
                    }
                    return
                }

                var finalPath: String? = null
                var contentUri: String? = null
                if (initialTask.appType == AppType.WINDOWS_EXE) {
                    val saved = saveWindowsExe(partFile, "${SecurityUtils.sanitizeId(initialTask.appId)}-${initialTask.versionName}.exe")
                    finalPath = saved.first
                    contentUri = saved.second?.toString()
                    runCatching { partFile.delete() }
                } else {
                    if (finalFile.exists()) finalFile.delete()
                    val moved = partFile.renameTo(finalFile)
                    finalPath = if (moved) finalFile.absolutePath else partFile.absolutePath
                }

                val completed = initialTask.copy(
                    status = DownloadStatus.COMPLETED,
                    downloadedBytes = downloaded,
                    totalBytes = maxOf(total, downloaded),
                    speedBytesPerSec = 0L,
                    localFilePath = finalPath,
                    contentUriString = contentUri,
                    verifiedSha256 = check.actualSha256
                )
                upsertTask(completed)
                onDownloadVerified?.invoke(completed)
            }
        } catch (_: CancellationException) {
            updateTask(initialTask.taskId) {
                if (it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED) {
                    it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L)
                } else it
            }
        } catch (e: Exception) {
            updateTask(initialTask.taskId) {
                it.copy(
                    status = DownloadStatus.FAILED,
                    speedBytesPerSec = 0L,
                    errorMessage = "Tải thất bại: ${e.localizedMessage ?: "lỗi kết nối"}"
                )
            }
        } finally {
            activeJobs.remove(initialTask.taskId)
        }
    }

    private fun saveWindowsExe(sourceFile: File, displayName: String): Pair<String?, Uri?> {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { inp -> inp.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    return Pair(null, uri)
                }
            }
            val extDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: downloadsDir
            if (!extDir.exists()) extDir.mkdirs()
            val dest = SecurityUtils.safeChildFile(extDir, displayName)
            sourceFile.copyTo(dest, overwrite = true)
            Pair(dest.absolutePath, null)
        } catch (_: Exception) {
            val fallback = SecurityUtils.safeChildFile(downloadsDir, displayName)
            sourceFile.copyTo(fallback, overwrite = true)
            Pair(fallback.absolutePath, null)
        }
    }

    private fun partFileFor(taskId: String, type: AppType): File {
        val ext = if (type == AppType.WINDOWS_EXE) "exe.part" else "apk.part"
        return SecurityUtils.safeChildFile(downloadsDir, "$taskId.$ext")
    }

    private fun finalFileFor(taskId: String, type: AppType): File {
        val ext = if (type == AppType.WINDOWS_EXE) "exe" else "apk"
        return SecurityUtils.safeChildFile(downloadsDir, "$taskId.$ext")
    }

    private fun upsertTask(task: DownloadTaskState) {
        _tasks.update { current ->
            val idx = current.indexOfFirst { it.taskId == task.taskId }
            if (idx >= 0) current.toMutableList().apply { this[idx] = task }
            else listOf(task) + current
        }
    }

    private fun updateTask(taskId: String, transform: (DownloadTaskState) -> DownloadTaskState) {
        _tasks.update { current ->
            current.map { if (it.taskId == taskId) transform(it) else it }
        }
    }
}
