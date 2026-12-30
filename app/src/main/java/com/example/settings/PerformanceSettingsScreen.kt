package com.example.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.AIPerformanceMode
import com.example.ai.AIProcessingQuality
import com.example.ai.HardwareCapabilityInspector
import com.example.ai.ThermalAndMemoryMonitor
import com.example.core.MiraSettings
import java.util.Locale

@Composable
internal fun PerformanceSettingsScreen(
    settings: MiraSettings,
    onUpdate: ((MiraSettings) -> MiraSettings) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val health by ThermalAndMemoryMonitor.snapshot.collectAsStateWithLifecycle()
    val hw = remember(context) { HardwareCapabilityInspector.inspect(context) }

    SettingsDetailScaffold(title = "Hardware & Thermal", onBack = onBack) {
        item {
            SettingsSection("ADAPTIVE AI TUNING") {
                CycleSettingRow("Performance Mode", settings.aiPerformanceMode.label) {
                    val all = AIPerformanceMode.entries
                    val next = all[(all.indexOf(settings.aiPerformanceMode) + 1) % all.size]
                    ThermalAndMemoryMonitor.setUserPerformanceMode(next)
                    onUpdate { it.copy(aiPerformanceMode = next) }
                }
                SettingsDivider()
                CycleSettingRow("AI Inference Quality", settings.aiProcessingQuality.label) {
                    val all = AIProcessingQuality.entries
                    onUpdate { it.copy(aiProcessingQuality = all[(all.indexOf(settings.aiProcessingQuality) + 1) % all.size]) }
                }
                SettingsDivider()
                ToggleSettingRow("Battery-Saving AI Mode", "Uses compact inference for cooler captures", settings.aiBatterySaving) { v ->
                    onUpdate { it.copy(aiBatterySaving = v) }
                }
            }
        }
        item {
            SettingsSection("LIVE DEVICE TELEMETRY") {
                InfoSettingRow("Active Adaptive Profile", health.activeProfile.label)
                SettingsDivider()
                InfoSettingRow("Thermal Status", health.thermalState.label)
                SettingsDivider()
                InfoSettingRow(
                    "Thermal Headroom (API 30+)",
                    if (health.thermalHeadroom.isNaN()) "Unavailable" else String.format(Locale.US, "%.2f (1.0=limit)", health.thermalHeadroom),
                )
                SettingsDivider()
                InfoSettingRow("Battery Saver", if (health.isBatterySaver) "Active" else "Off")
                SettingsDivider()
                InfoSettingRow("CPU / ABI", "${hw.cpuCores} cores • ${hw.abi}")
                SettingsDivider()
                InfoSettingRow("RAM / Heap Budget", "${hw.totalRamMb} MB • ${hw.heapBudgetMb} MB class")
                SettingsDivider()
                InfoSettingRow("Live Java Heap", "${HardwareCapabilityInspector.usedHeapMb()} / ${HardwareCapabilityInspector.maxHeapMb()} MB")
                SettingsDivider()
                InfoSettingRow("Graphics", "${hw.glesVersionLabel} • Vulkan: ${if (hw.supportsVulkan) "Yes" else "No"}")
                SettingsDivider()
                InfoSettingRow("Active Backend", hw.activeBackendLabel)
            }
        }
    }
}
