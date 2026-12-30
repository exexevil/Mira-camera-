package com.example.settings

import androidx.compose.runtime.Composable
import com.example.core.GridOverlayType
import com.example.core.MiraSettings

@Composable
internal fun ProToolsSettingsScreen(
    settings: MiraSettings,
    onUpdate: ((MiraSettings) -> MiraSettings) -> Unit,
    onBack: () -> Unit,
) {
    SettingsDetailScaffold(title = "Overlays & Pro Tools", onBack = onBack) {
        item {
            SettingsSection("VIEWFINDER GUIDES") {
                CycleSettingRow("Composition Grid", settings.gridOverlay.label) {
                    val all = GridOverlayType.entries
                    onUpdate { it.copy(gridOverlay = all[(all.indexOf(settings.gridOverlay) + 1) % all.size]) }
                }
                SettingsDivider()
                ToggleSettingRow("Face Tracking", "On-device real-time yellow face outline", settings.faceTrackingEnabled) { v ->
                    onUpdate { it.copy(faceTrackingEnabled = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Face-Priority Focus", "Gently meter exposure & focus on faces", settings.facePriorityFocus) { v ->
                    onUpdate { it.copy(facePriorityFocus = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Live Histogram", "Real-time RGB • Y distribution", settings.showHistogram) { v ->
                    onUpdate { it.copy(showHistogram = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Focus Peaking", "Highlight crisp in-focus edges", settings.showFocusPeaking) { v ->
                    onUpdate { it.copy(showFocusPeaking = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Zebra Exposure Warnings", "Mark blown highlights over 95%", settings.showZebraStripes) { v ->
                    onUpdate { it.copy(showZebraStripes = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Horizon Level", "Live accelerometer tilt indicator", settings.showHorizonLevel) { v ->
                    onUpdate { it.copy(showHorizonLevel = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Auto-Level Highlight", "Glow emerald when perfectly level", settings.autoLevelAssist) { v ->
                    onUpdate { it.copy(autoLevelAssist = v) }
                }
            }
        }
    }
}
