package com.example.photos

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Manages least-privilege OAuth 2.0 authorization for Google Photos Direct Upload using
 * Play Services AuthorizationClient.
 *
 * Security invariants:
 * - Requests ONLY `https://www.googleapis.com/auth/photoslibrary.appendonly`.
 * - Keeps short-lived access tokens strictly in memory — NEVER stored in Room, DataStore, or logs.
 * - Requires NO client secret inside the APK (OAuth client is bound to package name + SHA-1 in Cloud Console).
 */
class GooglePhotosAuthManager {

    @Volatile
    private var inMemoryToken: String? = null

    private val photosScope = Scope(GooglePhotosConstants.APPEND_ONLY_SCOPE)

    private fun buildRequest(): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(listOf(photosScope))
            .build()

    fun isPlayServicesAvailable(context: Context): Boolean {
        val status = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
        }.getOrDefault(ConnectionResult.SERVICE_MISSING)
        return status == ConnectionResult.SUCCESS
    }

    /**
     * Initiates interactive authorization (used from Settings / Gallery / Viewer).
     * Returns [GooglePhotosAuthOutcome.NeedsResolution] when the user must approve consent.
     */
    suspend fun authorize(context: Context): GooglePhotosAuthOutcome {
        if (!isPlayServicesAvailable(context)) {
            return GooglePhotosAuthOutcome.SetupRequired(
                "Google Play Services is unavailable on this device. Native folder backup still works."
            )
        }
        return requestAuthorization(context)
    }

    /**
     * Attempts silent token retrieval for background WorkManager runs.
     * Returns [GooglePhotosAuthOutcome.NeedsResolution] or [GooglePhotosAuthOutcome.SetupRequired]
     * without launching UI if user consent or Cloud Console setup is missing.
     */
    suspend fun getSilentAccessToken(context: Context): GooglePhotosAuthOutcome {
        inMemoryToken?.takeIf { it.isNotBlank() }?.let { cached ->
            return GooglePhotosAuthOutcome.Authorized(cached)
        }
        if (!isPlayServicesAvailable(context)) {
            return GooglePhotosAuthOutcome.SetupRequired(
                "Google Play Services unavailable for background upload."
            )
        }
        return requestAuthorization(context)
    }

    private suspend fun requestAuthorization(context: Context): GooglePhotosAuthOutcome =
        suspendCancellableCoroutine { cont ->
            val client = Identity.getAuthorizationClient(context)
            client.authorize(buildRequest())
                .addOnSuccessListener { result ->
                    if (!cont.isActive) return@addOnSuccessListener
                    cont.resume(mapAuthorizationResult(result))
                }
                .addOnFailureListener { error ->
                    if (!cont.isActive) return@addOnFailureListener
                    cont.resume(mapAuthThrowable(error))
                }
        }

    fun handleResolutionResult(context: Context, resultData: Intent?): GooglePhotosAuthOutcome {
        if (resultData == null) return GooglePhotosAuthOutcome.Cancelled
        return try {
            val result = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(resultData)
            mapAuthorizationResult(result)
        } catch (t: Throwable) {
            mapAuthThrowable(t)
        }
    }

    private fun mapAuthorizationResult(result: AuthorizationResult): GooglePhotosAuthOutcome {
        if (result.hasResolution()) {
            val intentSender = result.pendingIntent?.intentSender
                ?: return GooglePhotosAuthOutcome.Error("Authorization required, but consent intent was missing.")
            return GooglePhotosAuthOutcome.NeedsResolution(intentSender)
        }
        val token = result.accessToken
        if (!token.isNullOrBlank()) {
            inMemoryToken = token
            return GooglePhotosAuthOutcome.Authorized(token)
        }
        return GooglePhotosAuthOutcome.SetupRequired(
            "No access token returned. Verify Google Photos API and Android OAuth client setup."
        )
    }

    private fun mapAuthThrowable(error: Throwable): GooglePhotosAuthOutcome {
        if (error is ApiException) {
            return when (error.statusCode) {
                CommonStatusCodes.DEVELOPER_ERROR -> GooglePhotosAuthOutcome.SetupRequired(
                    "Requires Google Photos API setup: register this package name and signing SHA-1 in Google Cloud Console."
                )
                CommonStatusCodes.CANCELED -> GooglePhotosAuthOutcome.Cancelled
                CommonStatusCodes.NETWORK_ERROR -> GooglePhotosAuthOutcome.Error(
                    "Network error while contacting Google authorization."
                )
                CommonStatusCodes.API_NOT_CONNECTED,
                CommonStatusCodes.SERVICE_DISABLED,
                CommonStatusCodes.SERVICE_VERSION_UPDATE_REQUIRED,
                -> GooglePhotosAuthOutcome.SetupRequired(
                    "Google Play Services authorization is unavailable on this device."
                )
                else -> {
                    val raw = error.message.orEmpty()
                    if (raw.contains("10") || raw.contains("DEVELOPER_ERROR", ignoreCase = true) ||
                        raw.contains("unregistered", ignoreCase = true)
                    ) {
                        GooglePhotosAuthOutcome.SetupRequired(
                            "Requires Google Photos API setup in Google Cloud Console."
                        )
                    } else {
                        GooglePhotosAuthOutcome.Error("Authorization failed (code ${error.statusCode}).")
                    }
                }
            }
        }
        return GooglePhotosAuthOutcome.Error(
            error.message?.takeIf { it.isNotBlank() } ?: "Authorization failed."
        )
    }

    /** Clears both the in-memory token and Play Services cached token (e.g., on HTTP 401). */
    suspend fun clearCachedToken(context: Context, token: String?) {
        val target = token ?: inMemoryToken
        inMemoryToken = null
        if (target.isNullOrBlank()) return
        suspendCancellableCoroutine { cont ->
            runCatching {
                Identity.getAuthorizationClient(context)
                    .clearToken(ClearTokenRequest.builder().setToken(target).build())
                    .addOnCompleteListener {
                        if (cont.isActive) cont.resume(Unit)
                    }
            }.onFailure {
                if (cont.isActive) cont.resume(Unit)
            }
        }
    }

    /**
     * Revokes the granted Google Photos appendonly scope and clears the in-memory token.
     * Note: Play Services revokeAccess revokes scopes granted to this app on the account.
     */
    suspend fun revokeAccess(context: Context): Result<Unit> {
        inMemoryToken = null
        if (!isPlayServicesAvailable(context)) {
            return Result.success(Unit)
        }
        return suspendCancellableCoroutine { cont ->
            val request = RevokeAccessRequest.builder()
                .setScopes(listOf(photosScope))
                .build()
            Identity.getAuthorizationClient(context)
                .revokeAccess(request)
                .addOnSuccessListener {
                    if (cont.isActive) cont.resume(Result.success(Unit))
                }
                .addOnFailureListener { error ->
                    if (cont.isActive) cont.resume(Result.failure(error))
                }
        }
    }
}
