package com.example

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.ai.MediaIntelligenceEngine
import com.example.core.MiraSettings
import com.example.data.AiProcessingStatus
import com.example.data.AlbumMediaEntity
import com.example.data.CustomAlbumEntity
import com.example.data.FavouriteMediaEntity
import com.example.data.MediaIntelligenceEntity
import com.example.data.MediaItem
import com.example.data.MiraDatabase
import com.example.data.PhotoVersionEntity
import com.example.data.PhotoVersionType
import com.example.gallery.GallerySortOrder
import com.example.gallery.GalleryTab
import com.example.gallery.GalleryUiState
import com.example.settings.SettingsCategory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Keep pinned to 36; Robolectric 4.16.1 does not support API 37
class GalleryAndVersionTests {

    @Test
    fun `new MiraSettings defaults enable autoUseAiAsFinal and viewer comparison`() {
        val defaults = MiraSettings()
        assertTrue(defaults.autoUseAiAsFinal)
        assertTrue(defaults.autoShowComparisonInViewer)
        assertTrue(defaults.galleryEnableBackgroundIndex)
        assertEquals("NEWEST", defaults.galleryDefaultSort)
    }

    @Test
    fun `photo version lifecycle preserves original and switches final safely`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MiraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.miraDao()
            val orig = "content://media/external/images/media/101"
            val ai = "content://media/external/images/media/102"
            val edited = "content://media/external/images/media/103"

            dao.upsertPhotoVersion(
                PhotoVersionEntity(
                    captureId = "cap_1",
                    originalUri = orig,
                    finalVersion = PhotoVersionType.ORIGINAL.name,
                    aiStatus = AiProcessingStatus.PENDING.name,
                    captureTimeMs = 1000L,
                )
            )
            var v = dao.getPhotoVersionById("cap_1")!!
            assertEquals(orig, v.resolvedFinalUri())
            assertFalse(v.hasDerivative)

            // AI completes with autoUseAiAsFinal = true
            dao.completeAiVersion(
                captureId = "cap_1",
                aiUri = ai,
                status = AiProcessingStatus.SUCCEEDED.name,
                summary = "Natural lighting balanced",
                sceneLabel = "Nature",
                tags = "mira,ai,nature",
                aiSizeBytes = 2048L,
                selectAsFinal = true,
            )
            v = dao.getPhotoVersionById("cap_1")!!
            assertEquals(ai, v.resolvedFinalUri())
            assertEquals(PhotoVersionType.AI_EDITED, v.finalType)
            assertTrue(v.hasDerivative)

            // Lookup by derivative URI finds the same capture pair
            assertEquals("cap_1", dao.findPhotoVersionByAnyUri(ai)?.captureId)

            // User explicitly chooses Original as Final
            dao.setFinalVersion("cap_1", PhotoVersionType.ORIGINAL.name)
            v = dao.getPhotoVersionById("cap_1")!!
            assertEquals(orig, v.resolvedFinalUri())
            assertEquals(PhotoVersionType.ORIGINAL, v.finalType)

            // Editor exports a copy and sets as Final
            dao.attachEditedVersion("cap_1", edited, selectAsFinal = true)
            v = dao.getPhotoVersionById("cap_1")!!
            assertEquals(edited, v.resolvedFinalUri())
            assertEquals(PhotoVersionType.EDITED, v.finalType)

            // Removing AI derivative while AI is Final falls back safely to Original
            dao.setFinalVersion("cap_1", PhotoVersionType.AI_EDITED.name)
            dao.clearAiDerivative("cap_1")
            v = dao.getPhotoVersionById("cap_1")!!
            assertNull(v.aiEditedUri)
            assertEquals(PhotoVersionType.ORIGINAL, v.finalType)
            assertEquals(orig, v.resolvedFinalUri())
        } finally {
            db.close()
        }
    }

    @Test
    fun `custom album CRUD cascades links cleanly without deleting favourites`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MiraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.miraDao()
            val mediaUri = "content://media/external/images/media/201"
            dao.addFavourite(FavouriteMediaEntity(mediaUri))
            dao.upsertCustomAlbum(CustomAlbumEntity(id = "alb_1", name = "Trips"))
            dao.addMediaToAlbum(listOf(AlbumMediaEntity("alb_1", mediaUri)))

            assertEquals(1, dao.observeCustomAlbums().first().size)
            assertEquals(1, dao.observeAllAlbumMedia().first().size)

            dao.renameCustomAlbum("alb_1", "Road Trips")
            assertEquals("Road Trips", dao.observeCustomAlbums().first().first().name)

            dao.deleteCustomAlbum("alb_1")
            assertTrue(dao.observeCustomAlbums().first().isEmpty())
            assertTrue(dao.observeAllAlbumMedia().first().isEmpty())
            assertEquals(listOf(mediaUri), dao.observeFavouriteUris().first())
        } finally {
            db.close()
        }
    }

    @Test
    fun `room migration 2 to 3 preserves legacy rows and creates v3 tables`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(context.cacheDir, "mira_migration_test_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val callback = object : SupportSQLiteOpenHelper.Callback(2) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE `favourite_media` (`mediaUri` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`mediaUri`))")
                db.execSQL("CREATE TABLE `edit_recipes` (`mediaUri` TEXT NOT NULL, `recipeJson` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`mediaUri`))")
                db.execSQL("CREATE TABLE `custom_filter_presets` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `category` TEXT NOT NULL, `baseFilterId` TEXT NOT NULL, `intensity` REAL NOT NULL, `exposure` REAL NOT NULL, `contrast` REAL NOT NULL, `saturation` REAL NOT NULL, `temperature` REAL NOT NULL, `tint` REAL NOT NULL, `fade` REAL NOT NULL, `vignette` REAL NOT NULL, `grain` REAL NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE `documents` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `fileUri` TEXT NOT NULL, `pageCount` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `ocrText` TEXT NOT NULL, `isFavourite` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE `document_pages` (`id` TEXT NOT NULL, `documentId` TEXT NOT NULL, `pageIndex` INTEGER NOT NULL, `imagePath` TEXT NOT NULL, `filterId` TEXT NOT NULL, `rotationDeg` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX `index_document_pages_documentId` ON `document_pages` (`documentId`)")
                db.execSQL("INSERT INTO favourite_media (mediaUri, addedAt) VALUES ('content://legacy/1', 12345)")
                db.execSQL("INSERT INTO documents (id, title, fileUri, pageCount, sizeBytes, ocrText, isFavourite, createdAt, updatedAt) VALUES ('doc1', 'Invoice', 'content://pdf/1', 2, 1024, '', 0, 100, 200)")
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.absolutePath)
                .callback(callback)
                .build()
        )
        helper.writableDatabase.close()

        val migrated = Room.databaseBuilder(context, MiraDatabase::class.java, dbFile.absolutePath)
            .addMigrations(MiraDatabase.MIGRATION_1_2, MiraDatabase.MIGRATION_2_3, MiraDatabase.MIGRATION_3_4, MiraDatabase.MIGRATION_4_5)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = migrated.miraDao()
            assertEquals(listOf("content://legacy/1"), dao.observeFavouriteUris().first())
            assertNotNull(dao.getDocumentById("doc1"))

            // Confirm v3 tables exist and accept writes
            dao.upsertPhotoVersion(PhotoVersionEntity(captureId = "migrated_cap", originalUri = "content://legacy/2"))
            assertNotNull(dao.getPhotoVersionById("migrated_cap"))
        } finally {
            migrated.close()
            dbFile.delete()
        }
    }

    @Test
    fun `gallery logicalEntries collapse AI derivative into one entry displaying Final`() {
        val orig = MediaItem(
            id = 1L,
            uri = Uri.parse("content://mira/1"),
            displayName = "MIRA_1.jpg",
            bucketName = "MIRA",
            dateAddedSec = 1000L,
            sizeBytes = 5000L,
            width = 1000,
            height = 1000,
            durationMs = 0L,
            isVideo = false,
            mimeType = "image/jpeg",
        )
        val ai = orig.copy(
            id = 2L,
            uri = Uri.parse("content://mira/2"),
            displayName = "MIRA_AI_1.jpg",
            dateAddedSec = 1010L,
            sizeBytes = 6000L,
        )
        val standalone = orig.copy(
            id = 3L,
            uri = Uri.parse("content://mira/3"),
            displayName = "B_photo.jpg",
            dateAddedSec = 900L,
            sizeBytes = 9000L,
        )
        val version = PhotoVersionEntity(
            captureId = "c1",
            originalUri = orig.uri.toString(),
            aiEditedUri = ai.uri.toString(),
            finalVersion = PhotoVersionType.AI_EDITED.name,
            aiStatus = AiProcessingStatus.SUCCEEDED.name,
        )

        val state = GalleryUiState(
            allItems = listOf(ai, orig, standalone),
            photoVersions = listOf(version),
            activeTab = GalleryTab.ALL,
            sortOrder = GallerySortOrder.NEWEST,
        )

        val entries = state.visibleEntries
        assertEquals("Paired Original+AI must collapse into 1 entry", 2, entries.size)
        assertEquals(ai.uri, entries.first().displayItem.uri)
        assertEquals("Original capture date keeps timeline stable", 1000L, entries.first().displayItem.dateAddedSec)
        assertTrue(entries.first().hasMultipleVersions)

        // Largest sort places standalone (9000) first
        val byLargest = state.copy(sortOrder = GallerySortOrder.LARGEST).visibleEntries
        assertEquals(standalone.uri, byLargest.first().displayItem.uri)
    }

    @Test
    fun `gallery search is metadata-only and ignores AI scene labels and OCR`() {
        val item = MediaItem(
            id = 12L,
            uri = Uri.parse("content://mira/search/12"),
            displayName = "MIRA_12.jpg",
            bucketName = "MIRA",
            dateAddedSec = 1_000L,
            sizeBytes = 4_096L,
            width = 800,
            height = 800,
            durationMs = 0L,
            isVideo = false,
            mimeType = "image/jpeg",
        )
        val intelligence = MediaIntelligenceEntity(
            mediaUri = item.uri.toString(),
            tags = "mountain landscape",
            ocrSnippet = "sample receipt text",
            qualityFlags = "soft_focus",
        )
        val state = GalleryUiState(
            allItems = listOf(item),
            intelligenceMap = mapOf(item.uri.toString() to intelligence),
            searchQuery = "mountain",
        )

        assertTrue("AI-generated scene tags must not be searchable", state.visibleEntries.isEmpty())
        assertTrue("OCR snippets must not be searchable", state.copy(searchQuery = "receipt").visibleEntries.isEmpty())
        assertTrue("Quality classifications must not be searchable", state.copy(searchQuery = "soft_focus").visibleEntries.isEmpty())
        assertTrue("The old AI keyword shortcut must be removed", state.copy(searchQuery = "ai").visibleEntries.isEmpty())
        assertEquals(1, state.copy(searchQuery = "MIRA_12").visibleEntries.size)
        assertEquals(1, state.copy(searchQuery = "image/jpeg").visibleEntries.size)
    }

    @Test
    fun `dHash and duplicate grouping separate exact and approximate matches`() {
        val w = 36
        val h = 32
        val gradLeftToRight = IntArray(w * h) { idx ->
            val x = idx % w
            val lum = ((x * 255) / (w - 1)).coerceIn(0, 255)
            (0xFF shl 24) or (lum shl 16) or (lum shl 8) or lum
        }
        val gradRightToLeft = IntArray(w * h) { idx ->
            val x = idx % w
            val lum = (255 - (x * 255) / (w - 1)).coerceIn(0, 255)
            (0xFF shl 24) or (lum shl 16) or (lum shl 8) or lum
        }

        val h1 = MediaIntelligenceEngine.computeDHash(gradLeftToRight, w, h)
        val h2 = MediaIntelligenceEngine.computeDHash(gradRightToLeft, w, h)
        assertEquals(0, MediaIntelligenceEngine.hammingDistance(h1, h1))
        assertTrue("Opposite gradients must have large Hamming distance", MediaIntelligenceEngine.hammingDistance(h1, h2) > 40)

        val itemA = MediaItem(1, Uri.parse("content://d/1"), "a.jpg", "DCIM", 100, 1234, 100, 100, 0, false, "image/jpeg")
        val itemB = itemA.copy(id = 2, uri = Uri.parse("content://d/2"), displayName = "b.jpg")
        val itemC = itemA.copy(id = 3, uri = Uri.parse("content://d/3"), displayName = "c.jpg", sizeBytes = 1500)
        val itemD = itemA.copy(id = 4, uri = Uri.parse("content://d/4"), displayName = "d.jpg", sizeBytes = 1501)

        val intel = mapOf(
            itemA.uri.toString() to MediaIntelligenceEntity(itemA.uri.toString(), 1234, exactHash = "deadbeef", dHash = h2),
            itemB.uri.toString() to MediaIntelligenceEntity(itemB.uri.toString(), 1234, exactHash = "deadbeef", dHash = h2),
            itemC.uri.toString() to MediaIntelligenceEntity(itemC.uri.toString(), 1500, exactHash = "aaaa", dHash = 0b10101010L),
            itemD.uri.toString() to MediaIntelligenceEntity(itemD.uri.toString(), 1501, exactHash = "bbbb", dHash = 0b10101011L),
        )

        val groups = MediaIntelligenceEngine.findDuplicateGroups(listOf(itemA, itemB, itemC, itemD), intel)
        assertEquals(2, groups.size)
        assertFalse(groups.first { !it.isApproximate }.isApproximate)
        assertTrue(groups.first { it.isApproximate }.isApproximate)
    }

    @Test
    fun `settings categories search keywords cover auto final, sort, and trash`() {
        assertTrue(SettingsCategory.entries.any { it.keywords.contains("auto final") })
        assertTrue(SettingsCategory.entries.any { it.keywords.contains("sort") })
        assertTrue(SettingsCategory.entries.any { it.keywords.contains("trash") })
    }
}
