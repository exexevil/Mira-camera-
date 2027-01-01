package com.example.gallery

import android.app.Activity
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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
import com.example.data.GooglePhotosUploadState
import com.example.data.PhotoVersionType
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraCardSurface
import com.example.ui.theme.MiraElevatedSurface
import com.example.ui.theme.MiraGlassBorder
import com.example.ui.theme.MiraGlassBorderSubtle
import com.example.ui.theme.MiraGlassDark
import com.example.ui.theme.MiraGlassIconButton
import com.example.ui.theme.MiraGlassPanel
import com.example.ui.theme.MiraHairline
import com.example.ui.theme.MiraObsidian
import com.example.ui.theme.MiraOnAmber
import com.example.ui.theme.MiraRecordRed
import com.example.ui.theme.MiraTextMuted
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraTextSecondary
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class ViewerCompareMode {
    SINGLE,
    SLIDER,
    SIDE_BY_SIDE,
}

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
    val entries = state.visibleEntries

    val intentSenderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.clearPendingIntentSender(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(state.pendingIntentSender) {
        state.pendingIntentSender?.let { sender ->
            intentSenderLauncher.launch(IntentSenderRequest.Builder(sender).build())
        }
    }

    BackHandler(onBack = onBack)

    if (entries.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val safeInitial = initialIndex.coerceIn(0, entries.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { entries.size })
    val currentEntry = entries.getOrNull(pagerState.currentPage) ?: return
    val currentMedia = currentEntry.displayItem
    val isFav = state.isEntryFavourite(currentEntry)

    var showExifSheet by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showEditChooser by remember { mutableStateOf(false) }
    var exifData by remember { mutableStateOf(ExifMetadata()) }
    var dismissOffsetY by remember { mutableFloatStateOf(0f) }
    var currentPageZoomed by remember { mutableStateOf(false) }
    var compareMode by remember(currentEntry.stableKey, currentEntry.hasMultipleVersions) {
        mutableStateOf(
            if (currentEntry.hasMultipleVersions && state.autoShowComparisonInViewer) {
                ViewerCompareMode.SLIDER
            } else {
                ViewerCompareMode.SINGLE
            }
        )
    }
    // Which derivative is compared against Original (defaults to active Final or AI)
    var compareTargetType by remember(currentEntry.stableKey, currentEntry.finalVersionType) {
        mutableStateOf(
            when {
                currentEntry.finalVersionType == PhotoVersionType.EDITED && currentEntry.hasEditedVersion -> PhotoVersionType.EDITED
                currentEntry.hasAiVersion -> PhotoVersionType.AI_EDITED
                currentEntry.hasEditedVersion -> PhotoVersionType.EDITED
                else -> PhotoVersionType.ORIGINAL
            }
        )
    }
    var sliderFraction by remember(currentEntry.stableKey) { mutableFloatStateOf(0.5f) }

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
    val effectiveCompareMode = if (currentEntry.hasMultipleVersions && !currentMedia.isVideo) {
        compareMode
    } else {
        ViewerCompareMode.SINGLE
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MiraObsidian.copy(alpha = bgAlpha))
            .offset { IntOffset(0, dismissOffsetY.roundToInt()) },
    ) {
        HorizontalPager(
            state = pagerState,
            key = { page -> entries.getOrNull(page)?.stableKey ?: "page_$page" },
            userScrollEnabled = !currentPageZoomed && effectiveCompareMode != ViewerCompareMode.SLIDER,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val entry = entries[page]
            val media = entry.displayItem
            val isActivePage = pagerState.currentPage == page
            when {
                media.isVideo -> InlineVideoPlayer(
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
                isActivePage && entry.hasMultipleVersions && effectiveCompareMode == ViewerCompareMode.SLIDER -> {
                    val afterUri = resolveVersionUri(entry, compareTargetType)
                    val afterLabel = versionLabel(compareTargetType)
                    BeforeAfterSliderComparison(
                        originalUri = entry.originalUri,
                        afterUri = afterUri,
                        afterLabel = afterLabel,
                        isAfterFinal = entry.finalVersionType == compareTargetType,
                        isOriginalFinal = entry.finalVersionType == PhotoVersionType.ORIGINAL,
                        sliderFraction = sliderFraction,
                        onFractionChange = { sliderFraction = it },
                    )
                }
                isActivePage && entry.hasMultipleVersions && effectiveCompareMode == ViewerCompareMode.SIDE_BY_SIDE -> {
                    val afterUri = resolveVersionUri(entry, compareTargetType)
                    val afterLabel = versionLabel(compareTargetType)
                    SideBySideComparison(
                        originalUri = entry.originalUri,
                        afterUri = afterUri,
                        afterLabel = afterLabel,
                        isOriginalFinal = entry.finalVersionType == PhotoVersionType.ORIGINAL,
                        isAfterFinal = entry.finalVersionType == compareTargetType,
                    )
                }
                else -> ZoomablePhotoPage(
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiraGlassIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Close viewer",
                    tag = "viewer_back_button",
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
                        text = "${pagerState.currentPage + 1} / ${entries.size} • ${currentMedia.bucketName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MiraTextSecondary,
                    )
                }
                if (currentEntry.hasMultipleVersions && !currentMedia.isVideo) {
                    MiraGlassIconButton(
                        icon = if (effectiveCompareMode == ViewerCompareMode.SIDE_BY_SIDE) Icons.Filled.ViewColumn else Icons.Filled.Compare,
                        contentDescription = "Toggle version comparison mode",
                        selected = effectiveCompareMode != ViewerCompareMode.SINGLE,
                        tag = "viewer_compare_toggle",
                        onClick = {
                            compareMode = when (compareMode) {
                                ViewerCompareMode.SINGLE -> ViewerCompareMode.SLIDER
                                ViewerCompareMode.SLIDER -> ViewerCompareMode.SIDE_BY_SIDE
                                ViewerCompareMode.SIDE_BY_SIDE -> ViewerCompareMode.SINGLE
                            }
                        },
                    )
                    Spacer(Modifier.width(6.dp))
                }
                MiraGlassIconButton(
                    icon = Icons.Filled.Info,
                    contentDescription = "Image information and EXIF",
                    tag = "viewer_info_button",
                    onClick = { showExifSheet = true },
                )
            }

            // Processing / Failure Banner for active AI capture
            if (currentEntry.isAiProcessing) {
                MiraGlassPanel(
                    shape = RoundedCornerShape(50),
                    backgroundColor = MiraGlassDark,
                    borderColor = MiraAmber.copy(alpha = 0.6f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            color = MiraAmberBright,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "AI enhancement running • Original ready",
                            style = MaterialTheme.typography.labelSmall,
                            color = MiraAmberBright,
                        )
                    }
                }
            } else if (
                currentEntry.version != null &&
                !currentEntry.hasAiVersion &&
                !currentEntry.isAiFailed &&
                !currentMedia.isVideo
            ) {
                MiraGlassPanel(
                    shape = RoundedCornerShape(50),
                    backgroundColor = MiraGlassDark,
                    borderColor = MiraAmber.copy(alpha = 0.5f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Original ready • AI starts only on request",
                            style = MaterialTheme.typography.labelSmall,
                            color = MiraTextSecondary,
                        )
                        TextButton(
                            onClick = { viewModel.retryAiEnhancement(currentEntry) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.testTag("viewer_run_ai_button"),
                        ) {
                            Text("Run AI", color = MiraAmberBright, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            } else if (currentEntry.isAiFailed) {
                MiraGlassPanel(
                    shape = RoundedCornerShape(16.dp),
                    backgroundColor = MiraGlassDark,
                    borderColor = MiraRecordRed.copy(alpha = 0.7f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = MiraRecordRed,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = currentEntry.version?.aiError?.ifBlank { "AI edit failed — Original kept" }
                                ?: "AI edit failed — Original kept",
                            style = MaterialTheme.typography.labelSmall,
                            color = MiraTextPrimary,
                            maxLines = 1,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        TextButton(
                            onClick = { viewModel.retryAiEnhancement(currentEntry) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("viewer_retry_ai_button"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, tint = MiraAmberBright, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Retry", color = MiraAmberBright, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        // Bottom controls: Version selector rail (if multiple versions) + floating glass action bar
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val captureVersion = currentEntry.version
            if (currentEntry.hasMultipleVersions && captureVersion != null && !currentMedia.isVideo) {
                VersionControlStrip(
                    entry = currentEntry,
                    compareMode = effectiveCompareMode,
                    compareTargetType = compareTargetType,
                    onSelectCompareTarget = { target ->
                        compareTargetType = target
                        if (effectiveCompareMode == ViewerCompareMode.SINGLE) {
                            compareMode = ViewerCompareMode.SLIDER
                        }
                    },
                    onChangeCompareMode = { compareMode = it },
                    onSetFinal = { type ->
                        viewModel.setFinalVersion(captureVersion.captureId, type)
                    },
                )
            }

            // Truthful Google Photos Direct Upload status pill (only when queued/uploading/uploaded/failed)
            val currentUploadRecord = state.uploadStatesByUri[currentMedia.uri.toString()]
            if (currentUploadRecord != null) {
                val (statusLabel, statusTint, statusIcon) = when (currentUploadRecord.stateEnum) {
                    GooglePhotosUploadState.WAITING -> Triple(
                        "Queued for Google Photos upload",
                        MiraTextSecondary,
                        Icons.Filled.CloudQueue,
                    )
                    GooglePhotosUploadState.UPLOADING -> Triple(
                        "Uploading to Google Photos…",
                        MiraAmberBright,
                        Icons.Filled.CloudUpload,
                    )
                    GooglePhotosUploadState.UPLOADED -> Triple(
                        "Uploaded to Google Photos",
                        Color(0xFF34D399),
                        Icons.Filled.CloudDone,
                    )
                    GooglePhotosUploadState.PAUSED -> Triple(
                        "Google Photos upload paused",
                        MiraTextSecondary,
                        Icons.Filled.CloudQueue,
                    )
                    GooglePhotosUploadState.FAILED -> Triple(
                        currentUploadRecord.errorMessage.ifBlank { "Upload failed" },
                        MiraRecordRed,
                        Icons.Filled.CloudOff,
                    )
                    GooglePhotosUploadState.NEEDS_AUTH -> Triple(
                        "Needs Google Photos authorization",
                        MiraRecordRed,
                        Icons.Filled.CloudOff,
                    )
                }
                MiraGlassPanel(
                    shape = RoundedCornerShape(50),
                    backgroundColor = MiraGlassDark,
                    borderColor = statusTint.copy(alpha = 0.45f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(statusIcon, contentDescription = null, tint = statusTint, modifier = Modifier.size(14.dp))
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusTint,
                            maxLines = 1,
                        )
                    }
                }
            }

            MiraGlassPanel(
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
                            onClick = {
                                if (currentEntry.hasMultipleVersions) {
                                    showEditChooser = true
                                } else {
                                    onEditPhoto(currentMedia.uri)
                                }
                            },
                        )
                    }
                    MiraGlassIconButton(
                        icon = if (isFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Favourite",
                        tint = if (isFav) MiraAmberBright else MiraTextPrimary,
                        containerColor = Color.Transparent,
                        tag = "viewer_fav_button",
                        onClick = { viewModel.toggleFavourite(currentMedia.uri) },
                    )
                    val uploadState = currentUploadRecord?.stateEnum
                    MiraGlassIconButton(
                        icon = if (uploadState == GooglePhotosUploadState.UPLOADED) Icons.Filled.CloudDone else Icons.Filled.CloudUpload,
                        contentDescription = if (uploadState == GooglePhotosUploadState.UPLOADED) {
                            "Already uploaded to Google Photos"
                        } else {
                            "Upload to Google Photos"
                        },
                        tint = when (uploadState) {
                            GooglePhotosUploadState.UPLOADED -> Color(0xFF34D399)
                            GooglePhotosUploadState.FAILED, GooglePhotosUploadState.NEEDS_AUTH -> MiraRecordRed
                            else -> MiraTextPrimary
                        },
                        containerColor = Color.Transparent,
                        tag = "viewer_upload_button",
                        onClick = {
                            viewModel.requestUploadToGooglePhotos(listOf(currentEntry))
                        },
                    )
                    MiraGlassIconButton(
                        icon = Icons.Filled.Share,
                        contentDescription = "Share media",
                        containerColor = Color.Transparent,
                        tag = "viewer_share_button",
                        onClick = { ImageExportHelper.shareMedia(context, currentMedia.uri, currentMedia.isVideo) },
                    )
                    MiraGlassIconButton(
                        icon = Icons.Filled.Delete,
                        contentDescription = "Delete media",
                        tint = MiraRecordRed,
                        containerColor = Color.Transparent,
                        tag = "viewer_delete_button",
                        onClick = { showDeleteDialog = true },
                    )
                }
            }
        }
    }

    if (showEditChooser && currentEntry.hasMultipleVersions) {
        AlertDialog(
            onDismissRequest = { showEditChooser = false },
            containerColor = MiraCardSurface,
            title = { Text("Choose version to edit", color = MiraTextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Editing always saves a non-destructive copy without overwriting your original.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MiraTextSecondary,
                    )
                    VersionChoiceButton(
                        label = "Original",
                        isFinal = currentEntry.finalVersionType == PhotoVersionType.ORIGINAL,
                        onClick = {
                            showEditChooser = false
                            onEditPhoto(currentEntry.originalUri)
                        },
                    )
                    currentEntry.aiEditedUri?.let { aiUri ->
                        VersionChoiceButton(
                            label = "AI Edited",
                            isFinal = currentEntry.finalVersionType == PhotoVersionType.AI_EDITED,
                            onClick = {
                                showEditChooser = false
                                onEditPhoto(aiUri)
                            },
                        )
                    }
                    currentEntry.latestEditedUri?.let { edUri ->
                        VersionChoiceButton(
                            label = "Edited Copy",
                            isFinal = currentEntry.finalVersionType == PhotoVersionType.EDITED,
                            onClick = {
                                showEditChooser = false
                                onEditPhoto(edUri)
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showEditChooser = false }) {
                    Text("Cancel", color = MiraTextPrimary)
                }
            },
        )
    }

    if (showDeleteDialog) {
        val hasManagedAiPair = currentEntry.hasMultipleVersions && currentEntry.hasAiVersion
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = MiraCardSurface,
            title = {
                Text(
                    if (hasManagedAiPair) "Delete photo versions?" else "Move this item to Trash?",
                    color = MiraTextPrimary,
                )
            },
            text = {
                Text(
                    if (hasManagedAiPair) {
                        "This capture has both an Original and an AI Edited copy. You can remove only the AI derivative and keep the Original safe."
                    } else {
                        "On Android 11+, items move to system Trash so you can restore them later."
                    },
                    color = MiraTextSecondary,
                )
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    if (hasManagedAiPair) {
                        TextButton(
                            onClick = {
                                showDeleteDialog = false
                                viewModel.deleteOnlyAiDerivative(currentEntry)
                            },
                            modifier = Modifier.testTag("viewer_delete_ai_only"),
                        ) {
                            Text("Remove AI Copy Only (Keep Original)", color = MiraAmberBright)
                        }
                    }
                    TextButton(
                        onClick = {
                            showDeleteDialog = false
                            val targets = if (currentEntry.hasMultipleVersions) {
                                listOfNotNull(
                                    currentEntry.originalUri,
                                    currentEntry.aiEditedUri,
                                    currentEntry.latestEditedUri,
                                ).distinct()
                            } else {
                                listOf(currentMedia.uri)
                            }
                            viewModel.requestMoveToTrash(targets)
                        },
                        modifier = Modifier.testTag("viewer_delete_all_confirm"),
                    ) {
                        Text(
                            if (currentEntry.hasMultipleVersions) "Move All Versions to Trash" else "Move to Trash",
                            color = MiraRecordRed,
                        )
                    }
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
        val isAiEnhanced = currentEntry.finalVersionType == PhotoVersionType.AI_EDITED ||
            currentMedia.displayName.startsWith("MIRA_AI_", ignoreCase = true)
        ModalBottomSheet(
            onDismissRequest = { showExifSheet = false },
            containerColor = MiraCardSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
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
                                    text = versionLabel(currentEntry.finalVersionType),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isAiEnhanced) MiraAmberBright else MiraTextSecondary,
                                )
                            }
                        }
                    }
                }

                // Version info & quality advisories
                val v = currentEntry.version
                if (v != null) {
                    HorizontalDivider(color = MiraHairline, thickness = 0.5.dp)
                    Text("Versions", style = MaterialTheme.typography.labelMedium, color = MiraAmberBright)
                    ExifRow("Active Final", versionLabel(v.finalType))
                    ExifRow("AI Pipeline", v.statusEnum.name)
                    if (v.aiSummary.isNotBlank()) ExifRow("AI Summary", v.aiSummary)
                    if (v.originalSizeBytes > 0L) ExifRow("Original Size", formatFileSize(v.originalSizeBytes))
                    if (v.aiSizeBytes > 0L) ExifRow("AI Copy Size", formatFileSize(v.aiSizeBytes))
                }

                if (currentEntry.qualityFlags.isNotEmpty() || currentEntry.displayTags.isNotEmpty()) {
                    HorizontalDivider(color = MiraHairline, thickness = 0.5.dp)
                    if (currentEntry.qualityFlags.isNotEmpty()) {
                        Text("Quality Advisories", style = MaterialTheme.typography.labelMedium, color = MiraAmberBright)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            currentEntry.qualityFlags.forEach { flag ->
                                InfoPill(text = flag, tint = MiraAmberBright)
                            }
                        }
                    }
                    if (currentEntry.displayTags.isNotEmpty()) {
                        Text("On-Device Tags", style = MaterialTheme.typography.labelMedium, color = MiraTextSecondary)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            currentEntry.displayTags.forEach { tag ->
                                InfoPill(text = tag, tint = MiraTextPrimary)
                            }
                        }
                    }
                }

                HorizontalDivider(color = MiraHairline, thickness = 0.5.dp)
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
private fun VersionControlStrip(
    entry: LogicalMediaEntry,
    compareMode: ViewerCompareMode,
    compareTargetType: PhotoVersionType,
    onSelectCompareTarget: (PhotoVersionType) -> Unit,
    onChangeCompareMode: (ViewerCompareMode) -> Unit,
    onSetFinal: (PhotoVersionType) -> Unit,
) {
    MiraGlassPanel(
        shape = RoundedCornerShape(20.dp),
        backgroundColor = MiraGlassDark,
        borderColor = MiraGlassBorder,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Mode switch + derivative target pills
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompareModePill("Single", compareMode == ViewerCompareMode.SINGLE) {
                    onChangeCompareMode(ViewerCompareMode.SINGLE)
                }
                CompareModePill("Slider", compareMode == ViewerCompareMode.SLIDER) {
                    onChangeCompareMode(ViewerCompareMode.SLIDER)
                }
                CompareModePill("Side-by-Side", compareMode == ViewerCompareMode.SIDE_BY_SIDE) {
                    onChangeCompareMode(ViewerCompareMode.SIDE_BY_SIDE)
                }
                if (entry.hasAiVersion && entry.hasEditedVersion) {
                    Spacer(Modifier.width(6.dp))
                    CompareModePill("vs AI", compareTargetType == PhotoVersionType.AI_EDITED) {
                        onSelectCompareTarget(PhotoVersionType.AI_EDITED)
                    }
                    CompareModePill("vs Edit", compareTargetType == PhotoVersionType.EDITED) {
                        onSelectCompareTarget(PhotoVersionType.EDITED)
                    }
                }
            }

            // Explicit Final version selection
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FinalChoicePill(
                    label = "Original",
                    isFinal = entry.finalVersionType == PhotoVersionType.ORIGINAL,
                    tag = "set_final_original",
                    onClick = { onSetFinal(PhotoVersionType.ORIGINAL) },
                )
                if (entry.hasAiVersion) {
                    FinalChoicePill(
                        label = "AI Edited",
                        isFinal = entry.finalVersionType == PhotoVersionType.AI_EDITED,
                        tag = "set_final_ai",
                        onClick = { onSetFinal(PhotoVersionType.AI_EDITED) },
                    )
                }
                if (entry.hasEditedVersion) {
                    FinalChoicePill(
                        label = "Edited Copy",
                        isFinal = entry.finalVersionType == PhotoVersionType.EDITED,
                        tag = "set_final_edited",
                        onClick = { onSetFinal(PhotoVersionType.EDITED) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CompareModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .background(if (selected) MiraAmber.copy(alpha = 0.25f) else MiraElevatedSurface)
            .border(0.75.dp, if (selected) MiraAmberBright else MiraGlassBorderSubtle, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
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
private fun FinalChoicePill(
    label: String,
    isFinal: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .background(if (isFinal) MiraAmber else MiraCardSurface)
            .border(0.75.dp, if (isFinal) MiraAmberBright else MiraGlassBorderSubtle, RoundedCornerShape(50))
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (isFinal) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MiraOnAmber, modifier = Modifier.size(13.dp))
        }
        Text(
            text = if (isFinal) "$label • FINAL" else "Use $label",
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (isFinal) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (isFinal) MiraOnAmber else MiraTextPrimary,
        )
    }
}

@Composable
private fun VersionChoiceButton(
    label: String,
    isFinal: Boolean,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
    ) {
        Text(
            text = if (isFinal) "$label (Current Final)" else label,
            color = if (isFinal) MiraAmberBright else MiraTextPrimary,
        )
    }
}

@Composable
private fun BeforeAfterSliderComparison(
    originalUri: Uri,
    afterUri: Uri,
    afterLabel: String,
    isOriginalFinal: Boolean,
    isAfterFinal: Boolean,
    sliderFraction: Float,
    onFractionChange: (Float) -> Unit,
) {
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(originalUri, afterUri) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val frac = (change.position.x / size.width.toFloat()).coerceIn(0.05f, 0.95f)
                    onFractionChange(frac)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val dividerX = widthPx * sliderFraction

        // Base layer: After / AI / Edited
        AsyncImage(
            model = afterUri,
            contentDescription = afterLabel,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )

        // Clipped left layer: Original
        AsyncImage(
            model = originalUri,
            contentDescription = "Original photo",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    clipRect(right = size.width * sliderFraction) {
                        this@drawWithContent.drawContent()
                    }
                },
        )

        // Vertical split line + handle
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(2.dp)
                .offset { IntOffset((dividerX - widthPx / 2f).roundToInt(), 0) }
                .background(MiraAmberBright),
        )
        Box(
            modifier = Modifier
                .offset { IntOffset((dividerX - widthPx / 2f).roundToInt(), 0) }
                .size(36.dp)
                .clip(CircleShape)
                .background(MiraGlassDark)
                .border(1.5.dp, MiraAmberBright, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Compare, contentDescription = "Drag to compare", tint = MiraAmberBright, modifier = Modifier.size(18.dp))
        }

        // Corner labels
        VersionCornerBadge(
            text = if (isOriginalFinal) "ORIGINAL • FINAL" else "ORIGINAL",
            highlighted = isOriginalFinal,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 14.dp, bottom = 140.dp),
        )
        VersionCornerBadge(
            text = if (isAfterFinal) "$afterLabel • FINAL" else afterLabel,
            highlighted = isAfterFinal,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp, bottom = 140.dp),
        )
    }
}

@Composable
private fun SideBySideComparison(
    originalUri: Uri,
    afterUri: Uri,
    afterLabel: String,
    isOriginalFinal: Boolean,
    isAfterFinal: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 6.dp, vertical = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(14.dp))
                .background(MiraCardSurface)
                .border(
                    if (isOriginalFinal) 1.5.dp else 0.75.dp,
                    if (isOriginalFinal) MiraAmberBright else MiraGlassBorderSubtle,
                    RoundedCornerShape(14.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = originalUri,
                contentDescription = "Original photo",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            VersionCornerBadge(
                text = if (isOriginalFinal) "ORIGINAL • FINAL" else "ORIGINAL",
                highlighted = isOriginalFinal,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp),
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(14.dp))
                .background(MiraCardSurface)
                .border(
                    if (isAfterFinal) 1.5.dp else 0.75.dp,
                    if (isAfterFinal) MiraAmberBright else MiraGlassBorderSubtle,
                    RoundedCornerShape(14.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = afterUri,
                contentDescription = afterLabel,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            VersionCornerBadge(
                text = if (isAfterFinal) "$afterLabel • FINAL" else afterLabel,
                highlighted = isAfterFinal,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp),
            )
        }
    }
}

@Composable
private fun VersionCornerBadge(
    text: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (highlighted) MiraAmber.copy(alpha = 0.88f) else MiraGlassDark,
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (highlighted) MiraOnAmber else MiraTextPrimary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun InfoPill(text: String, tint: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MiraElevatedSurface,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

private fun resolveVersionUri(entry: LogicalMediaEntry, type: PhotoVersionType): Uri = when (type) {
    PhotoVersionType.EDITED -> entry.latestEditedUri ?: entry.aiEditedUri ?: entry.originalUri
    PhotoVersionType.AI_EDITED -> entry.aiEditedUri ?: entry.originalUri
    PhotoVersionType.ORIGINAL -> entry.originalUri
}

private fun versionLabel(type: PhotoVersionType): String = when (type) {
    PhotoVersionType.ORIGINAL -> "ORIGINAL"
    PhotoVersionType.AI_EDITED -> "AI EDITED"
    PhotoVersionType.EDITED -> "EDITED COPY"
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

    LaunchedEffect(isActivePage) {
        val vv = videoViewRef ?: return@LaunchedEffect
        if (!isActivePage && vv.isPlaying) {
            vv.pause()
            isPlaying = false
        }
    }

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
