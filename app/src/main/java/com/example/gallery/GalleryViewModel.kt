package com.example.gallery

import android.app.Application
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AIPriority
import com.example.ai.AIScheduler
import com.example.ai.AIStrengthMode
import com.example.ai.DuplicateGroup
import com.example.ai.MediaIntelligenceEngine
import com.example.ai.PostCaptureAiQueue
import com.example.ai.PostCaptureAiRequest
import com.example.ai.ThermalAndMemoryMonitor
import com.example.core.GalleryLayoutMode
import com.example.core.ImageExportHelper
import com.example.core.MiraSettings
import com.example.core.SettingsRepository
import com.example.data.AlbumMediaEntity
import com.example.data.CustomAlbumEntity
import com.example.data.DocumentEntity
import com.example.data.FavouriteMediaEntity
import com.example.data.GooglePhotosUploadEntity
import com.example.data.MediaIndexMetaEntity
import com.example.data.MediaIntelligenceEntity
import com.example.data.MediaItem
import com.example.data.MediaRepository
import com.example.data.MiraDatabase
import com.example.data.PhotoVersionEntity
import com.example.data.PhotoVersionType
import com.example.documents.DocumentProcessor
import com.example.photos.GooglePhotosAuthOutcome
import com.example.photos.GooglePhotosQueueSummary
import com.example.photos.GooglePhotosUploadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

data class GalleryUiState(
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val hasMorePages: Boolean = false,
    val allItems: List<MediaItem> = emptyList(),
    val trashedItems: List<MediaItem> = emptyList(),
    val importedItems: List<MediaItem> = emptyList(),
    val photoVersions: List<PhotoVersionEntity> = emptyList(),
    val customAlbums: List<CustomAlbumEntity> = emptyList(),
    val albumMediaLinks: List<AlbumMediaEntity> = emptyList(),
    val intelligenceMap: Map<String, MediaIntelligenceEntity> = emptyMap(),
    val documents: List<DocumentEntity> = emptyList(),
    val favouriteUris: Set<String> = emptySet(),
    val editedUris: Set<String> = emptySet(),
    val activeDestination: GalleryDestination = GalleryDestination.TIMELINE,
    val activeTab: GalleryTab = GalleryTab.ALL,
    val selectedAlbumId: String? = null,
    val selectedAlbumName: String? = null,
    val isSelectedAlbumCustom: Boolean = false,
    val searchQuery: String = "",
    val sortOrder: GallerySortOrder = GallerySortOrder.NEWEST,
    val layoutMode: GalleryLayoutMode = GalleryLayoutMode.GRID,
    val columns: Int = 3,
    val autoPlayVideos: Boolean = true,
    val autoShowComparisonInViewer: Boolean = true,
    val settings: MiraSettings = MiraSettings(),
    val selectedUris: Set<String> = emptySet(),
    val isSelectionMode: Boolean = false,
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val isScanningDuplicates: Boolean = false,
    val statusMessage: String? = null,
    val pendingIntentSender: IntentSender? = null,
    val pendingGooglePhotosAuthSender: IntentSender? = null,
    val uploadStatesByUri: Map<String, GooglePhotosUploadEntity> = emptyMap(),
    val uploadSummary: GooglePhotosQueueSummary = GooglePhotosQueueSummary(),
    val errorMessage: String? = null,
) {
    val combinedItems: List<MediaItem>
        get() = (importedItems + allItems).distinctBy { it.uri.toString() }

    /** Maps every known URI (original, AI derivative, editor derivative) to its MediaItem. */
    private val itemByUri: Map<String, MediaItem>
        get() = combinedItems.associateBy { it.uri.toString() }

    /**
     * Collapses managed AI/edited derivative files into a single logical entry per capture,
     * showing the selected Final version thumbnail (or Original while AI is pending).
     */
    val logicalEntries: List<LogicalMediaEntry>
        get() {
            val byUri = itemByUri
            val hiddenDerivativeUris = mutableSetOf<String>()
            val versionByOriginal = mutableMapOf<String, PhotoVersionEntity>()

            for (v in photoVersions) {
                versionByOriginal[v.originalUri] = v
                v.aiEditedUri?.let { if (it != v.originalUri) hiddenDerivativeUris += it }
                v.latestEditedUri?.let { if (it != v.originalUri) hiddenDerivativeUris += it }
            }

            val entries = mutableListOf<LogicalMediaEntry>()
            val processedCaptureIds = mutableSetOf<String>()

            for (item in combinedItems) {
                val uriStr = item.uri.toString()
                if (hiddenDerivativeUris.contains(uriStr)) continue

                val version = versionByOriginal[uriStr]
                if (version != null) {
                    if (!processedCaptureIds.add(version.captureId)) continue
                    val origItem = byUri[version.originalUri] ?: item
                    val aiItem = version.aiEditedUri?.let { byUri[it] }
                    val editedItem = version.latestEditedUri?.let { byUri[it] }
                    val chosenUri = version.resolvedFinalUri()
                    val display = byUri[chosenUri] ?: aiItem.takeIf { version.finalType == PhotoVersionType.AI_EDITED } ?: origItem
                    val intel = intelligenceMap[display.uri.toString()] ?: intelligenceMap[origItem.uri.toString()]
                    entries += LogicalMediaEntry(
                        displayItem = display.copy(
                            // Keep original capture timeline order stable even when AI derivative finishes later
                            dateAddedSec = origItem.dateAddedSec,
                        ),
                        version = version,
                        originalItem = origItem,
                        aiItem = aiItem,
                        editedItem = editedItem,
                        intelligence = intel,
                    )
                } else {
                    entries += LogicalMediaEntry(
                        displayItem = item,
                        intelligence = intelligenceMap[uriStr],
                    )
                }
            }

            // Include any Trash-exempt photo_versions whose original is temporarily missing from the current page
            for (v in photoVersions) {
                if (processedCaptureIds.contains(v.captureId)) continue
                val fallbackUri = v.resolvedFinalUri()
                val found = byUri[fallbackUri] ?: v.aiEditedUri?.let { byUri[it] } ?: v.latestEditedUri?.let { byUri[it] }
                if (found != null) {
                    processedCaptureIds += v.captureId
                    entries += LogicalMediaEntry(
                        displayItem = found,
                        version = v,
                        originalItem = byUri[v.originalUri],
                        aiItem = v.aiEditedUri?.let { byUri[it] },
                        editedItem = v.latestEditedUri?.let { byUri[it] },
                        intelligence = intelligenceMap[found.uri.toString()],
                    )
                }
            }
            return entries
        }

    val albumSummaries: List<AlbumSummary>
        get() {
            val entries = logicalEntries
            val custom = customAlbums.map { album ->
                val uris = albumMediaLinks.filter { it.albumId == album.id }.map { it.mediaUri }.toSet()
                val matched = entries.filter {
                    uris.contains(it.displayItem.uri.toString()) || uris.contains(it.originalUri.toString())
                }
                AlbumSummary(
                    id = "custom:${album.id}",
                    name = album.name,
                    count = matched.size,
                    coverUri = album.coverUri?.let { Uri.parse(it) } ?: matched.firstOrNull()?.displayItem?.uri,
                    isCustom = true,
                )
            }
            val folders = entries.groupBy { it.displayItem.bucketName }
                .map { (name, list) ->
                    AlbumSummary(
                        id = "bucket:$name",
                        name = name,
                        count = list.size,
                        coverUri = list.firstOrNull()?.displayItem?.uri,
                        isCustom = false,
                    )
                }
                .sortedByDescending { it.count }
            return custom + folders
        }

    val smartCollections: List<SmartCollection>
        get() {
            val entries = logicalEntries
            val defs = listOf(
                Triple("sc_ai", "AI Enhanced", entries.filter { it.hasAiVersion }),
                Triple("sc_edited", "Edited", entries.filter { it.hasEditedVersion || editedUris.contains(it.displayItem.uri.toString()) || editedUris.contains(it.originalUri.toString()) }),
                Triple("sc_favs", "Favourites", entries.filter { isEntryFavourite(it) }),
                Triple("sc_screenshots", "Screenshots", entries.filter { it.displayItem.bucketName.contains("screenshot", ignoreCase = true) || it.searchTags.contains("screenshot") }),
                Triple("sc_nature", "Nature", entries.filter { it.searchTags.any { t -> t.contains("nature", ignoreCase = true) || t.contains("landscape", ignoreCase = true) } }),
                Triple("sc_portraits", "Portraits", entries.filter { it.searchTags.any { t -> t.contains("portrait", ignoreCase = true) } }),
                Triple("sc_night", "Low Light", entries.filter { it.searchTags.any { t -> t.contains("night", ignoreCase = true) || t.contains("low", ignoreCase = true) } }),
                Triple("sc_advisory", "Review", entries.filter { it.qualityFlags.isNotEmpty() }),
            )
            return defs.mapNotNull { (id, title, list) ->
                if (list.isEmpty()) null
                else SmartCollection(
                    id = id,
                    title = title,
                    count = list.size,
                    coverUri = list.first().displayItem.uri,
                    queryTag = when (id) {
                        "sc_ai" -> "ai"
                        "sc_edited" -> "edited"
                        "sc_favs" -> "fav"
                        "sc_screenshots" -> "screenshot"
                        "sc_nature" -> "nature"
                        "sc_portraits" -> "portrait"
                        "sc_night" -> "night"
                        "sc_advisory" -> "review"
                        else -> title.lowercase(Locale.US)
                    },
                )
            }
        }

    fun isEntryFavourite(entry: LogicalMediaEntry): Boolean =
        favouriteUris.contains(entry.displayItem.uri.toString()) ||
            favouriteUris.contains(entry.originalUri.toString())

    val visibleEntries: List<LogicalMediaEntry>
        get() {
            if (activeTab == GalleryTab.DOCUMENTS) return emptyList()
            if (activeTab == GalleryTab.TRASH) {
                return trashedItems.map { LogicalMediaEntry(displayItem = it) }
            }

            val allEntries = logicalEntries
            var base = when (activeTab) {
                GalleryTab.ALL -> allEntries
                GalleryTab.PHOTOS -> allEntries.filter { !it.displayItem.isVideo }
                GalleryTab.VIDEOS -> allEntries.filter { it.displayItem.isVideo }
                GalleryTab.ALBUMS -> {
                    val albumId = selectedAlbumId
                    if (albumId == null) {
                        allEntries
                    } else if (isSelectedAlbumCustom) {
                        val rawId = albumId.removePrefix("custom:")
                        val uris = albumMediaLinks.filter { it.albumId == rawId }.map { it.mediaUri }.toSet()
                        allEntries.filter {
                            uris.contains(it.displayItem.uri.toString()) || uris.contains(it.originalUri.toString())
                        }
                    } else {
                        val folder = albumId.removePrefix("bucket:")
                        allEntries.filter { it.displayItem.bucketName == folder }
                    }
                }
                GalleryTab.FAVOURITES -> allEntries.filter { isEntryFavourite(it) }
                GalleryTab.RECENT -> {
                    val weekAgo = (System.currentTimeMillis() / 1000L) - (7L * 24L * 3600L)
                    allEntries.filter { it.displayItem.dateAddedSec >= weekAgo }
                }
                GalleryTab.EDITED -> allEntries.filter {
                    it.hasEditedVersion ||
                        it.hasAiVersion ||
                        editedUris.contains(it.displayItem.uri.toString()) ||
                        editedUris.contains(it.originalUri.toString())
                }
                GalleryTab.DOCUMENTS, GalleryTab.TRASH -> emptyList()
            }

            if (searchQuery.isNotBlank()) {
                val q = searchQuery.trim().lowercase(Locale.US)
                val dateFmt = SimpleDateFormat("MMM d yyyy MMMM", Locale.US)
                base = base.filter { entry ->
                    val m = entry.displayItem
                    when (q) {
                        "video", "videos" -> m.isVideo
                        "photo", "photos" -> !m.isVideo
                        "ai" -> entry.hasAiVersion || entry.searchTags.any { it.contains("ai", true) }
                        "edited" -> entry.hasEditedVersion || entry.hasAiVersion || editedUris.contains(m.uri.toString())
                        "fav", "favourite", "favourites" -> isEntryFavourite(entry)
                        "review" -> entry.qualityFlags.isNotEmpty()
                        else -> {
                            val dateStr = dateFmt.format(Date(m.dateAddedSec * 1000L)).lowercase(Locale.US)
                            m.displayName.lowercase(Locale.US).contains(q) ||
                                m.bucketName.lowercase(Locale.US).contains(q) ||
                                m.mimeType.lowercase(Locale.US).contains(q) ||
                                dateStr.contains(q) ||
                                entry.searchTags.any { it.lowercase(Locale.US).contains(q) } ||
                                entry.qualityFlags.any { it.lowercase(Locale.US).contains(q) }
                        }
                    }
                }
            }

            return when (sortOrder) {
                GallerySortOrder.NEWEST -> base.sortedByDescending { it.displayItem.dateAddedSec }
                GallerySortOrder.OLDEST -> base.sortedBy { it.displayItem.dateAddedSec }
                GallerySortOrder.LARGEST -> base.sortedByDescending { it.displayItem.sizeBytes }
                GallerySortOrder.NAME -> base.sortedBy { it.displayItem.displayName.lowercase(Locale.US) }
            }
        }

    // Backwards-compatible convenience alias
    val visibleItems: List<MediaItem>
        get() = visibleEntries.map { it.displayItem }

    val groupedEntries: List<DateGroup>
        get() = groupEntriesByDate(visibleEntries)
}

@OptIn(FlowPreview::class)
class GalleryViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = MediaRepository(application)
    private val dao = MiraDatabase.getInstance(application).miraDao()
    private val settingsRepo = SettingsRepository(application)
    private val uploadRepo = GooglePhotosUploadRepository.getInstance(application)

    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    private var loadedLimit = INITIAL_PAGE_SIZE
    private var refreshJob: Job? = null
    private var indexJob: Job? = null
    private var sortAppliedFromPrefs = false
    private var pendingUploadEntriesAfterAuth: List<LogicalMediaEntry> = emptyList()

    init {
        viewModelScope.launch {
            dao.observeFavouriteUris().collect { list ->
                _uiState.update { it.copy(favouriteUris = list.toSet()) }
            }
        }
        viewModelScope.launch {
            dao.observeRecentlyEditedUris().collect { list ->
                _uiState.update { it.copy(editedUris = list.toSet()) }
            }
        }
        viewModelScope.launch {
            dao.observeDocuments().collect { docs ->
                _uiState.update { it.copy(documents = docs) }
            }
        }
        viewModelScope.launch {
            dao.observePhotoVersions().collect { versions ->
                _uiState.update { it.copy(photoVersions = versions) }
            }
        }
        viewModelScope.launch {
            dao.observeCustomAlbums().collect { albums ->
                _uiState.update { it.copy(customAlbums = albums) }
            }
        }
        viewModelScope.launch {
            dao.observeAllAlbumMedia().collect { links ->
                _uiState.update { it.copy(albumMediaLinks = links) }
            }
        }
        viewModelScope.launch {
            dao.observeAllIntelligence().collect { list ->
                _uiState.update { it.copy(intelligenceMap = list.associateBy { e -> e.mediaUri }) }
            }
        }
        viewModelScope.launch {
            uploadRepo.observeUploadStatesByUri().collect { map ->
                _uiState.update {
                    it.copy(
                        uploadStatesByUri = map,
                        uploadSummary = GooglePhotosQueueSummary.from(map.values.toList()),
                    )
                }
            }
        }
        viewModelScope.launch {
            settingsRepo.settingsFlow.collect { s ->
                val savedSort = runCatching { GallerySortOrder.valueOf(s.galleryDefaultSort) }
                    .getOrDefault(GallerySortOrder.NEWEST)
                _uiState.update { curr ->
                    curr.copy(
                        layoutMode = s.galleryLayout,
                        columns = s.galleryColumns,
                        autoPlayVideos = s.galleryAutoPlayVideos,
                        autoShowComparisonInViewer = s.autoShowComparisonInViewer,
                        sortOrder = if (!sortAppliedFromPrefs) savedSort else curr.sortOrder,
                        settings = s,
                    )
                }
                sortAppliedFromPrefs = true
            }
        }
        // Reactive MediaStore observer: new captures, AI outputs, or external deletions refresh automatically
        viewModelScope.launch {
            repo.observeMediaChanges()
                .debounce(450L)
                .collect {
                    refresh(silent = true)
                }
        }
    }

    fun refresh(silent: Boolean = false) {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(isLoading = it.allItems.isEmpty(), errorMessage = null) }
            }
            try {
                val stamp = repo.readSyncStamp()
                val prevVersion = dao.getMetaValue(META_MS_VERSION)
                if (prevVersion != stamp.version) {
                    dao.putMetaValue(MediaIndexMetaEntity(META_MS_VERSION, stamp.version))
                }
                dao.putMetaValue(MediaIndexMetaEntity(META_MS_GENERATION, stamp.generation.toString()))

                // Paged fetch keeps initial Gallery open snappy even on large libraries
                val page = repo.loadMediaPage(limit = loadedLimit + 1, offset = 0)
                val hasMore = page.size > loadedLimit
                val trimmed = if (hasMore) page.take(loadedLimit) else page
                val trashed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) repo.loadTrashedMedia() else emptyList()

                _uiState.update { curr ->
                    // Keep selection stable across refreshes for items still present
                    val available = (trimmed + curr.importedItems).map { it.uri.toString() }.toSet()
                    val retainedSel = curr.selectedUris.filter { available.contains(it) }.toSet()
                    curr.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        hasMorePages = hasMore,
                        allItems = trimmed,
                        trashedItems = trashed,
                        selectedUris = retainedSel,
                        isSelectionMode = retainedSel.isNotEmpty(),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        errorMessage = t.localizedMessage ?: "Unable to read device media",
                    )
                }
            }
        }
    }

    fun loadMore() {
        if (_uiState.value.isLoadingMore || !_uiState.value.hasMorePages) return
        _uiState.update { it.copy(isLoadingMore = true) }
        loadedLimit += PAGE_INCREMENT
        refresh(silent = true)
    }

    fun addImportedUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val nowSec = System.currentTimeMillis() / 1000L
        val added = uris.mapIndexed { idx, uri ->
            MediaItem(
                id = -(nowSec + idx),
                uri = uri,
                displayName = uri.lastPathSegment ?: "Imported_${idx + 1}",
                bucketName = "Imported",
                dateAddedSec = nowSec,
                sizeBytes = 0L,
                width = 0,
                height = 0,
                durationMs = 0L,
                isVideo = false,
                mimeType = "image/*",
            )
        }
        _uiState.update { curr ->
            curr.copy(
                importedItems = (added + curr.importedItems).distinctBy { it.uri.toString() },
                statusMessage = "Imported ${uris.size} photo(s)",
            )
        }
    }

    fun selectDestination(dest: GalleryDestination) {
        _uiState.update { curr ->
            val nextTab = when (dest) {
                GalleryDestination.TIMELINE -> if (curr.activeTab in listOf(GalleryTab.ALBUMS, GalleryTab.DOCUMENTS, GalleryTab.TRASH)) GalleryTab.ALL else curr.activeTab
                GalleryDestination.ALBUMS -> GalleryTab.ALBUMS
                GalleryDestination.DOCUMENTS -> GalleryTab.DOCUMENTS
                GalleryDestination.TRASH -> GalleryTab.TRASH
            }
            curr.copy(
                activeDestination = dest,
                activeTab = nextTab,
                selectedAlbumId = if (dest != GalleryDestination.ALBUMS) null else curr.selectedAlbumId,
                selectedAlbumName = if (dest != GalleryDestination.ALBUMS) null else curr.selectedAlbumName,
                selectedUris = emptySet(),
                isSelectionMode = false,
            )
        }
    }

    fun selectTab(tab: GalleryTab) {
        val dest = when (tab) {
            GalleryTab.ALBUMS -> GalleryDestination.ALBUMS
            GalleryTab.DOCUMENTS -> GalleryDestination.DOCUMENTS
            GalleryTab.TRASH -> GalleryDestination.TRASH
            else -> GalleryDestination.TIMELINE
        }
        _uiState.update {
            it.copy(
                activeDestination = dest,
                activeTab = tab,
                selectedAlbumId = if (tab != GalleryTab.ALBUMS) null else it.selectedAlbumId,
                selectedAlbumName = if (tab != GalleryTab.ALBUMS) null else it.selectedAlbumName,
                selectedUris = emptySet(),
                isSelectionMode = false,
            )
        }
    }

    fun selectAlbumSummary(album: AlbumSummary?) {
        _uiState.update {
            it.copy(
                selectedAlbumId = album?.id,
                selectedAlbumName = album?.name,
                isSelectedAlbumCustom = album?.isCustom == true,
                selectedUris = emptySet(),
                isSelectionMode = false,
            )
        }
    }

    fun selectAlbum(name: String?) {
        if (name == null) {
            selectAlbumSummary(null)
        } else {
            _uiState.update {
                it.copy(
                    selectedAlbumId = "bucket:$name",
                    selectedAlbumName = name,
                    isSelectedAlbumCustom = false,
                )
            }
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun cycleSortOrder() {
        val all = GallerySortOrder.entries
        val next = all[(all.indexOf(_uiState.value.sortOrder) + 1) % all.size]
        _uiState.update { it.copy(sortOrder = next) }
        viewModelScope.launch { settingsRepo.update { it.copy(galleryDefaultSort = next.name) } }
    }

    fun toggleLayoutMode() {
        val next = if (_uiState.value.layoutMode == GalleryLayoutMode.GRID) {
            GalleryLayoutMode.MASONRY
        } else {
            GalleryLayoutMode.GRID
        }
        _uiState.update { it.copy(layoutMode = next) }
        viewModelScope.launch { settingsRepo.update { it.copy(galleryLayout = next) } }
    }

    fun setColumns(cols: Int) {
        val clamped = cols.coerceIn(2, 5)
        if (clamped == _uiState.value.columns) return
        _uiState.update { it.copy(columns = clamped) }
        viewModelScope.launch { settingsRepo.update { it.copy(galleryColumns = clamped) } }
    }

    fun toggleSelection(uri: Uri) {
        val key = uri.toString()
        _uiState.update { curr ->
            val next = curr.selectedUris.toMutableSet()
            if (!next.add(key)) next.remove(key)
            curr.copy(selectedUris = next, isSelectionMode = next.isNotEmpty())
        }
    }

    fun selectAllVisible() {
        _uiState.update { curr ->
            val all = curr.visibleEntries.map { it.displayItem.uri.toString() }.toSet()
            curr.copy(selectedUris = all, isSelectionMode = all.isNotEmpty())
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedUris = emptySet(), isSelectionMode = false) }
    }

    fun toggleFavourite(uri: Uri) {
        val key = uri.toString()
        viewModelScope.launch {
            if (_uiState.value.favouriteUris.contains(key)) {
                dao.removeFavourite(key)
            } else {
                dao.addFavourite(FavouriteMediaEntity(key))
            }
        }
    }

    fun favouriteSelected() {
        val uris = _uiState.value.selectedUris.toList()
        if (uris.isEmpty()) return
        viewModelScope.launch {
            uris.forEach { dao.addFavourite(FavouriteMediaEntity(it)) }
            _uiState.update {
                it.copy(
                    statusMessage = "Added ${uris.size} item(s) to Favourites",
                    selectedUris = emptySet(),
                    isSelectionMode = false,
                )
            }
        }
    }

    // ─── Version Selection & Safe Retry ───

    fun setFinalVersion(captureId: String, type: PhotoVersionType) {
        viewModelScope.launch {
            dao.setFinalVersion(captureId, type.name)
            val label = when (type) {
                PhotoVersionType.ORIGINAL -> "Original"
                PhotoVersionType.AI_EDITED -> "AI Edited"
                PhotoVersionType.EDITED -> "Edited Copy"
            }
            _uiState.update { it.copy(statusMessage = "$label set as Final") }
        }
    }

    fun retryAiEnhancement(entry: LogicalMediaEntry) {
        val v = entry.version ?: return
        val s = _uiState.value.settings
        val aiSettings = s.toAIProcessingSettings().let {
            if (it.masterMode == AIStrengthMode.OFF) it.copy(masterMode = AIStrengthMode.NATURAL) else it
        }
        PostCaptureAiQueue.enqueue(
            context = getApplication(),
            request = PostCaptureAiRequest(
                captureId = v.captureId,
                originalUri = Uri.parse(v.originalUri),
                aiSettings = aiSettings,
                autoUseAiAsFinal = s.autoUseAiAsFinal,
                jpegQuality = s.jpegQuality,
                format = s.imageFormat,
                relativeFolder = s.saveLocationFolder,
                preserveExif = s.preserveExif,
                stripLocation = !s.savePhotoLocation,
                captureTimeMillis = v.captureTimeMs,
            ),
        )
        _uiState.update { it.copy(statusMessage = "Queued AI enhancement retry…") }
    }

    fun deleteOnlyAiDerivative(entry: LogicalMediaEntry) {
        val v = entry.version ?: return
        val aiUri = v.aiEditedUri?.let { Uri.parse(it) } ?: return
        viewModelScope.launch {
            val sender = repo.createTrashIntentSender(listOf(aiUri), moveToTrash = true)
            if (sender != null) {
                dao.clearAiDerivative(v.captureId)
                _uiState.update { it.copy(pendingIntentSender = sender, statusMessage = "Original kept safe") }
            } else {
                repo.deleteMedia(aiUri)
                dao.clearAiDerivative(v.captureId)
                _uiState.update { it.copy(statusMessage = "AI copy removed • Original preserved") }
                refresh(silent = true)
            }
        }
    }

    // ─── Custom Album CRUD ───

    fun createCustomAlbum(name: String, initialUris: List<String> = emptyList()) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val id = UUID.randomUUID().toString()
            dao.upsertCustomAlbum(
                CustomAlbumEntity(
                    id = id,
                    name = clean,
                    coverUri = initialUris.firstOrNull(),
                )
            )
            if (initialUris.isNotEmpty()) {
                dao.addMediaToAlbum(initialUris.map { AlbumMediaEntity(id, it) })
            }
            _uiState.update {
                it.copy(
                    statusMessage = "Created album \"$clean\"",
                    selectedUris = emptySet(),
                    isSelectionMode = false,
                )
            }
        }
    }

    fun renameCustomAlbum(albumId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        val rawId = albumId.removePrefix("custom:")
        viewModelScope.launch {
            dao.renameCustomAlbum(rawId, clean)
            _uiState.update {
                it.copy(
                    selectedAlbumName = if (it.selectedAlbumId == albumId) clean else it.selectedAlbumName,
                    statusMessage = "Renamed album to \"$clean\"",
                )
            }
        }
    }

    fun deleteCustomAlbum(albumId: String) {
        val rawId = albumId.removePrefix("custom:")
        viewModelScope.launch {
            dao.deleteCustomAlbum(rawId)
            _uiState.update {
                it.copy(
                    selectedAlbumId = if (it.selectedAlbumId == albumId) null else it.selectedAlbumId,
                    selectedAlbumName = if (it.selectedAlbumId == albumId) null else it.selectedAlbumName,
                    statusMessage = "Album removed (photos kept safe)",
                )
            }
        }
    }

    fun addSelectedToAlbum(album: CustomAlbumEntity) {
        val uris = _uiState.value.selectedUris.toList()
        if (uris.isEmpty()) return
        viewModelScope.launch {
            dao.addMediaToAlbum(uris.map { AlbumMediaEntity(album.id, it) })
            _uiState.update {
                it.copy(
                    statusMessage = "Added ${uris.size} item(s) to \"${album.name}\"",
                    selectedUris = emptySet(),
                    isSelectionMode = false,
                )
            }
        }
    }

    // ─── Trash / Restore / Delete ───

    fun requestMoveToTrash(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val sender = repo.createTrashIntentSender(uris, moveToTrash = true)
            if (sender != null) {
                _uiState.update {
                    it.copy(
                        pendingIntentSender = sender,
                        selectedUris = emptySet(),
                        isSelectionMode = false,
                    )
                }
            } else {
                // Pre-API 30 fallback: delete after explicit confirmation
                deleteItems(uris)
            }
        }
    }

    fun requestRestoreFromTrash(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val sender = repo.createTrashIntentSender(uris, moveToTrash = false)
            if (sender != null) {
                _uiState.update { it.copy(pendingIntentSender = sender) }
            } else {
                _uiState.update { it.copy(statusMessage = "Restore requires Android 11+") }
            }
        }
    }

    fun requestPermanentDelete(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val sender = repo.createDeleteIntentSender(uris)
            if (sender != null) {
                _uiState.update {
                    it.copy(
                        pendingIntentSender = sender,
                        selectedUris = emptySet(),
                        isSelectionMode = false,
                    )
                }
            } else {
                deleteItems(uris)
            }
        }
    }

    fun clearPendingIntentSender(succeeded: Boolean) {
        _uiState.update {
            it.copy(
                pendingIntentSender = null,
                statusMessage = if (succeeded) "Library updated" else null,
            )
        }
        if (succeeded) refresh(silent = true)
    }

    fun deleteItems(uris: List<Uri>) {
        viewModelScope.launch {
            var deleted = 0
            uris.forEach { uri ->
                if (repo.deleteMedia(uri)) {
                    deleted++
                    dao.removeFavourite(uri.toString())
                    dao.removeMediaFromAllAlbums(uri.toString())
                    dao.deleteIntelligence(uri.toString())
                    val v = dao.findPhotoVersionByAnyUri(uri.toString())
                    if (v != null && v.originalUri == uri.toString()) {
                        dao.deletePhotoVersion(v.captureId)
                    } else if (v != null && v.aiEditedUri == uri.toString()) {
                        dao.clearAiDerivative(v.captureId)
                    }
                }
            }
            val uriStrings = uris.map { it.toString() }.toSet()
            _uiState.update { curr ->
                curr.copy(
                    importedItems = curr.importedItems.filterNot { uriStrings.contains(it.uri.toString()) },
                    selectedUris = emptySet(),
                    isSelectionMode = false,
                    statusMessage = if (deleted > 0) "Deleted $deleted item(s)" else "Item removed from view",
                )
            }
            refresh(silent = true)
        }
    }

    // ─── Bounded On-Device Intelligence Indexing & Duplicate Scan ───

    fun runDuplicateAndQualityScan() {
        if (indexJob?.isActive == true) return
        val itemsToScan = _uiState.value.combinedItems.filter { !it.isVideo }.take(MAX_INDEX_BATCH)
        if (itemsToScan.isEmpty()) {
            _uiState.update { it.copy(duplicateGroups = emptyList(), isScanningDuplicates = false) }
            return
        }
        indexJob = viewModelScope.launch {
            _uiState.update { it.copy(isScanningDuplicates = true) }
            try {
                val groups = AIScheduler.runPrioritized(
                    priority = AIPriority.P4_BACKGROUND_INDEX,
                    taskName = "Gallery Duplicate & Quality Index",
                    dispatcher = Dispatchers.IO,
                ) {
                    val health = ThermalAndMemoryMonitor.snapshot.value
                    val maxWork = if (health.activeProfile.useStripFallbackAlways) 40 else itemsToScan.size
                    val existing = _uiState.value.intelligenceMap.toMutableMap()

                    for (item in itemsToScan.take(maxWork)) {
                        val key = item.uri.toString()
                        val cached = existing[key]
                        if (cached != null && cached.sizeBytes == item.sizeBytes && cached.exactHash.isNotBlank()) continue

                        val exact = MediaIntelligenceEngine.computeContentFingerprint(getApplication(), item.uri, item.sizeBytes)
                        val thumb = ImageExportHelper.decodeSampledBitmap(getApplication(), item.uri, maxDimension = 256)
                        var dHash: Long? = null
                        var sharpness = 0.5f
                        var flags = ""
                        var tags = ""
                        if (thumb != null) {
                            val w = thumb.width
                            val h = thumb.height
                            val px = IntArray(w * h)
                            thumb.getPixels(px, 0, w, 0, 0, w, h)
                            dHash = MediaIntelligenceEngine.computeDHash(px, w, h)
                            val (s, f, t) = MediaIntelligenceEngine.evaluateQualityAndTags(
                                pixels = px,
                                width = w,
                                height = h,
                                bucketName = item.bucketName,
                                displayName = item.displayName,
                            )
                            sharpness = s
                            flags = f.joinToString(",")
                            tags = t.joinToString(",")
                            if (!thumb.isRecycled) thumb.recycle()
                        }
                        val entity = MediaIntelligenceEntity(
                            mediaUri = key,
                            sizeBytes = item.sizeBytes,
                            exactHash = exact,
                            dHash = dHash,
                            sharpnessScore = sharpness,
                            qualityFlags = flags,
                            tags = tags,
                        )
                        dao.upsertIntelligence(entity)
                        existing[key] = entity
                    }
                    MediaIntelligenceEngine.findDuplicateGroups(itemsToScan, existing)
                }
                _uiState.update {
                    it.copy(
                        duplicateGroups = groups,
                        isScanningDuplicates = false,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _uiState.update {
                    it.copy(
                        isScanningDuplicates = false,
                        statusMessage = "Scan interrupted; cached results preserved",
                    )
                }
            }
        }
    }

    // ─── Documents (preserved identically) ───

    fun importPdfDocuments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var count = 0
            try {
                for (uri in uris) {
                    runCatching {
                        getApplication<Application>().contentResolver.takePersistableUriPermission(
                            uri,
                            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                    val pages = DocumentProcessor.getPdfPageCount(getApplication(), uri).coerceAtLeast(1)
                    val title = uri.lastPathSegment?.substringAfterLast('/')?.removeSuffix(".pdf")
                        ?.ifBlank { "Imported PDF" } ?: "Imported PDF"
                    dao.upsertDocument(
                        DocumentEntity(
                            id = UUID.randomUUID().toString(),
                            title = title,
                            fileUri = uri.toString(),
                            pageCount = pages,
                        )
                    )
                    count++
                }
                _uiState.update { it.copy(statusMessage = "Imported $count PDF(s)") }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _uiState.update { it.copy(statusMessage = "Could not import selected PDF") }
            }
        }
    }

    fun renameDocument(id: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch { dao.renameDocument(id, clean) }
    }

    fun toggleDocumentFavourite(doc: DocumentEntity) {
        viewModelScope.launch { dao.setDocumentFavourite(doc.id, !doc.isFavourite) }
    }

    fun deleteDocument(doc: DocumentEntity) {
        viewModelScope.launch {
            dao.deleteDocument(doc.id)
            _uiState.update { it.copy(statusMessage = "Removed \"${doc.title}\" from library") }
        }
    }

    fun mergeDocuments(docs: List<DocumentEntity>) {
        if (docs.size < 2) return
        viewModelScope.launch {
            _uiState.update { it.copy(statusMessage = "Merging ${docs.size} PDFs…") }
            val result = try {
                AIScheduler.runPrioritized(
                    priority = AIPriority.P4_BACKGROUND_INDEX,
                    taskName = "Merge PDFs",
                    dispatcher = Dispatchers.IO,
                ) {
                    val uris = docs.map { Uri.parse(it.fileUri) }
                    DocumentProcessor.mergePdfs(
                        context = getApplication(),
                        uris = uris,
                        mergedTitle = "MIRA_Merged_${System.currentTimeMillis() % 100000}",
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
            if (result != null) {
                dao.upsertDocument(
                    DocumentEntity(
                        id = UUID.randomUUID().toString(),
                        title = result.fileName.removeSuffix(".pdf"),
                        fileUri = result.uri.toString(),
                        pageCount = result.pageCount,
                        sizeBytes = result.sizeBytes,
                    )
                )
                _uiState.update { it.copy(statusMessage = "Merged into ${result.fileName} (${result.pageCount} pg)") }
            } else {
                _uiState.update { it.copy(statusMessage = "Merge failed for selected PDFs") }
            }
        }
    }

    // ─── Google Photos Direct Upload ───

    fun requestUploadToGooglePhotos(entries: List<LogicalMediaEntry>) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val settings = _uiState.value.settings
            if (!settings.googlePhotosAccountConnected) {
                when (val auth = uploadRepo.getAuthManager().authorize(ctx)) {
                    is GooglePhotosAuthOutcome.Authorized -> {
                        settingsRepo.update { it.copy(googlePhotosAccountConnected = true) }
                        enqueueResolvedEntries(entries, settings.copy(googlePhotosAccountConnected = true))
                    }
                    is GooglePhotosAuthOutcome.NeedsResolution -> {
                        pendingUploadEntriesAfterAuth = entries
                        _uiState.update { it.copy(pendingGooglePhotosAuthSender = auth.intentSender) }
                    }
                    is GooglePhotosAuthOutcome.SetupRequired -> {
                        _uiState.update {
                            it.copy(
                                statusMessage = auth.reason,
                                selectedUris = emptySet(),
                                isSelectionMode = false,
                            )
                        }
                    }
                    is GooglePhotosAuthOutcome.Cancelled -> {
                        _uiState.update { it.copy(statusMessage = "Google Photos sign-in cancelled") }
                    }
                    is GooglePhotosAuthOutcome.Error -> {
                        _uiState.update { it.copy(statusMessage = auth.message) }
                    }
                }
                return@launch
            }
            enqueueResolvedEntries(entries, settings)
        }
    }

    fun handleGooglePhotosAuthResult(resultData: Intent?) {
        val pending = pendingUploadEntriesAfterAuth
        pendingUploadEntriesAfterAuth = emptyList()
        _uiState.update { it.copy(pendingGooglePhotosAuthSender = null) }

        val ctx = getApplication<Application>()
        when (val outcome = uploadRepo.getAuthManager().handleResolutionResult(ctx, resultData)) {
            is GooglePhotosAuthOutcome.Authorized -> {
                viewModelScope.launch {
                    settingsRepo.update { it.copy(googlePhotosAccountConnected = true) }
                    val updated = _uiState.value.settings.copy(googlePhotosAccountConnected = true)
                    if (pending.isNotEmpty()) {
                        enqueueResolvedEntries(pending, updated)
                    } else {
                        _uiState.update { it.copy(statusMessage = "Google Photos connected") }
                    }
                }
            }
            is GooglePhotosAuthOutcome.SetupRequired -> {
                _uiState.update { it.copy(statusMessage = outcome.reason) }
            }
            is GooglePhotosAuthOutcome.Cancelled -> {
                _uiState.update { it.copy(statusMessage = "Google Photos authorization cancelled") }
            }
            is GooglePhotosAuthOutcome.Error -> {
                _uiState.update { it.copy(statusMessage = outcome.message) }
            }
            is GooglePhotosAuthOutcome.NeedsResolution -> {
                _uiState.update { it.copy(statusMessage = "Additional authorization required") }
            }
        }
    }

    fun clearPendingGooglePhotosAuthSender() {
        pendingUploadEntriesAfterAuth = emptyList()
        _uiState.update { it.copy(pendingGooglePhotosAuthSender = null) }
    }

    private suspend fun enqueueResolvedEntries(
        entries: List<LogicalMediaEntry>,
        settings: MiraSettings,
    ) {
        val ctx = getApplication<Application>()
        val requests = entries.map { entry ->
            val media = entry.displayItem
            val versionType = entry.finalVersionType
            GooglePhotosUploadRepository.buildRequestFromUri(
                context = ctx,
                uri = media.uri,
                fallbackMimeType = media.mimeType,
                fallbackDisplayName = media.displayName,
                fallbackSizeBytes = media.sizeBytes,
                captureId = entry.version?.captureId,
                versionType = versionType,
                userInitiated = true,
            )
        }
        val result = uploadRepo.enqueueItems(requests)
        if (result.queuedCount > 0) {
            uploadRepo.scheduleUploadWork(ctx, settings)
        }
        val summary = buildString {
            when {
                result.queuedCount > 0 -> {
                    append("Queued ${result.queuedCount} item(s) for Google Photos")
                    if (settings.googlePhotosWifiOnly) append(" (Wi-Fi)")
                }
                result.skippedAlreadyUploaded > 0 -> append("Already uploaded to Google Photos")
                result.skippedAlreadyQueued > 0 -> append("Already queued for upload")
                result.rejectedUnsupported.isNotEmpty() -> append(result.rejectedUnsupported.first())
                else -> append("Nothing to upload")
            }
            if (result.queuedCount > 0 && result.skippedAlreadyUploaded > 0) {
                append(" • ${result.skippedAlreadyUploaded} already uploaded")
            }
            if (result.queuedCount > 0 && result.rejectedUnsupported.isNotEmpty()) {
                append(" • ${result.rejectedUnsupported.size} unsupported")
            }
        }
        _uiState.update {
            it.copy(
                statusMessage = summary,
                selectedUris = emptySet(),
                isSelectionMode = false,
            )
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    companion object {
        private const val INITIAL_PAGE_SIZE = 240
        private const val PAGE_INCREMENT = 240
        private const val MAX_INDEX_BATCH = 160
        private const val META_MS_VERSION = "mediastore_version"
        private const val META_MS_GENERATION = "mediastore_generation"
    }
}

private fun groupEntriesByDate(items: List<LogicalMediaEntry>): List<DateGroup> {
    if (items.isEmpty()) return emptyList()
    val calNow = Calendar.getInstance()
    val todayYear = calNow.get(Calendar.YEAR)
    val todayDay = calNow.get(Calendar.DAY_OF_YEAR)
    val monthFmt = SimpleDateFormat("MMMM yyyy", Locale.US)

    val map = LinkedHashMap<String, MutableList<LogicalMediaEntry>>()
    items.forEach { entry ->
        val ts = entry.displayItem.dateAddedSec * 1000L
        val itemCal = Calendar.getInstance().apply { timeInMillis = ts }
        val y = itemCal.get(Calendar.YEAR)
        val d = itemCal.get(Calendar.DAY_OF_YEAR)
        val header = when {
            y == todayYear && d == todayDay -> "Today"
            y == todayYear && d == todayDay - 1 -> "Yesterday"
            else -> monthFmt.format(Date(ts))
        }
        map.getOrPut(header) { mutableListOf() }.add(entry)
    }
    return map.map { DateGroup(it.key, it.value) }
}
