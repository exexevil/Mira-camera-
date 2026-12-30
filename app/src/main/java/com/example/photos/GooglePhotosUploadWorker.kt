package com.example.photos

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.core.SettingsRepository
import com.example.data.GooglePhotosUploadState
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

        val pending = dao.getPendingUploads(limit = GooglePhotosConstants.MAX_BATCH_CREATE_SIZE)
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
                // If additional items remain ready, schedule follow-up batch immediately
                val remaining = dao.getPendingUploads(limit = 1)
                if (remaining.isNotEmpty()) {
                    repository.scheduleUploadWork(context, settings)
                }
                Result.success()
            }
            is ProcessBatchOutcome.RetryLater -> {
                repository.scheduleUploadWork(context, settings, initialDelayMs = outcome.delayMs)
                Result.success()
            }
            is ProcessBatchOutcome.NeedsAuth -> Result.failure()
            is ProcessBatchOutcome.Stopped -> Result.failure()
        }
    }
}
