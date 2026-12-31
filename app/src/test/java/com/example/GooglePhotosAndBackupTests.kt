package com.example

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.ImageExportHelper
import com.example.core.MiraSettings
import com.example.data.GooglePhotosUploadEntity
import com.example.data.GooglePhotosUploadState
import com.example.data.MiraDatabase
import com.example.data.PhotoVersionEntity
import com.example.data.PhotoVersionType
import com.example.photos.GooglePhotosApiClient
import com.example.photos.GooglePhotosApiError
import com.example.photos.GooglePhotosConstants
import com.example.photos.GooglePhotosHelper
import com.example.photos.GooglePhotosQueueSummary
import com.example.photos.GooglePhotosUploadRepository
import com.example.photos.GooglePhotosUploadRequest
import com.example.photos.PendingBatchItem
import com.example.photos.ProcessBatchOutcome
import com.example.settings.SettingsCategory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Keep pinned to 36; Robolectric 4.16.1 does not support API 37
class GooglePhotosAndBackupTests {

    @Test
    fun `default settings disable auto upload and enforce safe defaults`() {
        val defaults = MiraSettings()
        assertFalse(defaults.googlePhotosAutoUpload)
        assertTrue(defaults.googlePhotosUploadFinalOnly)
        assertFalse(defaults.googlePhotosAlsoUploadOriginal)
        assertTrue(defaults.googlePhotosWifiOnly)
        assertFalse(defaults.googlePhotosChargingOnly)
        assertFalse(defaults.googlePhotosAccountConnected)
    }

    @Test
    fun `only appendonly scope is used and no bearer tokens exist in persisted schema`() {
        assertEquals(
            "https://www.googleapis.com/auth/photoslibrary.appendonly",
            GooglePhotosConstants.APPEND_ONLY_SCOPE,
        )
        val settingsFieldNames = MiraSettings::class.java.declaredFields.map { it.name.lowercase() }
        assertFalse(settingsFieldNames.any { it.contains("token") || it.contains("secret") || it.contains("password") })

        val entityFieldNames = GooglePhotosUploadEntity::class.java.declaredFields.map { it.name.lowercase() }
        assertFalse(entityFieldNames.any { it.contains("accesstoken") || it.contains("bearer") || it.contains("secret") })
    }

    @Test
    fun `Morphe MicroG OAuth metadata supports current and legacy releases`() {
        assertEquals("app.morphe.android.gms", GooglePhotosConstants.MORPHE_MICROG_PACKAGE)
        assertEquals("app.morphe", GooglePhotosConstants.MORPHE_MICROG_ACCOUNT_TYPE)
        assertEquals("app.revanced.android.gms", GooglePhotosConstants.LEGACY_MORPHE_MICROG_PACKAGE)
        assertEquals("app.revanced", GooglePhotosConstants.LEGACY_MORPHE_MICROG_ACCOUNT_TYPE)
        assertEquals(
            "oauth2:${GooglePhotosConstants.APPEND_ONLY_SCOPE}",
            GooglePhotosConstants.MORPHE_AUTH_TOKEN_TYPE,
        )
    }

    @Test
    fun `settings search includes Google Photos Backup category and key terms`() {
        val cat = SettingsCategory.entries.find { it == SettingsCategory.GOOGLE_PHOTOS }
        assertNotNull(cat)
        assertTrue(cat!!.title.contains("Google Photos", ignoreCase = true))
        assertTrue(cat.keywords.contains("backup"))
        assertTrue(cat.keywords.contains("wifi"))
        assertTrue(cat.keywords.contains("appendonly"))
    }

    @Test
    fun `normalizeRelativeFolder prevents traversal and defaults safely`() {
        assertEquals("DCIM/MIRA", ImageExportHelper.normalizeRelativeFolder(""))
        assertEquals("DCIM/MIRA", ImageExportHelper.normalizeRelativeFolder("   ///  "))
        assertEquals("DCIM/MIRA", ImageExportHelper.normalizeRelativeFolder("/DCIM/MIRA/"))
        assertEquals("Pictures/MIRA Pro", ImageExportHelper.normalizeRelativeFolder("Pictures\\MIRA Pro\\"))
        assertEquals("DCIM/Safe", ImageExportHelper.normalizeRelativeFolder("../../DCIM/../Safe"))
        assertTrue(ImageExportHelper.resolveLegacyPublicDirectory("DCIM/MIRA").path.endsWith("DCIM/MIRA"))
        assertTrue(ImageExportHelper.resolveLegacyPublicDirectory("Pictures/Custom").path.endsWith("Pictures/Custom"))
    }

    @Test
    fun `MIME validation size limits and native backup instructions are accurate`() {
        assertNull(GooglePhotosHelper.validateMediaForUpload("image/jpeg", 2_000_000L))
        assertNull(GooglePhotosHelper.validateMediaForUpload("video/mp4", 50_000_000L))
        assertNotNull(GooglePhotosHelper.validateMediaForUpload("application/pdf", 1_000L))
        assertNotNull(
            GooglePhotosHelper.validateMediaForUpload(
                "image/jpeg",
                GooglePhotosConstants.MAX_PHOTO_SIZE_BYTES + 1L,
            )
        )
        assertNotNull(
            GooglePhotosHelper.validateMediaForUpload(
                "video/mp4",
                GooglePhotosConstants.MAX_VIDEO_SIZE_BYTES + 1L,
            )
        )

        val steps = GooglePhotosHelper.nativeBackupSteps("/DCIM/MyShots/")
        assertTrue(steps.any { it.contains("DCIM/MyShots") })
        assertTrue(steps.any { it.contains("Back up device folders") })
    }

    @Test
    fun `batch chunking Retry-After parsing and chunk alignment match API contract`() {
        val items = (1..120).toList()
        val chunks = GooglePhotosHelper.chunkForBatchCreate(items)
        assertEquals(listOf(50, 50, 20), chunks.map { it.size })

        assertEquals(120_000L, GooglePhotosHelper.parseRetryAfterMs("120"))
        assertNull(GooglePhotosHelper.parseRetryAfterMs("invalid"))
        assertEquals(1_000L, GooglePhotosHelper.parseRetryAfterMs("0"))
        assertEquals(30_000L, GooglePhotosHelper.computeBackoffMs(0))
        assertEquals(60_000L, GooglePhotosHelper.computeBackoffMs(1))
        assertEquals(3_600_000L, GooglePhotosHelper.computeBackoffMs(20))
        assertEquals(45_000L, GooglePhotosHelper.computeBackoffMs(3, retryAfterMs = 45_000L))

        assertEquals(262_144 * 4, GooglePhotosHelper.alignChunkSize(1_048_576, 262_144))
        assertEquals(262_144, GooglePhotosHelper.alignChunkSize(100, 262_144))
    }

    @Test
    fun `room migration 3 to 4 preserves v3 rows and creates google_photos_uploads`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(context.cacheDir, "mira_migration_3_4_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val callback = object : SupportSQLiteOpenHelper.Callback(3) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE `favourite_media` (`mediaUri` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`mediaUri`))")
                db.execSQL("CREATE TABLE `edit_recipes` (`mediaUri` TEXT NOT NULL, `recipeJson` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`mediaUri`))")
                db.execSQL("CREATE TABLE `custom_filter_presets` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `category` TEXT NOT NULL, `baseFilterId` TEXT NOT NULL, `intensity` REAL NOT NULL, `exposure` REAL NOT NULL, `contrast` REAL NOT NULL, `saturation` REAL NOT NULL, `temperature` REAL NOT NULL, `tint` REAL NOT NULL, `fade` REAL NOT NULL, `vignette` REAL NOT NULL, `grain` REAL NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE `documents` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `fileUri` TEXT NOT NULL, `pageCount` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `ocrText` TEXT NOT NULL, `isFavourite` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE `document_pages` (`id` TEXT NOT NULL, `documentId` TEXT NOT NULL, `pageIndex` INTEGER NOT NULL, `imagePath` TEXT NOT NULL, `filterId` TEXT NOT NULL, `rotationDeg` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX `index_document_pages_documentId` ON `document_pages` (`documentId`)")
                db.execSQL("CREATE TABLE `photo_versions` (`captureId` TEXT NOT NULL, `originalUri` TEXT NOT NULL, `aiEditedUri` TEXT, `latestEditedUri` TEXT, `finalVersion` TEXT NOT NULL, `aiStatus` TEXT NOT NULL, `aiSummary` TEXT NOT NULL, `aiError` TEXT NOT NULL, `sceneLabel` TEXT NOT NULL, `tags` TEXT NOT NULL, `qualityFlags` TEXT NOT NULL, `captureTimeMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, `originalSizeBytes` INTEGER NOT NULL, `aiSizeBytes` INTEGER NOT NULL, `mimeType` TEXT NOT NULL, `width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `exifPreserved` INTEGER NOT NULL, PRIMARY KEY(`captureId`))")
                db.execSQL("CREATE UNIQUE INDEX `index_photo_versions_originalUri` ON `photo_versions` (`originalUri`)")
                db.execSQL("CREATE INDEX `index_photo_versions_aiEditedUri` ON `photo_versions` (`aiEditedUri`)")
                db.execSQL("CREATE INDEX `index_photo_versions_latestEditedUri` ON `photo_versions` (`latestEditedUri`)")
                db.execSQL("CREATE INDEX `index_photo_versions_captureTimeMs` ON `photo_versions` (`captureTimeMs`)")
                db.execSQL("CREATE INDEX `index_photo_versions_aiStatus` ON `photo_versions` (`aiStatus`)")
                db.execSQL("CREATE TABLE `custom_albums` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `coverUri` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE `album_media` (`albumId` TEXT NOT NULL, `mediaUri` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`albumId`, `mediaUri`), FOREIGN KEY(`albumId`) REFERENCES `custom_albums`(`id`) ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX `index_album_media_albumId` ON `album_media` (`albumId`)")
                db.execSQL("CREATE INDEX `index_album_media_mediaUri` ON `album_media` (`mediaUri`)")
                db.execSQL("CREATE TABLE `media_index_meta` (`metaKey` TEXT NOT NULL, `value` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`metaKey`))")
                db.execSQL("CREATE TABLE `media_intelligence` (`mediaUri` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, `exactHash` TEXT NOT NULL, `dHash` INTEGER, `sharpnessScore` REAL NOT NULL, `qualityFlags` TEXT NOT NULL, `tags` TEXT NOT NULL, `ocrSnippet` TEXT NOT NULL, `indexedAt` INTEGER NOT NULL, PRIMARY KEY(`mediaUri`))")
                db.execSQL("CREATE INDEX `index_media_intelligence_exactHash` ON `media_intelligence` (`exactHash`)")
                db.execSQL("CREATE INDEX `index_media_intelligence_dHash` ON `media_intelligence` (`dHash`)")
                db.execSQL("CREATE INDEX `index_media_intelligence_indexedAt` ON `media_intelligence` (`indexedAt`)")
                db.execSQL("INSERT INTO photo_versions VALUES ('cap_v3', 'content://orig/1', 'content://ai/1', NULL, 'AI_EDITED', 'SUCCEEDED', 'Enhanced', '', 'Nature', 'mira,ai', '', 1000, 2000, 500, 600, 'image/jpeg', 100, 100, 1)")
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
            .addMigrations(MiraDatabase.MIGRATION_1_2, MiraDatabase.MIGRATION_2_3, MiraDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = migrated.miraDao()
            val preserved = dao.getPhotoVersionById("cap_v3")
            assertNotNull(preserved)
            assertEquals("content://ai/1", preserved!!.resolvedFinalUri())

            dao.upsertUpload(
                GooglePhotosUploadEntity(
                    localUri = "content://ai/1",
                    mimeType = "image/jpeg",
                    displayName = "MIRA_AI_1.jpg",
                    sizeBytes = 600L,
                    captureId = "cap_v3",
                    versionType = PhotoVersionType.AI_EDITED.name,
                )
            )
            assertEquals(GooglePhotosUploadState.WAITING, dao.getUploadByUri("content://ai/1")?.stateEnum)
        } finally {
            migrated.close()
            dbFile.delete()
        }
    }

    @Test
    fun `two-step upload sends raw bytes then batchCreate and prevents duplicates`() = runBlocking {
        val db = inMemoryDb()
        try {
            val calls = mutableListOf<String>()
            val client = GooglePhotosApiClient(
                okHttpClient = fakeClient { req ->
                    calls.add(req.url.encodedPath)
                    assertEquals("Bearer test-token", req.header("Authorization"))
                    when (req.url.encodedPath) {
                        "/v1/uploads" -> {
                            assertEquals("raw", req.header("X-Goog-Upload-Protocol"))
                            jsonOrTextResponse(req, 200, "upload-tok-1", "text/plain")
                        }
                        "/v1/mediaItems:batchCreate" -> {
                            val buf = Buffer()
                            req.body?.writeTo(buf)
                            val bodyStr = buf.readUtf8()
                            assertTrue(bodyStr.contains("upload-tok-1"))
                            jsonOrTextResponse(
                                req,
                                200,
                                """
                                {
                                  "newMediaItemResults": [
                                    {
                                      "uploadToken": "upload-tok-1",
                                      "status": { "message": "Success" },
                                      "mediaItem": { "id": "remote_id_1" }
                                    }
                                  ]
                                }
                                """.trimIndent(),
                                "application/json",
                            )
                        }
                        else -> jsonOrTextResponse(req, 404, "not found", "text/plain")
                    }
                }
            )
            val repo = GooglePhotosUploadRepository(db.miraDao(), apiClient = client)
            val uri = "content://media/external/images/media/1"
            val req = GooglePhotosUploadRequest(uri, "image/jpeg", "MIRA_1.jpg", sizeBytes = 4L)
            val firstEnqueue = repo.enqueueItems(listOf(req))
            assertEquals(1, firstEnqueue.queuedCount)

            // Re-enqueueing while WAITING skips duplicate
            val secondEnqueue = repo.enqueueItems(listOf(req))
            assertEquals(0, secondEnqueue.queuedCount)
            assertEquals(1, secondEnqueue.skippedAlreadyQueued)

            val outcome = repo.processPendingBatch(
                accessToken = "test-token",
                streamOpener = { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) },
            )
            assertEquals(ProcessBatchOutcome.Completed(uploadedCount = 1, failedCount = 0), outcome)
            assertEquals(listOf("/v1/uploads", "/v1/mediaItems:batchCreate"), calls)

            val stored = db.miraDao().getUploadByUri(uri)!!
            assertEquals(GooglePhotosUploadState.UPLOADED, stored.stateEnum)
            assertEquals("remote_id_1", stored.remoteMediaItemId)

            // Re-enqueueing after UPLOADED skips duplicate
            val thirdEnqueue = repo.enqueueItems(listOf(req))
            assertEquals(0, thirdEnqueue.queuedCount)
            assertEquals(1, thirdEnqueue.skippedAlreadyUploaded)
        } finally {
            db.close()
        }
    }

    @Test
    fun `resumable upload follows start-upload-finalize with aligned offsets`() {
        val commands = mutableListOf<String>()
        val offsets = mutableListOf<String>()
        val payloadSize = 600_000
        val payload = ByteArray(payloadSize) { (it % 127).toByte() }

        val client = GooglePhotosApiClient(
            preferredChunkBytes = 262_144,
            okHttpClient = fakeClient { req ->
                when (req.url.encodedPath) {
                    "/v1/uploads" -> {
                        commands.add(req.header("X-Goog-Upload-Command").orEmpty())
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("X-Goog-Upload-URL", "https://photoslibrary.googleapis.com/v1/uploads/session-123")
                            .header("X-Goog-Upload-Chunk-Granularity", "262144")
                            .body("".toResponseBody("text/plain".toMediaType()))
                            .build()
                    }
                    "/v1/uploads/session-123" -> {
                        val cmd = req.header("X-Goog-Upload-Command").orEmpty()
                        commands.add(cmd)
                        offsets.add(req.header("X-Goog-Upload-Offset").orEmpty())
                        val body = if (cmd.contains("finalize")) "resumable-tok-final" else ""
                        jsonOrTextResponse(req, 200, body, "text/plain")
                    }
                    else -> jsonOrTextResponse(req, 404, "bad path", "text/plain")
                }
            },
        )

        val result = client.uploadBytes(
            accessToken = "tok",
            mimeType = "video/mp4",
            displayName = "big.mp4",
            sizeBytes = 6L * 1024L * 1024L,
            openStream = { ByteArrayInputStream(payload) },
        )
        assertEquals("resumable-tok-final", result.getOrNull())
        assertEquals(listOf("start", "upload", "upload", "upload, finalize"), commands)
        assertEquals(listOf("0", "262144", "524288"), offsets)
    }

    @Test
    fun `resumable upload refuses non-HTTPS session URL`() {
        val client = GooglePhotosApiClient(
            okHttpClient = fakeClient { req ->
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("X-Goog-Upload-URL", "http://evil.example.com/upload")
                    .body("".toResponseBody("text/plain".toMediaType()))
                    .build()
            },
        )
        val result = client.uploadBytes(
            accessToken = "tok",
            mimeType = "video/mp4",
            displayName = "big.mp4",
            sizeBytes = 10L * 1024L * 1024L,
            openStream = { ByteArrayInputStream(byteArrayOf(1, 2, 3)) },
        )
        assertTrue(result.exceptionOrNull() is GooglePhotosApiError.BadRequest)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `batchCreate rejects more than 50 items`() {
        val client = GooglePhotosApiClient(okHttpClient = fakeClient { jsonOrTextResponse(it, 200, "{}", "application/json") })
        val tooMany = (1..51).map { PendingBatchItem("content://x/$it", "tok_$it", "f_$it.jpg") }
        client.batchCreateMediaItems("tok", tooMany)
    }

    @Test
    fun `partial batchCreate results mark each item truthfully`() = runBlocking {
        val db = inMemoryDb()
        try {
            val client = GooglePhotosApiClient(
                okHttpClient = fakeClient { req ->
                    when (req.url.encodedPath) {
                        "/v1/uploads" -> jsonOrTextResponse(req, 200, "tok_${req.header("X-Goog-Upload-Content-Type")}_${System.nanoTime()}", "text/plain")
                        "/v1/mediaItems:batchCreate" -> {
                            val buf = Buffer()
                            req.body?.writeTo(buf)
                            val json = org.json.JSONObject(buf.readUtf8())
                            val arr = json.getJSONArray("newMediaItems")
                            val t0 = arr.getJSONObject(0).getJSONObject("simpleMediaItem").getString("uploadToken")
                            val t1 = arr.getJSONObject(1).getJSONObject("simpleMediaItem").getString("uploadToken")
                            jsonOrTextResponse(
                                req,
                                200,
                                """
                                {
                                  "newMediaItemResults": [
                                    { "uploadToken": "$t0", "status": { "code": 0 }, "mediaItem": { "id": "ok_1" } },
                                    { "uploadToken": "$t1", "status": { "code": 3, "message": "Corrupt image" } }
                                  ]
                                }
                                """.trimIndent(),
                                "application/json",
                            )
                        }
                        else -> jsonOrTextResponse(req, 404, "", "text/plain")
                    }
                }
            )
            val repo = GooglePhotosUploadRepository(db.miraDao(), apiClient = client)
            repo.enqueueItems(
                listOf(
                    GooglePhotosUploadRequest("content://p/1", "image/jpeg", "1.jpg", sizeBytes = 4),
                    GooglePhotosUploadRequest("content://p/2", "image/jpeg", "2.jpg", sizeBytes = 4),
                    GooglePhotosUploadRequest("content://p/3", "image/jpeg", "3.jpg", sizeBytes = 4),
                )
            )
            val outcome = repo.processPendingBatch("tok", { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) })
            assertEquals(ProcessBatchOutcome.Completed(uploadedCount = 1, failedCount = 2), outcome)
            assertEquals(GooglePhotosUploadState.UPLOADED, db.miraDao().getUploadByUri("content://p/1")?.stateEnum)
            assertEquals(GooglePhotosUploadState.FAILED, db.miraDao().getUploadByUri("content://p/2")?.stateEnum)
            assertEquals("Corrupt image", db.miraDao().getUploadByUri("content://p/2")?.errorMessage)
            assertEquals(GooglePhotosUploadState.FAILED, db.miraDao().getUploadByUri("content://p/3")?.stateEnum)

            val summary = GooglePhotosQueueSummary.from(db.miraDao().observeAllUploads().first())
            assertEquals(1, summary.uploaded)
            assertEquals(2, summary.failed)
        } finally {
            db.close()
        }
    }

    @Test
    fun `401 clears cached token and sets NEEDS_AUTH while 429 honors Retry-After`() = runBlocking {
        val db = inMemoryDb()
        try {
            var clearedToken: String? = null
            val client401 = GooglePhotosApiClient(
                okHttpClient = fakeClient { req ->
                    jsonOrTextResponse(req, 401, """{"error":{"message":"Invalid Credentials"}}""", "application/json")
                }
            )
            val repo401 = GooglePhotosUploadRepository(db.miraDao(), apiClient = client401)
            repo401.enqueueItems(listOf(GooglePhotosUploadRequest("content://e/1", "image/jpeg", "1.jpg", 4)))
            val out401 = repo401.processPendingBatch(
                accessToken = "expired-tok",
                streamOpener = { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) },
                onUnauthorizedClearToken = { clearedToken = it },
            )
            assertTrue(out401 is ProcessBatchOutcome.NeedsAuth)
            assertEquals("expired-tok", clearedToken)
            assertEquals(GooglePhotosUploadState.NEEDS_AUTH, db.miraDao().getUploadByUri("content://e/1")?.stateEnum)

            // 429 with Retry-After: 120
            val now = 1_000_000L
            val client429 = GooglePhotosApiClient(
                okHttpClient = fakeClient { req ->
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(429)
                        .message("Too Many Requests")
                        .header("Retry-After", "120")
                        .body("""{"error":{"message":"Rate limit hit"}}""".toResponseBody("application/json".toMediaType()))
                        .build()
                }
            )
            val repo429 = GooglePhotosUploadRepository(db.miraDao(), apiClient = client429)
            repo429.enqueueItems(listOf(GooglePhotosUploadRequest("content://e/2", "image/jpeg", "2.jpg", 4)), nowMs = now)
            val out429 = repo429.processPendingBatch(
                accessToken = "ok-tok",
                streamOpener = { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) },
                nowMs = now,
            )
            assertTrue(out429 is ProcessBatchOutcome.RetryLater)
            assertEquals(120_000L, (out429 as ProcessBatchOutcome.RetryLater).delayMs)
            assertEquals(now + 120_000L, db.miraDao().getUploadByUri("content://e/2")?.nextRetryAtMs)
        } finally {
            db.close()
        }
    }

    @Test
    fun `quota exceeded offline errors and missing files fail cleanly without crashing`() = runBlocking {
        val db = inMemoryDb()
        try {
            val quotaRepo = GooglePhotosUploadRepository(
                db.miraDao(),
                apiClient = GooglePhotosApiClient(
                    okHttpClient = fakeClient {
                        jsonOrTextResponse(it, 403, """{"error":{"message":"Storage quota exceeded"}}""", "application/json")
                    }
                ),
            )
            quotaRepo.enqueueItems(listOf(GooglePhotosUploadRequest("content://q/1", "image/jpeg", "q.jpg", 4)))
            assertTrue(quotaRepo.processPendingBatch("tok", { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) }) is ProcessBatchOutcome.Stopped)
            assertEquals(GooglePhotosUploadState.FAILED, db.miraDao().getUploadByUri("content://q/1")?.stateEnum)

            val offlineRepo = GooglePhotosUploadRepository(
                db.miraDao(),
                apiClient = GooglePhotosApiClient(
                    okHttpClient = fakeClient { throw IOException("No internet") }
                ),
            )
            offlineRepo.enqueueItems(listOf(GooglePhotosUploadRequest("content://o/1", "image/jpeg", "o.jpg", 4)))
            offlineRepo.processPendingBatch("tok", { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) })
            assertEquals(GooglePhotosUploadState.FAILED, db.miraDao().getUploadByUri("content://o/1")?.stateEnum)

            // Missing file returns null stream
            val missingRepo = GooglePhotosUploadRepository(
                db.miraDao(),
                apiClient = GooglePhotosApiClient(okHttpClient = fakeClient { jsonOrTextResponse(it, 200, "x", "text/plain") }),
            )
            missingRepo.enqueueItems(listOf(GooglePhotosUploadRequest("content://m/1", "image/jpeg", "m.jpg", 4)))
            missingRepo.processPendingBatch("tok", { null })
            assertEquals(GooglePhotosUploadState.FAILED, db.miraDao().getUploadByUri("content://m/1")?.stateEnum)
        } finally {
            db.close()
        }
    }

    @Test
    fun `early upload and batch errors restore all prepared rows out of UPLOADING`() = runBlocking {
        val now = 2_000_000L

        val uploadDb = inMemoryDb()
        try {
            var uploadCalls = 0
            val client = GooglePhotosApiClient(
                okHttpClient = fakeClient { req ->
                    if (req.url.encodedPath == "/v1/uploads") {
                        uploadCalls++
                        if (uploadCalls == 2) {
                            jsonOrTextResponse(
                                req,
                                429,
                                """{"error":{"message":"Rate limit hit"}}""",
                                "application/json",
                            )
                        } else {
                            jsonOrTextResponse(req, 200, "upload-token-$uploadCalls", "text/plain")
                        }
                    } else {
                        jsonOrTextResponse(req, 404, "unexpected", "text/plain")
                    }
                }
            )
            val repo = GooglePhotosUploadRepository(uploadDb.miraDao(), apiClient = client)
            repo.enqueueItems(
                listOf(
                    GooglePhotosUploadRequest("content://early-upload/1", "image/jpeg", "1.jpg", 4L),
                    GooglePhotosUploadRequest("content://early-upload/2", "image/jpeg", "2.jpg", 4L),
                ),
                nowMs = now,
            )

            val outcome = repo.processPendingBatch(
                accessToken = "token",
                streamOpener = { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) },
                nowMs = now,
            )
            assertTrue(outcome is ProcessBatchOutcome.RetryLater)
            val rows = uploadDb.miraDao().observeAllUploads().first()
            assertTrue(rows.all { it.stateEnum == GooglePhotosUploadState.FAILED })
            assertTrue(rows.none { it.stateEnum == GooglePhotosUploadState.UPLOADING })
            assertTrue(rows.all { it.nextRetryAtMs > now })
        } finally {
            uploadDb.close()
        }

        val batchDb = inMemoryDb()
        try {
            val client = GooglePhotosApiClient(
                okHttpClient = fakeClient { req ->
                    when (req.url.encodedPath) {
                        "/v1/uploads" -> jsonOrTextResponse(req, 200, "batch-token", "text/plain")
                        "/v1/mediaItems:batchCreate" -> jsonOrTextResponse(
                            req,
                            401,
                            """{"error":{"message":"Invalid Credentials"}}""",
                            "application/json",
                        )
                        else -> jsonOrTextResponse(req, 404, "unexpected", "text/plain")
                    }
                }
            )
            val repo = GooglePhotosUploadRepository(batchDb.miraDao(), apiClient = client)
            repo.enqueueItems(
                listOf(
                    GooglePhotosUploadRequest("content://early-batch/1", "image/jpeg", "1.jpg", 4L),
                    GooglePhotosUploadRequest("content://early-batch/2", "image/jpeg", "2.jpg", 4L),
                ),
                nowMs = now,
            )

            val outcome = repo.processPendingBatch(
                accessToken = "expired-token",
                streamOpener = { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) },
                nowMs = now,
            )
            assertTrue(outcome is ProcessBatchOutcome.NeedsAuth)
            val rows = batchDb.miraDao().observeAllUploads().first()
            assertTrue(rows.all { it.stateEnum == GooglePhotosUploadState.NEEDS_AUTH })
            assertTrue(rows.none { it.stateEnum == GooglePhotosUploadState.UPLOADING })
        } finally {
            batchDb.close()
        }
    }

    @Test
    fun `auto upload ignores new captures when disabled or disconnected`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = inMemoryDb()
        try {
            val repo = GooglePhotosUploadRepository(db.miraDao())
            val off = MiraSettings(googlePhotosAutoUpload = false, googlePhotosAccountConnected = true)
            assertFalse(repo.enqueueNewCaptureIfEnabled(context, off, Uri.parse("content://c/1"), "image/jpeg", "1.jpg", 10, null, PhotoVersionType.ORIGINAL))

            val disconnected = MiraSettings(googlePhotosAutoUpload = true, googlePhotosAccountConnected = false)
            assertFalse(repo.enqueueNewCaptureIfEnabled(context, disconnected, Uri.parse("content://c/2"), "image/jpeg", "2.jpg", 10, null, PhotoVersionType.ORIGINAL))

            assertTrue(db.miraDao().observeAllUploads().first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun `worker startup recovers interrupted uploads without unpausing intentional pauses`() = runBlocking {
        val db = inMemoryDb()
        try {
            val dao = db.miraDao()
            val now = 3_000_000L
            dao.upsertUpload(
                GooglePhotosUploadEntity(
                    localUri = "content://recover/interrupted",
                    mimeType = "image/jpeg",
                    displayName = "interrupted.jpg",
                    state = GooglePhotosUploadState.UPLOADING.name,
                    retryCount = 2,
                    nextRetryAtMs = 0L,
                    updatedAtMs = now - 30_000L,
                )
            )
            dao.upsertUpload(
                GooglePhotosUploadEntity(
                    localUri = "content://recover/paused",
                    mimeType = "image/jpeg",
                    displayName = "paused.jpg",
                    state = GooglePhotosUploadState.PAUSED.name,
                    retryCount = 1,
                    nextRetryAtMs = 0L,
                    updatedAtMs = now - 30_000L,
                )
            )

            dao.recoverInterruptedUploads(now)

            val recovered = dao.getUploadByUri("content://recover/interrupted")!!
            assertEquals(GooglePhotosUploadState.FAILED, recovered.stateEnum)
            assertEquals(3, recovered.retryCount)
            assertEquals(now, recovered.nextRetryAtMs)
            assertTrue(recovered.errorMessage.contains("interrupted", ignoreCase = true))

            val paused = dao.getUploadByUri("content://recover/paused")!!
            assertEquals(GooglePhotosUploadState.PAUSED, paused.stateEnum)
            assertEquals(1, paused.retryCount)
        } finally {
            db.close()
        }
    }

    @Test
    fun `next upload retry query skips permanent and paused rows and returns earliest finite retry`() = runBlocking {
        val db = inMemoryDb()
        try {
            val dao = db.miraDao()
            val now = 1_000_000L
            val neverRetryAt = Long.MAX_VALUE / 2

            dao.upsertUpload(
                GooglePhotosUploadEntity(
                    localUri = "content://retry/later",
                    mimeType = "image/jpeg",
                    displayName = "later.jpg",
                    state = GooglePhotosUploadState.FAILED.name,
                    nextRetryAtMs = now + 90_000L,
                )
            )
            dao.upsertUpload(
                GooglePhotosUploadEntity(
                    localUri = "content://retry/soon",
                    mimeType = "image/jpeg",
                    displayName = "soon.jpg",
                    state = GooglePhotosUploadState.FAILED.name,
                    nextRetryAtMs = now + 30_000L,
                )
            )
            dao.upsertUpload(
                GooglePhotosUploadEntity(
                    localUri = "content://retry/permanent",
                    mimeType = "image/jpeg",
                    displayName = "permanent.jpg",
                    state = GooglePhotosUploadState.FAILED.name,
                    nextRetryAtMs = neverRetryAt,
                )
            )
            dao.upsertUpload(
                GooglePhotosUploadEntity(
                    localUri = "content://retry/paused",
                    mimeType = "image/jpeg",
                    displayName = "paused.jpg",
                    state = GooglePhotosUploadState.PAUSED.name,
                    nextRetryAtMs = now + 10_000L,
                )
            )

            assertEquals(now + 30_000L, dao.getNextRetryAtMs(now, neverRetryAt))
            assertTrue(dao.getPendingUploads(nowMs = now, limit = 1).isEmpty())

            dao.updateUploadState(
                uri = "content://retry/soon",
                state = GooglePhotosUploadState.WAITING.name,
                nextRetryAtMs = now,
                updatedAtMs = now,
            )

            assertEquals("content://retry/soon", dao.getPendingUploads(nowMs = now, limit = 1).single().localUri)
            assertEquals(now + 90_000L, dao.getNextRetryAtMs(now, neverRetryAt))
        } finally {
            db.close()
        }
    }

    private fun inMemoryDb(): MiraDatabase =
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), MiraDatabase::class.java)
            .allowMainThreadQueries()
            .build()

    private fun fakeClient(handler: (okhttp3.Request) -> Response): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()

    private fun jsonOrTextResponse(
        req: okhttp3.Request,
        code: Int,
        body: String,
        contentType: String,
    ): Response = Response.Builder()
        .request(req)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code in 200..299) "OK" else "Error")
        .body(body.toResponseBody(contentType.toMediaType()))
        .build()
}
