package com.example.photos

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.core.SettingsRepository
import com.example.core.MiraSettings
import com.example.data.GooglePhotosUploadState
import com.example.data.MiraDao
import com.example.data.MiraDatabase
import kotlinx.coroutines.flow.first

/**
 * Background WorkManager worker that executes queued Google Photos direct uploads when
 * network/Wi-Fi/charging constraints are satisfied.
 */
class GooglePhotosUploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val dao = MiraDatabase.getInstance(context).miraDao()
        val settings = SettingsRepository(context).settingsFlow.first()
        val repository = GooglePhotosUploadRepository.getInstance(context)
        val authManager = repository.getAuthManager()

        // Recover rows left in UPLOADING by a process death or a stopped Worker.
        // Unique work guarantees that a new worker owns this queue exclusively.
        val nowMs = System.currentTimeMillis()
        dao.recoverInterruptedUploads(nowMs)
        val pending = dao.getPendingUploads(
            nowMs = nowMs,
            limit = GooglePhotosConstants.MAX_BATCH_CREATE_SIZE,
        )
        if (pending.isEmpty()) return Result.success()

        if (!settings.googlePhotosAccountConnected) {
            pending.forEach { entity ->
                dao.updateUploadState(
                    uri = entity.localUri,
                    state = GooglePhotosUploadState.NEEDS_AUTH.name,
                    errorMessage = "Connect Google Photos in Settings to upload.",
                    retryCount = entity.retryCount,
                )
            }
            return Result.failure()
        }

        val token = when (val auth = authManager.getSilentAccessToken(context)) {
            is GooglePhotosAuthOutcome.Authorized -> auth.accessToken
            is GooglePhotosAuthOutcome.NeedsResolution -> {
                pending.forEach { entity ->
                    dao.updateUploadState(
                        uri = entity.localUri,
                        state = GooglePhotosUploadState.NEEDS_AUTH.name,
                        errorMessage = "Google Photos authorization needed. Tap Reconnect in Settings.",
                        retryCount = entity.retryCount,
                    )
                }
                return Result.failure()
            }
            is GooglePhotosAuthOutcome.SetupRequired -> {
                pending.forEach { entity ->
                    dao.updateUploadState(
                        uri = entity.localUri,
                        state = GooglePhotosUploadState.NEEDS_AUTH.name,
                        errorMessage = auth.reason,
                        retryCount = entity.retryCount,
                    )
                }
                return Result.failure()
            }
            is GooglePhotosAuthOutcome.Cancelled -> return Result.failure()
            is GooglePhotosAuthOutcome.Error -> return Result.retry()
        }

        val outcome = repository.processPendingBatch(
            accessToken = token,
            streamOpener = { localUri ->
                runCatching { context.contentResolver.openInputStream(Uri.parse(localUri)) }.getOrNull()
            },
            onUnauthorizedClearToken = { expiredToken ->
                authManager.clearCachedToken(context, expiredToken)
            },
        )

        return when (outcome) {
            is ProcessBatchOutcome.Completed -> {
                scheduleNextBatchIfNeeded(context, settings, repository, dao)
                Result.success()
            }
            is ProcessBatchOutcome.RetryLater -> {
                repository.scheduleUploadWork(context, settings, initialDelayMs = outcome.delayMs)
                Result.success()
            }
            is ProcessBatchOutcome.NeedsAuth -> Result.failure()
            is ProcessBatchOutcome.Stopped -> {
                // Quota limits are recorded with a future retry time; resume when eligible.
                scheduleNextBatchIfNeeded(context, settings, repository, dao)
                Result.success()
            }
        }
    }

    /**
     * Continues immediately when more rows are ready, otherwise schedules the earliest
     * finite retry timestamp. Permanent failures use a sentinel and are not rescheduled.
     */
    private suspend fun scheduleNextBatchIfNeeded(
        context: Context,
        settings: MiraSettings,
        repository: GooglePhotosUploadRepository,
        dao: MiraDao,
    ) {
        val nowMs = System.currentTimeMillis()
        if (dao.getPendingUploads(nowMs = nowMs, limit = 1).isNotEmpty()) {
            repository.scheduleUploadWork(context, settings)
            return
        }

        val nextRetryAtMs = dao.getNextRetryAtMs(
            nowMs = nowMs,
            neverRetryAtMs = Long.MAX_VALUE / 2,
        ) ?: return

        repository.scheduleUploadWork(
            context = context,
            settings = settings,
            initialDelayMs = (nextRetryAtMs - nowMs).coerceAtLeast(0L),
        )
    }
}
