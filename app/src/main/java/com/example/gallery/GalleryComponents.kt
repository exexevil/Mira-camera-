package com.example.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ai.DuplicateGroup
import com.example.core.PermissionsHelper
import com.example.data.CustomAlbumEntity
import com.example.data.GooglePhotosUploadState
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraCardSurface
import com.example.ui.theme.MiraGlassBorder
import com.example.ui.theme.MiraGlassBorderSubtle
import com.example.ui.theme.MiraGlassDark
import com.example.ui.theme.MiraGlassPanel
import com.example.ui.theme.MiraOnAmber
import com.example.ui.theme.MiraRecordRed
import com.example.ui.theme.MiraTextMuted
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraTextSecondary
import java.util.Locale

@Composable
fun GalleryMediaTile(
    entry: LogicalMediaEntry,
    aspectRatio: Float,
    isSelected: Boolean,
    isFavourite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRunAi: (() -> Unit)? = null,
    uploadState: GooglePhotosUploadState? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val media = entry.displayItem

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(10.dp))
            .background(MiraCardSurface)
            .border(
                width = if (isSelected) 2.5.dp else 0.5.dp,
                color = if (isSelected) MiraAmberBright else Color.White.copy(alpha = 0.04f),
                shape = RoundedCornerShape(10.dp),
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(media.uri)
                .crossfade(true)
                .size(360)
                .build(),
            contentDescription = media.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        // Subtle bottom gradient only when badges exist for legibility
        if (media.isVideo || entry.hasMultipleVersions || entry.isAiProcessing || entry.isAiFailed) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000)))
                    )
            )
        }

        // Video duration badge
        if (media.isVideo) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xAA000000))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayCircle,
                    contentDescription = "Video",
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    text = formatGalleryDuration(media.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
        }

        // Version pair / AI processing / failure badge
        when {
            entry.isAiProcessing -> {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xCC0D0F14))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CircularProgressIndicator(
                        color = MiraAmberBright,
                        strokeWidth = 1.5.dp,
                        modifier = Modifier.size(10.dp),
                    )
                    Text("AI", style = MaterialTheme.typography.labelSmall, color = MiraAmberBright)
                }
            }
            entry.isAiFailed -> {
                Box(
                    modifier = Modifier
                        .align(if (onRunAi != null) Alignment.BottomStart else Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC2A0B0B))
                        .padding(3.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = "AI enhancement failed; original preserved",
                        tint = MiraRecordRed,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
            entry.hasMultipleVersions -> {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xBB0D0F14))
                        .border(0.5.dp, MiraAmber.copy(alpha = 0.55f), RoundedCornerShape(50))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = "Original and AI versions available",
                        tint = MiraAmberBright,
                        modifier = Modifier.size(10.dp),
                    )
                    Text(
                        text = if (entry.hasEditedVersion) "V3" else "AI",
                        style = MaterialTheme.typography.labelSmall,
                        color = MiraAmberBright,
                    )
                }
            }
        }

        // The callback is supplied only for managed MIRA originals without an AI derivative.
        if (!isSelected && onRunAi != null && !media.isVideo) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xE6171A20))
                    .border(0.75.dp, MiraAmber.copy(alpha = 0.65f), RoundedCornerShape(50))
                    .clickable(onClick = onRunAi)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = MiraAmberBright,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = if (entry.isAiFailed) "Retry AI" else "Run AI",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiraAmberBright,
                    maxLines = 1,
                )
            }
        }

        // Favourite indicator
        if (isFavourite) {
            Icon(
                imageVector = Icons.Filled.Favorite,
                contentDescription = "Favourite",
                tint = MiraAmberBright,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(14.dp),
            )
        }

        // Truthful Google Photos Direct Upload badge (shown ONLY when queued/uploading/uploaded/failed)
        if (!isSelected && uploadState != null) {
            val (badgeIcon, badgeTint, badgeDesc) = when (uploadState) {
                GooglePhotosUploadState.UPLOADED -> Triple(
                    Icons.Filled.CloudDone,
                    Color(0xFF34D399),
                    "Uploaded to Google Photos",
                )
                GooglePhotosUploadState.UPLOADING -> Triple(
                    Icons.Filled.CloudUpload,
                    MiraAmberBright,
                    "Uploading to Google Photos",
                )
                GooglePhotosUploadState.WAITING,
                GooglePhotosUploadState.PAUSED,
                -> Triple(
                    Icons.Filled.CloudQueue,
                    MiraTextSecondary,
                    if (uploadState == GooglePhotosUploadState.PAUSED) "Upload paused" else "Queued for Google Photos upload",
                )
                GooglePhotosUploadState.FAILED,
                GooglePhotosUploadState.NEEDS_AUTH,
                -> Triple(
                    Icons.Filled.CloudOff,
                    MiraRecordRed,
                    "Google Photos upload needs attention",
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(CircleShape)
                    .background(Color(0xBB0D0F14))
                    .padding(3.dp),
            ) {
                Icon(
                    imageVector = badgeIcon,
                    contentDescription = badgeDesc,
                    tint = badgeTint,
                    modifier = Modifier.size(12.dp),
                )
            }
        } else if (!isSelected && entry.qualityFlags.isNotEmpty() && !media.isVideo) {
            // Quality advisory dot (non-intrusive)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(CircleShape)
                    .background(Color(0xAA000000))
                    .padding(3.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = "Advisory: ${entry.qualityFlags.joinToString()}",
                    tint = MiraAmber,
                    modifier = Modifier.size(11.dp),
                )
            }
        }

        // Selection state overlay
        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MiraAmber.copy(alpha = 0.24f)),
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Selected",
                    tint = MiraAmberBright,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(22.dp)
                        .background(Color.Black.copy(alpha = 0.65f), CircleShape),
                )
            }
        }
    }
}

@Composable
fun PermissionAccessBanner(
    accessState: PermissionsHelper.MediaAccessState,
    onAllowAccess: () -> Unit,
    onPickPhotos: () -> Unit,
) {
    val isPartial = accessState == PermissionsHelper.MediaAccessState.PARTIAL_SELECTED
    MiraGlassPanel(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(18.dp),
        backgroundColor = MiraCardSurface,
        borderColor = MiraAmber.copy(alpha = 0.45f),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column {
            Text(
                text = if (isPartial) "Showing Selected Media Only" else "Show Your Local Media",
                style = MaterialTheme.typography.titleSmall,
                color = MiraTextPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (isPartial) {
                    "You granted access to selected photos only. Manage your selection or allow full library access anytime."
                } else {
                    "Grant media access to browse your device library, or use the zero-permission Photo Picker to import specific photos."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MiraTextSecondary,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onAllowAccess,
                    colors = ButtonDefaults.buttonColors(containerColor = MiraAmber, contentColor = MiraOnAmber),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(if (isPartial) "Manage Access" else "Allow Access")
                }
                OutlinedButton(
                    onClick = onPickPhotos,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text("Pick Photos", color = MiraTextPrimary)
                }
            }
        }
    }
}

@Composable
fun AlbumListCard(
    album: AlbumSummary,
    onClick: () -> Unit,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MiraCardSurface)
            .border(0.75.dp, MiraGlassBorderSubtle, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MiraGlassDark),
            contentAlignment = Alignment.Center,
        ) {
            if (album.coverUri != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(album.coverUri)
                        .size(200)
                        .crossfade(true)
                        .build(),
                    contentDescription = album.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(Icons.Filled.Folder, null, tint = MiraAmber)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = album.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MiraTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (album.isCustom) {
                    Text(
                        text = "CUSTOM",
                        style = MaterialTheme.typography.labelSmall,
                        color = MiraAmberBright,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(MiraAmber.copy(alpha = 0.16f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
            Text(
                text = "${album.count} item${if (album.count == 1) "" else "s"}",
                style = MaterialTheme.typography.bodySmall,
                color = MiraTextSecondary,
            )
        }
        if (onRename != null) {
            IconButton(onClick = onRename) {
                Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = "Rename album", tint = MiraTextSecondary, modifier = Modifier.size(18.dp))
            }
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete album collection", tint = MiraRecordRed, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun SmartCollectionRow(
    collections: List<SmartCollection>,
    onSelect: (SmartCollection) -> Unit,
) {
    val context = LocalContext.current
    if (collections.isEmpty()) return
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(collections, key = { it.id }) { col ->
            Column(
                modifier = Modifier
                    .width(96.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MiraCardSurface)
                    .border(0.75.dp, MiraGlassBorderSubtle, RoundedCornerShape(14.dp))
                    .clickable { onSelect(col) }
                    .padding(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MiraGlassDark),
                    contentAlignment = Alignment.Center,
                ) {
                    if (col.coverUri != null) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(col.coverUri)
                                .size(220)
                                .crossfade(true)
                                .build(),
                            contentDescription = col.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(Icons.Filled.FilterNone, null, tint = MiraAmberBright, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    text = col.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MiraTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${col.count}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiraTextMuted,
                )
            }
        }
    }
}

@Composable
fun AlbumNameDialog(
    title: String,
    initialValue: String = "",
    confirmLabel: String = "Save",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(initialValue) { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MiraCardSurface,
        title = { Text(title, color = MiraTextPrimary) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text("Album name", color = MiraTextMuted) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MiraAmber,
                    unfocusedBorderColor = MiraGlassBorderSubtle,
                    focusedTextColor = MiraTextPrimary,
                    unfocusedTextColor = MiraTextPrimary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotEmpty(),
                onClick = { onConfirm(name.trim()) },
            ) {
                Text(confirmLabel, color = MiraAmberBright)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MiraTextSecondary)
            }
        },
    )
}

@Composable
fun AddToAlbumDialog(
    albums: List<CustomAlbumEntity>,
    itemCount: Int,
    onDismiss: () -> Unit,
    onSelectAlbum: (CustomAlbumEntity) -> Unit,
    onCreateNew: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MiraCardSurface,
        title = { Text("Add $itemCount item(s) to album", color = MiraTextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onCreateNew,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = MiraAmberBright, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Create New Album", color = MiraAmberBright)
                }
                if (albums.isEmpty()) {
                    Text(
                        "No custom albums yet. Create one to organize photos without moving files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MiraTextSecondary,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(albums, key = { it.id }) { album ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MiraGlassDark)
                                    .clickable { onSelectAlbum(album) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.Folder, null, tint = MiraAmber, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(album.name, style = MaterialTheme.typography.bodyMedium, color = MiraTextPrimary)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = MiraTextSecondary)
            }
        },
    )
}

@Composable
fun DuplicateFinderDialog(
    groups: List<DuplicateGroup>,
    isScanning: Boolean,
    onDismiss: () -> Unit,
    onOpenScan: () -> Unit,
    onSelectGroup: (DuplicateGroup) -> Unit,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MiraCardSurface,
        title = { Text("Duplicates & Similar", color = MiraTextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Nothing is ever deleted automatically. Exact matches use content hash + size; similar matches use perceptual dHash and are approximate.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MiraTextSecondary,
                )
                if (isScanning) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(color = MiraAmberBright, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Text("Scanning locally on-device…", color = MiraTextPrimary, style = MaterialTheme.typography.bodySmall)
                    }
                } else if (groups.isEmpty()) {
                    Text(
                        "No duplicate or similar photo groups found in indexed items.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MiraTextPrimary,
                    )
                    Button(
                        onClick = onOpenScan,
                        colors = ButtonDefaults.buttonColors(containerColor = MiraAmber, contentColor = MiraOnAmber),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text("Index Recent Photos")
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(groups, key = { it.id }) { g ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MiraGlassDark)
                                    .clickable { onSelectGroup(g) }
                                    .padding(10.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        g.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (g.isApproximate) MiraAmberBright else MiraRecordRed,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text("${g.items.size}", style = MaterialTheme.typography.labelSmall, color = MiraTextSecondary)
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    g.items.take(4).forEach { item ->
                                        AsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data(item.uri)
                                                .size(120)
                                                .build(),
                                            contentDescription = item.displayName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(46.dp)
                                                .clip(RoundedCornerShape(8.dp)),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!isScanning && groups.isNotEmpty()) {
                TextButton(onClick = onOpenScan) {
                    Text("Rescan", color = MiraAmberBright)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = MiraTextSecondary)
            }
        },
    )
}

@Composable
fun EmptyGalleryState(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MiraCardSurface)
                .border(0.75.dp, MiraGlassBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.PhotoLibrary,
                contentDescription = null,
                tint = MiraAmberBright,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = MiraTextPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MiraTextSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

fun formatGalleryDuration(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val m = total / 60L
    val s = total % 60L
    return String.format(Locale.US, "%d:%02d", m, s)
}
