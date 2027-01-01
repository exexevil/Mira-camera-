package com.example.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.hardware.camera2.CaptureRequest
import android.location.Location
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Rational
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
import androidx.camera.core.UseCase
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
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
import com.example.ai.AIPriority
import com.example.ai.AIScheduler
import com.example.core.AspectRatioOption
import com.example.core.CrashDiagnostics
import com.example.core.ImageExportHelper
import com.example.core.ImageFormatOption
import com.example.core.PermissionsHelper
import com.example.core.SavedImageResult
import com.example.filters.FilterProcessor
import com.example.filters.MiraFilter
import kotlinx.coroutines.CancellationException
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
import kotlin.math.roundToInt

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

    /** Unbind only use cases owned by this engine; ProcessCameraProvider is shared process-wide. */
    private fun unbindOwnedUseCases(provider: ProcessCameraProvider) {
        val useCases = ArrayList<UseCase>(4)
        preview?.let { useCases.add(it) }
        imageCapture?.let { useCases.add(it) }
        videoCapture?.let { useCases.add(it) }
        imageAnalysis?.let { useCases.add(it) }
        if (useCases.isNotEmpty()) {
            runCatching { provider.unbind(*useCases.toTypedArray()) }
                .onFailure { CrashDiagnostics.recordThrowable("CameraUnbind", it) }
        }
        preview = null
        imageCapture = null
        videoCapture = null
        imageAnalysis = null
        camera = null
    }

    suspend fun ensureInitialized(): Boolean = withContext(Dispatchers.Main) {
        if (cameraProvider != null) return@withContext true
        val provider = try {
            suspendCancellableCoroutine<ProcessCameraProvider?> { cont ->
                val future = ProcessCameraProvider.getInstance(context)
                future.addListener({
                    runCatching { future.get() }
                        .onSuccess { if (cont.isActive) cont.resume(it) }
                        .onFailure {
                            CrashDiagnostics.recordThrowable("CameraProvider", it)
                            if (cont.isActive) cont.resume(null)
                        }
                }, mainExecutor)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            CrashDiagnostics.recordThrowable("CameraProvider", t)
            null
        } ?: return@withContext false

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
        isLandscape: Boolean,
        nativeSensorAspectMajor: Float,
        flashMode: FlashModeOption,
        highQuality: Boolean,
        videoQualityLabel: String,
        analyzer: MiraFrameAnalyzer?,
        onCapabilitiesReady: (CameraCapabilities) -> Unit,
        onError: (String) -> Unit,
    ) {
        val provider = cameraProvider ?: return
        unbindOwnedUseCases(provider)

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
        val captureResSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(ratioStrategy)
            .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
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
            .setResolutionSelector(captureResSelector)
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
            val nativeWidthOverHeight = if (isLandscape) {
                nativeSensorAspectMajor.coerceAtLeast(1f)
            } else {
                1f / nativeSensorAspectMajor.coerceAtLeast(1f)
            }
            val resolvedRatio = CoordinateMapper.resolveViewportRatio(
                optionRatio = aspectRatio.ratioValue,
                isLandscape = isLandscape,
                nativeWidthOverHeight = nativeWidthOverHeight,
            )
            val vpWidth = (resolvedRatio * 1000f).roundToInt().coerceAtLeast(100)
            val viewPort = ViewPort.Builder(Rational(vpWidth, 1000), rotation)
                .setScaleType(ViewPort.FILL_CENTER)
                .build()

            val groupBuilder = UseCaseGroup.Builder()
                .setViewPort(viewPort)
                .addUseCase(previewUseCase)
            if (vidCapture != null) {
                groupBuilder.addUseCase(vidCapture)
            } else {
                groupBuilder.addUseCase(imgCapture)
                if (analysisUseCase != null) {
                    groupBuilder.addUseCase(analysisUseCase)
                }
            }

            val boundCamera = provider.bindToLifecycle(
                lifecycleOwner,
                resolvedSelector,
                groupBuilder.build(),
            )
            camera = boundCamera
            applyFlashMode(flashMode)
            val caps = CameraCapabilityInspector.inspect(
                context = context,
                cameraInfo = boundCamera.cameraInfo,
                cameraSelector = baseSelector,
                extensionsManager = extensionsManager,
            )
            if (mode == ShootingMode.VIDEO && caps.supportsVideoStabilization) {
                runCatching {
                    Camera2CameraControl.from(boundCamera.cameraControl).setCaptureRequestOptions(
                        CaptureRequestOptions.Builder()
                            .setCaptureRequestOption(
                                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON,
                            )
                            .build()
                    )
                }
            }
            onCapabilitiesReady(caps)
        } catch (t: Throwable) {
            // Safe fallback without extensions or analysis if vendor driver rejects combination
            CrashDiagnostics.recordThrowable("CameraBind", t)
            runCatching {
                unbindOwnedUseCases(provider)
                val safeCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setResolutionSelector(resSelector)
                    .setTargetRotation(rotation)
                    .setFlashMode(mapFlashMode(flashMode))
                    .build()
                imageCapture = safeCapture
                preview = previewUseCase
                val fallback = provider.bindToLifecycle(
                    lifecycleOwner,
                    baseSelector,
                    previewUseCase,
                    safeCapture,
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
                CrashDiagnostics.recordThrowable("CameraBindFallback", it)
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

    fun meterOnFace(previewView: PreviewView, faceRect: NormalizedFaceRect) {
        val cam = camera ?: return
        if (previewView.width <= 0 || previewView.height <= 0) return
        val cx = (faceRect.centerX * previewView.width).coerceIn(0f, previewView.width.toFloat())
        val cy = (faceRect.centerY * previewView.height).coerceIn(0f, previewView.height.toFloat())
        val point = previewView.meteringPointFactory.createPoint(cx, cy)
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
        ).setAutoCancelDuration(3, TimeUnit.SECONDS).build()
        runCatching { cam.cameraControl.startFocusAndMetering(action) }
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
        captureTimeMillis: Long = System.currentTimeMillis(),
        captureLocation: Location? = null,
        targetAspectRatio: Float = 0f,
    ): Result<SavedImageResult> = withContext(Dispatchers.Main) {
        val capture = imageCapture ?: return@withContext Result.failure(IllegalStateException("Camera not ready"))
        val tempFile = File(context.cacheDir, "mira_raw_$captureTimeMillis.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(tempFile).build()

        val savedTemp = suspendCancellableCoroutine<Boolean> { cont ->
            cont.invokeOnCancellation { tempFile.delete() }
            capture.takePicture(
                outputOptions,
                mainExecutor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        if (cont.isActive) cont.resume(true) else tempFile.delete()
                    }

                    override fun onError(exception: ImageCaptureException) {
                        tempFile.delete()
                        CrashDiagnostics.recordThrowable("ImageCapture", exception)
                        if (cont.isActive) cont.resume(false)
                    }
                }
            )
        }

        if (!savedTemp || !tempFile.exists()) {
            tempFile.delete()
            return@withContext Result.failure(IllegalStateException("Capture failed"))
        }

        AIScheduler.runPrioritized(
            priority = AIPriority.P0_CAPTURE_SAVE,
            taskName = "Save Original Capture",
            dispatcher = Dispatchers.IO,
        ) {
            var decoded: Bitmap? = null
            var oriented: Bitmap? = null
            var cropped: Bitmap? = null
            var filtered: Bitmap? = null
            try {
                val shouldMirror = isFrontCamera && mirrorFront
                val tempUri = Uri.fromFile(tempFile)
                val isUntouchedFilter = filter.id == "natural_pure" || filterIntensity <= 0.01f

                // Preserve the camera JPEG bytes whenever no pixel transformation is required.
                if (isUntouchedFilter && !shouldMirror && format == ImageFormatOption.JPEG && targetAspectRatio <= 0f) {
                    val rawSaved = ImageExportHelper.saveRawJpegFileToMediaStore(
                        context = context,
                        sourceFile = tempFile,
                        relativeFolder = relativeFolder,
                        filePrefix = "MIRA",
                        captureTimeMillis = captureTimeMillis,
                        captureLocation = captureLocation,
                        preserveExif = preserveExif,
                        stripLocation = stripLocation,
                    )
                    return@runPrioritized if (rawSaved != null) {
                        Result.success(rawSaved)
                    } else {
                        Result.failure(IllegalStateException("Could not save to gallery"))
                    }
                }

                // Avoid decoding/re-encoding when the stored JPEG already matches the viewport ratio.
                if (isUntouchedFilter && !shouldMirror && format == ImageFormatOption.JPEG && targetAspectRatio > 0f) {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(tempFile.absolutePath, bounds)
                    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                        val rawRatio = bounds.outWidth.toFloat() / bounds.outHeight.toFloat()
                        if (kotlin.math.abs(rawRatio - targetAspectRatio) < 0.025f ||
                            kotlin.math.abs((1f / rawRatio) - targetAspectRatio) < 0.025f
                        ) {
                            val rawSaved = ImageExportHelper.saveRawJpegFileToMediaStore(
                                context = context,
                                sourceFile = tempFile,
                                relativeFolder = relativeFolder,
                                filePrefix = "MIRA",
                                captureTimeMillis = captureTimeMillis,
                                captureLocation = captureLocation,
                                preserveExif = preserveExif,
                                stripLocation = stripLocation,
                            )
                            if (rawSaved != null) return@runPrioritized Result.success(rawSaved)
                        }
                    }
                }

                val decodedBitmap = ImageExportHelper.decodeSampledBitmap(context, tempUri, maxDimension = 8192)
                    ?: BitmapFactory.decodeFile(tempFile.absolutePath)
                    ?: return@runPrioritized Result.failure(IllegalStateException("Failed to decode image"))
                decoded = decodedBitmap

                val orientedBitmap = if (shouldMirror) {
                    val m = Matrix().apply { postScale(-1f, 1f) }
                    Bitmap.createBitmap(decodedBitmap, 0, 0, decodedBitmap.width, decodedBitmap.height, m, true)
                        .also { if (it !== decodedBitmap) decodedBitmap.recycle() }
                } else {
                    decodedBitmap
                }
                oriented = orientedBitmap

                val croppedBitmap = if (targetAspectRatio > 0f) {
                    ImageExportHelper.cropBitmapToAspectRatio(orientedBitmap, targetAspectRatio)
                        .also { if (it !== orientedBitmap) orientedBitmap.recycle() }
                } else {
                    orientedBitmap
                }
                cropped = croppedBitmap

                val filteredBitmap = FilterProcessor.applyFilter(croppedBitmap, filter, filterIntensity)
                filtered = filteredBitmap
                val savedResult = ImageExportHelper.saveBitmapToMediaStore(
                    context = context,
                    bitmap = filteredBitmap,
                    format = format,
                    quality = jpegQuality,
                    relativeFolder = relativeFolder,
                    filePrefix = "MIRA",
                    captureTimeMillis = captureTimeMillis,
                    captureLocation = captureLocation,
                    sourceUriForExif = tempUri,
                    preserveExif = preserveExif,
                    stripLocation = stripLocation,
                )

                if (savedResult != null) {
                    Result.success(savedResult)
                } else {
                    Result.failure(IllegalStateException("Could not save to gallery"))
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                CrashDiagnostics.recordThrowable("CaptureSave", t)
                Result.failure(t)
            } finally {
                // Recycle each distinct bitmap exactly once, including partial transformations
                // that fail before the normal save path has finished.
                filtered?.takeIf { it !== cropped && it !== oriented && it !== decoded && !it.isRecycled }?.recycle()
                cropped?.takeIf { it !== oriented && it !== decoded && !it.isRecycled }?.recycle()
                oriented?.takeIf { it !== decoded && !it.isRecycled }?.recycle()
                decoded?.takeIf { !it.isRecycled }?.recycle()
                tempFile.delete()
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
        val fileName = "MIRA_$stamp.mp4"
        val safeFolder = ImageExportHelper.normalizeRelativeFolder(relativeFolder)
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, safeFolder)
            } else {
                val dir = ImageExportHelper.resolveLegacyPublicDirectory(safeFolder)
                if (!dir.exists()) dir.mkdirs()
                @Suppress("DEPRECATION")
                put(MediaStore.Video.Media.DATA, File(dir, fileName).absolutePath)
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
            activeRecording = null
            imageAnalysis?.clearAnalyzer()
            cameraProvider?.let(::unbindOwnedUseCases)
        }
        analysisExecutor.shutdown()
    }
}
