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

@Dao
interface MiraDao {
    @Query("SELECT mediaUri FROM favourite_media ORDER BY addedAt DESC")
    fun observeFavouriteUris(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavourite(entity: FavouriteMediaEntity)

    @Query("DELETE FROM favourite_media WHERE mediaUri = :uri")
    suspend fun removeFavourite(uri: String)

    @Query("SELECT * FROM edit_recipes WHERE mediaUri = :uri LIMIT 1")
    suspend fun getEditRecipe(uri: String): EditRecipeEntity?

    @Query("SELECT mediaUri FROM edit_recipes ORDER BY updatedAt DESC")
    fun observeRecentlyEditedUris(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveEditRecipe(entity: EditRecipeEntity)

    @Query("DELETE FROM edit_recipes WHERE mediaUri = :uri")
    suspend fun deleteEditRecipe(uri: String)

    @Query("SELECT * FROM custom_filter_presets ORDER BY createdAt DESC")
    fun observeCustomPresets(): Flow<List<CustomFilterPresetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveCustomPreset(preset: CustomFilterPresetEntity)

    @Query("DELETE FROM custom_filter_presets WHERE id = :id")
    suspend fun deleteCustomPreset(id: String)

    // Documents (Room v2)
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
}

@Database(
    entities = [
        FavouriteMediaEntity::class,
        EditRecipeEntity::class,
        CustomFilterPresetEntity::class,
        DocumentEntity::class,
        DocumentPageEntity::class,
    ],
    version = 2,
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

        fun getInstance(context: Context): MiraDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MiraDatabase::class.java,
                    "mira_camera_local.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
