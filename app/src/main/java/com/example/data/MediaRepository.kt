package com.example.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val bucketName: String,
    val dateAddedSec: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val isVideo: Boolean,
    val mimeType: String,
    val dateModifiedSec: Long = dateAddedSec,
    val isTrashed: Boolean = false,
    val volumeName: String = "external",
)

data class MediaSyncStamp(
    val version: String,
    val generation: Long,
)

class MediaRepository(private val context: Context) {

    /**
     * Emits whenever MediaStore images or videos change (new capture, edit, rename, trash, external app).
     */
    fun observeMediaChanges(): Flow<Long> = callbackFlow {
        val handler = Handler(Looper.getMainLooper())
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                trySend(System.currentTimeMillis())
            }
        }
        val resolver = context.contentResolver
        runCatching {
            resolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
            resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        }
        awaitClose {
            runCatching { resolver.unregisterContentObserver(observer) }
        }
    }

    /**
     * Reads the current MediaStore version & generation for incremental sync detection (API 30+).
     */
    fun readSyncStamp(volumeName: String = primaryVolumeName()): MediaSyncStamp {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val ver = runCatching { MediaStore.getVersion(context, volumeName) }.getOrDefault("unknown")
            val gen = runCatching { MediaStore.getGeneration(context, volumeName) }.getOrDefault(0L)
            MediaSyncStamp(version = ver, generation = gen)
        } else {
            val ver = runCatching { MediaStore.getVersion(context) }.getOrDefault("legacy")
            MediaSyncStamp(version = ver, generation = 0L)
        }
    }

    /**
     * Loads a bounded page of media across available external volumes, sorted newest first.
     * Avoids holding unnecessarily massive lists on initial open.
     */
    suspend fun loadMediaPage(
        limit: Int = 240,
        offset: Int = 0,
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val fetchCount = (limit + offset).coerceAtLeast(limit)
        val items = mutableListOf<MediaItem>()
        for (volume in externalVolumes()) {
            val imageUri = imageCollectionUri(volume)
            val videoUri = videoCollectionUri(volume)
            items.addAll(queryImages(imageUri, volume, limit = fetchCount, offset = 0, trashedOnly = false))
            items.addAll(queryVideos(videoUri, volume, limit = fetchCount, offset = 0, trashedOnly = false))
        }
        items.sortByDescending { it.dateAddedSec }
        if (offset >= items.size) emptyList()
        else items.subList(offset, (offset + limit).coerceAtMost(items.size))
    }

    /**
     * Loads all valid (non-zero-byte) media items across external volumes.
     * Retained for callers expecting the full list while applying zero-byte filtering and multi-volume support.
     */
    suspend fun loadAllMedia(): List<MediaItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<MediaItem>()
        for (volume in externalVolumes()) {
            items.addAll(queryImages(imageCollectionUri(volume), volume, limit = Int.MAX_VALUE, offset = 0, trashedOnly = false))
            items.addAll(queryVideos(videoCollectionUri(volume), volume, limit = Int.MAX_VALUE, offset = 0, trashedOnly = false))
        }
        items.sortByDescending { it.dateAddedSec }
        items
    }

    /**
     * Loads only media items modified after [sinceGeneration] on API 30+ (incremental delta sync).
     */
    suspend fun loadModifiedSinceGeneration(sinceGeneration: Long): List<MediaItem> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || sinceGeneration <= 0L) {
            return@withContext loadAllMedia()
        }
        val items = mutableListOf<MediaItem>()
        for (volume in externalVolumes()) {
            items.addAll(
                queryImages(
                    collectionUri = imageCollectionUri(volume),
                    volume = volume,
                    limit = Int.MAX_VALUE,
                    offset = 0,
                    trashedOnly = false,
                    minGeneration = sinceGeneration,
                )
            )
            items.addAll(
                queryVideos(
                    collectionUri = videoCollectionUri(volume),
                    volume = volume,
                    limit = Int.MAX_VALUE,
                    offset = 0,
                    trashedOnly = false,
                    minGeneration = sinceGeneration,
                )
            )
        }
        items
    }

    /**
     * Loads items currently in the Android system Trash (API 30+ only).
     */
    suspend fun loadTrashedMedia(): List<MediaItem> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext emptyList()
        val items = mutableListOf<MediaItem>()
        for (volume in externalVolumes()) {
            items.addAll(queryImages(imageCollectionUri(volume), volume, limit = 500, offset = 0, trashedOnly = true))
            items.addAll(queryVideos(videoCollectionUri(volume), volume, limit = 500, offset = 0, trashedOnly = true))
        }
        items.sortByDescending { it.dateModifiedSec }
        items
    }

    suspend fun loadLatestMedia(): MediaItem? = withContext(Dispatchers.IO) {
        loadMediaPage(limit = 10, offset = 0).firstOrNull()
    }

    /**
     * Checks whether a MediaStore/SAF URI is still readable without throwing.
     */
    suspend fun isUriAccessible(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                pfd.statSize != 0L
            } ?: false
        }.getOrDefault(false)
    }

    /**
     * Builds a system confirmation IntentSender to move items to or restore items from Trash (API 30+).
     */
    fun createTrashIntentSender(uris: List<Uri>, moveToTrash: Boolean): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || uris.isEmpty()) return null
        val contentUris = uris.filter { it.scheme == ContentResolver.SCHEME_CONTENT }
        if (contentUris.isEmpty()) return null
        return runCatching {
            MediaStore.createTrashRequest(context.contentResolver, contentUris, moveToTrash).intentSender
        }.getOrNull()
    }

    /**
     * Builds a system confirmation IntentSender for permanent deletion (API 30+).
     */
    fun createDeleteIntentSender(uris: List<Uri>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || uris.isEmpty()) return null
        val contentUris = uris.filter { it.scheme == ContentResolver.SCHEME_CONTENT }
        if (contentUris.isEmpty()) return null
        return runCatching {
            MediaStore.createDeleteRequest(context.contentResolver, contentUris).intentSender
        }.getOrNull()
    }

    suspend fun deleteMedia(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.delete(uri, null, null) > 0
        }.getOrDefault(false)
    }

    /**
     * Queries MediaStore file size safely for a single saved URI (returns 0 if unavailable).
     */
    suspend fun querySizeBytes(uri: Uri): Long = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else 0L
            } ?: 0L
        }.getOrDefault(0L)
    }

    private fun primaryVolumeName(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.VOLUME_EXTERNAL_PRIMARY
        else "external"

    private fun externalVolumes(): List<String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val vols = runCatching { MediaStore.getExternalVolumeNames(context).toList() }.getOrNull()
            if (!vols.isNullOrEmpty()) return vols
        }
        return listOf("external")
    }

    private fun imageCollectionUri(volume: String): Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(volume)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

    private fun videoCollectionUri(volume: String): Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(volume)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

    private fun buildSelection(
        trashedOnly: Boolean,
        minGeneration: Long?,
        isVideo: Boolean,
    ): Pair<String?, Array<String>?> {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pendingCol = if (isVideo) MediaStore.Video.Media.IS_PENDING else MediaStore.Images.Media.IS_PENDING
            clauses += "$pendingCol = 0"
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (trashedOnly) {
                clauses += "${MediaStore.MediaColumns.IS_TRASHED} = 1"
            } else {
                clauses += "${MediaStore.MediaColumns.IS_TRASHED} = 0"
            }
            if (minGeneration != null && minGeneration > 0L) {
                clauses += "${MediaStore.MediaColumns.GENERATION_MODIFIED} > ?"
                args += minGeneration.toString()
            }
        } else if (trashedOnly) {
            return "1 = 0" to null
        }

        return if (clauses.isEmpty()) null to null
        else clauses.joinToString(" AND ") to if (args.isEmpty()) null else args.toTypedArray()
    }

    private fun queryImages(
        collectionUri: Uri,
        volume: String,
        limit: Int,
        offset: Int,
        trashedOnly: Boolean,
        minGeneration: Long? = null,
    ): List<MediaItem> {
        val list = mutableListOf<MediaItem>()
        val projection = buildList {
            add(MediaStore.Images.Media._ID)
            add(MediaStore.Images.Media.DISPLAY_NAME)
            add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Images.Media.DATE_ADDED)
            add(MediaStore.Images.Media.DATE_MODIFIED)
            add(MediaStore.Images.Media.SIZE)
            add(MediaStore.Images.Media.WIDTH)
            add(MediaStore.Images.Media.HEIGHT)
            add(MediaStore.Images.Media.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.MediaColumns.IS_TRASHED)
            }
        }.toTypedArray()

        val (selection, selectionArgs) = buildSelection(trashedOnly, minGeneration, isVideo = false)

        runCatching {
            val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val queryArgs = Bundle().apply {
                    if (selection != null) putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                    if (selectionArgs != null) putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
                    putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.Images.Media.DATE_ADDED))
                    putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
                    if (limit != Int.MAX_VALUE) {
                        putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
                        putInt(ContentResolver.QUERY_ARG_OFFSET, offset)
                    }
                    if (trashedOnly) {
                        putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
                    }
                }
                context.contentResolver.query(collectionUri, projection, queryArgs, null)
            } else {
                context.contentResolver.query(
                    collectionUri,
                    projection,
                    selection,
                    selectionArgs,
                    "${MediaStore.Images.Media.DATE_ADDED} DESC",
                )
            }

            cursor?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val bucketCol = c.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val modCol = c.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
                val sizeCol = c.getColumnIndex(MediaStore.Images.Media.SIZE)
                val wCol = c.getColumnIndex(MediaStore.Images.Media.WIDTH)
                val hCol = c.getColumnIndex(MediaStore.Images.Media.HEIGHT)
                val mimeCol = c.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
                val trashCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) c.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED) else -1

                while (c.moveToNext()) {
                    val size = if (sizeCol >= 0) c.getLong(sizeCol) else 0L
                    if (size <= 0L && !trashedOnly) continue
                    val id = c.getLong(idCol)
                    val dateAdded = c.getLong(dateCol)
                    val uri = ContentUris.withAppendedId(collectionUri, id)
                    list.add(
                        MediaItem(
                            id = id,
                            uri = uri,
                            displayName = c.getString(nameCol) ?: "IMG_$id.jpg",
                            bucketName = if (bucketCol >= 0) c.getString(bucketCol) ?: "Gallery" else "Gallery",
                            dateAddedSec = dateAdded,
                            dateModifiedSec = if (modCol >= 0) c.getLong(modCol) else dateAdded,
                            sizeBytes = size,
                            width = if (wCol >= 0) c.getInt(wCol) else 0,
                            height = if (hCol >= 0) c.getInt(hCol) else 0,
                            durationMs = 0L,
                            isVideo = false,
                            mimeType = if (mimeCol >= 0) c.getString(mimeCol) ?: "image/jpeg" else "image/jpeg",
                            isTrashed = trashCol >= 0 && c.getInt(trashCol) == 1,
                            volumeName = volume,
                        )
                    )
                }
            }
        }
        return if (limit != Int.MAX_VALUE && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            val start = offset.coerceIn(0, list.size)
            val end = (offset.toLong() + limit.toLong()).coerceAtMost(list.size.toLong()).toInt()
            if (start >= end) emptyList() else list.subList(start, end)
        } else {
            list
        }
    }

    private fun queryVideos(
        collectionUri: Uri,
        volume: String,
        limit: Int,
        offset: Int,
        trashedOnly: Boolean,
        minGeneration: Long? = null,
    ): List<MediaItem> {
        val list = mutableListOf<MediaItem>()
        val projection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Video.Media.DATE_ADDED)
            add(MediaStore.Video.Media.DATE_MODIFIED)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            add(MediaStore.Video.Media.DURATION)
            add(MediaStore.Video.Media.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.MediaColumns.IS_TRASHED)
            }
        }.toTypedArray()

        val (selection, selectionArgs) = buildSelection(trashedOnly, minGeneration, isVideo = true)

        runCatching {
            val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val queryArgs = Bundle().apply {
                    if (selection != null) putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                    if (selectionArgs != null) putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
                    putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.Video.Media.DATE_ADDED))
                    putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
                    if (limit != Int.MAX_VALUE) {
                        putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
                        putInt(ContentResolver.QUERY_ARG_OFFSET, offset)
                    }
                    if (trashedOnly) {
                        putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
                    }
                }
                context.contentResolver.query(collectionUri, projection, queryArgs, null)
            } else {
                context.contentResolver.query(
                    collectionUri,
                    projection,
                    selection,
                    selectionArgs,
                    "${MediaStore.Video.Media.DATE_ADDED} DESC",
                )
            }

            cursor?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val bucketCol = c.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val modCol = c.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
                val sizeCol = c.getColumnIndex(MediaStore.Video.Media.SIZE)
                val wCol = c.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val hCol = c.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val durCol = c.getColumnIndex(MediaStore.Video.Media.DURATION)
                val mimeCol = c.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                val trashCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) c.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED) else -1

                while (c.moveToNext()) {
                    val size = if (sizeCol >= 0) c.getLong(sizeCol) else 0L
                    if (size <= 0L && !trashedOnly) continue
                    val id = c.getLong(idCol)
                    val dateAdded = c.getLong(dateCol)
                    val uri = ContentUris.withAppendedId(collectionUri, id)
                    list.add(
                        MediaItem(
                            id = id,
                            uri = uri,
                            displayName = c.getString(nameCol) ?: "VID_$id.mp4",
                            bucketName = if (bucketCol >= 0) c.getString(bucketCol) ?: "Videos" else "Videos",
                            dateAddedSec = dateAdded,
                            dateModifiedSec = if (modCol >= 0) c.getLong(modCol) else dateAdded,
                            sizeBytes = size,
                            width = if (wCol >= 0) c.getInt(wCol) else 0,
                            height = if (hCol >= 0) c.getInt(hCol) else 0,
                            durationMs = if (durCol >= 0) c.getLong(durCol) else 0L,
                            isVideo = true,
                            mimeType = if (mimeCol >= 0) c.getString(mimeCol) ?: "video/mp4" else "video/mp4",
                            isTrashed = trashCol >= 0 && c.getInt(trashCol) == 1,
                            volumeName = volume,
                        )
                    )
                }
            }
        }
        return if (limit != Int.MAX_VALUE && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            val start = offset.coerceIn(0, list.size)
            val end = (offset.toLong() + limit.toLong()).coerceAtMost(list.size.toLong()).toInt()
            if (start >= end) emptyList() else list.subList(start, end)
        } else {
            list
        }
    }
}
