package com.example.photos

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.core.MiraSettings
import com.example.core.SettingsRepository
import com.example.data.GooglePhotosUploadEntity
import com.example.data.GooglePhotosUploadState
import com.example.data.MiraDao
import com.example.data.MiraDatabase
import com.example.data.PhotoVersionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

class GooglePhotosUploadRepository(
    private val dao: MiraDao,
    private val apiClient: GooglePhotosApiClient = GooglePhotosApiClient(),
    private val authManager: GooglePhotosAuthManager = GooglePhotosAuthManager(),
) {
    fun observeAllUploads(): Flow<List<GooglePhotosUploadEntity>> = dao.observeAllUploads()

    fun observeUploadStatesByUri(): Flow<Map<String, GooglePhotosUploadEntity>> =
        dao.observeAllUploads().map { list -> list.associateBy { it.localUri } }

    fun observeQueueSummary(): Flow<GooglePhotosQueueSummary> =
        dao.observeAllUploads().map { GooglePhotosQueueSummary.from(it) }

    fun getAuthManager(): GooglePhotosAuthManager = authManager

    /**
     * Persists user-selected (or auto-captured) items to the Room upload queue, skipping
     * duplicates that are already uploaded or actively queued/uploading.
     */
    suspend fun enqueueItems(
        requests: List<GooglePhotosUploadRequest>,
        nowMs: Long = System.currentTimeMillis(),
    ): EnqueueResult {
        var queued = 0
        var skippedUploaded = 0
        var skippedQueued = 0
        val rejected = mutableListOf<String>()

        for (req in requests) {
            val validationError = GooglePhotosHelper.validateMediaForUpload(req.mimeType, req.sizeBytes)
            if (validationError != null) {
                rejected.add("${req.displayName}: $validationError")
                continue
            }

            val existing = dao.getUploadByUri(req.localUri)
            if (existing != null) {
                when (existing.stateEnum) {
                    GooglePhotosUploadState.UPLOADED -> {
                        skippedUploaded++
                        continue
                    }
                    GooglePhotosUploadState.WAITING,
                    GooglePhotosUploadState.UPLOADING,
                    -> {
                        skippedQueued++
                        continue
                    }
                    GooglePhotosUploadState.FAILED,
                    GooglePhotosUploadState.PAUSED,
                    GooglePhotosUploadState.NEEDS_AUTH,
                    -> {
                        dao.upsertUpload(
                            existing.copy(
                                mimeType = req.mimeType,
                                displayName = req.displayName,
                                sizeBytes = if (req.sizeBytes > 0L) req.sizeBytes else existing.sizeBytes,
                                state = GooglePhotosUploadState.WAITING.name,
                                nextRetryAtMs = 0L,
                                errorMessage = "",
                                userInitiated = req.userInitiated || existing.userInitiated,
                                updatedAtMs = nowMs,
                            )
                        )
                        queued++
                        continue
                    }
                }
            }

            dao.upsertUpload(
                GooglePhotosUploadEntity(
                    localUri = req.localUri,
                    mimeType = req.mimeType,
                    displayName = req.displayName,
                    sizeBytes = req.sizeBytes,
                    captureId = req.captureId,
                    versionType = req.versionType.name,
                    state = GooglePhotosUploadState.WAITING.name,
                    retryCount = 0,
                    nextRetryAtMs = 0L,
                    createdAtMs = nowMs,
                    updatedAtMs = nowMs,
                    userInitiated = req.userInitiated,
                )
            )
            queued++
        }

        return EnqueueResult(
            queuedCount = queued,
            skippedAlreadyUploaded = skippedUploaded,
            skippedAlreadyQueued = skippedQueued,
            rejectedUnsupported = rejected,
        )
    }

    /**
     * Enqueues a newly captured MIRA media item ONLY if the user explicitly enabled
     * auto-upload AND connected their Google Photos account. Never scans old Gallery media.
     */
    suspend fun enqueueNewCaptureIfEnabled(
        context: Context,
        settings: MiraSettings,
        uri: Uri,
        mimeType: String,
        displayName: String,
        sizeBytes: Long,
        captureId: String?,
        versionType: PhotoVersionType,
    ): Boolean {
        if (!settings.googlePhotosAutoUpload || !settings.googlePhotosAccountConnected) return false
        val result = enqueueItems(
            listOf(
                GooglePhotosUploadRequest(
                    localUri = uri.toString(),
                    mimeType = mimeType,
                    displayName = displayName,
                    sizeBytes = sizeBytes,
                    captureId = captureId,
                    versionType = versionType,
                    userInitiated = false,
                )
            )
        )
        if (result.queuedCount > 0) {
            scheduleUploadWork(context, settings)
            return true
        }
        return false
    }

    suspend fun retryAllFailed(context: Context, settings: MiraSettings) {
        dao.requeueRetryableUploads()
        scheduleUploadWork(context, settings)
    }

    suspend fun pauseActive(context: Context) {
        dao.pauseActiveUploads()
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork(GooglePhotosConstants.UNIQUE_UPLOAD_WORK_NAME)
        }
    }

    suspend fun clearUploadedHistory() {
        dao.clearUploadedHistory()
    }

    suspend fun clearNonUploadedQueue(context: Context) {
        dao.clearNonUploadedQueue()
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork(GooglePhotosConstants.UNIQUE_UPLOAD_WORK_NAME)
        }
    }

    /**
     * Schedules WorkManager upload work honoring Wi-Fi-only and charging-only constraints.
     */
    fun scheduleUploadWork(
        context: Context,
        settings: MiraSettings,
        initialDelayMs: Long = 0L,
    ) {
        val networkType = if (settings.googlePhotosWifiOnly) {
            NetworkType.UNMETERED
        } else {
            NetworkType.CONNECTED
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(networkType)
            .setRequiresCharging(settings.googlePhotosChargingOnly)
            .build()

        val requestBuilder = OneTimeWorkRequestBuilder<GooglePhotosUploadWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)

        if (initialDelayMs > 0L) {
            requestBuilder.setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
        }

        WorkManager.getInstance(context).enqueueUniqueWork(
            GooglePhotosConstants.UNIQUE_UPLOAD_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            requestBuilder.build(),
        )
    }

    /**
     * Processes pending upload rows using the two-step Google Photos Library API flow:
     * byte upload -> uploadToken -> chunked `mediaItems:batchCreate` (max 50 items per call).
     *
     * Designed to be cleanly unit-tested without Android framework services via injected callbacks.
     */
    suspend fun processPendingBatch(
        accessToken: String,
        streamOpener: StreamOpener,
        onUnauthorizedClearToken: suspend (String) -> Unit = {},
        nowMs: Long = System.currentTimeMillis(),
    ): ProcessBatchOutcome {
        val pending = dao.getPendingUploads(nowMs = nowMs, limit = GooglePhotosConstants.MAX_BATCH_CREATE_SIZE)
        if (pending.isEmpty()) {
            return ProcessBatchOutcome.Completed(uploadedCount = 0, failedCount = 0)
        }

        val readyForBatch = mutableListOf<Pair<GooglePhotosUploadEntity, PendingBatchItem>>()
        var failedCount = 0
        var uploadedCount = 0

        // Upload tokens exist only in memory until batchCreate completes. If the batch exits
        // early, every prepared row must leave UPLOADING so it can be retried or re-authorized.
        suspend fun restorePreparedRows(
            state: GooglePhotosUploadState,
            errorMessage: String,
            nextRetryAtMs: Long,
            incrementRetryCount: Boolean,
        ) {
            readyForBatch.forEach { (preparedEntity, _) ->
                dao.updateUploadState(
                    uri = preparedEntity.localUri,
                    state = state.name,
                    errorMessage = errorMessage,
                    retryCount = preparedEntity.retryCount + if (incrementRetryCount) 1 else 0,
                    nextRetryAtMs = nextRetryAtMs,
                    updatedAtMs = nowMs,
                )
            }
        }

        for (entity in pending) {
            // Double-check file availability by opening stream metadata first
            val validationError = GooglePhotosHelper.validateMediaForUpload(entity.mimeType, entity.sizeBytes)
            if (validationError != null) {
                dao.updateUploadState(
                    uri = entity.localUri,
                    state = GooglePhotosUploadState.FAILED.name,
                    errorMessage = validationError,
                    retryCount = entity.retryCount + 1,
                    nextRetryAtMs = Long.MAX_VALUE / 2,
                    updatedAtMs = nowMs,
                )
                failedCount++
                continue
            }

            dao.updateUploadState(
                uri = entity.localUri,
                state = GooglePhotosUploadState.UPLOADING.name,
                errorMessage = "",
                retryCount = entity.retryCount,
                nextRetryAtMs = 0L,
                updatedAtMs = nowMs,
            )

            val uploadResult = apiClient.uploadBytes(
                accessToken = accessToken,
                mimeType = entity.mimeType,
                displayName = entity.displayName,
                sizeBytes = entity.sizeBytes,
                openStream = { streamOpener.open(entity.localUri) },
            )

            val token = uploadResult.getOrNull()
            if (token != null) {
                readyForBatch.add(
                    entity to PendingBatchItem(
                        localUri = entity.localUri,
                        uploadToken = token,
                        fileName = entity.displayName,
                    )
                )
            } else {
                val err = uploadResult.exceptionOrNull() as? GooglePhotosApiError
                    ?: GooglePhotosApiError.NetworkError(uploadResult.exceptionOrNull()?.message ?: "Upload failed")

                when (err) {
                    is GooglePhotosApiError.Unauthorized -> {
                        onUnauthorizedClearToken(accessToken)
                        restorePreparedRows(
                            state = GooglePhotosUploadState.NEEDS_AUTH,
                            errorMessage = err.message,
                            nextRetryAtMs = 0L,
                            incrementRetryCount = false,
                        )
                        dao.updateUploadState(
                            uri = entity.localUri,
                            state = GooglePhotosUploadState.NEEDS_AUTH.name,
                            errorMessage = err.message,
                            retryCount = entity.retryCount,
                            nextRetryAtMs = 0L,
                            updatedAtMs = nowMs,
                        )
                        return ProcessBatchOutcome.NeedsAuth(err.message)
                    }
                    is GooglePhotosApiError.RateLimited -> {
                        val delayMs = GooglePhotosHelper.computeBackoffMs(entity.retryCount, err.retryAfterMs)
                        restorePreparedRows(
                            state = GooglePhotosUploadState.FAILED,
                            errorMessage = err.message,
                            nextRetryAtMs = nowMs + delayMs,
                            incrementRetryCount = true,
                        )
                        dao.updateUploadState(
                            uri = entity.localUri,
                            state = GooglePhotosUploadState.FAILED.name,
                            errorMessage = err.message,
                            retryCount = entity.retryCount + 1,
                            nextRetryAtMs = nowMs + delayMs,
                            updatedAtMs = nowMs,
                        )
                        return ProcessBatchOutcome.RetryLater(delayMs, err.message)
                    }
                    is GooglePhotosApiError.QuotaExceeded -> {
                        val retryAtMs = nowMs + 60L * 60L * 1_000L
                        restorePreparedRows(
                            state = GooglePhotosUploadState.FAILED,
                            errorMessage = err.message,
                            nextRetryAtMs = retryAtMs,
                            incrementRetryCount = true,
                        )
                        dao.updateUploadState(
                            uri = entity.localUri,
                            state = GooglePhotosUploadState.FAILED.name,
                            errorMessage = err.message,
                            retryCount = entity.retryCount + 1,
                            nextRetryAtMs = retryAtMs,
                            updatedAtMs = nowMs,
                        )
                        return ProcessBatchOutcome.Stopped(err.message)
                    }
                    is GooglePhotosApiError.ForbiddenOrScope -> {
                        restorePreparedRows(
                            state = GooglePhotosUploadState.NEEDS_AUTH,
                            errorMessage = err.message,
                            nextRetryAtMs = 0L,
                            incrementRetryCount = false,
                        )
                        dao.updateUploadState(
                            uri = entity.localUri,
                            state = GooglePhotosUploadState.NEEDS_AUTH.name,
                            errorMessage = err.message,
                            retryCount = entity.retryCount,
                            nextRetryAtMs = 0L,
                            updatedAtMs = nowMs,
                        )
                        return ProcessBatchOutcome.NeedsAuth(err.message)
                    }
                    is GooglePhotosApiError.NetworkError,
                    is GooglePhotosApiError.ServerError,
                    -> {
                        val delayMs = GooglePhotosHelper.computeBackoffMs(entity.retryCount)
                        dao.updateUploadState(
                            uri = entity.localUri,
                            state = GooglePhotosUploadState.FAILED.name,
                            errorMessage = err.message ?: "Temporary upload error",
                            retryCount = entity.retryCount + 1,
                            nextRetryAtMs = nowMs + delayMs,
                            updatedAtMs = nowMs,
                        )
                        failedCount++
                    }
                    is GooglePhotosApiError.BadRequest,
                    is GooglePhotosApiError.FileUnavailable,
                    -> {
                        dao.updateUploadState(
                            uri = entity.localUri,
                            state = GooglePhotosUploadState.FAILED.name,
                            errorMessage = err.message ?: "Item cannot be uploaded",
                            retryCount = entity.retryCount + 1,
                            nextRetryAtMs = Long.MAX_VALUE / 2,
                            updatedAtMs = nowMs,
                        )
                        failedCount++
                    }
                }
            }
        }

        // Step 2: Register uploaded tokens via batchCreate, strictly capped at 50 per call
        val entityMap = readyForBatch.associate { it.first.localUri to it.first }
        val batchChunks = GooglePhotosHelper.chunkForBatchCreate(readyForBatch.map { it.second })

        for (chunk in batchChunks) {
            val batchResult = apiClient.batchCreateMediaItems(accessToken, chunk)
            val batchError = batchResult.error
            if (batchError != null) {
                when (batchError) {
                    is GooglePhotosApiError.Unauthorized -> {
                        onUnauthorizedClearToken(accessToken)
                        restorePreparedRows(
                            state = GooglePhotosUploadState.NEEDS_AUTH,
                            errorMessage = batchError.message,
                            nextRetryAtMs = 0L,
                            incrementRetryCount = false,
                        )
                        return ProcessBatchOutcome.NeedsAuth(batchError.message)
                    }
                    is GooglePhotosApiError.RateLimited -> {
                        val delayMs = GooglePhotosHelper.computeBackoffMs(0, batchError.retryAfterMs)
                        restorePreparedRows(
                            state = GooglePhotosUploadState.FAILED,
                            errorMessage = batchError.message,
                            nextRetryAtMs = nowMs + delayMs,
                            incrementRetryCount = true,
                        )
                        return ProcessBatchOutcome.RetryLater(delayMs, batchError.message)
                    }
                    is GooglePhotosApiError.QuotaExceeded -> {
                        val retryAtMs = nowMs + 60L * 60L * 1_000L
                        restorePreparedRows(
                            state = GooglePhotosUploadState.FAILED,
                            errorMessage = batchError.message,
                            nextRetryAtMs = retryAtMs,
                            incrementRetryCount = true,
                        )
                        return ProcessBatchOutcome.Stopped(batchError.message)
                    }
                    is GooglePhotosApiError.ForbiddenOrScope -> {
                        restorePreparedRows(
                            state = GooglePhotosUploadState.NEEDS_AUTH,
                            errorMessage = batchError.message,
                            nextRetryAtMs = 0L,
                            incrementRetryCount = false,
                        )
                        return ProcessBatchOutcome.NeedsAuth(batchError.message)
                    }
                    else -> {
                        chunk.forEach { item ->
                            val e = entityMap[item.localUri]
                            val retries = (e?.retryCount ?: 0) + 1
                            dao.updateUploadState(
                                uri = item.localUri,
                                state = GooglePhotosUploadState.FAILED.name,
                                errorMessage = batchError.message ?: "Failed to finalize upload",
                                retryCount = retries,
                                nextRetryAtMs = nowMs + GooglePhotosHelper.computeBackoffMs(retries),
                                updatedAtMs = nowMs,
                            )
                            failedCount++
                        }
                    }
                }
                continue
            }

            // Partial or full success — record each outcome individually
            for (outcome in batchResult.outcomes) {
                if (outcome.succeeded) {
                    dao.markUploaded(
                        uri = outcome.localUri,
                        remoteMediaItemId = outcome.remoteMediaItemId,
                        updatedAtMs = nowMs,
                    )
                    uploadedCount++
                } else {
                    val e = entityMap[outcome.localUri]
                    val retries = (e?.retryCount ?: 0) + 1
                    dao.updateUploadState(
                        uri = outcome.localUri,
                        state = GooglePhotosUploadState.FAILED.name,
                        errorMessage = outcome.errorMessage,
                        retryCount = retries,
                        nextRetryAtMs = nowMs + GooglePhotosHelper.computeBackoffMs(retries),
                        updatedAtMs = nowMs,
                    )
                    failedCount++
                }
            }
        }

        return ProcessBatchOutcome.Completed(uploadedCount = uploadedCount, failedCount = failedCount)
    }

    companion object {
        @Volatile
        private var INSTANCE: GooglePhotosUploadRepository? = null

        fun getInstance(context: Context): GooglePhotosUploadRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: GooglePhotosUploadRepository(
                    dao = MiraDatabase.getInstance(context.applicationContext).miraDao(),
                ).also { INSTANCE = it }
            }
        }

        /** Queries actual file size & display name from ContentResolver safely. */
        fun buildRequestFromUri(
            context: Context,
            uri: Uri,
            fallbackMimeType: String = "image/jpeg",
            fallbackDisplayName: String = "MIRA_media.jpg",
            fallbackSizeBytes: Long = 0L,
            captureId: String? = null,
            versionType: PhotoVersionType = PhotoVersionType.ORIGINAL,
            userInitiated: Boolean = true,
        ): GooglePhotosUploadRequest {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: fallbackMimeType
            var name = fallbackDisplayName
            var size = fallbackSizeBytes
            runCatching {
                resolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            name = cursor.getString(nameIdx).ifBlank { name }
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            val queriedSize = cursor.getLong(sizeIdx)
                            if (queriedSize > 0L) size = queriedSize
                        }
                    }
                }
            }
            return GooglePhotosUploadRequest(
                localUri = uri.toString(),
                mimeType = mime,
                displayName = name,
                sizeBytes = size,
                captureId = captureId,
                versionType = versionType,
                userInitiated = userInitiated,
            )
        }

        suspend fun enqueueCurrentSettingsCheck(context: Context): MiraSettings =
            SettingsRepository(context.applicationContext).settingsFlow.first()
    }
}
