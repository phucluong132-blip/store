package com.ldp.store.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

class ImageCacheLoader(
    context: Context,
    private val client: OkHttpClient = StoreHttpClient.shared
) {
    private val cacheDir: File = File(context.cacheDir, "img").apply { if (!exists()) mkdirs() }

    // Cap RAM cache to 1/12th of VM heap (friendly for 2GB RAM devices)
    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    private val cacheSizeKb = (maxMemoryKb / 12).coerceIn(2 * 1024, 16 * 1024)

    private val memoryCache = object : LruCache<String, Bitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, bitmap: Bitmap): Int = (bitmap.byteCount / 1024).coerceAtLeast(1)
    }

    suspend fun loadBitmap(url: String, reqWidthPx: Int = 512, reqHeightPx: Int = 512): Bitmap? {
        if (!SecurityUtils.isValidHttpsUrl(url)) return null
        val key = hashKey(url) + "_${reqWidthPx}x${reqHeightPx}"
        memoryCache.get(key)?.let { return it }

        return withContext(Dispatchers.IO) {
            val diskFile = SecurityUtils.safeChildFile(cacheDir, hashKey(url))
            if (diskFile.exists() && diskFile.length() > 0L) {
                decodeDownsampled(diskFile, reqWidthPx, reqHeightPx)?.let { bmp ->
                    memoryCache.put(key, bmp)
                    return@withContext bmp
                }
            }
            try {
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    if (!SecurityUtils.isValidHttpsUrl(resp.request.url.toString())) return@withContext null
                    val bytes = resp.body?.bytes() ?: return@withContext null
                    if (bytes.size > 6 * 1024 * 1024) return@withContext null // Guard against giant images on 2GB RAM
                    diskFile.writeBytes(bytes)
                    decodeDownsampled(diskFile, reqWidthPx, reqHeightPx)?.also { bmp ->
                        memoryCache.put(key, bmp)
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    fun diskCacheSizeBytes(): Long = SecurityUtils.folderSizeBytes(cacheDir)

    fun clearAll() {
        memoryCache.evictAll()
        cacheDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun decodeDownsampled(file: File, reqWidth: Int, reqHeight: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: OutOfMemoryError) {
            memoryCache.evictAll()
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun hashKey(url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }
}
