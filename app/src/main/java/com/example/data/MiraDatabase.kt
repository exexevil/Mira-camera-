package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

// ─── Existing Room v1 & v2 entities (preserved identically) ───────────────────

@Entity(tableName = "favourite_media")
data class FavouriteMediaEntity(
    @PrimaryKey val mediaUri: String,
    val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "edit_recipes")
data class EditRecipeEntity(
    @PrimaryKey val mediaUri: String,
    val recipeJson: String,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "custom_filter_presets")
data class CustomFilterPresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val baseFilterId: String,
    val intensity: Float,
    val exposure: Float,
    val contrast: Float,
    val saturation: Float,
    val temperature: Float,
    val tint: Float,
    val fade: Float,
    val vignette: Float,
    val grain: Float,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val fileUri: String,
    val pageCount: Int,
    val sizeBytes: Long = 0L,
    val ocrText: String = "",
    val isFavourite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "document_pages",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index(value = ["documentId"])],
)
data class DocumentPageEntity(
    @PrimaryKey val id: String,
    val documentId: String,
    val pageIndex: Int,
    val imagePath: String,
    val filterId: String = "MAGIC_COLOR",
    val rotationDeg: Int = 0,
)

// ─── Room v3 entities: Version Pairs, Custom Albums, Sync Meta, Intelligence ──

enum class PhotoVersionType {
    ORIGINAL,
    AI_EDITED,
    EDITED,
}

enum class AiProcessingStatus {
    PENDING,
    RUNNING,
    SUCCEEDED,
    FAILED,
    CANCELLED,
    SKIPPED,
}

@Entity(
    tableName = "photo_versions",
    indices = [
        Index(value = ["originalUri"], unique = true),
        Index(value = ["aiEditedUri"]),
        Index(value = ["latestEditedUri"]),
        Index(value = ["captureTimeMs"]),
        Index(value = ["aiStatus"]),
    ],
)
data class PhotoVersionEntity(
    @PrimaryKey val captureId: String,
    val originalUri: String,
    val aiEditedUri: String? = null,
    val latestEditedUri: String? = null,
    val finalVersion: String = PhotoVersionType.ORIGINAL.name,
    val aiStatus: String = AiProcessingStatus.PENDING.name,
    val aiSummary: String = "",
    val aiError: String = "",
    val sceneLabel: String = "",
    val tags: String = "",
    val qualityFlags: String = "",
    val captureTimeMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val originalSizeBytes: Long = 0L,
    val aiSizeBytes: Long = 0L,
    val mimeType: String = "image/jpeg",
    val width: Int = 0,
    val height: Int = 0,
    val exifPreserved: Boolean = true,
) {
    val finalType: PhotoVersionType
        get() = runCatching { PhotoVersionType.valueOf(finalVersion) }.getOrDefault(PhotoVersionType.ORIGINAL)

    val statusEnum: AiProcessingStatus
        get() = runCatching { AiProcessingStatus.valueOf(aiStatus) }.getOrDefault(AiProcessingStatus.PENDING)

    /** Resolves the canonical URI to display/share/edit, degrading safely to originalUri. */
    fun resolvedFinalUri(): String = when (finalType) {
        PhotoVersionType.EDITED -> latestEditedUri ?: aiEditedUri ?: originalUri
        PhotoVersionType.AI_EDITED -> aiEditedUri ?: originalUri
        PhotoVersionType.ORIGINAL -> originalUri
    }

    /** True if this logical capture has at least one managed derivative file. */
    val hasDerivative: Boolean
        get() = !aiEditedUri.isNullOrBlank() || !latestEditedUri.isNullOrBlank()
}

@Entity(tableName = "custom_albums")
data class CustomAlbumEntity(
    @PrimaryKey val id: String,
    val name: String,
    val coverUri: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "album_media",
    primaryKeys = ["albumId", "mediaUri"],
    foreignKeys = [
        ForeignKey(
            entity = CustomAlbumEntity::class,
            parentColumns = ["id"],
            childColumns = ["albumId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [
        Index(value = ["albumId"]),
        Index(value = ["mediaUri"]),
    ],
)
data class AlbumMediaEntity(
    val albumId: String,
    val mediaUri: String,
    val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "media_index_meta")
data class MediaIndexMetaEntity(
    @PrimaryKey val metaKey: String,
    val value: String,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "media_intelligence",
    indices = [
        Index(value = ["exactHash"]),
        Index(value = ["dHash"]),
        Index(value = ["indexedAt"]),
    ],
)
data class MediaIntelligenceEntity(
    @PrimaryKey val mediaUri: String,
    val sizeBytes: Long = 0L,
    val exactHash: String = "",
    val dHash: Long? = null,
    val sharpnessScore: Float = 0f,
    val qualityFlags: String = "",
    val tags: String = "",
    val ocrSnippet: String = "",
    val indexedAt: Long = System.currentTimeMillis(),
)

// ─── Room v4 entity: Persistent Google Photos Direct Upload Queue ─────────────
// NOTE: OAuth access tokens are NEVER stored here or in DataStore.

enum class GooglePhotosUploadState {
    WAITING,
    UPLOADING,
    UPLOADED,
    FAILED,
    PAUSED,
    NEEDS_AUTH,
}

@Entity(
    tableName = "google_photos_uploads",
    indices = [
        Index(value = ["state"]),
        Index(value = ["captureId"]),
        Index(value = ["updatedAtMs"]),
    ],
)
data class GooglePhotosUploadEntity(
    @PrimaryKey val localUri: String,
    val mimeType: String,
    val displayName: String,
    val sizeBytes: Long = 0L,
    val captureId: String? = null,
    val versionType: String = PhotoVersionType.ORIGINAL.name,
    val state: String = GooglePhotosUploadState.WAITING.name,
    val retryCount: Int = 0,
    val nextRetryAtMs: Long = 0L,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val remoteMediaItemId: String? = null,
    val errorMessage: String = "",
    val userInitiated: Boolean = true,
) {
    val stateEnum: GooglePhotosUploadState
        get() = runCatching { GooglePhotosUploadState.valueOf(state) }
            .getOrDefault(GooglePhotosUploadState.WAITING)
}

@Dao
interface MiraDao {
    // ─── Favourites ───
    @Query("SELECT mediaUri FROM favourite_media ORDER BY addedAt DESC")
    fun observeFavouriteUris(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavourite(entity: FavouriteMediaEntity)

    @Query("DELETE FROM favourite_media WHERE mediaUri = :uri")
    suspend fun removeFavourite(uri: String)

    // ─── Edit recipes ───
    @Query("SELECT * FROM edit_recipes WHERE mediaUri = :uri LIMIT 1")
    suspend fun getEditRecipe(uri: String): EditRecipeEntity?

    @Query("SELECT mediaUri FROM edit_recipes ORDER BY updatedAt DESC")
    fun observeRecentlyEditedUris(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveEditRecipe(entity: EditRecipeEntity)

    @Query("DELETE FROM edit_recipes WHERE mediaUri = :uri")
    suspend fun deleteEditRecipe(uri: String)

    // ─── Custom Filter Presets ───
    @Query("SELECT * FROM custom_filter_presets ORDER BY createdAt DESC")
    fun observeCustomPresets(): Flow<List<CustomFilterPresetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveCustomPreset(preset: CustomFilterPresetEntity)

    @Query("DELETE FROM custom_filter_presets WHERE id = :id")
    suspend fun deleteCustomPreset(id: String)

    // ─── Documents (Room v2) ───
    @Query("SELECT * FROM documents ORDER BY updatedAt DESC")
    fun observeDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    suspend fun getDocumentById(id: String): DocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(document: DocumentEntity)

    @Query("UPDATE documents SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameDocument(id: String, title: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET isFavourite = :favourite, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setDocumentFavourite(id: String, favourite: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteDocument(id: String)

    @Query("SELECT * FROM document_pages WHERE documentId = :documentId ORDER BY pageIndex ASC")
    suspend fun getDocumentPages(documentId: String): List<DocumentPageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocumentPages(pages: List<DocumentPageEntity>)

    // ─── Photo Versions (Room v3) ───
    @Query("SELECT * FROM photo_versions ORDER BY captureTimeMs DESC")
    fun observePhotoVersions(): Flow<List<PhotoVersionEntity>>

    @Query("SELECT * FROM photo_versions WHERE captureId = :captureId LIMIT 1")
    suspend fun getPhotoVersionById(captureId: String): PhotoVersionEntity?

    @Query(
        "SELECT * FROM photo_versions WHERE originalUri = :uri OR aiEditedUri = :uri OR latestEditedUri = :uri LIMIT 1"
    )
    suspend fun findPhotoVersionByAnyUri(uri: String): PhotoVersionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPhotoVersion(entity: PhotoVersionEntity)

    @Query(
        """
        UPDATE photo_versions
        SET aiStatus = :status, aiError = :error, updatedAtMs = :updatedAtMs
        WHERE captureId = :captureId
        """
    )
    suspend fun updateAiStatus(
        captureId: String,
        status: String,
        error: String = "",
        updatedAtMs: Long = System.currentTimeMillis(),
    )

    @Query(
        """
        UPDATE photo_versions
        SET aiEditedUri = :aiUri,
            aiStatus = :status,
            aiSummary = :summary,
            aiError = '',
            sceneLabel = :sceneLabel,
            tags = :tags,
            aiSizeBytes = :aiSizeBytes,
            finalVersion = CASE WHEN :selectAsFinal THEN 'AI_EDITED' ELSE finalVersion END,
            updatedAtMs = :updatedAtMs
        WHERE captureId = :captureId
        """
    )
    suspend fun completeAiVersion(
        captureId: String,
        aiUri: String,
        status: String,
        summary: String,
        sceneLabel: String,
        tags: String,
        aiSizeBytes: Long,
        selectAsFinal: Boolean,
        updatedAtMs: Long = System.currentTimeMillis(),
    )

    @Query(
        """
        UPDATE photo_versions
        SET latestEditedUri = :editedUri,
            finalVersion = CASE WHEN :selectAsFinal THEN 'EDITED' ELSE finalVersion END,
            updatedAtMs = :updatedAtMs
        WHERE captureId = :captureId
        """
    )
    suspend fun attachEditedVersion(
        captureId: String,
        editedUri: String,
        selectAsFinal: Boolean,
        updatedAtMs: Long = System.currentTimeMillis(),
    )

    @Query("UPDATE photo_versions SET finalVersion = :finalVersion, updatedAtMs = :updatedAtMs WHERE captureId = :captureId")
    suspend fun setFinalVersion(
        captureId: String,
        finalVersion: String,
        updatedAtMs: Long = System.currentTimeMillis(),
    )

    @Query(
        """
        UPDATE photo_versions
        SET aiEditedUri = NULL,
            aiStatus = 'SKIPPED',
            finalVersion = CASE WHEN finalVersion = 'AI_EDITED' THEN 'ORIGINAL' ELSE finalVersion END,
            updatedAtMs = :updatedAtMs
        WHERE captureId = :captureId
        """
    )
    suspend fun clearAiDerivative(captureId: String, updatedAtMs: Long = System.currentTimeMillis())

    @Query("DELETE FROM photo_versions WHERE captureId = :captureId")
    suspend fun deletePhotoVersion(captureId: String)

    // ─── Custom Albums (Room v3) ───
    @Query("SELECT * FROM custom_albums ORDER BY updatedAt DESC")
    fun observeCustomAlbums(): Flow<List<CustomAlbumEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomAlbum(album: CustomAlbumEntity)

    @Query("UPDATE custom_albums SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameCustomAlbum(id: String, name: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM custom_albums WHERE id = :id")
    suspend fun deleteCustomAlbum(id: String)

    @Query("SELECT * FROM album_media")
    fun observeAllAlbumMedia(): Flow<List<AlbumMediaEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMediaToAlbum(entries: List<AlbumMediaEntity>)

    @Query("DELETE FROM album_media WHERE albumId = :albumId AND mediaUri = :mediaUri")
    suspend fun removeMediaFromAlbum(albumId: String, mediaUri: String)

    @Query("DELETE FROM album_media WHERE mediaUri = :mediaUri")
    suspend fun removeMediaFromAllAlbums(mediaUri: String)

    // ─── Sync Metadata (Room v3) ───
    @Query("SELECT value FROM media_index_meta WHERE metaKey = :key LIMIT 1")
    suspend fun getMetaValue(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMetaValue(entity: MediaIndexMetaEntity)

    // ─── Media Intelligence Cache (Room v3) ───
    @Query("SELECT * FROM media_intelligence")
    fun observeAllIntelligence(): Flow<List<MediaIntelligenceEntity>>

    @Query("SELECT * FROM media_intelligence WHERE mediaUri = :uri LIMIT 1")
    suspend fun getIntelligence(uri: String): MediaIntelligenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIntelligence(entity: MediaIntelligenceEntity)

    @Query("DELETE FROM media_intelligence WHERE mediaUri = :uri")
    suspend fun deleteIntelligence(uri: String)

    // ─── Google Photos Upload Queue (Room v4) ───
    @Query("SELECT * FROM google_photos_uploads ORDER BY updatedAtMs DESC")
    fun observeAllUploads(): Flow<List<GooglePhotosUploadEntity>>

    @Query("SELECT * FROM google_photos_uploads WHERE localUri = :uri LIMIT 1")
    fun observeUploadByUri(uri: String): Flow<GooglePhotosUploadEntity?>

    @Query("SELECT * FROM google_photos_uploads WHERE localUri = :uri LIMIT 1")
    suspend fun getUploadByUri(uri: String): GooglePhotosUploadEntity?

    @Query(
        """
        SELECT * FROM google_photos_uploads
        WHERE state IN ('WAITING', 'FAILED') AND nextRetryAtMs <= :nowMs
        ORDER BY userInitiated DESC, createdAtMs ASC
        LIMIT :limit
        """
    )
    suspend fun getPendingUploads(nowMs: Long = System.currentTimeMillis(), limit: Int = 50): List<GooglePhotosUploadEntity>

    /**
     * Earliest scheduled retry for upload rows that can be retried automatically.
     * Sentinel timestamps (Long.MAX_VALUE / 2) mark permanent/unsupported failures
     * and are deliberately excluded from WorkManager scheduling.
     */
    @Query(
        """
        SELECT MIN(nextRetryAtMs) FROM google_photos_uploads
        WHERE state IN ('WAITING', 'FAILED')
          AND nextRetryAtMs > :nowMs
          AND nextRetryAtMs < :neverRetryAtMs
        """
    )
    suspend fun getNextRetryAtMs(nowMs: Long, neverRetryAtMs: Long): Long?

    /**
     * A new unique upload worker can only start after the previous unique run has stopped.
     * Any row still marked UPLOADING is therefore an interrupted attempt and can be retried.
     * PAUSED rows are deliberately left untouched.
     */
    @Query(
        """
        UPDATE google_photos_uploads
        SET state = 'FAILED',
            errorMessage = 'Previous upload attempt was interrupted; retrying.',
            retryCount = retryCount + 1,
            nextRetryAtMs = :nowMs,
            updatedAtMs = :nowMs
        WHERE state = 'UPLOADING'
        """
    )
    suspend fun recoverInterruptedUploads(nowMs: Long = System.currentTimeMillis())

    @Query("SELECT * FROM google_photos_uploads WHERE state = 'UPLOADED' AND localUri = :uri LIMIT 1")
    suspend fun getUploadedRecord(uri: String): GooglePhotosUploadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUpload(entity: GooglePhotosUploadEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertUploadIfAbsent(entity: GooglePhotosUploadEntity): Long

    @Query(
        """
        UPDATE google_photos_uploads
        SET state = :state,
            errorMessage = :errorMessage,
            retryCount = :retryCount,
            nextRetryAtMs = :nextRetryAtMs,
            updatedAtMs = :updatedAtMs
        WHERE localUri = :uri
        """
    )
    suspend fun updateUploadState(
        uri: String,
        state: String,
        errorMessage: String = "",
        retryCount: Int = 0,
        nextRetryAtMs: Long = 0L,
        updatedAtMs: Long = System.currentTimeMillis(),
    )

    @Query(
        """
        UPDATE google_photos_uploads
        SET state = 'UPLOADED',
            remoteMediaItemId = :remoteMediaItemId,
            errorMessage = '',
            nextRetryAtMs = 0,
            updatedAtMs = :updatedAtMs
        WHERE localUri = :uri
        """
    )
    suspend fun markUploaded(
        uri: String,
        remoteMediaItemId: String?,
        updatedAtMs: Long = System.currentTimeMillis(),
    )

    @Query("UPDATE google_photos_uploads SET state = 'WAITING', errorMessage = '', nextRetryAtMs = 0, updatedAtMs = :updatedAtMs WHERE state IN ('FAILED', 'PAUSED', 'NEEDS_AUTH')")
    suspend fun requeueRetryableUploads(updatedAtMs: Long = System.currentTimeMillis())

    @Query("UPDATE google_photos_uploads SET state = 'PAUSED', updatedAtMs = :updatedAtMs WHERE state IN ('WAITING', 'UPLOADING')")
    suspend fun pauseActiveUploads(updatedAtMs: Long = System.currentTimeMillis())

    @Query("DELETE FROM google_photos_uploads WHERE localUri = :uri")
    suspend fun deleteUploadRecord(uri: String)

    @Query("DELETE FROM google_photos_uploads WHERE state = 'UPLOADED'")
    suspend fun clearUploadedHistory()

    @Query("DELETE FROM google_photos_uploads WHERE state IN ('WAITING', 'FAILED', 'PAUSED', 'NEEDS_AUTH')")
    suspend fun clearNonUploadedQueue()
}

@Database(
    entities = [
        FavouriteMediaEntity::class,
        EditRecipeEntity::class,
        CustomFilterPresetEntity::class,
        DocumentEntity::class,
        DocumentPageEntity::class,
        PhotoVersionEntity::class,
        CustomAlbumEntity::class,
        AlbumMediaEntity::class,
        MediaIndexMetaEntity::class,
        MediaIntelligenceEntity::class,
        GooglePhotosUploadEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class MiraDatabase : RoomDatabase() {
    abstract fun miraDao(): MiraDao

    companion object {
        @Volatile
        private var INSTANCE: MiraDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `documents` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `fileUri` TEXT NOT NULL,
                        `pageCount` INTEGER NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `ocrText` TEXT NOT NULL,
                        `isFavourite` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `document_pages` (
                        `id` TEXT NOT NULL,
                        `documentId` TEXT NOT NULL,
                        `pageIndex` INTEGER NOT NULL,
                        `imagePath` TEXT NOT NULL,
                        `filterId` TEXT NOT NULL,
                        `rotationDeg` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_document_pages_documentId` ON `document_pages` (`documentId`)"
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `photo_versions` (
                        `captureId` TEXT NOT NULL,
                        `originalUri` TEXT NOT NULL,
                        `aiEditedUri` TEXT,
                        `latestEditedUri` TEXT,
                        `finalVersion` TEXT NOT NULL,
                        `aiStatus` TEXT NOT NULL,
                        `aiSummary` TEXT NOT NULL,
                        `aiError` TEXT NOT NULL,
                        `sceneLabel` TEXT NOT NULL,
                        `tags` TEXT NOT NULL,
                        `qualityFlags` TEXT NOT NULL,
                        `captureTimeMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        `originalSizeBytes` INTEGER NOT NULL,
                        `aiSizeBytes` INTEGER NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `width` INTEGER NOT NULL,
                        `height` INTEGER NOT NULL,
                        `exifPreserved` INTEGER NOT NULL,
                        PRIMARY KEY(`captureId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_photo_versions_originalUri` ON `photo_versions` (`originalUri`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_photo_versions_aiEditedUri` ON `photo_versions` (`aiEditedUri`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_photo_versions_latestEditedUri` ON `photo_versions` (`latestEditedUri`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_photo_versions_captureTimeMs` ON `photo_versions` (`captureTimeMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_photo_versions_aiStatus` ON `photo_versions` (`aiStatus`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `custom_albums` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `coverUri` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `album_media` (
                        `albumId` TEXT NOT NULL,
                        `mediaUri` TEXT NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`albumId`, `mediaUri`),
                        FOREIGN KEY(`albumId`) REFERENCES `custom_albums`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_album_media_albumId` ON `album_media` (`albumId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_album_media_mediaUri` ON `album_media` (`mediaUri`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `media_index_meta` (
                        `metaKey` TEXT NOT NULL,
                        `value` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`metaKey`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `media_intelligence` (
                        `mediaUri` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `exactHash` TEXT NOT NULL,
                        `dHash` INTEGER,
                        `sharpnessScore` REAL NOT NULL,
                        `qualityFlags` TEXT NOT NULL,
                        `tags` TEXT NOT NULL,
                        `ocrSnippet` TEXT NOT NULL,
                        `indexedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`mediaUri`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_intelligence_exactHash` ON `media_intelligence` (`exactHash`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_intelligence_dHash` ON `media_intelligence` (`dHash`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_intelligence_indexedAt` ON `media_intelligence` (`indexedAt`)")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `google_photos_uploads` (
                        `localUri` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `captureId` TEXT,
                        `versionType` TEXT NOT NULL,
                        `state` TEXT NOT NULL,
                        `retryCount` INTEGER NOT NULL,
                        `nextRetryAtMs` INTEGER NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        `remoteMediaItemId` TEXT,
                        `errorMessage` TEXT NOT NULL,
                        `userInitiated` INTEGER NOT NULL,
                        PRIMARY KEY(`localUri`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_google_photos_uploads_state` ON `google_photos_uploads` (`state`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_google_photos_uploads_captureId` ON `google_photos_uploads` (`captureId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_google_photos_uploads_updatedAtMs` ON `google_photos_uploads` (`updatedAtMs`)")
            }
        }

        fun getInstance(context: Context): MiraDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MiraDatabase::class.java,
                    "mira_camera_local.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
