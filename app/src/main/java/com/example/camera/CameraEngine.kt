package com.example.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.example.core.AspectRatioOption
import com.example.core.ImageExportHelper
import com.example.core.ImageFormatOption
import com.example.core.PermissionsHelper
import com.example.filters.FilterProcessor
import com.example.filters.MiraFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class VideoRecordingEvent(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val elapsedMs: Long = 0L,
    val savedUri: Uri? = null,
    val error: String? = null,
)

/**
 * Core CameraX 1.6.2 engine with Camera2Interop Pro controls, Extensions API,
 * ImageCapture, VideoCapture, and throttled telemetry analysis.
 */
@OptIn(ExperimentalCamera2Interop::class)
class CameraEngine(private val context: Context) {

    private var cameraProvider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null
    private var camera: Camera? = null
    private var preview: Preview? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var activeRecording: Recording? = null
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainExecutor = ContextCompat.getMainExecutor(context)

    val currentCamera: Camera? get() = camera

    suspend fun ensureInitialized(): Boolean = withContext(Dispatchers.Main) {
        if (cameraProvider != null) return@withContext true
        val provider = runCatching {
            suspendCancellableCoroutine<ProcessCameraProvider> { cont ->
                val future = ProcessCameraProvider.getInstance(context)
                future.addListener({
                    runCatching { future.get() }
                        .onSuccess { if (cont.isActive) cont.resume(it) }
                        .onFailure { if (cont.isActive) cont.resume(null as ProcessCameraProvider) }
                }, mainExecutor)
            }
        }.getOrNull() ?: return@withContext false

        cameraProvider = provider
        extensionsManager = runCatching {
            suspendCancellableCoroutine<ExtensionsManager?> { cont ->
                val future = ExtensionsManager.getInstanceAsync(context, provider)
                future.addListener({
                    runCatching { future.get() }
                        .onSuccess { if (cont.isActive) cont.resume(it) }
                        .onFailure { if (cont.isActive) cont.resume(null) }
                }, mainExecutor)
            }
        }.getOrNull()
        true
    }

    fun bind(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        lensFacing: Int,
        mode: ShootingMode,
        aspectRatio: AspectRatioOption,
        flashMode: FlashModeOption,
        highQuality: Boolean,
        videoQualityLabel: String,
        analyzer: MiraFrameAnalyzer?,
        onCapabilitiesReady: (CameraCapabilities) -> Unit,
        onError: (String) -> Unit,
    ) {
        val provider = cameraProvider ?: return
        runCatching {
            provider.unbindAll()
        }

        val baseSelector = CameraSelector.Builder()
            .requireLensFacing(lensFacing)
            .build()

        // Gracefully resolve CameraX Extensions if device supports them
        val extensionMode = when (mode) {
            ShootingMode.PORTRAIT -> ExtensionMode.BOKEH
            ShootingMode.NIGHT -> ExtensionMode.NIGHT
            ShootingMode.HDR -> ExtensionMode.HDR
            else -> ExtensionMode.NONE
        }

        @Suppress("DEPRECATION")
        val resolvedSelector = if (extensionMode != ExtensionMode.NONE &&
            extensionsManager?.isExtensionAvailable(baseSelector, extensionMode) == true
        ) {
            runCatching {
                extensionsManager?.getExtensionEnabledCameraSelector(baseSelector, extensionMode)
                    ?: baseSelector
            }.getOrDefault(baseSelector)
        } else {
            baseSelector
        }

        val ratioStrategy = when (aspectRatio) {
            AspectRatioOption.RATIO_16_9 -> AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
            else -> AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        }
        val resSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(ratioStrategy)
            .build()

        val previewUseCase = Preview.Builder()
            .setResolutionSelector(resSelector)
            .build()
            .also { it.surfaceProvider = previewView.surfaceProvider }
        preview = previewUseCase

        val captureMode = if (highQuality) {
            ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
        } else {
            ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
        }
        val rotation = previewView.display?.rotation ?: Surface.ROTATION_0
        val imgCapture = ImageCapture.Builder()
            .setCaptureMode(captureMode)
            .setResolutionSelector(resSelector)
            .setTargetRotation(rotation)
            .setFlashMode(mapFlashMode(flashMode))
            .build()
        imageCapture = imgCapture

        val analysisUseCase = if (analyzer != null && mode != ShootingMode.VIDEO) {
            ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                .build()
                .also { it.setAnalyzer(analysisExecutor, analyzer) }
        } else {
            null
        }
        imageAnalysis = analysisUseCase

        val vidCapture = if (mode == ShootingMode.VIDEO) {
            val quality = CameraCapabilityInspector.qualityFromLabel(videoQualityLabel)
            val recorder = Recorder.Builder()
                .setQualitySelector(
                    QualitySelector.from(
                        quality,
                        androidx.camera.video.FallbackStrategy.lowerQualityOrHigherThan(
                            androidx.camera.video.Quality.HD
                        )
                    )
                )
                .build()
            VideoCapture.withOutput(recorder)
        } else {
            null
        }
        videoCapture = vidCapture

        try {
            val boundCamera = when {
                vidCapture != null -> provider.bindToLifecycle(
                    lifecycleOwner,
                    resolvedSelector,
                    previewUseCase,
                    vidCapture,
                )
                analysisUseCase != null -> provider.bindToLifecycle(
                    lifecycleOwner,
                    resolvedSelector,
                    previewUseCase,
                    imgCapture,
                    analysisUseCase,
                )
                else -> provider.bindToLifecycle(
                    lifecycleOwner,
                    resolvedSelector,
                    previewUseCase,
                    imgCapture,
                )
            }
            camera = boundCamera
            applyFlashMode(flashMode)
            val caps = CameraCapabilityInspector.inspect(
                context = context,
                cameraInfo = boundCamera.cameraInfo,
                cameraSelector = baseSelector,
                extensionsManager = extensionsManager,
            )
            onCapabilitiesReady(caps)
        } catch (t: Throwable) {
            // Safe fallback without extensions or analysis if vendor driver rejects combination
            runCatching {
                provider.unbindAll()
                val fallback = provider.bindToLifecycle(
                    lifecycleOwner,
                    baseSelector,
                    previewUseCase,
                    imgCapture,
                )
                camera = fallback
                val caps = CameraCapabilityInspector.inspect(
                    context = context,
                    cameraInfo = fallback.cameraInfo,
                    cameraSelector = baseSelector,
                    extensionsManager = extensionsManager,
                )
                onCapabilitiesReady(caps)
            }.onFailure {
                onError("Unable to open camera: ${it.localizedMessage ?: "hardware unavailable"}")
            }
        }
    }

    fun applyFlashMode(mode: FlashModeOption) {
        imageCapture?.flashMode = mapFlashMode(mode)
        camera?.cameraControl?.enableTorch(mode == FlashModeOption.TORCH)
    }

    private fun mapFlashMode(mode: FlashModeOption): Int = when (mode) {
        FlashModeOption.ON -> ImageCapture.FLASH_MODE_ON
        FlashModeOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
        FlashModeOption.OFF, FlashModeOption.TORCH -> ImageCapture.FLASH_MODE_OFF
    }

    fun setZoomRatio(ratio: Float) {
        val state = camera?.cameraInfo?.zoomState?.value ?: return
        val clamped = ratio.coerceIn(state.minZoomRatio, state.maxZoomRatio)
        camera?.cameraControl?.setZoomRatio(clamped)
    }

    fun setExposureIndex(index: Int) {
        val exp = camera?.cameraInfo?.exposureState ?: return
        if (!exp.isExposureCompensationSupported) return
        val clamped = index.coerceIn(exp.exposureCompensationRange.lower, exp.exposureCompensationRange.upper)
        camera?.cameraControl?.setExposureCompensationIndex(clamped)
    }

    fun focusAtPoint(previewView: PreviewView, x: Float, y: Float, lockAeAf: Boolean = false) {
        val cam = camera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val flags = FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE or FocusMeteringAction.FLAG_AWB
        val builder = FocusMeteringAction.Builder(point, flags)
        if (lockAeAf) {
            builder.disableAutoCancel()
        } else {
            builder.setAutoCancelDuration(4, TimeUnit.SECONDS)
        }
        runCatching { cam.cameraControl.startFocusAndMetering(builder.build()) }
    }

    fun unlockFocus() {
        runCatching { camera?.cameraControl?.cancelFocusAndMetering() }
    }

    fun applyProControls(
        manualIso: Int?,
        manualShutterNs: Long?,
        manualFocusDistance: Float?,
        wbPreset: WhiteBalancePreset,
        capabilities: CameraCapabilities,
        aeLocked: Boolean,
        afLocked: Boolean,
    ) {
        val cam = camera ?: return
        runCatching {
            val c2Control = Camera2CameraControl.from(cam.cameraControl)
            val builder = CaptureRequestOptions.Builder()

            if (capabilities.supportsManualSensor && (manualIso != null || manualShutterNs != null)) {
                builder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_MODE,
                    CaptureRequest.CONTROL_AE_MODE_OFF
                )
                manualIso?.let { iso ->
                    val range = capabilities.isoRange
                    val safeIso = if (range != null) iso.coerceIn(range.lower, range.upper) else iso
                    builder.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, safeIso)
                }
                manualShutterNs?.let { ns ->
                    val range = capabilities.exposureTimeRangeNs
                    val safeNs = if (range != null) ns.coerceIn(range.lower, range.upper) else ns
                    builder.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, safeNs)
                }
            } else {
                builder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_MODE,
                    CaptureRequest.CONTROL_AE_MODE_ON
                )
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, aeLocked)
            }

            if (capabilities.supportsManualFocus && manualFocusDistance != null) {
                builder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_OFF
                )
                builder.setCaptureRequestOption(
                    CaptureRequest.LENS_FOCUS_DISTANCE,
                    manualFocusDistance.coerceIn(0f, capabilities.minFocusDistance)
                )
            } else {
                builder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
            }

            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, wbPreset.awbMode)
            if (afLocked) {
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, true)
            }
            c2Control.setCaptureRequestOptions(builder.build())
        }
    }

    fun resetProControls() {
        val cam = camera ?: return
        runCatching {
            Camera2CameraControl.from(cam.cameraControl).clearCaptureRequestOptions()
            cam.cameraControl.cancelFocusAndMetering()
        }
    }

    suspend fun capturePhoto(
        filter: MiraFilter,
        filterIntensity: Float,
        format: ImageFormatOption,
        jpegQuality: Int,
        relativeFolder: String,
        mirrorFront: Boolean,
        isFrontCamera: Boolean,
        stripLocation: Boolean,
        preserveExif: Boolean,
    ): Result<Uri> = withContext(Dispatchers.Main) {
        val capture = imageCapture ?: return@withContext Result.failure(IllegalStateException("Camera not ready"))
        val tempFile = File(context.cacheDir, "mira_raw_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(tempFile).build()

        val savedTemp = suspendCancellableCoroutine<Boolean> { cont ->
            capture.takePicture(
                outputOptions,
                mainExecutor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        if (cont.isActive) cont.resume(false)
                    }
                }
            )
        }

        if (!savedTemp || !tempFile.exists()) {
            tempFile.delete()
            return@withContext Result.failure(IllegalStateException("Capture failed"))
        }

        withContext(Dispatchers.IO) {
            try {
                val tempUri = Uri.fromFile(tempFile)
                val decoded = ImageExportHelper.decodeSampledBitmap(context, tempUri, maxDimension = 4096)
                    ?: BitmapFactory.decodeFile(tempFile.absolutePath)
                    ?: return@withContext Result.failure(IllegalStateException("Failed to decode image"))

                val oriented = if (isFrontCamera && mirrorFront) {
                    val m = Matrix().apply { postScale(-1f, 1f) }
                    val flipped = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
                    if (flipped !== decoded) decoded.recycle()
                    flipped
                } else {
                    decoded
                }

                val filtered = FilterProcessor.applyFilter(oriented, filter, filterIntensity)
                val savedUri = ImageExportHelper.saveBitmapToMediaStore(
                    context = context,
                    bitmap = filtered,
                    format = format,
                    quality = jpegQuality,
                    relativeFolder = relativeFolder,
                    filePrefix = "MIRA",
                    sourceUriForExif = tempUri,
                    preserveExif = preserveExif,
                    stripLocation = stripLocation,
                )

                if (filtered !== oriented) filtered.recycle()
                if (oriented !== decoded) oriented.recycle()
                decoded.recycle()
                tempFile.delete()

                if (savedUri != null) {
                    Result.success(savedUri)
                } else {
                    Result.failure(IllegalStateException("Could not save to gallery"))
                }
            } catch (t: Throwable) {
                tempFile.delete()
                Result.failure(t)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startVideoRecording(
        relativeFolder: String,
        onEvent: (VideoRecordingEvent) -> Unit,
    ) {
        val capture = videoCapture ?: run {
            onEvent(VideoRecordingEvent(error = "Video mode unavailable"))
            return
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "MIRA_$stamp.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, relativeFolder.ifBlank { "DCIM/MIRA" })
            }
        }
        val outputOptions = MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        ).setContentValues(values).build()

        var pending = capture.output.prepareRecording(context, outputOptions)
        if (PermissionsHelper.hasAudioPermission(context)) {
            pending = pending.withAudioEnabled()
        }

        activeRecording = pending.start(mainExecutor) { event ->
            when (event) {
                is VideoRecordEvent.Start -> onEvent(VideoRecordingEvent(isRecording = true, isPaused = false))
                is VideoRecordEvent.Pause -> onEvent(
                    VideoRecordingEvent(
                        isRecording = true,
                        isPaused = true,
                        elapsedMs = event.recordingStats.recordedDurationNanos / 1_000_000L
                    )
                )
                is VideoRecordEvent.Resume -> onEvent(
                    VideoRecordingEvent(
                        isRecording = true,
                        isPaused = false,
                        elapsedMs = event.recordingStats.recordedDurationNanos / 1_000_000L
                    )
                )
                is VideoRecordEvent.Status -> onEvent(
                    VideoRecordingEvent(
                        isRecording = true,
                        isPaused = false,
                        elapsedMs = event.recordingStats.recordedDurationNanos / 1_000_000L
                    )
                )
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    if (event.hasError()) {
                        onEvent(VideoRecordingEvent(isRecording = false, error = "Recording error (${event.error})"))
                    } else {
                        onEvent(
                            VideoRecordingEvent(
                                isRecording = false,
                                savedUri = event.outputResults.outputUri
                            )
                        )
                    }
                }
            }
        }
    }

    fun pauseOrResumeVideo(pause: Boolean) {
        if (pause) activeRecording?.pause() else activeRecording?.resume()
    }

    fun stopVideoRecording() {
        activeRecording?.stop()
        activeRecording = null
    }

    fun release() {
        runCatching {
            activeRecording?.stop()
            cameraProvider?.unbindAll()
        }
        analysisExecutor.shutdown()
    }
}
