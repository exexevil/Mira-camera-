package com.example.photos

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.example.core.ImageExportHelper
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.min

object GooglePhotosHelper {

    fun isGooglePhotosInstalled(context: Context): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    GooglePhotosConstants.GOOGLE_PHOTOS_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(GooglePhotosConstants.GOOGLE_PHOTOS_PACKAGE, 0)
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Opens the Google Photos app if installed. Returns false gracefully if missing or unavailable.
     * Never attempts to mutate Google Photos' private backup settings.
     */
    fun openGooglePhotos(context: Context): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(
            GooglePhotosConstants.GOOGLE_PHOTOS_PACKAGE
        ) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }

    fun isSupportedMimeType(mimeType: String?): Boolean {
        val normalized = mimeType?.trim()?.lowercase(Locale.US).orEmpty()
        return normalized in GooglePhotosConstants.SUPPORTED_PHOTO_MIMES ||
            normalized in GooglePhotosConstants.SUPPORTED_VIDEO_MIMES
    }

    fun isVideoMime(mimeType: String?): Boolean =
        mimeType?.trim()?.lowercase(Locale.US)?.startsWith("video/") == true

    /**
     * Returns null when the item passes MIME/size validation, otherwise a clear user-facing reason.
     */
    fun validateMediaForUpload(mimeType: String?, sizeBytes: Long): String? {
        val normalized = mimeType?.trim()?.lowercase(Locale.US).orEmpty()
        if (normalized.isBlank() || !isSupportedMimeType(normalized)) {
            return "Unsupported format (${normalized.ifBlank { "unknown" }})"
        }
        if (sizeBytes < 0L) {
            return "Invalid file size"
        }
        if (isVideoMime(normalized) && sizeBytes > GooglePhotosConstants.MAX_VIDEO_SIZE_BYTES) {
            return "Video exceeds Google Photos 10 GB upload limit"
        }
        if (!isVideoMime(normalized) && sizeBytes > GooglePhotosConstants.MAX_PHOTO_SIZE_BYTES) {
            return "Photo exceeds Google Photos 200 MB upload limit"
        }
        return null
    }

    /** Honest step-by-step instructions for Route A (Native Google Photos Device Folder Backup). */
    fun nativeBackupSteps(rawFolder: String): List<String> {
        val folder = ImageExportHelper.normalizeRelativeFolder(rawFolder)
        val leafFolder = folder.substringAfterLast('/')
        return listOf(
            "Save at least one photo or video in MIRA so \"$folder\" appears in Android MediaStore.",
            "Open Google Photos and tap your profile picture in the top-right corner.",
            "Go to Photos settings → Backup, and ensure Backup is turned ON.",
            "Tap Back up device folders, then enable \"$leafFolder\" (inside \"$folder\").",
        )
    }

    /** Splits items into Google Photos API batchCreate-safe chunks (max 50 items per request). */
    fun <T> chunkForBatchCreate(
        items: List<T>,
        maxBatchSize: Int = GooglePhotosConstants.MAX_BATCH_CREATE_SIZE,
    ): List<List<T>> {
        val cap = maxBatchSize.coerceIn(1, GooglePhotosConstants.MAX_BATCH_CREATE_SIZE)
        if (items.isEmpty()) return emptyList()
        return items.chunked(cap)
    }

    /**
     * Parses HTTP Retry-After header (either delta-seconds or HTTP-date) into delay milliseconds.
     */
    fun parseRetryAfterMs(headerValue: String?, nowMs: Long = System.currentTimeMillis()): Long? {
        val trimmed = headerValue?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        trimmed.toLongOrNull()?.let { seconds ->
            return (seconds.coerceAtLeast(1L)) * 1_000L
        }
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEEE, dd-MMM-yy HH:mm:ss zzz",
            "EEE MMM d HH:mm:ss yyyy",
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT")
                }.parse(trimmed)
            }.getOrNull()
            if (parsed != null) {
                return (parsed.time - nowMs).coerceAtLeast(1_000L)
            }
        }
        return null
    }

    /** Computes capped exponential backoff in milliseconds (30s base, max 1h). */
    fun computeBackoffMs(retryCount: Int, retryAfterMs: Long? = null): Long {
        if (retryAfterMs != null && retryAfterMs > 0L) {
            return min(retryAfterMs, 60L * 60L * 1_000L)
        }
        val exponent = retryCount.coerceIn(0, 7)
        val base = 30_000L * (1L shl exponent)
        return min(base, 60L * 60L * 1_000L)
    }

    /**
     * Aligns a preferred upload chunk size down to a positive multiple of server-supplied granularity.
     */
    fun alignChunkSize(preferredBytes: Int, granularityBytes: Int): Int {
        val gran = if (granularityBytes > 0) granularityBytes else GooglePhotosConstants.DEFAULT_CHUNK_GRANULARITY_BYTES
        val minSize = gran
        val target = preferredBytes.coerceAtLeast(minSize)
        val multiple = (target / gran).coerceAtLeast(1)
        return multiple * gran
    }
}
