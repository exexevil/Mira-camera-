package com.example.gallery

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ViewQuilt
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.core.GalleryLayoutMode
import com.example.core.ImageExportHelper
import com.example.core.MiraHaptics
import com.example.core.PermissionsHelper
import com.example.data.MediaItem
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraCardSurface
import com.example.ui.theme.MiraGlassBorder
import com.example.ui.theme.MiraGlassBorderSubtle
import com.example.ui.theme.MiraGlassDark
import com.example.ui.theme.MiraGlassIconButton
import com.example.ui.theme.MiraGlassPanel
import com.example.ui.theme.MiraGraphite
import com.example.ui.theme.MiraOnAmber
import com.example.ui.theme.MiraRecordRed
import com.example.ui.theme.MiraTextMuted
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraTextSecondary
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(
    viewModel: GalleryViewModel,
    onBack: () -> Unit,
    onOpenViewer: (Int) -> Unit,
    onOpenScanner: () -> Unit = {},
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var hasMediaAccess by remember { mutableStateOf(PermissionsHelper.hasAnyMediaAccess(context)) }
    var showSearch by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pinchScaleAccum by remember { mutableFloatStateOf(1f) }

    val mediaPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasMediaAccess = PermissionsHelper.hasAnyMediaAccess(context)
        viewModel.refresh()
    }

    // Zero-permission Android Photo Picker for importing any photo straight into MIRA
    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        viewModel.addImportedUris(uris)
    }

    LaunchedEffect(Unit) {
        viewModel.refresh()
    }

    BackHandler(enabled = state.isSelectionMode || state.selectedAlbum != null) {
        when {
            state.isSelectionMode -> viewModel.clearSelection()
            state.selectedAlbum != null -> viewModel.selectAlbum(null)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MiraGraphite)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        // Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.isSelectionMode) {
                MiraGlassIconButton(
                    icon = Icons.Filled.Close,
                    contentDescription = "Cancel selection",
                    onClick = { viewModel.clearSelection() },
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${state.selectedUris.size} selected",
                    style = MaterialTheme.typography.titleLarge,
                    color = MiraTextPrimary,
                    modifier = Modifier.weight(1f),
                )
                MiraGlassIconButton(
                    icon = Icons.Filled.SelectAll,
                    contentDescription = "Select all",
                    onClick = { viewModel.selectAllVisible() },
                )
                MiraGlassIconButton(
                    icon = Icons.Filled.Share,
                    contentDescription = "Share selected",
                    onClick = {
                        val first = state.visibleItems.firstOrNull {
                            state.selectedUris.contains(it.uri.toString())
                        }
                        if (first != null) ImageExportHelper.shareMedia(context, first.uri, first.isVideo)
                    },
                )
                MiraGlassIconButton(
                    icon = Icons.Filled.Delete,
                    contentDescription = "Delete selected",
                    tint = MiraRecordRed,
                    onClick = { confirmDelete = true },
                )
            } else {
                MiraGlassIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to camera",
                    tag = "gallery_back_button",
                    onClick = onBack,
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.selectedAlbum ?: "MIRA Gallery",
                        style = MaterialTheme.typography.titleLarge,
                        color = MiraTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${state.visibleItems.size} items • ${state.sortOrder.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MiraTextSecondary,
                    )
                }
                MiraGlassIconButton(
                    icon = Icons.Filled.Search,
                    contentDescription = "Search gallery",
                    selected = showSearch,
                    onClick = {
                        showSearch = !showSearch
                        if (!showSearch) viewModel.setSearchQuery("")
                    },
                )
                MiraGlassIconButton(
                    icon = Icons.AutoMirrored.Filled.Sort,
                    contentDescription = "Change sort order",
                    onClick = { viewModel.cycleSortOrder() },
                )
                MiraGlassIconButton(
                    icon = if (state.layoutMode == GalleryLayoutMode.GRID) Icons.Filled.ViewQuilt else Icons.Filled.GridView,
                    contentDescription = "Switch grid or masonry layout",
                    onClick = { viewModel.toggleLayoutMode() },
                )
                MiraGlassIconButton(
                    icon = Icons.Filled.AddPhotoAlternate,
                    contentDescription = "Import photos",
                    tag = "gallery_import_button",
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                )
            }
        }

        // Expandable search bar
        if (showSearch) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = viewModel::setSearchQuery,
                placeholder = { Text("Search filename or album…", color = MiraTextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MiraAmber,
                    unfocusedBorderColor = MiraGlassBorderSubtle,
                    focusedTextColor = MiraTextPrimary,
                    unfocusedTextColor = MiraTextPrimary,
                    focusedContainerColor = MiraCardSurface,
                    unfocusedContainerColor = MiraCardSurface,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }

        // Category tabs
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(GalleryTab.entries, key = { it.name }) { tab ->
                val selected = tab == state.activeTab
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
                        .clickable { viewModel.selectTab(tab) }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = if (selected) MiraAmberBright else MiraTextSecondary,
                    )
                }
            }
        }

        // Optional scoped permission banner (still allows zero-permission Photo Picker import!)
        if (!hasMediaAccess && state.importedItems.isEmpty()) {
            MiraGlassPanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(18.dp),
                backgroundColor = MiraCardSurface,
                borderColor = MiraAmber.copy(alpha = 0.45f),
                contentPadding = PaddingValues(16.dp),
            ) {
                Column {
                    Text(
                        text = "Show Your Local Media",
                        style = MaterialTheme.typography.titleSmall,
                        color = MiraTextPrimary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Grant media access to browse your device library, or use the zero-permission Photo Picker to import specific photos.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MiraTextSecondary,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { mediaPermLauncher.launch(PermissionsHelper.requiredMediaPermissions()) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MiraAmber,
                                contentColor = MiraOnAmber,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Allow Access")
                        }
                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Pick Photos", color = MiraTextPrimary)
                        }
                    }
                }
            }
        }

        // Main Gallery Content Area (with pinch-to-change grid density gesture!)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(state.columns) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.size >= 2) {
                                val z = event.calculateZoom()
                                pinchScaleAccum *= z
                                if (pinchScaleAccum > 1.28f) {
                                    viewModel.setColumns(viewModel.uiState.value.columns - 1)
                                    pinchScaleAccum = 1f
                                    MiraHaptics.tick(context, true)
                                } else if (pinchScaleAccum < 0.76f) {
                                    viewModel.setColumns(viewModel.uiState.value.columns + 1)
                                    pinchScaleAccum = 1f
                                    MiraHaptics.tick(context, true)
                                }
                            }
                        } while (event.changes.any { it.pressed })
                        pinchScaleAccum = 1f
                    }
                }
        ) {
            when {
                state.activeTab == GalleryTab.DOCUMENTS -> {
                    DocumentsGallerySection(
                        documents = state.documents,
                        searchQuery = state.searchQuery,
                        onOpenScanner = onOpenScanner,
                        onImportPdfs = viewModel::importPdfDocuments,
                        onRename = viewModel::renameDocument,
                        onToggleFavourite = viewModel::toggleDocumentFavourite,
                        onDelete = viewModel::deleteDocument,
                        onMerge = viewModel::mergeDocuments,
                    )
                }
                state.isLoading -> {
                    CircularProgressIndicator(
                        color = MiraAmber,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                state.activeTab == GalleryTab.ALBUMS && state.selectedAlbum == null -> {
                    if (state.albumNames.isEmpty()) {
                        EmptyGalleryState(
                            title = "No Albums Yet",
                            subtitle = "Capture photos with MIRA Camera or import photos using the picker above.",
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(state.albumNames, key = { it.first }) { (name, count) ->
                                val preview = state.combinedItems.firstOrNull { it.bucketName == name }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(MiraCardSurface)
                                        .border(0.75.dp, MiraGlassBorderSubtle, RoundedCornerShape(16.dp))
                                        .clickable { viewModel.selectAlbum(name) }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(62.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MiraGlassDark),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (preview != null) {
                                            AsyncImage(
                                                model = preview.uri,
                                                contentDescription = name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Icon(Icons.Filled.Folder, null, tint = MiraAmber)
                                        }
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(name, style = MaterialTheme.typography.titleMedium, color = MiraTextPrimary)
                                        Text("$count items", style = MaterialTheme.typography.bodySmall, color = MiraTextSecondary)
                                    }
                                }
                            }
                        }
                    }
                }
                state.visibleItems.isEmpty() -> {
                    EmptyGalleryState(
                        title = "Nothing Here Yet",
                        subtitle = when (state.activeTab) {
                            GalleryTab.FAVOURITES -> "Tap the heart inside the full-screen viewer to save favourite shots."
                            GalleryTab.EDITED -> "Photos you edit with MIRA Studio will appear here."
                            GalleryTab.VIDEOS -> "Record videos in Video mode to see them here."
                            else -> "Capture photos with MIRA Camera or tap the + icon to import images."
                        },
                    )
                }
                else -> {
                    val flatVisible = state.visibleItems
                    val uriToIndex = remember(flatVisible) {
                        flatVisible.withIndex().associate { (i, item) -> item.uri.toString() to i }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(state.columns),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        state.groupedItems.forEach { group ->
                            item(
                                key = "header_${group.title}",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                Text(
                                    text = group.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MiraTextSecondary,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                                )
                            }
                            items(group.items, key = { it.uri.toString() }) { media ->
                                val index = uriToIndex[media.uri.toString()] ?: 0
                                val isSelected = state.selectedUris.contains(media.uri.toString())
                                val isFav = state.favouriteUris.contains(media.uri.toString())
                                val ratio = if (state.layoutMode == GalleryLayoutMode.MASONRY) {
                                    if (index % 3 == 0) 0.78f else 1.05f
                                } else {
                                    1f
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(ratio)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MiraCardSurface)
                                        .border(
                                            width = if (isSelected) 2.5.dp else 0.dp,
                                            color = if (isSelected) MiraAmberBright else Color.Transparent,
                                            shape = RoundedCornerShape(8.dp),
                                        )
                                        .combinedClickable(
                                            onClick = {
                                                if (state.isSelectionMode) {
                                                    viewModel.toggleSelection(media.uri)
                                                } else {
                                                    onOpenViewer(index)
                                                }
                                            },
                                            onLongClick = {
                                                MiraHaptics.lock(context, true)
                                                viewModel.toggleSelection(media.uri)
                                            },
                                        ),
                                ) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(media.uri)
                                            .crossfade(true)
                                            .size(360)
                                            .build(),
                                        contentDescription = media.displayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )

                                    if (media.isVideo) {
                                        Row(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(6.dp)
                                                .clip(RoundedCornerShape(50))
                                                .background(Color(0xAA000000))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.PlayCircle,
                                                contentDescription = "Video",
                                                tint = Color.White,
                                                modifier = Modifier.size(12.dp),
                                            )
                                            Spacer(Modifier.width(3.dp))
                                            Text(
                                                text = formatDuration(media.durationMs),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                            )
                                        }
                                    }

                                    if (isFav) {
                                        Icon(
                                            imageVector = Icons.Filled.Favorite,
                                            contentDescription = "Favourite",
                                            tint = MiraAmberBright,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(6.dp)
                                                .size(14.dp),
                                        )
                                    }

                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(MiraAmber.copy(alpha = 0.22f)),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.CheckCircle,
                                                contentDescription = "Selected",
                                                tint = MiraAmberBright,
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(6.dp)
                                                    .size(20.dp)
                                                    .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        val toDelete = state.visibleItems.filter { state.selectedUris.contains(it.uri.toString()) }.map { it.uri }
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = MiraCardSurface,
            title = { Text("Delete ${toDelete.size} item(s)?", color = MiraTextPrimary) },
            text = { Text("Selected photos and videos will be permanently removed from your device.", color = MiraTextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.deleteItems(toDelete)
                }) {
                    Text("Delete", color = MiraRecordRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel", color = MiraTextPrimary)
                }
            },
        )
    }
}

@Composable
private fun EmptyGalleryState(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MiraCardSurface)
                .border(0.75.dp, MiraGlassBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.PhotoLibrary,
                contentDescription = null,
                tint = MiraAmberBright,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = MiraTextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MiraTextSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

private fun formatDuration(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val m = total / 60L
    val s = total % 60L
    return String.format(Locale.US, "%d:%02d", m, s)
}
