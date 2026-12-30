package com.example.settings

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.core.ImageExportHelper
import com.example.core.MiraSettings
import com.example.data.GooglePhotosUploadEntity
import com.example.data.GooglePhotosUploadState
import com.example.photos.GooglePhotosAuthOutcome
import com.example.photos.GooglePhotosConstants
import com.example.photos.GooglePhotosHelper
import com.example.photos.GooglePhotosQueueSummary
import com.example.photos.GooglePhotosUploadRepository
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraObsidian
import com.example.ui.theme.MiraRecordRed
import com.example.ui.theme.MiraTextMuted
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraTextSecondary
import kotlinx.coroutines.launch

@Composable
internal fun GooglePhotosBackupSettingsScreen(
    settings: MiraSettings,
    onUpdate: ((MiraSettings) -> MiraSettings) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uploadRepo = remember(context) { GooglePhotosUploadRepository.getInstance(context) }
    val uploads by uploadRepo.observeAllUploads().collectAsStateWithLifecycle(initialValue = emptyList())
    val summary = remember(uploads) { GooglePhotosQueueSummary.from(uploads) }
    val normalizedFolder = remember(settings.saveLocationFolder) {
        ImageExportHelper.normalizeRelativeFolder(settings.saveLocationFolder)
    }
    val photosInstalled = remember(context) { GooglePhotosHelper.isGooglePhotosInstalled(context) }
    val setupSteps = remember(normalizedFolder) { GooglePhotosHelper.nativeBackupSteps(normalizedFolder) }

    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var setupRequiredReason by remember { mutableStateOf<String?>(null) }
    var showRevokeDialog by remember { mutableStateOf(false) }
    var enableAutoUploadAfterAuth by remember { mutableStateOf(false) }

    val authLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            when (val outcome = uploadRepo.getAuthManager().handleResolutionResult(context, result.data)) {
                is GooglePhotosAuthOutcome.Authorized -> {
                    val autoOn = enableAutoUploadAfterAuth
                    enableAutoUploadAfterAuth = false
                    setupRequiredReason = null
                    onUpdate {
                        it.copy(
                            googlePhotosAccountConnected = true,
                            googlePhotosAutoUpload = if (autoOn) true else it.googlePhotosAutoUpload,
                        )
                    }
                    feedbackMessage = "Google Photos authorized for direct uploads."
                }
                is GooglePhotosAuthOutcome.SetupRequired -> {
                    enableAutoUploadAfterAuth = false
                    setupRequiredReason = outcome.reason
                    feedbackMessage = null
                }
                is GooglePhotosAuthOutcome.Cancelled -> {
                    enableAutoUploadAfterAuth = false
                    feedbackMessage = "Google Photos authorization cancelled."
                }
                is GooglePhotosAuthOutcome.Error -> {
                    enableAutoUploadAfterAuth = false
                    feedbackMessage = outcome.message
                }
                is GooglePhotosAuthOutcome.NeedsResolution -> {
                    enableAutoUploadAfterAuth = false
                    feedbackMessage = "Additional consent is required."
                }
            }
        } else {
            enableAutoUploadAfterAuth = false
            feedbackMessage = "Authorization cancelled."
        }
    }

    val startInteractiveAuth: (Boolean) -> Unit = { autoEnableAfter ->
        enableAutoUploadAfterAuth = autoEnableAfter
        scope.launch {
            when (val outcome = uploadRepo.getAuthManager().authorize(context)) {
                is GooglePhotosAuthOutcome.Authorized -> {
                    enableAutoUploadAfterAuth = false
                    setupRequiredReason = null
                    onUpdate {
                        it.copy(
                            googlePhotosAccountConnected = true,
                            googlePhotosAutoUpload = if (autoEnableAfter) true else it.googlePhotosAutoUpload,
                        )
                    }
                    feedbackMessage = "Connected to Google Photos."
                }
                is GooglePhotosAuthOutcome.NeedsResolution -> {
                    runCatching {
                        authLauncher.launch(IntentSenderRequest.Builder(outcome.intentSender).build())
                    }.onFailure {
                        enableAutoUploadAfterAuth = false
                        feedbackMessage = "Unable to launch Google authorization dialog."
                    }
                }
                is GooglePhotosAuthOutcome.SetupRequired -> {
                    enableAutoUploadAfterAuth = false
                    setupRequiredReason = outcome.reason
                    feedbackMessage = null
                }
                is GooglePhotosAuthOutcome.Cancelled -> {
                    enableAutoUploadAfterAuth = false
                    feedbackMessage = "Authorization cancelled."
                }
                is GooglePhotosAuthOutcome.Error -> {
                    enableAutoUploadAfterAuth = false
                    feedbackMessage = outcome.message
                }
            }
        }
    }

    SettingsDetailScaffold(title = "Google Photos Backup", onBack = onBack) {
        // Feedback / Setup banner if active
        feedbackMessage?.let { msg ->
            item {
                StatusNoticeCard(
                    text = msg,
                    tint = MiraAmberBright,
                    onDismiss = { feedbackMessage = null },
                )
            }
        }

        // Route A — Native Automatic Backup via public MediaStore folder
        item {
            SettingsSection("ROUTE A — NATIVE AUTOMATIC BACKUP") {
                InfoSettingRow("MIRA Media Folder", normalizedFolder)
                SettingsDivider()
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Easiest automatic option: Google Photos backs up this public folder in the background once you enable it one time. MIRA cannot toggle Google's switch or inspect Google's internal queue.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MiraTextSecondary,
                    )
                    Spacer(Modifier.height(2.dp))
                    setupSteps.forEachIndexed { idx, step ->
                        Text(
                            text = "${idx + 1}. $step",
                            style = MaterialTheme.typography.bodySmall,
                            color = MiraTextPrimary,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = {
                            val opened = GooglePhotosHelper.openGooglePhotos(context)
                            if (!opened) {
                                feedbackMessage = "Google Photos app is not installed on this device."
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MiraAmber,
                            contentColor = MiraObsidian,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_google_photos_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (photosInstalled) "Open Google Photos" else "Google Photos Not Installed",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = "Note: Locally saved files are NOT marked as uploaded by MIRA.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MiraTextMuted,
                    )
                }
            }
        }

        // Route B — Direct Upload (Google Photos Library API)
        item {
            SettingsSection("ROUTE B — DIRECT UPLOAD (ONE-WAY)") {
                val connectionStatus = when {
                    setupRequiredReason != null -> "Requires API setup"
                    settings.googlePhotosAccountConnected -> "Connected (append-only)"
                    else -> "Not connected"
                }
                InfoSettingRow("API Connection", connectionStatus)
                SettingsDivider()
                InfoSettingRow("OAuth Scope", "photoslibrary.appendonly")
                SettingsDivider()
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Uploads selected Gallery/Viewer items or opt-in new captures directly into your Google Photos library. One-way upload only — not two-way sync. Local files are never deleted after upload.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MiraTextSecondary,
                    )
                    setupRequiredReason?.let { reason ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x28EF4444))
                                .padding(10.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Requires Google Photos API setup",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MiraRecordRed,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MiraTextPrimary,
                                )
                                Text(
                                    text = "Package: ${BuildConfig.APPLICATION_ID} • No client secret is stored in the APK.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MiraTextSecondary,
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { startInteractiveAuth(false) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MiraAmber,
                                contentColor = MiraObsidian,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("gphotos_connect_button"),
                        ) {
                            Text(
                                text = if (settings.googlePhotosAccountConnected) "Reconnect" else "Connect Account",
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                        if (settings.googlePhotosAccountConnected) {
                            OutlinedButton(
                                onClick = { showRevokeDialog = true },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("gphotos_disconnect_button"),
                            ) {
                                Text("Disconnect", color = MiraRecordRed, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // Direct Upload Preferences
        item {
            SettingsSection("DIRECT UPLOAD PREFERENCES") {
                ToggleSettingRow(
                    title = "Auto-upload new MIRA captures",
                    subtitle = "Default OFF. Applies only to newly captured media after consent — never old Gallery items.",
                    checked = settings.googlePhotosAutoUpload,
                ) { enabled ->
                    if (enabled && !settings.googlePhotosAccountConnected) {
                        startInteractiveAuth(true)
                    } else {
                        onUpdate { it.copy(googlePhotosAutoUpload = enabled) }
                    }
                }
                SettingsDivider()
                ToggleSettingRow(
                    title = "Upload Final version only",
                    subtitle = "Waits for on-device AI enhancement to finish before uploading so partial photos aren't sent.",
                    checked = settings.googlePhotosUploadFinalOnly,
                ) { v ->
                    onUpdate { it.copy(googlePhotosUploadFinalOnly = v) }
                }
                SettingsDivider()
                ToggleSettingRow(
                    title = "Also upload Original",
                    subtitle = "Default OFF. Uploads both Original and AI Final when AI enhancement creates a new file.",
                    checked = settings.googlePhotosAlsoUploadOriginal,
                ) { v ->
                    onUpdate { it.copy(googlePhotosAlsoUploadOriginal = v) }
                }
                SettingsDivider()
                ToggleSettingRow(
                    title = "Wi-Fi only",
                    subtitle = "Waits for unmetered Wi-Fi before running background uploads.",
                    checked = settings.googlePhotosWifiOnly,
                ) { v ->
                    onUpdate { it.copy(googlePhotosWifiOnly = v) }
                }
                SettingsDivider()
                ToggleSettingRow(
                    title = "Charging only",
                    subtitle = "Runs queued uploads only while the device is charging.",
                    checked = settings.googlePhotosChargingOnly,
                ) { v ->
                    onUpdate { it.copy(googlePhotosChargingOnly = v) }
                }
            }
        }

        // Persistent Upload Queue Status & Controls
        item {
            SettingsSection("UPLOAD QUEUE STATUS") {
                InfoSettingRow("Queued (Waiting)", summary.waiting.toString())
                SettingsDivider()
                InfoSettingRow("Uploading", summary.uploading.toString())
                SettingsDivider()
                InfoSettingRow("Uploaded to Google Photos", summary.uploaded.toString())
                SettingsDivider()
                InfoSettingRow("Failed / Needs auth", (summary.failed + summary.needsAuth).toString())
                if (summary.paused > 0) {
                    SettingsDivider()
                    InfoSettingRow("Paused", summary.paused.toString())
                }
                SettingsDivider()
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    uploadRepo.retryAllFailed(context, settings)
                                    feedbackMessage = "Retrying queued/failed items."
                                }
                            },
                            enabled = (summary.failed + summary.paused + summary.needsAuth) > 0,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("gphotos_retry_queue_button"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    uploadRepo.pauseActive(context)
                                    feedbackMessage = "Paused active uploads."
                                }
                            },
                            enabled = summary.activeCount > 0,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("gphotos_pause_queue_button"),
                        ) {
                            Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pause", maxLines = 1)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    uploadRepo.clearUploadedHistory()
                                    feedbackMessage = "Cleared uploaded history list."
                                }
                            },
                            enabled = summary.uploaded > 0,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        ) {
                            Text("Clear Done", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    uploadRepo.clearNonUploadedQueue(context)
                                    feedbackMessage = "Cleared pending upload queue."
                                }
                            },
                            enabled = (summary.totalCount - summary.uploaded) > 0,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear Queue", maxLines = 1)
                        }
                    }
                }
            }
        }

        if (uploads.isNotEmpty()) {
            item {
                SettingsSection("RECENT UPLOAD ITEMS") {
                    uploads.take(25).forEachIndexed { idx, row ->
                        if (idx > 0) SettingsDivider()
                        UploadQueueRow(row)
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Status guide: Locally saved = stored in $normalizedFolder on device. Queued = waiting in MIRA's upload queue. Uploaded = confirmed by Google Photos API (${GooglePhotosConstants.MAX_BATCH_CREATE_SIZE} items max per batchCreate call).",
                style = MaterialTheme.typography.labelSmall,
                color = MiraTextMuted,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            Spacer(Modifier.height(12.dp))
        }
    }

    if (showRevokeDialog) {
        AlertDialog(
            onDismissRequest = { showRevokeDialog = false },
            containerColor = MiraObsidian,
            title = { Text("Disconnect Google Photos?", color = MiraTextPrimary) },
            text = {
                Text(
                    "This revokes MIRA's access to the ${GooglePhotosConstants.APPEND_ONLY_SCOPE} scope and turns off auto-upload. Photos already saved on your device or already uploaded to Google Photos are NOT deleted.",
                    color = MiraTextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRevokeDialog = false
                        scope.launch {
                            uploadRepo.pauseActive(context)
                            uploadRepo.getAuthManager().revokeAccess(context)
                            onUpdate {
                                it.copy(
                                    googlePhotosAccountConnected = false,
                                    googlePhotosAutoUpload = false,
                                )
                            }
                            feedbackMessage = "Disconnected and revoked Google Photos upload permission."
                        }
                    },
                    modifier = Modifier.testTag("gphotos_confirm_disconnect_button"),
                ) {
                    Text("Disconnect & Revoke", color = MiraRecordRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRevokeDialog = false }) {
                    Text("Cancel", color = MiraTextPrimary)
                }
            },
        )
    }
}

@Composable
private fun StatusNoticeCard(
    text: String,
    tint: Color,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = 0.14f))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MiraTextPrimary,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text("Dismiss", style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

@Composable
private fun UploadQueueRow(item: GooglePhotosUploadEntity) {
    val (icon, tint, label) = when (item.stateEnum) {
        GooglePhotosUploadState.WAITING -> Triple(Icons.Filled.CloudQueue, MiraTextSecondary, "Queued")
        GooglePhotosUploadState.UPLOADING -> Triple(Icons.Filled.CloudUpload, MiraAmberBright, "Uploading")
        GooglePhotosUploadState.UPLOADED -> Triple(Icons.Filled.CloudDone, Color(0xFF34D399), "Uploaded")
        GooglePhotosUploadState.PAUSED -> Triple(Icons.Filled.Pause, MiraTextMuted, "Paused")
        GooglePhotosUploadState.FAILED -> Triple(Icons.Filled.CloudOff, MiraRecordRed, "Failed")
        GooglePhotosUploadState.NEEDS_AUTH -> Triple(Icons.Filled.CloudOff, MiraRecordRed, "Needs auth")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.displayName,
                style = MaterialTheme.typography.bodyMedium,
                color = MiraTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = item.errorMessage.ifBlank { "${item.versionType} • $label" }
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (item.stateEnum == GooglePhotosUploadState.FAILED || item.stateEnum == GooglePhotosUploadState.NEEDS_AUTH) {
                    MiraRecordRed
                } else {
                    MiraTextSecondary
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}
