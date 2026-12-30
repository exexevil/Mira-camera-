package com.example.photos

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * HTTPS client for the Google Photos Library API two-step upload flow:
 *  1) Upload bytes to `/v1/uploads` (raw streaming for <=5 MiB, resumable chunked for >5 MiB or unknown size).
 *  2) Register uploaded tokens via `/v1/mediaItems:batchCreate` (max 50 items per request).
 *
 * Never logs Authorization headers or bearer tokens.
 */
class GooglePhotosApiClient(
    private val baseUrl: String = GooglePhotosConstants.API_BASE_URL,
    private val okHttpClient: OkHttpClient = defaultClient(),
    private val preferredChunkBytes: Int = 1024 * 1024,
) {
    private val trimmedBaseUrl = baseUrl.trimEnd('/')
    private val enforceHttps = trimmedBaseUrl.startsWith("https://", ignoreCase = true)

    /**
     * Step 1: Uploads media bytes directly from [openStream] without decoding bitmaps or buffering
     * entire large videos into memory.
     */
    fun uploadBytes(
        accessToken: String,
        mimeType: String,
        displayName: String,
        sizeBytes: Long,
        openStream: () -> InputStream?,
    ): Result<String> {
        if (accessToken.isBlank()) {
            return Result.failure(GooglePhotosApiError.Unauthorized())
        }
        return if (sizeBytes in 1..GooglePhotosConstants.RESUMABLE_THRESHOLD_BYTES) {
            uploadRawStreaming(accessToken, mimeType, sizeBytes, openStream)
        } else {
            uploadResumableChunked(accessToken, mimeType, sizeBytes, openStream)
        }
    }

    private fun uploadRawStreaming(
        accessToken: String,
        mimeType: String,
        sizeBytes: Long,
        openStream: () -> InputStream?,
    ): Result<String> {
        val stream = openStream() ?: return Result.failure(
            GooglePhotosApiError.FileUnavailable("Could not open local file for upload")
        )
        return stream.use { input ->
            val mediaType = "application/octet-stream".toMediaType()
            val body = object : RequestBody() {
                override fun contentType() = mediaType
                override fun contentLength(): Long = sizeBytes
                override fun writeTo(sink: BufferedSink) {
                    input.source().use { src ->
                        sink.writeAll(src)
                    }
                }
            }
            val request = Request.Builder()
                .url("$trimmedBaseUrl/uploads")
                .header("Authorization", "Bearer $accessToken")
                .header("X-Goog-Upload-Content-Type", mimeType)
                .header("X-Goog-Upload-Protocol", "raw")
                .post(body)
                .build()

            executeForUploadToken(request)
        }
    }

    private fun uploadResumableChunked(
        accessToken: String,
        mimeType: String,
        sizeBytes: Long,
        openStream: () -> InputStream?,
    ): Result<String> {
        // 1) Start resumable upload session
        val startReqBuilder = Request.Builder()
            .url("$trimmedBaseUrl/uploads")
            .header("Authorization", "Bearer $accessToken")
            .header("X-Goog-Upload-Command", "start")
            .header("X-Goog-Upload-Content-Type", mimeType)
            .header("X-Goog-Upload-Protocol", "resumable")
            .post(ByteArray(0).toRequestBody(null))

        if (sizeBytes > 0L) {
            startReqBuilder.header("X-Goog-Upload-Raw-Size", sizeBytes.toString())
        }

        val sessionUrl: String
        val chunkGranularity: Int
        try {
            okHttpClient.newCall(startReqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val bodyText = resp.body?.string().orEmpty()
                    return Result.failure(classifyHttpError(resp.code, bodyText, resp.header("Retry-After")))
                }
                val rawUploadUrl = resp.header("X-Goog-Upload-URL").orEmpty()
                if (rawUploadUrl.isBlank()) {
                    return Result.failure(
                        GooglePhotosApiError.ServerError(resp.code, "Upload session URL missing from server response")
                    )
                }
                if (enforceHttps && !isAllowedHttpsUploadUrl(rawUploadUrl)) {
                    return Result.failure(
                        GooglePhotosApiError.BadRequest("Refused non-HTTPS or unexpected upload session URL")
                    )
                }
                sessionUrl = rawUploadUrl
                chunkGranularity = resp.header("X-Goog-Upload-Chunk-Granularity")?.toIntOrNull()
                    ?: GooglePhotosConstants.DEFAULT_CHUNK_GRANULARITY_BYTES
            }
        } catch (io: IOException) {
            return Result.failure(GooglePhotosApiError.NetworkError(io.message ?: "Network error starting upload"))
        }

        val chunkSize = GooglePhotosHelper.alignChunkSize(preferredChunkBytes, chunkGranularity)
        val stream = openStream() ?: return Result.failure(
            GooglePhotosApiError.FileUnavailable("Could not open local file for upload")
        )

        return stream.use { input ->
            val buffer = ByteArray(chunkSize)
            var nextChunk = readUpTo(input, buffer)
            var offset = 0L

            while (true) {
                val bytesToSend = nextChunk
                if (bytesToSend == 0 && offset > 0L) {
                    return@use Result.failure<String>(
                        GooglePhotosApiError.ServerError(0, "Resumable upload ended without receiving upload token")
                    )
                }
                val peekBuffer = ByteArray(chunkSize)
                val followingBytes = readUpTo(input, peekBuffer)
                val isFinal = followingBytes == 0
                val command = if (isFinal) "upload, finalize" else "upload"

                val chunkBody = buffer.copyOf(bytesToSend).toRequestBody("application/octet-stream".toMediaType())
                val chunkRequest = Request.Builder()
                    .url(sessionUrl)
                    .header("Authorization", "Bearer $accessToken")
                    .header("X-Goog-Upload-Command", command)
                    .header("X-Goog-Upload-Offset", offset.toString())
                    .post(chunkBody)
                    .build()

                val terminalResult: Result<String>? = try {
                    okHttpClient.newCall(chunkRequest).execute().use { resp ->
                        val bodyText = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            Result.failure(
                                classifyHttpError(resp.code, bodyText, resp.header("Retry-After"))
                            )
                        } else if (isFinal) {
                            val token = bodyText.trim()
                            if (token.isNotBlank()) {
                                Result.success(token)
                            } else {
                                Result.failure(
                                    GooglePhotosApiError.ServerError(resp.code, "Empty upload token from server")
                                )
                            }
                        } else {
                            null
                        }
                    }
                } catch (io: IOException) {
                    Result.failure(
                        GooglePhotosApiError.NetworkError(io.message ?: "Network error uploading chunk")
                    )
                }

                if (terminalResult != null) {
                    return@use terminalResult
                }

                offset += bytesToSend.toLong()
                System.arraycopy(peekBuffer, 0, buffer, 0, followingBytes)
                nextChunk = followingBytes
            }
            @Suppress("UNREACHABLE_CODE")
            Result.failure(GooglePhotosApiError.ServerError(0, "Unexpected upload termination"))
        }
    }

    private fun readUpTo(input: InputStream, target: ByteArray): Int {
        var total = 0
        while (total < target.size) {
            val read = input.read(target, total, target.size - total)
            if (read <= 0) break
            total += read
        }
        return total
    }

    private fun executeForUploadToken(request: Request): Result<String> {
        return try {
            okHttpClient.newCall(request).execute().use { resp ->
                val bodyText = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return Result.failure(classifyHttpError(resp.code, bodyText, resp.header("Retry-After")))
                }
                val token = bodyText.trim()
                if (token.isBlank()) {
                    Result.failure(GooglePhotosApiError.ServerError(resp.code, "Empty upload token from server"))
                } else {
                    Result.success(token)
                }
            }
        } catch (io: IOException) {
            Result.failure(GooglePhotosApiError.NetworkError(io.message ?: "Network error uploading media"))
        }
    }

    /**
     * Step 2: Registers up to 50 upload tokens in a single `mediaItems:batchCreate` request.
     * Parses per-item status codes so partial success/failure is reported accurately.
     */
    fun batchCreateMediaItems(
        accessToken: String,
        items: List<PendingBatchItem>,
    ): BatchCreateResult {
        if (items.isEmpty()) return BatchCreateResult()
        require(items.size <= GooglePhotosConstants.MAX_BATCH_CREATE_SIZE) {
            "Google Photos mediaItems:batchCreate accepts at most ${GooglePhotosConstants.MAX_BATCH_CREATE_SIZE} items per call"
        }
        if (accessToken.isBlank()) {
            return BatchCreateResult(error = GooglePhotosApiError.Unauthorized())
        }

        val payload = JSONObject().apply {
            val newMediaItems = JSONArray()
            items.forEach { item ->
                newMediaItems.put(
                    JSONObject().apply {
                        if (item.description.isNotBlank()) {
                            put("description", item.description.take(1000))
                        }
                        put(
                            "simpleMediaItem",
                            JSONObject().apply {
                                put("uploadToken", item.uploadToken)
                                put("fileName", item.fileName)
                            },
                        )
                    }
                )
            }
            put("newMediaItems", newMediaItems)
        }

        val request = Request.Builder()
            .url("$trimmedBaseUrl/mediaItems:batchCreate")
            .header("Authorization", "Bearer $accessToken")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return try {
            okHttpClient.newCall(request).execute().use { resp ->
                val bodyText = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return BatchCreateResult(
                        error = classifyHttpError(resp.code, bodyText, resp.header("Retry-After"))
                    )
                }
                parseBatchCreateResponse(items, bodyText)
            }
        } catch (io: IOException) {
            BatchCreateResult(
                error = GooglePhotosApiError.NetworkError(io.message ?: "Network error creating media items")
            )
        }
    }

    private fun parseBatchCreateResponse(
        requestedItems: List<PendingBatchItem>,
        rawJson: String,
    ): BatchCreateResult {
        val byToken = requestedItems.associateBy { it.uploadToken }
        return try {
            val root = JSONObject(rawJson)
            val resultsArray = root.optJSONArray("newMediaItemResults") ?: JSONArray()
            val outcomes = mutableListOf<BatchCreateItemOutcome>()
            val seenUris = mutableSetOf<String>()

            for (i in 0 until resultsArray.length()) {
                val entry = resultsArray.optJSONObject(i) ?: continue
                val token = entry.optString("uploadToken")
                val matched = byToken[token] ?: requestedItems.getOrNull(i) ?: continue
                seenUris.add(matched.localUri)

                val status = entry.optJSONObject("status")
                val statusCode = if (status != null && status.has("code")) status.optInt("code") else 0
                val statusMessage = status?.optString("message").orEmpty()
                val mediaItem = entry.optJSONObject("mediaItem")
                val remoteId = mediaItem?.optString("id")?.takeIf { it.isNotBlank() }

                if (statusCode == 0 && remoteId != null) {
                    outcomes.add(
                        BatchCreateItemOutcome(
                            localUri = matched.localUri,
                            succeeded = true,
                            remoteMediaItemId = remoteId,
                        )
                    )
                } else {
                    outcomes.add(
                        BatchCreateItemOutcome(
                            localUri = matched.localUri,
                            succeeded = false,
                            errorCode = statusCode,
                            errorMessage = statusMessage.ifBlank { "Google Photos rejected this item (code $statusCode)" },
                        )
                    )
                }
            }

            // Any requested item omitted by the server response is treated as failed (never faked as uploaded).
            requestedItems.forEach { item ->
                if (item.localUri !in seenUris) {
                    outcomes.add(
                        BatchCreateItemOutcome(
                            localUri = item.localUri,
                            succeeded = false,
                            errorMessage = "Missing server confirmation for this item",
                        )
                    )
                }
            }
            BatchCreateResult(outcomes = outcomes)
        } catch (t: Throwable) {
            BatchCreateResult(
                error = GooglePhotosApiError.ServerError(0, "Invalid batchCreate response: ${t.message}")
            )
        }
    }

    private fun classifyHttpError(code: Int, bodyText: String, retryAfterHeader: String?): GooglePhotosApiError {
        val extractedMessage = extractApiErrorMessage(bodyText)
        val retryAfterMs = GooglePhotosHelper.parseRetryAfterMs(retryAfterHeader)
        return when (code) {
            401 -> GooglePhotosApiError.Unauthorized(
                extractedMessage.ifBlank { "Google Photos authorization expired" }
            )
            403 -> {
                val lower = (extractedMessage + " " + bodyText).lowercase()
                when {
                    lower.contains("quota") || lower.contains("storage") ->
                        GooglePhotosApiError.QuotaExceeded(
                            extractedMessage.ifBlank { "Google Photos storage or API quota exceeded" }
                        )
                    lower.contains("rate") ->
                        GooglePhotosApiError.RateLimited(
                            retryAfterMs = retryAfterMs,
                            message = extractedMessage.ifBlank { "Rate limited by Google Photos" },
                        )
                    else ->
                        GooglePhotosApiError.ForbiddenOrScope(
                            extractedMessage.ifBlank { "Permission denied by Google Photos API" }
                        )
                }
            }
            429 -> GooglePhotosApiError.RateLimited(
                retryAfterMs = retryAfterMs,
                message = extractedMessage.ifBlank { "Rate limited by Google Photos" },
            )
            in 500..599 -> GooglePhotosApiError.ServerError(
                code = code,
                message = extractedMessage.ifBlank { "Google Photos server error ($code)" },
            )
            else -> GooglePhotosApiError.BadRequest(
                extractedMessage.ifBlank { "Google Photos upload failed ($code)" }
            )
        }
    }

    private fun extractApiErrorMessage(raw: String): String {
        if (raw.isBlank()) return ""
        return runCatching {
            val root = JSONObject(raw)
            root.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: root.optString("message").takeIf { it.isNotBlank() }
                ?: raw.take(180)
        }.getOrDefault(raw.take(180))
    }

    private fun isAllowedHttpsUploadUrl(url: String): Boolean {
        return runCatching {
            val uri = URI(url)
            val host = uri.host?.lowercase().orEmpty()
            uri.scheme.equals("https", ignoreCase = true) &&
                (host == "photoslibrary.googleapis.com" || host.endsWith(".googleapis.com"))
        }.getOrDefault(false)
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}
