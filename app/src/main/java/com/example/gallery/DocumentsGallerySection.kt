package com.example.gallery

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DocumentEntity
import com.example.documents.PdfViewerDialog
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraCardSurface
import com.example.ui.theme.MiraGlassBorderSubtle
import com.example.ui.theme.MiraOnAmber
import com.example.ui.theme.MiraRecordRed
import com.example.ui.theme.MiraTextMuted
import com.example.ui.theme.MiraTextPrimary
import com.example.ui.theme.MiraTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DocumentsGallerySection(
    documents: List<DocumentEntity>,
    searchQuery: String,
    onOpenScanner: () -> Unit,
    onImportPdfs: (List<Uri>) -> Unit,
    onRename: (String, String) -> Unit,
    onToggleFavourite: (DocumentEntity) -> Unit,
    onDelete: (DocumentEntity) -> Unit,
    onMerge: (List<DocumentEntity>) -> Unit,
) {
    val context = LocalContext.current
    var viewerDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var renameDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val pdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onImportPdfs(uris)
    }

    val filtered = remember(documents, searchQuery) {
        if (searchQuery.isBlank()) documents
        else {
            val q = searchQuery.trim().lowercase(Locale.US)
            documents.filter {
                it.title.lowercase(Locale.US).contains(q) ||
                    it.ocrText.lowercase(Locale.US).contains(q)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onOpenScanner,
                colors = ButtonDefaults.buttonColors(containerColor = MiraAmber, contentColor = MiraOnAmber),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Scan")
            }
            OutlinedButton(
                onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Icon(Icons.Filled.FileOpen, contentDescription = null, tint = MiraTextPrimary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Import PDF", color = MiraTextPrimary)
            }
        }

        if (selectedIds.size >= 2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${selectedIds.size} selected", color = MiraTextSecondary, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { selectedIds = emptySet() }) {
                    Text("Clear", color = MiraTextSecondary)
                }
                Button(
                    onClick = {
                        val toMerge = documents.filter { selectedIds.contains(it.id) }
                        selectedIds = emptySet()
                        onMerge(toMerge)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MiraAmberBright, contentColor = MiraOnAmber),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.CallMerge, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Merge PDF")
                }
            }
        }

        if (filtered.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = MiraAmberBright, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(12.dp))
                Text("No Documents Yet", style = MaterialTheme.typography.titleLarge, color = MiraTextPrimary)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Scan multi-page documents offline or import PDFs using the system picker.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MiraTextSecondary,
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
                flingBehavior = ScrollableDefaults.flingBehavior(),
            ) {
                items(filtered, key = { it.id }, contentType = { "document" }) { doc ->
                    val checked = selectedIds.contains(doc.id)
                    val dateLabel = remember(doc.updatedAt) {
                        SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(doc.updatedAt))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MiraCardSurface)
                            .border(
                                width = if (checked) 1.5.dp else 0.75.dp,
                                color = if (checked) MiraAmberBright else MiraGlassBorderSubtle,
                                shape = RoundedCornerShape(16.dp),
                            )
                            .clickable { viewerDoc = doc }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { on ->
                                selectedIds = if (on) selectedIds + doc.id else selectedIds - doc.id
                            },
                        )
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MiraAmber.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = "PDF", tint = MiraAmberBright)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = doc.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MiraTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${doc.pageCount} pg • $dateLabel" + if (doc.sizeBytes > 0L) " • ${doc.sizeBytes / 1024L} KB" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MiraTextSecondary,
                            )
                        }
                        IconButton(onClick = { onToggleFavourite(doc) }) {
                            Icon(
                                if (doc.isFavourite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = "Favourite document",
                                tint = if (doc.isFavourite) MiraAmberBright else MiraTextMuted,
                            )
                        }
                        IconButton(onClick = { renameDoc = doc }) {
                            Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = "Rename document", tint = MiraTextSecondary)
                        }
                        IconButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/pdf"
                                    putExtra(Intent.EXTRA_STREAM, Uri.parse(doc.fileUri))
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share PDF"))
                            }
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = "Share PDF", tint = MiraTextSecondary)
                        }
                        IconButton(onClick = { onDelete(doc) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove document", tint = MiraRecordRed)
                        }
                    }
                }
            }
        }
    }

    viewerDoc?.let { doc ->
        PdfViewerDialog(
            pdfUri = Uri.parse(doc.fileUri),
            title = doc.title,
            onDismiss = { viewerDoc = null },
        )
    }

    renameDoc?.let { doc ->
        var text by remember(doc.id) { mutableStateOf(doc.title) }
        AlertDialog(
            onDismissRequest = { renameDoc = null },
            containerColor = MiraCardSurface,
            title = { Text("Rename Document", color = MiraTextPrimary) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MiraAmber,
                        unfocusedBorderColor = MiraGlassBorderSubtle,
                        focusedTextColor = MiraTextPrimary,
                        unfocusedTextColor = MiraTextPrimary,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRename(doc.id, text)
                        renameDoc = null
                    }
                ) {
                    Text("Save", color = MiraAmberBright)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameDoc = null }) {
                    Text("Cancel", color = MiraTextSecondary)
                }
            },
        )
    }
}
