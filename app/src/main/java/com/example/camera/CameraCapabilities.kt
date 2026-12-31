package com.example.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.util.Range
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.video.DynamicRange
import androidx.camera.video.Quality
import androidx.camera.video.Recorder

enum class ShootingMode(val label: String) {
    PHOTO("Photo"),
    VIDEO("Video"),
    PORTRAIT("Portrait"),
    NIGHT("Night"),
    HDR("HDR"),
    PRO("Pro"),
}

enum class FlashModeOption(val label: String) {
    OFF("Off"),
    AUTO("Auto"),
    ON("On"),
    TORCH("Torch"),
}

enum class WhiteBalancePreset(val label: String, val awbMode: Int) {
    AUTO("AWB", CameraCharacteristics.CONTROL_AWB_MODE_AUTO),
    DAYLIGHT("Day", CameraCharacteristics.CONTROL_AWB_MODE_DAYLIGHT),
    CLOUDY("Cloudy", CameraCharacteristics.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT),
    TUNGSTEN("Warm", CameraCharacteristics.CONTROL_AWB_MODE_INCANDESCENT),
    FLUORESCENT("Fluor", CameraCharacteristics.CONTROL_AWB_MODE_FLUORESCENT),
    SHADE("Shade", CameraCharacteristics.CONTROL_AWB_MODE_SHADE),
}

data class CameraCapabilities(
    val cameraId: String = "",
    val hasFlash: Boolean = false,
    val supportsManualSensor: Boolean = false,
    val isoRange: Range<Int>? = null,
    val exposureTimeRangeNs: Range<Long>? = null,
    val supportsManualFocus: Boolean = false,
    val minFocusDistance: Float = 0f,
    val evRange: Range<Int>? = null,
    val evStep: Float = 0.33f,
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 1f,
    val nativeSensorAspectMajor: Float = 4f / 3f,
    val availableWbModes: List<WhiteBalancePreset> = listOf(WhiteBalancePreset.AUTO),
    val supportsRaw: Boolean = false,
    val supportsHeif: Boolean = false,
    val supportsVideoStabilization: Boolean = false,
    val supportedVideoQualities: List<String> = listOf("HD", "FHD"),
    val supportsPortraitExtension: Boolean = false,
    val supportsNightExtension: Boolean = false,
    val supportsHdrExtension: Boolean = false,
    val hardwareLevelLabel: String = "STANDARD",
    val maxStillResolutionLabel: String = "Unknown",
    val maxStillMegapixels: Float = 0f,
    val focalLengthsMm: List<Float> = emptyList(),
    val physicalCameraCount: Int = 1,
)

@OptIn(ExperimentalCamera2Interop::class)
object CameraCapabilityInspector {

    fun inspect(
        context: Context,
        cameraInfo: CameraInfo,
        cameraSelector: CameraSelector,
        extensionsManager: ExtensionsManager?,
    ): CameraCapabilities {
        val c2Info = runCatching { Camera2CameraInfo.from(cameraInfo) }.getOrNull()
        val cameraId = c2Info?.cameraId.orEmpty()
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        val chars = runCatching {
            if (cameraId.isNotEmpty()) manager?.getCameraCharacteristics(cameraId) else null
        }.getOrNull()

        val capabilities = chars?.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            ?: IntArray(0)
        val hasManualSensor = capabilities.contains(
            CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR
        )
        val hasRaw = capabilities.contains(
            CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW
        )

        val isoRange = chars?.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val expRange = chars?.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val minFocusDist = chars?.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val afModes = chars?.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: IntArray(0)
        val supportsManualFocus = minFocusDist > 0f && afModes.contains(CameraCharacteristics.CONTROL_AF_MODE_OFF)

        val awbModes = chars?.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES) ?: intArrayOf(1)
        val wbPresets = WhiteBalancePreset.entries.filter { awbModes.contains(it.awbMode) }
            .ifEmpty { listOf(WhiteBalancePreset.AUTO) }

        val stabModes = chars?.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
            ?: IntArray(0)
        val supportsVideoStab = stabModes.any {
            it != CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_OFF
        }

        // Compute native full-sensor stream aspect ratio (major / minor >= 1)
        val activeArray = chars?.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
        val nativeAspectMajor = if (activeArray != null && activeArray.width() > 0 && activeArray.height() > 0) {
            val w = activeArray.width().toFloat()
            val h = activeArray.height().toFloat()
            maxOf(w / h, h / w)
        } else {
            4f / 3f
        }

        val zoomState = cameraInfo.zoomState.value
        val expState = cameraInfo.exposureState
        val evRange = if (expState.isExposureCompensationSupported) expState.exposureCompensationRange else null
        val evStep = if (expState.isExposureCompensationSupported) expState.exposureCompensationStep.toFloat() else 0.33f

        val hwLevel = when (chars?.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL 3"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
            else -> "LEGACY"
        }

        val supportedQualities = runCatching {
            Recorder.getVideoCapabilities(cameraInfo).getSupportedQualities(DynamicRange.SDR).mapNotNull { q ->
                when (q) {
                    Quality.UHD -> "UHD 4K"
                    Quality.FHD -> "FHD"
                    Quality.HD -> "HD"
                    Quality.SD -> "SD"
                    else -> null
                }
            }.distinct()
        }.getOrDefault(emptyList()).ifEmpty { listOf("HD", "FHD") }

        val supportsHeif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val map = chars?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                map?.outputFormats?.contains(android.graphics.ImageFormat.HEIC) == true
            }.getOrDefault(false)
        } else {
            false
        }

        val portraitExt = runCatching {
            extensionsManager?.isExtensionAvailable(cameraSelector, ExtensionMode.BOKEH) == true
        }.getOrDefault(false)
        val nightExt = runCatching {
            extensionsManager?.isExtensionAvailable(cameraSelector, ExtensionMode.NIGHT) == true
        }.getOrDefault(false)
        val hdrExt = runCatching {
            extensionsManager?.isExtensionAvailable(cameraSelector, ExtensionMode.HDR) == true
        }.getOrDefault(false)

        val maxStillSize = runCatching {
            val map = chars?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            map?.getOutputSizes(android.graphics.ImageFormat.JPEG)
                ?.maxByOrNull { it.width.toLong() * it.height.toLong() }
        }.getOrNull()
        val maxStillMp = maxStillSize?.let { (it.width.toLong() * it.height.toLong()) / 1_000_000f } ?: 0f
        val maxStillLabel = maxStillSize?.let { "${it.width}×${it.height}" } ?: "Unknown"
        val focalLengths = chars?.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.toList().orEmpty()
        val physicalCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { chars?.physicalCameraIds?.size ?: 0 }.getOrDefault(0).coerceAtLeast(1)
        } else {
            1
        }

        return CameraCapabilities(
            cameraId = cameraId,
            hasFlash = cameraInfo.hasFlashUnit(),
            supportsManualSensor = hasManualSensor && isoRange != null && expRange != null,
            isoRange = isoRange,
            exposureTimeRangeNs = expRange,
            supportsManualFocus = supportsManualFocus,
            minFocusDistance = minFocusDist,
            evRange = evRange,
            evStep = evStep,
            minZoomRatio = zoomState?.minZoomRatio ?: 1f,
            maxZoomRatio = zoomState?.maxZoomRatio ?: 1f,
            nativeSensorAspectMajor = nativeAspectMajor,
            availableWbModes = wbPresets,
            supportsRaw = hasRaw,
            supportsHeif = supportsHeif,
            supportsVideoStabilization = supportsVideoStab,
            supportedVideoQualities = supportedQualities,
            supportsPortraitExtension = portraitExt,
            supportsNightExtension = nightExt,
            supportsHdrExtension = hdrExt,
            hardwareLevelLabel = hwLevel,
            maxStillResolutionLabel = maxStillLabel,
            maxStillMegapixels = maxStillMp,
            focalLengthsMm = focalLengths,
            physicalCameraCount = physicalCount,
        )
    }

    fun qualityFromLabel(label: String): Quality = when (label) {
        "UHD 4K" -> Quality.UHD
        "FHD" -> Quality.FHD
        "HD" -> Quality.HD
        "SD" -> Quality.SD
        else -> Quality.FHD
    }

    fun formatShutterSpeed(ns: Long): String {
        if (ns <= 0L) return "AUTO"
        val sec = ns / 1_000_000_000.0
        return if (sec >= 0.5) {
            String.format(java.util.Locale.US, "%.1fs", sec)
        } else {
            val denom = (1.0 / sec).toInt().coerceAtLeast(1)
            "1/${denom}"
        }
    }
}
