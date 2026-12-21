package com.example.gallery

import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.core.ExifMetadata
import com.example.core.ImageExportHelper
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraCardSurface
import com.example.ui.theme.MiraGlassDark
import com.example.ui.theme.MiraGlassIconButton
import com.example.ui.theme.MiraGlassPanel
import com.example.ui.theme.MiraObsidian
import com.example.ui.theme.MiraRecordRed
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraTextSecondary
import java.util.Locale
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

    LaunchedEffect(showExifSheet, currentMedia.uri) {
        if (showExifSheet && !currentMedia.isVideo) {
            exifData = ImageExportHelper.readExifMetadata(context, currentMedia.uri)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MiraObsidian)
            .offset { IntOffset(0, dismissOffsetY.roundToInt()) }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dismissOffsetY > 220f) onBack()
                        dismissOffsetY = 0f
                    },
                    onDragCancel = { dismissOffsetY = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        if (dragAmount > 0 || dismissOffsetY > 0) {
                            dismissOffsetY = (dismissOffsetY + dragAmount).coerceAtLeast(0f)
                        }
                    },
                )
            }
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val media = items[page]
            if (media.isVideo) {
                InlineVideoPlayer(uri = media.uri)
            } else {
                ZoomablePhotoPage(uri = media.uri, name = media.displayName)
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
                Text("Media Information", style = MaterialTheme.typography.titleLarge, color = MiraTextPrimary)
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
private fun ZoomablePhotoPage(uri: Uri, name: String) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.6f
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, 5f)
                    scale = newScale
                    offset = if (newScale > 1.05f) offset + pan else Offset.Zero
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
private fun InlineVideoPlayer(uri: Uri) {
    var isPlaying by remember { mutableStateOf(true) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setVideoURI(uri)
                    setOnPreparedListener { mp ->
                        mp.isLooping = true
                        start()
                    }
                    videoViewRef = this
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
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
