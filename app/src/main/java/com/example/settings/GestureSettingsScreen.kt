package com.example.settings

import androidx.compose.runtime.Composable
import com.example.core.MiraSettings
import com.example.core.VolumeKeyAction

@Composable
internal fun GestureSettingsScreen(
    settings: MiraSettings,
    onUpdate: ((MiraSettings) -> MiraSettings) -> Unit,
    onBack: () -> Unit,
) {
    SettingsDetailScaffold(title = "Gestures & Feedback", onBack = onBack) {
        item {
            SettingsSection("CONTROLS & TACTICS") {
                CycleSettingRow("Volume Key Action", settings.volumeKeyAction.label) {
                    val all = VolumeKeyAction.entries
                    onUpdate { it.copy(volumeKeyAction = all[(all.indexOf(settings.volumeKeyAction) + 1) % all.size]) }
                }
                SettingsDivider()
                ToggleSettingRow("Advanced Gestures", "AE/AF long-press lock & vertical zoom", settings.enableAdvancedGestures) { v ->
                    onUpdate { it.copy(enableAdvancedGestures = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Swipe Mode Switch", "Swipe horizontally on viewfinder", settings.enableSwipeModeSwitch) { v ->
                    onUpdate { it.copy(enableSwipeModeSwitch = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Double-Tap Zoom Reset", "Double-tap preview to return to 1×", settings.enableDoubleTapZoomReset) { v ->
                    onUpdate { it.copy(enableDoubleTapZoomReset = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Hold Shutter for Burst", "Capture a rapid sequence on hold", settings.enableHoldBurst) { v ->
                    onUpdate { it.copy(enableHoldBurst = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Haptic Feedback", "Subtle tactile ticks on optical controls", settings.enableHaptics) { v ->
                    onUpdate { it.copy(enableHaptics = v) }
                }
                SettingsDivider()
                ToggleSettingRow("Interface Animations", "Smooth transitions & spring motion", settings.enableAnimations) { v ->
                    onUpdate { it.copy(enableAnimations = v) }
                }
            }
        }
    }
}
