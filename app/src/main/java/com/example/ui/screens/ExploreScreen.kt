package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.data.db.AlbumSummaryRow
import com.example.data.db.FaceGroupEntity
import com.example.data.db.MediaItemEntity
import com.example.data.db.MediaKind
import com.example.data.db.SourceAlbum
import com.example.data.db.TagSummaryRow
import com.example.engine.search.TimelineBucket
import com.example.engine.search.TimelineGranularity
import com.example.ui.components.SonicBadge
import com.example.ui.components.SonicEmptyState
import com.example.ui.components.SonicGlassCard
import com.example.ui.components.SonicSectionHeader
import com.example.ui.theme.SonicAmber
import com.example.ui.theme.SonicEmerald
import kotlinx.coroutines.flow.Flow

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExploreScreen(
    searchQuery: String,
    searchResults: List<MediaItemEntity>,
    photoAlbums: List<AlbumSummaryRow>,
    videoAlbums: List<AlbumSummaryRow>,
    audioAlbums: List<AlbumSummaryRow>,
    documentAlbums: List<AlbumSummaryRow>,
    topTags: List<TagSummaryRow>,
    faceGroups: List<FaceGroupEntity>,
    needsReviewItems: List<MediaItemEntity>,
    favouriteMedia: List<MediaItemEntity>,
    protectedMedia: List<MediaItemEntity>,
    timelineGranularity: TimelineGranularity,
    timelineBuckets: List<TimelineBucket>,
    observeAlbumItems: (String) -> Flow<List<MediaItemEntity>>,
    observeTagItems: (String) -> Flow<List<MediaItemEntity>>,
    observeFaceGroupItems: (String) -> Flow<List<MediaItemEntity>>,
    onSearchChange: (String) -> Unit,
    onTimelineGranularityChange: (TimelineGranularity) -> Unit,
    onInspectMedia: (MediaItemEntity) -> Unit,
    onRenameFaceGroup: (String, String) -> Unit,
    onMergeFaceGroups: (String, String) -> Unit,
    initialTab: Int = 0
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var activeAlbumFilter by remember { mutableStateOf<String?>(null) }
    var activeTagFilter by remember { mutableStateOf<String?>(null) }
    var activeFaceGroup by remember { mutableStateOf<FaceGroupEntity?>(null) }
    var renameFaceTarget by remember { mutableStateOf<FaceGroupEntity?>(null) }
    var renameFaceText by remember { mutableStateOf("") }

    val tabs = listOf("Photos", "Videos", "Audio & Docs", "Timeline", "People", "Review", "Vault")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp)
    ) {
        // Natural-Language Smart Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = {
                activeAlbumFilter = null
                activeTagFilter = null
                activeFaceGroup = null
                onSearchChange(it)
            },
            placeholder = { Text("Ask: \"Show WhatsApp dog photos\" or \"large duplicate videos\"") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("smart_search_input")
        )

        if (searchQuery.isBlank()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val quickPrompts = listOf(
                    "WhatsApp photos",
                    "All screenshots",
                    "Camera last month",
                    "Large duplicate videos",
                    "Edited WhatsApp"
                )
                items(quickPrompts) { prompt ->
                    FilterChip(
                        selected = false,
                        onClick = { onSearchChange(prompt) },
                        label = { Text(prompt) }
                    )
                }
            }
        }

        if (searchQuery.isNotBlank()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    SonicSectionHeader(
                        title = "Smart Search Results (${searchResults.size})",
                        subtitle = "Matched locally via source rules, metadata & AI tags"
                    )
                }
                if (searchResults.isEmpty()) {
                    item {
                        SonicEmptyState(
                            title = "No Matches Found",
                            message = "Try a different source, date, size, or smart tag query—or run a Smart Scan first."
                        )
                    }
                } else {
                    items(searchResults, key = { it.mediaId }) { item ->
                        MediaRowCard(item = item, onClick = { onInspectMedia(item) })
                    }
                }
            }
            return
        }

        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            edgePadding = 12.dp
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = {
                        selectedTab = index
                        activeAlbumFilter = null
                        activeTagFilter = null
                        activeFaceGroup = null
                    },
                    text = { Text(title) }
                )
            }
        }

        // Drill-down views
        val activeAlbum = activeAlbumFilter
        if (activeAlbum != null) {
            val albumItems by remember(activeAlbum) { observeAlbumItems(activeAlbum) }.collectAsState(initial = emptyList())
            val label = SourceAlbum.entries.firstOrNull { it.name == activeAlbum }?.displayName ?: activeAlbum
            DrilldownList(
                title = label,
                items = albumItems,
                onBack = { activeAlbumFilter = null },
                onInspectMedia = onInspectMedia
            )
            return
        }

        val activeTag = activeTagFilter
        if (activeTag != null) {
            val tagItems by remember(activeTag) { observeTagItems(activeTag) }.collectAsState(initial = emptyList())
            DrilldownList(
                title = "Tag: $activeTag",
                items = tagItems,
                onBack = { activeTagFilter = null },
                onInspectMedia = onInspectMedia
            )
            return
        }

        val faceGroup = activeFaceGroup
        if (faceGroup != null) {
            val faceItems by remember(faceGroup.faceGroupId) {
                observeFaceGroupItems(faceGroup.faceGroupId)
            }.collectAsState(initial = emptyList())
            DrilldownList(
                title = faceGroup.label,
                items = faceItems,
                onBack = { activeFaceGroup = null },
                onInspectMedia = onInspectMedia
            )
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (selectedTab) {
                0 -> { // Photos
                    item {
                        SonicSectionHeader("Photo Source Albums", "Distinct folders & origins without duplicating files")
                    }
                    if (photoAlbums.isEmpty()) {
                        item {
                            SonicEmptyState(
                                title = "No Photo Albums Indexed",
                                message = "Run a Smart Scan from Vault to separate Camera, WhatsApp, Screenshots, Downloads & Edited photos."
                            )
                        }
                    } else {
                        items(photoAlbums, key = { it.sourceAlbum }) { row ->
                            AlbumCard(row = row, onClick = { activeAlbumFilter = row.sourceAlbum })
                        }
                    }
                    if (topTags.isNotEmpty()) {
                        item {
                            SonicSectionHeader("Confirmed Smart Tags", "Tap a tag to view matching media")
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                topTags.take(24).forEach { tag ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { activeTagFilter = tag.tag },
                                        label = { Text("${tag.tag} (${tag.itemCount})") }
                                    )
                                }
                            }
                        }
                    }
                }

                1 -> { // Videos
                    item {
                        SonicSectionHeader(
                            "Video Intelligence",
                            "Separate low-RAM metadata & sampled-frame video analysis"
                        )
                    }
                    if (videoAlbums.isEmpty()) {
                        item {
                            SonicEmptyState(
                                title = "No Videos Indexed",
                                message = "Scan your library to separate Camera Videos, Screen Recordings, Movies, and WhatsApp Videos."
                            )
                        }
                    } else {
                        items(videoAlbums, key = { it.sourceAlbum }) { row ->
                            AlbumCard(row = row, onClick = { activeAlbumFilter = row.sourceAlbum })
                        }
                    }
                }

                2 -> { // Audio & Docs
                    item { SonicSectionHeader("Audio Albums", "Songs, Voice Notes, Podcasts & WhatsApp Audio") }
                    if (audioAlbums.isEmpty()) {
                        item {
                            Text("No audio albums indexed yet.", style = MaterialTheme.typography.bodyMedium)
                        }
                    } else {
                        items(audioAlbums, key = { "a_${it.sourceAlbum}" }) { row ->
                            AlbumCard(row = row, onClick = { activeAlbumFilter = row.sourceAlbum })
                        }
                    }
                    item { SonicSectionHeader("Document Albums", "PDF, APK, ZIP, Office, Receipts, Bills & Certificates") }
                    if (documentAlbums.isEmpty()) {
                        item {
                            Text("No document albums indexed yet.", style = MaterialTheme.typography.bodyMedium)
                        }
                    } else {
                        items(documentAlbums, key = { "d_${it.sourceAlbum}" }) { row ->
                            AlbumCard(row = row, onClick = { activeAlbumFilter = row.sourceAlbum })
                        }
                    }
                }

                3 -> { // Timeline
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TimelineGranularity.entries.forEach { gran ->
                                FilterChip(
                                    selected = timelineGranularity == gran,
                                    onClick = { onTimelineGranularityChange(gran) },
                                    label = { Text(gran.label) }
                                )
                            }
                        }
                    }
                    if (timelineBuckets.isEmpty()) {
                        item {
                            SonicEmptyState(
                                title = "Timeline Empty",
                                message = "Index your media to browse Day, Month, and Year timelines."
                            )
                        }
                    } else {
                        items(timelineBuckets, key = { it.key }) { bucket ->
                            SonicGlassCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(bucket.key, style = MaterialTheme.typography.titleMedium)
                                    SonicBadge("${bucket.items.size} • ${formatBytes(bucket.totalBytes)}")
                                }
                                Spacer(Modifier.height(8.dp))
                                bucket.items.take(4).forEach { item ->
                                    MediaRowCard(item = item, onClick = { onInspectMedia(item) })
                                    Spacer(Modifier.height(6.dp))
                                }
                            }
                        }
                    }
                }

                4 -> { // People face groups
                    item {
                        SonicSectionHeader(
                            "Local People Grouping",
                            "100% on-device face clustering • never identifies real-world identities"
                        )
                    }
                    if (faceGroups.isEmpty()) {
                        item {
                            SonicEmptyState(
                                title = "No Face Groups Yet",
                                message = "Enable Face Analysis and run a scan in Balanced or Detailed mode to group faces locally."
                            )
                        }
                    } else {
                        items(faceGroups, key = { it.faceGroupId }) { group ->
                            SonicGlassCard(onClick = { activeFaceGroup = group }) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Filled.Face, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Column {
                                            Text(group.label, style = MaterialTheme.typography.titleMedium)
                                            Text("${group.memberCount} photos", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                    Row {
                                        TextButton(onClick = {
                                            renameFaceTarget = group
                                            renameFaceText = group.label
                                        }) { Text("Name") }
                                        if (faceGroups.size > 1) {
                                            val other = faceGroups.firstOrNull { it.faceGroupId != group.faceGroupId }
                                            if (other != null) {
                                                TextButton(onClick = {
                                                    onMergeFaceGroups(group.faceGroupId, other.faceGroupId)
                                                }) { Text("Merge") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                5 -> { // Needs Review
                    item {
                        SonicSectionHeader(
                            "Needs Review (${needsReviewItems.size})",
                            "Low-confidence or uncertain items separated rather than guessed"
                        )
                    }
                    if (needsReviewItems.isEmpty()) {
                        item {
                            SonicEmptyState(
                                title = "All Clear",
                                message = "No uncertain media items require manual tag review right now."
                            )
                        }
                    } else {
                        items(needsReviewItems, key = { it.mediaId }) { item ->
                            MediaRowCard(item = item, onClick = { onInspectMedia(item) })
                        }
                    }
                }

                6 -> { // Favourites & Protected Vault
                    item {
                        SonicSectionHeader("Favourites (${favouriteMedia.size})", "Protected against accidental cleanup")
                    }
                    items(favouriteMedia, key = { "fav_${it.mediaId}" }) { item ->
                        MediaRowCard(item = item, onClick = { onInspectMedia(item) })
                    }
                    item {
                        SonicSectionHeader("Protected Media (${protectedMedia.size})", "Locked from Smart Eraser deletion")
                    }
                    items(protectedMedia, key = { "prot_${it.mediaId}" }) { item ->
                        MediaRowCard(item = item, onClick = { onInspectMedia(item) })
                    }
                }
            }
        }
    }

    renameFaceTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameFaceTarget = null },
            title = { Text("Name Person Group") },
            text = {
                OutlinedTextField(
                    value = renameFaceText,
                    onValueChange = { renameFaceText = it },
                    label = { Text("Label") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameFaceGroup(target.faceGroupId, renameFaceText)
                    renameFaceTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameFaceTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DrilldownList(
    title: String,
    items: List<MediaItemEntity>,
    onBack: () -> Unit,
    onInspectMedia: (MediaItemEntity) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onBack) { Text("Back") }
            }
        }
        items(items, key = { it.mediaId }) { item ->
            MediaRowCard(item = item, onClick = { onInspectMedia(item) })
        }
    }
}

@Composable
fun AlbumCard(row: AlbumSummaryRow, onClick: () -> Unit) {
    val label = SourceAlbum.entries.firstOrNull { it.name == row.sourceAlbum }?.displayName ?: row.sourceAlbum
    SonicGlassCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text(label, style = MaterialTheme.typography.titleMedium)
                    Text("${row.itemCount} items", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            SonicBadge(formatBytes(row.totalBytes))
        }
    }
}

@Composable
fun MediaRowCard(item: MediaItemEntity, onClick: () -> Unit) {
    val context = LocalContext.current
    SonicGlassCard(
        onClick = onClick,
        contentPadding = PaddingValues(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (item.mediaKind == MediaKind.PHOTO.name || item.mediaKind == MediaKind.VIDEO.name) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(Uri.parse(item.contentUri))
                        .size(160)
                        .crossfade(false)
                        .build(),
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            } else {
                Icon(
                    imageVector = when (item.mediaKind) {
                        MediaKind.AUDIO.name -> Icons.Filled.AudioFile
                        MediaKind.DOCUMENT.name -> Icons.Filled.Description
                        MediaKind.VIDEO.name -> Icons.Filled.Movie
                        else -> Icons.Filled.Photo
                    },
                    contentDescription = item.displayName,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val albumLabel = SourceAlbum.entries.firstOrNull {
                    it.name == (item.userCorrectedSource ?: item.sourceAlbum)
                }?.displayName ?: "Unknown Source"
                Text(
                    text = "$albumLabel • ${formatBytes(item.sizeBytes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.needsReview) {
                    SonicBadge("Needs Review", SonicAmber, Modifier.padding(top = 4.dp))
                } else if (item.isCorrupted) {
                    SonicBadge("Corrupted / Unreadable", MaterialTheme.colorScheme.error, Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}
