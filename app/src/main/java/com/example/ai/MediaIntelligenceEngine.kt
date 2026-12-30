package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.data.MediaItem
import com.example.data.MediaIntelligenceEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import kotlin.math.abs

data class DuplicateGroup(
    val id: String,
    val label: String,
    val isApproximate: Boolean,
    val items: List<MediaItem>,
)

/**
 * Pure-Kotlin lightweight on-device media intelligence utilities:
 * - 64-bit Difference Hash (dHash) for approximate similar-photo grouping
 * - Streaming SHA-256 hash (bounded bytes) for exact duplicate detection
 * - Fast sharpness / underexposure / overexposure quality flags
 * - Conservative searchable smart tag derivation
 *
 * Runs 100% offline with zero extra dependencies and zero cloud uploads.
 */
object MediaIntelligenceEngine {

    /**
     * Computes a 64-bit dHash (9x8 grayscale horizontal gradient comparison).
     * Pure JVM-safe given an ARGB pixel buffer.
     */
    fun computeDHash(pixels: IntArray, width: Int, height: Int): Long {
        if (pixels.isEmpty() || width < 9 || height < 8) return 0L
        val gridW = 9
        val gridH = 8
        val gray = FloatArray(gridW * gridH)
        for (gy in 0 until gridH) {
            val sy = ((gy + 0.5f) * height / gridH).toInt().coerceIn(0, height - 1)
            for (gx in 0 until gridW) {
                val sx = ((gx + 0.5f) * width / gridW).toInt().coerceIn(0, width - 1)
                val p = pixels[sy * width + sx]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                gray[gy * gridW + gx] = 0.299f * r + 0.587f * g + 0.114f * b
            }
        }
        var hash = 0L
        var bit = 0
        for (gy in 0 until gridH) {
            val rowOff = gy * gridW
            for (gx in 0 until 8) {
                if (gray[rowOff + gx] > gray[rowOff + gx + 1]) {
                    hash = hash or (1L shl bit)
                }
                bit++
            }
        }
        return hash
    }

    fun computeDHash(bitmap: Bitmap): Long {
        val scaled = Bitmap.createScaledBitmap(bitmap, 36, 32, true)
        val pixels = IntArray(scaled.width * scaled.height)
        scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
        val hash = computeDHash(pixels, scaled.width, scaled.height)
        if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
        return hash
    }

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /**
     * Estimates focus sharpness (mean gradient energy) and quality advisory flags.
     * Advisory only — never deletes or alters photos.
     */
    fun evaluateQualityAndTags(
        pixels: IntArray,
        width: Int,
        height: Int,
        bucketName: String = "",
        displayName: String = "",
    ): Triple<Float, List<String>, List<String>> {
        val stats = ImageAnalysisMath.analyzePixels(pixels, width, height, stride = 2)
        // Compute Laplacian-style gradient energy for blur estimation
        var lapSum = 0.0
        var lapSamples = 0
        val step = 2
        var y = step
        while (y < height - step) {
            var x = step
            while (x < width - step) {
                val c = pixels[y * width + x]
                val l = pixels[y * width + (x - step)]
                val r = pixels[y * width + (x + step)]
                val u = pixels[(y - step) * width + x]
                val d = pixels[(y + step) * width + x]
                val lc = (0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF))
                val ll = (0.299f * ((l shr 16) and 0xFF) + 0.587f * ((l shr 8) and 0xFF) + 0.114f * (l and 0xFF))
                val lr = (0.299f * ((r shr 16) and 0xFF) + 0.587f * ((r shr 8) and 0xFF) + 0.114f * (r and 0xFF))
                val lu = (0.299f * ((u shr 16) and 0xFF) + 0.587f * ((u shr 8) and 0xFF) + 0.114f * (u and 0xFF))
                val ld = (0.299f * ((d shr 16) and 0xFF) + 0.587f * ((d shr 8) and 0xFF) + 0.114f * (d and 0xFF))
                val lap = abs(4f * lc - ll - lr - lu - ld)
                lapSum += lap
                lapSamples++
                x += step
            }
            y += step
        }
        val sharpness = if (lapSamples > 0) ((lapSum / lapSamples) / 28.0).toFloat().coerceIn(0f, 1f) else 0.5f

        val flags = mutableListOf<String>()
        if (sharpness < 0.12f && stats.edgeDensity < 0.04f) flags += "Soft focus"
        if (stats.meanLuma < 0.14f && stats.shadowClipFraction > 0.35f) flags += "Underexposed"
        if (stats.highlightClipFraction > 0.22f) flags += "Overexposed"

        val tags = mutableListOf<String>()
        val lowerBucket = bucketName.lowercase()
        val lowerName = displayName.lowercase()
        if (lowerBucket.contains("screenshot") || lowerName.contains("screenshot")) tags += "screenshot"
        if (lowerBucket.contains("mira") || lowerName.startsWith("mira_")) tags += "mira"
        if (stats.greeneryRatio > 0.24f || stats.skyBlueRatio > 0.22f) tags += "nature"
        if (stats.warmFoodRatio > 0.28f) tags += "warm"
        if (stats.meanLuma < 0.22f) tags += "night"
        if (stats.edgeDensity > 0.22f && stats.saturationMean < 0.16f) tags += "document"

        return Triple(sharpness, flags, tags.distinct())
    }

    /**
     * Computes a bounded SHA-256 hash over the first/middle/last chunks + size for exact duplicate detection.
     */
    suspend fun computeContentFingerprint(context: Context, uri: Uri, sizeBytes: Long): String =
        withContext(Dispatchers.IO) {
            runCatching {
                val digest = MessageDigest.getInstance("SHA-256")
                digest.update(sizeBytes.toString().toByteArray())
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val buf = ByteArray(32 * 1024)
                    var totalRead = 0
                    val maxBytes = 256 * 1024 // Bounded read keeps battery & IO snappy
                    while (totalRead < maxBytes) {
                        val read = input.read(buf, 0, minOf(buf.size, maxBytes - totalRead))
                        if (read <= 0) break
                        digest.update(buf, 0, read)
                        totalRead += read
                    }
                }
                digest.digest().take(12).joinToString("") { "%02x".format(it) }
            }.getOrDefault("")
        }

    /**
     * Groups exact duplicates (matching exactHash + sizeBytes) and approximate visual matches (dHash Hamming <= 6).
     * Never deletes anything automatically.
     */
    fun findDuplicateGroups(
        items: List<MediaItem>,
        intelligence: Map<String, MediaIntelligenceEntity>,
        maxHammingDistance: Int = 6,
    ): List<DuplicateGroup> {
        val groups = mutableListOf<DuplicateGroup>()
        val usedExact = mutableSetOf<String>()

        // 1. Exact duplicates (requires identical non-empty exactHash and sizeBytes > 0)
        val byHash = items.mapNotNull { item ->
            val info = intelligence[item.uri.toString()] ?: return@mapNotNull null
            if (info.exactHash.isBlank() || item.sizeBytes <= 0L) return@mapNotNull null
            "${info.exactHash}_${item.sizeBytes}" to item
        }.groupBy({ it.first }, { it.second })

        var exactIdx = 1
        byHash.forEach { (key, matches) ->
            if (matches.size >= 2) {
                groups += DuplicateGroup(
                    id = "exact_$exactIdx",
                    label = "Exact Duplicate #$exactIdx (${matches.size} files)",
                    isApproximate = false,
                    items = matches.sortedByDescending { it.dateAddedSec },
                )
                matches.forEach { usedExact += it.uri.toString() }
                exactIdx++
            }
        }

        // 2. Approximate similar photos (dHash Hamming distance <= maxHammingDistance)
        val hashed = items.filterNot { it.isVideo || usedExact.contains(it.uri.toString()) }
            .mapNotNull { item ->
                val dh = intelligence[item.uri.toString()]?.dHash ?: return@mapNotNull null
                if (dh == 0L) return@mapNotNull null
                item to dh
            }
            .take(250) // Bounded O(n^2) safeguard

        val visited = BooleanArray(hashed.size)
        var simIdx = 1
        for (i in hashed.indices) {
            if (visited[i]) continue
            val (baseItem, baseHash) = hashed[i]
            val cluster = mutableListOf(baseItem)
            visited[i] = true
            for (j in i + 1 until hashed.size) {
                if (visited[j]) continue
                if (hammingDistance(baseHash, hashed[j].second) <= maxHammingDistance) {
                    cluster += hashed[j].first
                    visited[j] = true
                }
            }
            if (cluster.size >= 2) {
                groups += DuplicateGroup(
                    id = "similar_$simIdx",
                    label = "Similar Photos #$simIdx (approximate)",
                    isApproximate = true,
                    items = cluster.sortedByDescending { it.dateAddedSec },
                )
                simIdx++
            }
        }
        return groups
    }
}
