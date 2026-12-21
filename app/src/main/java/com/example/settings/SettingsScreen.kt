package com.example.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ai.AIProcessingQuality
import com.example.ai.AIStrengthMode
import com.example.ai.BlurPreset
import com.example.core.AspectRatioOption
import com.example.core.GalleryLayoutMode
import com.example.core.GridOverlayType
import com.example.core.ImageFormatOption
import com.example.core.LocationHelper
import com.example.core.PermissionsHelper
import com.example.core.VolumeKeyAction
import com.example.filters.MiraFilterCatalog
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraCardSurface
import com.example.ui.theme.MiraGlassBorderSubtle
import com.example.ui.theme.MiraGlassIconButton
import com.example.ui.theme.MiraGraphite
import com.example.ui.theme.MiraHairline
import com.example.ui.theme.MiraOpticalSlider
import com.example.ui.theme.MiraTextMuted
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraTextSecondary
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var permissionRefreshTick by remember { mutableIntStateOf(0) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        permissionRefreshTick++
        val granted = results.values.any { it }
        viewModel.update { it.copy(savePhotoLocation = granted) }
    }

    val locationStatus = remember(settings.savePhotoLocation, permissionRefreshTick) {
        LocationHelper.inspectStatus(context, settings.savePhotoLocation)
    }

    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MiraGraphite)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiraGlassIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tag = "settings_back_button",
                onClick = onBack,
            )
            Spacer(Modifier.width(10.dp))
            Text("Settings", style = MaterialTheme.typography.headlineSmall, color = MiraTextPrimary)
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SettingsSection("CAMERA & CAPTURE") {
                    CycleSettingRow("Aspect Ratio", settings.aspectRatio.label) {
                        val all = AspectRatioOption.entries
                        val next = all[(all.indexOf(settings.aspectRatio) + 1) % all.size]
                        viewModel.update { it.copy(aspectRatio = next) }
                    }
                    Divider()
                    CycleSettingRow("Image Format", settings.imageFormat.label) {
                        val all = ImageFormatOption.entries
                        val next = all[(all.indexOf(settings.imageFormat) + 1) % all.size]
                        viewModel.update { it.copy(imageFormat = next) }
                    }
                    Divider()
                    CycleSettingRow("Default Timer", if (settings.timerSeconds == 0) "Off" else "${settings.timerSeconds}s") {
                        val opts = listOf(0, 3, 5, 10)
                        val next = opts[(opts.indexOf(settings.timerSeconds) + 1) % opts.size]
                        viewModel.update { it.copy(timerSeconds = next) }
                    }
                    Divider()
                    SliderSettingRow("JPEG Quality", "${settings.jpegQuality}%", settings.jpegQuality.toFloat(), 60f..100f) { v ->
                        viewModel.update { it.copy(jpegQuality = v.roundToInt()) }
                    }
                    Divider()
                    ToggleSettingRow("High Quality Capture", "Prioritize detail over shot latency", settings.highQualityCapture) { v ->
                        viewModel.update { it.copy(highQualityCapture = v) }
                    }
                    Divider()
                    ToggleSettingRow("Mirror Front Camera", "Save selfies matching the preview", settings.mirrorFrontCamera) { v ->
                        viewModel.update { it.copy(mirrorFrontCamera = v) }
                    }
                    Divider()
                    InfoSettingRow("Save Location", settings.saveLocationFolder)
                }
            }

            item {
                SettingsSection("OVERLAYS & PRO TOOLS") {
                    CycleSettingRow("Composition Grid", settings.gridOverlay.label) {
                        val all = GridOverlayType.entries
                        val next = all[(all.indexOf(settings.gridOverlay) + 1) % all.size]
                        viewModel.update { it.copy(gridOverlay = next) }
                    }
                    Divider()
                    ToggleSettingRow("Face Tracking", "On-device real-time yellow face outline", settings.faceTrackingEnabled) { v ->
                        viewModel.update { it.copy(faceTrackingEnabled = v) }
                    }
                    Divider()
                    ToggleSettingRow("Face-Priority Focus", "Gently meter exposure & focus on faces", settings.facePriorityFocus) { v ->
                        viewModel.update { it.copy(facePriorityFocus = v) }
                    }
                    Divider()
                    ToggleSettingRow("Live Histogram", "Real-time RGB & luminance distribution", settings.showHistogram) { v ->
                        viewModel.update { it.copy(showHistogram = v) }
                    }
                    Divider()
                    ToggleSettingRow("Focus Peaking", "Highlight crisp in-focus edges", settings.showFocusPeaking) { v ->
                        viewModel.update { it.copy(showFocusPeaking = v) }
                    }
                    Divider()
                    ToggleSettingRow("Zebra Exposure Warnings", "Mark blown highlights over 95%", settings.showZebraStripes) { v ->
                        viewModel.update { it.copy(showZebraStripes = v) }
                    }
                    Divider()
                    ToggleSettingRow("Horizon Level", "Live accelerometer tilt indicator", settings.showHorizonLevel) { v ->
                        viewModel.update { it.copy(showHorizonLevel = v) }
                    }
                    Divider()
                    ToggleSettingRow("Auto-Level Highlight", "Glow emerald when perfectly level", settings.autoLevelAssist) { v ->
                        viewModel.update { it.copy(autoLevelAssist = v) }
                    }
                }
            }

            item {
                SettingsSection("MIRA SMART AI (ON-DEVICE)") {
                    CycleSettingRow("AI Processing Mode", settings.aiMasterMode.label) {
                        val all = AIStrengthMode.entries
                        val next = all[(all.indexOf(settings.aiMasterMode) + 1) % all.size]
                        viewModel.update { it.copy(aiMasterMode = next) }
                    }
                    Divider()
                    ToggleSettingRow("Scene Recognition", "Hybrid ML + colour/lighting scene detection", settings.aiSceneRecognition) { v ->
                        viewModel.update { it.copy(aiSceneRecognition = v) }
                    }
                    Divider()
                    ToggleSettingRow("Auto Lighting", "Balanced single-frame exposure, shadows & WB", settings.aiAutoLighting) { v ->
                        viewModel.update { it.copy(aiAutoLighting = v) }
                    }
                    Divider()
                    ToggleSettingRow("Face-Aware Enhancement", "Natural portrait lighting & gentle tone evening", settings.aiFaceEnhancement) { v ->
                        viewModel.update { it.copy(aiFaceEnhancement = v) }
                    }
                    Divider()
                    ToggleSettingRow("Natural Blemish Cleanup", "Optional texture- & freckle-safe spot cleanup", settings.aiBlemishCleanup) { v ->
                        viewModel.update { it.copy(aiBlemishCleanup = v) }
                    }
                    Divider()
                    ToggleSettingRow("Smart Background Blur", "Auto bokeh when a clear subject is detected", settings.aiSmartBackgroundBlur) { v ->
                        viewModel.update { it.copy(aiSmartBackgroundBlur = v) }
                    }
                    Divider()
                    CycleSettingRow("Blur Preset", settings.aiBlurPreset.label) {
                        val all = BlurPreset.entries
                        val next = all[(all.indexOf(settings.aiBlurPreset) + 1) % all.size]
                        viewModel.update { it.copy(aiBlurPreset = next) }
                    }
                    Divider()
                    ToggleSettingRow("Nature Enhancement", "Balanced foliage, sky depth & haze control", settings.aiNatureEnhancement) { v ->
                        viewModel.update { it.copy(aiNatureEnhancement = v) }
                    }
                    Divider()
                    ToggleSettingRow("Architecture Enhancement", "Realistic material tones & crisp detail", settings.aiArchitectureEnhancement) { v ->
                        viewModel.update { it.copy(aiArchitectureEnhancement = v) }
                    }
                    Divider()
                    ToggleSettingRow("Low-Light Enhancement", "Shadow recovery & chroma noise reduction", settings.aiLowLightEnhancement) { v ->
                        viewModel.update { it.copy(aiLowLightEnhancement = v) }
                    }
                    Divider()
                    CycleSettingRow("AI Processing Quality", settings.aiProcessingQuality.label) {
                        val all = AIProcessingQuality.entries
                        val next = all[(all.indexOf(settings.aiProcessingQuality) + 1) % all.size]
                        viewModel.update { it.copy(aiProcessingQuality = next) }
                    }
                    Divider()
                    ToggleSettingRow("Battery-Saving AI Mode", "Limits working resolution for faster captures", settings.aiBatterySaving) { v ->
                        viewModel.update { it.copy(aiBatterySaving = v) }
                    }
                    Divider()
                    InfoSettingRow("Face Detection 16.1.7", "Bundled Offline")
                    Divider()
                    InfoSettingRow("Selfie Segmentation 16.0", "Bundled Offline")
                    Divider()
                    InfoSettingRow("Image Labeling 17.0.9", "Bundled Offline")
                    Divider()
                    InfoSettingRow("Object Detection 17.0.2", "Bundled Offline")
                }
            }

            item {
                SettingsSection("FILTERS") {
                    val active = MiraFilterCatalog.byId(settings.defaultFilterId)
                    CycleSettingRow("Default Filter", active.name) {
                        val list = MiraFilterCatalog.presets
                        val idx = list.indexOfFirst { it.id == settings.defaultFilterId }.coerceAtLeast(0)
                        val next = list[(idx + 1) % list.size]
                        viewModel.update { it.copy(defaultFilterId = next.id) }
                    }
                    Divider()
                    SliderSettingRow(
                        "Default Intensity",
                        "${(settings.defaultFilterIntensity * 100).roundToInt()}%",
                        settings.defaultFilterIntensity,
                        0f..1f,
                    ) { v ->
                        viewModel.update { it.copy(defaultFilterIntensity = v) }
                    }
                }
            }

            item {
                SettingsSection("GALLERY & EDITOR") {
                    CycleSettingRow("Gallery Layout", settings.galleryLayout.label) {
                        val next = if (settings.galleryLayout == GalleryLayoutMode.GRID) GalleryLayoutMode.MASONRY else GalleryLayoutMode.GRID
                        viewModel.update { it.copy(galleryLayout = next) }
                    }
                    Divider()
                    SliderSettingRow("Grid Density", "${settings.galleryColumns} cols", settings.galleryColumns.toFloat(), 2f..5f) { v ->
                        viewModel.update { it.copy(galleryColumns = v.roundToInt()) }
                    }
                    Divider()
                    SliderSettingRow("Default Export Scale", "${settings.editorDefaultExportScale}%", settings.editorDefaultExportScale.toFloat(), 25f..100f) { v ->
                        viewModel.update { it.copy(editorDefaultExportScale = v.roundToInt()) }
                    }
                }
            }

            item {
                SettingsSection("GESTURES & FEEDBACK") {
                    CycleSettingRow("Volume Key Action", settings.volumeKeyAction.label) {
                        val all = VolumeKeyAction.entries
                        val next = all[(all.indexOf(settings.volumeKeyAction) + 1) % all.size]
                        viewModel.update { it.copy(volumeKeyAction = next) }
                    }
                    Divider()
                    ToggleSettingRow("Advanced Gestures", "AE/AF long-press lock & vertical zoom", settings.enableAdvancedGestures) { v ->
                        viewModel.update { it.copy(enableAdvancedGestures = v) }
                    }
                    Divider()
                    ToggleSettingRow("Swipe Mode Switch", "Swipe horizontally on viewfinder", settings.enableSwipeModeSwitch) { v ->
                        viewModel.update { it.copy(enableSwipeModeSwitch = v) }
                    }
                    Divider()
                    ToggleSettingRow("Double-Tap Zoom Reset", "Double-tap preview to return to 1×", settings.enableDoubleTapZoomReset) { v ->
                        viewModel.update { it.copy(enableDoubleTapZoomReset = v) }
                    }
                    Divider()
                    ToggleSettingRow("Hold Shutter for Burst", "Capture a rapid sequence on hold", settings.enableHoldBurst) { v ->
                        viewModel.update { it.copy(enableHoldBurst = v) }
                    }
                    Divider()
                    ToggleSettingRow("Haptic Feedback", "Subtle tactile ticks on optical controls", settings.enableHaptics) { v ->
                        viewModel.update { it.copy(enableHaptics = v) }
                    }
                    Divider()
                    ToggleSettingRow("Interface Animations", "Smooth transitions & spring motion", settings.enableAnimations) { v ->
                        viewModel.update { it.copy(enableAnimations = v) }
                    }
                }
            }

            item {
                SettingsSection("PRIVACY & METADATA") {
                    ToggleSettingRow(
                        title = "Save Photo Location",
                        subtitle = "Foreground-only GPS stored strictly inside local EXIF tags. Never uploaded.",
                        checked = settings.savePhotoLocation,
                    ) { enable ->
                        if (!enable) {
                            viewModel.update { it.copy(savePhotoLocation = false) }
                        } else if (PermissionsHelper.hasLocationPermission(context)) {
                            permissionRefreshTick++
                            viewModel.update { it.copy(savePhotoLocation = true) }
                        } else {
                            locationPermissionLauncher.launch(PermissionsHelper.requiredLocationPermissions())
                        }
                    }
                    Divider()
                    InfoSettingRow("Location Status", locationStatus.label)
                    Divider()
                    ToggleSettingRow("Preserve EXIF Metadata", "Keep capture date, time, camera, and ISO tags", settings.preserveExif) { v ->
                        viewModel.update { it.copy(preserveExif = v) }
                    }
                    Divider()
                    ToggleSettingRow("Strip Location on Export", "Remove GPS tags when saving edited copies", settings.stripLocationOnExport) { v ->
                        viewModel.update { it.copy(stripLocationOnExport = v) }
                    }
                    Divider()
                    InfoSettingRow("Cloud Uploads", "None — 100% On-Device")
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MiraCardSurface)
                        .border(0.75.dp, MiraGlassBorderSubtle, RoundedCornerShape(18.dp))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.mira_camera_icon_1797847663556),
                        contentDescription = "MIRA Camera",
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("MIRA Camera", style = MaterialTheme.typography.titleMedium, color = MiraTextPrimary)
                        Text("Version 1.2.0 • On-Device AI & Optical Engine", style = MaterialTheme.typography.bodySmall, color = MiraTextSecondary)
                        Text("No account • Zero tracking • Zero cloud uploads", style = MaterialTheme.typography.labelSmall, color = MiraAmberBright)
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MiraAmberBright,
            modifier = Modifier.padding(start = 6.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MiraCardSurface)
                .border(0.75.dp, MiraGlassBorderSubtle, RoundedCornerShape(18.dp)),
            content = content,
        )
    }
}

@Composable
private fun ToggleSettingRow(title: String, subtitle: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MiraTextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MiraTextSecondary)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MiraAmberBright,
                checkedTrackColor = MiraAmber.copy(alpha = 0.45f),
            ),
        )
    }
}

@Composable
private fun CycleSettingRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MiraTextPrimary, modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(MiraAmber.copy(alpha = 0.16f))
                .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Text(value, style = MaterialTheme.typography.labelMedium, color = MiraAmberBright)
        }
    }
}

@Composable
private fun SliderSettingRow(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MiraTextPrimary, modifier = Modifier.weight(1f))
            Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = MiraAmberBright)
        }
        MiraOpticalSlider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun InfoSettingRow(title: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MiraTextPrimary, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelMedium, color = MiraTextMuted)
    }
}

@Composable
private fun Divider() {
    HorizontalDivider(color = MiraHairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
}
