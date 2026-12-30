package com.example.camera

import android.app.Application
import android.net.Uri
import androidx.camera.core.CameraSelector
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AIStrengthMode
import com.example.ai.LiveSceneHint
import com.example.ai.PostCaptureAiQueue
import com.example.ai.PostCaptureAiRequest
import com.example.ai.SceneClassifier
import com.example.ai.ThermalAndMemoryMonitor
import com.example.core.AspectRatioOption
import com.example.core.CrashDiagnostics
import com.example.core.GridOverlayType
import com.example.core.ImageExportHelper
import com.example.core.ImageFormatOption
import com.example.core.LocationHelper
import com.example.core.MiraSettings
import com.example.core.PermissionsHelper
import com.example.core.SettingsRepository
import com.example.data.CustomFilterPresetEntity
import com.example.data.MediaRepository
import com.example.data.MiraDatabase
import com.example.data.PhotoVersionType
import com.example.filters.FilterCategory
import com.example.filters.MiraFilter
import com.example.filters.MiraFilterCatalog
import com.example.filters.MiraFilterCatalog.toMiraFilter
import com.example.photos.GooglePhotosUploadRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FocusPointUi(
    val x: Float,
    val y: Float,
    val locked: Boolean,
    val token: Long = System.currentTimeMillis(),
)

data class CameraUiState(
    val isReady: Boolean = false,
    val errorMessage: String? = null,
    val statusToast: String? = null,
    val mode: ShootingMode = ShootingMode.PHOTO,
    val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    val flashMode: FlashModeOption = FlashModeOption.OFF,
    val capabilities: CameraCapabilities = CameraCapabilities(),
    val zoomRatio: Float = 1f,
    val evIndex: Int = 0,
    val timerSeconds: Int = 0,
    val countdownRemaining: Int = 0,
    val aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_4_3,
    val imageFormat: ImageFormatOption = ImageFormatOption.JPEG,
    val videoQualityLabel: String = "FHD",
    // Focus & Exposure
    val focusPoint: FocusPointUi? = null,
    val aeLocked: Boolean = false,
    val afLocked: Boolean = false,
    // Pro Controls
    val showProPanel: Boolean = false,
    val manualIso: Int? = null,
    val manualShutterNs: Long? = null,
    val manualFocusDistance: Float? = null,
    val wbPreset: WhiteBalancePreset = WhiteBalancePreset.AUTO,
    // Filter Engine
    val showFilterDrawer: Boolean = false,
    val selectedCategory: FilterCategory = FilterCategory.ALL,
    val selectedFilterId: String = "natural_pure",
    val filterIntensity: Float = 0.85f,
    val customPresets: List<CustomFilterPresetEntity> = emptyList(),
    // Capture & Video
    val isCapturing: Boolean = false,
    val shutterFlashTick: Long = 0L,
    val burstCount: Int = 0,
    val isRecording: Boolean = false,
    val isRecordingPaused: Boolean = false,
    val recordingElapsedMs: Long = 0L,
    val lastCapturedUri: Uri? = null,
    // Overlays & Telemetry
    val trackedFaces: List<TrackedFaceBox> = emptyList(),
    val telemetry: TelemetryFrame = TelemetryFrame(),
    val liveSceneHint: LiveSceneHint = LiveSceneHint(),
    val isAiProcessingPostCapture: Boolean = false,
    val levelDegrees: Float = 0f,
    val showQuickSettings: Boolean = false,
    // Settings snapshot
    val settings: MiraSettings = MiraSettings(),
) {
    val activeFilter: MiraFilter
        get() = MiraFilterCatalog.byId(selectedFilterId, customPresets)

    val allFilters: List<MiraFilter>
        get() = MiraFilterCatalog.presets + customPresets.map { it.toMiraFilter() }

    val filteredCatalog: List<MiraFilter>
        get() = when (selectedCategory) {
            FilterCategory.ALL -> allFilters
            FilterCategory.FAVOURITES -> allFilters.filter { settings.favouriteFilterIds.contains(it.id) }
            else -> allFilters.filter { it.category == selectedCategory }
        }
}

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    val engine = CameraEngine(application)
    private val settingsRepo = SettingsRepository(application)
    private val mediaRepo = MediaRepository(application)
    private val dao = MiraDatabase.getInstance(application).miraDao()

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null
    private var burstJob: Job? = null
    private var toastJob: Job? = null
    @Volatile
    private var activeViewportRatio: Float = 0f

    init {
        viewModelScope.launch {
            settingsRepo.settingsFlow.collect { s ->
                ThermalAndMemoryMonitor.setUserPerformanceMode(s.aiPerformanceMode)
                ThermalAndMemoryMonitor.pollThermalHeadroomIfDue()
                _uiState.update { curr ->
                    val initApplied = curr.isReady
                    curr.copy(
                        settings = s,
                        aspectRatio = if (!initApplied) s.aspectRatio else curr.aspectRatio,
                        imageFormat = if (!initApplied) s.imageFormat else curr.imageFormat,
                        timerSeconds = if (!initApplied) s.timerSeconds else curr.timerSeconds,
                        selectedFilterId = if (!initApplied) s.defaultFilterId else curr.selectedFilterId,
                        filterIntensity = if (!initApplied) s.defaultFilterIntensity else curr.filterIntensity,
                        videoQualityLabel = if (!initApplied) s.videoQualityLabel else curr.videoQualityLabel,
                    )
                }
            }
        }
        viewModelScope.launch {
            dao.observeCustomPresets().collect { presets ->
                _uiState.update { it.copy(customPresets = presets) }
            }
        }
        PostCaptureAiQueue.ensureStarted(application)
        PostCaptureAiQueue.onTaskCompleted = { _, summary, finalUri, autoFinal ->
            _uiState.update { curr ->
                curr.copy(lastCapturedUri = if (autoFinal) finalUri else curr.lastCapturedUri)
            }
            val suffix = if (autoFinal) " • set as Final" else " (original kept)"
            showToast("AI saved • $summary$suffix")
        }
        viewModelScope.launch {
            PostCaptureAiQueue.snapshot.collect { snap ->
                _uiState.update { it.copy(isAiProcessingPostCapture = snap.isBusy) }
            }
        }
        refreshLastThumbnail()
    }

    fun initializeEngine() {
        viewModelScope.launch {
            val ok = engine.ensureInitialized()
            _uiState.update {
                it.copy(
                    isReady = ok,
                    errorMessage = if (ok) null else "Camera service unavailable on this device."
                )
            }
        }
    }

    fun refreshLastThumbnail() {
        viewModelScope.launch {
            val latest = mediaRepo.loadLatestMedia()
            _uiState.update { it.copy(lastCapturedUri = latest?.uri) }
        }
    }

    fun onCapabilitiesUpdated(caps: CameraCapabilities) {
        _uiState.update { state ->
            val validQuality = if (caps.supportedVideoQualities.contains(state.videoQualityLabel)) {
                state.videoQualityLabel
            } else {
                caps.supportedVideoQualities.firstOrNull() ?: "HD"
            }
            state.copy(
                capabilities = caps,
                videoQualityLabel = validQuality,
                zoomRatio = state.zoomRatio.coerceIn(caps.minZoomRatio, caps.maxZoomRatio),
            )
        }
    }

    fun selectMode(mode: ShootingMode) {
        if (_uiState.value.isRecording) return
        _uiState.update {
            it.copy(
                mode = mode,
                showProPanel = mode == ShootingMode.PRO,
                showFilterDrawer = if (mode == ShootingMode.VIDEO) false else it.showFilterDrawer,
                errorMessage = null,
            )
        }
    }

    fun stepMode(direction: Int) {
        val modes = ShootingMode.entries
        val currentIdx = modes.indexOf(_uiState.value.mode)
        val nextIdx = (currentIdx + direction).coerceIn(0, modes.lastIndex)
        if (nextIdx != currentIdx) {
            selectMode(modes[nextIdx])
        }
    }

    fun toggleLensFacing() {
        if (_uiState.value.isRecording) return
        _uiState.update {
            val next = if (it.lensFacing == CameraSelector.LENS_FACING_BACK) {
                CameraSelector.LENS_FACING_FRONT
            } else {
                CameraSelector.LENS_FACING_BACK
            }
            it.copy(
                lensFacing = next,
                manualIso = null,
                manualShutterNs = null,
                manualFocusDistance = null,
                aeLocked = false,
                afLocked = false,
                zoomRatio = 1f,
            )
        }
    }

    fun cycleFlashMode() {
        val caps = _uiState.value.capabilities
        if (!caps.hasFlash) {
            showToast("Flash unavailable on this lens")
            return
        }
        val order = FlashModeOption.entries
        val next = order[(order.indexOf(_uiState.value.flashMode) + 1) % order.size]
        _uiState.update { it.copy(flashMode = next) }
        engine.applyFlashMode(next)
    }

    fun cycleTimer() {
        val options = listOf(0, 3, 5, 10)
        val idx = options.indexOf(_uiState.value.timerSeconds)
        val next = options[(idx + 1) % options.size]
        _uiState.update { it.copy(timerSeconds = next) }
        showToast(if (next == 0) "Timer Off" else "Timer ${next}s")
    }

    fun cycleAspectRatio() {
        val options = AspectRatioOption.entries
        val next = options[(options.indexOf(_uiState.value.aspectRatio) + 1) % options.size]
        _uiState.update { it.copy(aspectRatio = next) }
        viewModelScope.launch { settingsRepo.update { s -> s.copy(aspectRatio = next) } }
    }

    fun cycleGridOverlay() {
        val options = GridOverlayType.entries
        val current = _uiState.value.settings.gridOverlay
        val next = options[(options.indexOf(current) + 1) % options.size]
        viewModelScope.launch { settingsRepo.update { s -> s.copy(gridOverlay = next) } }
        showToast("Grid: ${next.label}")
    }

    fun setVideoQuality(label: String) {
        _uiState.update { it.copy(videoQualityLabel = label) }
        viewModelScope.launch { settingsRepo.update { s -> s.copy(videoQualityLabel = label) } }
    }

    fun setImageFormat(format: ImageFormatOption) {
        val caps = _uiState.value.capabilities
        if (format == ImageFormatOption.RAW_JPEG && !caps.supportsRaw) {
            showToast("RAW not supported by this sensor")
            return
        }
        if (format == ImageFormatOption.HEIF && !caps.supportsHeif) {
            showToast("HEIF not supported on this device")
            return
        }
        _uiState.update { it.copy(imageFormat = format) }
        viewModelScope.launch { settingsRepo.update { s -> s.copy(imageFormat = format) } }
    }

    fun setZoom(ratio: Float) {
        val caps = _uiState.value.capabilities
        val clamped = ratio.coerceIn(caps.minZoomRatio, caps.maxZoomRatio)
        _uiState.update { it.copy(zoomRatio = clamped) }
        engine.setZoomRatio(clamped)
    }

    fun resetZoom() = setZoom(1f)

    fun setEvIndex(index: Int) {
        val range = _uiState.value.capabilities.evRange ?: return
        val clamped = index.coerceIn(range.lower, range.upper)
        _uiState.update { it.copy(evIndex = clamped) }
        engine.setExposureIndex(clamped)
    }

    fun setFocusPoint(x: Float, y: Float, lock: Boolean) {
        _uiState.update {
            it.copy(
                focusPoint = FocusPointUi(x, y, lock),
                aeLocked = lock,
                afLocked = lock,
            )
        }
    }

    fun clearFocusPoint() {
        _uiState.update { it.copy(focusPoint = null, aeLocked = false, afLocked = false) }
        engine.unlockFocus()
    }

    fun toggleProPanel() = _uiState.update {
        it.copy(showProPanel = !it.showProPanel, showFilterDrawer = false, showQuickSettings = false)
    }

    fun toggleFilterDrawer() = _uiState.update {
        it.copy(showFilterDrawer = !it.showFilterDrawer, showProPanel = false, showQuickSettings = false)
    }

    fun toggleQuickSettings() = _uiState.update {
        it.copy(showQuickSettings = !it.showQuickSettings, showFilterDrawer = false, showProPanel = false)
    }

    fun dismissOverlays() = _uiState.update {
        it.copy(showQuickSettings = false)
    }

    fun selectFilterCategory(category: FilterCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun selectFilter(filter: MiraFilter) {
        _uiState.update {
            it.copy(
                selectedFilterId = filter.id,
                filterIntensity = filter.defaultIntensity,
            )
        }
    }

    fun setFilterIntensity(intensity: Float) {
        _uiState.update { it.copy(filterIntensity = intensity.coerceIn(0f, 1f)) }
    }

    fun toggleFavouriteFilter(filterId: String) {
        viewModelScope.launch { settingsRepo.toggleFavouriteFilter(filterId) }
    }

    fun updateManualIso(iso: Int?) {
        _uiState.update { it.copy(manualIso = iso) }
        pushProControls()
    }

    fun updateManualShutter(ns: Long?) {
        _uiState.update { it.copy(manualShutterNs = ns) }
        pushProControls()
    }

    fun updateManualFocus(distance: Float?) {
        _uiState.update { it.copy(manualFocusDistance = distance) }
        pushProControls()
    }

    fun updateWbPreset(preset: WhiteBalancePreset) {
        _uiState.update { it.copy(wbPreset = preset) }
        pushProControls()
    }

    fun toggleAeLock() {
        _uiState.update { it.copy(aeLocked = !it.aeLocked) }
        pushProControls()
    }

    fun toggleAfLock() {
        _uiState.update { it.copy(afLocked = !it.afLocked) }
        pushProControls()
    }

    fun resetPro() {
        _uiState.update {
            it.copy(
                manualIso = null,
                manualShutterNs = null,
                manualFocusDistance = null,
                wbPreset = WhiteBalancePreset.AUTO,
                aeLocked = false,
                afLocked = false,
                evIndex = 0,
            )
        }
        engine.resetProControls()
        engine.setExposureIndex(0)
        showToast("Pro controls reset to Auto")
    }

    private fun pushProControls() {
        val s = _uiState.value
        engine.applyProControls(
            manualIso = s.manualIso,
            manualShutterNs = s.manualShutterNs,
            manualFocusDistance = s.manualFocusDistance,
            wbPreset = s.wbPreset,
            capabilities = s.capabilities,
            aeLocked = s.aeLocked,
            afLocked = s.afLocked,
        )
    }

    fun toggleHistogram() {
        viewModelScope.launch { settingsRepo.update { it.copy(showHistogram = !it.showHistogram) } }
    }

    fun toggleFocusPeaking() {
        viewModelScope.launch { settingsRepo.update { it.copy(showFocusPeaking = !it.showFocusPeaking) } }
    }

    fun toggleZebraStripes() {
        viewModelScope.launch { settingsRepo.update { it.copy(showZebraStripes = !it.showZebraStripes) } }
    }

    fun toggleHorizonLevel() {
        viewModelScope.launch { settingsRepo.update { it.copy(showHorizonLevel = !it.showHorizonLevel) } }
    }

    fun toggleFaceTracking() {
        val next = !_uiState.value.settings.faceTrackingEnabled
        if (!next) {
            _uiState.update { it.copy(trackedFaces = emptyList()) }
        }
        viewModelScope.launch { settingsRepo.update { it.copy(faceTrackingEnabled = next) } }
        showToast(if (next) "Face tracking enabled" else "Face tracking off")
    }

    fun toggleFacePriorityFocus() {
        val next = !_uiState.value.settings.facePriorityFocus
        viewModelScope.launch { settingsRepo.update { it.copy(facePriorityFocus = next) } }
    }

    fun setSavePhotoLocation(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.update { it.copy(savePhotoLocation = enabled) } }
    }

    fun setActiveViewportRatio(widthOverHeight: Float) {
        if (widthOverHeight > 0f) {
            activeViewportRatio = widthOverHeight
        }
    }

    fun cycleAiMasterMode() {
        val modes = AIStrengthMode.entries
        val current = _uiState.value.settings.aiMasterMode
        val next = modes[(modes.indexOf(current) + 1) % modes.size]
        viewModelScope.launch { settingsRepo.update { it.copy(aiMasterMode = next) } }
        showToast("MIRA AI: ${next.label}")
    }

    fun updateTrackedFaces(faces: List<TrackedFaceBox>) {
        if (faces.isEmpty() && _uiState.value.trackedFaces.isEmpty()) return
        _uiState.update { curr ->
            val hint = SceneClassifier.liveHintFromTelemetry(
                meanLuma = curr.telemetry.meanLuma,
                highlightClipPercent = curr.telemetry.highlightClipPercent,
                faceCount = faces.size,
                sceneRecognitionEnabled = curr.settings.aiMasterMode != AIStrengthMode.OFF && curr.settings.aiSceneRecognition,
            )
            curr.copy(trackedFaces = faces, liveSceneHint = hint)
        }
    }

    fun updateTelemetry(frame: TelemetryFrame) {
        _uiState.update { curr ->
            val hint = SceneClassifier.liveHintFromTelemetry(
                meanLuma = frame.meanLuma,
                highlightClipPercent = frame.highlightClipPercent,
                faceCount = curr.trackedFaces.size,
                sceneRecognitionEnabled = curr.settings.aiMasterMode != AIStrengthMode.OFF && curr.settings.aiSceneRecognition,
            )
            curr.copy(telemetry = frame, liveSceneHint = hint)
        }
    }

    fun updateLevelDegrees(deg: Float) {
        _uiState.update { it.copy(levelDegrees = deg) }
    }

    fun onPrimaryShutterClick() {
        val s = _uiState.value
        if (s.mode == ShootingMode.VIDEO) {
            if (s.isRecording) {
                engine.stopVideoRecording()
            } else {
                engine.startVideoRecording(s.settings.saveLocationFolder) { event ->
                    _uiState.update { curr ->
                        curr.copy(
                            isRecording = event.isRecording,
                            isRecordingPaused = event.isPaused,
                            recordingElapsedMs = event.elapsedMs,
                            lastCapturedUri = event.savedUri ?: curr.lastCapturedUri,
                            errorMessage = event.error,
                        )
                    }
                    event.savedUri?.let { savedVideoUri ->
                        showToast("Video saved to MIRA Gallery")
                        val currentSettings = s.settings
                        if (currentSettings.googlePhotosAutoUpload && currentSettings.googlePhotosAccountConnected) {
                            viewModelScope.launch {
                                runCatching {
                                    val req = GooglePhotosUploadRepository.buildRequestFromUri(
                                        context = getApplication(),
                                        uri = savedVideoUri,
                                        fallbackMimeType = "video/mp4",
                                        fallbackDisplayName = "MIRA_video.mp4",
                                        versionType = PhotoVersionType.ORIGINAL,
                                        userInitiated = false,
                                    )
                                    GooglePhotosUploadRepository.getInstance(getApplication()).enqueueNewCaptureIfEnabled(
                                        context = getApplication(),
                                        settings = currentSettings,
                                        uri = savedVideoUri,
                                        mimeType = req.mimeType,
                                        displayName = req.displayName,
                                        sizeBytes = req.sizeBytes,
                                        captureId = null,
                                        versionType = PhotoVersionType.ORIGINAL,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            return
        }

        if (s.countdownRemaining > 0) {
            timerJob?.cancel()
            _uiState.update { it.copy(countdownRemaining = 0) }
            return
        }

        if (s.timerSeconds > 0) {
            timerJob?.cancel()
            timerJob = viewModelScope.launch {
                for (t in s.timerSeconds downTo 1) {
                    _uiState.update { it.copy(countdownRemaining = t) }
                    delay(1000L)
                }
                _uiState.update { it.copy(countdownRemaining = 0) }
                executeSingleCapture()
            }
        } else {
            executeSingleCapture()
        }
    }

    fun toggleVideoPause() {
        val s = _uiState.value
        if (!s.isRecording) return
        engine.pauseOrResumeVideo(!s.isRecordingPaused)
    }

    fun startBurstCapture() {
        val s = _uiState.value
        if (s.mode == ShootingMode.VIDEO || !s.settings.enableHoldBurst) return
        if (burstJob?.isActive == true) return
        burstJob = viewModelScope.launch {
            var count = 0
            while (count < 10) {
                count++
                _uiState.update { it.copy(burstCount = count) }
                executeSingleCapture(silent = true)
                delay(320L)
            }
            _uiState.update { it.copy(burstCount = 0) }
        }
    }

    fun stopBurstCapture() {
        burstJob?.cancel()
        burstJob = null
        val count = _uiState.value.burstCount
        _uiState.update { it.copy(burstCount = 0) }
        if (count > 0) showToast("Captured $count burst shots")
    }

    private fun executeSingleCapture(silent: Boolean = false) {
        val s = _uiState.value
        if (s.isCapturing) return
        val captureTimeMillis = System.currentTimeMillis()
        _uiState.update { it.copy(isCapturing = true, shutterFlashTick = captureTimeMillis) }
        viewModelScope.launch {
            val captureLocation = if (
                s.settings.savePhotoLocation &&
                PermissionsHelper.hasLocationPermission(getApplication())
            ) {
                LocationHelper.getFreshLocation(getApplication(), timeoutMs = 1200L)
            } else {
                null
            }

            val result = engine.capturePhoto(
                filter = s.activeFilter,
                filterIntensity = s.filterIntensity,
                format = s.imageFormat,
                jpegQuality = s.settings.jpegQuality,
                relativeFolder = s.settings.saveLocationFolder,
                mirrorFront = s.settings.mirrorFrontCamera,
                isFrontCamera = s.lensFacing == CameraSelector.LENS_FACING_FRONT,
                stripLocation = !s.settings.savePhotoLocation,
                preserveExif = s.settings.preserveExif,
                captureTimeMillis = captureTimeMillis,
                captureLocation = captureLocation,
                targetAspectRatio = activeViewportRatio,
            )
            result.onSuccess { saved ->
                _uiState.update { it.copy(isCapturing = false, lastCapturedUri = saved.uri) }
                if (!silent) {
                    val statusSuffix = when {
                        saved.hasVerifiedGps -> " • GPS"
                        s.settings.savePhotoLocation && captureLocation == null -> " • No GPS fix"
                        else -> ""
                    }
                    showToast("Saved • ${s.activeFilter.name}$statusSuffix")
                }

                // Immediately register original capture in Room BEFORE AI runs so it appears safely in Gallery
                val aiSettings = s.settings.toAIProcessingSettings()
                val aiEligible = !silent && aiSettings.masterMode != AIStrengthMode.OFF && s.mode != ShootingMode.VIDEO
                val captureId = PostCaptureAiQueue.registerOriginalCapture(
                    context = getApplication(),
                    originalUri = saved.uri,
                    captureTimeMillis = captureTimeMillis,
                    mimeType = if (s.imageFormat == ImageFormatOption.PNG) "image/png" else "image/jpeg",
                    aiEligible = aiEligible,
                    skipReason = when {
                        silent -> "Burst capture"
                        aiSettings.masterMode == AIStrengthMode.OFF -> "AI mode Off"
                        else -> ""
                    },
                )
                if (aiEligible) {
                    PostCaptureAiQueue.enqueue(
                        context = getApplication(),
                        request = PostCaptureAiRequest(
                            captureId = captureId,
                            originalUri = saved.uri,
                            aiSettings = aiSettings,
                            autoUseAiAsFinal = s.settings.autoUseAiAsFinal,
                            jpegQuality = s.settings.jpegQuality,
                            format = s.imageFormat,
                            relativeFolder = s.settings.saveLocationFolder,
                            preserveExif = s.settings.preserveExif,
                            stripLocation = !s.settings.savePhotoLocation,
                            captureTimeMillis = captureTimeMillis,
                        ),
                    )
                } else if (s.settings.googlePhotosAutoUpload && s.settings.googlePhotosAccountConnected) {
                    val mime = if (s.imageFormat == ImageFormatOption.PNG) "image/png" else "image/jpeg"
                    runCatching {
                        val req = GooglePhotosUploadRepository.buildRequestFromUri(
                            context = getApplication(),
                            uri = saved.uri,
                            fallbackMimeType = mime,
                            captureId = captureId,
                            versionType = PhotoVersionType.ORIGINAL,
                            userInitiated = false,
                        )
                        GooglePhotosUploadRepository.getInstance(getApplication()).enqueueNewCaptureIfEnabled(
                            context = getApplication(),
                            settings = s.settings,
                            uri = saved.uri,
                            mimeType = req.mimeType,
                            displayName = req.displayName,
                            sizeBytes = req.sizeBytes,
                            captureId = captureId,
                            versionType = PhotoVersionType.ORIGINAL,
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCapturing = false,
                        errorMessage = err.localizedMessage ?: "Capture failed"
                    )
                }
            }
        }
    }

    fun clearError() = _uiState.update { it.copy(errorMessage = null) }

    fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(statusToast = message) }
        toastJob = viewModelScope.launch {
            delay(2200L)
            _uiState.update { it.copy(statusToast = null) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        burstJob?.cancel()
        PostCaptureAiQueue.onTaskCompleted = null
        engine.release()
    }
}
