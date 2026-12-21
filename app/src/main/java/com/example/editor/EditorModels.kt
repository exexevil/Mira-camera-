package com.example.editor

import com.example.ai.AIEditorOverrides
import com.example.ai.BlurPreset
import org.json.JSONObject

enum class CropAspectPreset(val label: String, val ratio: Float?) {
    FREE("Free", null),
    ORIGINAL("Orig", -1f),
    SQUARE("1:1", 1f),
    FOUR_THREE("4:3", 4f / 3f),
    THREE_TWO("3:2", 3f / 2f),
    SIXTEEN_NINE("16:9", 16f / 9f),
    PORTRAIT_4_5("4:5", 4f / 5f),
}

enum class HslChannel(val label: String, val hueCenterDeg: Float, val swatchHex: Long) {
    RED("Red", 0f, 0xFFEF4444),
    ORANGE("Org", 30f, 0xFFF97316),
    YELLOW("Yel", 60f, 0xFFEAB308),
    GREEN("Grn", 120f, 0xFF22C55E),
    CYAN("Cyn", 180f, 0xFF06B6D4),
    BLUE("Blu", 240f, 0xFF3B82F6),
    PURPLE("Prp", 285f, 0xFFA855F7),
    MAGENTA("Mag", 330f, 0xFFEC4899),
}

data class HslAdjustment(
    val hueShift: Float = 0f,      // -1f..1f
    val saturation: Float = 0f,    // -1f..1f
    val luminance: Float = 0f,     // -1f..1f
)

enum class EditorCategory(val label: String) {
    AI("AI"),
    CROP("Crop"),
    LIGHT("Light"),
    COLOR("Color"),
    HSL("HSL"),
    CURVE("Curve"),
    EFFECTS("Effects"),
    FILTERS("Filters"),
}

data class EditRecipe(
    // Transform & Crop (normalized 0..1)
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
    val rotate90Steps: Int = 0,
    val straightenDeg: Float = 0f, // -30..30
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val cropPreset: CropAspectPreset = CropAspectPreset.FREE,
    // Light (-1..1 unless noted)
    val brightness: Float = 0f,
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    // Color (-1..1)
    val saturation: Float = 0f,
    val vibrance: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val hue: Float = 0f,
    val hsl: Map<HslChannel, HslAdjustment> = emptyMap(),
    // Tone Curve (5 normalized points from 0..1 at x = 0, 0.25, 0.5, 0.75, 1.0)
    val curveBlacks: Float = 0f,
    val curveShadows: Float = 0.25f,
    val curveMidtones: Float = 0.5f,
    val curveHighlights: Float = 0.75f,
    val curveWhites: Float = 1f,
    // Advanced Effects (0..1 unless noted)
    val vignette: Float = 0f,
    val grain: Float = 0f,
    val sharpen: Float = 0f,
    val fade: Float = 0f,
    val clarity: Float = 0f,
    val gradeShadowHue: Float = 0f,      // -1..1 warm/cool tint
    val gradeHighlightHue: Float = 0f,   // -1..1 warm/cool tint
    // Integrated MIRA Filter Engine
    val filterId: String = "natural_pure",
    val filterIntensity: Float = 0.85f,
    // Non-destructive MIRA Smart AI (100% On-Device)
    val aiAutoEnhance: Float = 0f,
    val aiAutoLight: Float = 0f,
    val aiPortraitEnhance: Float = 0f,
    val aiBlemishCleanup: Float = 0f,
    val aiPreserveMarks: Float = 0.72f,
    val aiSelectedFaceIndex: Int = -1,
    val aiBlurPreset: BlurPreset = BlurPreset.OFF,
    val aiBlurIntensity: Float = 0f,
    val aiNatureEnhance: Float = 0f,
    val aiArchitectureEnhance: Float = 0f,
    val aiPetEnhance: Float = 0f,
    val aiLowLightRecovery: Float = 0f,
    val aiDetectedScene: String = "",
) {
    val isIdentity: Boolean
        get() = this == EditRecipe()

    fun toAIEditorOverrides(): AIEditorOverrides = AIEditorOverrides(
        autoEnhance = aiAutoEnhance,
        autoLight = aiAutoLight,
        portraitEnhance = aiPortraitEnhance,
        blemishCleanup = aiBlemishCleanup,
        preserveMarks = aiPreserveMarks,
        selectedFaceIndex = aiSelectedFaceIndex,
        blurPreset = aiBlurPreset,
        blurIntensity = aiBlurIntensity,
        natureEnhance = aiNatureEnhance,
        architectureEnhance = aiArchitectureEnhance,
        petEnhance = aiPetEnhance,
        lowLightRecovery = aiLowLightRecovery,
    )

    fun hasGeometricChanges(): Boolean =
        cropLeft > 0.005f || cropTop > 0.005f || cropRight < 0.995f || cropBottom < 0.995f ||
            rotate90Steps % 4 != 0 || kotlin.math.abs(straightenDeg) > 0.2f ||
            flipHorizontal || flipVertical

    fun hasToneCurveChanges(): Boolean =
        kotlin.math.abs(curveBlacks - 0f) > 0.01f ||
            kotlin.math.abs(curveShadows - 0.25f) > 0.01f ||
            kotlin.math.abs(curveMidtones - 0.5f) > 0.01f ||
            kotlin.math.abs(curveHighlights - 0.75f) > 0.01f ||
            kotlin.math.abs(curveWhites - 1f) > 0.01f

    fun toJson(): String {
        val o = JSONObject()
        o.put("cropLeft", cropLeft.toDouble())
        o.put("cropTop", cropTop.toDouble())
        o.put("cropRight", cropRight.toDouble())
        o.put("cropBottom", cropBottom.toDouble())
        o.put("rotate90Steps", rotate90Steps)
        o.put("straightenDeg", straightenDeg.toDouble())
        o.put("flipH", flipHorizontal)
        o.put("flipV", flipVertical)
        o.put("brightness", brightness.toDouble())
        o.put("exposure", exposure.toDouble())
        o.put("contrast", contrast.toDouble())
        o.put("highlights", highlights.toDouble())
        o.put("shadows", shadows.toDouble())
        o.put("whites", whites.toDouble())
        o.put("blacks", blacks.toDouble())
        o.put("saturation", saturation.toDouble())
        o.put("vibrance", vibrance.toDouble())
        o.put("temperature", temperature.toDouble())
        o.put("tint", tint.toDouble())
        o.put("hue", hue.toDouble())
        o.put("cBlacks", curveBlacks.toDouble())
        o.put("cShadows", curveShadows.toDouble())
        o.put("cMid", curveMidtones.toDouble())
        o.put("cHigh", curveHighlights.toDouble())
        o.put("cWhites", curveWhites.toDouble())
        o.put("vignette", vignette.toDouble())
        o.put("grain", grain.toDouble())
        o.put("sharpen", sharpen.toDouble())
        o.put("fade", fade.toDouble())
        o.put("clarity", clarity.toDouble())
        o.put("gradeS", gradeShadowHue.toDouble())
        o.put("gradeH", gradeHighlightHue.toDouble())
        o.put("filterId", filterId)
        o.put("filterIntensity", filterIntensity.toDouble())
        o.put("aiAuto", aiAutoEnhance.toDouble())
        o.put("aiLight", aiAutoLight.toDouble())
        o.put("aiPortrait", aiPortraitEnhance.toDouble())
        o.put("aiBlemish", aiBlemishCleanup.toDouble())
        o.put("aiMarks", aiPreserveMarks.toDouble())
        o.put("aiFaceIdx", aiSelectedFaceIndex)
        o.put("aiBlurPreset", aiBlurPreset.name)
        o.put("aiBlurInt", aiBlurIntensity.toDouble())
        o.put("aiNature", aiNatureEnhance.toDouble())
        o.put("aiArch", aiArchitectureEnhance.toDouble())
        o.put("aiPet", aiPetEnhance.toDouble())
        o.put("aiLowLight", aiLowLightRecovery.toDouble())
        o.put("aiScene", aiDetectedScene)
        return o.toString()
    }

    companion object {
        fun fromJson(raw: String): EditRecipe = runCatching {
            val o = JSONObject(raw)
            val blurPresetName = o.optString("aiBlurPreset", BlurPreset.OFF.name)
            val blurPreset = runCatching { BlurPreset.valueOf(blurPresetName) }.getOrDefault(BlurPreset.OFF)
            EditRecipe(
                cropLeft = o.optDouble("cropLeft", 0.0).toFloat(),
                cropTop = o.optDouble("cropTop", 0.0).toFloat(),
                cropRight = o.optDouble("cropRight", 1.0).toFloat(),
                cropBottom = o.optDouble("cropBottom", 1.0).toFloat(),
                rotate90Steps = o.optInt("rotate90Steps", 0),
                straightenDeg = o.optDouble("straightenDeg", 0.0).toFloat(),
                flipHorizontal = o.optBoolean("flipH", false),
                flipVertical = o.optBoolean("flipV", false),
                brightness = o.optDouble("brightness", 0.0).toFloat(),
                exposure = o.optDouble("exposure", 0.0).toFloat(),
                contrast = o.optDouble("contrast", 0.0).toFloat(),
                highlights = o.optDouble("highlights", 0.0).toFloat(),
                shadows = o.optDouble("shadows", 0.0).toFloat(),
                whites = o.optDouble("whites", 0.0).toFloat(),
                blacks = o.optDouble("blacks", 0.0).toFloat(),
                saturation = o.optDouble("saturation", 0.0).toFloat(),
                vibrance = o.optDouble("vibrance", 0.0).toFloat(),
                temperature = o.optDouble("temperature", 0.0).toFloat(),
                tint = o.optDouble("tint", 0.0).toFloat(),
                hue = o.optDouble("hue", 0.0).toFloat(),
                curveBlacks = o.optDouble("cBlacks", 0.0).toFloat(),
                curveShadows = o.optDouble("cShadows", 0.25).toFloat(),
                curveMidtones = o.optDouble("cMid", 0.5).toFloat(),
                curveHighlights = o.optDouble("cHigh", 0.75).toFloat(),
                curveWhites = o.optDouble("cWhites", 1.0).toFloat(),
                vignette = o.optDouble("vignette", 0.0).toFloat(),
                grain = o.optDouble("grain", 0.0).toFloat(),
                sharpen = o.optDouble("sharpen", 0.0).toFloat(),
                fade = o.optDouble("fade", 0.0).toFloat(),
                clarity = o.optDouble("clarity", 0.0).toFloat(),
                gradeShadowHue = o.optDouble("gradeS", 0.0).toFloat(),
                gradeHighlightHue = o.optDouble("gradeH", 0.0).toFloat(),
                filterId = o.optString("filterId", "natural_pure"),
                filterIntensity = o.optDouble("filterIntensity", 0.85).toFloat(),
                aiAutoEnhance = o.optDouble("aiAuto", 0.0).toFloat(),
                aiAutoLight = o.optDouble("aiLight", 0.0).toFloat(),
                aiPortraitEnhance = o.optDouble("aiPortrait", 0.0).toFloat(),
                aiBlemishCleanup = o.optDouble("aiBlemish", 0.0).toFloat(),
                aiPreserveMarks = o.optDouble("aiMarks", 0.72).toFloat(),
                aiSelectedFaceIndex = o.optInt("aiFaceIdx", -1),
                aiBlurPreset = blurPreset,
                aiBlurIntensity = o.optDouble("aiBlurInt", 0.0).toFloat(),
                aiNatureEnhance = o.optDouble("aiNature", 0.0).toFloat(),
                aiArchitectureEnhance = o.optDouble("aiArch", 0.0).toFloat(),
                aiPetEnhance = o.optDouble("aiPet", 0.0).toFloat(),
                aiLowLightRecovery = o.optDouble("aiLowLight", 0.0).toFloat(),
                aiDetectedScene = o.optString("aiScene", ""),
            )
        }.getOrDefault(EditRecipe())
    }
}
