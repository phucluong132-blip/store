package com.ldp.store.data

import android.os.StatFs
import java.io.File
import java.io.FileInputStream
import java.net.URI
import java.security.MessageDigest
import java.util.Locale

object SecurityUtils {
    private val SAFE_ID_REGEX = Regex("[^a-zA-Z0-9_-]")
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")
    private const val MIN_EXTRA_FREE_BYTES = 50L * 1024L * 1024L // 50 MB buffer

    fun isValidHttpsUrl(raw: String?): Boolean {
        val candidate = raw?.trim().orEmpty()
        if (candidate.isEmpty()) return false
        val lower = candidate.lowercase(Locale.ROOT)
        if (lower.startsWith("http://") ||
            lower.startsWith("file://") ||
            lower.startsWith("javascript:") ||
            lower.startsWith("data:") ||
            lower.startsWith("content://")
        ) {
            return false
        }
        if (!lower.startsWith("https://")) return false
        return try {
            val uri = URI(candidate)
            uri.scheme.equals("https", ignoreCase = true) &&
                !uri.host.isNullOrBlank() &&
                !uri.host.contains("..")
        } catch (_: Exception) {
            false
        }
    }

    fun sanitizeId(raw: String?): String {
        val cleaned = raw.orEmpty()
            .trim()
            .replace("..", "")
            .replace(SAFE_ID_REGEX, "_")
            .trim('_')
            .take(64)
        return cleaned.ifEmpty { "item" }
    }

    fun safeChildFile(baseDir: File, fileName: String): File {
        val cleanName = fileName
            .replace('/', '_')
            .replace('\\', '_')
            .replace("..", "_")
            .trim()
            .ifEmpty { "file.bin" }
        val baseCanonical = baseDir.canonicalFile
        val targetCanonical = File(baseCanonical, cleanName).canonicalFile
        val prefix = baseCanonical.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
        require(targetCanonical.path.startsWith(prefix)) {
            "Đường dẫn tệp không hợp lệ ngoài thư mục cho phép."
        }
        return targetCanonical
    }

    fun normalizeSha256(raw: String?): String = raw.orEmpty().trim().lowercase(Locale.ROOT)

    fun isValidSha256Format(raw: String?): Boolean {
        val normalized = normalizeSha256(raw)
        return normalized.isNotEmpty() && SHA256_REGEX.matches(normalized)
    }

    fun computeFileSha256Streaming(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    /**
     * Checks expected SHA-256 against computed SHA-256 (case-insensitive).
     * Returns true when expected is empty (optional checksum) or matches exactly.
     * Returns false when expected is malformed or mismatches.
     */
    fun matchesExpectedSha256(expectedRaw: String?, actualRaw: String): Boolean {
        val expected = normalizeSha256(expectedRaw)
        if (expected.isEmpty()) return true
        if (!SHA256_REGEX.matches(expected)) return false
        return expected == normalizeSha256(actualRaw)
    }

    fun verifyFileSha256(file: File, expectedRaw: String?): Sha256CheckResult {
        val expected = normalizeSha256(expectedRaw)
        if (expected.isEmpty()) {
            val actual = if (file.exists()) computeFileSha256Streaming(file) else ""
            return Sha256CheckResult(valid = true, actualSha256 = actual, skipped = true)
        }
        if (!SHA256_REGEX.matches(expected)) {
            return Sha256CheckResult(valid = false, actualSha256 = "", skipped = false, error = "Mã SHA-256 trong catalog không đúng định dạng 64 ký tự hex.")
        }
        val actual = computeFileSha256Streaming(file)
        return if (actual == expected) {
            Sha256CheckResult(valid = true, actualSha256 = actual, skipped = false)
        } else {
            Sha256CheckResult(
                valid = false,
                actualSha256 = actual,
                skipped = false,
                error = "Sai mã kiểm tra SHA-256. Đã tự xóa tệp để đảm bảo an toàn."
            )
        }
    }

    fun requiredBytesForInstall(sizeBytes: Long): Long {
        if (sizeBytes <= 0L) return MIN_EXTRA_FREE_BYTES
        return maxOf(sizeBytes * 2L, sizeBytes + MIN_EXTRA_FREE_BYTES)
    }

    fun hasEnoughDiskSpace(directory: File, sizeBytes: Long): Boolean {
        return try {
            if (!directory.exists()) directory.mkdirs()
            val stat = StatFs(directory.path)
            val available = stat.availableBlocksLong * stat.blockSizeLong
            available >= requiredBytesForInstall(sizeBytes)
        } catch (_: Exception) {
            true
        }
    }

    fun getAvailableBytes(directory: File): Long {
        return try {
            if (!directory.exists()) directory.mkdirs()
            val stat = StatFs(directory.path)
            stat.availableBlocksLong * stat.blockSizeLong
        } catch (_: Exception) {
            -1L
        }
    }

    fun folderSizeBytes(directory: File): Long {
        if (!directory.exists()) return 0L
        return directory.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        var value = bytes.toDouble()
        var idx = 0
        while (value >= 1024.0 && idx < units.lastIndex) {
            value /= 1024.0
            idx++
        }
        return if (idx == 0) "${bytes} B" else String.format(Locale.US, "%.1f %s", value, units[idx])
    }

    fun formatSpeed(bytesPerSecond: Long): String {
        if (bytesPerSecond <= 0L) return "0 KB/s"
        val mb = bytesPerSecond / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.2f MB/s", mb)
        } else {
            String.format(Locale.US, "%.0f KB/s", bytesPerSecond / 1024.0)
        }
    }

    fun shortHash(sha256: String): String {
        val clean = normalizeSha256(sha256)
        return if (clean.length > 16) "${clean.take(8)}…${clean.takeLast(8)}" else clean
    }
}

data class Sha256CheckResult(
    val valid: Boolean,
    val actualSha256: String,
    val skipped: Boolean,
    val error: String? = null
)
