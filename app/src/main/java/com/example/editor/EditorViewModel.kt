package com.example.editor

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AIAnalysisResult
import com.example.ai.AIProcessingQuality
import com.example.ai.BlurPreset
import com.example.ai.MiraAIEngine
import com.example.ai.SceneType
import com.example.core.ImageExportHelper
import com.example.core.ImageFormatOption
import com.example.core.MiraSettings
import com.example.core.SettingsRepository
import com.example.data.CustomFilterPresetEntity
import com.example.data.EditRecipeEntity
import com.example.data.MiraDatabase
import com.example.data.PhotoVersionEntity
import com.example.data.PhotoVersionType
import com.example.filters.MiraFilter
import com.example.filters.MiraFilterCatalog
import com.example.filters.MiraFilterCatalog.toMiraFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class EditorUiState(
    val sourceUri: Uri? = null,
    val isLoading: Boolean = true,
    val isProcessing: Boolean = false,
    val isExporting: Boolean = false,
    val isAnalyzingAi: Boolean = false,
    val aiAnalysis: AIAnalysisResult? = null,
    val originalPreview: Bitmap? = null,
    val renderedPreview: Bitmap? = null,
    val recipe: EditRecipe = EditRecipe(),
    val activeCategory: EditorCategory = EditorCategory.AI,
    val selectedHslChannel: HslChannel = HslChannel.RED,
    val compareOriginal: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val customPresets: List<CustomFilterPresetEntity> = emptyList(),
    val settings: MiraSettings = MiraSettings(),
    val toastMessage: String? = null,
    val lastExportedUri: Uri? = null,
    val linkedVersion: PhotoVersionEntity? = null,
) {
    val allFilters: List<MiraFilter>
        get() = MiraFilterCatalog.presets + customPresets.map { it.toMiraFilter() }
}

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = MiraDatabase.getInstance(application).miraDao()
    private val settingsRepo = SettingsRepository(application)
    private val aiEngine = MiraAIEngine()

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val undoStack = ArrayDeque<EditRecipe>()
    private val redoStack = ArrayDeque<EditRecipe>()
    private var renderJob: Job? = null
    private var analyzeJob: Job? = null

    init {
        viewModelScope.launch {
            settingsRepo.settingsFlow.collect { s ->
                _uiState.update { it.copy(settings = s) }
            }
        }
        viewModelScope.launch {
            dao.observeCustomPresets().collect { list ->
                _uiState.update { it.copy(customPresets = list) }
            }
        }
    }

    fun loadImage(uri: Uri) {
        if (_uiState.value.sourceUri == uri && _uiState.value.originalPreview != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(sourceUri = uri, isLoading = true) }
            val proxy = ImageExportHelper.decodeSampledBitmap(getApplication(), uri, maxDimension = 1280)
            val savedEntity = dao.getEditRecipe(uri.toString())
            val version = dao.findPhotoVersionByAnyUri(uri.toString())
            val initialRecipe = savedEntity?.let { EditRecipe.fromJson(it.recipeJson) } ?: EditRecipe()
            undoStack.clear()
            redoStack.clear()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isAnalyzingAi = proxy != null,
                    aiAnalysis = null,
                    originalPreview = proxy,
                    renderedPreview = proxy,
                    recipe = initialRecipe,
                    linkedVersion = version,
                    canUndo = false,
                    canRedo = false,
                )
            }
            if (proxy != null) {
                runAiAnalysis(proxy, initialRecipe)
            }
            scheduleRender(initialRecipe)
        }
    }

    fun switchVersionSource(type: PhotoVersionType) {
        val version = _uiState.value.linkedVersion ?: return
        val targetStr = when (type) {
            PhotoVersionType.ORIGINAL -> version.originalUri
            PhotoVersionType.AI_EDITED -> version.aiEditedUri ?: return
            PhotoVersionType.EDITED -> version.latestEditedUri ?: return
        }
        val targetUri = Uri.parse(targetStr)
        if (_uiState.value.sourceUri == targetUri) return
        loadImage(targetUri)
        val label = when (type) {
            PhotoVersionType.ORIGINAL -> "Original"
            PhotoVersionType.AI_EDITED -> "AI Edited"
            PhotoVersionType.EDITED -> "Edited Copy"
        }
        showToast("Editing $label")
    }

    private fun runAiAnalysis(bitmap: Bitmap, currentRecipe: EditRecipe) {
        analyzeJob?.cancel()
        analyzeJob = viewModelScope.launch {
            val quality = _uiState.value.settings.toAIProcessingSettings().effectiveQuality()
            val result = aiEngine.analyze(
                source = bitmap,
                quality = quality,
                enableSegmentation = true,
            )
            _uiState.update { curr ->
                val updatedRecipe = curr.recipe.copy(aiDetectedScene = result.sceneType.label)
                curr.copy(
                    isAnalyzingAi = false,
                    aiAnalysis = result,
                    recipe = if (curr.recipe.aiDetectedScene.isBlank()) updatedRecipe else curr.recipe,
                )
            }
            if (currentRecipe.toAIEditorOverrides().hasAnyActive) {
                scheduleRender(_uiState.value.recipe)
            }
        }
    }

    fun selectCategory(category: EditorCategory) {
        _uiState.update { it.copy(activeCategory = category) }
    }

    fun selectHslChannel(channel: HslChannel) {
        _uiState.update { it.copy(selectedHslChannel = channel) }
    }

    fun setCompareOriginal(showOriginal: Boolean) {
        _uiState.update { it.copy(compareOriginal = showOriginal) }
    }

    fun updateRecipe(pushHistory: Boolean = true, transform: (EditRecipe) -> EditRecipe) {
        val current = _uiState.value.recipe
        val next = transform(current)
        if (next == current) return
        if (pushHistory) {
            undoStack.addLast(current)
            if (undoStack.size > 40) undoStack.removeFirst()
            redoStack.clear()
        }
        _uiState.update {
            it.copy(
                recipe = next,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
        scheduleRender(next)
    }

    fun commitUndoSnapshot(previous: EditRecipe) {
        undoStack.addLast(previous)
        if (undoStack.size > 40) undoStack.removeFirst()
        redoStack.clear()
        _uiState.update {
            it.copy(
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(_uiState.value.recipe)
        _uiState.update {
            it.copy(
                recipe = prev,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
        scheduleRender(prev)
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(_uiState.value.recipe)
        _uiState.update {
            it.copy(
                recipe = next,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
        scheduleRender(next)
    }

    fun resetAll() {
        updateRecipe(pushHistory = true) {
            EditRecipe(aiDetectedScene = _uiState.value.aiAnalysis?.sceneType?.label.orEmpty())
        }
        showToast("Adjustments reset")
    }

    // --- One-tap MIRA AI Quick Actions ---
    fun applyAiAutoEnhance() {
        val analysis = _uiState.value.aiAnalysis
        val scene = analysis?.sceneType ?: SceneType.GENERAL
        updateRecipe(pushHistory = true) { r ->
            r.copy(
                aiAutoEnhance = if (r.aiAutoEnhance > 0.1f) 0f else 0.72f,
                aiAutoLight = if (r.aiAutoLight > 0.1f && r.aiAutoEnhance > 0.1f) 0f else 0.65f,
                aiPortraitEnhance = if (analysis?.hasFaces == true) 0.70f else r.aiPortraitEnhance,
                aiNatureEnhance = if (scene == SceneType.NATURE_LANDSCAPE) 0.72f else r.aiNatureEnhance,
                aiArchitectureEnhance = if (scene == SceneType.ARCHITECTURE) 0.70f else r.aiArchitectureEnhance,
            )
        }
        showToast("Applied AI ${scene.label}")
    }

    fun applyAiAutoLight() {
        updateRecipe(pushHistory = true) { it.copy(aiAutoLight = if (it.aiAutoLight > 0.1f) 0f else 0.80f) }
        showToast("Auto Light updated")
    }

    fun applyAiPortrait() {
        val hasFaces = _uiState.value.aiAnalysis?.hasFaces == true
        if (!hasFaces) {
            showToast("No face detected in this photo")
            return
        }
        updateRecipe(pushHistory = true) { it.copy(aiPortraitEnhance = if (it.aiPortraitEnhance > 0.1f) 0f else 0.75f) }
        showToast("Portrait enhancement updated")
    }

    fun applyAiBlemishCleanup() {
        val hasFaces = _uiState.value.aiAnalysis?.hasFaces == true
        if (!hasFaces) {
            showToast("No face detected for blemish cleanup")
            return
        }
        updateRecipe(pushHistory = true) { it.copy(aiBlemishCleanup = if (it.aiBlemishCleanup > 0.1f) 0f else 0.55f) }
        showToast("Natural blemish cleanup updated")
    }

    fun applyAiBlurPreset(preset: BlurPreset) {
        val analysis = _uiState.value.aiAnalysis
        if (preset != BlurPreset.OFF && (analysis == null || !analysis.hasUsableMask)) {
            showToast(analysis?.blurSkipReason ?: "No confident subject mask available")
            return
        }
        updateRecipe(pushHistory = true) {
            it.copy(
                aiBlurPreset = preset,
                aiBlurIntensity = preset.defaultIntensity,
            )
        }
    }

    fun selectAiFace(index: Int) {
        updateRecipe(pushHistory = true) { it.copy(aiSelectedFaceIndex = index) }
    }

    fun applyAiNature() {
        updateRecipe(pushHistory = true) { it.copy(aiNatureEnhance = if (it.aiNatureEnhance > 0.1f) 0f else 0.75f) }
    }

    fun applyAiArchitecture() {
        updateRecipe(pushHistory = true) { it.copy(aiArchitectureEnhance = if (it.aiArchitectureEnhance > 0.1f) 0f else 0.75f) }
    }

    fun applyAiPet() {
        updateRecipe(pushHistory = true) { it.copy(aiPetEnhance = if (it.aiPetEnhance > 0.1f) 0f else 0.75f) }
    }

    fun applyAiLowLight() {
        if (!_uiState.value.settings.aiLowLightEnhancement) {
            showToast("Enable Low-Light Recovery in Smart AI settings to use this manual tool")
            return
        }
        updateRecipe(pushHistory = true) {
            it.copy(aiLowLightRecovery = if (it.aiLowLightRecovery > 0.1f) 0f else 0.78f)
        }
        showToast("Manual Low-Light Recovery updated")
    }

    fun saveCustomPreset(name: String) {
        val r = _uiState.value.recipe
        val trimmed = name.trim().ifBlank { "My Look" }
        viewModelScope.launch {
            dao.saveCustomPreset(
                CustomFilterPresetEntity(
                    id = "custom_${UUID.randomUUID().toString().take(8)}",
                    name = trimmed,
                    category = "ARTISTIC",
                    baseFilterId = r.filterId,
                    intensity = r.filterIntensity,
                    exposure = r.exposure,
                    contrast = (1f + r.contrast * 0.65f).coerceIn(0.6f, 1.6f),
                    saturation = (1f + r.saturation).coerceIn(0f, 2f),
                    temperature = r.temperature,
                    tint = r.tint,
                    fade = r.fade,
                    vignette = r.vignette,
                    grain = r.grain,
                )
            )
            showToast("Saved preset \"$trimmed\"")
        }
    }

    fun exportPhoto(
        scalePercent: Int,
        quality: Int,
        format: ImageFormatOption,
        stripLocation: Boolean,
        shareAfter: Boolean = false,
        setAsFinal: Boolean = true,
    ) {
        val uri = _uiState.value.sourceUri ?: return
        val recipe = _uiState.value.recipe
        val presets = _uiState.value.customPresets
        val folder = _uiState.value.settings.saveLocationFolder
        val preserveExif = _uiState.value.settings.preserveExif
        val linked = _uiState.value.linkedVersion

        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            val (saved, updatedVersion) = withContext(Dispatchers.IO) {
                // Always save non-destructive recipe locally so user can re-edit later
                dao.saveEditRecipe(
                    EditRecipeEntity(
                        mediaUri = uri.toString(),
                        recipeJson = recipe.toJson(),
                    )
                )
                val maxDim = (3600 * (scalePercent.coerceIn(25, 100) / 100f)).toInt().coerceAtLeast(800)
                val fullSrc = ImageExportHelper.decodeSampledBitmap(getApplication(), uri, maxDimension = maxDim)
                    ?: return@withContext null to linked
                val exportAnalysis = if (recipe.toAIEditorOverrides().hasAnyActive) {
                    _uiState.value.aiAnalysis ?: aiEngine.analyze(fullSrc, AIProcessingQuality.BALANCED, enableSegmentation = true)
                } else {
                    null
                }
                val processed = EditorProcessor.render(
                    source = fullSrc,
                    recipe = recipe,
                    customPresets = presets,
                    highQualityEffects = true,
                    aiAnalysis = exportAnalysis,
                    aiEngine = aiEngine,
                )
                val exportedResult = ImageExportHelper.saveBitmapToMediaStore(
                    context = getApplication(),
                    bitmap = processed,
                    format = format,
                    quality = quality,
                    relativeFolder = folder,
                    filePrefix = "MIRA_EDIT",
                    sourceUriForExif = uri,
                    preserveExif = preserveExif,
                    stripLocation = stripLocation,
                )
                if (processed !== fullSrc) processed.recycle()
                fullSrc.recycle()
                val outUri = exportedResult?.uri
                var nextVersion = linked
                if (outUri != null && linked != null) {
                    dao.attachEditedVersion(
                        captureId = linked.captureId,
                        editedUri = outUri.toString(),
                        selectAsFinal = setAsFinal,
                    )
                    nextVersion = dao.getPhotoVersionById(linked.captureId)
                }
                outUri to nextVersion
            }
            _uiState.update {
                it.copy(
                    isExporting = false,
                    lastExportedUri = saved,
                    linkedVersion = updatedVersion,
                    toastMessage = when {
                        saved == null -> "Export failed"
                        updatedVersion != null && setAsFinal -> "Saved & set as Final"
                        else -> "Saved copy to $folder"
                    },
                )
            }
            if (shareAfter && saved != null) {
                ImageExportHelper.shareMedia(getApplication(), saved, isVideo = false)
            }
        }
    }

    private fun scheduleRender(recipe: EditRecipe) {
        val original = _uiState.value.originalPreview ?: return
        renderJob?.cancel()
        renderJob = viewModelScope.launch {
            delay(35L)
            _uiState.update { it.copy(isProcessing = true) }
            val presets = _uiState.value.customPresets
            val analysis = _uiState.value.aiAnalysis
            val rendered = withContext(Dispatchers.Default) {
                EditorProcessor.render(
                    source = original,
                    recipe = recipe,
                    customPresets = presets,
                    highQualityEffects = true,
                    aiAnalysis = analysis,
                    aiEngine = aiEngine,
                )
            }
            _uiState.update { it.copy(renderedPreview = rendered, isProcessing = false) }
        }
    }

    fun showToast(msg: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(toastMessage = msg) }
            delay(2000L)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        renderJob?.cancel()
        analyzeJob?.cancel()
        aiEngine.close()
    }
}
