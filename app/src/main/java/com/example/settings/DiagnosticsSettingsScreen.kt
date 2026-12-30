package com.example.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ai.AIScheduler
import com.example.ai.ThermalAndMemoryMonitor
import com.example.core.CrashDiagnostics
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraCardSurface
import com.example.ui.theme.MiraGlassBorderSubtle
import com.example.ui.theme.MiraTextMuted
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraTextSecondary

@Composable
internal fun DiagnosticsSettingsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val health by ThermalAndMemoryMonitor.snapshot.collectAsStateWithLifecycle()
    val metrics by AIScheduler.metrics.collectAsStateWithLifecycle()
    val exitReasons = remember(context) { CrashDiagnostics.recentExitReasons(context, maxResults = 3) }
    val recentEvents = remember { CrashDiagnostics.recentEvents().take(4) }

    SettingsDetailScaffold(title = "Diagnostics & About", onBack = onBack) {
        item {
            SettingsSection("SCHEDULER & BUNDLED MODELS") {
                InfoSettingRow("Scheduler Completed", "${metrics.completedJobs} (${metrics.failedJobs} err)")
                SettingsDivider()
                InfoSettingRow("Last Task / Peak", "${metrics.lastDurationMs} ms / ${metrics.peakDurationMs} ms")
                SettingsDivider()
                InfoSettingRow("Last Trim Memory", health.lastTrimLabel)
                SettingsDivider()
                InfoSettingRow("Face Detection 16.1.7", "Bundled Offline")
                SettingsDivider()
                InfoSettingRow("Selfie Segmentation 16.0", "Bundled Offline")
                SettingsDivider()
                InfoSettingRow("Image Labeling 17.0.9", "Bundled Offline")
                SettingsDivider()
                InfoSettingRow("Object Detection 17.0.2", "Bundled Offline")
                SettingsDivider()
                InfoSettingRow("Text Recognition 16.0.1", "Bundled Offline (Latin)")
                if (exitReasons.isNotEmpty()) {
                    SettingsDivider()
                    InfoSettingRow("Last OS Exit Reason", exitReasons.first().reasonLabel)
                }
                if (recentEvents.isNotEmpty()) {
                    SettingsDivider()
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text("Recent Local Events", style = MaterialTheme.typography.labelSmall, color = MiraAmberBright)
                        recentEvents.forEach { ev ->
                            Text(ev.formatted(), style = MaterialTheme.typography.bodySmall, color = MiraTextMuted)
                        }
                    }
                }
            }
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MiraCardSurface)
                    .border(0.75.dp, MiraGlassBorderSubtle, RoundedCornerShape(18.dp))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.mira_camera_icon_1797847663556),
                    contentDescription = "MIRA Camera",
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape),
                )
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("MIRA Camera", style = MaterialTheme.typography.titleMedium, color = MiraTextPrimary)
                    Text("Version 1.3.0 • Adaptive AI, Scanner & Optical Engine", style = MaterialTheme.typography.bodySmall, color = MiraTextSecondary)
                    Text("No account • Zero tracking • Zero cloud uploads", style = MaterialTheme.typography.labelSmall, color = MiraAmberBright)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
