package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.device.DeviceTelemetry
import com.example.core.device.RealDeviceStorageSnapshot
import com.example.core.device.formatBytes
import com.example.data.db.KindStorageRow
import com.example.data.db.ScanSessionEntity
import com.example.data.db.ScanStatus
import com.example.data.db.StorageHistoryEntity
import com.example.data.preferences.ScanPerformanceProfile
import com.example.engine.permissions.MediaPermissionStatus
import com.example.ui.components.SonicActionButton
import com.example.ui.components.SonicBadge
import com.example.ui.components.SonicGlassCard
import com.example.ui.components.SonicSectionHeader
import com.example.ui.theme.SonicAmber
import com.example.ui.theme.SonicCoral
import com.example.ui.theme.SonicEmerald

@Composable
fun VaultDashboardScreen(
    storageSnapshot: RealDeviceStorageSnapshot,
    telemetry: DeviceTelemetry,
    permissionStatus: MediaPermissionStatus,
    scanSession: ScanSessionEntity?,
    storageByKind: List<KindStorageRow>,
    duplicateSavingsBytes: Long,
    needsReviewCount: Int,
    accessibleCount: Int,
    totalTagCount: Int,
    scanHistory: List<ScanSessionEntity>,
    storageHistory: List<StorageHistoryEntity>,
    activeProfile: ScanPerformanceProfile,
    onRequestPermissions: () -> Unit,
    onStartScan: (Boolean) -> Unit,
    onPauseScan: () -> Unit,
    onResumeScan: () -> Unit,
    onCancelScan: () -> Unit,
    onOpenNeedsReview: () -> Unit,
    onOpenCleanup: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Liquid Glass Storage Banner
        item {
            SonicGlassCard(contentPadding = PaddingValues(0.dp)) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_hero_storage_vault_1797491485683),
                        contentDescription = "Sonic Storage Vault",
                        contentScale = ContentScale.Crop,
                        alpha = 0.55f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp)
                            .clip(RoundedCornerShape(20.dp))
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Sonic AI Storage",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            SonicBadge(
                                label = activeProfile.label,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        val usedRatio = if (storageSnapshot.primaryTotalBytes > 0L) {
                            (storageSnapshot.primaryUsedBytes.toFloat() / storageSnapshot.primaryTotalBytes.toFloat()).coerceIn(0f, 1f)
                        } else 0f

                        Text(
                            text = "${formatBytes(storageSnapshot.primaryUsedBytes)} used of ${formatBytes(storageSnapshot.primaryTotalBytes)}",
                            style = MaterialTheme.typography.titleMedium
                        )
                        LinearProgressIndicator(
                            progress = { usedRatio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(99.dp))
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${formatBytes(storageSnapshot.primaryFreeBytes)} Free",
                                style = MaterialTheme.typography.labelMedium,
                                color = SonicEmerald
                            )
                            Text(
                                text = "$accessibleCount indexed • $totalTagCount tags",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
        }

        // Permission Gate Banner if missing or partial
        if (!permissionStatus.hasFullMediaAccess) {
            item {
                SonicGlassCard(accentBorder = SonicAmber.copy(alpha = 0.6f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.Security, contentDescription = null, tint = SonicAmber)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (!permissionStatus.hasAnyMediaAccess) {
                                    "Media Access Needed"
                                } else {
                                    "Partial Photo/Video Access Active"
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (!permissionStatus.hasAnyMediaAccess) {
                                    "Grant Photos, Videos & Audio permissions to index your library locally."
                                } else {
                                    "Only selected photos/videos are visible. Grant full access or link SAF folders."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SonicActionButton(
                        text = "Grant Media Permissions",
                        onClick = onRequestPermissions,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "grant_permissions_button"
                    )
                }
            }
        }

        // Live Scan Dashboard Card
        item {
            SonicGlassCard {
                val statusEnum = scanSession?.let {
                    runCatching { ScanStatus.valueOf(it.status) }.getOrNull()
                }
                val isRunning = statusEnum == ScanStatus.RUNNING || statusEnum == ScanStatus.RESUMING
                val isPausedOrInterrupted = statusEnum == ScanStatus.PAUSED || statusEnum == ScanStatus.INTERRUPTED

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Background Scan Engine", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = scanSession?.currentStage ?: "Ready to index device media",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SonicBadge(
                        label = statusEnum?.label ?: "Idle",
                        color = when (statusEnum) {
                            ScanStatus.RUNNING, ScanStatus.RESUMING -> MaterialTheme.colorScheme.primary
                            ScanStatus.COMPLETED -> SonicEmerald
                            ScanStatus.PAUSED, ScanStatus.INTERRUPTED, ScanStatus.NEEDS_REVIEW -> SonicAmber
                            ScanStatus.FAILED, ScanStatus.PERMISSION_REQUIRED -> SonicCoral
                            null -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.secondary
                        }
                    )
                }

                if (scanSession != null) {
                    Spacer(Modifier.height(10.dp))
                    val processed = scanSession.photosAnalysed + scanSession.videosAnalysed +
                        scanSession.audioAnalysed + scanSession.documentsAnalysed
                    val total = (processed + scanSession.remainingCount).coerceAtLeast(scanSession.discoveredCount).coerceAtLeast(1)
                    val progress = (processed.toFloat() / total.toFloat()).coerceIn(0f, 1f)

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(99.dp))
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Discovered: ${scanSession.discoveredCount}", style = MaterialTheme.typography.labelMedium)
                        Text("Processed: $processed", style = MaterialTheme.typography.labelMedium)
                        Text("Remaining: ${scanSession.remainingCount}", style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Photos ${scanSession.photosAnalysed} • Videos ${scanSession.videosAnalysed} • Audio ${scanSession.audioAnalysed} • Docs ${scanSession.documentsAnalysed}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val elapsedSec = ((scanSession.endedAt ?: scanSession.updatedAt) - scanSession.startedAt).coerceAtLeast(0L) / 1000L
                    Text(
                        text = "Category: ${scanSession.currentCategory} • Tags: ${scanSession.tagsAssigned} • Duplicates: ${scanSession.duplicatesFound} • Peak Heap: ${scanSession.peakRamMb} MB • ${elapsedSec}s",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when {
                        isRunning -> {
                            SonicActionButton(
                                text = "Pause",
                                icon = Icons.Filled.Pause,
                                onClick = onPauseScan,
                                modifier = Modifier.weight(1f),
                                testTag = "pause_scan_button"
                            )
                            SonicActionButton(
                                text = "Cancel",
                                icon = Icons.Filled.Cancel,
                                onClick = onCancelScan,
                                modifier = Modifier.weight(1f),
                                testTag = "cancel_scan_button"
                            )
                        }
                        isPausedOrInterrupted -> {
                            SonicActionButton(
                                text = "Resume Checkpoint",
                                icon = Icons.Filled.PlayArrow,
                                onClick = onResumeScan,
                                modifier = Modifier.weight(1f),
                                testTag = "resume_scan_button"
                            )
                            SonicActionButton(
                                text = "Full Rescan",
                                icon = Icons.Filled.Refresh,
                                onClick = { onStartScan(true) },
                                modifier = Modifier.weight(1f),
                                testTag = "full_rescan_button"
                            )
                        }
                        else -> {
                            SonicActionButton(
                                text = if (scanSession == null) "Start Smart Scan" else "Incremental Scan",
                                icon = Icons.Filled.PlayArrow,
                                onClick = { onStartScan(false) },
                                modifier = Modifier.weight(1f),
                                testTag = "start_scan_button"
                            )
                            if (scanSession != null) {
                                SonicActionButton(
                                    text = "Full Rescan",
                                    icon = Icons.Filled.Refresh,
                                    onClick = { onStartScan(true) },
                                    modifier = Modifier.weight(1f),
                                    testTag = "full_rescan_button"
                                )
                            }
                        }
                    }
                }
            }
        }

        // Device Adaptive RAM & Thermal Telemetry
        item {
            SonicGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Device Adaptive Engine", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "RAM: ${telemetry.availableRamMb} MB free / ${telemetry.totalRamMb} MB total • App Heap: ${telemetry.appHeapUsedMb}/${telemetry.appHeapMaxMb} MB",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Battery: ${telemetry.batteryPercent}%${if (telemetry.isCharging) " (Charging)" else ""} • Thermal: ${telemetry.thermalStatusLabel} • Wi-Fi: ${if (telemetry.isWifiConnected) "Connected" else "Off"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Real Category & SD Card Storage Breakdown
        item {
            SonicSectionHeader(
                title = "Storage Breakdown",
                subtitle = "Authentic MediaStore & volume measurements"
            )
            SonicGlassCard {
                if (storageByKind.isEmpty()) {
                    Text(
                        "Run a Smart Scan to compute Photo, Video, Audio, Document, and Duplicate sizes.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    storageByKind.forEach { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${row.mediaKind} (${row.itemCount})", style = MaterialTheme.typography.bodyLarge)
                            Text(formatBytes(row.totalBytes), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Duplicate Savings Estimate", style = MaterialTheme.typography.bodyMedium, color = SonicEmerald)
                    TextButton(onClick = onOpenCleanup) {
                        Text(formatBytes(duplicateSavingsBytes))
                    }
                }
                if (needsReviewCount > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Items Needing Tag Review", style = MaterialTheme.typography.bodyMedium, color = SonicAmber)
                        TextButton(onClick = onOpenNeedsReview) {
                            Text("$needsReviewCount items")
                        }
                    }
                }

                storageSnapshot.volumes.forEach { vol ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            if (vol.isRemovable) Icons.Filled.SdStorage else Icons.Filled.Storage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(vol.label, style = MaterialTheme.typography.labelLarge)
                            Text(
                                "${formatBytes(vol.usedBytes)} used / ${formatBytes(vol.totalBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Storage Forecast & Recent Scan History
        if (storageHistory.isNotEmpty() || scanHistory.isNotEmpty()) {
            item {
                SonicSectionHeader(title = "Storage Forecast & Scan History")
            }
            if (storageHistory.size >= 2) {
                item {
                    val newest = storageHistory.first()
                    val oldest = storageHistory.last()
                    val deltaUsed = newest.usedBytes - oldest.usedBytes
                    val spanDays = ((newest.timestamp - oldest.timestamp) / 86_400_000.0).coerceAtLeast(1.0)
                    val dailyGrowth = deltaUsed / spanDays
                    val forecastText = if (dailyGrowth > 1024.0 && newest.freeBytes > 0L) {
                        val daysLeft = (newest.freeBytes / dailyGrowth).toLong().coerceAtMost(9999L)
                        "At current growth (${formatBytes(dailyGrowth.toLong())}/day), internal free space lasts ~$daysLeft days."
                    } else {
                        "Storage usage is stable across ${storageHistory.size} recorded snapshots."
                    }
                    SonicGlassCard {
                        Text("Storage Trend Forecast", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(forecastText, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            items(scanHistory.take(4), key = { it.sessionId }) { hist ->
                SonicGlassCard(contentPadding = PaddingValues(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${hist.profile} • ${hist.status}", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "${hist.photosAnalysed + hist.videosAnalysed} media",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    Text(
                        "Stage: ${hist.currentStage} • Tags: ${hist.tagsAssigned} • Failed: ${hist.failedCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
