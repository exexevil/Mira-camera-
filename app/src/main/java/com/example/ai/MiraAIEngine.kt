package com.example.ai

import android.graphics.Bitmap
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/**
 * Central orchestrator for MIRA Camera's 100% offline, on-device AI computational photography engine.
 *
 * Responsibilities:
 *  - Stage 1 (`analyze`): computes pixel lighting stats, ML Kit face diagnostics, ML Kit image labels,
 *    ML Kit object detection, hybrid scene classification, and guided-filter foreground segmentation.
 *  - Stage 2 (`enhanceForCapture` / `applyOverrides`): executes non-mutating, bounded-memory
 *    computational enhancement returning both the enhanced Bitmap and honest metadata.
 *
 * Thread-safe for post-capture background workers and Photo Editor previews.
 * Never uploads images, never requires Play Services model downloads, and never mutates source bitmaps.
 */
class MiraAIEngine {

    private val sceneClassifier = SceneClassifier()
    private val portraitEngine = PortraitEnhancementEngine()
    private val segmentationEngine = SubjectSegmentationEngine()

    /**
     * Analyzes [source] once on a background dispatcher and returns a reusable [AIAnalysisResult].
     */
    suspend fun analyze(
        source: Bitmap,
        quality: AIProcessingQuality = AIProcessingQuality.BALANCED,
        enableSegmentation: Boolean = true,
    ): AIAnalysisResult = withContext(Dispatchers.Default) {
        val startMs = SystemClock.elapsedRealtime()
        val inferBmp = scaleDownIfNeeded(source, quality.inferenceMaxDimension)
        val shouldRecycleInfer = inferBmp !== source

        try {
            val w = inferBmp.width
            val h = inferBmp.height
            val pixels = IntArray(w * h)
            inferBmp.getPixels(pixels, 0, w, 0, 0, w, h)

            // 1. Photometric / color statistics
            val lighting = ImageAnalysisMath.analyzePixels(pixels, w, h, stride = 2)

            // 2. Bundled offline ML Kit Face Detection (diagnostics only — zero identity recognition)
            val faces = portraitEngine.detectFacesWithDiagnostics(inferBmp, lighting)

            // 3. Bundled offline ML Kit Image Labeling (400+ categories)
            val labels = sceneClassifier.extractLabels(inferBmp)

            // 4. Bundled offline ML Kit Object Detection (non-human foreground subjects)
            val subjects = if (faces.isEmpty()) segmentationEngine.detectObjects(inferBmp) else emptyList()

            // 5. Hybrid scene understanding
            val primaryFaceArea = faces.maxOfOrNull { it.box.area } ?: 0f
            val (sceneType, sceneConf, reason) = SceneClassifier.classify(
                labels = labels,
                faceCount = faces.size,
                subjectCount = subjects.size,
                lighting = lighting,
                primaryFaceArea = primaryFaceArea,
            )

            // 6. Responsible subject segmentation (ML person mask for humans, color-guided matte for pets/objects)
            val seg = if (enableSegmentation) {
                segmentationEngine.segmentSubject(
                    inferenceBitmap = inferBmp,
                    sceneType = sceneType,
                    faces = faces,
                    subjects = subjects,
                    guidedRadius = quality.guidedRadius,
                )
            } else {
                SubjectSegmentationEngine.SegmentationOutput(
                    mask = null,
                    width = 0,
                    height = 0,
                    confidence = 0f,
                    method = MaskMethod.SKIPPED_DISABLED,
                    blurRecommended = false,
                    skipReason = "Blur disabled",
                )
            }

            AIAnalysisResult(
                sceneType = sceneType,
                sceneConfidence = sceneConf,
                sceneReason = reason,
                mlLabels = labels.take(6),
                lighting = lighting,
                faces = faces,
                subjects = subjects,
                mask = seg.mask,
                maskWidth = seg.width,
                maskHeight = seg.height,
                maskConfidence = seg.confidence,
                maskMethod = seg.method,
                blurRecommended = seg.blurRecommended,
                blurSkipReason = seg.skipReason,
                inferenceMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            AIAnalysisResult(
                sceneType = SceneType.GENERAL,
                sceneConfidence = 0.3f,
                sceneReason = "Fallback balanced mode",
                inferenceMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L),
            )
        } finally {
            if (shouldRecycleInfer && !inferBmp.isRecycled) inferBmp.recycle()
        }
    }

    /**
     * Full automatic post-capture enhancement driven directly by [AIProcessingSettings].
     * Always allocates a fresh Bitmap; [source] is never mutated or recycled.
     */
    suspend fun enhanceForCapture(
        source: Bitmap,
        settings: AIProcessingSettings,
        safeTransientBudgetBytes: Long = 24L * 1024L * 1024L,
        forceStripFallback: Boolean = false,
    ): Pair<Bitmap, AIEnhancementOutput> = withContext(Dispatchers.Default) {
        val startMs = SystemClock.elapsedRealtime()
        if (settings.masterMode == AIStrengthMode.OFF) {
            val copy = source.copy(Bitmap.Config.ARGB_8888, false)
            return@withContext copy to AIEnhancementOutput(
                appliedScene = SceneType.GENERAL,
                summary = "AI off",
                usedMaskMethod = MaskMethod.SKIPPED_DISABLED,
                blurApplied = false,
                blemishFacesCleaned = 0,
                elapsedMs = 0L,
            )
        }

        val effQuality = settings.effectiveQuality()
        val analysis = analyze(
            source = source,
            quality = effQuality,
            enableSegmentation = settings.smartBackgroundBlur,
        )

        val scale = settings.masterMode.scale
        val overrides = buildAutomaticOverrides(analysis, settings, scale)
        val canHoldFullFrame = !forceStripFallback && HardwareCapabilityInspector.canAllocateBuffer(
            width = source.width,
            height = source.height,
            bytesPerPixel = 4,
            copies = 2,
            safeBudgetBytes = safeTransientBudgetBytes,
        )
        val working = if (canHoldFullFrame) {
            applyOverridesSync(source, analysis, overrides, maxDimension = max(source.width, source.height))
        } else {
            applyFullResStripsSync(source, analysis, overrides)
        }
        val nightAestheticApplied =
            (analysis.lighting.isLowLight || analysis.sceneType == SceneType.NIGHT_LOW_LIGHT) &&
                LowLightAestheticEngine.apply(
                    bitmap = working,
                    stats = analysis.lighting,
                    protectPortraitSkin = analysis.hasFaces,
                    strength = 0.78f,
                )
        val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
        AIScheduler.recordDirectDuration(
            taskName = if (canHoldFullFrame) "AI Full-Res Frame" else "AI Full-Res Strips",
            durationMs = elapsed,
        )

        val blurApplied = overrides.blurPreset != BlurPreset.OFF &&
            overrides.blurIntensity > 0.03f &&
            analysis.hasUsableMask &&
            analysis.blurRecommended

        val modeSuffix = if (canHoldFullFrame) "" else " • Strip"
        val output = AIEnhancementOutput(
            appliedScene = if (settings.sceneRecognition) analysis.sceneType else SceneType.GENERAL,
            summary = buildSummaryLabel(analysis, blurApplied, settings.blemishCleanup && analysis.hasFaces) +
                (if (nightAestheticApplied) " • Night Aesthetic" else "") + modeSuffix,
            usedMaskMethod = analysis.maskMethod,
            blurApplied = blurApplied,
            blemishFacesCleaned = if (settings.blemishCleanup) analysis.faces.size else 0,
            elapsedMs = elapsed,
        )
        working to output
    }

    /**
     * Memory-bounded full-resolution strip processor that preserves exact original [source]
     * width × height even on 2–3 GB RAM devices by processing horizontal bands sequentially.
     */
    fun applyFullResStripsSync(
        source: Bitmap,
        analysis: AIAnalysisResult,
        overrides: AIEditorOverrides,
        stripHeight: Int = 256,
    ): Bitmap {
        val w = source.width
        val h = source.height
        val safeStrip = stripHeight.coerceIn(32, h.coerceAtLeast(32))
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val autoLightAmt = max(overrides.autoLight, overrides.autoEnhance * 0.72f)
        val sceneScale = overrides.autoEnhance
        val natureAmt = max(overrides.natureEnhance, if (analysis.sceneType == SceneType.NATURE_LANDSCAPE) sceneScale * 0.9f else 0f)
        val archAmt = max(overrides.architectureEnhance, if (analysis.sceneType == SceneType.ARCHITECTURE) sceneScale * 0.9f else 0f)
        val lowLightAmt = overrides.lowLightRecovery
        val foodOrObjAmt = max(
            overrides.petEnhance,
            if (analysis.sceneType in setOf(SceneType.FOOD, SceneType.PRODUCT_OBJECT, SceneType.INDOOR, SceneType.PET_ANIMAL)) sceneScale * 0.85f else 0f,
        )
        val tonePlans = buildList {
            if (autoLightAmt > 0.02f) add(SceneEnhancementEngines.buildAutoLightPlan(analysis.lighting, autoLightAmt))
            if (natureAmt > 0.02f) add(SceneEnhancementEngines.buildNaturePlan(analysis.lighting, natureAmt))
            if (archAmt > 0.02f) add(SceneEnhancementEngines.buildArchitecturePlan(analysis.lighting, archAmt))
            if (lowLightAmt > 0.02f) add(SceneEnhancementEngines.buildLowLightPlan(analysis.lighting, lowLightAmt))
            if (foodOrObjAmt > 0.02f) {
                val targetScene = if (overrides.petEnhance > 0.02f) SceneType.PRODUCT_OBJECT else analysis.sceneType
                add(SceneEnhancementEngines.buildFoodOrProductPlan(targetScene, analysis.lighting, foodOrObjAmt))
            }
        }

        val stripBuffer = IntArray(w * safeStrip)
        var y = 0
        while (y < h) {
            val rows = min(safeStrip, h - y)
            source.getPixels(stripBuffer, 0, w, 0, y, w, rows)
            if (overrides.hasAnyActive) {
                for (plan in tonePlans) {
                    SceneEnhancementEngines.applyTonePlan(stripBuffer, w, rows, plan)
                }
            }
            out.setPixels(stripBuffer, 0, w, 0, y, w, rows)
            y += rows
        }
        return out
    }

    /**
     * Pure non-mutating enhancement application using cached [AIAnalysisResult] + [AIEditorOverrides].
     * Safe to invoke from both Photo Editor preview rendering and Robolectric JVM tests.
     */
    fun applyOverridesSync(
        source: Bitmap,
        analysis: AIAnalysisResult,
        overrides: AIEditorOverrides,
        maxDimension: Int = 1920,
    ): Bitmap {
        val scaled = scaleDownIfNeeded(source, maxDimension)
        val w = scaled.width
        val h = scaled.height
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== source && !scaled.isRecycled) scaled.recycle()

        if (!overrides.hasAnyActive) {
            return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        }

        // 1. Auto Lighting / global tone foundation
        val autoLightAmt = max(overrides.autoLight, overrides.autoEnhance * 0.72f)
        if (autoLightAmt > 0.02f) {
            val plan = SceneEnhancementEngines.buildAutoLightPlan(analysis.lighting, autoLightAmt)
            SceneEnhancementEngines.applyTonePlan(pixels, w, h, plan)
        }

        // 2. Scene-specific colour, haze, detail, and low-light passes
        val sceneScale = overrides.autoEnhance
        val natureAmt = max(overrides.natureEnhance, if (analysis.sceneType == SceneType.NATURE_LANDSCAPE) sceneScale * 0.9f else 0f)
        if (natureAmt > 0.02f) {
            SceneEnhancementEngines.applyTonePlan(pixels, w, h, SceneEnhancementEngines.buildNaturePlan(analysis.lighting, natureAmt))
        }

        val archAmt = max(overrides.architectureEnhance, if (analysis.sceneType == SceneType.ARCHITECTURE) sceneScale * 0.9f else 0f)
        if (archAmt > 0.02f) {
            SceneEnhancementEngines.applyTonePlan(pixels, w, h, SceneEnhancementEngines.buildArchitecturePlan(analysis.lighting, archAmt))
        }

        val lowLightAmt = overrides.lowLightRecovery
        if (lowLightAmt > 0.02f) {
            SceneEnhancementEngines.applyTonePlan(pixels, w, h, SceneEnhancementEngines.buildLowLightPlan(analysis.lighting, lowLightAmt))
        }

        val foodOrObjAmt = max(
            overrides.petEnhance,
            if (analysis.sceneType in setOf(SceneType.FOOD, SceneType.PRODUCT_OBJECT, SceneType.INDOOR, SceneType.PET_ANIMAL)) sceneScale * 0.85f else 0f,
        )
        if (foodOrObjAmt > 0.02f) {
            val targetScene = when {
                overrides.petEnhance > 0.02f -> SceneType.PRODUCT_OBJECT
                else -> analysis.sceneType
            }
            SceneEnhancementEngines.applyTonePlan(
                pixels,
                w,
                h,
                SceneEnhancementEngines.buildFoodOrProductPlan(targetScene, analysis.lighting, foodOrObjAmt),
            )
        }

        // 3. Intelligent Portrait Enhancement & optional freckle-safe Blemish Cleanup
        val portraitAmt = max(
            overrides.portraitEnhance,
            if (analysis.hasFaces) sceneScale * 0.78f else 0f,
        )
        if (analysis.hasFaces && (portraitAmt > 0.02f || overrides.blemishCleanup > 0.02f)) {
            portraitEngine.applyPortraitEnhancement(
                pixels = pixels,
                width = w,
                height = h,
                faces = analysis.faces,
                enhanceStrength = portraitAmt,
                blemishStrength = overrides.blemishCleanup,
                preserveNaturalMarks = overrides.preserveMarks,
                selectedFaceIndex = overrides.selectedFaceIndex,
            )
        }

        // 4. Depth-aware background blur (only when mask is valid & preset active)
        val mask = analysis.mask
        if (overrides.blurPreset != BlurPreset.OFF &&
            overrides.blurIntensity > 0.03f &&
            mask != null &&
            analysis.hasUsableMask
        ) {
            BackgroundBlurEngine.applySelectiveBlur(
                pixels = pixels,
                width = w,
                height = h,
                mask = mask,
                maskWidth = analysis.maskWidth,
                maskHeight = analysis.maskHeight,
                preset = overrides.blurPreset,
                intensity = overrides.blurIntensity,
            )
        }

        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    fun close() {
        sceneClassifier.close()
        portraitEngine.close()
        segmentationEngine.close()
    }

    companion object {
        fun buildAutomaticOverrides(
            analysis: AIAnalysisResult,
            settings: AIProcessingSettings,
            scale: Float,
        ): AIEditorOverrides {
            val useScene = settings.sceneRecognition
            val s = scale.coerceIn(0f, 1.25f)
            val allowBlur = settings.smartBackgroundBlur &&
                analysis.blurRecommended &&
                analysis.hasUsableMask &&
                settings.blurPreset != BlurPreset.OFF

            return AIEditorOverrides(
                autoEnhance = if (useScene) s * 0.5f else 0f,
                // Preserve night ambience; the Night Aesthetic pass handles low-light captures.
                autoLight = if (settings.autoLighting) {
                    s * 0.75f * if (analysis.lighting.isLowLight || analysis.sceneType == SceneType.NIGHT_LOW_LIGHT) 0.38f else 1f
                } else 0f,
                portraitEnhance = if (settings.faceEnhancement && analysis.hasFaces) s * 0.85f else 0f,
                blemishCleanup = if (settings.blemishCleanup && analysis.hasFaces) (s * 0.48f).coerceAtMost(0.60f) else 0f,
                preserveMarks = settings.preserveNaturalMarks,
                selectedFaceIndex = -1,
                blurPreset = if (allowBlur) settings.blurPreset else BlurPreset.OFF,
                blurIntensity = if (allowBlur) settings.blurPreset.defaultIntensity * min(1f, s) else 0f,
                natureEnhance = if (useScene && settings.natureEnhancement && analysis.sceneType == SceneType.NATURE_LANDSCAPE) s * 0.85f else 0f,
                architectureEnhance = if (useScene && settings.architectureEnhancement && analysis.sceneType == SceneType.ARCHITECTURE) s * 0.85f else 0f,
                petEnhance = if (useScene && analysis.sceneType == SceneType.PET_ANIMAL) s * 0.7f else 0f,
                // Low-Light Recovery is intentionally excluded from automatic capture AI.
                // It remains available through the Editor's explicit Low-Light action only.
                lowLightRecovery = 0f,
            )
        }

        private fun buildSummaryLabel(
            analysis: AIAnalysisResult,
            blurApplied: Boolean,
            blemishApplied: Boolean,
        ): String {
            val parts = mutableListOf(analysis.sceneType.label)
            if (blemishApplied) parts += "Skin cleanup"
            if (blurApplied) parts += "Smart blur"
            return parts.joinToString(" • ")
        }

        private fun scaleDownIfNeeded(src: Bitmap, maxDim: Int): Bitmap {
            val longest = max(src.width, src.height)
            if (longest <= maxDim || maxDim <= 0) return src
            val ratio = maxDim.toFloat() / longest.toFloat()
            val nw = (src.width * ratio).toInt().coerceAtLeast(16)
            val nh = (src.height * ratio).toInt().coerceAtLeast(16)
            return Bitmap.createScaledBitmap(src, nw, nh, true)
        }
    }
}
