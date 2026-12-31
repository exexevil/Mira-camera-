package com.example.photos

import android.accounts.AccountManager
import android.accounts.AccountManagerCallback
import android.accounts.AccountManagerFuture
import android.accounts.AuthenticatorException
import android.accounts.OperationCanceledException
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Obtains least-privilege Google Photos upload tokens through Morphe MicroG's
 * Android AccountManager authenticator. No Google Play Services SDK is required.
 *
 * Access tokens remain in memory only. They are never written to Room, DataStore or logs.
 */
class GooglePhotosAuthManager {

    @Volatile
    private var inMemoryToken: String? = null

    @Volatile
    private var inMemoryAccountType: String? = null

    private val revokeClient by lazy {
        OkHttpClient.Builder()
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private data class Provider(
        val packageName: String,
        val accountType: String,
    )

    private val providers = listOf(
        Provider(
            GooglePhotosConstants.MORPHE_MICROG_PACKAGE,
            GooglePhotosConstants.MORPHE_MICROG_ACCOUNT_TYPE,
        ),
        Provider(
            GooglePhotosConstants.LEGACY_MORPHE_MICROG_PACKAGE,
            GooglePhotosConstants.LEGACY_MORPHE_MICROG_ACCOUNT_TYPE,
        ),
    )

    fun isMorpheMicroGAvailable(context: Context): Boolean =
        installedProvider(context) != null

    private fun installedProvider(context: Context): Provider? =
        providers.firstOrNull { provider ->
            isPackageInstalled(context, provider.packageName)
        }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
        }.isSuccess

    /**
     * Starts an interactive account/token request from the foreground Settings screen.
     * AccountManager delegates account selection and consent UI to Morphe MicroG.
     */
    suspend fun authorize(context: Context): GooglePhotosAuthOutcome {
        val provider = installedProvider(context) ?: return GooglePhotosAuthOutcome.SetupRequired(
            "Morphe MicroG was not found. Install Morphe MicroG 8.x (or a compatible 7.x version), add a Google account, then reconnect.",
        )
        val activity = context.findActivity() ?: return GooglePhotosAuthOutcome.SetupRequired(
            "Open MIRA Camera Settings and connect while the app is in the foreground.",
        )
        return requestToken(context, provider, activity)
    }

    /**
     * Requests a token without launching UI. This is used by WorkManager; when new
     * consent or account selection is needed, the worker safely pauses for user action.
     */
    suspend fun getSilentAccessToken(context: Context): GooglePhotosAuthOutcome {
        inMemoryToken?.takeIf { it.isNotBlank() }?.let {
            return GooglePhotosAuthOutcome.Authorized(it)
        }

        val provider = installedProvider(context) ?: return GooglePhotosAuthOutcome.SetupRequired(
            "Morphe MicroG is unavailable. Install it and add a Google account before enabling direct uploads.",
        )
        return requestToken(context, provider, activity = null)
    }

    private suspend fun requestToken(
        context: Context,
        provider: Provider,
        activity: Activity?,
    ): GooglePhotosAuthOutcome {
        val accountManager = AccountManager.get(context)
        return awaitTokenResult(provider) { callback ->
            accountManager.getAuthTokenByFeatures(
                provider.accountType,
                GooglePhotosConstants.MORPHE_AUTH_TOKEN_TYPE,
                null,
                activity,
                null,
                null,
                callback,
                Handler(Looper.getMainLooper()),
            )
        }
    }

    private suspend fun awaitTokenResult(
        provider: Provider,
        startRequest: (AccountManagerCallback<android.os.Bundle>) -> AccountManagerFuture<android.os.Bundle>,
    ): GooglePhotosAuthOutcome = suspendCancellableCoroutine { continuation ->
        val callback = AccountManagerCallback<android.os.Bundle> { future ->
            if (continuation.isActive) {
                val outcome = try {
                    val result = future.result
                    val token = result.getString(AccountManager.KEY_AUTHTOKEN)
                    if (!token.isNullOrBlank()) {
                        inMemoryToken = token
                        inMemoryAccountType = provider.accountType
                        GooglePhotosAuthOutcome.Authorized(token)
                    } else {
                        val hasPendingIntent = result.containsKey(AccountManager.KEY_INTENT)
                        GooglePhotosAuthOutcome.SetupRequired(
                            if (hasPendingIntent) {
                                "Morphe MicroG needs account selection or consent. Reconnect from MIRA Camera Settings.",
                            } else {
                                result.getString(AccountManager.KEY_ERROR_MESSAGE)
                                    ?.takeIf { it.isNotBlank() }
                                    ?: "Morphe MicroG did not return a Photos upload token. Check the Google account and app consent in MicroG.",
                            },
                        )
                    }
                } catch (error: Exception) {
                    mapAuthError(error)
                }
                if (continuation.isActive) continuation.resume(outcome)
            }
        }

        try {
            val future = startRequest(callback)
            continuation.invokeOnCancellation {
                runCatching { future.cancel(true) }
            }
        } catch (error: Exception) {
            if (continuation.isActive) continuation.resume(mapAuthError(error))
        }
    }

    private fun mapAuthError(error: Exception): GooglePhotosAuthOutcome = when (error) {
        is OperationCanceledException -> GooglePhotosAuthOutcome.Cancelled
        is AuthenticatorException -> GooglePhotosAuthOutcome.SetupRequired(
            error.message?.takeIf { it.isNotBlank() }
                ?: "Morphe MicroG could not complete account authorization. Check its account configuration.",
        )
        is SecurityException -> GooglePhotosAuthOutcome.SetupRequired(
            "Morphe MicroG denied account access. Check the account consent for MIRA Camera in MicroG.",
        )
        is IOException -> GooglePhotosAuthOutcome.Error(
            error.message?.takeIf { it.isNotBlank() }
                ?: "Network error while requesting a MicroG OAuth token.",
        )
        else -> GooglePhotosAuthOutcome.Error(
            error.message?.takeIf { it.isNotBlank() }
                ?: "Morphe MicroG authorization failed.",
        )
    }

    /** Invalidates the in-memory token and its AccountManager cache entry. */
    suspend fun clearCachedToken(context: Context, token: String?) {
        val target = token ?: inMemoryToken
        val accountType = inMemoryAccountType
        inMemoryToken = null
        inMemoryAccountType = null
        if (target.isNullOrBlank()) return

        val accountTypes = accountType?.let(::listOf) ?: providers.map { it.accountType }
        val manager = AccountManager.get(context)
        accountTypes.distinct().forEach { type ->
            runCatching { manager.invalidateAuthToken(type, target) }
        }
    }

    /**
     * Revokes the OAuth grant remotely when a previously granted token can be obtained silently,
     * then clears the local AccountManager token cache. It never removes the user's Google account.
     */
    suspend fun revokeAccess(context: Context): Result<Unit> {
        val cachedType = inMemoryAccountType
        var target = inMemoryToken
        if (target.isNullOrBlank()) {
            target = (getSilentAccessToken(context) as? GooglePhotosAuthOutcome.Authorized)
                ?.accessToken
        }

        inMemoryToken = null
        inMemoryAccountType = null

        val tokenToRevoke = target?.takeIf { it.isNotBlank() }
            ?: return Result.success(Unit)
        val accountTypes = (
            cachedType?.let(::listOf) ?: providers.map { it.accountType }
        ).distinct()

        val manager = AccountManager.get(context)
        accountTypes.forEach { type ->
            runCatching { manager.invalidateAuthToken(type, tokenToRevoke) }
        }

        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url("https://oauth2.googleapis.com/revoke")
                    .post(FormBody.Builder().add("token", tokenToRevoke).build())
                    .build()
                revokeClient.newCall(request).execute().use { response ->
                    // Google may return 400 when the token is already invalid/revoked.
                    if (!response.isSuccessful && response.code != 400) {
                        throw IOException("Google token revocation failed (HTTP ${response.code}).")
                    }
                }
            }
        }
    }

    private fun Context.findActivity(): Activity? {
        var current: Context = this
        while (current is ContextWrapper) {
            if (current is Activity) return current
            val base = current.baseContext
            if (base === current) break
            current = base
        }
        return current as? Activity
    }
}
