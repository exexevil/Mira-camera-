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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ai.AIPerformanceMode
import com.example.ai.AIProcessingQuality
import com.example.ai.AIScheduler
import com.example.ai.AIStrengthMode
import com.example.ai.BlurPreset
import com.example.ai.HardwareCapabilityInspector
import com.example.ai.ThermalAndMemoryMonitor
import com.example.core.AspectRatioOption
import com.example.core.CrashDiagnostics
import com.example.core.GalleryLayoutMode
import com.example.core.GridOverlayType
import com.example.core.ImageFormatOption
import com.example.core.LocationHelper
import com.example.core.PermissionsHelper
import com.example.core.VolumeKeyAction
import com.example.documents.DocFilter
import com.example.documents.PdfPageSize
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
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val health by ThermalAndMemoryMonitor.snapshot.collectAsStateWithLifecycle()
    val metrics by AIScheduler.metrics.collectAsStateWithLifecycle()
    var permissionRefreshTick by remember { mutableIntStateOf(0) }

    val hw = remember(context) { HardwareCapabilityInspector.inspect(context) }
    val exitReasons = remember(context) { CrashDiagnostics.recentExitReasons(context, maxResults = 3) }
    val recentEvents = remember { CrashDiagnostics.recentEvents().take(4) }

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
            // 1. Camera
            item {
                SettingsSection("1. CAMERA") {
                    CycleSettingRow("Aspect Ratio", settings.aspectRatio.label) {
                        val all = AspectRatioOption.entries
                        viewModel.update { it.copy(aspectRatio = all[(all.indexOf(settings.aspectRatio) + 1) % all.size]) }
                    }
                    Divider()
                    CycleSettingRow("Default Timer", if (settings.timerSeconds == 0) "Off" else "${settings.timerSeconds}s") {
                        val opts = listOf(0, 3, 5, 10)
                        viewModel.update { it.copy(timerSeconds = opts[(opts.indexOf(settings.timerSeconds) + 1) % opts.size]) }
                    }
                    Divider()
                    ToggleSettingRow("Mirror Front Camera", "Save selfies matching the preview", settings.mirrorFrontCamera) { v ->
                        viewModel.update { it.copy(mirrorFrontCamera = v) }
                    }
                    Divider()
                    InfoSettingRow("Save Folder", settings.saveLocationFolder)
                }
            }

            // 2. Capture & Photo Quality
            item {
                SettingsSection("2. CAPTURE & PHOTO QUALITY") {
                    CycleSettingRow("Image Format", settings.imageFormat.label) {
                        val all = ImageFormatOption.entries
                        viewModel.update { it.copy(imageFormat = all[(all.indexOf(settings.imageFormat) + 1) % all.size]) }
                    }
                    Divider()
                    SliderSettingRow("JPEG Quality", "${settings.jpegQuality}%", settings.jpegQuality.toFloat(), 60f..100f) { v ->
                        viewModel.update { it.copy(jpegQuality = v.roundToInt()) }
                    }
                    Divider()
                    ToggleSettingRow("High Quality Capture", "Highest sensor resolution & detail", settings.highQualityCapture) { v ->
                        viewModel.update { it.copy(highQualityCapture = v) }
                    }
                    Divider()
                    InfoSettingRow("Untouched Original Path", "Bypass JPEG recompression")
                }
            }

            // 3. Overlays & Pro Tools
            item {
                SettingsSection("3. OVERLAYS & PRO TOOLS") {
                    CycleSettingRow("Composition Grid", settings.gridOverlay.label) {
                        val all = GridOverlayType.entries
                        viewModel.update { it.copy(gridOverlay = all[(all.indexOf(settings.gridOverlay) + 1) % all.size]) }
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
                    ToggleSettingRow("Live Histogram", "Real-time RGB • Y distribution", settings.showHistogram) { v ->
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

            // 4. Smart AI (On-Device)
            item {
                SettingsSection("4. SMART AI (ON-DEVICE)") {
                    CycleSettingRow("AI Processing Mode", settings.aiMasterMode.label) {
                        val all = AIStrengthMode.entries
                        viewModel.update { it.copy(aiMasterMode = all[(all.indexOf(settings.aiMasterMode) + 1) % all.size]) }
                    }
                    Divider()
                    ToggleSettingRow("Scene Recognition", "Hybrid ML + photometric scene classification", settings.aiSceneRecognition) { v ->
                        viewModel.update { it.copy(aiSceneRecognition = v) }
                    }
                    Divider()
                    ToggleSettingRow("Auto Lighting", "Balanced single-frame exposure, shadows & WB", settings.aiAutoLighting) { v ->
                        viewModel.update { it.copy(aiAutoLighting = v) }
                    }
                    Divider()
                    ToggleSettingRow("Face-Aware Enhancement", "Natural portrait lighting & tone evening", settings.aiFaceEnhancement) { v ->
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
                        viewModel.update { it.copy(aiBlurPreset = all[(all.indexOf(settings.aiBlurPreset) + 1) % all.size]) }
                    }
                    Divider()
                    ToggleSettingRow("Nature Enhancement", "Balanced foliage, sky depth & haze control", settings.aiNatureEnhancement) { v ->
                        viewModel.update { it.copy(aiNatureEnhancement = v) }
                    }
                    Divider()
                    ToggleSettingRow("Architecture Enhancement", "Realistic tones & crisp detail", settings.aiArchitectureEnhancement) { v ->
                        viewModel.update { it.copy(aiArchitectureEnhancement = v) }
                    }
                    Divider()
                    ToggleSettingRow("Low-Light Enhancement", "Shadow recovery & chroma noise reduction", settings.aiLowLightEnhancement) { v ->
                        viewModel.update { it.copy(aiLowLightEnhancement = v) }
                    }
                }
            }

            // 5. Hardware, Thermal & Performance
            item {
                SettingsSection("5. HARDWARE, THERMAL & PERFORMANCE") {
                    CycleSettingRow("Performance Mode", settings.aiPerformanceMode.label) {
                        val all = AIPerformanceMode.entries
                        val next = all[(all.indexOf(settings.aiPerformanceMode) + 1) % all.size]
                        ThermalAndMemoryMonitor.setUserPerformanceMode(next)
                        viewModel.update { it.copy(aiPerformanceMode = next) }
                    }
                    Divider()
                    CycleSettingRow("AI Inference Quality", settings.aiProcessingQuality.label) {
                        val all = AIProcessingQuality.entries
                        viewModel.update { it.copy(aiProcessingQuality = all[(all.indexOf(settings.aiProcessingQuality) + 1) % all.size]) }
                    }
                    Divider()
                    ToggleSettingRow("Battery-Saving AI Mode", "Uses compact inference for cooler captures", settings.aiBatterySaving) { v ->
                        viewModel.update { it.copy(aiBatterySaving = v) }
                    }
                    Divider()
                    InfoSettingRow("Active Adaptive Profile", health.activeProfile.label)
                    Divider()
                    InfoSettingRow("Thermal Status", health.thermalState.label)
                    Divider()
                    InfoSettingRow(
                        "Thermal Headroom (API 30+)",
                        if (health.thermalHeadroom.isNaN()) "Unavailable" else String.format(Locale.US, "%.2f (1.0=limit)", health.thermalHeadroom),
                    )
                    Divider()
                    InfoSettingRow("Battery Saver", if (health.isBatterySaver) "Active" else "Off")
                    Divider()
                    InfoSettingRow("CPU / ABI", "${hw.cpuCores} cores • ${hw.abi}")
                    Divider()
                    InfoSettingRow("RAM / Heap Budget", "${hw.totalRamMb} MB • ${hw.heapBudgetMb} MB class")
                    Divider()
                    InfoSettingRow("Live Java Heap", "${HardwareCapabilityInspector.usedHeapMb()} / ${HardwareCapabilityInspector.maxHeapMb()} MB")
                    Divider()
                    InfoSettingRow("Graphics", "${hw.glesVersionLabel} • Vulkan: ${if (hw.supportsVulkan) "Yes" else "No"}")
                    Divider()
                    InfoSettingRow("Active Backend", hw.activeBackendLabel)
                }
            }

            // 6. Document Scanner & PDF
            item {
                SettingsSection("6. DOCUMENT SCANNER & PDF") {
                    ToggleSettingRow("Page Edge Detection", "Highlight detected paper borders live", settings.docPageDetection) { v ->
                        viewModel.update { it.copy(docPageDetection = v) }
                    }
                    Divider()
                    ToggleSettingRow("Auto-Capture Steady Page", "Capture automatically once corners stabilize", settings.docAutoCapture) { v ->
                        viewModel.update { it.copy(docAutoCapture = v) }
                    }
                    Divider()
                    CycleSettingRow("Default Scan Filter", DocFilter.fromId(settings.docDefaultFilter).label) {
                        val all = DocFilter.entries
                        val curr = DocFilter.fromId(settings.docDefaultFilter)
                        val next = all[(all.indexOf(curr) + 1) % all.size]
                        viewModel.update { it.copy(docDefaultFilter = next.id) }
                    }
                    Divider()
                    CycleSettingRow("PDF Page Size", PdfPageSize.fromId(settings.docPdfPageSize).label) {
                        val all = PdfPageSize.entries
                        val curr = PdfPageSize.fromId(settings.docPdfPageSize)
                        val next = all[(all.indexOf(curr) + 1) % all.size]
                        viewModel.update { it.copy(docPdfPageSize = next.id) }
                    }
                    Divider()
                    InfoSettingRow("Save Folder", settings.docSaveFolder)
                    Divider()
                    InfoSettingRow("Offline OCR Script", "Latin only (Bengali not bundled)")
                }
            }

            // 7. Filters
            item {
                SettingsSection("7. FILTERS") {
                    val active = MiraFilterCatalog.byId(settings.defaultFilterId)
                    CycleSettingRow("Default Filter", active.name) {
                        val list = MiraFilterCatalog.presets
                        val idx = list.indexOfFirst { it.id == settings.defaultFilterId }.coerceAtLeast(0)
                        viewModel.update { it.copy(defaultFilterId = list[(idx + 1) % list.size].id) }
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

            // 8. Gallery & Editor
            item {
                SettingsSection("8. GALLERY & EDITOR") {
                    CycleSettingRow("Gallery Layout", settings.galleryLayout.label) {
                        val next = if (settings.galleryLayout == GalleryLayoutMode.GRID) GalleryLayoutMode.MASONRY else GalleryLayoutMode.GRID
                        viewModel.update { it.copy(galleryLayout = next) }
                    }
                    Divider()
                    SliderSettingRow("Grid Density", "${settings.galleryColumns} cols", settings.galleryColumns.toFloat(), 2f..5f) { v ->
                        viewModel.update { it.copy(galleryColumns = v.roundToInt()) }
                    }
                    Divider()
                    ToggleSettingRow("Auto-Play Videos", "Play videos when opened in full-screen viewer", settings.galleryAutoPlayVideos) { v ->
                        viewModel.update { it.copy(galleryAutoPlayVideos = v) }
                    }
                    Divider()
                    SliderSettingRow("Editor Export Scale", "${settings.editorDefaultExportScale}%", settings.editorDefaultExportScale.toFloat(), 25f..100f) { v ->
                        viewModel.update { it.copy(editorDefaultExportScale = v.roundToInt()) }
                    }
                }
            }

            // 9. Gestures & Feedback
            item {
                SettingsSection("9. GESTURES & FEEDBACK") {
                    CycleSettingRow("Volume Key Action", settings.volumeKeyAction.label) {
                        val all = VolumeKeyAction.entries
                        viewModel.update { it.copy(volumeKeyAction = all[(all.indexOf(settings.volumeKeyAction) + 1) % all.size]) }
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

            // 10. Privacy & Metadata
            item {
                SettingsSection("10. PRIVACY & METADATA") {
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

            // 11. Diagnostics, Models & About
            item {
                SettingsSection("11. DIAGNOSTICS, MODELS & ABOUT") {
                    InfoSettingRow("Scheduler Completed", "${metrics.completedJobs} (${metrics.failedJobs} err)")
                    Divider()
                    InfoSettingRow("Last Task / Peak", "${metrics.lastDurationMs} ms / ${metrics.peakDurationMs} ms")
                    Divider()
                    InfoSettingRow("Last Trim Memory", health.lastTrimLabel)
                    Divider()
                    InfoSettingRow("Face Detection 16.1.7", "Bundled Offline")
                    Divider()
                    InfoSettingRow("Selfie Segmentation 16.0", "Bundled Offline")
                    Divider()
                    InfoSettingRow("Image Labeling 17.0.9", "Bundled Offline")
                    Divider()
                    InfoSettingRow("Object Detection 17.0.2", "Bundled Offline")
                    Divider()
                    InfoSettingRow("Text Recognition 16.0.1", "Bundled Offline (Latin)")
                    if (exitReasons.isNotEmpty()) {
                        Divider()
                        InfoSettingRow("Last OS Exit Reason", exitReasons.first().reasonLabel)
                    }
                    if (recentEvents.isNotEmpty()) {
                        Divider()
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Text("Recent Local Events", style = MaterialTheme.typography.labelSmall, color = MiraAmberBright)
                            recentEvents.forEach { ev ->
                                Text(ev.formatted(), style = MaterialTheme.typography.bodySmall, color = MiraTextMuted)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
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
                        Text("Version 1.3.0 • Adaptive AI, Scanner & Optical Engine", style = MaterialTheme.typography.bodySmall, color = MiraTextSecondary)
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
