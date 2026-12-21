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
    val jpegQuality: Int = 92,
    val imageFormat: ImageFormatOption = ImageFormatOption.JPEG,
    val videoQualityLabel: String = "FHD",
    val timerSeconds: Int = 0,
    val mirrorFrontCamera: Boolean = true,
    val saveLocationFolder: String = "DCIM/MIRA",
    val highQualityCapture: Boolean = true,
    // Overlays
    val gridOverlay: GridOverlayType = GridOverlayType.RULE_OF_THIRDS,
    val showHistogram: Boolean = false,
    val showFocusPeaking: Boolean = false,
    val showZebraStripes: Boolean = false,
    val showHorizonLevel: Boolean = true,
    val autoLevelAssist: Boolean = true,
    val showAspectGuide: Boolean = false,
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
    val editorDefaultExportScale: Int = 100,
    val preserveExif: Boolean = true,
    val stripLocationOnExport: Boolean = false,
    // Favourites
    val favouriteFilterIds: Set<String> = setOf("film_portra", "cine_teal", "bw_silver", "warm_golden"),
)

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
        val SHOW_HISTOGRAM = booleanPreferencesKey("show_histogram")
        val SHOW_FOCUS_PEAKING = booleanPreferencesKey("show_focus_peaking")
        val SHOW_ZEBRA = booleanPreferencesKey("show_zebra")
        val SHOW_HORIZON = booleanPreferencesKey("show_horizon")
        val AUTO_LEVEL = booleanPreferencesKey("auto_level")
        val SHOW_ASPECT_GUIDE = booleanPreferencesKey("show_aspect_guide")

        val VOLUME_KEY_ACTION = stringPreferencesKey("volume_key_action")
        val ADVANCED_GESTURES = booleanPreferencesKey("advanced_gestures")
        val HAPTICS = booleanPreferencesKey("haptics")
        val ANIMATIONS = booleanPreferencesKey("animations")
        val DOUBLE_TAP_ZOOM = booleanPreferencesKey("double_tap_zoom")
        val SWIPE_MODE = booleanPreferencesKey("swipe_mode")
        val HOLD_BURST = booleanPreferencesKey("hold_burst")

        val GALLERY_LAYOUT = stringPreferencesKey("gallery_layout")
        val GALLERY_COLUMNS = intPreferencesKey("gallery_columns")
        val EDITOR_EXPORT_SCALE = intPreferencesKey("editor_export_scale")
        val PRESERVE_EXIF = booleanPreferencesKey("preserve_exif")
        val STRIP_LOCATION = booleanPreferencesKey("strip_location")
        val FAVOURITE_FILTERS = stringSetPreferencesKey("favourite_filters")
    }

    val settingsFlow: Flow<MiraSettings> = context.miraDataStore.data.map { p ->
        MiraSettings(
            defaultMode = p[Keys.DEFAULT_MODE] ?: "PHOTO",
            defaultFilterId = p[Keys.DEFAULT_FILTER_ID] ?: "natural_pure",
            defaultFilterIntensity = p[Keys.DEFAULT_FILTER_INTENSITY] ?: 0.85f,
            aspectRatio = enumOrDefault(p[Keys.ASPECT_RATIO], AspectRatioOption.RATIO_4_3),
            jpegQuality = (p[Keys.JPEG_QUALITY] ?: 92).coerceIn(50, 100),
            imageFormat = enumOrDefault(p[Keys.IMAGE_FORMAT], ImageFormatOption.JPEG),
            videoQualityLabel = p[Keys.VIDEO_QUALITY] ?: "FHD",
            timerSeconds = p[Keys.TIMER_SECONDS] ?: 0,
            mirrorFrontCamera = p[Keys.MIRROR_FRONT] ?: true,
            saveLocationFolder = p[Keys.SAVE_FOLDER] ?: "DCIM/MIRA",
            highQualityCapture = p[Keys.HIGH_QUALITY] ?: true,
            gridOverlay = enumOrDefault(p[Keys.GRID_OVERLAY], GridOverlayType.RULE_OF_THIRDS),
            showHistogram = p[Keys.SHOW_HISTOGRAM] ?: false,
            showFocusPeaking = p[Keys.SHOW_FOCUS_PEAKING] ?: false,
            showZebraStripes = p[Keys.SHOW_ZEBRA] ?: false,
            showHorizonLevel = p[Keys.SHOW_HORIZON] ?: true,
            autoLevelAssist = p[Keys.AUTO_LEVEL] ?: true,
            showAspectGuide = p[Keys.SHOW_ASPECT_GUIDE] ?: false,
            volumeKeyAction = enumOrDefault(p[Keys.VOLUME_KEY_ACTION], VolumeKeyAction.SHUTTER),
            enableAdvancedGestures = p[Keys.ADVANCED_GESTURES] ?: true,
            enableHaptics = p[Keys.HAPTICS] ?: true,
            enableAnimations = p[Keys.ANIMATIONS] ?: true,
            enableDoubleTapZoomReset = p[Keys.DOUBLE_TAP_ZOOM] ?: true,
            enableSwipeModeSwitch = p[Keys.SWIPE_MODE] ?: true,
            enableHoldBurst = p[Keys.HOLD_BURST] ?: true,
            galleryLayout = enumOrDefault(p[Keys.GALLERY_LAYOUT], GalleryLayoutMode.GRID),
            galleryColumns = (p[Keys.GALLERY_COLUMNS] ?: 3).coerceIn(2, 5),
            editorDefaultExportScale = (p[Keys.EDITOR_EXPORT_SCALE] ?: 100).coerceIn(25, 100),
            preserveExif = p[Keys.PRESERVE_EXIF] ?: true,
            stripLocationOnExport = p[Keys.STRIP_LOCATION] ?: false,
            favouriteFilterIds = p[Keys.FAVOURITE_FILTERS]
                ?: setOf("film_portra", "cine_teal", "bw_silver", "warm_golden"),
        )
    }

    suspend fun update(block: (MiraSettings) -> MiraSettings) {
        context.miraDataStore.edit { p ->
            val current = MiraSettings(
                defaultMode = p[Keys.DEFAULT_MODE] ?: "PHOTO",
                defaultFilterId = p[Keys.DEFAULT_FILTER_ID] ?: "natural_pure",
                defaultFilterIntensity = p[Keys.DEFAULT_FILTER_INTENSITY] ?: 0.85f,
                aspectRatio = enumOrDefault(p[Keys.ASPECT_RATIO], AspectRatioOption.RATIO_4_3),
                jpegQuality = (p[Keys.JPEG_QUALITY] ?: 92).coerceIn(50, 100),
                imageFormat = enumOrDefault(p[Keys.IMAGE_FORMAT], ImageFormatOption.JPEG),
                videoQualityLabel = p[Keys.VIDEO_QUALITY] ?: "FHD",
                timerSeconds = p[Keys.TIMER_SECONDS] ?: 0,
                mirrorFrontCamera = p[Keys.MIRROR_FRONT] ?: true,
                saveLocationFolder = p[Keys.SAVE_FOLDER] ?: "DCIM/MIRA",
                highQualityCapture = p[Keys.HIGH_QUALITY] ?: true,
                gridOverlay = enumOrDefault(p[Keys.GRID_OVERLAY], GridOverlayType.RULE_OF_THIRDS),
                showHistogram = p[Keys.SHOW_HISTOGRAM] ?: false,
                showFocusPeaking = p[Keys.SHOW_FOCUS_PEAKING] ?: false,
                showZebraStripes = p[Keys.SHOW_ZEBRA] ?: false,
                showHorizonLevel = p[Keys.SHOW_HORIZON] ?: true,
                autoLevelAssist = p[Keys.AUTO_LEVEL] ?: true,
                showAspectGuide = p[Keys.SHOW_ASPECT_GUIDE] ?: false,
                volumeKeyAction = enumOrDefault(p[Keys.VOLUME_KEY_ACTION], VolumeKeyAction.SHUTTER),
                enableAdvancedGestures = p[Keys.ADVANCED_GESTURES] ?: true,
                enableHaptics = p[Keys.HAPTICS] ?: true,
                enableAnimations = p[Keys.ANIMATIONS] ?: true,
                enableDoubleTapZoomReset = p[Keys.DOUBLE_TAP_ZOOM] ?: true,
                enableSwipeModeSwitch = p[Keys.SWIPE_MODE] ?: true,
                enableHoldBurst = p[Keys.HOLD_BURST] ?: true,
                galleryLayout = enumOrDefault(p[Keys.GALLERY_LAYOUT], GalleryLayoutMode.GRID),
                galleryColumns = (p[Keys.GALLERY_COLUMNS] ?: 3).coerceIn(2, 5),
                editorDefaultExportScale = (p[Keys.EDITOR_EXPORT_SCALE] ?: 100).coerceIn(25, 100),
                preserveExif = p[Keys.PRESERVE_EXIF] ?: true,
                stripLocationOnExport = p[Keys.STRIP_LOCATION] ?: false,
                favouriteFilterIds = p[Keys.FAVOURITE_FILTERS]
                    ?: setOf("film_portra", "cine_teal", "bw_silver", "warm_golden"),
            )
            val updated = block(current)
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
            p[Keys.SHOW_HISTOGRAM] = updated.showHistogram
            p[Keys.SHOW_FOCUS_PEAKING] = updated.showFocusPeaking
            p[Keys.SHOW_ZEBRA] = updated.showZebraStripes
            p[Keys.SHOW_HORIZON] = updated.showHorizonLevel
            p[Keys.AUTO_LEVEL] = updated.autoLevelAssist
            p[Keys.SHOW_ASPECT_GUIDE] = updated.showAspectGuide
            p[Keys.VOLUME_KEY_ACTION] = updated.volumeKeyAction.name
            p[Keys.ADVANCED_GESTURES] = updated.enableAdvancedGestures
            p[Keys.HAPTICS] = updated.enableHaptics
            p[Keys.ANIMATIONS] = updated.enableAnimations
            p[Keys.DOUBLE_TAP_ZOOM] = updated.enableDoubleTapZoomReset
            p[Keys.SWIPE_MODE] = updated.enableSwipeModeSwitch
            p[Keys.HOLD_BURST] = updated.enableHoldBurst
            p[Keys.GALLERY_LAYOUT] = updated.galleryLayout.name
            p[Keys.GALLERY_COLUMNS] = updated.galleryColumns
            p[Keys.EDITOR_EXPORT_SCALE] = updated.editorDefaultExportScale
            p[Keys.PRESERVE_EXIF] = updated.preserveExif
            p[Keys.STRIP_LOCATION] = updated.stripLocationOnExport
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

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }
}
