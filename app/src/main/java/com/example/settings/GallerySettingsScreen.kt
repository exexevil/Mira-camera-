package com.example.settings

import androidx.compose.runtime.Composable
import com.example.core.GalleryLayoutMode
import com.example.core.MiraSettings
import com.example.gallery.GallerySortOrder
import kotlin.math.roundToInt

@Composable
internal fun GallerySettingsScreen(
    settings: MiraSettings,
    onUpdate: ((MiraSettings) -> MiraSettings) -> Unit,
    onBack: () -> Unit,
) {
    SettingsDetailScaffold(title = "Gallery", onBack = onBack) {
        item {
            SettingsSection("DISPLAY & SORTING") {
                CycleSettingRow("Gallery Layout", settings.galleryLayout.label) {
                    val next = if (settings.galleryLayout == GalleryLayoutMode.GRID) GalleryLayoutMode.MASONRY else GalleryLayoutMode.GRID
                    onUpdate { it.copy(galleryLayout = next) }
                }
                SettingsDivider()
                SliderSettingRow("Grid Density", "${settings.galleryColumns} cols", settings.galleryColumns.toFloat(), 2f..5f) { v ->
                    onUpdate { it.copy(galleryColumns = v.roundToInt()) }
                }
                SettingsDivider()
                val currentSort = runCatching { GallerySortOrder.valueOf(settings.galleryDefaultSort) }
                    .getOrDefault(GallerySortOrder.NEWEST)
                CycleSettingRow("Default Sort Order", currentSort.label) {
                    val all = GallerySortOrder.entries
                    val next = all[(all.indexOf(currentSort) + 1) % all.size]
                    onUpdate { it.copy(galleryDefaultSort = next.name) }
                }
            }
        }
        item {
            SettingsSection("VIEWER & SMART INDEX") {
                ToggleSettingRow("Auto-Play Videos", "Play videos when opened in full-screen viewer", settings.galleryAutoPlayVideos) { v ->
                    onUpdate { it.copy(galleryAutoPlayVideos = v) }
                }
                SettingsDivider()
                ToggleSettingRow(
                    "Show Comparison in Viewer",
                    "Automatically open Original vs AI slider when viewing paired captures",
                    settings.autoShowComparisonInViewer,
                ) { v ->
                    onUpdate { it.copy(autoShowComparisonInViewer = v) }
                }
                SettingsDivider()
                ToggleSettingRow(
                    "Smart Background Indexing",
                    "Enable on-device dHash duplicate detection & quality advisories",
                    settings.galleryEnableBackgroundIndex,
                ) { v ->
                    onUpdate { it.copy(galleryEnableBackgroundIndex = v) }
                }
            }
        }
    }
}
