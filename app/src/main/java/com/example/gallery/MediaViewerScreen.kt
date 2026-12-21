package com.example.gallery

import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.core.ExifMetadata
import com.example.core.ImageExportHelper
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraCardSurface
import com.example.ui.theme.MiraGlassDark
import com.example.ui.theme.MiraGlassIconButton
import com.example.ui.theme.MiraGlassPanel
import com.example.ui.theme.MiraObsidian
import com.example.ui.theme.MiraRecordRed
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraTextSecondary
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaViewerScreen(
    viewModel: GalleryViewModel,
    initialIndex: Int,
    onBack: () -> Unit,
    onEditPhoto: (Uri) -> Unit,
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val items = state.visibleItems

    BackHandler(onBack = onBack)

    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val safeInitial = initialIndex.coerceIn(0, items.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { items.size })
    val currentMedia = items.getOrNull(pagerState.currentPage) ?: return
    val isFav = state.favouriteUris.contains(currentMedia.uri.toString())

    var showExifSheet by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var exifData by remember { mutableStateOf(ExifMetadata()) }
    var dismissOffsetY by remember { mutableFloatStateOf(0f) }
    var currentPageZoomed by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState.currentPage) {
        currentPageZoomed = false
        dismissOffsetY = 0f
    }

    LaunchedEffect(showExifSheet, currentMedia.uri) {
        if (showExifSheet && !currentMedia.isVideo) {
            exifData = ImageExportHelper.readExifMetadata(context, currentMedia.uri)
        }
    }

    val bgAlpha = (1f - (dismissOffsetY / 500f)).coerceIn(0.35f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MiraObsidian.copy(alpha = bgAlpha))
            .offset { IntOffset(0, dismissOffsetY.roundToInt()) },
    ) {
        HorizontalPager(
            state = pagerState,
            key = { page -> items.getOrNull(page)?.uri?.toString() ?: "page_$page" },
            userScrollEnabled = !currentPageZoomed,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val media = items[page]
            val isActivePage = pagerState.currentPage == page
            if (media.isVideo) {
                InlineVideoPlayer(
                    uri = media.uri,
                    isActivePage = isActivePage,
                    autoPlay = state.autoPlayVideos,
                    onPullDownOffset = { delta ->
                        dismissOffsetY = (dismissOffsetY + delta).coerceAtLeast(0f)
                    },
                    onPullDownEnd = {
                        if (dismissOffsetY > 210f) onBack()
                        dismissOffsetY = 0f
                    },
                )
            } else {
                ZoomablePhotoPage(
                    uri = media.uri,
                    name = media.displayName,
                    isActivePage = isActivePage,
                    onZoomStateChanged = { zoomed ->
                        if (isActivePage) currentPageZoomed = zoomed
                    },
                    onDismissDrag = { dy ->
                        dismissOffsetY = (dismissOffsetY + dy).coerceAtLeast(0f)
                    },
                    onDismissEnd = {
                        if (dismissOffsetY > 210f) onBack()
                        dismissOffsetY = 0f
                    },
                )
            }
        }

        // Top floating header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiraGlassIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Close viewer",
                onClick = onBack,
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = currentMedia.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MiraTextPrimary,
                    maxLines = 1,
                )
                Text(
                    text = "${pagerState.currentPage + 1} / ${items.size} • ${currentMedia.bucketName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiraTextSecondary,
                )
            }
            MiraGlassIconButton(
                icon = Icons.Filled.Info,
                contentDescription = "Image information and EXIF",
                onClick = { showExifSheet = true },
            )
        }

        // Bottom floating glass action bar
        MiraGlassPanel(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .align(Alignment.BottomCenter),
            shape = RoundedCornerShape(50),
            backgroundColor = MiraGlassDark,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!currentMedia.isVideo) {
                    MiraGlassIconButton(
                        icon = Icons.Filled.Edit,
                        contentDescription = "Edit in MIRA Editor",
                        tint = MiraAmberBright,
                        containerColor = Color.Transparent,
                        tag = "viewer_edit_button",
                        onClick = { onEditPhoto(currentMedia.uri) },
                    )
                }
                MiraGlassIconButton(
                    icon = if (isFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = "Favourite",
                    tint = if (isFav) MiraAmberBright else MiraTextPrimary,
                    containerColor = Color.Transparent,
                    onClick = { viewModel.toggleFavourite(currentMedia.uri) },
                )
                MiraGlassIconButton(
                    icon = Icons.Filled.Share,
                    contentDescription = "Share media",
                    containerColor = Color.Transparent,
                    onClick = { ImageExportHelper.shareMedia(context, currentMedia.uri, currentMedia.isVideo) },
                )
                MiraGlassIconButton(
                    icon = Icons.Filled.Delete,
                    contentDescription = "Delete media",
                    tint = MiraRecordRed,
                    containerColor = Color.Transparent,
                    onClick = { showDeleteDialog = true },
                )
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = MiraCardSurface,
            title = { Text("Delete this item?", color = MiraTextPrimary) },
            text = { Text("This action removes the file from your device.", color = MiraTextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    viewModel.deleteItems(listOf(currentMedia.uri))
                }) {
                    Text("Delete", color = MiraRecordRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel", color = MiraTextPrimary)
                }
            },
        )
    }

    if (showExifSheet) {
        val isAiEnhanced = currentMedia.displayName.startsWith("MIRA_AI_", ignoreCase = true)
        ModalBottomSheet(
            onDismissRequest = { showExifSheet = false },
            containerColor = MiraCardSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    .windowInsetsPadding(WindowInsets.navigationBars),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Media Information", style = MaterialTheme.typography.titleLarge, color = MiraTextPrimary, modifier = Modifier.weight(1f))
                    if (!currentMedia.isVideo) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isAiEnhanced) MiraAmber.copy(alpha = 0.22f) else MiraObsidian.copy(alpha = 0.6f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (isAiEnhanced) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MiraAmberBright, modifier = Modifier.size(13.dp))
                                }
                                Text(
                                    text = if (isAiEnhanced) "AI Enhanced" else "Original",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isAiEnhanced) MiraAmberBright else MiraTextSecondary,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                ExifRow("Filename", currentMedia.displayName)
                ExifRow("Album", currentMedia.bucketName)
                ExifRow("Format", currentMedia.mimeType.substringAfter('/').uppercase(Locale.US))
                ExifRow("File Size", formatFileSize(currentMedia.sizeBytes))
                val dims = when {
                    currentMedia.width > 0 && currentMedia.height > 0 -> "${currentMedia.width} × ${currentMedia.height}"
                    else -> exifData.dimensions
                }
                dims?.let { ExifRow("Dimensions", it) }

                if (!currentMedia.isVideo) {
                    val (displayDate, displayTime) = ImageExportHelper.formatDisplayDateTime(
                        exifDate = exifData.dateTaken,
                        offsetTime = exifData.offsetTimeOriginal,
                    )
                    ExifRow("Capture Date", displayDate ?: "Not saved")
                    ExifRow("Capture Time", displayTime ?: "Not saved")
                    exifData.cameraModel?.let { ExifRow("Camera", "${exifData.cameraMake.orEmpty()} $it".trim()) }
                    exifData.iso?.let { ExifRow("ISO", it) }
                    exifData.exposureTime?.let { ExifRow("Shutter Speed", it) }
                    exifData.aperture?.let { ExifRow("Aperture", it) }
                    exifData.focalLength?.let { ExifRow("Focal Length", it) }
                    exifData.whiteBalance?.let { ExifRow("White Balance", it) }
                    exifData.flash?.let { ExifRow("Flash", it) }

                    val lat = exifData.latitude
                    val lon = exifData.longitude
                    if (exifData.hasGps && lat != null && lon != null) {
                        ExifRow(
                            "GPS Coordinates",
                            String.format(Locale.US, "%.5f, %.5f", lat, lon),
                        )
                        exifData.altitude?.let {
                            ExifRow("Altitude", String.format(Locale.US, "%.1f m", it))
                        }
                        exifData.gpsTimestamp?.let {
                            ExifRow("GPS Timestamp", it)
                        }
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = {
                                ImageExportHelper.openLocationInMaps(
                                    context = context,
                                    latitude = lat,
                                    longitude = lon,
                                    label = currentMedia.displayName,
                                )
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MiraAmberBright,
                                contentColor = MiraObsidian,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Open Location in Maps", style = MaterialTheme.typography.labelLarge)
                        }
                    } else {
                        ExifRow("Location GPS", "Not saved")
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun ZoomablePhotoPage(
    uri: Uri,
    name: String,
    isActivePage: Boolean,
    onZoomStateChanged: (Boolean) -> Unit,
    onDismissDrag: (Float) -> Unit,
    onDismissEnd: () -> Unit,
) {
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(Offset.Zero) }

    // Reset zoom cleanly when swiped away so revisiting a photo starts at 1×
    LaunchedEffect(isActivePage) {
        if (!isActivePage) {
            scale = 1f
            offset = Offset.Zero
            onZoomStateChanged(false)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(uri) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.15f) {
                            scale = 1f
                            offset = Offset.Zero
                            onZoomStateChanged(false)
                        } else {
                            scale = 2.6f
                            onZoomStateChanged(true)
                        }
                    }
                )
            }
            .pointerInput(uri) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var pullingDown = false
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()

                        if (pointerCount >= 2 || scale > 1.05f) {
                            val newScale = (scale * zoomChange).coerceIn(1f, 5f)
                            scale = newScale
                            val zoomed = newScale > 1.05f
                            onZoomStateChanged(zoomed)
                            if (zoomed) {
                                offset += panChange
                                event.changes.forEach { it.consume() }
                            } else {
                                offset = Offset.Zero
                            }
                        } else if (pointerCount == 1) {
                            val isVerticalDown = (panChange.y > 4f && abs(panChange.y) > abs(panChange.x) * 1.3f) || pullingDown
                            if (isVerticalDown) {
                                pullingDown = true
                                onDismissDrag(panChange.y)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (pullingDown) onDismissEnd()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = uri,
            contentDescription = name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}

@Composable
private fun InlineVideoPlayer(
    uri: Uri,
    isActivePage: Boolean,
    autoPlay: Boolean,
    onPullDownOffset: (Float) -> Unit,
    onPullDownEnd: () -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var isPlaying by remember(uri) { mutableStateOf(false) }
    var durationMs by remember(uri) { mutableIntStateOf(0) }
    var positionMs by remember(uri) { mutableIntStateOf(0) }
    var errorMessage by remember(uri) { mutableStateOf<String?>(null) }
    var videoViewRef by remember(uri) { mutableStateOf<VideoView?>(null) }

    // Pause automatically when user swipes away from this video page
    LaunchedEffect(isActivePage) {
        val vv = videoViewRef ?: return@LaunchedEffect
        if (!isActivePage && vv.isPlaying) {
            vv.pause()
            isPlaying = false
        }
    }

    // Pause on app background & stop playback cleanly on dispose
    DisposableEffect(lifecycleOwner, videoViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            val vv = videoViewRef ?: return@LifecycleEventObserver
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                if (vv.isPlaying) {
                    vv.pause()
                    isPlaying = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { videoViewRef?.stopPlayback() }
        }
    }

    // Poll playback position while playing
    LaunchedEffect(isPlaying, videoViewRef) {
        while (isPlaying) {
            val vv = videoViewRef
            if (vv != null) {
                positionMs = runCatching { vv.currentPosition }.getOrDefault(positionMs)
                if (durationMs <= 0) {
                    durationMs = runCatching { vv.duration }.getOrDefault(0).coerceAtLeast(0)
                }
            }
            delay(250L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(uri) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var pullingDown = false
                    do {
                        val event = awaitPointerEvent()
                        val pan = event.calculatePan()
                        if (event.changes.size == 1 &&
                            ((pan.y > 6f && abs(pan.y) > abs(pan.x) * 1.4f) || pullingDown)
                        ) {
                            pullingDown = true
                            onPullDownOffset(pan.y)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    if (pullingDown) onPullDownEnd()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setVideoURI(uri)
                    setOnPreparedListener { mp ->
                        mp.isLooping = true
                        durationMs = mp.duration.coerceAtLeast(0)
                        if (isActivePage && autoPlay) {
                            start()
                            isPlaying = true
                        }
                    }
                    setOnErrorListener { _, what, _ ->
                        errorMessage = "Unable to play this video (code $what)"
                        isPlaying = false
                        true
                    }
                    videoViewRef = this
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (errorMessage != null) {
            Text(
                text = errorMessage!!,
                color = MiraTextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .background(MiraGlassDark, RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        } else {
            MiraGlassIconButton(
                icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isPlaying) "Pause video" else "Play video",
                visualSize = 54.dp,
                iconSize = 26.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(64.dp),
                onClick = {
                    val vv = videoViewRef ?: return@MiraGlassIconButton
                    if (vv.isPlaying) {
                        vv.pause()
                        isPlaying = false
                    } else {
                        vv.start()
                        isPlaying = true
                    }
                },
            )

            if (durationMs > 0) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 24.dp, vertical = 82.dp)
                        .fillMaxWidth()
                        .background(MiraGlassDark, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Slider(
                        value = positionMs.coerceIn(0, durationMs).toFloat(),
                        onValueChange = { v ->
                            positionMs = v.roundToInt()
                            runCatching { videoViewRef?.seekTo(positionMs) }
                        },
                        valueRange = 0f..durationMs.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = MiraAmberBright,
                            activeTrackColor = MiraAmber,
                        ),
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatMs(positionMs), style = MaterialTheme.typography.labelSmall, color = MiraTextSecondary)
                        Text(formatMs(durationMs), style = MaterialTheme.typography.labelSmall, color = MiraTextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExifRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MiraTextSecondary, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelMedium, color = MiraTextPrimary)
    }
}

private fun formatFileSize(bytes: Long): String = when {
    bytes <= 0L -> "—"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
    else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
}

private fun formatMs(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
}
