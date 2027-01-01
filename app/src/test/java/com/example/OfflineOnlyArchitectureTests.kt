package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineOnlyArchitectureTests {

    @Test
    fun mergedManifestDoesNotRequestNetworkPermissions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        @Suppress("DEPRECATION")
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val permissions = packageInfo.requestedPermissions.orEmpty().toSet()

        assertFalse("MIRA must not request INTERNET", permissions.contains(Manifest.permission.INTERNET))
        assertFalse(
            "MIRA must not inspect network state",
            permissions.contains(Manifest.permission.ACCESS_NETWORK_STATE),
        )
    }
}
