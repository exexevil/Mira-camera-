package com.example.ai

/**
 * Master strength mode controlling how strongly MIRA's on-device AI
 * computational photography engine adjusts tones, portraits, and scenes.
 */
enum class AIStrengthMode(val label: String, val scale: Float) {
    AUTOMATIC("Automatic", 0.85f),
    NATURAL("Natural", 0.72f),
    SUBTLE("Subtle", 0.45f),
    STRONG("Strong", 1.15f),
    OFF("Off", 0f),
}

/**
 * Natural bokeh background blur intensity presets.
 */
enum class BlurPreset(val label: String, val radiusFraction: Float, val defaultIntensity: Float) {
    OFF("Off", 0f, 0f),
    NATURAL("Natural", 0.018f, 0.55f),
    SUBTLE("Subtle", 0.011f, 0.35f),
    MEDIUM("Medium", 0.026f, 0.72f),
    STRONG("Strong", 0.036f, 0.90f),
}

/**
 * Working resolution and compute budget for low/mid-range Android devices.
 */
enum class AIProcessingQuality(
    val label: String,
    val maxWorkingDimension: Int,
    val inferenceMaxDimension: Int,
    val guidedRadius: Int,
) {
    FAST("Fast", 1280, 320, 4),
    BALANCED("Balanced", 1920, 448, 6),
    HIGH("High", 2560, 560, 8),
}

/**
 * Scene categories recognized by MIRA's hybrid on-device ML + image statistics classifier.
 */
enum class SceneType(val label: String, val shortLabel: String) {
    PORTRAIT("Human Portrait", "PORTRAIT"),
    GROUP_PORTRAIT("Group Portrait", "GROUP"),
    PET_ANIMAL("Pet / Animal", "PET"),
    NATURE_LANDSCAPE("Nature & Landscape", "NATURE"),
    ARCHITECTURE("Architecture", "ARCH"),
    FOOD("Food", "FOOD"),
    PRODUCT_OBJECT("Product / Object", "OBJECT"),
    INDOOR("Indoor", "INDOOR"),
    NIGHT_LOW_LIGHT("Night / Low-Light", "LOW LIGHT"),
    GENERAL("General Scene", "AUTO"),
}

/**
 * Honest record of how foreground segmentation was produced or why blur was skipped.
 */
enum class MaskMethod(val label: String) {
    HUMAN_ML_MASK("Bundled ML Person Segmentation"),
    OBJECT_COLOR_GUIDED_MASK("ML Object + Color-Guided Matte"),
    SKIPPED_SCENE_TYPE("Skipped (Landscape / Wide Scene)"),
    SKIPPED_LOW_CONFIDENCE("Skipped (Low Subject Confidence)"),
    SKIPPED_DISABLED("Disabled"),
    NONE("No Mask"),
}

/** Normalized bounding box in [0f..1f] image coordinates. */
data class NormRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val area: Float get() = width * height
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
}

/** Normalized point in [0f..1f] image coordinates. */
data class NormPoint(val x: Float, val y: Float)

/**
 * Face diagnostics computed strictly on-device (no biometric identity recognition).
 */
data class DetectedFaceInfo(
    val index: Int,
    val box: NormRect,
    val meanLuma: Float,
    val highlightClip: Float,
    val shadowFraction: Float,
    val warmBias: Float,
    val isBacklit: Boolean,
    val leftEye: NormPoint? = null,
    val rightEye: NormPoint? = null,
    val noseBase: NormPoint? = null,
    val mouthLeft: NormPoint? = null,
    val mouthRight: NormPoint? = null,
    val mouthBottom: NormPoint? = null,
)

/**
 * Non-human foreground object/pet bounding box detected by bundled ML Kit Object Detection.
 */
data class DetectedSubjectInfo(
    val label: String,
    val confidence: Float,
    val box: NormRect,
)

/**
 * Image-level photometric and color statistics used for honest Auto Light & scene fusion.
 */
data class ImageLightingStats(
    val meanLuma: Float = 0.5f,
    val p05Luma: Float = 0.05f,
    val p50Luma: Float = 0.5f,
    val p95Luma: Float = 0.95f,
    val shadowClipFraction: Float = 0f,
    val highlightClipFraction: Float = 0f,
    val meanRed: Float = 0.5f,
    val meanGreen: Float = 0.5f,
    val meanBlue: Float = 0.5f,
    val saturationMean: Float = 0.25f,
    val greeneryRatio: Float = 0f,
    val skyBlueRatio: Float = 0f,
    val warmFoodRatio: Float = 0f,
    val edgeDensity: Float = 0.1f,
    val noiseEstimate: Float = 0f,
    val dynamicRangeSpread: Float = 0.8f,
    val centerBorderLumaDiff: Float = 0f,
) {
    val isLowLight: Boolean get() = meanLuma < 0.24f || p50Luma < 0.19f
    val isVeryDark: Boolean get() = meanLuma < 0.15f
    val isOverexposed: Boolean get() = highlightClipFraction > 0.08f || meanLuma > 0.72f
    val isBacklitCenter: Boolean get() = centerBorderLumaDiff < -0.14f && p95Luma > 0.78f
}

/**
 * Cached result of analyzing a photo once (reused across live Editor slider changes).
 */
data class AIAnalysisResult(
    val sceneType: SceneType = SceneType.GENERAL,
    val sceneConfidence: Float = 0.5f,
    val sceneReason: String = "Balanced lighting",
    val mlLabels: List<Pair<String, Float>> = emptyList(),
    val lighting: ImageLightingStats = ImageLightingStats(),
    val faces: List<DetectedFaceInfo> = emptyList(),
    val subjects: List<DetectedSubjectInfo> = emptyList(),
    /** Soft foreground mask [0f..1f] at [maskWidth] x [maskHeight], or null if skipped. */
    val mask: FloatArray? = null,
    val maskWidth: Int = 0,
    val maskHeight: Int = 0,
    val maskConfidence: Float = 0f,
    val maskMethod: MaskMethod = MaskMethod.NONE,
    val blurRecommended: Boolean = false,
    val blurSkipReason: String? = null,
    val inferenceMs: Long = 0L,
) {
    val hasFaces: Boolean get() = faces.isNotEmpty()
    val hasUsableMask: Boolean get() = mask != null && maskWidth > 0 && maskHeight > 0 && maskConfidence >= 0.42f

    override fun equals(other: Any?): Boolean = other is AIAnalysisResult &&
        sceneType == other.sceneType &&
        faces == other.faces &&
        subjects == other.subjects &&
        maskWidth == other.maskWidth &&
        maskHeight == other.maskHeight &&
        maskMethod == other.maskMethod &&
        inferenceMs == other.inferenceMs &&
        (mask === other.mask || (mask != null && other.mask != null && mask.contentEquals(other.mask)))

    override fun hashCode(): Int =
        sceneType.hashCode() * 31 + faces.hashCode() * 17 + maskMethod.hashCode()
}

/**
 * Lightweight live viewfinder scene hint computed from YUV telemetry + tracked face count.
 */
data class LiveSceneHint(
    val scene: SceneType = SceneType.GENERAL,
    val badgeText: String = "AI AUTO",
    val tipText: String? = null,
    val isLowLight: Boolean = false,
    val isBacklit: Boolean = false,
)

/**
 * Tunable configuration wired directly to DataStore settings and camera/post-capture pipeline.
 */
data class AIProcessingSettings(
    val masterMode: AIStrengthMode = AIStrengthMode.NATURAL,
    val autoLighting: Boolean = true,
    val sceneRecognition: Boolean = true,
    val faceEnhancement: Boolean = true,
    val blemishCleanup: Boolean = false,
    val preserveNaturalMarks: Float = 0.72f,
    val smartBackgroundBlur: Boolean = true,
    val blurPreset: BlurPreset = BlurPreset.NATURAL,
    val natureEnhancement: Boolean = true,
    val architectureEnhancement: Boolean = true,
    val lowLightEnhancement: Boolean = true,
    val processingQuality: AIProcessingQuality = AIProcessingQuality.BALANCED,
    val batterySavingMode: Boolean = false,
) {
    fun effectiveQuality(): AIProcessingQuality =
        if (batterySavingMode) AIProcessingQuality.FAST else processingQuality
}

/**
 * Per-photo editable overrides used by the non-destructive MIRA Photo Editor AI tab.
 */
data class AIEditorOverrides(
    val autoEnhance: Float = 0f,
    val autoLight: Float = 0f,
    val portraitEnhance: Float = 0f,
    val blemishCleanup: Float = 0f,
    val preserveMarks: Float = 0.72f,
    val selectedFaceIndex: Int = -1, // -1 = all detected faces
    val blurPreset: BlurPreset = BlurPreset.OFF,
    val blurIntensity: Float = 0f,
    val natureEnhance: Float = 0f,
    val architectureEnhance: Float = 0f,
    val petEnhance: Float = 0f,
    val lowLightRecovery: Float = 0f,
) {
    val hasAnyActive: Boolean
        get() = autoEnhance > 0.01f ||
            autoLight > 0.01f ||
            portraitEnhance > 0.01f ||
            blemishCleanup > 0.01f ||
            (blurPreset != BlurPreset.OFF && blurIntensity > 0.01f) ||
            natureEnhance > 0.01f ||
            architectureEnhance > 0.01f ||
            petEnhance > 0.01f ||
            lowLightRecovery > 0.01f
}

/**
 * Output of a single-image Auto Lighting or Scene Enhancement adjustment pass.
 * Keeps every tone parameter bounded, natural, and invertible.
 */
data class ToneAdjustPlan(
    val exposureGain: Float = 1f,
    val brightnessOffset: Float = 0f,
    val shadowLift: Float = 0f,
    val highlightRecovery: Float = 0f,
    val contrast: Float = 0f,
    val redGain: Float = 1f,
    val greenGain: Float = 1f,
    val blueGain: Float = 1f,
    val vibrance: Float = 0f,
    val saturation: Float = 0f,
    val greeneryBoost: Float = 0f,
    val skyBoost: Float = 0f,
    val dehaze: Float = 0f,
    val sharpen: Float = 0f,
    val chromaDenoise: Float = 0f,
    val lumaDenoise: Float = 0f,
    val warmFoodBoost: Float = 0f,
)

data class AIEnhancementOutput(
    val appliedScene: SceneType,
    val summary: String,
    val usedMaskMethod: MaskMethod,
    val blurApplied: Boolean,
    val blemishFacesCleaned: Int,
    val elapsedMs: Long,
)
