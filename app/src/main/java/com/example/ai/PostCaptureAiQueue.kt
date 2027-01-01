package com.example.ai

import android.content.Context
import android.net.Uri
import com.example.core.CrashDiagnostics
import com.example.core.ImageExportHelper
import com.example.core.ImageFormatOption
import com.example.core.SettingsRepository
import com.example.data.AiProcessingStatus
import com.example.data.MediaRepository
import com.example.data.MiraDatabase
import com.example.data.PhotoVersionEntity
import com.example.data.PhotoVersionType
import com.example.photos.GooglePhotosUploadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class PostCaptureAiRequest(
    val captureId: String,
    val originalUri: Uri,
    val aiSettings: AIProcessingSettings,
    val autoUseAiAsFinal: Boolean,
    val jpegQuality: Int,
    val format: ImageFormatOption,
    val relativeFolder: String,
    val preserveExif: Boolean,
    val stripLocation: Boolean,
    val captureTimeMillis: Long,
)

data class AiQueueSnapshot(
    val pendingCount: Int = 0,
    val activeCaptureId: String? = null,
    val lastCompletedCaptureId: String? = null,
    val lastSummary: String? = null,
    val lastError: String? = null,
    val lastFinalUri: Uri? = null,
) {
    val isBusy: Boolean get() = activeCaptureId != null || pendingCount > 0
}

/**
 * User-triggered, sequential post-capture AI enhancement queue.
 *
 * Guarantees:
 * - Captures are registered as Original in Room and remain visible in Gallery without AI work.
 * - Requests enter this queue only after the user presses Run AI in Gallery.
 * - Duplicate taps for the same capture are ignored while it is queued or running.
 * - Work runs through [AIScheduler] at [AIPriority.P3_POST_CAPTURE_AI], so capture saving
 *   is never blocked and thermal/memory limits are respected.
 * - Original files are never overwritten or deleted.
 * - The AI derivative is selected as Final only when [PostCaptureAiRequest.autoUseAiAsFinal] is true.
 * - If processing fails, Original remains intact and remains Final.
 */
object PostCaptureAiQueue {
    private val queueScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val channel = Channel<PostCaptureAiRequest>(Channel.UNLIMITED)
    private val aiEngine = MiraAIEngine()
    private val queuedCaptureIds = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var workerStarted = false

    private val _snapshot = MutableStateFlow(AiQueueSnapshot())
    val snapshot: StateFlow<AiQueueSnapshot> = _snapshot.asStateFlow()

    /** Callback fired on completion for optional lightweight UI toast feedback. */
    var onTaskCompleted: ((captureId: String, summary: String, finalUri: Uri, autoFinal: Boolean) -> Unit)? = null

    fun ensureStarted(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (workerStarted) return
        synchronized(this) {
            if (workerStarted) return
            workerStarted = true
            queueScope.launch {
                for (req in channel) {
                    processOne(ctx, req)
                }
            }
        }
    }

    /**
     * Registers the original capture immediately in Room and returns the stable [captureId].
     * Always succeeds quickly without waiting for AI.
     */
    suspend fun registerOriginalCapture(
        context: Context,
        originalUri: Uri,
        captureTimeMillis: Long,
        mimeType: String = "image/jpeg",
        aiEligible: Boolean,
        skipReason: String = "",
    ): String {
        val ctx = context.applicationContext
        val dao = MiraDatabase.getInstance(ctx).miraDao()
        val mediaRepo = MediaRepository(ctx)
        val existing = dao.findPhotoVersionByAnyUri(originalUri.toString())
        if (existing != null) return existing.captureId

        val captureId = UUID.randomUUID().toString()
        val sizeBytes = mediaRepo.querySizeBytes(originalUri)
        dao.upsertPhotoVersion(
            PhotoVersionEntity(
                captureId = captureId,
                originalUri = originalUri.toString(),
                finalVersion = PhotoVersionType.ORIGINAL.name,
                aiStatus = if (aiEligible) AiProcessingStatus.PENDING.name else AiProcessingStatus.SKIPPED.name,
                aiError = skipReason,
                captureTimeMs = captureTimeMillis,
                updatedAtMs = captureTimeMillis,
                originalSizeBytes = sizeBytes,
                mimeType = mimeType,
            )
        )
        return captureId
    }

    /**
     * Enqueues a previously registered original capture only after an explicit Gallery action.
     * Duplicate taps are ignored while the same capture is queued or running.
     */
    fun enqueue(context: Context, request: PostCaptureAiRequest) {
        ensureStarted(context)
        if (!queuedCaptureIds.add(request.captureId)) return

        queueScope.launch {
            try {
                val dao = MiraDatabase.getInstance(context.applicationContext).miraDao()
                val existing = dao.getPhotoVersionById(request.captureId)
                if (existing == null || !existing.aiEditedUri.isNullOrBlank()) {
                    queuedCaptureIds.remove(request.captureId)
                    return@launch
                }

                dao.updateAiStatus(request.captureId, AiProcessingStatus.PENDING.name)
                _snapshot.update { it.copy(pendingCount = it.pendingCount + 1, lastError = null) }
                val sent = channel.trySend(request)
                if (sent.isFailure) {
                    queuedCaptureIds.remove(request.captureId)
                    dao.updateAiStatus(
                        request.captureId,
                        AiProcessingStatus.FAILED.name,
                        "AI queue unavailable",
                    )
                    _snapshot.update {
                        it.copy(
                            pendingCount = (it.pendingCount - 1).coerceAtLeast(0),
                            lastError = "AI queue unavailable",
                        )
                    }
                }
            } catch (ce: CancellationException) {
                queuedCaptureIds.remove(request.captureId)
                throw ce
            } catch (t: Throwable) {
                queuedCaptureIds.remove(request.captureId)
                CrashDiagnostics.recordThrowable("PostCaptureAIQueue", t)
                runCatching {
                    MiraDatabase.getInstance(context.applicationContext).miraDao().updateAiStatus(
                        request.captureId,
                        AiProcessingStatus.FAILED.name,
                        t.localizedMessage?.take(120) ?: "Unable to queue AI",
                    )
                }
            }
        }
    }

    private suspend fun processOne(context: Context, req: PostCaptureAiRequest) {
        val dao = MiraDatabase.getInstance(context).miraDao()
        val mediaRepo = MediaRepository(context)

        _snapshot.update {
            it.copy(
                activeCaptureId = req.captureId,
                pendingCount = (it.pendingCount - 1).coerceAtLeast(0),
                lastError = null,
            )
        }

        try {
            dao.updateAiStatus(req.captureId, AiProcessingStatus.RUNNING.name)

            val result = AIScheduler.runPrioritized(
                priority = AIPriority.P3_POST_CAPTURE_AI,
                taskName = "Post-Capture AI (${req.captureId.take(6)})",
                dispatcher = Dispatchers.Default,
            ) {
                val hw = HardwareCapabilityInspector.inspect(context)
                val profile = ThermalAndMemoryMonitor.snapshot.value.activeProfile
                val decoded = ImageExportHelper.decodeSampledBitmap(
                    context = context,
                    uri = req.originalUri,
                    maxDimension = 8192,
                ) ?: error("Unable to decode original capture")

                var enhancedBitmap: android.graphics.Bitmap? = null
                try {
                    val (enhanced, info) = aiEngine.enhanceForCapture(
                        source = decoded,
                        settings = req.aiSettings,
                        safeTransientBudgetBytes = hw.safeTransientBufferBytes,
                        forceStripFallback = profile.useStripFallbackAlways,
                    )
                    enhancedBitmap = enhanced

                    val saved = ImageExportHelper.saveBitmapToMediaStore(
                        context = context,
                        bitmap = enhanced,
                        format = if (req.format == ImageFormatOption.PNG) ImageFormatOption.PNG else ImageFormatOption.JPEG,
                        quality = req.jpegQuality,
                        relativeFolder = req.relativeFolder,
                        filePrefix = "MIRA_AI",
                        captureTimeMillis = req.captureTimeMillis,
                        sourceUriForExif = req.originalUri,
                        preserveExif = req.preserveExif,
                        stripLocation = req.stripLocation,
                    ) ?: error("Could not save AI-enhanced derivative")

                    Triple(saved.uri, info, mediaRepo.querySizeBytes(saved.uri))
                } finally {
                    enhancedBitmap?.takeIf { it !== decoded && !it.isRecycled }?.recycle()
                    if (!decoded.isRecycled) decoded.recycle()
                }
            }

            val (aiUri, info, aiSize) = result
            val tags = buildList {
                add("mira")
                add("ai")
                val scene = info.appliedScene.label.lowercase()
                if (scene.isNotBlank()) add(scene)
            }.distinct().joinToString(",")

            dao.completeAiVersion(
                captureId = req.captureId,
                aiUri = aiUri.toString(),
                status = AiProcessingStatus.SUCCEEDED.name,
                summary = info.summary,
                sceneLabel = info.appliedScene.label,
                tags = tags,
                aiSizeBytes = aiSize,
                selectAsFinal = req.autoUseAiAsFinal,
            )

            val finalUri = if (req.autoUseAiAsFinal) aiUri else req.originalUri
            _snapshot.update {
                it.copy(
                    activeCaptureId = null,
                    lastCompletedCaptureId = req.captureId,
                    lastSummary = info.summary,
                    lastError = null,
                    lastFinalUri = finalUri,
                )
            }
            onTaskCompleted?.invoke(req.captureId, info.summary, finalUri, req.autoUseAiAsFinal)

            // Opt-in Google Photos auto-upload runs only AFTER AI completes so incomplete files are never uploaded.
            enqueueAutoUploadAfterAi(
                context = context,
                captureId = req.captureId,
                originalUri = req.originalUri,
                aiUri = aiUri,
                finalUri = finalUri,
                fallbackMime = if (req.format == ImageFormatOption.PNG) "image/png" else "image/jpeg",
            )
        } catch (ce: CancellationException) {
            dao.updateAiStatus(req.captureId, AiProcessingStatus.CANCELLED.name, "Cancelled")
            _snapshot.update { it.copy(activeCaptureId = null) }
            throw ce
        } catch (t: Throwable) {
            CrashDiagnostics.recordThrowable("PostCaptureAI", t)
            val errMsg = t.localizedMessage?.take(120) ?: "AI enhancement failed"
            dao.updateAiStatus(req.captureId, AiProcessingStatus.FAILED.name, errMsg)
            _snapshot.update {
                it.copy(
                    activeCaptureId = null,
                    lastError = errMsg,
                )
            }
            // Fall back to enqueueing the intact Original if user enabled auto-upload
            enqueueAutoUploadAfterAi(
                context = context,
                captureId = req.captureId,
                originalUri = req.originalUri,
                aiUri = null,
                finalUri = req.originalUri,
                fallbackMime = if (req.format == ImageFormatOption.PNG) "image/png" else "image/jpeg",
            )
        } finally {
            queuedCaptureIds.remove(req.captureId)
        }
    }

    private suspend fun enqueueAutoUploadAfterAi(
        context: Context,
        captureId: String,
        originalUri: Uri,
        aiUri: Uri?,
        finalUri: Uri,
        fallbackMime: String,
    ) {
        runCatching {
            val settings = SettingsRepository(context).settingsFlow.first()
            if (!settings.googlePhotosAutoUpload || !settings.googlePhotosAccountConnected) return
            val uploadRepo = GooglePhotosUploadRepository.getInstance(context)

            val primaryType = if (aiUri != null && finalUri == aiUri) {
                PhotoVersionType.AI_EDITED
            } else {
                PhotoVersionType.ORIGINAL
            }
            val primaryReq = GooglePhotosUploadRepository.buildRequestFromUri(
                context = context,
                uri = finalUri,
                fallbackMimeType = fallbackMime,
                captureId = captureId,
                versionType = primaryType,
                userInitiated = false,
            )
            uploadRepo.enqueueNewCaptureIfEnabled(
                context = context,
                settings = settings,
                uri = finalUri,
                mimeType = primaryReq.mimeType,
                displayName = primaryReq.displayName,
                sizeBytes = primaryReq.sizeBytes,
                captureId = captureId,
                versionType = primaryType,
            )

            // If user opted in to "Also upload Original" and Final was AI_EDITED, enqueue Original too.
            if (settings.googlePhotosAlsoUploadOriginal && finalUri != originalUri) {
                val origReq = GooglePhotosUploadRepository.buildRequestFromUri(
                    context = context,
                    uri = originalUri,
                    fallbackMimeType = fallbackMime,
                    captureId = captureId,
                    versionType = PhotoVersionType.ORIGINAL,
                    userInitiated = false,
                )
                uploadRepo.enqueueNewCaptureIfEnabled(
                    context = context,
                    settings = settings,
                    uri = originalUri,
                    mimeType = origReq.mimeType,
                    displayName = origReq.displayName,
                    sizeBytes = origReq.sizeBytes,
                    captureId = captureId,
                    versionType = PhotoVersionType.ORIGINAL,
                )
            }
        }
    }
}
