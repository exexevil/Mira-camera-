package com.example.ai

import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import com.example.core.CrashDiagnostics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AIPerformanceMode(val label: String) {
    AUTO("Auto (Adaptive)"),
    QUALITY("Full Quality"),
    BALANCED("Balanced"),
    BATTERY_SAVER("Battery Saver"),
}

enum class ThermalStateLabel(val label: String) {
    NORMAL("Cool"),
    LIGHT("Warm"),
    MODERATE("Moderate"),
    SEVERE("Hot — Throttling"),
    UNKNOWN("Unavailable"),
}

enum class AdaptiveQualityProfile(
    val label: String,
    val inferenceMaxDim: Int,
    val guidedRadius: Int,
    val allowFullResAiPass: Boolean,
    val allowPostCaptureBlur: Boolean,
    val useStripFallbackAlways: Boolean,
) {
    FULL("Full Resolution", 560, 8, true, true, false),
    BALANCED("Balanced", 448, 6, true, true, false),
    THERMAL_GUARD("Thermal Guard", 360, 4, true, true, true),
    LOW_MEMORY("Low-Memory Strip", 320, 4, true, false, true),
}

data class RuntimeHealthSnapshot(
    val thermalState: ThermalStateLabel = ThermalStateLabel.UNKNOWN,
    /**
     * Official Android PowerManager.getThermalHeadroom semantics:
     * 0.0 = cool / no throttling, 1.0 = severe throttling threshold, NaN = unavailable.
     */
    val thermalHeadroom: Float = Float.NaN,
    val isBatterySaver: Boolean = false,
    val memoryPressureLevel: Int = 0,
    val lastTrimLabel: String = "None",
    val activeProfile: AdaptiveQualityProfile = AdaptiveQualityProfile.BALANCED,
    val performanceMode: AIPerformanceMode = AIPerformanceMode.AUTO,
)

/**
 * Monitors Android thermal status (API 29+), rate-limited thermal headroom (API 30+ >= 3.5s),
 * Battery Saver state, and ComponentCallbacks2 memory pressure.
 */
object ThermalAndMemoryMonitor {
    private const val HEADROOM_MIN_INTERVAL_MS = 3500L

    private val _snapshot = MutableStateFlow(RuntimeHealthSnapshot())
    val snapshot: StateFlow<RuntimeHealthSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var initialized = false

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var lastHeadroomPollMs = 0L

    @Volatile
    private var deviceTier: DeviceTier = DeviceTier.BALANCED

    private val powerSaveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val pm = context?.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            updateState(isBatterySaver = pm.isPowerSaveMode)
        }
    }

    fun initialize(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val app = context.applicationContext
            appContext = app
            deviceTier = HardwareCapabilityInspector.inspect(app).tier

            val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null) {
                val batterySaver = pm.isPowerSaveMode
                val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    mapThermalStatus(pm.currentThermalStatus)
                } else {
                    ThermalStateLabel.UNKNOWN
                }
                updateState(thermalState = thermal, isBatterySaver = batterySaver)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    runCatching {
                        pm.addThermalStatusListener(app.mainExecutor) { status ->
                            updateState(thermalState = mapThermalStatus(status))
                        }
                    }
                }
            }

            runCatching {
                val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    app.registerReceiver(powerSaveReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    @Suppress("DEPRECATION")
                    app.registerReceiver(powerSaveReceiver, filter)
                }
            }

            pollThermalHeadroomIfDue(force = true)
            initialized = true
        }
    }

    fun setUserPerformanceMode(mode: AIPerformanceMode) {
        updateState(performanceMode = mode)
    }

    /**
     * Rate-limited wrapper around PowerManager.getThermalHeadroom(10) on API 30+.
     * Never calls faster than once every 3.5 seconds so the OS never returns NaN due to spam.
     */
    fun pollThermalHeadroomIfDue(force: Boolean = false): Float {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return Float.NaN
        val now = SystemClock.elapsedRealtime()
        if (!force && (now - lastHeadroomPollMs) < HEADROOM_MIN_INTERVAL_MS) {
            return _snapshot.value.thermalHeadroom
        }
        val pm = appContext?.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return Float.NaN
        lastHeadroomPollMs = now
        val headroom = runCatching { pm.getThermalHeadroom(10) }.getOrDefault(Float.NaN)
        if (!headroom.isNaN()) {
            updateState(thermalHeadroom = headroom)
        }
        return headroom
    }

    fun onTrimMemory(level: Int) {
        val label = resolveTrimMemoryLabel(level)
        CrashDiagnostics.record("Memory", "onTrimMemory=$label")
        updateState(memoryPressureLevel = level, lastTrimLabel = label)
    }

    /**
     * Trim levels use two separate numeric bands: running-process pressure (5/10/15)
     * and background/cache pressure (20/40/60/80). Check the higher background
     * band first so those callbacks are never mistaken for foreground pressure.
     */
    @Suppress("DEPRECATION")
    internal fun resolveTrimMemoryLabel(level: Int): String = when {
        level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> "COMPLETE"
        level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE -> "MODERATE"
        level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> "BACKGROUND"
        level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> "UI_HIDDEN"
        level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> "RUNNING_CRITICAL"
        level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> "RUNNING_LOW"
        level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> "RUNNING_MODERATE"
        else -> "UNKNOWN ($level)"
    }

    /** Clears stale foreground pressure after returning from the background. */
    fun onAppForeground() {
        updateState(memoryPressureLevel = 0)
        pollThermalHeadroomIfDue()
    }

    /**
     * Pure profile resolver so thermal and memory downgrade logic is directly unit-testable.
     */
    @Suppress("DEPRECATION")
    fun resolveProfile(
        mode: AIPerformanceMode,
        tier: DeviceTier,
        thermalState: ThermalStateLabel,
        thermalHeadroom: Float,
        isBatterySaver: Boolean,
        memoryPressureLevel: Int,
    ): AdaptiveQualityProfile {
        // Only the two foreground running-process pressure callbacks should
        // activate the expensive LOW_MEMORY safeguards. Background/cache trim
        // callbacks (20/40/60/80) must not be treated as active inference pressure.
        val severeMemory =
            memoryPressureLevel == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                memoryPressureLevel == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        val severeThermal = thermalState == ThermalStateLabel.SEVERE ||
            (!thermalHeadroom.isNaN() && thermalHeadroom >= 0.95f)
        val moderateThermal = thermalState == ThermalStateLabel.MODERATE ||
            (!thermalHeadroom.isNaN() && thermalHeadroom >= 0.85f)

        if (severeMemory || tier == DeviceTier.LOW_MEMORY) {
            return AdaptiveQualityProfile.LOW_MEMORY
        }
        if (severeThermal || (isBatterySaver && mode != AIPerformanceMode.QUALITY)) {
            return AdaptiveQualityProfile.THERMAL_GUARD
        }
        return when (mode) {
            AIPerformanceMode.BATTERY_SAVER -> AdaptiveQualityProfile.THERMAL_GUARD
            AIPerformanceMode.QUALITY -> if (moderateThermal) AdaptiveQualityProfile.BALANCED else AdaptiveQualityProfile.FULL
            AIPerformanceMode.BALANCED -> if (moderateThermal) AdaptiveQualityProfile.THERMAL_GUARD else AdaptiveQualityProfile.BALANCED
            AIPerformanceMode.AUTO -> when {
                moderateThermal -> AdaptiveQualityProfile.THERMAL_GUARD
                tier == DeviceTier.HIGH_CAPABILITY -> AdaptiveQualityProfile.FULL
                else -> AdaptiveQualityProfile.BALANCED
            }
        }
    }

    private fun updateState(
        thermalState: ThermalStateLabel? = null,
        thermalHeadroom: Float? = null,
        isBatterySaver: Boolean? = null,
        memoryPressureLevel: Int? = null,
        lastTrimLabel: String? = null,
        performanceMode: AIPerformanceMode? = null,
    ) {
        _snapshot.update { prev ->
            val nextThermal = thermalState ?: prev.thermalState
            val nextHeadroom = thermalHeadroom ?: prev.thermalHeadroom
            val nextBattery = isBatterySaver ?: prev.isBatterySaver
            val nextMem = memoryPressureLevel ?: prev.memoryPressureLevel
            val nextTrim = lastTrimLabel ?: prev.lastTrimLabel
            val nextMode = performanceMode ?: prev.performanceMode
            prev.copy(
                thermalState = nextThermal,
                thermalHeadroom = nextHeadroom,
                isBatterySaver = nextBattery,
                memoryPressureLevel = nextMem,
                lastTrimLabel = nextTrim,
                performanceMode = nextMode,
                activeProfile = resolveProfile(
                    mode = nextMode,
                    tier = deviceTier,
                    thermalState = nextThermal,
                    thermalHeadroom = nextHeadroom,
                    isBatterySaver = nextBattery,
                    memoryPressureLevel = nextMem,
                ),
            )
        }
    }

    private fun mapThermalStatus(status: Int): ThermalStateLabel {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return ThermalStateLabel.UNKNOWN
        return when (status) {
            PowerManager.THERMAL_STATUS_NONE -> ThermalStateLabel.NORMAL
            PowerManager.THERMAL_STATUS_LIGHT -> ThermalStateLabel.LIGHT
            PowerManager.THERMAL_STATUS_MODERATE -> ThermalStateLabel.MODERATE
            PowerManager.THERMAL_STATUS_SEVERE,
            PowerManager.THERMAL_STATUS_CRITICAL,
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN,
            -> ThermalStateLabel.SEVERE
            else -> ThermalStateLabel.UNKNOWN
        }
    }
}
