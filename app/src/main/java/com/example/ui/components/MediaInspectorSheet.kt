package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.core.device.formatBytes
import com.example.data.db.ConfidenceTier
import com.example.data.db.MediaItemEntity
import com.example.data.db.MediaKind
import com.example.data.db.MediaTagEntity
import com.example.data.db.SourceAlbum
import com.example.data.db.TagCategory
import com.example.ui.theme.SonicAmber
import com.example.ui.theme.SonicCoral
import com.example.ui.theme.SonicEmerald

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MediaInspectorSheet(
    item: MediaItemEntity,
    tags: List<MediaTagEntity>,
    isFavourite: Boolean,
    isProtected: Boolean,
    onDismiss: () -> Unit,
    onToggleFavourite: () -> Unit,
    onToggleProtected: () -> Unit,
    onAddTag: (String, TagCategory) -> Unit,
    onRejectTag: (String) -> Unit,
    onCorrectSource: (String) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var newTagText by remember { mutableStateOf("") }
    var showSourceMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember(item.mediaId) { mutableStateOf(item.displayName) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onToggleFavourite) {
                    Icon(
                        if (isFavourite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Toggle Favourite",
                        tint = if (isFavourite) SonicCoral else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onToggleProtected) {
                    Icon(
                        if (isProtected) Icons.Filled.Lock else Icons.Filled.LockOpen,
                        contentDescription = "Toggle Protected",
                        tint = if (isProtected) SonicEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (item.mediaKind == MediaKind.PHOTO.name || item.mediaKind == MediaKind.VIDEO.name) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(Uri.parse(item.contentUri))
                        .size(480)
                        .crossfade(false)
                        .build(),
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(18.dp))
                )
            }

            SonicGlassCard {
                Text("Metadata & Source", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                val effectiveSource = SourceAlbum.entries.firstOrNull {
                    it.name == (item.userCorrectedSource ?: item.sourceAlbum)
                }?.displayName ?: "Unknown Source"

                Text("Source Album: $effectiveSource", style = MaterialTheme.typography.bodyMedium)
                Text("Size: ${formatBytes(item.sizeBytes)} • Type: ${item.mimeType}", style = MaterialTheme.typography.bodyMedium)
                if (item.width > 0 && item.height > 0) {
                    Text(
                        "Resolution: ${item.width}x${item.height}" +
                            if (item.qualityScore > 0) " • Quality: ${item.qualityScore}/100" else "",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (item.durationMs > 0L) {
                    Text(
                        "Duration: ${item.durationMs / 1000L}s • FPS: ${if (item.fps > 0f) item.fps else "N/A"} • Bitrate: ${item.bitrate / 1000} kbps",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (item.isSampledFrameAnalysis) {
                    SonicBadge("Sampled-frame video analysis", SonicAmber, Modifier.padding(top = 6.dp))
                }
                Text(
                    "Path: ${item.relativePath.ifBlank { item.bucketName.ifBlank { "External Content URI" } }}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )

                Spacer(Modifier.height(8.dp))
                Row {
                    TextButton(onClick = { showSourceMenu = true }) {
                        Text("Correct Source Category")
                    }
                    DropdownMenu(expanded = showSourceMenu, onDismissRequest = { showSourceMenu = false }) {
                        SourceAlbum.entries.take(18).forEach { album ->
                            DropdownMenuItem(
                                text = { Text(album.displayName) },
                                onClick = {
                                    onCorrectSource(album.name)
                                    showSourceMenu = false
                                }
                            )
                        }
                    }
                }
            }

            SonicGlassCard {
                Text("Smart Tags & Confidence", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                if (tags.isEmpty()) {
                    Text(
                        "No high-confidence tags yet (Needs Review).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        tags.forEach { tag ->
                            val tierColor = when (tag.confidenceTier) {
                                ConfidenceTier.HIGH.name -> SonicEmerald
                                ConfidenceTier.MEDIUM.name -> SonicAmber
                                else -> SonicCoral
                            }
                            FilterChip(
                                selected = tag.isUserVerified,
                                onClick = { onRejectTag(tag.tag) },
                                label = {
                                    Text("${tag.tag} (${(tag.confidence * 100).toInt()}%)")
                                },
                                trailingIcon = {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Mark ${tag.tag} incorrect",
                                        tint = tierColor
                                    )
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newTagText,
                        onValueChange = { newTagText = it },
                        label = { Text("Add custom tag") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            if (newTagText.isNotBlank()) {
                                onAddTag(newTagText, TagCategory.OTHER)
                                newTagText = ""
                            }
                        },
                        modifier = Modifier.testTag("add_custom_tag_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Add Tag")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SonicActionButton(
                    text = "Rename",
                    icon = Icons.Filled.DriveFileRenameOutline,
                    onClick = { showRenameDialog = true },
                    modifier = Modifier.weight(1f)
                )
                SonicActionButton(
                    text = "Share",
                    icon = Icons.Filled.Share,
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = item.mimeType.ifBlank { "*/*" }
                            putExtra(Intent.EXTRA_STREAM, Uri.parse(item.contentUri))
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share Media"))
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            SonicActionButton(
                text = "Delete File (Requires Confirmation)",
                icon = Icons.Filled.DeleteOutline,
                onClick = { showDeleteConfirm = true },
                modifier = Modifier.fillMaxWidth(),
                testTag = "inspector_delete_button"
            )
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename File") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("New filename") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRename(renameText)
                    showRenameDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Confirm Deletion") },
            text = {
                Text(
                    "Delete \"${item.displayName}\" (${formatBytes(item.sizeBytes)}) from ${item.relativePath.ifBlank { "device storage" }}? " +
                        if (isFavourite || isProtected) "Warning: This file is marked Favourite/Protected." else "Android will ask for system confirmation."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete()
                }) { Text("Confirm Delete", color = SonicCoral) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
