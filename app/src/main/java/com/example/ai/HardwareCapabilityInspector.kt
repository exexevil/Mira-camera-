package com.example.ai

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

enum class DeviceTier(val label: String) {
    LOW_MEMORY("Entry / Low-RAM"),
    BALANCED("Balanced"),
    HIGH_CAPABILITY("High-Memory"),
}

data class HardwareCapabilities(
    val abi: String = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "unknown" },
    val is64Bit: Boolean = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty(),
    val cpuCores: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
    val totalRamMb: Long = 0L,
    val heapBudgetMb: Int = 128,
    val isLowRamDevice: Boolean = false,
    val glesMajorVersion: Int = 2,
    val glesVersionLabel: String = "GLES 2.0",
    val supportsVulkan: Boolean = false,
    val nnapiAvailableNote: String = "OS-managed (no unverified NPU guess)",
    val tier: DeviceTier = DeviceTier.BALANCED,
    val activeBackendLabel: String = "CPU / ML Kit Default",
) {
    val safeTransientBufferBytes: Long
        get() = (heapBudgetMb.toLong() * 1024L * 1024L * 18L / 100L).coerceAtLeast(12L * 1024L * 1024L)
}

/**
 * Honest runtime hardware inspection. Never guesses NPU/GPU performance from SoC marketing names
 * and never claims custom ML Kit GPU/NNAPI delegates unless explicitly wired and verified.
 */
object HardwareCapabilityInspector {

    @Volatile
    private var cached: HardwareCapabilities? = null

    fun inspect(context: Context, forceRefresh: Boolean = false): HardwareCapabilities {
        if (!forceRefresh) cached?.let { return it }
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val totalRamMb = if (memInfo.totalMem > 0L) memInfo.totalMem / (1024L * 1024L) else 0L
        val heapMb = am?.memoryClass ?: ((Runtime.getRuntime().maxMemory() / (1024L * 1024L)).toInt().coerceAtLeast(64))
        val lowRam = am?.isLowRamDevice == true || (totalRamMb in 1L..3200L)

        val glesVersion = am?.deviceConfigurationInfo?.glEsVersion ?: "2.0"
        val glesMajor = glesVersion.substringBefore('.').toIntOrNull() ?: 2
        val supportsVulkan = context.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION)
        val nnapiNote = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ->
                "API ${Build.VERSION.SDK_INT} OS NNAPI present (not claimed for ML Kit default)"
            else -> "Not available below Android 9"
        }

        val tier = classifyTier(totalRamMb = totalRamMb, heapBudgetMb = heapMb, isLowRamDevice = lowRam)
        val caps = HardwareCapabilities(
            abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "unknown" },
            is64Bit = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty(),
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
            totalRamMb = totalRamMb,
            heapBudgetMb = heapMb,
            isLowRamDevice = lowRam,
            glesMajorVersion = glesMajor,
            glesVersionLabel = "GLES $glesVersion",
            supportsVulkan = supportsVulkan,
            nnapiAvailableNote = nnapiNote,
            tier = tier,
            activeBackendLabel = "CPU + Bundled ML Kit Default",
        )
        cached = caps
        return caps
    }

    fun classifyTier(totalRamMb: Long, heapBudgetMb: Int, isLowRamDevice: Boolean): DeviceTier = when {
        isLowRamDevice || (totalRamMb in 1L..3400L) || heapBudgetMb < 192 -> DeviceTier.LOW_MEMORY
        totalRamMb >= 7000L && heapBudgetMb >= 384 -> DeviceTier.HIGH_CAPABILITY
        else -> DeviceTier.BALANCED
    }

    /**
     * Checks whether allocating an ARGB_8888 bitmap / pixel buffer for [width] x [height]
     * stays safely inside the transient budget and currently free Java heap.
     */
    fun canAllocateBuffer(
        width: Int,
        height: Int,
        bytesPerPixel: Int = 4,
        copies: Int = 2,
        safeBudgetBytes: Long,
        availableHeapBytes: Long = estimateAvailableHeapBytes(),
    ): Boolean {
        if (width <= 0 || height <= 0 || bytesPerPixel <= 0 || copies <= 0) return false
        val required = width.toLong() * height.toLong() * bytesPerPixel.toLong() * copies.toLong()
        return required <= safeBudgetBytes && required <= (availableHeapBytes * 65L / 100L)
    }

    fun estimateAvailableHeapBytes(): Long {
        val rt = Runtime.getRuntime()
        val used = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        return (rt.maxMemory() - used).coerceAtLeast(0L)
    }

    fun usedHeapMb(): Int {
        val rt = Runtime.getRuntime()
        return (((rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)) / (1024L * 1024L)).toInt()
    }

    fun maxHeapMb(): Int =
        (Runtime.getRuntime().maxMemory() / (1024L * 1024L)).toInt().coerceAtLeast(1)
}
