package com.example.camera

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.RenderEffect
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.core.MiraHaptics
import com.example.core.PermissionsHelper
import com.example.filters.FilterProcessor
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraGlassBorder
import com.example.ui.theme.MiraGlassBorderSubtle
import com.example.ui.theme.MiraGlassDark
import com.example.ui.theme.MiraGlassIconButton
import com.example.ui.theme.MiraGlassPanel
import com.example.ui.theme.MiraGraphite
import com.example.ui.theme.MiraObsidian
import com.example.ui.theme.MiraOnAmber
import com.example.ui.theme.MiraPillBadge
import com.example.ui.theme.MiraRecordRed
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraMotion
import com.example.ui.theme.MiraTextSecondary
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.atan2

@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    onOpenGallery: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenScanner: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(PermissionsHelper.hasCameraPermission(context))
    }
    var hasAudioPermission by remember {
        mutableStateOf(PermissionsHelper.hasAudioPermission(context))
    }

    // Android Settings can change permissions while this screen remains on the back stack.
    // Re-check on resume so the camera gate does not remain stale after the user returns.
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = PermissionsHelper.hasCameraPermission(context)
                hasAudioPermission = PermissionsHelper.hasAudioPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (granted) viewModel.initializeEngine()
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
    }

    LaunchedEffect(hasCameraPermission) {
        if (hasCameraPermission) {
            viewModel.initializeEngine()
            viewModel.refreshLastThumbnail()
        }
    }

    // Request microphone when switching to Video mode for the first time
    LaunchedEffect(state.mode) {
        if (state.mode == ShootingMode.VIDEO && !hasAudioPermission && hasCameraPermission) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Device accelerometer for real-time Horizon Level overlay
    DisposableEffect(state.settings.showHorizonLevel) {
        if (!state.settings.showHorizonLevel) return@DisposableEffect onDispose {}
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val accel = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val ax = event.values[0]
                val ay = event.values[1]
                val deg = Math.toDegrees(atan2(ax.toDouble(), ay.toDouble())).toFloat()
                viewModel.updateLevelDegrees(deg)
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (accel != null) {
            sm.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose { sm?.unregisterListener(listener) }
    }

    if (!hasCameraPermission) {
        CameraPermissionGate(
            onGrantClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
            onOpenSettings = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
                context.startActivity(intent)
            },
            onOpenGallery = onOpenGallery,
        )
        return
    }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    var filterPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewViewSize by remember { mutableStateOf(0 to 0) }
    var isLandscapeFrame by remember { mutableStateOf(false) }
    var lastFaceMeterTimeMs by remember { mutableLongStateOf(0L) }

    // Take one preview sample after the drawer finishes entering. Continuous PreviewView
    // readbacks every 1.4 seconds were doing unnecessary GPU-to-CPU copies while the drawer
    // was closed and could interrupt scrolling/animations on low-memory devices.
    LaunchedEffect(state.isReady, state.showFilterDrawer) {
        if (!state.isReady || !state.showFilterDrawer) return@LaunchedEffect

        repeat(2) {
            delay(260L)
            val bmp = previewView.bitmap
            if (bmp != null && bmp.width > 16 && bmp.height > 16) {
                runCatching {
                    val scaled = Bitmap.createScaledBitmap(bmp, 128, 128, true)
                    val old = filterPreviewBitmap
                    filterPreviewBitmap = scaled
                    if (old != null && old !== scaled && !old.isRecycled) {
                        old.recycle()
                    }
                }
                if (!bmp.isRecycled && bmp !== filterPreviewBitmap) {
                    bmp.recycle()
                }
                return@LaunchedEffect
            }
            bmp?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            filterPreviewBitmap?.takeIf { !it.isRecycled }?.recycle()
            filterPreviewBitmap = null
        }
    }

    val frameAnalyzer = remember {
        MiraFrameAnalyzer(
            isFaceTrackingEnabled = {
                val s = viewModel.uiState.value
                s.settings.faceTrackingEnabled && s.mode != ShootingMode.VIDEO
            },
            isHistogramEnabled = { viewModel.uiState.value.settings.showHistogram },
            isPeakingEnabled = { viewModel.uiState.value.settings.showFocusPeaking },
            isZebraEnabled = { viewModel.uiState.value.settings.showZebraStripes },
            isSceneHintEnabled = {
                val s = viewModel.uiState.value
                s.settings.aiMasterMode != com.example.ai.AIStrengthMode.OFF &&
                    s.settings.aiSceneRecognition &&
                    s.mode != ShootingMode.VIDEO
            },
            isFrontCamera = { viewModel.uiState.value.lensFacing == CameraSelector.LENS_FACING_FRONT },
            getPreviewSize = { previewViewSize },
            onFacesUpdated = { faces -> viewModel.updateTrackedFaces(faces) },
            onTelemetry = { frame -> viewModel.updateTelemetry(frame) },
        )
    }

    DisposableEffect(frameAnalyzer) {
        onDispose { frameAnalyzer.close() }
    }

    // Optional throttled face-priority AE/AF metering when enabled and no manual tap lock is active
    LaunchedEffect(state.trackedFaces, state.settings.facePriorityFocus, state.focusPoint, state.mode) {
        if (!state.settings.facePriorityFocus || state.focusPoint != null || state.mode == ShootingMode.VIDEO) {
            return@LaunchedEffect
        }
        val primaryFace = state.trackedFaces.maxByOrNull { it.rect.width * it.rect.height }
            ?: return@LaunchedEffect
        val now = System.currentTimeMillis()
        if (now - lastFaceMeterTimeMs >= 2200L) {
            lastFaceMeterTimeMs = now
            viewModel.engine.meterOnFace(previewView, primaryFace.rect)
        }
    }

    // Rebind CameraX whenever core session configuration or orientation changes
    LaunchedEffect(
        state.isReady,
        state.lensFacing,
        state.mode,
        state.aspectRatio,
        isLandscapeFrame,
        state.videoQualityLabel,
        state.settings.highQualityCapture,
    ) {
        if (!state.isReady) return@LaunchedEffect
        viewModel.engine.bind(
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            lensFacing = state.lensFacing,
            mode = state.mode,
            aspectRatio = state.aspectRatio,
            isLandscape = isLandscapeFrame,
            nativeSensorAspectMajor = state.capabilities.nativeSensorAspectMajor,
            flashMode = state.flashMode,
            highQuality = state.settings.highQualityCapture,
            videoQualityLabel = state.videoQualityLabel,
            analyzer = frameAnalyzer,
            onCapabilitiesReady = { viewModel.onCapabilitiesUpdated(it) },
            onError = { viewModel.showToast(it) },
        )
    }

    // Clear tap-to-focus ring after timeout if unlocked
    LaunchedEffect(state.focusPoint?.token, state.focusPoint?.locked) {
        val fp = state.focusPoint
        if (fp != null && !fp.locked) {
            delay(3600L)
            viewModel.clearFocusPoint()
        }
    }

    // Hardware shutter flash animation
    var flashAlphaTarget by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(state.shutterFlashTick) {
        if (state.shutterFlashTick > 0L) {
            flashAlphaTarget = 0.65f
            delay(75L)
            flashAlphaTarget = 0f
        }
    }
    val flashAlpha by animateFloatAsState(
        targetValue = flashAlphaTarget,
        animationSpec = MiraMotion.flash,
        label = "shutter_flash",
    )

    // Live hardware GPU RenderEffect for real-time filter preview (API 31+ / Android 12–16 incl. realme C31 Android 13!)
    val activeMatrix = remember(state.selectedFilterId, state.filterIntensity, state.customPresets) {
        FilterProcessor.buildColorMatrix(state.activeFilter, state.filterIntensity)
    }
    val isOriginalFilter = state.activeFilter.id == "natural_pure" || state.filterIntensity <= 0.01f

    // Root layout uses pure #000000 black so all unused area outside the preview frame stays true black
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // 1. Top Control Bar on pure black margin
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiraGlassIconButton(
                icon = when (state.flashMode) {
                    FlashModeOption.OFF -> Icons.Filled.FlashOff
                    FlashModeOption.AUTO -> Icons.Filled.FlashAuto
                    FlashModeOption.ON -> Icons.Filled.FlashOn
                    FlashModeOption.TORCH -> Icons.Filled.Highlight
                },
                contentDescription = "Flash mode ${state.flashMode.label}",
                selected = state.flashMode != FlashModeOption.OFF,
                enabled = state.capabilities.hasFlash,
                tag = "flash_button",
                onClick = {
                    viewModel.cycleFlashMode()
                    MiraHaptics.tick(context, state.settings.enableHaptics)
                },
            )

            MiraPillBadge(
                label = if (state.mode == ShootingMode.VIDEO) state.videoQualityLabel else state.aspectRatio.label,
                onClick = {
                    if (state.mode == ShootingMode.VIDEO) {
                        val opts = state.capabilities.supportedVideoQualities
                        val next = opts[(opts.indexOf(state.videoQualityLabel) + 1) % opts.size]
                        viewModel.setVideoQuality(next)
                    } else {
                        viewModel.cycleAspectRatio()
                    }
                    MiraHaptics.tick(context, state.settings.enableHaptics)
                },
            )

            MiraGlassIconButton(
                icon = Icons.Filled.Timer,
                contentDescription = "Timer ${state.timerSeconds}s",
                selected = state.timerSeconds > 0,
                tag = "timer_button",
                onClick = {
                    viewModel.cycleTimer()
                    MiraHaptics.tick(context, state.settings.enableHaptics)
                },
            )

            MiraGlassIconButton(
                icon = Icons.Outlined.GridOn,
                contentDescription = "Grid overlay ${state.settings.gridOverlay.label}",
                selected = state.settings.gridOverlay != com.example.core.GridOverlayType.NONE,
                tag = "grid_button",
                onClick = {
                    viewModel.cycleGridOverlay()
                    MiraHaptics.tick(context, state.settings.enableHaptics)
                },
            )

            MiraGlassIconButton(
                icon = Icons.Filled.Tune,
                contentDescription = "Quick overlays and tools",
                selected = state.showQuickSettings,
                tag = "quick_tools_button",
                onClick = {
                    viewModel.toggleQuickSettings()
                    MiraHaptics.tick(context, state.settings.enableHaptics)
                },
            )

            MiraGlassIconButton(
                icon = Icons.Outlined.DocumentScanner,
                contentDescription = "Open document scanner",
                tag = "scanner_shortcut_button",
                onClick = onOpenScanner,
            )

            MiraGlassIconButton(
                icon = Icons.Outlined.Settings,
                contentDescription = "Open settings",
                tag = "settings_button",
                onClick = onOpenSettings,
            )
        }

        // 2. Middle Viewfinder Region: pure #000000 letterbox + strictly clipped aspect-ratio preview
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val containerIsLandscape = maxWidth > maxHeight
            val nativeMajor = state.capabilities.nativeSensorAspectMajor.coerceAtLeast(1f)
            val nativeWidthOverHeight = if (containerIsLandscape) nativeMajor else 1f / nativeMajor
            val targetRatio = CoordinateMapper.resolveViewportRatio(
                optionRatio = state.aspectRatio.ratioValue,
                isLandscape = containerIsLandscape,
                nativeWidthOverHeight = nativeWidthOverHeight,
            )
            val containerRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else 1f
            val frameW = if (containerRatio > targetRatio) maxHeight * targetRatio else maxWidth
            val frameH = if (containerRatio > targetRatio) maxHeight else maxWidth / targetRatio

            LaunchedEffect(containerIsLandscape, targetRatio) {
                isLandscapeFrame = containerIsLandscape
                viewModel.setActiveViewportRatio(targetRatio)
            }

            // Strictly clipped camera preview frame: no overlay can ever spill onto the #000000 black area
            Box(
                modifier = Modifier
                    .size(width = frameW, height = frameH)
                    .clipToBounds(),
            ) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { sz ->
                            if (sz.width > 0 && sz.height > 0) {
                                previewViewSize = sz.width to sz.height
                            }
                        }
                        .graphicsLayer {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isOriginalFilter) {
                                renderEffect = RenderEffect.createColorFilterEffect(
                                    android.graphics.ColorMatrixColorFilter(activeMatrix)
                                ).asComposeRenderEffect()
                            } else {
                                renderEffect = null
                            }
                        }
                        .pointerInput(state.settings.enableAdvancedGestures, state.capabilities.maxZoomRatio) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    if (event.changes.size >= 2) {
                                        val zoomChange = event.calculateZoom()
                                        if (zoomChange != 1f) {
                                            viewModel.setZoom(viewModel.uiState.value.zoomRatio * zoomChange)
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                        .pointerInput(state.settings.enableDoubleTapZoomReset, state.settings.enableHaptics) {
                            detectTapGestures(
                                onTap = { offset ->
                                    viewModel.dismissOverlays()
                                    viewModel.setFocusPoint(offset.x, offset.y, lock = false)
                                    viewModel.engine.focusAtPoint(previewView, offset.x, offset.y, lockAeAf = false)
                                    MiraHaptics.tick(context, state.settings.enableHaptics)
                                },
                                onLongPress = { offset ->
                                    if (state.settings.enableAdvancedGestures) {
                                        viewModel.setFocusPoint(offset.x, offset.y, lock = true)
                                        viewModel.engine.focusAtPoint(previewView, offset.x, offset.y, lockAeAf = true)
                                        viewModel.showToast("AE/AF Locked")
                                        MiraHaptics.lock(context, state.settings.enableHaptics)
                                    }
                                },
                                onDoubleTap = {
                                    if (state.settings.enableDoubleTapZoomReset) {
                                        viewModel.resetZoom()
                                        viewModel.showToast("Zoom 1.0×")
                                        MiraHaptics.tick(context, state.settings.enableHaptics)
                                    }
                                },
                            )
                        }
                        .pointerInput(state.settings.enableSwipeModeSwitch) {
                            if (!state.settings.enableSwipeModeSwitch) return@pointerInput
                            var accumulatedX = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { accumulatedX = 0f },
                                onHorizontalDrag = { _, dragAmount -> accumulatedX += dragAmount },
                                onDragEnd = {
                                    if (accumulatedX > 95f) {
                                        viewModel.stepMode(-1)
                                        MiraHaptics.tick(context, state.settings.enableHaptics)
                                    } else if (accumulatedX < -95f) {
                                        viewModel.stepMode(1)
                                        MiraHaptics.tick(context, state.settings.enableHaptics)
                                    }
                                },
                            )
                        },
                )

                // Subtle tint indicator fallback for API 24–30 devices without RenderEffect
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && !isOriginalFilter) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(state.activeFilter.badgeColor.copy(alpha = 0.09f * state.filterIntensity))
                    )
                }

                // Optical overlays strictly clipped to the preview frame
                CompositionGridOverlay(gridType = state.settings.gridOverlay)
                if (state.settings.showHorizonLevel) {
                    HorizonLevelOverlay(
                        angleDegrees = state.levelDegrees,
                        autoLevelAssist = state.settings.autoLevelAssist,
                    )
                }
                TelemetryPointsOverlay(
                    telemetry = state.telemetry,
                    showFocusPeaking = state.settings.showFocusPeaking,
                    showZebra = state.settings.showZebraStripes,
                )
                if (state.settings.faceTrackingEnabled && state.mode != ShootingMode.VIDEO) {
                    FaceTrackingOverlay(faces = state.trackedFaces)
                }
                FocusReticleOverlay(focusPoint = state.focusPoint)

                if (state.settings.showHistogram) {
                    LiveHistogramWidget(
                        telemetry = state.telemetry,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                    )
                }

                if (state.isRecording) {
                    MiraGlassPanel(
                        shape = RoundedCornerShape(50),
                        backgroundColor = Color(0xCC2A0B0B),
                        borderColor = MiraRecordRed.copy(alpha = 0.8f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (state.isRecordingPaused) MiraAmber else MiraRecordRed)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = formatElapsedMs(state.recordingElapsedMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                            )
                        }
                    }
                } else if (!isOriginalFilter) {
                    MiraPillBadge(
                        label = state.activeFilter.name.uppercase(Locale.US),
                        selected = true,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                        onClick = { viewModel.toggleFilterDrawer() },
                    )
                }

                // Sleek on-device AI scene & lighting indicator strictly inside the clipped preview frame
                if (state.mode != ShootingMode.VIDEO && !state.isRecording &&
                    state.settings.aiMasterMode != com.example.ai.AIStrengthMode.OFF &&
                    state.settings.aiSceneRecognition
                ) {
                    val aiLabel = if (state.isAiProcessingPostCapture) {
                        "AI PROCESSING..."
                    } else {
                        state.liveSceneHint.badgeText
                    }
                    MiraPillBadge(
                        label = aiLabel,
                        selected = state.isAiProcessingPostCapture || state.liveSceneHint.scene != com.example.ai.SceneType.GENERAL,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp),
                        onClick = {
                            viewModel.cycleAiMasterMode()
                            MiraHaptics.tick(context, state.settings.enableHaptics)
                        },
                    )
                }

                // Floating Exposure Drag Rail inside frame right edge
                if (state.capabilities.evRange != null && !state.showFilterDrawer && !state.showProPanel) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 10.dp)
                            .pointerInput(state.capabilities.evRange) {
                                var deltaSum = 0f
                                detectVerticalDragGestures(
                                    onDragStart = { deltaSum = 0f },
                                    onVerticalDrag = { _, dragAmount ->
                                        deltaSum -= dragAmount
                                        if (kotlin.math.abs(deltaSum) > 36f) {
                                            val step = if (deltaSum > 0) 1 else -1
                                            viewModel.setEvIndex(viewModel.uiState.value.evIndex + step)
                                            deltaSum = 0f
                                            MiraHaptics.tick(context, state.settings.enableHaptics)
                                        }
                                    }
                                )
                            },
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WbSunny,
                            contentDescription = "Drag vertically for exposure",
                            tint = if (state.evIndex != 0) MiraAmberBright else Color.White.copy(alpha = 0.65f),
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = String.format(Locale.US, "%+.1f", state.evIndex * state.capabilities.evStep),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.evIndex != 0) MiraAmberBright else MiraTextSecondary,
                        )
                    }
                }

                // Countdown timer center display inside frame
                if (state.countdownRemaining > 0) {
                    Text(
                        text = state.countdownRemaining.toString(),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = 84.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MiraAmberBright,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                // Keep the flash layer composed and defer alpha reads to the draw phase.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = flashAlpha }
                        .background(Color.White)
                )
            }

            // Floating Quick Tools Drawer (Histogram, Peaking, Zebra, Level, Faces)
            androidx.compose.animation.AnimatedVisibility(
                visible = state.showQuickSettings,
                enter = MiraMotion.overlayEnter(fromTop = true),
                exit = MiraMotion.overlayExit(fromTop = true),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                MiraGlassPanel(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    backgroundColor = MiraGlassDark,
                    borderColor = MiraGlassBorder,
                    contentPadding = PaddingValues(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MiraPillBadge("FACES", selected = state.settings.faceTrackingEnabled) {
                            viewModel.toggleFaceTracking()
                        }
                        MiraPillBadge("HISTOGRAM", selected = state.settings.showHistogram) {
                            viewModel.toggleHistogram()
                        }
                        MiraPillBadge("PEAKING", selected = state.settings.showFocusPeaking) {
                            viewModel.toggleFocusPeaking()
                        }
                        MiraPillBadge("ZEBRA", selected = state.settings.showZebraStripes) {
                            viewModel.toggleZebraStripes()
                        }
                        MiraPillBadge("LEVEL", selected = state.settings.showHorizonLevel) {
                            viewModel.toggleHorizonLevel()
                        }
                        MiraPillBadge(
                            label = "AI: ${state.settings.aiMasterMode.label.uppercase(Locale.US)}",
                            selected = state.settings.aiMasterMode != com.example.ai.AIStrengthMode.OFF,
                        ) {
                            viewModel.cycleAiMasterMode()
                        }
                    }
                }
            }

            // Transient status toast pill
            androidx.compose.animation.AnimatedVisibility(
                visible = state.statusToast != null || state.errorMessage != null,
                enter = androidx.compose.animation.fadeIn(animationSpec = MiraMotion.itemFadeIn),
                exit = androidx.compose.animation.fadeOut(animationSpec = MiraMotion.itemFadeOut),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp),
            ) {
                val msg = state.errorMessage ?: state.statusToast.orEmpty()
                MiraGlassPanel(
                    shape = RoundedCornerShape(50),
                    backgroundColor = MiraGlassDark,
                    borderColor = if (state.errorMessage != null) MiraRecordRed else MiraAmber.copy(alpha = 0.65f),
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = MiraTextPrimary,
                        modifier = Modifier
                            .clickable { viewModel.clearError() }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            // Live Filter Carousel Drawer floating over bottom edge without resizing PreviewView
            androidx.compose.animation.AnimatedVisibility(
                visible = state.showFilterDrawer,
                enter = MiraMotion.overlayEnter(),
                exit = MiraMotion.overlayExit(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp),
            ) {
                CameraFilterStrip(
                    filters = state.filteredCatalog,
                    selectedCategory = state.selectedCategory,
                    selectedFilter = state.activeFilter,
                    intensity = state.filterIntensity,
                    favouriteIds = state.settings.favouriteFilterIds,
                    referenceBitmap = filterPreviewBitmap,
                    onCategorySelected = viewModel::selectFilterCategory,
                    onFilterSelected = {
                        viewModel.selectFilter(it)
                        MiraHaptics.tick(context, state.settings.enableHaptics)
                    },
                    onIntensityChanged = viewModel::setFilterIntensity,
                    onToggleFavourite = viewModel::toggleFavouriteFilter,
                )
            }

            // Pro Manual Control Panel floating over bottom edge without resizing PreviewView
            androidx.compose.animation.AnimatedVisibility(
                visible = state.showProPanel,
                enter = MiraMotion.overlayEnter(),
                exit = MiraMotion.overlayExit(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp),
            ) {
                CameraProPanel(
                    state = state,
                    onEvChange = viewModel::setEvIndex,
                    onIsoChange = viewModel::updateManualIso,
                    onShutterChange = viewModel::updateManualShutter,
                    onWbChange = viewModel::updateWbPreset,
                    onFocusChange = viewModel::updateManualFocus,
                    onFormatChange = viewModel::setImageFormat,
                    onToggleAeLock = viewModel::toggleAeLock,
                    onToggleAfLock = viewModel::toggleAfLock,
                    onReset = viewModel::resetPro,
                )
            }
        }

        // 3. Bottom Control Deck on pure black margin: Zoom Pill + Mode Carousel + Shutter Dock
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(top = 6.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {

            // Optical Zoom Selector (supports vertical swipe drag!)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(bottom = 10.dp)
                    .pointerInput(state.capabilities.maxZoomRatio) {
                        detectVerticalDragGestures { _, dragAmount ->
                            val factor = if (dragAmount < 0) 1.03f else 0.97f
                            viewModel.setZoom(viewModel.uiState.value.zoomRatio * factor)
                        }
                    },
            ) {
                val maxZ = state.capabilities.maxZoomRatio
                val stops = remember(maxZ) {
                    buildList {
                        if (state.capabilities.minZoomRatio < 0.9f) add(state.capabilities.minZoomRatio)
                        add(1f)
                        if (maxZ >= 2f) add(2f)
                        if (maxZ >= 3f) add(3f)
                        if (maxZ >= 5f) add(5f)
                    }
                }
                stops.forEach { stop ->
                    val selected = kotlin.math.abs(state.zoomRatio - stop) < 0.22f
                    val label = if (stop < 1f) String.format(Locale.US, "%.1f×", stop)
                    else "${stop.toInt()}×"
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(
                                if (selected) MiraAmber.copy(alpha = 0.26f) else MiraGlassDark,
                                CircleShape,
                            )
                            .border(
                                0.75.dp,
                                if (selected) MiraAmberBright else MiraGlassBorderSubtle,
                                CircleShape,
                            )
                            .clickable {
                                viewModel.setZoom(stop)
                                MiraHaptics.tick(context, state.settings.enableHaptics)
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (selected) String.format(Locale.US, "%.1f×", state.zoomRatio) else label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MiraAmberBright else MiraTextPrimary,
                        )
                    }
                }
            }

            // Shooting Mode Selector
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShootingMode.entries.forEach { mode ->
                    val isSelected = mode == state.mode
                    val extBadge = when (mode) {
                        ShootingMode.PORTRAIT -> if (state.capabilities.supportsPortraitExtension) "•" else ""
                        ShootingMode.NIGHT -> if (state.capabilities.supportsNightExtension) "•" else ""
                        ShootingMode.HDR -> if (state.capabilities.supportsHdrExtension) "•" else ""
                        else -> ""
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                viewModel.selectMode(mode)
                                MiraHaptics.tick(context, state.settings.enableHaptics)
                            }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "${mode.label.uppercase(Locale.US)}$extBadge",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                letterSpacing = 1.2.sp,
                            ),
                            color = if (isSelected) MiraAmberBright else Color.White.copy(alpha = 0.65f),
                        )
                        Spacer(Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .size(if (isSelected) 5.dp else 0.dp)
                                .clip(CircleShape)
                                .background(MiraAmberBright)
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Primary Shutter Dock: Shutter is independently centered so unequal left/right controls never shift it.
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(horizontal = 16.dp),
            ) {
                val compact = maxWidth < 340.dp
                val sideGap = if (compact) 2.dp else 8.dp
                val thumbVisual = if (compact) 46.dp else 52.dp
                val sideVisual = if (compact) 42.dp else 44.dp

                // Left control group: Gallery thumbnail + Filter drawer toggle
                Row(
                    modifier = Modifier.align(Alignment.CenterStart),
                    horizontalArrangement = Arrangement.spacedBy(sideGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(thumbVisual)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MiraGlassDark)
                            .border(1.dp, MiraGlassBorder, RoundedCornerShape(14.dp))
                            .testTag("gallery_thumb_button")
                            .clickable(onClick = onOpenGallery)
                            .pointerInput(Unit) {
                                detectVerticalDragGestures { _, dragAmount ->
                                    if (dragAmount < -18f) onOpenGallery()
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.lastCapturedUri != null) {
                            AsyncImage(
                                model = state.lastCapturedUri,
                                contentDescription = "Open MIRA Gallery",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.PhotoLibrary,
                                contentDescription = "Open MIRA Gallery",
                                tint = MiraTextPrimary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    MiraGlassIconButton(
                        icon = Icons.Outlined.AutoAwesome,
                        contentDescription = "Toggle live filters",
                        selected = state.showFilterDrawer || !isOriginalFilter,
                        visualSize = sideVisual,
                        tag = "filters_button",
                        onClick = {
                            viewModel.toggleFilterDrawer()
                            MiraHaptics.tick(context, state.settings.enableHaptics)
                        },
                    )
                }

                // Precision Shutter Button anchored strictly to horizontal center
                Box(modifier = Modifier.align(Alignment.Center)) {
                    ShutterButton(
                        isVideoMode = state.mode == ShootingMode.VIDEO,
                        isRecording = state.isRecording,
                        isCapturing = state.isCapturing,
                        burstCount = state.burstCount,
                        onClick = {
                            MiraHaptics.shutter(context, state.settings.enableHaptics)
                            viewModel.onPrimaryShutterClick()
                        },
                        onLongPressStart = {
                            MiraHaptics.lock(context, state.settings.enableHaptics)
                            viewModel.startBurstCapture()
                        },
                        onLongPressEnd = { viewModel.stopBurstCapture() },
                    )
                }

                // Right control group: Pro/Video Pause-Resume + Front/Rear Camera Switch
                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    horizontalArrangement = Arrangement.spacedBy(sideGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.mode == ShootingMode.VIDEO && state.isRecording) {
                        MiraGlassIconButton(
                            icon = if (state.isRecordingPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            contentDescription = if (state.isRecordingPaused) "Resume recording" else "Pause recording",
                            selected = state.isRecordingPaused,
                            visualSize = sideVisual,
                            onClick = {
                                viewModel.toggleVideoPause()
                                MiraHaptics.tick(context, state.settings.enableHaptics)
                            },
                        )
                    } else {
                        MiraGlassIconButton(
                            icon = Icons.Outlined.Straighten,
                            contentDescription = "Toggle Pro controls",
                            selected = state.showProPanel,
                            visualSize = sideVisual,
                            tag = "pro_button",
                            onClick = {
                                viewModel.toggleProPanel()
                                MiraHaptics.tick(context, state.settings.enableHaptics)
                            },
                        )
                    }

                    MiraGlassIconButton(
                        icon = Icons.Filled.Cameraswitch,
                        contentDescription = "Switch camera lens",
                        visualSize = if (compact) 44.dp else 48.dp,
                        iconSize = 22.dp,
                        tag = "switch_camera_button",
                        onClick = {
                            viewModel.toggleLensFacing()
                            MiraHaptics.tick(context, state.settings.enableHaptics)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ShutterButton(
    isVideoMode: Boolean,
    isRecording: Boolean,
    isCapturing: Boolean,
    burstCount: Int,
    onClick: () -> Unit,
    onLongPressStart: () -> Unit,
    onLongPressEnd: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (isCapturing || burstCount > 0) 0.9f else 1f,
        animationSpec = MiraMotion.pressScale,
        label = "shutter_scale",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(80.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .testTag("shutter_button")
            .pointerInput(isVideoMode) {
                detectTapGestures(
                    onTap = { onClick() },
                    onLongPress = {
                        if (!isVideoMode) onLongPressStart()
                    },
                    onPress = {
                        tryAwaitRelease()
                        onLongPressEnd()
                    },
                )
            },
    ) {
        // Outer precision titanium ring
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(
                    width = 3.dp,
                    color = if (isVideoMode) MiraRecordRed.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.9f),
                    shape = CircleShape,
                )
                .padding(6.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Inner tactile disc
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(if (isRecording) RoundedCornerShape(14.dp) else CircleShape)
                    .background(
                        when {
                            isVideoMode -> MiraRecordRed
                            burstCount > 0 -> MiraAmberBright
                            else -> Color.White
                        }
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isRecording) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = "Stop recording",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp),
                    )
                } else if (burstCount > 0) {
                    Text(
                        text = "$burstCount",
                        style = MaterialTheme.typography.titleLarge,
                        color = MiraOnAmber,
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraPermissionGate(
    onGrantClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGallery: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(MiraObsidian, MiraGraphite, Color(0xFF1A1610)))
            )
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        MiraGlassPanel(
            shape = RoundedCornerShape(28.dp),
            backgroundColor = MiraGlassDark,
            borderColor = MiraGlassBorder,
            contentPadding = PaddingValues(28.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.mira_camera_icon_1797847663556),
                    contentDescription = "MIRA Camera icon",
                    modifier = Modifier
                        .size(86.dp)
                        .clip(CircleShape)
                        .border(1.dp, MiraAmber.copy(alpha = 0.55f), CircleShape),
                )
                Spacer(Modifier.height(20.dp))
                Text(
                    text = "MIRA CAMERA",
                    style = MaterialTheme.typography.headlineSmall.copy(letterSpacing = 2.sp),
                    color = MiraTextPrimary,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Enable camera access to unlock the live optical viewfinder, real-time filters, and Pro controls. All photos stay strictly on your device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MiraTextSecondary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = onGrantClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MiraAmber,
                        contentColor = MiraOnAmber,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("grant_camera_button"),
                ) {
                    Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Allow Camera Access", style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onOpenGallery,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Gallery", color = MiraTextPrimary)
                    }
                    OutlinedButton(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("App Info", color = MiraTextSecondary)
                    }
                }
            }
        }
    }
}

private fun formatElapsedMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
