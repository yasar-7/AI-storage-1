package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.core.device.formatBytes
import com.example.data.db.AlbumSummaryRow
import com.example.data.db.MediaItemEntity
import com.example.data.db.SafFolderEntity
import com.example.data.db.SourceAlbum
import com.example.ui.components.SonicActionButton
import com.example.ui.components.SonicBadge
import com.example.ui.components.SonicEmptyState
import com.example.ui.components.SonicGlassCard
import com.example.ui.components.SonicSectionHeader
import com.example.ui.theme.SonicEmerald
import kotlinx.coroutines.flow.Flow

private val WHATSAPP_CATEGORIES = listOf(
    SourceAlbum.WHATSAPP_IMAGES,
    SourceAlbum.WHATSAPP_SENT_IMAGES,
    SourceAlbum.WHATSAPP_RECEIVED_IMAGES,
    SourceAlbum.WHATSAPP_VIDEOS,
    SourceAlbum.WHATSAPP_SENT_VIDEOS,
    SourceAlbum.WHATSAPP_RECEIVED_VIDEOS,
    SourceAlbum.WHATSAPP_EDITED,
    SourceAlbum.WHATSAPP_AUDIO,
    SourceAlbum.WHATSAPP_VOICE_NOTES,
    SourceAlbum.WHATSAPP_DOCUMENTS,
    SourceAlbum.WHATSAPP_GIFS,
    SourceAlbum.WHATSAPP_STICKERS
)

@Composable
fun WhatsAppScreen(
    whatsAppAlbums: List<AlbumSummaryRow>,
    safFolders: List<SafFolderEntity>,
    observeAlbumItems: (String) -> Flow<List<MediaItemEntity>>,
    onPickSafFolder: () -> Unit,
    onRemoveSafFolder: (String) -> Unit,
    onInspectMedia: (MediaItemEntity) -> Unit
) {
    var selectedAlbum by remember { mutableStateOf<SourceAlbum?>(null) }

    val active = selectedAlbum
    if (active != null) {
        val items by remember(active.name) { observeAlbumItems(active.name) }.collectAsState(initial = emptyList())
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(active.displayName, style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { selectedAlbum = null }) { Text("Back") }
                }
            }
            if (items.isEmpty()) {
                item {
                    SonicEmptyState(
                        title = "No Items in ${active.displayName}",
                        message = "Link your WhatsApp/Media folder via SAF if Android scopes Android/media/com.whatsapp."
                    )
                }
            } else {
                items(items, key = { it.mediaId }) { item ->
                    MediaRowCard(item = item, onClick = { onInspectMedia(item) })
                }
            }
        }
        return
    }

    val summaryMap = whatsAppAlbums.associateBy { it.sourceAlbum }
    val totalWaBytes = whatsAppAlbums.sumOf { it.totalBytes }
    val totalWaCount = whatsAppAlbums.sumOf { it.itemCount }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SonicGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Filled.Chat, contentDescription = null, tint = SonicEmerald)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("WhatsApp Intelligence", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "$totalWaCount items • ${formatBytes(totalWaBytes)} indexed via MediaStore & SAF",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Sandbox-compliant: inspects accessible MediaStore & user-selected SAF folders only. Never accesses private WhatsApp databases.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                SonicActionButton(
                    text = "Link WhatsApp / Legacy Folder (SAF)",
                    icon = Icons.Filled.CreateNewFolder,
                    onClick = onPickSafFolder,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "link_whatsapp_saf_button"
                )
            }
        }

        if (safFolders.isNotEmpty()) {
            item {
                SonicSectionHeader("Linked SAF Folders (${safFolders.size})")
            }
            items(safFolders, key = { it.treeUri }) { folder ->
                SonicGlassCard(contentPadding = PaddingValues(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = SonicEmerald)
                            Column {
                                Text(folder.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(folder.purpose, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        IconButton(onClick = { onRemoveSafFolder(folder.treeUri) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Unlink SAF Folder")
                        }
                    }
                }
            }
        }

        item {
            SonicSectionHeader("WhatsApp Categories", "Separated by direction & media type")
        }

        items(WHATSAPP_CATEGORIES, key = { it.name }) { album ->
            val summary = summaryMap[album.name]
            SonicGlassCard(onClick = { selectedAlbum = album }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(album.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${summary?.itemCount ?: 0} files",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SonicBadge(formatBytes(summary?.totalBytes ?: 0L), SonicEmerald)
                }
            }
        }
    }
}
