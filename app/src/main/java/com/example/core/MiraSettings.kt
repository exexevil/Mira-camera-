package com.example.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ai.AIPerformanceMode
import com.example.ai.AIProcessingQuality
import com.example.ai.AIProcessingSettings
import com.example.ai.AIStrengthMode
import com.example.ai.BlurPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.miraDataStore: DataStore<Preferences> by preferencesDataStore(name = "mira_camera_settings")

enum class GridOverlayType(val label: String) {
    NONE("Off"),
    RULE_OF_THIRDS("3×3"),
    SQUARE("Square"),
    GOLDEN_RATIO("Golden"),
}

enum class AspectRatioOption(val label: String, val ratioValue: Float) {
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_1_1("1:1", 1f),
    RATIO_FULL("Full", 0f),
}

enum class ImageFormatOption(val label: String, val mimeType: String, val extension: String) {
    JPEG("JPEG", "image/jpeg", "jpg"),
    HEIF("HEIF", "image/heif", "heif"),
    RAW_JPEG("RAW+JPEG", "image/jpeg", "jpg"),
    PNG("PNG", "image/png", "png"),
}

enum class VolumeKeyAction(val label: String) {
    SHUTTER("Shutter"),
    ZOOM("Zoom"),
    VOLUME("System"),
}

enum class GalleryLayoutMode(val label: String) {
    GRID("Grid"),
    MASONRY("Masonry"),
}

data class MiraSettings(
    // Camera
    val defaultMode: String = "PHOTO",
    val defaultFilterId: String = "natural_pure",
    val defaultFilterIntensity: Float = 0.85f,
    val aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_4_3,
    val jpegQuality: Int = 100,
    val imageFormat: ImageFormatOption = ImageFormatOption.JPEG,
    val videoQualityLabel: String = "FHD",
    val timerSeconds: Int = 0,
    val mirrorFrontCamera: Boolean = true,
    val saveLocationFolder: String = "DCIM/MIRA",
    val highQualityCapture: Boolean = true,
    // Overlays & Vision
    val gridOverlay: GridOverlayType = GridOverlayType.RULE_OF_THIRDS,
    val faceTrackingEnabled: Boolean = true,
    val facePriorityFocus: Boolean = false,
    val showHistogram: Boolean = false,
    val showFocusPeaking: Boolean = false,
    val showZebraStripes: Boolean = false,
    val showHorizonLevel: Boolean = true,
    val autoLevelAssist: Boolean = true,
    // Metadata & Privacy
    val savePhotoLocation: Boolean = false,
    val preserveExif: Boolean = true,
    val stripLocationOnExport: Boolean = false,
    // Controls & Gestures
    val volumeKeyAction: VolumeKeyAction = VolumeKeyAction.SHUTTER,
    val enableAdvancedGestures: Boolean = true,
    val enableHaptics: Boolean = true,
    val enableAnimations: Boolean = true,
    val enableDoubleTapZoomReset: Boolean = true,
    val enableSwipeModeSwitch: Boolean = true,
    val enableHoldBurst: Boolean = true,
    // Gallery & Editor
    val galleryLayout: GalleryLayoutMode = GalleryLayoutMode.GRID,
    val galleryColumns: Int = 3,
    val galleryDefaultSort: String = "NEWEST",
    val galleryAutoPlayVideos: Boolean = true,
    val autoShowComparisonInViewer: Boolean = true,
    val galleryEnableBackgroundIndex: Boolean = true,
    val editorDefaultExportScale: Int = 100,
    // Document Scanner & PDF (100% Offline)
    val docAutoCapture: Boolean = false,
    val docPageDetection: Boolean = true,
    val docDefaultFilter: String = "MAGIC_COLOR",
    val docPdfPageSize: String = "A4",
    val docSaveFolder: String = "Documents/MIRA",
    // MIRA Smart AI (100% On-Device Offline)
    val aiMasterMode: AIStrengthMode = AIStrengthMode.NATURAL,
    val aiPerformanceMode: AIPerformanceMode = AIPerformanceMode.AUTO,
    val aiAutoLighting: Boolean = true,
    val aiSceneRecognition: Boolean = true,
    val aiFaceEnhancement: Boolean = true,
    val aiBlemishCleanup: Boolean = false,
    val aiSmartBackgroundBlur: Boolean = true,
    val aiBlurPreset: BlurPreset = BlurPreset.NATURAL,
    val aiNatureEnhancement: Boolean = true,
    val aiArchitectureEnhancement: Boolean = true,
    val aiLowLightEnhancement: Boolean = true,
    val aiProcessingQuality: AIProcessingQuality = AIProcessingQuality.BALANCED,
    val aiBatterySaving: Boolean = false,
    val autoUseAiAsFinal: Boolean = true,
    // Google Photos Direct Upload (consent & non-secret preferences only; NO tokens stored)
    val googlePhotosAutoUpload: Boolean = false,
    val googlePhotosUploadFinalOnly: Boolean = true,
    val googlePhotosAlsoUploadOriginal: Boolean = false,
    val googlePhotosWifiOnly: Boolean = true,
    val googlePhotosChargingOnly: Boolean = false,
    val googlePhotosAccountConnected: Boolean = false,
    // Favourites
    val favouriteFilterIds: Set<String> = setOf("film_portra", "cine_teal", "bw_silver", "warm_golden"),
) {
    fun toAIProcessingSettings(): AIProcessingSettings = AIProcessingSettings(
        masterMode = aiMasterMode,
        autoLighting = aiAutoLighting,
        sceneRecognition = aiSceneRecognition,
        faceEnhancement = aiFaceEnhancement,
        blemishCleanup = aiBlemishCleanup,
        preserveNaturalMarks = 0.72f,
        smartBackgroundBlur = aiSmartBackgroundBlur,
        blurPreset = aiBlurPreset,
        natureEnhancement = aiNatureEnhancement,
        architectureEnhancement = aiArchitectureEnhancement,
        lowLightEnhancement = aiLowLightEnhancement,
        processingQuality = aiProcessingQuality,
        batterySavingMode = aiBatterySaving,
    )
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val DEFAULT_MODE = stringPreferencesKey("default_mode")
        val DEFAULT_FILTER_ID = stringPreferencesKey("default_filter_id")
        val DEFAULT_FILTER_INTENSITY = floatPreferencesKey("default_filter_intensity")
        val ASPECT_RATIO = stringPreferencesKey("aspect_ratio")
        val JPEG_QUALITY = intPreferencesKey("jpeg_quality")
        val IMAGE_FORMAT = stringPreferencesKey("image_format")
        val VIDEO_QUALITY = stringPreferencesKey("video_quality")
        val TIMER_SECONDS = intPreferencesKey("timer_seconds")
        val MIRROR_FRONT = booleanPreferencesKey("mirror_front")
        val SAVE_FOLDER = stringPreferencesKey("save_folder")
        val HIGH_QUALITY = booleanPreferencesKey("high_quality")

        val GRID_OVERLAY = stringPreferencesKey("grid_overlay")
        val FACE_TRACKING = booleanPreferencesKey("face_tracking_enabled")
        val FACE_PRIORITY_FOCUS = booleanPreferencesKey("face_priority_focus")
        val SHOW_HISTOGRAM = booleanPreferencesKey("show_histogram")
        val SHOW_FOCUS_PEAKING = booleanPreferencesKey("show_focus_peaking")
        val SHOW_ZEBRA = booleanPreferencesKey("show_zebra")
        val SHOW_HORIZON = booleanPreferencesKey("show_horizon")
        val AUTO_LEVEL = booleanPreferencesKey("auto_level")

        val SAVE_PHOTO_LOCATION = booleanPreferencesKey("save_photo_location")
        val PRESERVE_EXIF = booleanPreferencesKey("preserve_exif")
        val STRIP_LOCATION = booleanPreferencesKey("strip_location")

        val VOLUME_KEY_ACTION = stringPreferencesKey("volume_key_action")
        val ADVANCED_GESTURES = booleanPreferencesKey("advanced_gestures")
        val HAPTICS = booleanPreferencesKey("haptics")
        val ANIMATIONS = booleanPreferencesKey("animations")
        val DOUBLE_TAP_ZOOM = booleanPreferencesKey("double_tap_zoom")
        val SWIPE_MODE = booleanPreferencesKey("swipe_mode")
        val HOLD_BURST = booleanPreferencesKey("hold_burst")

        val GALLERY_LAYOUT = stringPreferencesKey("gallery_layout")
        val GALLERY_COLUMNS = intPreferencesKey("gallery_columns")
        val GALLERY_DEFAULT_SORT = stringPreferencesKey("gallery_default_sort")
        val GALLERY_AUTO_PLAY_VIDEOS = booleanPreferencesKey("gallery_auto_play_videos")
        val AUTO_SHOW_COMPARISON = booleanPreferencesKey("auto_show_comparison_in_viewer")
        val GALLERY_BG_INDEX = booleanPreferencesKey("gallery_background_index")
        val EDITOR_EXPORT_SCALE = intPreferencesKey("editor_export_scale")
        val DOC_AUTO_CAPTURE = booleanPreferencesKey("doc_auto_capture")
        val DOC_PAGE_DETECTION = booleanPreferencesKey("doc_page_detection")
        val DOC_DEFAULT_FILTER = stringPreferencesKey("doc_default_filter")
        val DOC_PDF_PAGE_SIZE = stringPreferencesKey("doc_pdf_page_size")
        val DOC_SAVE_FOLDER = stringPreferencesKey("doc_save_folder")
        val AI_MASTER_MODE = stringPreferencesKey("ai_master_mode")
        val AI_PERFORMANCE_MODE = stringPreferencesKey("ai_performance_mode")
        val AI_AUTO_LIGHTING = booleanPreferencesKey("ai_auto_lighting")
        val AI_SCENE_RECOGNITION = booleanPreferencesKey("ai_scene_recognition")
        val AI_FACE_ENHANCEMENT = booleanPreferencesKey("ai_face_enhancement")
        val AI_BLEMISH_CLEANUP = booleanPreferencesKey("ai_blemish_cleanup")
        val AI_SMART_BLUR = booleanPreferencesKey("ai_smart_blur")
        val AI_BLUR_PRESET = stringPreferencesKey("ai_blur_preset")
        val AI_NATURE_ENH = booleanPreferencesKey("ai_nature_enh")
        val AI_ARCH_ENH = booleanPreferencesKey("ai_arch_enh")
        val AI_LOW_LIGHT_ENH = booleanPreferencesKey("ai_low_light_enh")
        val AI_QUALITY = stringPreferencesKey("ai_quality")
        val AI_BATTERY_SAVING = booleanPreferencesKey("ai_battery_saving")
        val AUTO_USE_AI_AS_FINAL = booleanPreferencesKey("auto_use_ai_as_final")
        val GPHOTOS_AUTO_UPLOAD = booleanPreferencesKey("gphotos_auto_upload")
        val GPHOTOS_UPLOAD_FINAL_ONLY = booleanPreferencesKey("gphotos_upload_final_only")
        val GPHOTOS_ALSO_UPLOAD_ORIGINAL = booleanPreferencesKey("gphotos_also_upload_original")
        val GPHOTOS_WIFI_ONLY = booleanPreferencesKey("gphotos_wifi_only")
        val GPHOTOS_CHARGING_ONLY = booleanPreferencesKey("gphotos_charging_only")
        val GPHOTOS_ACCOUNT_CONNECTED = booleanPreferencesKey("gphotos_account_connected")
        val FAVOURITE_FILTERS = stringSetPreferencesKey("favourite_filters")
    }

    val settingsFlow: Flow<MiraSettings> = context.miraDataStore.data.map { p -> readFromPreferences(p) }

    suspend fun update(block: (MiraSettings) -> MiraSettings) {
        context.miraDataStore.edit { p ->
            val updated = block(readFromPreferences(p))
            p[Keys.DEFAULT_MODE] = updated.defaultMode
            p[Keys.DEFAULT_FILTER_ID] = updated.defaultFilterId
            p[Keys.DEFAULT_FILTER_INTENSITY] = updated.defaultFilterIntensity
            p[Keys.ASPECT_RATIO] = updated.aspectRatio.name
            p[Keys.JPEG_QUALITY] = updated.jpegQuality
            p[Keys.IMAGE_FORMAT] = updated.imageFormat.name
            p[Keys.VIDEO_QUALITY] = updated.videoQualityLabel
            p[Keys.TIMER_SECONDS] = updated.timerSeconds
            p[Keys.MIRROR_FRONT] = updated.mirrorFrontCamera
            p[Keys.SAVE_FOLDER] = updated.saveLocationFolder
            p[Keys.HIGH_QUALITY] = updated.highQualityCapture
            p[Keys.GRID_OVERLAY] = updated.gridOverlay.name
            p[Keys.FACE_TRACKING] = updated.faceTrackingEnabled
            p[Keys.FACE_PRIORITY_FOCUS] = updated.facePriorityFocus
            p[Keys.SHOW_HISTOGRAM] = updated.showHistogram
            p[Keys.SHOW_FOCUS_PEAKING] = updated.showFocusPeaking
            p[Keys.SHOW_ZEBRA] = updated.showZebraStripes
            p[Keys.SHOW_HORIZON] = updated.showHorizonLevel
            p[Keys.AUTO_LEVEL] = updated.autoLevelAssist
            p[Keys.SAVE_PHOTO_LOCATION] = updated.savePhotoLocation
            p[Keys.PRESERVE_EXIF] = updated.preserveExif
            p[Keys.STRIP_LOCATION] = updated.stripLocationOnExport
            p[Keys.VOLUME_KEY_ACTION] = updated.volumeKeyAction.name
            p[Keys.ADVANCED_GESTURES] = updated.enableAdvancedGestures
            p[Keys.HAPTICS] = updated.enableHaptics
            p[Keys.ANIMATIONS] = updated.enableAnimations
            p[Keys.DOUBLE_TAP_ZOOM] = updated.enableDoubleTapZoomReset
            p[Keys.SWIPE_MODE] = updated.enableSwipeModeSwitch
            p[Keys.HOLD_BURST] = updated.enableHoldBurst
            p[Keys.GALLERY_LAYOUT] = updated.galleryLayout.name
            p[Keys.GALLERY_COLUMNS] = updated.galleryColumns
            p[Keys.GALLERY_DEFAULT_SORT] = updated.galleryDefaultSort
            p[Keys.GALLERY_AUTO_PLAY_VIDEOS] = updated.galleryAutoPlayVideos
            p[Keys.AUTO_SHOW_COMPARISON] = updated.autoShowComparisonInViewer
            p[Keys.GALLERY_BG_INDEX] = updated.galleryEnableBackgroundIndex
            p[Keys.EDITOR_EXPORT_SCALE] = updated.editorDefaultExportScale
            p[Keys.DOC_AUTO_CAPTURE] = updated.docAutoCapture
            p[Keys.DOC_PAGE_DETECTION] = updated.docPageDetection
            p[Keys.DOC_DEFAULT_FILTER] = updated.docDefaultFilter
            p[Keys.DOC_PDF_PAGE_SIZE] = updated.docPdfPageSize
            p[Keys.DOC_SAVE_FOLDER] = updated.docSaveFolder
            p[Keys.AI_MASTER_MODE] = updated.aiMasterMode.name
            p[Keys.AI_PERFORMANCE_MODE] = updated.aiPerformanceMode.name
            p[Keys.AI_AUTO_LIGHTING] = updated.aiAutoLighting
            p[Keys.AI_SCENE_RECOGNITION] = updated.aiSceneRecognition
            p[Keys.AI_FACE_ENHANCEMENT] = updated.aiFaceEnhancement
            p[Keys.AI_BLEMISH_CLEANUP] = updated.aiBlemishCleanup
            p[Keys.AI_SMART_BLUR] = updated.aiSmartBackgroundBlur
            p[Keys.AI_BLUR_PRESET] = updated.aiBlurPreset.name
            p[Keys.AI_NATURE_ENH] = updated.aiNatureEnhancement
            p[Keys.AI_ARCH_ENH] = updated.aiArchitectureEnhancement
            p[Keys.AI_LOW_LIGHT_ENH] = updated.aiLowLightEnhancement
            p[Keys.AI_QUALITY] = updated.aiProcessingQuality.name
            p[Keys.AI_BATTERY_SAVING] = updated.aiBatterySaving
            p[Keys.AUTO_USE_AI_AS_FINAL] = updated.autoUseAiAsFinal
            p[Keys.GPHOTOS_AUTO_UPLOAD] = updated.googlePhotosAutoUpload
            p[Keys.GPHOTOS_UPLOAD_FINAL_ONLY] = updated.googlePhotosUploadFinalOnly
            p[Keys.GPHOTOS_ALSO_UPLOAD_ORIGINAL] = updated.googlePhotosAlsoUploadOriginal
            p[Keys.GPHOTOS_WIFI_ONLY] = updated.googlePhotosWifiOnly
            p[Keys.GPHOTOS_CHARGING_ONLY] = updated.googlePhotosChargingOnly
            p[Keys.GPHOTOS_ACCOUNT_CONNECTED] = updated.googlePhotosAccountConnected
            p[Keys.FAVOURITE_FILTERS] = updated.favouriteFilterIds
        }
    }

    suspend fun toggleFavouriteFilter(filterId: String) {
        update { s ->
            val next = s.favouriteFilterIds.toMutableSet()
            if (!next.add(filterId)) next.remove(filterId)
            s.copy(favouriteFilterIds = next)
        }
    }

    private fun readFromPreferences(p: Preferences): MiraSettings = MiraSettings(
        defaultMode = p[Keys.DEFAULT_MODE] ?: "PHOTO",
        defaultFilterId = p[Keys.DEFAULT_FILTER_ID] ?: "natural_pure",
        defaultFilterIntensity = p[Keys.DEFAULT_FILTER_INTENSITY] ?: 0.85f,
        aspectRatio = enumOrDefault(p[Keys.ASPECT_RATIO], AspectRatioOption.RATIO_4_3),
        jpegQuality = (p[Keys.JPEG_QUALITY] ?: 100).coerceIn(50, 100),
        imageFormat = enumOrDefault(p[Keys.IMAGE_FORMAT], ImageFormatOption.JPEG),
        videoQualityLabel = p[Keys.VIDEO_QUALITY] ?: "FHD",
        timerSeconds = p[Keys.TIMER_SECONDS] ?: 0,
        mirrorFrontCamera = p[Keys.MIRROR_FRONT] ?: true,
        saveLocationFolder = p[Keys.SAVE_FOLDER] ?: "DCIM/MIRA",
        highQualityCapture = p[Keys.HIGH_QUALITY] ?: true,
        gridOverlay = enumOrDefault(p[Keys.GRID_OVERLAY], GridOverlayType.RULE_OF_THIRDS),
        faceTrackingEnabled = p[Keys.FACE_TRACKING] ?: true,
        facePriorityFocus = p[Keys.FACE_PRIORITY_FOCUS] ?: false,
        showHistogram = p[Keys.SHOW_HISTOGRAM] ?: false,
        showFocusPeaking = p[Keys.SHOW_FOCUS_PEAKING] ?: false,
        showZebraStripes = p[Keys.SHOW_ZEBRA] ?: false,
        showHorizonLevel = p[Keys.SHOW_HORIZON] ?: true,
        autoLevelAssist = p[Keys.AUTO_LEVEL] ?: true,
        savePhotoLocation = p[Keys.SAVE_PHOTO_LOCATION] ?: false,
        preserveExif = p[Keys.PRESERVE_EXIF] ?: true,
        stripLocationOnExport = p[Keys.STRIP_LOCATION] ?: false,
        volumeKeyAction = enumOrDefault(p[Keys.VOLUME_KEY_ACTION], VolumeKeyAction.SHUTTER),
        enableAdvancedGestures = p[Keys.ADVANCED_GESTURES] ?: true,
        enableHaptics = p[Keys.HAPTICS] ?: true,
        enableAnimations = p[Keys.ANIMATIONS] ?: true,
        enableDoubleTapZoomReset = p[Keys.DOUBLE_TAP_ZOOM] ?: true,
        enableSwipeModeSwitch = p[Keys.SWIPE_MODE] ?: true,
        enableHoldBurst = p[Keys.HOLD_BURST] ?: true,
        galleryLayout = enumOrDefault(p[Keys.GALLERY_LAYOUT], GalleryLayoutMode.GRID),
        galleryColumns = (p[Keys.GALLERY_COLUMNS] ?: 3).coerceIn(2, 5),
        galleryDefaultSort = p[Keys.GALLERY_DEFAULT_SORT] ?: "NEWEST",
        galleryAutoPlayVideos = p[Keys.GALLERY_AUTO_PLAY_VIDEOS] ?: true,
        autoShowComparisonInViewer = p[Keys.AUTO_SHOW_COMPARISON] ?: true,
        galleryEnableBackgroundIndex = p[Keys.GALLERY_BG_INDEX] ?: true,
        editorDefaultExportScale = (p[Keys.EDITOR_EXPORT_SCALE] ?: 100).coerceIn(25, 100),
        docAutoCapture = p[Keys.DOC_AUTO_CAPTURE] ?: false,
        docPageDetection = p[Keys.DOC_PAGE_DETECTION] ?: true,
        docDefaultFilter = p[Keys.DOC_DEFAULT_FILTER] ?: "MAGIC_COLOR",
        docPdfPageSize = p[Keys.DOC_PDF_PAGE_SIZE] ?: "A4",
        docSaveFolder = p[Keys.DOC_SAVE_FOLDER] ?: "Documents/MIRA",
        aiMasterMode = enumOrDefault(p[Keys.AI_MASTER_MODE], AIStrengthMode.NATURAL),
        aiPerformanceMode = enumOrDefault(p[Keys.AI_PERFORMANCE_MODE], AIPerformanceMode.AUTO),
        aiAutoLighting = p[Keys.AI_AUTO_LIGHTING] ?: true,
        aiSceneRecognition = p[Keys.AI_SCENE_RECOGNITION] ?: true,
        aiFaceEnhancement = p[Keys.AI_FACE_ENHANCEMENT] ?: true,
        aiBlemishCleanup = p[Keys.AI_BLEMISH_CLEANUP] ?: false,
        aiSmartBackgroundBlur = p[Keys.AI_SMART_BLUR] ?: true,
        aiBlurPreset = enumOrDefault(p[Keys.AI_BLUR_PRESET], BlurPreset.NATURAL),
        aiNatureEnhancement = p[Keys.AI_NATURE_ENH] ?: true,
        aiArchitectureEnhancement = p[Keys.AI_ARCH_ENH] ?: true,
        aiLowLightEnhancement = p[Keys.AI_LOW_LIGHT_ENH] ?: true,
        aiProcessingQuality = enumOrDefault(p[Keys.AI_QUALITY], AIProcessingQuality.BALANCED),
        aiBatterySaving = p[Keys.AI_BATTERY_SAVING] ?: false,
        autoUseAiAsFinal = p[Keys.AUTO_USE_AI_AS_FINAL] ?: true,
        googlePhotosAutoUpload = p[Keys.GPHOTOS_AUTO_UPLOAD] ?: false,
        googlePhotosUploadFinalOnly = p[Keys.GPHOTOS_UPLOAD_FINAL_ONLY] ?: true,
        googlePhotosAlsoUploadOriginal = p[Keys.GPHOTOS_ALSO_UPLOAD_ORIGINAL] ?: false,
        googlePhotosWifiOnly = p[Keys.GPHOTOS_WIFI_ONLY] ?: true,
        googlePhotosChargingOnly = p[Keys.GPHOTOS_CHARGING_ONLY] ?: false,
        googlePhotosAccountConnected = p[Keys.GPHOTOS_ACCOUNT_CONNECTED] ?: false,
        favouriteFilterIds = p[Keys.FAVOURITE_FILTERS]
            ?: setOf("film_portra", "cine_teal", "bw_silver", "warm_golden"),
    )

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }
}
