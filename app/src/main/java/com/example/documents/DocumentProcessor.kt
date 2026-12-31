package com.example.documents

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.core.CrashDiagnostics
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class DocFilter(val id: String, val label: String) {
    ORIGINAL("ORIGINAL", "Original"),
    AUTO_CLEAN("AUTO_CLEAN", "Auto Clean"),
    MAGIC_COLOR("MAGIC_COLOR", "Magic Color"),
    HIGH_CONTRAST_BW("HIGH_CONTRAST_BW", "B&W Crisp"),
    GRAYSCALE("GRAYSCALE", "Grayscale"),
    SHADOW_REMOVE("SHADOW_REMOVE", "De-Shadow"),
    SHARP_TEXT("SHARP_TEXT", "Sharp Text");

    companion object {
        fun fromId(id: String): DocFilter = entries.firstOrNull { it.id == id } ?: MAGIC_COLOR
    }
}

enum class PdfPageSize(val id: String, val label: String, val widthPt: Int, val heightPt: Int) {
    A4("A4", "A4", 595, 842),
    LETTER("LETTER", "Letter", 612, 792),
    FIT("FIT", "Fit Image", 0, 0);

    companion object {
        fun fromId(id: String): PdfPageSize = entries.firstOrNull { it.id == id } ?: A4
    }
}

data class DocPoint(val x: Float, val y: Float)

/** Normalized 4-corner quadrilateral ordered TL, TR, BR, BL in [0f..1f]. */
data class DocQuad(
    val topLeft: DocPoint = DocPoint(0.06f, 0.06f),
    val topRight: DocPoint = DocPoint(0.94f, 0.06f),
    val bottomRight: DocPoint = DocPoint(0.94f, 0.94f),
    val bottomLeft: DocPoint = DocPoint(0.06f, 0.94f),
) {
    fun asList(): List<DocPoint> = listOf(topLeft, topRight, bottomRight, bottomLeft)

    fun area(): Float {
        val pts = asList()
        var sum = 0f
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            sum += (a.x * b.y - b.x * a.y)
        }
        return abs(sum) * 0.5f
    }

    fun isValid(): Boolean {
        val allInBounds = asList().all { it.x in 0f..1f && it.y in 0f..1f }
        return allInBounds && area() in 0.05f..0.99f
    }

    fun isCloseTo(other: DocQuad, tolerance: Float = 0.045f): Boolean {
        val a = asList()
        val b = other.asList()
        return a.indices.all { i -> hypot(a[i].x - b[i].x, a[i].y - b[i].y) <= tolerance }
    }

    companion object {
        val FULL_PAGE = DocQuad(
            topLeft = DocPoint(0f, 0f),
            topRight = DocPoint(1f, 0f),
            bottomRight = DocPoint(1f, 1f),
            bottomLeft = DocPoint(0f, 1f),
        )
    }
}

data class PdfExportResult(
    val uri: Uri,
    val fileName: String,
    val pageCount: Int,
    val sizeBytes: Long,
)

/**
 * 100% offline document imaging, perspective warp, adaptive filter, PDF export/render/merge,
 * and bundled ML Kit Latin OCR processor.
 *
 * NOTE: ML Kit `text-recognition:16.0.1` supports LATIN script offline only.
 * Bengali OCR is NOT bundled and is never falsely claimed.
 */
object DocumentProcessor {

    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    /**
     * Lightweight gradient-based document boundary detector operating on a small bitmap.
     * Falls back cleanly to a gentle inset [DocQuad] when paper contrast is weak.
     */
    fun detectDocumentQuad(bitmap: Bitmap): DocQuad {
        if (bitmap.width < 32 || bitmap.height < 32) return DocQuad()
        val scaleW = 160
        val scaleH = (bitmap.height.toFloat() * scaleW / bitmap.width).roundToInt().coerceIn(64, 240)
        val small = if (bitmap.width > scaleW) {
            Bitmap.createScaledBitmap(bitmap, scaleW, scaleH, true)
        } else {
            bitmap
        }
        val shouldRecycle = small !== bitmap
        return try {
            val w = small.width
            val h = small.height
            val px = IntArray(w * h)
            small.getPixels(px, 0, w, 0, 0, w, h)
            val luma = IntArray(w * h) { i ->
                val c = px[i]
                ((Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000)
            }
            var sum = 0L
            for (v in luma) sum += v
            val mean = (sum / luma.size.coerceAtLeast(1)).toInt()
            val paperThreshold = (mean + 18).coerceIn(115, 215)

            var minX = w
            var minY = h
            var maxX = 0
            var maxY = 0
            var count = 0
            for (y in 2 until h - 2) {
                val rowOff = y * w
                for (x in 2 until w - 2) {
                    if (luma[rowOff + x] >= paperThreshold) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                        count++
                    }
                }
            }
            val coverage = count.toFloat() / (w * h).coerceAtLeast(1)
            if (coverage in 0.16f..0.92f && (maxX - minX) > w * 0.35f && (maxY - minY) > h * 0.35f) {
                val l = (minX.toFloat() / w).coerceIn(0.01f, 0.25f)
                val t = (minY.toFloat() / h).coerceIn(0.01f, 0.25f)
                val r = (maxX.toFloat() / w).coerceIn(0.75f, 0.99f)
                val b = (maxY.toFloat() / h).coerceIn(0.75f, 0.99f)
                val candidate = DocQuad(
                    topLeft = DocPoint(l, t),
                    topRight = DocPoint(r, t),
                    bottomRight = DocPoint(r, b),
                    bottomLeft = DocPoint(l, b),
                )
                if (candidate.isValid()) candidate else DocQuad()
            } else {
                DocQuad()
            }
        } catch (_: Throwable) {
            DocQuad()
        } finally {
            if (shouldRecycle && !small.isRecycled) small.recycle()
        }
    }

    /**
     * Perspective-warps [source] using normalized [quad] corners via `Matrix.setPolyToPoly`.
     */
    fun warpPerspective(source: Bitmap, quad: DocQuad, maxOutputDimension: Int = 2200): Bitmap {
        if (!quad.isValid()) return source.copy(Bitmap.Config.ARGB_8888, false)
        val sw = source.width.toFloat()
        val sh = source.height.toFloat()

        val tlX = quad.topLeft.x * sw
        val tlY = quad.topLeft.y * sh
        val trX = quad.topRight.x * sw
        val trY = quad.topRight.y * sh
        val brX = quad.bottomRight.x * sw
        val brY = quad.bottomRight.y * sh
        val blX = quad.bottomLeft.x * sw
        val blY = quad.bottomLeft.y * sh

        val topW = hypot(trX - tlX, trY - tlY)
        val botW = hypot(brX - blX, brY - blY)
        val leftH = hypot(blX - tlX, blY - tlY)
        val rightH = hypot(brX - trX, brY - trY)

        var outW = max(topW, botW).roundToInt().coerceAtLeast(64)
        var outH = max(leftH, rightH).roundToInt().coerceAtLeast(64)

        val longest = max(outW, outH)
        if (longest > maxOutputDimension && maxOutputDimension > 64) {
            val scale = maxOutputDimension.toFloat() / longest.toFloat()
            outW = (outW * scale).roundToInt().coerceAtLeast(64)
            outH = (outH * scale).roundToInt().coerceAtLeast(64)
        }

        val srcPts = floatArrayOf(tlX, tlY, trX, trY, brX, brY, blX, blY)
        val dstPts = floatArrayOf(0f, 0f, outW.toFloat(), 0f, outW.toFloat(), outH.toFloat(), 0f, outH.toFloat())
        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)
        if (!ok) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return output
    }

    /**
     * Applies one of 7 non-destructive document readability filters while preserving faint ink
     * and handwritten signatures (avoids harsh destructive binary clipping).
     */
    fun applyDocumentFilter(source: Bitmap, filter: DocFilter): Bitmap {
        if (filter == DocFilter.ORIGINAL) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }
        val w = source.width
        val h = source.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        when (filter) {
            DocFilter.GRAYSCALE -> {
                val cm = ColorMatrix().apply { setSaturation(0f) }
                val contrast = ColorMatrix(
                    floatArrayOf(
                        1.15f, 0f, 0f, 0f, -12f,
                        0f, 1.15f, 0f, 0f, -12f,
                        0f, 0f, 1.15f, 0f, -12f,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
                cm.postConcat(contrast)
                val canvas = Canvas(out)
                canvas.drawBitmap(source, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(cm) })
            }
            DocFilter.AUTO_CLEAN, DocFilter.SHADOW_REMOVE -> {
                val pixels = IntArray(w * h)
                source.getPixels(pixels, 0, w, 0, 0, w, h)
                var pHigh = 220
                var sum = 0L
                val step = max(1, (w * h) / 4096)
                var count = 0
                var i = 0
                while (i < pixels.size) {
                    val c = pixels[i]
                    sum += (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
                    count++
                    i += step
                }
                val mean = (sum / count.coerceAtLeast(1)).toFloat().coerceIn(80f, 230f)
                val whiteLift = if (filter == DocFilter.SHADOW_REMOVE) 246f / mean else 236f / mean
                val gain = whiteLift.coerceIn(1.0f, 1.48f)
                val contrast = if (filter == DocFilter.SHADOW_REMOVE) 1.18f else 1.12f
                pHigh = (mean * 1.25f).toInt().coerceIn(170, 248)

                for (idx in pixels.indices) {
                    val c = pixels[idx]
                    val r0 = Color.red(c)
                    val g0 = Color.green(c)
                    val b0 = Color.blue(c)
                    val l = (r0 * 299 + g0 * 587 + b0 * 114) / 1000
                    val softPaperBoost = if (l > pHigh - 36) 1.04f else 1.0f
                    val r = (((r0 * gain * softPaperBoost - 128f) * contrast) + 128f).roundToInt().coerceIn(0, 255)
                    val g = (((g0 * gain * softPaperBoost - 128f) * contrast) + 128f).roundToInt().coerceIn(0, 255)
                    val b = (((b0 * gain * softPaperBoost - 128f) * contrast) + 128f).roundToInt().coerceIn(0, 255)
                    pixels[idx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
                out.setPixels(pixels, 0, w, 0, 0, w, h)
            }
            DocFilter.MAGIC_COLOR -> {
                val cm = ColorMatrix(
                    floatArrayOf(
                        1.26f, 0f, 0f, 0f, -14f,
                        0f, 1.26f, 0f, 0f, -14f,
                        0f, 0f, 1.26f, 0f, -14f,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
                val sat = ColorMatrix().apply { setSaturation(1.18f) }
                cm.postConcat(sat)
                val canvas = Canvas(out)
                canvas.drawBitmap(source, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(cm) })
            }
            DocFilter.HIGH_CONTRAST_BW -> {
                // Soft-shoulder adaptive monochrome: crisp text while keeping faint ink & signatures legible
                val pixels = IntArray(w * h)
                source.getPixels(pixels, 0, w, 0, 0, w, h)
                for (idx in pixels.indices) {
                    val c = pixels[idx]
                    val l = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
                    val v = when {
                        l > 192 -> 255
                        l < 78 -> (l * 0.45f).roundToInt().coerceIn(0, 255)
                        else -> (((l - 78f) / (192f - 78f)) * 255f).roundToInt().coerceIn(0, 255)
                    }
                    pixels[idx] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                }
                out.setPixels(pixels, 0, w, 0, 0, w, h)
            }
            DocFilter.SHARP_TEXT -> {
                val cm = ColorMatrix(
                    floatArrayOf(
                        1.32f, 0f, 0f, 0f, -18f,
                        0f, 1.32f, 0f, 0f, -18f,
                        0f, 0f, 1.32f, 0f, -18f,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
                val canvas = Canvas(out)
                canvas.drawBitmap(source, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(cm) })
            }
            DocFilter.ORIGINAL -> Unit
        }
        return out
    }

    fun rotateBitmap(source: Bitmap, degrees: Float): Bitmap {
        val norm = ((degrees % 360f) + 360f) % 360f
        if (norm < 0.5f) return source.copy(Bitmap.Config.ARGB_8888, false)
        val matrix = Matrix().apply { postRotate(norm) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    /**
     * Runs bundled offline ML Kit Latin OCR (`com.google.mlkit:text-recognition:16.0.1`).
     * Supports Latin script offline only (not Bengali).
     */
    suspend fun runOfflineLatinOcr(bitmap: Bitmap): String = withContext(Dispatchers.Default) {
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            suspendCancellableCoroutine<String> { cont ->
                latinRecognizer.process(image)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result.text.trim())
                    }
                    .addOnFailureListener { err ->
                        CrashDiagnostics.recordThrowable("DocOCR", err)
                        if (cont.isActive) cont.resume("")
                    }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            CrashDiagnostics.recordThrowable("DocOCR", t)
            ""
        }
    }

    /**
     * Exports one or more page bitmaps into a multi-page PDF saved cleanly into MediaStore
     * (`Documents/MIRA` on API 29+, app external Documents dir fallback on API 24–28).
     */
    suspend fun exportPagesToPdf(
        context: Context,
        title: String,
        pages: List<Bitmap>,
        pageSize: PdfPageSize = PdfPageSize.A4,
        folder: String = "Documents/MIRA",
    ): PdfExportResult? = withContext(Dispatchers.IO) {
        if (pages.isEmpty()) return@withContext null
        val safeTitle = title.trim().replace(Regex("[^a-zA-Z0-9._ -]"), "_").ifBlank {
            "MIRA_Doc_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}"
        }
        val fileName = if (safeTitle.endsWith(".pdf", ignoreCase = true)) safeTitle else "$safeTitle.pdf"
        val tempPdf = File(context.cacheDir, "mira_export_${System.currentTimeMillis()}.pdf")
        val pdfDoc = PdfDocument()

        try {
            pages.forEachIndexed { index, bmp ->
                val targetW: Int
                val targetH: Int
                if (pageSize == PdfPageSize.FIT) {
                    targetW = bmp.width.coerceIn(200, 2400)
                    targetH = bmp.height.coerceIn(200, 3200)
                } else {
                    val isLandscape = bmp.width > bmp.height
                    targetW = if (isLandscape) pageSize.heightPt else pageSize.widthPt
                    targetH = if (isLandscape) pageSize.widthPt else pageSize.heightPt
                }
                val pageInfo = PdfDocument.PageInfo.Builder(targetW, targetH, index + 1).create()
                val page = pdfDoc.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                val margin = if (pageSize == PdfPageSize.FIT) 0 else 18
                val availW = (targetW - margin * 2).coerceAtLeast(1)
                val availH = (targetH - margin * 2).coerceAtLeast(1)
                val scale = min(availW.toFloat() / bmp.width, availH.toFloat() / bmp.height)
                val drawW = (bmp.width * scale).roundToInt().coerceAtLeast(1)
                val drawH = (bmp.height * scale).roundToInt().coerceAtLeast(1)
                val left = (targetW - drawW) / 2
                val top = (targetH - drawH) / 2
                val dst = Rect(left, top, left + drawW, top + drawH)
                canvas.drawBitmap(bmp, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                pdfDoc.finishPage(page)
            }

            FileOutputStream(tempPdf).use { out -> pdfDoc.writeTo(out) }
            pdfDoc.close()

            val sizeBytes = tempPdf.length()
            val savedUri = writePdfToStorage(context, tempPdf, fileName, folder) ?: return@withContext null
            PdfExportResult(
                uri = savedUri,
                fileName = fileName,
                pageCount = pages.size,
                sizeBytes = sizeBytes,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            CrashDiagnostics.recordThrowable("PdfExport", t)
            null
        } finally {
            runCatching { pdfDoc.close() }
            tempPdf.delete()
        }
    }

    private fun writePdfToStorage(context: Context, sourcePdf: File, fileName: String, folder: String): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val safeFolder = folder.trim().trimStart('/').ifBlank { "${Environment.DIRECTORY_DOCUMENTS}/MIRA" }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, safeFolder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: return null
            runCatching {
                resolver.openOutputStream(uri)?.use { out ->
                    sourcePdf.inputStream().use { input -> input.copyTo(out) }
                } ?: error("Failed opening PDF stream")
                val publishedRows = resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                    null,
                    null,
                )
                check(publishedRows > 0) { "Failed to publish PDF in MediaStore" }
                uri
            }.onFailure {
                runCatching { resolver.delete(uri, null, null) }
            }.getOrNull()
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "MIRA").apply { mkdirs() }
            val outFile = File(dir, fileName)
            sourcePdf.copyTo(outFile, overwrite = true)
            Uri.fromFile(outFile)
        }
    }

    suspend fun getPdfPageCount(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { it.pageCount }
            } ?: 0
        }.getOrDefault(0)
    }

    suspend fun renderPdfPage(
        context: Context,
        uri: Uri,
        pageIndex: Int,
        maxWidth: Int = 1280,
    ): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex !in 0 until renderer.pageCount) return@use null
                    renderer.openPage(pageIndex).use { page ->
                        val scale = (maxWidth.toFloat() / page.width.coerceAtLeast(1)).coerceIn(0.5f, 3f)
                        val w = (page.width * scale).roundToInt().coerceAtLeast(64)
                        val h = (page.height * scale).roundToInt().coerceAtLeast(64)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }
            }
        }.onFailure {
            CrashDiagnostics.recordThrowable("PdfRender", it)
        }.getOrNull()
    }

    /**
     * Extracts a single PDF page as a high-quality JPEG inside `Pictures/MIRA`.
     */
    suspend fun extractPdfPageToJpeg(
        context: Context,
        uri: Uri,
        pageIndex: Int,
        title: String,
    ): Uri? = withContext(Dispatchers.IO) {
        val rendered = renderPdfPage(context, uri, pageIndex, maxWidth = 1920) ?: return@withContext null
        try {
            val saved = com.example.core.ImageExportHelper.saveBitmapToMediaStore(
                context = context,
                bitmap = rendered,
                quality = 98,
                relativeFolder = "DCIM/MIRA",
                filePrefix = "${title.take(18)}_p${pageIndex + 1}",
            )
            saved?.uri
        } finally {
            if (!rendered.isRecycled) rendered.recycle()
        }
    }

    /**
     * Merges multiple existing PDF URIs into one combined offline PDF.
     */
    suspend fun mergePdfs(
        context: Context,
        uris: List<Uri>,
        mergedTitle: String,
        folder: String = "Documents/MIRA",
    ): PdfExportResult? = withContext(Dispatchers.IO) {
        if (uris.size < 2) return@withContext null
        val bitmaps = mutableListOf<Bitmap>()
        try {
            for (uri in uris) {
                val count = getPdfPageCount(context, uri)
                for (p in 0 until count) {
                    val bmp = renderPdfPage(context, uri, p, maxWidth = 1600)
                    if (bmp != null) bitmaps.add(bmp)
                }
            }
            if (bitmaps.isEmpty()) return@withContext null
            exportPagesToPdf(context, mergedTitle, bitmaps, PdfPageSize.A4, folder)
        } finally {
            bitmaps.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    fun loadBitmapFromPath(path: String, maxDimension: Int = 2200): Bitmap? {
        val file = File(path)
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while ((bounds.outWidth / sample) > maxDimension || (bounds.outHeight / sample) > maxDimension) {
            sample *= 2
        }
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        })
    }
}
