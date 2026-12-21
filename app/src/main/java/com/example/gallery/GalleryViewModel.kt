package com.example.gallery

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AIPriority
import com.example.ai.AIScheduler
import com.example.core.GalleryLayoutMode
import com.example.core.SettingsRepository
import com.example.data.DocumentEntity
import com.example.data.FavouriteMediaEntity
import com.example.data.MediaItem
import com.example.data.MediaRepository
import com.example.data.MiraDatabase
import com.example.documents.DocumentProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class GalleryTab(val label: String) {
    ALL("All"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    DOCUMENTS("Documents"),
    ALBUMS("Albums"),
    FAVOURITES("Favourites"),
    RECENT("Recent"),
    EDITED("Edited"),
}

enum class GallerySortOrder(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    LARGEST("Largest"),
    NAME("Name"),
}

data class DateGroup(
    val title: String,
    val items: List<MediaItem>,
)

data class GalleryUiState(
    val isLoading: Boolean = true,
    val allItems: List<MediaItem> = emptyList(),
    val importedItems: List<MediaItem> = emptyList(),
    val documents: List<DocumentEntity> = emptyList(),
    val favouriteUris: Set<String> = emptySet(),
    val editedUris: Set<String> = emptySet(),
    val activeTab: GalleryTab = GalleryTab.ALL,
    val selectedAlbum: String? = null,
    val searchQuery: String = "",
    val sortOrder: GallerySortOrder = GallerySortOrder.NEWEST,
    val layoutMode: GalleryLayoutMode = GalleryLayoutMode.GRID,
    val columns: Int = 3,
    val autoPlayVideos: Boolean = true,
    val selectedUris: Set<String> = emptySet(),
    val isSelectionMode: Boolean = false,
    val statusMessage: String? = null,
) {
    val combinedItems: List<MediaItem>
        get() = (importedItems + allItems).distinctBy { it.uri.toString() }

    val albumNames: List<Pair<String, Int>>
        get() = combinedItems.groupBy { it.bucketName }
            .map { (name, list) -> name to list.size }
            .sortedByDescending { it.second }

    val visibleItems: List<MediaItem>
        get() {
            var base = when (activeTab) {
                GalleryTab.ALL -> combinedItems
                GalleryTab.PHOTOS -> combinedItems.filter { !it.isVideo }
                GalleryTab.VIDEOS -> combinedItems.filter { it.isVideo }
                GalleryTab.ALBUMS -> if (selectedAlbum != null) {
                    combinedItems.filter { it.bucketName == selectedAlbum }
                } else {
                    combinedItems
                }
                GalleryTab.FAVOURITES -> combinedItems.filter { favouriteUris.contains(it.uri.toString()) }
                GalleryTab.RECENT -> {
                    val weekAgo = (System.currentTimeMillis() / 1000L) - (7L * 24L * 3600L)
                    combinedItems.filter { it.dateAddedSec >= weekAgo }
                }
                GalleryTab.EDITED -> combinedItems.filter { editedUris.contains(it.uri.toString()) }
                GalleryTab.DOCUMENTS -> emptyList()
            }

            if (searchQuery.isNotBlank()) {
                val q = searchQuery.trim().lowercase(Locale.US)
                base = base.filter {
                    it.displayName.lowercase(Locale.US).contains(q) ||
                        it.bucketName.lowercase(Locale.US).contains(q)
                }
            }

            return when (sortOrder) {
                GallerySortOrder.NEWEST -> base.sortedByDescending { it.dateAddedSec }
                GallerySortOrder.OLDEST -> base.sortedBy { it.dateAddedSec }
                GallerySortOrder.LARGEST -> base.sortedByDescending { it.sizeBytes }
                GallerySortOrder.NAME -> base.sortedBy { it.displayName.lowercase(Locale.US) }
            }
        }

    val groupedItems: List<DateGroup>
        get() = groupByDate(visibleItems)
}

class GalleryViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = MediaRepository(application)
    private val dao = MiraDatabase.getInstance(application).miraDao()
    private val settingsRepo = SettingsRepository(application)

    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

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
            settingsRepo.settingsFlow.collect { s ->
                _uiState.update {
                    it.copy(
                        layoutMode = s.galleryLayout,
                        columns = s.galleryColumns,
                        autoPlayVideos = s.galleryAutoPlayVideos,
                    )
                }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val loaded = repo.loadAllMedia()
            _uiState.update { it.copy(isLoading = false, allItems = loaded) }
        }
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
                statusMessage = "Imported ${uris.size} photo(s)"
            )
        }
    }

    fun selectTab(tab: GalleryTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                selectedAlbum = if (tab != GalleryTab.ALBUMS) null else it.selectedAlbum
            )
        }
    }

    fun selectAlbum(name: String?) {
        _uiState.update { it.copy(selectedAlbum = name) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun cycleSortOrder() {
        val all = GallerySortOrder.entries
        val next = all[(all.indexOf(_uiState.value.sortOrder) + 1) % all.size]
        _uiState.update { it.copy(sortOrder = next) }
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
            val all = curr.visibleItems.map { it.uri.toString() }.toSet()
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

    fun deleteItems(uris: List<Uri>) {
        viewModelScope.launch {
            var deleted = 0
            uris.forEach { uri ->
                if (repo.deleteMedia(uri)) {
                    deleted++
                    dao.removeFavourite(uri.toString())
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
            refresh()
        }
    }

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

    fun clearMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}

private fun groupByDate(items: List<MediaItem>): List<DateGroup> {
    if (items.isEmpty()) return emptyList()
    val calNow = Calendar.getInstance()
    val todayYear = calNow.get(Calendar.YEAR)
    val todayDay = calNow.get(Calendar.DAY_OF_YEAR)
    val monthFmt = SimpleDateFormat("MMMM yyyy", Locale.US)

    val map = LinkedHashMap<String, MutableList<MediaItem>>()
    items.forEach { item ->
        val itemCal = Calendar.getInstance().apply { timeInMillis = item.dateAddedSec * 1000L }
        val y = itemCal.get(Calendar.YEAR)
        val d = itemCal.get(Calendar.DAY_OF_YEAR)
        val header = when {
            y == todayYear && d == todayDay -> "Today"
            y == todayYear && d == todayDay - 1 -> "Yesterday"
            else -> monthFmt.format(Date(item.dateAddedSec * 1000L))
        }
        map.getOrPut(header) { mutableListOf() }.add(item)
    }
    return map.map { DateGroup(it.key, it.value) }
}
