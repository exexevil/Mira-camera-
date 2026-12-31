package com.example.gallery

import android.net.Uri
import com.example.data.AiProcessingStatus
import com.example.data.MediaItem
import com.example.data.MediaIntelligenceEntity
import com.example.data.PhotoVersionEntity
import com.example.data.PhotoVersionType

enum class GalleryTab(val label: String) {
    ALL("All"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    DOCUMENTS("Documents"),
    ALBUMS("Albums"),
    FAVOURITES("Favourites"),
    RECENT("Recent"),
    EDITED("Edited"),
    TRASH("Trash"),
}

enum class GalleryDestination(val label: String) {
    TIMELINE("Timeline"),
    ALBUMS("Albums"),
    DOCUMENTS("Docs"),
    TRASH("Trash"),
}

enum class GallerySortOrder(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    LARGEST("Largest"),
    NAME("Name"),
}

/**
 * Logical gallery entry representing either:
 * - A standalone media item (photo or video), or
 * - A managed MIRA capture pair/group (Original + optional AI Edited + optional Editor derivative)
 *   collapsed into ONE timeline item displaying the currently selected Final version.
 */
data class LogicalMediaEntry(
    val displayItem: MediaItem,
    val version: PhotoVersionEntity? = null,
    val originalItem: MediaItem? = null,
    val aiItem: MediaItem? = null,
    val editedItem: MediaItem? = null,
    val intelligence: MediaIntelligenceEntity? = null,
) {
    val stableKey: String
        get() = version?.captureId?.let { "cap_$it" } ?: displayItem.uri.toString()

    val hasAiVersion: Boolean
        get() = !version?.aiEditedUri.isNullOrBlank()

    val hasEditedVersion: Boolean
        get() = !version?.latestEditedUri.isNullOrBlank()

    val hasMultipleVersions: Boolean
        get() = (version?.hasDerivative == true)

    val aiStatus: AiProcessingStatus?
        get() = version?.statusEnum

    val isAiProcessing: Boolean
        get() = aiStatus == AiProcessingStatus.PENDING || aiStatus == AiProcessingStatus.RUNNING

    val isAiFailed: Boolean
        get() = aiStatus == AiProcessingStatus.FAILED

    val finalVersionType: PhotoVersionType
        get() = version?.finalType ?: PhotoVersionType.ORIGINAL

    val originalUri: Uri
        get() = version?.originalUri?.let { Uri.parse(it) } ?: displayItem.uri

    val aiEditedUri: Uri?
        get() = version?.aiEditedUri?.let { Uri.parse(it) }

    val latestEditedUri: Uri?
        get() = version?.latestEditedUri?.let { Uri.parse(it) }

    val qualityFlags: List<String>
        get() = intelligence?.qualityFlags
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

    /**
     * AI-derived scene labels, tags and OCR retained for the Media Viewer details panel only.
     * Gallery text search deliberately does not consume this metadata.
     */
    val displayTags: List<String>
        get() = buildList {
            version?.tags?.split(",")?.forEach { if (it.isNotBlank()) add(it.trim()) }
            version?.sceneLabel?.takeIf { it.isNotBlank() }?.let { add(it) }
            intelligence?.tags?.split(",")?.forEach { if (it.isNotBlank()) add(it.trim()) }
            intelligence?.ocrSnippet?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.distinct()


}

data class DateGroup(
    val title: String,
    val items: List<LogicalMediaEntry>,
)

data class AlbumSummary(
    val id: String,
    val name: String,
    val count: Int,
    val coverUri: Uri?,
    val isCustom: Boolean,
)

data class SmartCollection(
    val id: String,
    val title: String,
    val count: Int,
    val coverUri: Uri?,
    val queryTag: String,
)
