package com.example.core

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExifMetadata(
    val cameraMake: String? = null,
    val cameraModel: String? = null,
    val iso: String? = null,
    val exposureTime: String? = null,
    val aperture: String? = null,
    val focalLength: String? = null,
    val dateTaken: String? = null,
    val dimensions: String? = null,
    val flash: String? = null,
    val whiteBalance: String? = null,
    val hasGps: Boolean = false,
)

object ImageExportHelper {

    fun generateFileName(prefix: String = "MIRA", ext: String = "jpg"): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        return "${prefix}_$stamp.$ext"
    }

    suspend fun saveBitmapToMediaStore(
        context: Context,
        bitmap: Bitmap,
        format: ImageFormatOption = ImageFormatOption.JPEG,
        quality: Int = 92,
        relativeFolder: String = "DCIM/MIRA",
        filePrefix: String = "MIRA",
        sourceUriForExif: Uri? = null,
        preserveExif: Boolean = true,
        stripLocation: Boolean = false,
    ): Uri? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val useFormat = if (format == ImageFormatOption.PNG) {
            Bitmap.CompressFormat.PNG
        } else {
            Bitmap.CompressFormat.JPEG
        }
        val mime = if (useFormat == Bitmap.CompressFormat.PNG) "image/png" else "image/jpeg"
        val ext = if (useFormat == Bitmap.CompressFormat.PNG) "png" else "jpg"
        val displayName = generateFileName(filePrefix, ext)

        val safeFolder = relativeFolder.trim().trimStart('/').ifBlank { "DCIM/MIRA" }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, safeFolder)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val targetUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext null

        try {
            resolver.openOutputStream(targetUri)?.use { out ->
                bitmap.compress(useFormat, quality.coerceIn(50, 100), out)
            } ?: run {
                resolver.delete(targetUri, null, null)
                return@withContext null
            }

            // Copy or strip EXIF tags for JPEG outputs
            if (useFormat == Bitmap.CompressFormat.JPEG && (preserveExif || stripLocation)) {
                runCatching {
                    resolver.openFileDescriptor(targetUri, "rw")?.use { pfd ->
                        val dstExif = ExifInterface(pfd.fileDescriptor)
                        if (preserveExif && sourceUriForExif != null) {
                            resolver.openInputStream(sourceUriForExif)?.use { srcStream ->
                                val srcExif = ExifInterface(srcStream)
                                copyBasicExif(srcExif, dstExif, includeGps = !stripLocation)
                            }
                        } else if (stripLocation) {
                            dstExif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, null)
                            dstExif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, null)
                            dstExif.setAttribute(ExifInterface.TAG_GPS_ALTITUDE, null)
                        }
                        dstExif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                        dstExif.setAttribute(ExifInterface.TAG_SOFTWARE, "MIRA Camera 1.0")
                        dstExif.saveAttributes()
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publish = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(targetUri, publish, null, null)
            }
            targetUri
        } catch (_: Throwable) {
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
                ExifMetadata(
                    cameraMake = exif.getAttribute(ExifInterface.TAG_MAKE),
                    cameraModel = exif.getAttribute(ExifInterface.TAG_MODEL),
                    iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                        ?: exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS),
                    exposureTime = formattedExp,
                    aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" },
                    focalLength = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0)
                        .takeIf { it > 0 }?.let { "${String.format(Locale.US, "%.1f", it)} mm" },
                    dateTaken = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                        ?: exif.getAttribute(ExifInterface.TAG_DATETIME),
                    dimensions = if (w > 0 && h > 0) "$w × $h" else null,
                    flash = exif.getAttributeInt(ExifInterface.TAG_FLASH, -1)
                        .takeIf { it >= 0 }?.let { if ((it and 1) == 1) "Fired" else "Off" },
                    whiteBalance = exif.getAttributeInt(ExifInterface.TAG_WHITE_BALANCE, -1)
                        .takeIf { it >= 0 }?.let { if (it == 0) "Auto" else "Manual" },
                    hasGps = latLong != null,
                )
            } ?: ExifMetadata()
        }.getOrDefault(ExifMetadata())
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
                )
            )
        }
        tags.forEach { tag ->
            src.getAttribute(tag)?.let { dst.setAttribute(tag, it) }
        }
    }

    fun shareMedia(context: Context, uri: Uri, isVideo: Boolean = false) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = if (isVideo) "video/*" else "image/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share via MIRA Camera"))
    }

    fun defaultPicturesRelativePath(): String =
        "${Environment.DIRECTORY_DCIM}/MIRA"

    fun bitmapToJpegBytes(bitmap: Bitmap, quality: Int): ByteArray {
        val bos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 100), bos)
        return bos.toByteArray()
    }
}
