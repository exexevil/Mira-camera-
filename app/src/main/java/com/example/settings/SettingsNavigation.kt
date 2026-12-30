package com.example.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FilterVintage
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.ui.graphics.vector.ImageVector

enum class SettingsCategory(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val keywords: String,
) {
    CAMERA(
        title = "Camera",
        subtitle = "Aspect ratio, timer, mirror selfies, folder",
        icon = Icons.Outlined.CameraAlt,
        keywords = "aspect ratio timer mirror front selfie folder save location",
    ),
    CAPTURE_QUALITY(
        title = "Capture & Quality",
        subtitle = "Image format, JPEG quality, original path",
        icon = Icons.Outlined.HighQuality,
        keywords = "jpeg heif raw png quality resolution untouched original compression",
    ),
    PRO_TOOLS(
        title = "Overlays & Pro Tools",
        subtitle = "Grid, face tracking, histogram, peaking, level",
        icon = Icons.Outlined.Tune,
        keywords = "grid rule of thirds face tracking focus histogram peaking zebra horizon level",
    ),
    SMART_AI(
        title = "Smart AI (On-Device)",
        subtitle = "Processing mode, auto-Final, portrait & bokeh",
        icon = Icons.Outlined.AutoAwesome,
        keywords = "ai mode auto final lighting scene portrait blemish blur bokeh nature architecture low light",
    ),
    PERFORMANCE(
        title = "Hardware & Thermal",
        subtitle = "Performance mode, inference quality, telemetry",
        icon = Icons.Outlined.Memory,
        keywords = "thermal cpu ram heap gpu vulkan battery saver performance profile",
    ),
    GALLERY(
        title = "Gallery",
        subtitle = "Layout, density, default sort, comparison & indexing",
        icon = Icons.Outlined.PhotoLibrary,
        keywords = "gallery grid masonry columns sort newest video autoplay comparison viewer index duplicate",
    ),
    EDITOR(
        title = "Editor",
        subtitle = "Default export scale & non-destructive copies",
        icon = Icons.Outlined.Edit,
        keywords = "editor export scale resolution non-destructive",
    ),
    DOCUMENTS(
        title = "Document Scanner & PDF",
        subtitle = "Edge detection, auto-capture, scan filter, PDF size",
        icon = Icons.Outlined.DocumentScanner,
        keywords = "document scanner pdf edge ocr latin filter a4 letter",
    ),
    FILTERS(
        title = "Filters",
        subtitle = "Default filter look & intensity",
        icon = Icons.Outlined.FilterVintage,
        keywords = "filter preset default intensity film monochrome",
    ),
    GESTURES(
        title = "Gestures & Feedback",
        subtitle = "Volume keys, burst hold, haptics, animations",
        icon = Icons.Outlined.TouchApp,
        keywords = "volume key shutter zoom gesture swipe double tap burst haptics animation",
    ),
    PRIVACY(
        title = "Privacy & Metadata",
        subtitle = "Location GPS, EXIF preservation, upload consent",
        icon = Icons.Outlined.Lock,
        keywords = "privacy location gps exif metadata strip cloud offline consent",
    ),
    GOOGLE_PHOTOS(
        title = "Google Photos Backup",
        subtitle = "Folder backup instructions & opt-in direct upload",
        icon = Icons.Outlined.CloudUpload,
        keywords = "google photos backup cloud upload direct api oauth folder wifi charging queue appendonly",
    ),
    STORAGE(
        title = "Storage & Trash",
        subtitle = "Folders, cache guidance, MediaStore Trash",
        icon = Icons.Outlined.Save,
        keywords = "storage folder dcim documents cache trash restore delete coil",
    ),
    DIAGNOSTICS(
        title = "Diagnostics & About",
        subtitle = "Scheduler metrics, offline ML models, app info",
        icon = Icons.Outlined.BugReport,
        keywords = "diagnostics scheduler ml kit model crash exit reason version about mira",
    ),
}
