package com.example.core

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.location.Location
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

data class ExifMetadata(
    val cameraMake: String? = null,
    val cameraModel: String? = null,
    val iso: String? = null,
    val exposureTime: String? = null,
    val aperture: String? = null,
    val focalLength: String? = null,
    val dateTaken: String? = null,
    val dateDigitized: String? = null,
    val offsetTimeOriginal: String? = null,
    val dimensions: String? = null,
    val flash: String? = null,
    val whiteBalance: String? = null,
    val hasGps: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val altitude: Double? = null,
    val gpsTimestamp: String? = null,
)

data class SavedImageResult(
    val uri: Uri,
    val hasVerifiedTimestamp: Boolean,
    val hasVerifiedGps: Boolean,
    val savedDateTime: String?,
    val savedOffsetTime: String?,
)

object ImageExportHelper {

    fun generateFileName(prefix: String = "MIRA", ext: String = "jpg", timeMillis: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date(timeMillis))
        return "${prefix}_$stamp.$ext"
    }

    /**
     * Normalizes a user-configured relative MediaStore folder (e.g. "DCIM/MIRA").
     * Rejects path traversal segments ("..") and empty/unsafe characters, falling back to "DCIM/MIRA".
     */
    fun normalizeRelativeFolder(raw: String): String {
        val cleaned = raw
            .replace('\\', '/')
            .trim()
            .split('/')
            .map { it.trim() }
            .filter { segment ->
                segment.isNotEmpty() &&
                    segment != "." &&
                    segment != ".." &&
                    segment.none { it == ':' || it == '\u0000' }
            }
        if (cleaned.isEmpty()) return "DCIM/MIRA"
        return cleaned.joinToString("/")
    }

    /**
     * Resolves a public storage directory for legacy Android API 24–28 writes only.
     * On API 29+, callers MUST use MediaStore RELATIVE_PATH instead.
     */
    @Suppress("DEPRECATION")
    fun resolveLegacyPublicDirectory(relativeFolder: String): File {
        val normalized = normalizeRelativeFolder(relativeFolder)
        val parts = normalized.split('/')
        val top = parts.firstOrNull() ?: Environment.DIRECTORY_DCIM
        val baseDir = when (top.uppercase(Locale.US)) {
            "DCIM" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)
            "PICTURES" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            "MOVIES" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            "DOCUMENTS" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            else -> File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), top)
        }
        val subParts = parts.drop(1)
        return subParts.fold(baseDir) { acc, part -> File(acc, part) }
    }

    /** Formats epoch ms into EXIF local datetime (`yyyy:MM:dd HH:mm:ss`) and timezone offset (`±HH:MM`). */
    fun formatExifTimestamp(timeMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): Pair<String, String> {
        val dateFmt = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).apply {
            this.timeZone = timeZone
        }
        val offsetMillis = timeZone.getOffset(timeMillis)
        val sign = if (offsetMillis >= 0) "+" else "-"
        val absMinutes = abs(offsetMillis) / 60_000
        val hours = absMinutes / 60
        val minutes = absMinutes % 60
        val offset = String.format(Locale.US, "%s%02d:%02d", sign, hours, minutes)
        return dateFmt.format(Date(timeMillis)) to offset
    }

    /** Formats EXIF `yyyy:MM:dd HH:mm:ss` + optional offset into separate friendly date and time strings. */
    fun formatDisplayDateTime(exifDate: String?, offsetTime: String? = null): Pair<String?, String?> {
        if (exifDate.isNullOrBlank()) return null to null
        val parsed = runCatching {
            SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(exifDate)
        }.getOrNull() ?: return exifDate to null
        val d = SimpleDateFormat("MMM d, yyyy", Locale.US).format(parsed)
        val tBase = SimpleDateFormat("HH:mm:ss", Locale.US).format(parsed)
        val t = if (!offsetTime.isNullOrBlank()) "$tBase (UTC$offsetTime)" else tBase
        return d to t
    }

    /** Center-crops bitmap to match the target width/height aspect ratio without stretching. */
    fun cropBitmapToAspectRatio(source: Bitmap, targetWidthOverHeight: Float): Bitmap {
        if (targetWidthOverHeight <= 0f || source.width <= 0 || source.height <= 0) return source
        val srcRatio = source.width.toFloat() / source.height.toFloat()
        if (abs(srcRatio - targetWidthOverHeight) < 0.02f) return source

        return if (srcRatio > targetWidthOverHeight) {
            val cropW = (source.height * targetWidthOverHeight).toInt().coerceIn(1, source.width)
            val left = (source.width - cropW) / 2
            Bitmap.createBitmap(source, left, 0, cropW, source.height)
        } else {
            val cropH = (source.width / targetWidthOverHeight).toInt().coerceIn(1, source.height)
            val top = (source.height - cropH) / 2
            Bitmap.createBitmap(source, 0, top, source.width, cropH)
        }
    }

    suspend fun saveBitmapToMediaStore(
        context: Context,
        bitmap: Bitmap,
        format: ImageFormatOption = ImageFormatOption.JPEG,
        quality: Int = 100,
        relativeFolder: String = "DCIM/MIRA",
        filePrefix: String = "MIRA",
        captureTimeMillis: Long = System.currentTimeMillis(),
        captureLocation: Location? = null,
        sourceUriForExif: Uri? = null,
        preserveExif: Boolean = true,
        stripLocation: Boolean = false,
    ): SavedImageResult? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val useFormat = if (format == ImageFormatOption.PNG) {
            Bitmap.CompressFormat.PNG
        } else {
            Bitmap.CompressFormat.JPEG
        }
        val mime = if (useFormat == Bitmap.CompressFormat.PNG) "image/png" else "image/jpeg"
        val ext = if (useFormat == Bitmap.CompressFormat.PNG) "png" else "jpg"
        val displayName = generateFileName(filePrefix, ext, captureTimeMillis)

        val safeFolder = normalizeRelativeFolder(relativeFolder)
        val legacyFile: File? = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val dir = resolveLegacyPublicDirectory(safeFolder)
            if (!dir.exists()) dir.mkdirs()
            File(dir, displayName)
        } else {
            null
        }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(MediaStore.Images.Media.DATE_TAKEN, captureTimeMillis)
            put(MediaStore.Images.Media.DATE_ADDED, captureTimeMillis / 1000L)
            put(MediaStore.Images.Media.DATE_MODIFIED, captureTimeMillis / 1000L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, safeFolder)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            } else if (legacyFile != null) {
                @Suppress("DEPRECATION")
                put(MediaStore.Images.Media.DATA, legacyFile.absolutePath)
            }
        }

        val targetUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext null

        try {
            val wroteOk = if (legacyFile != null) {
                legacyFile.outputStream().use { out ->
                    bitmap.compress(useFormat, quality.coerceIn(50, 100), out)
                }
            } else {
                resolver.openOutputStream(targetUri)?.use { out ->
                    bitmap.compress(useFormat, quality.coerceIn(50, 100), out)
                } ?: false
            }
            if (!wroteOk) {
                legacyFile?.delete()
                resolver.delete(targetUri, null, null)
                return@withContext null
            }

            val (exifDateTime, exifOffset) = formatExifTimestamp(captureTimeMillis)
            var verifiedTimestamp = false
            var verifiedGps = false
            var actualDateTime: String? = null
            var actualOffset: String? = null

            // Write genuine EXIF timestamp + optional GPS directly into the JPEG file
            if (useFormat == Bitmap.CompressFormat.JPEG) {
                runCatching {
                    val applyExif: (ExifInterface) -> Unit = { dstExif ->
                        if (preserveExif && sourceUriForExif != null) {
                            resolver.openInputStream(sourceUriForExif)?.use { srcStream ->
                                val srcExif = ExifInterface(srcStream)
                                copyBasicExif(srcExif, dstExif, includeGps = !stripLocation)
                            }
                        }

                        // Ensure genuine capture timestamps & local timezone offset are always set
                        if (dstExif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL).isNullOrBlank()) {
                            dstExif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, exifDateTime)
                        }
                        if (dstExif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED).isNullOrBlank()) {
                            dstExif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, exifDateTime)
                        }
                        dstExif.setAttribute(ExifInterface.TAG_DATETIME, exifDateTime)
                        dstExif.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, exifOffset)
                        dstExif.setAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED, exifOffset)
                        dstExif.setAttribute(ExifInterface.TAG_OFFSET_TIME, exifOffset)
                        dstExif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                        dstExif.setAttribute(ExifInterface.TAG_SOFTWARE, "MIRA Camera 1.3")

                        if (stripLocation) {
                            clearGpsTags(dstExif)
                        } else if (captureLocation != null) {
                            dstExif.setGpsInfo(captureLocation)
                        }
                        dstExif.saveAttributes()
                    }
                    if (legacyFile != null) {
                        applyExif(ExifInterface(legacyFile.absolutePath))
                    } else {
                        resolver.openFileDescriptor(targetUri, "rw")?.use { pfd ->
                            applyExif(ExifInterface(pfd.fileDescriptor))
                        }
                    }
                }

                // Re-open the actual written file to verify EXIF tags were genuinely persisted
                runCatching {
                    val verifyExif: (ExifInterface) -> Unit = { check ->
                        actualDateTime = check.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                        actualOffset = check.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL)
                        verifiedTimestamp = !actualDateTime.isNullOrBlank()
                        verifiedGps = check.latLong != null
                    }
                    if (legacyFile != null) {
                        verifyExif(ExifInterface(legacyFile.absolutePath))
                    } else {
                        resolver.openInputStream(targetUri)?.use { verifyStream ->
                            verifyExif(ExifInterface(verifyStream))
                        }
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publish = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                if (resolver.update(targetUri, publish, null, null) <= 0) {
                    resolver.delete(targetUri, null, null)
                    return@withContext null
                }
            } else if (legacyFile != null) {
                val sizeUpdate = ContentValues().apply {
                    put(MediaStore.Images.Media.SIZE, legacyFile.length())
                }
                resolver.update(targetUri, sizeUpdate, null, null)
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(legacyFile.absolutePath),
                    arrayOf(mime),
                    null,
                )
            }

            SavedImageResult(
                uri = targetUri,
                hasVerifiedTimestamp = verifiedTimestamp,
                hasVerifiedGps = verifiedGps,
                savedDateTime = actualDateTime,
                savedOffsetTime = actualOffset,
            )
        } catch (ce: CancellationException) {
            runCatching { legacyFile?.delete() }
            runCatching { resolver.delete(targetUri, null, null) }
            throw ce
        } catch (t: Throwable) {
            CrashDiagnostics.recordThrowable("ImageExport", t)
            runCatching { legacyFile?.delete() }
            runCatching { resolver.delete(targetUri, null, null) }
            null
        }
    }

    /**
     * Copies camera-written JPEG bytes straight into MediaStore without decoding or recompressing
     * when the user selected untouched Original (natural_pure) capture with no crop or mirror.
     */
    suspend fun saveRawJpegFileToMediaStore(
        context: Context,
        sourceFile: File,
        relativeFolder: String = "DCIM/MIRA",
        filePrefix: String = "MIRA",
        captureTimeMillis: Long = System.currentTimeMillis(),
        captureLocation: Location? = null,
        preserveExif: Boolean = true,
        stripLocation: Boolean = false,
    ): SavedImageResult? = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return@withContext null
        val resolver = context.contentResolver
        val displayName = generateFileName(filePrefix, "jpg", captureTimeMillis)
        val safeFolder = normalizeRelativeFolder(relativeFolder)
        val legacyFile: File? = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val dir = resolveLegacyPublicDirectory(safeFolder)
            if (!dir.exists()) dir.mkdirs()
            File(dir, displayName)
        } else {
            null
        }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.DATE_TAKEN, captureTimeMillis)
            put(MediaStore.Images.Media.DATE_ADDED, captureTimeMillis / 1000L)
            put(MediaStore.Images.Media.DATE_MODIFIED, captureTimeMillis / 1000L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, safeFolder)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            } else if (legacyFile != null) {
                @Suppress("DEPRECATION")
                put(MediaStore.Images.Media.DATA, legacyFile.absolutePath)
            }
        }
        val targetUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext null
        try {
            if (legacyFile != null) {
                legacyFile.outputStream().use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                }
            } else {
                resolver.openOutputStream(targetUri)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                } ?: run {
                    resolver.delete(targetUri, null, null)
                    return@withContext null
                }
            }

            val (exifDateTime, exifOffset) = formatExifTimestamp(captureTimeMillis)
            var verifiedTimestamp = false
            var verifiedGps = false
            var actualDateTime: String? = null
            var actualOffset: String? = null

            runCatching {
                val applyExif: (ExifInterface) -> Unit = { dstExif ->
                    if (!preserveExif) {
                        clearGpsTags(dstExif)
                    }
                    if (dstExif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL).isNullOrBlank()) {
                        dstExif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, exifDateTime)
                    }
                    if (dstExif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED).isNullOrBlank()) {
                        dstExif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, exifDateTime)
                    }
                    dstExif.setAttribute(ExifInterface.TAG_DATETIME, exifDateTime)
                    dstExif.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, exifOffset)
                    dstExif.setAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED, exifOffset)
                    dstExif.setAttribute(ExifInterface.TAG_OFFSET_TIME, exifOffset)
                    dstExif.setAttribute(ExifInterface.TAG_SOFTWARE, "MIRA Camera 1.3")
                    if (stripLocation) {
                        clearGpsTags(dstExif)
                    } else if (captureLocation != null) {
                        dstExif.setGpsInfo(captureLocation)
                    }
                    dstExif.saveAttributes()
                }
                if (legacyFile != null) {
                    applyExif(ExifInterface(legacyFile.absolutePath))
                } else {
                    resolver.openFileDescriptor(targetUri, "rw")?.use { pfd ->
                        applyExif(ExifInterface(pfd.fileDescriptor))
                    }
                }
            }

            runCatching {
                val verifyExif: (ExifInterface) -> Unit = { check ->
                    actualDateTime = check.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    actualOffset = check.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL)
                    verifiedTimestamp = !actualDateTime.isNullOrBlank()
                    verifiedGps = check.latLong != null
                }
                if (legacyFile != null) {
                    verifyExif(ExifInterface(legacyFile.absolutePath))
                } else {
                    resolver.openInputStream(targetUri)?.use { verifyStream ->
                        verifyExif(ExifInterface(verifyStream))
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publish = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                if (resolver.update(targetUri, publish, null, null) <= 0) {
                    resolver.delete(targetUri, null, null)
                    return@withContext null
                }
            } else if (legacyFile != null) {
                val sizeUpdate = ContentValues().apply {
                    put(MediaStore.Images.Media.SIZE, legacyFile.length())
                }
                resolver.update(targetUri, sizeUpdate, null, null)
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(legacyFile.absolutePath),
                    arrayOf("image/jpeg"),
                    null,
                )
            }

            SavedImageResult(
                uri = targetUri,
                hasVerifiedTimestamp = verifiedTimestamp,
                hasVerifiedGps = verifiedGps,
                savedDateTime = actualDateTime,
                savedOffsetTime = actualOffset,
            )
        } catch (ce: CancellationException) {
            runCatching { legacyFile?.delete() }
            runCatching { resolver.delete(targetUri, null, null) }
            throw ce
        } catch (t: Throwable) {
            CrashDiagnostics.recordThrowable("ImageExportRaw", t)
            runCatching { legacyFile?.delete() }
            runCatching { resolver.delete(targetUri, null, null) }
            null
        }
    }

    suspend fun decodeSampledBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int = 2048,
    ): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val origW = boundsOpts.outWidth
            val origH = boundsOpts.outHeight
            if (origW <= 0 || origH <= 0) return@runCatching null

            var sample = 1
            while ((origW / sample) > maxDimension || (origH / sample) > maxDimension) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@runCatching null

            val rotation = readOrientationDegrees(context, uri)
            if (rotation != 0f) {
                val m = Matrix().apply { postRotate(rotation) }
                val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
                if (rotated !== decoded) decoded.recycle()
                rotated
            } else {
                decoded
            }
        }.getOrNull()
    }

    suspend fun readExifMetadata(context: Context, uri: Uri): ExifMetadata = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream: InputStream ->
                val exif = ExifInterface(stream)
                val w = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
                val h = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
                val exp = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()
                val formattedExp = exp?.let {
                    if (it > 0 && it < 1.0) "1/${(1.0 / it).toInt()}s" else "${String.format(Locale.US, "%.1f", it)}s"
                }
                val latLong = exif.latLong
                val alt = exif.getAltitude(Double.NaN).takeIf { !it.isNaN() }
                val gpsDate = exif.getAttribute(ExifInterface.TAG_GPS_DATESTAMP)
                val gpsTime = exif.getAttribute(ExifInterface.TAG_GPS_TIMESTAMP)
                val gpsStamp = listOfNotNull(gpsDate, gpsTime).joinToString(" ").ifBlank { null }

                ExifMetadata(
                    cameraMake = exif.getAttribute(ExifInterface.TAG_MAKE),
                    cameraModel = exif.getAttribute(ExifInterface.TAG_MODEL),
                    iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                        ?: exif.getAttribute("ISOSpeedRatings"), // Legacy EXIF compatibility; use the modern tag above when present.
                    exposureTime = formattedExp,
                    aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" },
                    focalLength = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0)
                        .takeIf { it > 0 }?.let { "${String.format(Locale.US, "%.1f", it)} mm" },
                    dateTaken = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                        ?: exif.getAttribute(ExifInterface.TAG_DATETIME),
                    dateDigitized = exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED),
                    offsetTimeOriginal = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL),
                    dimensions = if (w > 0 && h > 0) "$w × $h" else null,
                    flash = exif.getAttributeInt(ExifInterface.TAG_FLASH, -1)
                        .takeIf { it >= 0 }?.let { if ((it and 1) == 1) "Fired" else "Off" },
                    whiteBalance = exif.getAttributeInt(ExifInterface.TAG_WHITE_BALANCE, -1)
                        .takeIf { it >= 0 }?.let { if (it == 0) "Auto" else "Manual" },
                    hasGps = latLong != null,
                    latitude = latLong?.getOrNull(0),
                    longitude = latLong?.getOrNull(1),
                    altitude = alt,
                    gpsTimestamp = gpsStamp,
                )
            } ?: ExifMetadata()
        }.getOrDefault(ExifMetadata())
    }

    private fun clearGpsTags(exif: ExifInterface) {
        val gpsTags = listOf(
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE,
            ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_TIMESTAMP,
            ExifInterface.TAG_GPS_DATESTAMP,
            ExifInterface.TAG_GPS_PROCESSING_METHOD,
        )
        gpsTags.forEach { exif.setAttribute(it, null) }
    }

    private fun readOrientationDegrees(context: Context, uri: Uri): Float {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                when (ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)
    }

    private fun copyBasicExif(src: ExifInterface, dst: ExifInterface, includeGps: Boolean) {
        val tags = mutableListOf(
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
            ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
            ExifInterface.TAG_OFFSET_TIME,
            ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_WHITE_BALANCE,
            ExifInterface.TAG_FLASH,
        )
        if (includeGps) {
            tags.addAll(
                listOf(
                    ExifInterface.TAG_GPS_LATITUDE,
                    ExifInterface.TAG_GPS_LATITUDE_REF,
                    ExifInterface.TAG_GPS_LONGITUDE,
                    ExifInterface.TAG_GPS_LONGITUDE_REF,
                    ExifInterface.TAG_GPS_ALTITUDE,
                    ExifInterface.TAG_GPS_ALTITUDE_REF,
                    ExifInterface.TAG_GPS_TIMESTAMP,
                    ExifInterface.TAG_GPS_DATESTAMP,
                )
            )
        }
        tags.forEach { tag ->
            src.getAttribute(tag)?.let { dst.setAttribute(tag, it) }
        }
    }

    fun openLocationInMaps(context: Context, latitude: Double, longitude: Double, label: String = "MIRA Photo"): Boolean {
        val encodedLabel = Uri.encode(label)
        val geoUri = Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude($encodedLabel)")
        val intent = Intent(Intent.ACTION_VIEW, geoUri)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun shareMedia(context: Context, uri: Uri, isVideo: Boolean = false) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = if (isVideo) "video/*" else "image/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share via MIRA Camera"))
    }

    fun shareMultipleMedia(context: Context, uris: List<Uri>, hasVideo: Boolean = false, hasImage: Boolean = true) {
        if (uris.isEmpty()) return
        if (uris.size == 1) {
            shareMedia(context, uris.first(), isVideo = hasVideo && !hasImage)
            return
        }
        val mime = when {
            hasVideo && hasImage -> "*/*"
            hasVideo -> "video/*"
            else -> "image/*"
        }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = mime
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${uris.size} items"))
    }

    fun defaultPicturesRelativePath(): String =
        "${Environment.DIRECTORY_DCIM}/MIRA"

    fun bitmapToJpegBytes(bitmap: Bitmap, quality: Int): ByteArray {
        val bos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 100), bos)
        return bos.toByteArray()
    }
}
