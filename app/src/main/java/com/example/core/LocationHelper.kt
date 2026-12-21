package com.example.core

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

enum class LocationAvailabilityStatus(val label: String) {
    OFF("Disabled in settings"),
    PERMISSION_DENIED("Permission not granted"),
    PROVIDERS_DISABLED("Device location is turned off"),
    AVAILABLE_PRECISE("Ready (Precise GPS)"),
    AVAILABLE_APPROX("Ready (Approximate)"),
}

/**
 * Privacy-first, zero-bloat foreground Android LocationManager helper.
 * Never requests background location, never transmits coordinates externally,
 * and rejects stale or wildly inaccurate fixes.
 */
object LocationHelper {

    /** Maximum accepted age of a cached location fix (5 minutes). */
    const val MAX_LOCATION_AGE_MS: Long = 5L * 60L * 1000L

    /** Maximum accepted horizontal uncertainty (500 meters). */
    const val MAX_ACCEPTABLE_ACCURACY_METERS: Float = 500f

    fun inspectStatus(context: Context, settingEnabled: Boolean): LocationAvailabilityStatus {
        if (!settingEnabled) return LocationAvailabilityStatus.OFF
        if (!PermissionsHelper.hasLocationPermission(context)) {
            return LocationAvailabilityStatus.PERMISSION_DENIED
        }
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return LocationAvailabilityStatus.PROVIDERS_DISABLED
        val anyEnabled = isAnyProviderEnabled(manager)
        if (!anyEnabled) return LocationAvailabilityStatus.PROVIDERS_DISABLED
        return if (PermissionsHelper.hasFineLocationPermission(context)) {
            LocationAvailabilityStatus.AVAILABLE_PRECISE
        } else {
            LocationAvailabilityStatus.AVAILABLE_APPROX
        }
    }

    fun isFixFreshAndUsable(
        fixTimeMs: Long,
        nowMs: Long,
        accuracyMeters: Float,
        hasAccuracy: Boolean,
    ): Boolean {
        val ageMs = nowMs - fixTimeMs
        if (ageMs < -60_000L || ageMs > MAX_LOCATION_AGE_MS) return false
        if (hasAccuracy && accuracyMeters > MAX_ACCEPTABLE_ACCURACY_METERS) return false
        return true
    }

    /**
     * Fetches the freshest usable foreground location fix, or returns null cleanly
     * without delaying photo capture. Never invents coordinates.
     */
    @SuppressLint("MissingPermission")
    suspend fun getFreshLocation(context: Context, timeoutMs: Long = 1800L): Location? {
        if (!PermissionsHelper.hasLocationPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val now = System.currentTimeMillis()

        // 1. Check cached last-known fixes first for zero-latency shutter response
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }

        val bestCached = providers.mapNotNull { p ->
            runCatching {
                if (manager.isProviderEnabled(p) || p == LocationManager.PASSIVE_PROVIDER) {
                    manager.getLastKnownLocation(p)
                } else {
                    null
                }
            }.getOrNull()
        }.filter { loc ->
            isFixFreshAndUsable(
                fixTimeMs = loc.time,
                nowMs = now,
                accuracyMeters = loc.accuracy,
                hasAccuracy = loc.hasAccuracy(),
            )
        }.minByOrNull { loc ->
            if (loc.hasAccuracy()) loc.accuracy else MAX_ACCEPTABLE_ACCURACY_METERS
        }

        if (bestCached != null) return bestCached

        // 2. On Android 11+ (API 30+), try a quick single-shot current fix within timeout
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val activeProvider = when {
                PermissionsHelper.hasFineLocationPermission(context) &&
                    runCatching { manager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ->
                    LocationManager.GPS_PROVIDER
                runCatching { manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
                    LocationManager.NETWORK_PROVIDER
                else -> null
            } ?: return null

            return withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    runCatching {
                        manager.getCurrentLocation(
                            activeProvider,
                            signal,
                            ContextCompat.getMainExecutor(context),
                        ) { loc ->
                            val usable = loc?.takeIf {
                                isFixFreshAndUsable(
                                    fixTimeMs = it.time,
                                    nowMs = System.currentTimeMillis(),
                                    accuracyMeters = it.accuracy,
                                    hasAccuracy = it.hasAccuracy(),
                                )
                            }
                            if (cont.isActive) cont.resume(usable)
                        }
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        }
        return null
    }

    private fun isAnyProviderEnabled(manager: LocationManager): Boolean {
        val gps = runCatching { manager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
        val net = runCatching { manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)
        val fused = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { manager.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false)
        } else false
        return gps || net || fused
    }
}
