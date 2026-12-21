package com.example.ai

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Hybrid offline scene classifier combining bundled ML Kit Image Labeling (17.0.9, 400+ labels),
 * detected faces, detected objects, and image-level pixel statistics.
 */
class SceneClassifier {

    private var labeler: ImageLabeler? = null

    private fun getLabeler(): ImageLabeler? {
        if (labeler == null) {
            labeler = runCatching {
                ImageLabeling.getClient(
                    ImageLabelerOptions.Builder()
                        .setConfidenceThreshold(0.52f)
                        .build()
                )
            }.getOrNull()
        }
        return labeler
    }

    suspend fun extractLabels(bitmap: Bitmap): List<Pair<String, Float>> {
        val client = getLabeler() ?: return emptyList()
        return runCatching {
            suspendCancellableCoroutine { cont ->
                val input = InputImage.fromBitmap(bitmap, 0)
                client.process(input)
                    .addOnSuccessListener { labels ->
                        if (cont.isActive) {
                            cont.resume(labels.map { it.text to it.confidence })
                        }
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(emptyList())
                    }
            }
        }.getOrDefault(emptyList())
    }

    fun close() {
        runCatching { labeler?.close() }
        labeler = null
    }

    companion object {
        private val PET_KEYWORDS = setOf(
            "dog", "cat", "puppy", "kitten", "pet", "animal", "bird", "horse", "rabbit",
            "hamster", "fur", "whiskers", "paw", "deer", "wildlife", "sheep", "cow", "duck",
        )
        private val NATURE_KEYWORDS = setOf(
            "sky", "cloud", "tree", "forest", "mountain", "hill", "lake", "river", "ocean",
            "beach", "sunset", "sunrise", "waterfall", "flower", "plant", "petal", "grass",
            "field", "garden", "park", "landscape", "nature", "rock", "desert", "horizon", "twig",
        )
        private val ARCH_KEYWORDS = setOf(
            "building", "architecture", "house", "tower", "bridge", "skyscraper", "temple",
            "church", "mosque", "castle", "roof", "wall", "window", "stairs", "staircase",
            "facade", "street", "city", "monument", "stadium", "brick", "palace", "column",
        )
        private val FOOD_KEYWORDS = setOf(
            "food", "meal", "dish", "cuisine", "dessert", "cake", "pizza", "burger", "coffee",
            "tea", "drink", "beverage", "fruit", "vegetable", "salad", "pasta", "bread",
            "soup", "breakfast", "lunch", "dinner", "plate", "bowl", "sushi", "cookie", "ice",
        )
        private val INDOOR_KEYWORDS = setOf(
            "room", "furniture", "chair", "table", "couch", "bed", "kitchen", "living",
            "office", "lamp", "indoor", "interior", "desk", "curtain", "shelf", "ceiling", "floor",
        )
        private val PRODUCT_KEYWORDS = setOf(
            "bottle", "cup", "mug", "watch", "shoe", "bag", "handbag", "glasses", "sunglasses",
            "phone", "laptop", "camera", "headphones", "cosmetics", "perfume", "box", "toy",
            "vase", "book", "product", "gadget", "jewelry", "ring", "clock",
        )
        private val NIGHT_KEYWORDS = setOf(
            "night", "fireworks", "neon", "moon", "star", "dark", "evening", "streetlight",
        )

        /**
         * Pure JVM-testable scoring engine fusing ML labels + faces + objects + pixel statistics.
         */
        fun classify(
            labels: List<Pair<String, Float>>,
            faceCount: Int,
            subjectCount: Int,
            lighting: ImageLightingStats,
            primaryFaceArea: Float = 0f,
        ): Triple<SceneType, Float, String> {
            // 1. Human portraits always take priority when clear faces are detected
            if (faceCount >= 2) {
                val backlitNote = if (lighting.isBacklitCenter) " • backlit" else ""
                return Triple(SceneType.GROUP_PORTRAIT, 0.92f, "$faceCount faces detected$backlitNote")
            }
            if (faceCount == 1 && (primaryFaceArea >= 0.015f || lighting.meanLuma > 0.14f)) {
                val note = when {
                    lighting.isLowLight -> "Low-light portrait"
                    lighting.isBacklitCenter -> "Backlit portrait"
                    else -> "Face-aware portrait"
                }
                return Triple(SceneType.PORTRAIT, 0.93f, note)
            }

            // 2. Score ML Kit label categories
            var petScore = 0f
            var natureScore = 0f
            var archScore = 0f
            var foodScore = 0f
            var indoorScore = 0f
            var productScore = 0f
            var nightScore = 0f

            labels.forEach { (rawText, conf) ->
                val tokens = rawText.lowercase(Locale.US).split(' ', '_', '-', '/')
                if (tokens.any { it in PET_KEYWORDS }) petScore += conf * 1.25f
                if (tokens.any { it in NATURE_KEYWORDS }) natureScore += conf
                if (tokens.any { it in ARCH_KEYWORDS }) archScore += conf
                if (tokens.any { it in FOOD_KEYWORDS }) foodScore += conf * 1.2f
                if (tokens.any { it in INDOOR_KEYWORDS }) indoorScore += conf * 0.95f
                if (tokens.any { it in PRODUCT_KEYWORDS }) productScore += conf
                if (tokens.any { it in NIGHT_KEYWORDS }) nightScore += conf * 1.1f
            }

            // 3. Fuse genuine pixel statistics as corroborating or fallback evidence
            if (lighting.isLowLight) nightScore += if (lighting.isVeryDark) 1.35f else 0.85f
            if (lighting.greeneryRatio > 0.22f) natureScore += 0.7f
            if (lighting.skyBlueRatio > 0.18f) natureScore += 0.65f
            if (lighting.warmFoodRatio > 0.26f && lighting.edgeDensity > 0.12f) foodScore += 0.45f
            if (lighting.edgeDensity > 0.26f && lighting.greeneryRatio < 0.10f && lighting.skyBlueRatio < 0.25f) {
                archScore += 0.42f
            }
            if (subjectCount == 1 && faceCount == 0 && petScore < 0.4f && foodScore < 0.4f && natureScore < 0.8f) {
                productScore += 0.55f
            }

            val candidates = listOf(
                Triple(SceneType.PET_ANIMAL, petScore, "Pet / animal subject"),
                Triple(SceneType.FOOD, foodScore, "Food colour & texture"),
                Triple(SceneType.NIGHT_LOW_LIGHT, nightScore, if (lighting.isVeryDark) "Very dark scene" else "Low-light ambience"),
                Triple(SceneType.NATURE_LANDSCAPE, natureScore, "Foliage & sky balance"),
                Triple(SceneType.ARCHITECTURE, archScore, "Architectural lines & detail"),
                Triple(SceneType.PRODUCT_OBJECT, productScore, "Foreground object / product"),
                Triple(SceneType.INDOOR, indoorScore, "Indoor ambient light"),
            )

            val best = candidates.maxByOrNull { it.second }
            return if (best != null && best.second >= 0.55f) {
                val conf = (best.second / (best.second + 0.65f)).coerceIn(0.45f, 0.94f)
                Triple(best.first, conf, best.third)
            } else {
                val note = when {
                    lighting.isOverexposed -> "Bright scene • highlight control"
                    lighting.isLowLight -> "Dim lighting"
                    else -> "Balanced scene"
                }
                Triple(SceneType.GENERAL, 0.48f, note)
            }
        }

        /**
         * Lightweight live viewfinder hint derived strictly from YUV statistics + tracked face count.
         * Keeps the camera preview fast and responsive on mid-range Android devices.
         */
        fun liveHintFromTelemetry(
            meanLuma: Float,
            highlightClipPercent: Float,
            faceCount: Int,
            sceneRecognitionEnabled: Boolean,
        ): LiveSceneHint {
            if (!sceneRecognitionEnabled) {
                return LiveSceneHint(SceneType.GENERAL, "AI OFF")
            }
            val isLowLight = meanLuma < 0.24f
            val isBacklit = highlightClipPercent > 12f && meanLuma < 0.56f
            return when {
                faceCount >= 2 -> LiveSceneHint(
                    scene = SceneType.GROUP_PORTRAIT,
                    badgeText = "GROUP • $faceCount",
                    tipText = if (isBacklit) "Backlit" else null,
                    isLowLight = isLowLight,
                    isBacklit = isBacklit,
                )
                faceCount == 1 -> LiveSceneHint(
                    scene = SceneType.PORTRAIT,
                    badgeText = when {
                        isLowLight -> "PORTRAIT • DIM"
                        isBacklit -> "PORTRAIT • BACKLIT"
                        else -> "PORTRAIT"
                    },
                    tipText = if (isLowLight) "Hold steady" else null,
                    isLowLight = isLowLight,
                    isBacklit = isBacklit,
                )
                isLowLight -> LiveSceneHint(
                    scene = SceneType.NIGHT_LOW_LIGHT,
                    badgeText = "LOW LIGHT",
                    tipText = "Hold steady",
                    isLowLight = true,
                )
                isBacklit -> LiveSceneHint(
                    scene = SceneType.GENERAL,
                    badgeText = "HIGH CONTRAST",
                    tipText = "AE balanced",
                    isBacklit = true,
                )
                else -> LiveSceneHint(
                    scene = SceneType.GENERAL,
                    badgeText = "AI AUTO",
                )
            }
        }
    }
}
