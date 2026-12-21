package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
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
}

@Database(
    entities = [
        FavouriteMediaEntity::class,
        EditRecipeEntity::class,
        CustomFilterPresetEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class MiraDatabase : RoomDatabase() {
    abstract fun miraDao(): MiraDao

    companion object {
        @Volatile
        private var INSTANCE: MiraDatabase? = null

        fun getInstance(context: Context): MiraDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MiraDatabase::class.java,
                    "mira_camera_local.db",
                ).fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
