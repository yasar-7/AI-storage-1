package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoDelete
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.core.device.formatBytes
import com.example.data.db.DuplicateGroupEntity
import com.example.data.db.DuplicateMatchType
import com.example.data.db.MediaItemEntity
import com.example.data.db.MediaKind
import com.example.engine.eraser.EmptyFolderCandidate
import com.example.ui.components.SonicActionButton
import com.example.ui.components.SonicBadge
import com.example.ui.components.SonicEmptyState
import com.example.ui.components.SonicGlassCard
import com.example.ui.components.SonicSectionHeader
import com.example.ui.theme.SonicAmber
import com.example.ui.theme.SonicCoral
import com.example.ui.theme.SonicEmerald
import kotlinx.coroutines.launch

@Composable
fun CleanupScreen(
    duplicateGroups: List<DuplicateGroupEntity>,
    duplicateSavingsBytes: Long,
    largeFiles: List<MediaItemEntity>,
    oldDownloads: List<MediaItemEntity>,
    apkFiles: List<MediaItemEntity>,
    corruptedFiles: List<MediaItemEntity>,
    emptyFolders: List<EmptyFolderCandidate>,
    thumbnailCacheBytes: Long,
    loadDuplicateMembers: suspend (String) -> List<MediaItemEntity>,
    onScanEmptyFolders: () -> Unit,
    onClearCache: () -> Unit,
    onRequestDelete: (List<MediaItemEntity>, Boolean) -> Unit,
    onInspectMedia: (MediaItemEntity) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var activeDupType by remember { mutableStateOf(DuplicateMatchType.EXACT_PHOTO) }
    var inspectedGroup by remember { mutableStateOf<DuplicateGroupEntity?>(null) }
    var inspectedMembers by remember { mutableStateOf<List<MediaItemEntity>>(emptyList()) }
    var selectedForDeletion by remember { mutableStateOf<Set<String>>(emptySet()) }
    var overrideProtected by remember { mutableStateOf(false) }
    var confirmDialogItems by remember { mutableStateOf<List<MediaItemEntity>?>(null) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val tabs = listOf("Duplicates", "Smart Eraser", "Large & Old", "APKs & Corrupted")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp)
    ) {
        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
            tabs.forEachIndexed { idx, label ->
                Tab(selected = selectedTab == idx, onClick = { selectedTab = idx }, text = { Text(label) })
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (selectedTab) {
                0 -> { // Duplicate Engines
                    item {
                        SonicGlassCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = SonicEmerald)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Duplicate Intelligence", style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        "${duplicateGroups.size} groups • Potential savings: ${formatBytes(duplicateSavingsBytes)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SonicEmerald
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Never deletes automatically. Compare previews, sizes, dates, and paths before confirming.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(DuplicateMatchType.entries) { type ->
                                val count = duplicateGroups.count { it.matchType == type.name }
                                androidx.compose.material3.FilterChip(
                                    selected = activeDupType == type,
                                    onClick = { activeDupType = type },
                                    label = { Text("${type.label} ($count)") }
                                )
                            }
                        }
                    }

                    val filtered = duplicateGroups.filter { it.matchType == activeDupType.name }
                    if (filtered.isEmpty()) {
                        item {
                            SonicEmptyState(
                                title = "No ${activeDupType.label}",
                                message = "No duplicate clusters were detected in this category."
                            )
                        }
                    } else {
                        items(filtered, key = { it.groupId }) { group ->
                            SonicGlassCard(
                                onClick = {
                                    scope.launch {
                                        val members = loadDuplicateMembers(group.groupId)
                                        inspectedGroup = group
                                        inspectedMembers = members
                                        selectedForDeletion = members.drop(1).map { it.mediaId }.toSet()
                                    }
                                }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${group.itemCount} Copies", style = MaterialTheme.typography.titleMedium)
                                    SonicBadge("Save ${formatBytes(group.potentialSavingsBytes)}", SonicEmerald)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = group.reason,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Confidence: ${(group.confidence * 100).toInt()}% • Tap to compare side-by-side",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                }

                1 -> { // Smart Eraser Overview + Empty Folders + Cache
                    item {
                        SonicSectionHeader(
                            "Smart Eraser & Recommendations",
                            "Every deletion asks for explicit app + OS confirmation"
                        )
                        SonicGlassCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Override Favourite/Protected Guard", style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = overrideProtected, onCheckedChange = { overrideProtected = it })
                            }
                        }
                    }

                    item {
                        SonicGlassCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Filled.CleaningServices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("App Thumbnail Cache", style = MaterialTheme.typography.titleMedium)
                                    Text("Indexed cache: ${formatBytes(thumbnailCacheBytes)}", style = MaterialTheme.typography.bodyMedium)
                                }
                                TextButton(onClick = onClearCache) { Text("Clear Cache") }
                            }
                        }
                    }

                    item {
                        SonicGlassCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Filled.FolderOff, contentDescription = null, tint = SonicAmber)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Empty Folders Check", style = MaterialTheme.typography.titleMedium)
                                    Text("${emptyFolders.size} empty folder(s) detected in Downloads/Pictures/Docs", style = MaterialTheme.typography.bodyMedium)
                                }
                                TextButton(onClick = onScanEmptyFolders) { Text("Scan") }
                            }
                            emptyFolders.take(8).forEach { folder ->
                                Text(
                                    text = "• ${folder.path}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                2 -> { // Large Files & Old Downloads
                    item {
                        SonicSectionHeader("Large Files (25 MB+)", "${largeFiles.size} file(s)")
                    }
                    items(largeFiles.take(40), key = { "lg_${it.mediaId}" }) { item ->
                        CleanupCandidateRow(
                            item = item,
                            onInspect = { onInspectMedia(item) },
                            onDeleteClick = { confirmDialogItems = listOf(item) }
                        )
                    }
                    item {
                        SonicSectionHeader("Old Downloads (30+ days)", "${oldDownloads.size} file(s)")
                    }
                    items(oldDownloads.take(40), key = { "old_${it.mediaId}" }) { item ->
                        CleanupCandidateRow(
                            item = item,
                            onInspect = { onInspectMedia(item) },
                            onDeleteClick = { confirmDialogItems = listOf(item) }
                        )
                    }
                }

                3 -> { // Unused APKs & Corrupted Files
                    item {
                        SonicSectionHeader("APK Installers", "${apkFiles.size} APK file(s)")
                    }
                    items(apkFiles, key = { "apk_${it.mediaId}" }) { item ->
                        CleanupCandidateRow(
                            item = item,
                            onInspect = { onInspectMedia(item) },
                            onDeleteClick = { confirmDialogItems = listOf(item) }
                        )
                    }
                    item {
                        SonicSectionHeader("Corrupted / Unreadable Files", "${corruptedFiles.size} file(s)")
                    }
                    items(corruptedFiles, key = { "bad_${it.mediaId}" }) { item ->
                        CleanupCandidateRow(
                            item = item,
                            onInspect = { onInspectMedia(item) },
                            onDeleteClick = { confirmDialogItems = listOf(item) }
                        )
                    }
                }
            }
        }
    }

    // Side-by-side Duplicate Group Review Dialog
    inspectedGroup?.let { group ->
        AlertDialog(
            onDismissRequest = { inspectedGroup = null },
            title = { Text("Compare Copies (${inspectedMembers.size})") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Text(group.reason, style = MaterialTheme.typography.bodyMedium, color = SonicEmerald)
                    }
                    items(inspectedMembers, key = { it.mediaId }) { member ->
                        val isChecked = member.mediaId in selectedForDeletion
                        SonicGlassCard(contentPadding = PaddingValues(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        selectedForDeletion = if (checked) {
                                            selectedForDeletion + member.mediaId
                                        } else {
                                            selectedForDeletion - member.mediaId
                                        }
                                    }
                                )
                                if (member.mediaKind == MediaKind.PHOTO.name || member.mediaKind == MediaKind.VIDEO.name) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(Uri.parse(member.contentUri))
                                            .size(120)
                                            .build(),
                                        contentDescription = member.displayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(member.displayName, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${formatBytes(member.sizeBytes)} • ${member.width}x${member.height}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    Text(
                                        member.relativePath.ifBlank { "External URI" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                val chosen = inspectedMembers.filter { it.mediaId in selectedForDeletion }
                TextButton(
                    enabled = chosen.isNotEmpty(),
                    onClick = {
                        inspectedGroup = null
                        confirmDialogItems = chosen
                    }
                ) {
                    Text("Review Delete (${chosen.size})", color = SonicCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedGroup = null }) { Text("Close") }
            }
        )
    }

    // Explicit Deletion Confirmation Modal
    confirmDialogItems?.let { itemsToDelete ->
        val totalSize = itemsToDelete.sumOf { it.sizeBytes }
        AlertDialog(
            onDismissRequest = { confirmDialogItems = null },
            title = { Text("Confirm Deletion (${itemsToDelete.size} file${if (itemsToDelete.size > 1) "s" else ""})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Total size to recover: ${formatBytes(totalSize)}", style = MaterialTheme.typography.titleMedium, color = SonicEmerald)
                    Text("Status: Permanent OS MediaStore deletion (requires Android confirmation).")
                    itemsToDelete.take(4).forEach {
                        Text("• ${it.displayName} (${it.relativePath.ifBlank { "URI" }})", style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDialogItems = null
                        onRequestDelete(itemsToDelete, overrideProtected)
                    },
                    modifier = Modifier.testTag("confirm_permanent_delete_button")
                ) {
                    Text("Delete Permanently", color = SonicCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDialogItems = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CleanupCandidateRow(
    item: MediaItemEntity,
    onInspect: () -> Unit,
    onDeleteClick: () -> Unit
) {
    SonicGlassCard(onClick = onInspect, contentPadding = PaddingValues(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(item.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${formatBytes(item.sizeBytes)} • ${item.relativePath.ifBlank { item.bucketName }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = onDeleteClick) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = "Delete ${item.displayName}", tint = SonicCoral)
            }
        }
    }
}
