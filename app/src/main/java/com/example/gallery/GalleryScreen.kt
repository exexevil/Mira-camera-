package com.example.gallery

import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableDefaults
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewQuilt
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.GalleryLayoutMode
import com.example.core.ImageExportHelper
import com.example.core.MiraHaptics
import com.example.core.PermissionsHelper
import com.example.photos.GooglePhotosConstants
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraCardSurface
import com.example.ui.theme.MiraGlassBorderSubtle
import com.example.ui.theme.MiraGlassDark
import com.example.ui.theme.MiraGlassIconButton
import com.example.ui.theme.MiraGraphite
import com.example.ui.theme.MiraObsidian
import com.example.ui.theme.MiraOnAmber
import com.example.ui.theme.MiraRecordRed
import com.example.ui.theme.MiraTextMuted
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraMotion
import com.example.ui.theme.MiraTextSecondary

private val TIMELINE_FILTER_TABS = listOf(
    GalleryTab.ALL,
    GalleryTab.PHOTOS,
    GalleryTab.VIDEOS,
    GalleryTab.FAVOURITES,
    GalleryTab.RECENT,
    GalleryTab.EDITED,
)

@Composable
fun GalleryScreen(
    viewModel: GalleryViewModel,
    onBack: () -> Unit,
    onOpenViewer: (Int) -> Unit,
    onOpenScanner: () -> Unit = {},
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Use Compose's stock fling curve for consistent, standard Gallery scroll speed.
    val standardGalleryFling = ScrollableDefaults.flingBehavior()

    var accessState by remember { mutableStateOf(PermissionsHelper.mediaAccessState(context)) }
    var showSearch by remember { mutableStateOf(false) }
    var confirmTrashDialog by remember { mutableStateOf(false) }
    var confirmPermanentDelete by remember { mutableStateOf(false) }
    var showCreateAlbumDialog by remember { mutableStateOf(false) }
    var renameAlbumTarget by remember { mutableStateOf<AlbumSummary?>(null) }
    var deleteAlbumTarget by remember { mutableStateOf<AlbumSummary?>(null) }
    var showAddToAlbumDialog by remember { mutableStateOf(false) }
    var showDuplicateDialog by remember { mutableStateOf(false) }
    var confirmLargeUploadEntries by remember { mutableStateOf<List<LogicalMediaEntry>?>(null) }
    var pinchScaleAccum by remember { mutableFloatStateOf(1f) }
    val snackbarHostState = remember { SnackbarHostState() }

    val mediaPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        accessState = PermissionsHelper.mediaAccessState(context)
        viewModel.refresh()
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25)
    ) { uris ->
        viewModel.addImportedUris(uris)
    }

    val intentSenderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.clearPendingIntentSender(succeeded = result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(state.pendingIntentSender) {
        val sender = state.pendingIntentSender ?: return@LaunchedEffect
        runCatching {
            intentSenderLauncher.launch(IntentSenderRequest.Builder(sender).build())
        }.onFailure {
            viewModel.clearPendingIntentSender(succeeded = false)
        }
    }

    LaunchedEffect(Unit) {
        accessState = PermissionsHelper.mediaAccessState(context)
        viewModel.refresh()
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessage()
    }

    BackHandler(enabled = state.isSelectionMode || state.selectedAlbumId != null || showSearch) {
        when {
            state.isSelectionMode -> viewModel.clearSelection()
            showSearch -> {
                showSearch = false
                viewModel.setSearchQuery("")
            }
            state.selectedAlbumId != null -> viewModel.selectAlbumSummary(null)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MiraGraphite),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            // Top App Bar (Selection Mode vs Normal Mode)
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
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${state.selectedUris.size} selected",
                        style = MaterialTheme.typography.titleMedium,
                        color = MiraTextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    MiraGlassIconButton(
                        icon = Icons.Filled.SelectAll,
                        contentDescription = "Select all visible",
                        onClick = { viewModel.selectAllVisible() },
                    )
                    if (state.activeTab == GalleryTab.TRASH) {
                        MiraGlassIconButton(
                            icon = Icons.Filled.RestoreFromTrash,
                            contentDescription = "Restore selected",
                            tint = MiraAmberBright,
                            onClick = {
                                val uris = state.visibleEntries
                                    .filter { state.selectedUris.contains(it.displayItem.uri.toString()) }
                                    .map { it.displayItem.uri }
                                viewModel.requestRestoreFromTrash(uris)
                            },
                        )
                        MiraGlassIconButton(
                            icon = Icons.Filled.DeleteForever,
                            contentDescription = "Delete permanently",
                            tint = MiraRecordRed,
                            onClick = { confirmPermanentDelete = true },
                        )
                    } else {
                        MiraGlassIconButton(
                            icon = Icons.Filled.Favorite,
                            contentDescription = "Favourite selected",
                            tint = MiraAmberBright,
                            onClick = { viewModel.favouriteSelected() },
                        )
                        MiraGlassIconButton(
                            icon = Icons.Filled.CreateNewFolder,
                            contentDescription = "Add selected to album",
                            onClick = { showAddToAlbumDialog = true },
                        )
                        MiraGlassIconButton(
                            icon = Icons.Filled.CloudUpload,
                            contentDescription = "Upload selected to Google Photos",
                            tint = MiraAmberBright,
                            tag = "gallery_batch_upload_button",
                            onClick = {
                                val selected = state.visibleEntries.filter {
                                    state.selectedUris.contains(it.displayItem.uri.toString())
                                }
                                if (selected.size > GooglePhotosConstants.LARGE_SELECTION_CONFIRM_THRESHOLD) {
                                    confirmLargeUploadEntries = selected
                                } else {
                                    viewModel.requestUploadToGooglePhotos(selected)
                                }
                            },
                        )
                        MiraGlassIconButton(
                            icon = Icons.Filled.Share,
                            contentDescription = "Share all selected items",
                            tag = "gallery_batch_share_button",
                            onClick = {
                                val selected = state.visibleEntries.filter {
                                    state.selectedUris.contains(it.displayItem.uri.toString())
                                }
                                ImageExportHelper.shareMultipleMedia(
                                    context = context,
                                    uris = selected.map { it.displayItem.uri },
                                    hasVideo = selected.any { it.displayItem.isVideo },
                                    hasImage = selected.any { !it.displayItem.isVideo },
                                )
                            },
                        )
                        MiraGlassIconButton(
                            icon = Icons.Filled.Delete,
                            contentDescription = "Move selected to Trash",
                            tint = MiraRecordRed,
                            onClick = { confirmTrashDialog = true },
                        )
                    }
                } else {
                    MiraGlassIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to camera",
                        tag = "gallery_back_button",
                        onClick = {
                            if (state.selectedAlbumId != null) viewModel.selectAlbumSummary(null)
                            else onBack()
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        val title = when {
                            state.selectedAlbumName != null -> state.selectedAlbumName!!
                            state.activeDestination == GalleryDestination.ALBUMS -> "Albums"
                            state.activeDestination == GalleryDestination.DOCUMENTS -> "Documents"
                            state.activeDestination == GalleryDestination.TRASH -> "Recently Deleted"
                            else -> "MIRA Gallery"
                        }
                        val sub = when (state.activeDestination) {
                            GalleryDestination.DOCUMENTS -> "${state.documents.size} PDFs"
                            GalleryDestination.TRASH -> "${state.trashedItems.size} items"
                            GalleryDestination.ALBUMS -> if (state.selectedAlbumId == null) "${state.albumSummaries.size} albums" else "${state.visibleEntries.size} items"
                            GalleryDestination.TIMELINE -> "${state.visibleEntries.size} items • ${state.sortOrder.label}"
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            color = MiraTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(text = sub, style = MaterialTheme.typography.bodySmall, color = MiraTextSecondary)
                    }
                    MiraGlassIconButton(
                        icon = Icons.Filled.Search,
                        contentDescription = "Search gallery",
                        selected = showSearch,
                        tag = "gallery_search_button",
                        onClick = {
                            showSearch = !showSearch
                            if (!showSearch) viewModel.setSearchQuery("")
                        },
                    )
                    if (state.activeDestination == GalleryDestination.TIMELINE || state.selectedAlbumId != null) {
                        MiraGlassIconButton(
                            icon = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = "Change sort order",
                            tag = "gallery_sort_button",
                            onClick = { viewModel.cycleSortOrder() },
                        )
                        MiraGlassIconButton(
                            icon = if (state.layoutMode == GalleryLayoutMode.GRID) Icons.AutoMirrored.Filled.ViewQuilt else Icons.Filled.GridView,
                            contentDescription = "Switch grid or masonry layout",
                            onClick = { viewModel.toggleLayoutMode() },
                        )
                    }
                    if (state.activeDestination == GalleryDestination.ALBUMS && state.selectedAlbumId == null) {
                        MiraGlassIconButton(
                            icon = Icons.Filled.CreateNewFolder,
                            contentDescription = "Create custom album",
                            onClick = { showCreateAlbumDialog = true },
                        )
                    }
                    if (state.activeDestination == GalleryDestination.TIMELINE) {
                        MiraGlassIconButton(
                            icon = Icons.Filled.FindReplace,
                            contentDescription = "Find duplicate or similar photos",
                            onClick = {
                                showDuplicateDialog = true
                                viewModel.runDuplicateAndQualityScan()
                            },
                        )
                    }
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

            // Expandable Search Bar
            AnimatedVisibility(
                visible = showSearch,
                enter = MiraMotion.searchEnter(),
                exit = MiraMotion.searchExit(),
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = { Text("Search file name, folder, date or file type…", color = MiraTextMuted) },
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

            // Compact Timeline Filter Pills (only when browsing Timeline)
            if (state.activeDestination == GalleryDestination.TIMELINE) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    flingBehavior = standardGalleryFling,
                ) {
                    items(TIMELINE_FILTER_TABS, key = { it.name }) { tab ->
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
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (selected) MiraAmberBright else MiraTextSecondary,
                            )
                        }
                    }
                }
            }

            // Permission Banner for NONE or PARTIAL_SELECTED (API 34+)
            if (accessState != PermissionsHelper.MediaAccessState.FULL &&
                state.activeDestination != GalleryDestination.DOCUMENTS &&
                (accessState == PermissionsHelper.MediaAccessState.PARTIAL_SELECTED || state.importedItems.isEmpty())
            ) {
                PermissionAccessBanner(
                    accessState = accessState,
                    onAllowAccess = { mediaPermLauncher.launch(PermissionsHelper.requiredMediaPermissions()) },
                    onPickPhotos = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                )
            }

            // Error retry bar if MediaStore threw an exception
            state.errorMessage?.let { err ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x33EF4444))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(err, style = MaterialTheme.typography.bodySmall, color = MiraTextPrimary, modifier = Modifier.weight(1f))
                    TextButton(onClick = { viewModel.refresh() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Retry", color = MiraAmberBright)
                    }
                }
            }

            // Main Content Area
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
                                        MiraHaptics.tick(context, state.settings.enableHaptics)
                                    } else if (pinchScaleAccum < 0.76f) {
                                        viewModel.setColumns(viewModel.uiState.value.columns + 1)
                                        pinchScaleAccum = 1f
                                        MiraHaptics.tick(context, state.settings.enableHaptics)
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                            pinchScaleAccum = 1f
                        }
                    },
            ) {
                when {
                    state.activeDestination == GalleryDestination.DOCUMENTS -> {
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
                    state.activeDestination == GalleryDestination.ALBUMS && state.selectedAlbumId == null -> {
                        LazyColumn(
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            flingBehavior = standardGalleryFling,
                        ) {
                            if (state.smartCollections.isNotEmpty()) {
                                item(key = "smart_header") {
                                    Text(
                                        text = "QUICK COLLECTIONS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MiraAmberBright,
                                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                                    )
                                    SmartCollectionRow(
                                        collections = state.smartCollections,
                                        onSelect = { col ->
                                            showSearch = true
                                            viewModel.selectTab(GalleryTab.ALL)
                                            viewModel.setSearchQuery(col.queryTag)
                                        },
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = "ALBUMS & FOLDERS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MiraAmberBright,
                                        modifier = Modifier.padding(start = 4.dp),
                                    )
                                }
                            }
                            if (state.albumSummaries.isEmpty()) {
                                item(key = "albums_empty") {
                                    EmptyGalleryState(
                                        title = "No Albums Yet",
                                        subtitle = "Capture photos with MIRA Camera or create a custom album using the + folder button.",
                                    )
                                }
                            } else {
                                items(state.albumSummaries, key = { it.id }, contentType = { "album" }) { album ->
                                    AlbumListCard(
                                        album = album,
                                        onClick = { viewModel.selectAlbumSummary(album) },
                                        onRename = if (album.isCustom) ({ renameAlbumTarget = album }) else null,
                                        onDelete = if (album.isCustom) ({ deleteAlbumTarget = album }) else null,
                                    )
                                }
                            }
                        }
                    }
                    state.activeDestination == GalleryDestination.TRASH -> {
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                            EmptyGalleryState(
                                title = "System Trash Unavailable",
                                subtitle = "Android 11+ is required for recoverable system Trash. Deletions on older Android versions prompt directly.",
                            )
                        } else if (state.trashedItems.isEmpty()) {
                            EmptyGalleryState(
                                title = "Trash Is Empty",
                                subtitle = "Photos and videos moved to Trash can be restored before Android permanently removes them.",
                            )
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(state.columns),
                                contentPadding = PaddingValues(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxSize(),
                                flingBehavior = standardGalleryFling,
                            ) {
                                items(
                                    items = state.visibleEntries,
                                    key = { it.stableKey },
                                    contentType = { "trash_item" },
                                ) { entry ->
                                    val isSelected = state.selectedUris.contains(entry.displayItem.uri.toString())
                                    GalleryMediaTile(
                                        entry = entry,
                                        aspectRatio = 1f,
                                        isSelected = isSelected,
                                        isFavourite = false,
                                        onClick = { viewModel.toggleSelection(entry.displayItem.uri) },
                                        onLongClick = {
                                            MiraHaptics.lock(context, state.settings.enableHaptics)
                                            viewModel.toggleSelection(entry.displayItem.uri)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    state.visibleEntries.isEmpty() -> {
                        EmptyGalleryState(
                            title = "Nothing Here Yet",
                            subtitle = when (state.activeTab) {
                                GalleryTab.FAVOURITES -> "Tap the heart inside the viewer to save favourite shots."
                                GalleryTab.EDITED -> "Photos enhanced by MIRA AI or edited in MIRA Studio will appear here."
                                GalleryTab.VIDEOS -> "Record videos in Video mode to see them here."
                                else -> "Capture photos with MIRA Camera or tap the + icon to import images."
                            },
                        )
                    }
                    else -> {
                        val flatVisible = state.visibleEntries
                        val keyToIndex = remember(flatVisible) {
                            flatVisible.withIndex().associate { (i, e) -> e.stableKey to i }
                        }
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(state.columns),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxSize(),
                            flingBehavior = standardGalleryFling,
                        ) {
                            state.groupedEntries.forEach { group ->
                                item(
                                    key = "header_${group.title}",
                                    span = { GridItemSpan(maxLineSpan) },
                                    contentType = "header",
                                ) {
                                    Text(
                                        text = group.title,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MiraTextSecondary,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                                    )
                                }
                                items(
                                    items = group.items,
                                    key = { it.stableKey },
                                    contentType = { if (it.displayItem.isVideo) "video" else "photo" },
                                ) { entry ->
                                    val index = keyToIndex[entry.stableKey] ?: 0
                                    val isSelected = state.selectedUris.contains(entry.displayItem.uri.toString())
                                    val isFav = state.isEntryFavourite(entry)
                                    val ratio = if (state.layoutMode == GalleryLayoutMode.MASONRY) {
                                        if (index % 3 == 0) 0.78f else 1.05f
                                    } else {
                                        1f
                                    }
                                    val uploadEntity = state.uploadStatesByUri[entry.displayItem.uri.toString()]
                                    GalleryMediaTile(
                                        entry = entry,
                                        aspectRatio = ratio,
                                        isSelected = isSelected,
                                        isFavourite = isFav,
                                        uploadState = uploadEntity?.stateEnum,
                                        onRunAi = if (
                                            !state.isSelectionMode &&
                                            entry.version != null &&
                                            !entry.displayItem.isVideo &&
                                            !entry.hasAiVersion &&
                                            !entry.isAiProcessing
                                        ) {
                                            { viewModel.retryAiEnhancement(entry) }
                                        } else null,
                                        onClick = {
                                            if (state.isSelectionMode) {
                                                viewModel.toggleSelection(entry.displayItem.uri)
                                            } else {
                                                onOpenViewer(index)
                                            }
                                        },
                                        onLongClick = {
                                            MiraHaptics.lock(context, state.settings.enableHaptics)
                                            viewModel.toggleSelection(entry.displayItem.uri)
                                        },
                                    )
                                }
                            }
                            if (state.hasMorePages) {
                                item(
                                    key = "load_more_footer",
                                    span = { GridItemSpan(maxLineSpan) },
                                    contentType = "footer",
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 14.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Button(
                                            onClick = { viewModel.loadMore() },
                                            enabled = !state.isLoadingMore,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MiraCardSurface,
                                                contentColor = MiraAmberBright,
                                            ),
                                            shape = RoundedCornerShape(50),
                                        ) {
                                            if (state.isLoadingMore) {
                                                CircularProgressIndicator(color = MiraAmberBright, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(8.dp))
                                            }
                                            Text("Load Older Media")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom M3 Navigation Bar (keeps destinations spacious and reachable!)
            NavigationBar(
                containerColor = MiraObsidian,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
            ) {
                val navItems = listOf(
                    Triple(GalleryDestination.TIMELINE, "Timeline", Icons.Filled.PhotoLibrary),
                    Triple(GalleryDestination.ALBUMS, "Albums", Icons.Filled.Folder),
                    Triple(GalleryDestination.DOCUMENTS, "Docs", Icons.Filled.Description),
                    Triple(GalleryDestination.TRASH, "Trash", Icons.Filled.Delete),
                )
                navItems.forEach { (dest, label, icon) ->
                    val selected = state.activeDestination == dest
                    NavigationBarItem(
                        selected = selected,
                        onClick = { viewModel.selectDestination(dest) },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MiraOnAmber,
                            selectedTextColor = MiraAmberBright,
                            indicatorColor = MiraAmber,
                            unselectedIconColor = MiraTextSecondary,
                            unselectedTextColor = MiraTextSecondary,
                        ),
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 86.dp),
        )
    }

    // ─── Dialogs ───

    if (confirmTrashDialog) {
        val toTrash = state.visibleEntries
            .filter { state.selectedUris.contains(it.displayItem.uri.toString()) }
            .flatMap { e ->
                buildList {
                    add(e.displayItem.uri)
                    e.version?.let { v ->
                        if (v.originalUri != e.displayItem.uri.toString()) add(android.net.Uri.parse(v.originalUri))
                        v.aiEditedUri?.let { add(android.net.Uri.parse(it)) }
                    }
                }.distinct()
            }
        AlertDialog(
            onDismissRequest = { confirmTrashDialog = false },
            containerColor = MiraCardSurface,
            title = {
                Text(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "Move ${state.selectedUris.size} item(s) to Trash?"
                    else "Delete ${state.selectedUris.size} item(s)?",
                    color = MiraTextPrimary,
                )
            },
            text = {
                Text(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "Items (including linked AI versions) will move to system Trash and can be restored."
                    else "Selected items will be permanently removed from your device.",
                    color = MiraTextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmTrashDialog = false
                    viewModel.requestMoveToTrash(toTrash)
                }) {
                    Text(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "Move to Trash" else "Delete", color = MiraRecordRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmTrashDialog = false }) {
                    Text("Cancel", color = MiraTextPrimary)
                }
            },
        )
    }

    if (confirmPermanentDelete) {
        val toDelete = state.visibleEntries
            .filter { state.selectedUris.contains(it.displayItem.uri.toString()) }
            .map { it.displayItem.uri }
        AlertDialog(
            onDismissRequest = { confirmPermanentDelete = false },
            containerColor = MiraCardSurface,
            title = { Text("Permanently delete ${toDelete.size} item(s)?", color = MiraTextPrimary) },
            text = { Text("This cannot be undone.", color = MiraTextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    confirmPermanentDelete = false
                    viewModel.requestPermanentDelete(toDelete)
                }) {
                    Text("Delete Forever", color = MiraRecordRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmPermanentDelete = false }) {
                    Text("Cancel", color = MiraTextPrimary)
                }
            },
        )
    }

    if (showCreateAlbumDialog) {
        AlbumNameDialog(
            title = "Create Custom Album",
            confirmLabel = "Create",
            onDismiss = { showCreateAlbumDialog = false },
            onConfirm = { name ->
                showCreateAlbumDialog = false
                viewModel.createCustomAlbum(name, state.selectedUris.toList())
            },
        )
    }

    renameAlbumTarget?.let { target ->
        AlbumNameDialog(
            title = "Rename Album",
            initialValue = target.name,
            confirmLabel = "Rename",
            onDismiss = { renameAlbumTarget = null },
            onConfirm = { newName ->
                renameAlbumTarget = null
                viewModel.renameCustomAlbum(target.id, newName)
            },
        )
    }

    deleteAlbumTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteAlbumTarget = null },
            containerColor = MiraCardSurface,
            title = { Text("Delete album \"${target.name}\"?", color = MiraTextPrimary) },
            text = { Text("Only the custom album collection is removed. Your photos stay safe in your library.", color = MiraTextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    val id = target.id
                    deleteAlbumTarget = null
                    viewModel.deleteCustomAlbum(id)
                }) {
                    Text("Remove Album", color = MiraRecordRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteAlbumTarget = null }) {
                    Text("Cancel", color = MiraTextPrimary)
                }
            },
        )
    }

    if (showAddToAlbumDialog) {
        AddToAlbumDialog(
            albums = state.customAlbums,
            itemCount = state.selectedUris.size,
            onDismiss = { showAddToAlbumDialog = false },
            onSelectAlbum = { album ->
                showAddToAlbumDialog = false
                viewModel.addSelectedToAlbum(album)
            },
            onCreateNew = {
                showAddToAlbumDialog = false
                showCreateAlbumDialog = true
            },
        )
    }

    if (showDuplicateDialog) {
        DuplicateFinderDialog(
            groups = state.duplicateGroups,
            isScanning = state.isScanningDuplicates,
            onDismiss = { showDuplicateDialog = false },
            onOpenScan = { viewModel.runDuplicateAndQualityScan() },
            onSelectGroup = { group ->
                showDuplicateDialog = false
                val first = group.items.firstOrNull()
                if (first != null) {
                    showSearch = true
                    viewModel.selectTab(GalleryTab.ALL)
                    viewModel.setSearchQuery(first.displayName.substringBeforeLast('.').take(16))
                }
            },
        )
    }

    confirmLargeUploadEntries?.let { entries ->
        AlertDialog(
            onDismissRequest = { confirmLargeUploadEntries = null },
            containerColor = MiraCardSurface,
            title = { Text("Upload ${entries.size} items to Google Photos?", color = MiraTextPrimary) },
            text = {
                Text(
                    buildString {
                        append("Selected items will be queued for direct upload to your Google Photos account.")
                        if (state.settings.googlePhotosWifiOnly) {
                            append(" Uploads will wait for Wi-Fi (changeable in Settings → Google Photos Backup).")
                        }
                    },
                    color = MiraTextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmLargeUploadEntries = null
                        viewModel.requestUploadToGooglePhotos(entries)
                    },
                    modifier = Modifier.testTag("gallery_confirm_large_upload_button"),
                ) {
                    Text("Queue Upload", color = MiraAmberBright)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLargeUploadEntries = null }) {
                    Text("Cancel", color = MiraTextPrimary)
                }
            },
        )
    }
}
