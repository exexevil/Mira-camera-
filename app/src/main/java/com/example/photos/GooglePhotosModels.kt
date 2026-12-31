package com.example.photos

import com.example.data.GooglePhotosUploadEntity
import com.example.data.GooglePhotosUploadState
import com.example.data.PhotoVersionType
import java.io.InputStream

object GooglePhotosConstants {
    /**
     * Least-privilege Google Photos Library API scope that remains valid after the
     * March 31, 2025 Library API changes. Broad scopes (photoslibrary, readonly, sharing)
     * were permanently removed and MUST NOT be requested.
     */
    const val APPEND_ONLY_SCOPE = "https://www.googleapis.com/auth/photoslibrary.appendonly"
    const val API_BASE_URL = "https://photoslibrary.googleapis.com/v1"
    const val GOOGLE_PHOTOS_PACKAGE = "com.google.android.apps.photos"

    // Morphe MicroG 8.x moved away from the ReVanced-branded package/account names.
    const val MORPHE_MICROG_PACKAGE = "app.morphe.android.gms"
    const val MORPHE_MICROG_ACCOUNT_TYPE = "app.morphe"
    const val LEGACY_MORPHE_MICROG_PACKAGE = "app.revanced.android.gms"
    const val LEGACY_MORPHE_MICROG_ACCOUNT_TYPE = "app.revanced"
    const val MORPHE_AUTH_TOKEN_TYPE = "oauth2:$APPEND_ONLY_SCOPE"

    /** Official Google Photos Library API mediaItems.batchCreate item cap. */
    const val MAX_BATCH_CREATE_SIZE = 50

    /** Default resumable upload chunk granularity (256 KiB). */
    const val DEFAULT_CHUNK_GRANULARITY_BYTES = 262_144

    /** Switch to resumable upload protocol above 5 MiB or when content length is unknown. */
    const val RESUMABLE_THRESHOLD_BYTES = 5L * 1024L * 1024L

    /** Documented Google Photos Library API size caps. */
    const val MAX_PHOTO_SIZE_BYTES = 200L * 1024L * 1024L
    const val MAX_VIDEO_SIZE_BYTES = 10L * 1024L * 1024L * 1024L

    /** Confirmation prompt threshold for large batch uploads from Gallery. */
    const val LARGE_SELECTION_CONFIRM_THRESHOLD = 10

    val SUPPORTED_PHOTO_MIMES: Set<String> = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
        "image/webp",
        "image/heic",
        "image/heif",
        "image/gif",
        "image/bmp",
        "image/tiff",
        "image/dng",
        "image/x-adobe-dng",
    )

    val SUPPORTED_VIDEO_MIMES: Set<String> = setOf(
        "video/mp4",
        "video/3gpp",
        "video/quicktime",
        "video/webm",
        "video/x-matroska",
        "video/x-msvideo",
        "video/mpeg",
    )

    const val UNIQUE_UPLOAD_WORK_NAME = "mira_google_photos_direct_upload"
}

data class GooglePhotosUploadRequest(
    val localUri: String,
    val mimeType: String,
    val displayName: String,
    val sizeBytes: Long = 0L,
    val captureId: String? = null,
    val versionType: PhotoVersionType = PhotoVersionType.ORIGINAL,
    val userInitiated: Boolean = true,
)

data class PendingBatchItem(
    val localUri: String,
    val uploadToken: String,
    val fileName: String,
    val description: String = "",
)

data class BatchCreateItemOutcome(
    val localUri: String,
    val succeeded: Boolean,
    val remoteMediaItemId: String? = null,
    val errorCode: Int? = null,
    val errorMessage: String = "",
)

sealed class GooglePhotosApiError : Exception() {
    data class Unauthorized(override val message: String = "Google Photos authorization expired") : GooglePhotosApiError()
    data class ForbiddenOrScope(override val message: String = "Permission denied for Google Photos upload") : GooglePhotosApiError()
    data class QuotaExceeded(override val message: String = "Google Photos storage or API quota exceeded") : GooglePhotosApiError()
    data class RateLimited(val retryAfterMs: Long?, override val message: String = "Too many requests to Google Photos") : GooglePhotosApiError()
    data class BadRequest(override val message: String) : GooglePhotosApiError()
    data class NetworkError(override val message: String) : GooglePhotosApiError()
    data class ServerError(val code: Int, override val message: String) : GooglePhotosApiError()
    data class FileUnavailable(override val message: String) : GooglePhotosApiError()
}

data class BatchCreateResult(
    val outcomes: List<BatchCreateItemOutcome> = emptyList(),
    val error: GooglePhotosApiError? = null,
)

sealed class GooglePhotosAuthOutcome {
    data class Authorized(val accessToken: String) : GooglePhotosAuthOutcome()
    data class SetupRequired(val reason: String) : GooglePhotosAuthOutcome()
    data object Cancelled : GooglePhotosAuthOutcome()
    data class Error(val message: String) : GooglePhotosAuthOutcome()
}

data class GooglePhotosQueueSummary(
    val waiting: Int = 0,
    val uploading: Int = 0,
    val uploaded: Int = 0,
    val failed: Int = 0,
    val paused: Int = 0,
    val needsAuth: Int = 0,
) {
    val activeCount: Int get() = waiting + uploading
    val totalCount: Int get() = waiting + uploading + uploaded + failed + paused + needsAuth

    companion object {
        fun from(items: List<GooglePhotosUploadEntity>): GooglePhotosQueueSummary {
            var waiting = 0
            var uploading = 0
            var uploaded = 0
            var failed = 0
            var paused = 0
            var needsAuth = 0
            items.forEach { entity ->
                when (entity.stateEnum) {
                    GooglePhotosUploadState.WAITING -> waiting++
                    GooglePhotosUploadState.UPLOADING -> uploading++
                    GooglePhotosUploadState.UPLOADED -> uploaded++
                    GooglePhotosUploadState.FAILED -> failed++
                    GooglePhotosUploadState.PAUSED -> paused++
                    GooglePhotosUploadState.NEEDS_AUTH -> needsAuth++
                }
            }
            return GooglePhotosQueueSummary(
                waiting = waiting,
                uploading = uploading,
                uploaded = uploaded,
                failed = failed,
                paused = paused,
                needsAuth = needsAuth,
            )
        }
    }
}

data class EnqueueResult(
    val queuedCount: Int,
    val skippedAlreadyUploaded: Int,
    val skippedAlreadyQueued: Int,
    val rejectedUnsupported: List<String>,
)

sealed class ProcessBatchOutcome {
    data class Completed(val uploadedCount: Int, val failedCount: Int) : ProcessBatchOutcome()
    data class NeedsAuth(val reason: String) : ProcessBatchOutcome()
    data class RetryLater(val delayMs: Long, val reason: String) : ProcessBatchOutcome()
    data class Stopped(val reason: String) : ProcessBatchOutcome()
}

fun interface StreamOpener {
    fun open(localUri: String): InputStream?
}
