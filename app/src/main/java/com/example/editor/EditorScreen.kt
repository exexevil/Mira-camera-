package com.example.editor

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ImageFormatOption
import com.example.core.MiraHaptics
import com.example.data.PhotoVersionType
import com.example.filters.FilterProcessor
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraCardSurface
import com.example.ui.theme.MiraElevatedSurface
import com.example.ui.theme.MiraGlassBorder
import com.example.ui.theme.MiraGlassBorderSubtle
import com.example.ui.theme.MiraGlassDark
import com.example.ui.theme.MiraGlassIconButton
import com.example.ui.theme.MiraGlassPanel
import com.example.ui.theme.MiraGraphite
import com.example.ui.theme.MiraObsidian
import com.example.ui.theme.MiraOnAmber
import com.example.ui.theme.MiraOpticalSlider
import com.example.ui.theme.MiraTextMuted
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraTextSecondary
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    photoUri: Uri,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var showExportDialog by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }

    var previewScale by remember { mutableFloatStateOf(1f) }
    var previewOffset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(photoUri) {
        viewModel.loadImage(photoUri)
    }

    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MiraObsidian)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        // 1. Studio Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiraGlassIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
            )
            Spacer(Modifier.width(6.dp))
            MiraGlassIconButton(
                icon = Icons.AutoMirrored.Filled.Undo,
                contentDescription = "Undo",
                enabled = state.canUndo,
                tag = "editor_undo_button",
                onClick = {
                    viewModel.undo()
                    MiraHaptics.tick(context, state.settings.enableHaptics)
                },
            )
            MiraGlassIconButton(
                icon = Icons.AutoMirrored.Filled.Redo,
                contentDescription = "Redo",
                enabled = state.canRedo,
                tag = "editor_redo_button",
                onClick = {
                    viewModel.redo()
                    MiraHaptics.tick(context, state.settings.enableHaptics)
                },
            )
            Spacer(Modifier.weight(1f))
            MiraGlassIconButton(
                icon = Icons.Filled.BookmarkAdd,
                contentDescription = "Save as custom filter preset",
                onClick = { showSavePresetDialog = true },
            )
            MiraGlassIconButton(
                icon = Icons.Filled.RestartAlt,
                contentDescription = "Reset adjustments",
                enabled = !state.recipe.isIdentity,
                onClick = { viewModel.resetAll() },
            )
            Button(
                onClick = { showExportDialog = true },
                enabled = !state.isExporting && state.originalPreview != null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MiraAmber,
                    contentColor = MiraOnAmber,
                ),
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                modifier = Modifier
                    .padding(start = 4.dp)
                    .testTag("editor_export_button"),
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save", style = MaterialTheme.typography.labelLarge)
            }
        }

        // 2. Interactive Image Canvas (pinch-to-zoom, pan, press-and-hold Before/After compare)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MiraObsidian)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val next = (previewScale * zoom).coerceIn(1f, 4f)
                        previewScale = next
                        previewOffset = if (next > 1.05f) previewOffset + pan else Offset.Zero
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            viewModel.setCompareOriginal(true)
                            tryAwaitRelease()
                            viewModel.setCompareOriginal(false)
                        },
                        onDoubleTap = {
                            previewScale = 1f
                            previewOffset = Offset.Zero
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            val activeBitmap = if (state.compareOriginal) state.originalPreview else state.renderedPreview
            if (state.isLoading || activeBitmap == null) {
                CircularProgressIndicator(color = MiraAmber)
            } else {
                Image(
                    bitmap = activeBitmap.asImageBitmap(),
                    contentDescription = "Photo preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                        .graphicsLayer {
                            scaleX = previewScale
                            scaleY = previewScale
                            translationX = previewOffset.x
                            translationY = previewOffset.y
                        },
                )
            }

            if (state.isProcessing || state.isExporting) {
                CircularProgressIndicator(
                    color = MiraAmberBright,
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .size(20.dp),
                )
            }

            // Source version pills when editing a managed capture pair
            val linked = state.linkedVersion
            if (linked != null && linked.hasDerivative) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MiraGlassDark)
                        .border(0.75.dp, MiraGlassBorderSubtle, RoundedCornerShape(50))
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val activeStr = state.sourceUri?.toString()
                    EditorVersionPill("Original", activeStr == linked.originalUri) {
                        viewModel.switchVersionSource(PhotoVersionType.ORIGINAL)
                    }
                    if (!linked.aiEditedUri.isNullOrBlank()) {
                        EditorVersionPill("AI", activeStr == linked.aiEditedUri) {
                            viewModel.switchVersionSource(PhotoVersionType.AI_EDITED)
                        }
                    }
                    if (!linked.latestEditedUri.isNullOrBlank()) {
                        EditorVersionPill("Edited", activeStr == linked.latestEditedUri) {
                            viewModel.switchVersionSource(PhotoVersionType.EDITED)
                        }
                    }
                }
            }

            // Before / After indicator badge
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MiraGlassDark)
                    .border(0.75.dp, if (state.compareOriginal) MiraAmberBright else MiraGlassBorderSubtle, RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Compare,
                    contentDescription = null,
                    tint = if (state.compareOriginal) MiraAmberBright else MiraTextSecondary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = state.toastMessage ?: if (state.compareOriginal) "ORIGINAL" else "Hold to compare",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state.compareOriginal) MiraAmberBright else MiraTextSecondary,
                )
            }
        }

        // 3. Adjustment Workbench Panel
        MiraGlassPanel(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            backgroundColor = MiraGraphite,
            borderColor = MiraGlassBorder,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                // Tool Parameter Area
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (state.activeCategory == EditorCategory.AI) 204.dp else 172.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    when (state.activeCategory) {
                        EditorCategory.AI -> EditorAiWorkbenchPanel(
                            analysis = state.aiAnalysis,
                            isAnalyzing = state.isAnalyzingAi,
                            recipe = state.recipe,
                            onAutoEnhance = viewModel::applyAiAutoEnhance,
                            onAutoLight = viewModel::applyAiAutoLight,
                            onPortrait = viewModel::applyAiPortrait,
                            onBlemish = viewModel::applyAiBlemishCleanup,
                            onBlurPreset = viewModel::applyAiBlurPreset,
                            onNature = viewModel::applyAiNature,
                            onArchitecture = viewModel::applyAiArchitecture,
                            onPet = viewModel::applyAiPet,
                            onLowLight = viewModel::applyAiLowLight,
                            onSelectFace = viewModel::selectAiFace,
                            onUpdateSlider = { viewModel.updateRecipe(pushHistory = false, transform = it) },
                        )
                        EditorCategory.CROP -> CropTransformPanel(
                            recipe = state.recipe,
                            onUpdate = { viewModel.updateRecipe(transform = it) },
                        )
                        EditorCategory.LIGHT -> Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                        ) {
                            EditorSlider("Exposure", state.recipe.exposure, -1f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(exposure = v) }
                            }
                            EditorSlider("Brightness", state.recipe.brightness, -1f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(brightness = v) }
                            }
                            EditorSlider("Contrast", state.recipe.contrast, -1f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(contrast = v) }
                            }
                            EditorSlider("Highlights", state.recipe.highlights, -1f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(highlights = v) }
                            }
                            EditorSlider("Shadows", state.recipe.shadows, -1f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(shadows = v) }
                            }
                            EditorSlider("Whites", state.recipe.whites, -1f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(whites = v) }
                            }
                            EditorSlider("Blacks", state.recipe.blacks, -1f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(blacks = v) }
                            }
                        }
                        EditorCategory.COLOR -> Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                        ) {
                            EditorSlider("Saturation", state.recipe.saturation, -1f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(saturation = v) }
                            }
                            EditorSlider("Vibrance", state.recipe.vibrance, -1f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(vibrance = v) }
                            }
                            EditorSlider("Temperature", state.recipe.temperature, -1f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(temperature = v) }
                            }
                            EditorSlider("Tint", state.recipe.tint, -1f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(tint = v) }
                            }
                            EditorSlider("Hue", state.recipe.hue, -1f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(hue = v) }
                            }
                        }
                        EditorCategory.HSL -> {
                            val ch = state.selectedHslChannel
                            val adj = state.recipe.hsl[ch] ?: HslAdjustment()
                            Column {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(HslChannel.entries, key = { it.name }) { item ->
                                        val sel = item == ch
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(50))
                                                .background(if (sel) MiraElevatedSurface else MiraCardSurface)
                                                .border(
                                                    1.dp,
                                                    if (sel) Color(item.swatchHex) else MiraGlassBorderSubtle,
                                                    RoundedCornerShape(50),
                                                )
                                                .clickable { viewModel.selectHslChannel(item) }
                                                .padding(horizontal = 10.dp, vertical = 5.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(item.swatchHex))
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(item.label, style = MaterialTheme.typography.labelSmall, color = MiraTextPrimary)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                EditorSlider("Hue", adj.hueShift, -1f..1f) { v ->
                                    viewModel.updateRecipe(pushHistory = false) { r ->
                                        r.copy(hsl = r.hsl + (ch to adj.copy(hueShift = v)))
                                    }
                                }
                                EditorSlider("Sat", adj.saturation, -1f..1f) { v ->
                                    viewModel.updateRecipe(pushHistory = false) { r ->
                                        r.copy(hsl = r.hsl + (ch to adj.copy(saturation = v)))
                                    }
                                }
                                EditorSlider("Lum", adj.luminance, -1f..1f) { v ->
                                    viewModel.updateRecipe(pushHistory = false) { r ->
                                        r.copy(hsl = r.hsl + (ch to adj.copy(luminance = v)))
                                    }
                                }
                            }
                        }
                        EditorCategory.CURVE -> ToneCurvePanel(
                            recipe = state.recipe,
                            onUpdate = { viewModel.updateRecipe(pushHistory = false, transform = it) },
                        )
                        EditorCategory.EFFECTS -> Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                        ) {
                            EditorSlider("Vignette", state.recipe.vignette, 0f..0.85f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(vignette = v) }
                            }
                            EditorSlider("Film Grain", state.recipe.grain, 0f..0.45f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(grain = v) }
                            }
                            EditorSlider("Sharpen", state.recipe.sharpen, 0f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(sharpen = v) }
                            }
                            EditorSlider("Fade", state.recipe.fade, 0f..0.5f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(fade = v) }
                            }
                            EditorSlider("Clarity", state.recipe.clarity, -0.5f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(clarity = v) }
                            }
                            EditorSlider("Shadow Grade", state.recipe.gradeShadowHue, -1f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(gradeShadowHue = v) }
                            }
                            EditorSlider("Highlight Grade", state.recipe.gradeHighlightHue, -1f..1f) { v ->
                                viewModel.updateRecipe(pushHistory = false) { it.copy(gradeHighlightHue = v) }
                            }
                        }
                        EditorCategory.FILTERS -> {
                            val refThumb = remember(state.originalPreview) {
                                state.originalPreview?.let {
                                    android.graphics.Bitmap.createScaledBitmap(it, 120, 120, true).asImageBitmap()
                                } ?: FilterProcessor.createStudioReferenceBitmap(120).asImageBitmap()
                            }
                            Column {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(state.allFilters, key = { it.id }) { filter ->
                                        val isSel = filter.id == state.recipe.filterId
                                        val cf = remember(filter.id) {
                                            FilterProcessor.toComposeColorFilter(filter, filter.defaultIntensity)
                                        }
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .width(64.dp)
                                                .clickable {
                                                    viewModel.updateRecipe(pushHistory = true) {
                                                        it.copy(
                                                            filterId = filter.id,
                                                            filterIntensity = filter.defaultIntensity,
                                                        )
                                                    }
                                                },
                                        ) {
                                            Image(
                                                bitmap = refThumb,
                                                contentDescription = filter.name,
                                                contentScale = ContentScale.Crop,
                                                colorFilter = cf,
                                                modifier = Modifier
                                                    .size(58.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .border(
                                                        if (isSel) 2.dp else 0.75.dp,
                                                        if (isSel) MiraAmberBright else MiraGlassBorderSubtle,
                                                        RoundedCornerShape(10.dp),
                                                    ),
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                filter.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isSel) MiraAmberBright else MiraTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                                if (state.recipe.filterId != "natural_pure") {
                                    Spacer(Modifier.height(8.dp))
                                    EditorSlider("Intensity", state.recipe.filterIntensity, 0f..1f) { v ->
                                        viewModel.updateRecipe(pushHistory = false) { it.copy(filterIntensity = v) }
                                    }
                                }
                            }
                        }
                    }
                }

                // Category Tab Rail
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EditorCategory.entries.forEach { cat ->
                        val selected = cat == state.activeCategory
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) MiraAmber.copy(alpha = 0.22f) else MiraCardSurface)
                                .border(
                                    0.75.dp,
                                    if (selected) MiraAmber else MiraGlassBorderSubtle,
                                    RoundedCornerShape(50),
                                )
                                .clickable { viewModel.selectCategory(cat) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = cat.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) MiraAmberBright else MiraTextSecondary,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSavePresetDialog) {
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            containerColor = MiraCardSurface,
            title = { Text("Save Custom Filter", color = MiraTextPrimary) },
            text = {
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    label = { Text("Preset name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveCustomPreset(presetName)
                    presetName = ""
                    showSavePresetDialog = false
                }) {
                    Text("Save", color = MiraAmberBright)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) {
                    Text("Cancel", color = MiraTextPrimary)
                }
            },
        )
    }

    if (showExportDialog) {
        ExportCopyDialog(
            defaultScale = state.settings.editorDefaultExportScale,
            defaultQuality = state.settings.jpegQuality,
            defaultStripGps = state.settings.stripLocationOnExport,
            hasLinkedVersion = state.linkedVersion != null,
            onDismiss = { showExportDialog = false },
            onExport = { scale, quality, format, stripGps, share, setAsFinal ->
                showExportDialog = false
                viewModel.exportPhoto(scale, quality, format, stripGps, share, setAsFinal)
            },
        )
    }
}

@Composable
private fun CropTransformPanel(
    recipe: EditRecipe,
    onUpdate: ((EditRecipe) -> EditRecipe) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Aspect Ratio presets
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CropAspectPreset.entries.forEach { preset ->
                val sel = recipe.cropPreset == preset
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .background(if (sel) MiraAmber.copy(alpha = 0.22f) else MiraCardSurface)
                        .border(0.75.dp, if (sel) MiraAmber else MiraGlassBorderSubtle, RoundedCornerShape(50))
                        .clickable {
                            val inset = when (preset) {
                                CropAspectPreset.FREE, CropAspectPreset.ORIGINAL -> 0f
                                CropAspectPreset.SQUARE -> 0.1f
                                CropAspectPreset.SIXTEEN_NINE -> 0.18f
                                else -> 0.08f
                            }
                            onUpdate {
                                it.copy(
                                    cropPreset = preset,
                                    cropLeft = inset,
                                    cropRight = 1f - inset,
                                    cropTop = if (preset == CropAspectPreset.SIXTEEN_NINE) 0.2f else 0f,
                                    cropBottom = if (preset == CropAspectPreset.SIXTEEN_NINE) 0.8f else 1f,
                                )
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(preset.label, style = MaterialTheme.typography.labelMedium, color = if (sel) MiraAmberBright else MiraTextSecondary)
                }
            }
        }

        // Rotate / Flip actions
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            MiraGlassIconButton(
                icon = Icons.Filled.Rotate90DegreesCw,
                contentDescription = "Rotate 90 degrees",
                onClick = { onUpdate { it.copy(rotate90Steps = (it.rotate90Steps + 1) % 4) } },
            )
            MiraGlassIconButton(
                icon = Icons.Filled.Flip,
                contentDescription = "Flip horizontal",
                selected = recipe.flipHorizontal,
                onClick = { onUpdate { it.copy(flipHorizontal = !it.flipHorizontal) } },
            )
            Text(
                text = "Flip V",
                style = MaterialTheme.typography.labelMedium,
                color = if (recipe.flipVertical) MiraAmberBright else MiraTextSecondary,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .background(MiraCardSurface)
                    .clickable { onUpdate { it.copy(flipVertical = !it.flipVertical) } }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }

        EditorSlider(
            label = "Straighten",
            value = recipe.straightenDeg,
            range = -25f..25f,
            formatValue = { String.format(Locale.US, "%+.1f°", it) },
        ) { v -> onUpdate { it.copy(straightenDeg = v) } }
    }
}

@Composable
private fun ToneCurvePanel(
    recipe: EditRecipe,
    onUpdate: ((EditRecipe) -> EditRecipe) -> Unit,
) {
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // Live Curve Preview Graph
        Canvas(
            modifier = Modifier
                .size(132.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MiraCardSurface)
                .border(0.75.dp, MiraGlassBorderSubtle, RoundedCornerShape(12.dp))
                .padding(8.dp),
        ) {
            val lut = EditorProcessor.buildToneLut(recipe)
            drawLine(MiraGlassBorderSubtle, Offset(0f, size.height), Offset(size.width, 0f), 1.dp.toPx())
            val path = Path().apply {
                for (i in 0 until 256 step 4) {
                    val x = (i / 255f) * size.width
                    val y = size.height - (lut[i] / 255f) * size.height
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
            }
            drawPath(path, MiraAmberBright, style = Stroke(width = 2.dp.toPx()))
        }

        // Control sliders for shadows, midtones, highlights
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            EditorSlider("Blacks", recipe.curveBlacks, 0f..0.4f) { v -> onUpdate { it.copy(curveBlacks = v) } }
            EditorSlider("Shadows", recipe.curveShadows, 0f..0.6f) { v -> onUpdate { it.copy(curveShadows = v) } }
            EditorSlider("Midtones", recipe.curveMidtones, 0.2f..0.8f) { v -> onUpdate { it.copy(curveMidtones = v) } }
            EditorSlider("Highlights", recipe.curveHighlights, 0.4f..1f) { v -> onUpdate { it.copy(curveHighlights = v) } }
            EditorSlider("Whites", recipe.curveWhites, 0.6f..1f) { v -> onUpdate { it.copy(curveWhites = v) } }
        }
    }
}

@Composable
private fun EditorSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    formatValue: (Float) -> String = { String.format(Locale.US, "%+.0f", it * 100f) },
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MiraTextSecondary,
            modifier = Modifier.width(82.dp),
            maxLines = 1,
        )
        MiraOpticalSlider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = formatValue(value),
            style = MaterialTheme.typography.labelSmall,
            color = MiraAmberBright,
            modifier = Modifier.width(44.dp),
        )
    }
}

@Composable
private fun EditorVersionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .background(if (selected) MiraAmber.copy(alpha = 0.25f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MiraAmberBright else MiraTextSecondary,
        )
    }
}

@Composable
private fun ExportCopyDialog(
    defaultScale: Int,
    defaultQuality: Int,
    defaultStripGps: Boolean,
    hasLinkedVersion: Boolean,
    onDismiss: () -> Unit,
    onExport: (Int, Int, ImageFormatOption, Boolean, Boolean, Boolean) -> Unit,
) {
    var scale by remember { mutableIntStateOf(defaultScale) }
    var quality by remember { mutableIntStateOf(defaultQuality) }
    var format by remember { mutableStateOf(ImageFormatOption.JPEG) }
    var stripGps by remember { mutableStateOf(defaultStripGps) }
    var setAsFinal by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MiraCardSurface,
        title = { Text("Export Edited Copy", color = MiraTextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Original photo stays untouched (non-destructive).", style = MaterialTheme.typography.bodySmall, color = MiraTextSecondary)
                Text("Resolution: $scale%", style = MaterialTheme.typography.labelMedium, color = MiraAmberBright)
                MiraOpticalSlider(value = scale.toFloat(), onValueChange = { scale = it.roundToInt() }, valueRange = 25f..100f)
                Text("Quality: $quality%", style = MaterialTheme.typography.labelMedium, color = MiraAmberBright)
                MiraOpticalSlider(value = quality.toFloat(), onValueChange = { quality = it.roundToInt() }, valueRange = 60f..100f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ImageFormatOption.JPEG, ImageFormatOption.PNG).forEach { opt ->
                        val sel = opt == format
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .background(if (sel) MiraAmber.copy(alpha = 0.22f) else MiraElevatedSurface)
                                .border(0.75.dp, if (sel) MiraAmber else MiraGlassBorderSubtle, RoundedCornerShape(50))
                                .clickable { format = opt }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(opt.label, style = MaterialTheme.typography.labelMedium, color = if (sel) MiraAmberBright else MiraTextSecondary)
                        }
                    }
                }
                if (hasLinkedVersion) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Set as Final version", style = MaterialTheme.typography.bodySmall, color = MiraTextPrimary)
                            Text("Display this copy by default in Gallery", style = MaterialTheme.typography.labelSmall, color = MiraTextMuted)
                        }
                        Switch(
                            checked = setAsFinal,
                            onCheckedChange = { setAsFinal = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = MiraAmberBright, checkedTrackColor = MiraAmber.copy(alpha = 0.45f)),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Remove location metadata", style = MaterialTheme.typography.bodySmall, color = MiraTextPrimary, modifier = Modifier.weight(1f))
                    Switch(
                        checked = stripGps,
                        onCheckedChange = { stripGps = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = MiraAmberBright, checkedTrackColor = MiraAmber.copy(alpha = 0.45f)),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { onExport(scale, quality, format, stripGps, true, setAsFinal) }) {
                Icon(Icons.Filled.Share, null, modifier = Modifier.size(16.dp), tint = MiraTextPrimary)
                Spacer(Modifier.width(4.dp))
                Text("Share", color = MiraTextPrimary)
            }
        },
        confirmButton = {
            Button(
                onClick = { onExport(scale, quality, format, stripGps, false, setAsFinal) },
                colors = ButtonDefaults.buttonColors(containerColor = MiraAmber, contentColor = MiraOnAmber),
            ) {
                Text("Save Copy")
            }
        },
    )
}
