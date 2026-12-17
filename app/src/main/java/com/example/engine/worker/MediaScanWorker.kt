package com.example.engine.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.core.device.DeviceResourceMonitor
import com.example.core.device.StorageStatsProvider
import com.example.data.db.MediaItemEntity
import com.example.data.db.MediaKind
import com.example.data.db.MediaTagEntity
import com.example.data.db.ScanCheckpointEntity
import com.example.data.db.ScanErrorEntity
import com.example.data.db.ScanSessionEntity
import com.example.data.db.ScanStatus
import com.example.data.db.SonicDatabase
import com.example.data.db.StorageHistoryEntity
import com.example.data.preferences.ScanPerformanceProfile
import com.example.data.preferences.ThemeSettingsStore
import com.example.data.repository.MediaVaultRepository
import com.example.engine.analysis.AudioDocumentEngine
import com.example.engine.analysis.DuplicateAnalysisEngine
import com.example.engine.analysis.PhotoAnalysisEngine
import com.example.engine.analysis.VideoAnalysisEngine
import com.example.engine.discovery.MediaDiscoveryEngine
import com.example.engine.permissions.MediaPermissionManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.util.UUID
import kotlin.math.max

class MediaScanWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db = SonicDatabase.getInstance(applicationContext)
        val repo = MediaVaultRepository(db)
        val scanDao = db.scanStateDao()
        val mediaDao = db.mediaItemDao()
        val settings = ThemeSettingsStore(applicationContext).settingsFlow.first()
        val resourceMonitor = DeviceResourceMonitor(applicationContext)
        val permissionStatus = MediaPermissionManager.checkStatus(applicationContext)

        val existingSession = scanDao.getLatestSession()
        val forceRescan = inputData.getBoolean(KEY_FORCE_RESCAN, false)
        val sessionId = inputData.getString(KEY_SESSION_ID)
            ?: if (!forceRescan && existingSession != null && existingSession.status != ScanStatus.COMPLETED.name) {
                existingSession.sessionId
            } else {
                UUID.randomUUID().toString()
            }

        val isResuming = !forceRescan && existingSession?.sessionId == sessionId
        var session = if (isResuming && existingSession != null) {
            existingSession.copy(
                status = ScanStatus.RESUMING.name,
                updatedAt = System.currentTimeMillis()
            )
        } else {
            ScanSessionEntity(
                sessionId = sessionId,
                profile = settings.scanProfile.name,
                status = ScanStatus.RUNNING.name,
                currentStage = "Permission & Resource Check",
                currentCategory = "Initializing",
                startedAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                chargingOnly = settings.chargingOnlyDetailed,
                wifiOnlyAi = settings.wifiOnlyCloudAi,
                includeFaceAnalysis = settings.faceAnalysisEnabled
            )
        }

        if (!permissionStatus.hasAnyMediaAccess) {
            val blocked = session.copy(
                status = ScanStatus.PERMISSION_REQUIRED.name,
                currentStage = "Permission Required",
                currentCategory = "Media Access Needed",
                updatedAt = System.currentTimeMillis()
            )
            scanDao.upsertSession(blocked)
            ScanNotificationHelper.updateNotification(applicationContext, blocked)
            return Result.success()
        }

        // Foreground notification (gracefully falls back if OS disallows FGS start from background)
        runCatching { setForeground(ScanNotificationHelper.buildForegroundInfo(applicationContext, session)) }
        scanDao.upsertSession(session)

        val profile = runCatching { ScanPerformanceProfile.valueOf(session.profile) }
            .getOrDefault(settings.scanProfile)

        // Check charging-only constraint for Detailed mode
        val initialTelemetry = resourceMonitor.snapshot()
        if (profile == ScanPerformanceProfile.DETAILED && settings.chargingOnlyDetailed && !initialTelemetry.isCharging) {
            val paused = session.copy(
                status = ScanStatus.PAUSED.name,
                currentStage = "Waiting for Charger",
                currentCategory = "Detailed Mode (Charging Only)",
                updatedAt = System.currentTimeMillis()
            )
            scanDao.upsertSession(paused)
            ScanNotificationHelper.updateNotification(applicationContext, paused)
            return Result.success()
        }

        val discovery = MediaDiscoveryEngine(applicationContext)
        val photoEngine = PhotoAnalysisEngine(applicationContext, db)
        val videoEngine = VideoAnalysisEngine(applicationContext)
        val audioDocEngine = AudioDocumentEngine(applicationContext)
        val dupEngine = DuplicateAnalysisEngine(applicationContext, db)

        try {
            var checkpoint = scanDao.getCheckpoint(sessionId) ?: ScanCheckpointEntity(
                sessionId = sessionId,
                stage = STAGE_DISCOVERY,
                lastProcessedOffset = 0,
                lastProcessedMediaId = null,
                committedCount = 0,
                updatedAt = System.currentTimeMillis()
            )

            // 1. DISCOVERY STAGE (resumable offset per media kind)
            if (checkpoint.stage == STAGE_DISCOVERY) {
                val totalDiscoveredEstimate = MediaKind.entries.sumOf {
                    discovery.countAvailableInMediaStore(it, permissionStatus)
                }
                session = session.copy(
                    status = ScanStatus.RUNNING.name,
                    currentStage = "Media Discovery",
                    discoveredCount = max(session.discoveredCount, totalDiscoveredEstimate),
                    updatedAt = System.currentTimeMillis()
                )
                scanDao.upsertSession(session)

                val batchSize = profile.batchSize
                for (kind in MediaKind.entries) {
                    if (!hasAccess(kind, permissionStatus)) {
                        mediaDao.markAllKindInaccessible(kind.name)
                        continue
                    }

                    val kindTotal = discovery.countAvailableInMediaStore(kind, permissionStatus)
                    var offset = if (checkpoint.lastProcessedMediaId == kind.name) checkpoint.lastProcessedOffset else 0
                    val seenIds = mutableListOf<String>()

                    while (offset < kindTotal) {
                        if (isStoppedOrPaused(scanDao, sessionId)) {
                            markPausedOrStopped(scanDao, session)
                            return Result.success()
                        }

                        val batch = discovery.discoverBatchFromMediaStore(kind, offset, batchSize)
                        if (batch.isEmpty()) break
                        seenIds.addAll(batch.map { it.mediaId })

                        val telemetry = resourceMonitor.snapshot()
                        val peakRam = max(session.peakRamMb, telemetry.appHeapUsedMb)
                        offset += batch.size

                        session = session.copy(
                            currentStage = "Indexing ${kind.name.lowercase().replaceFirstChar { it.uppercase() }}",
                            currentCategory = kind.name,
                            indexedCount = session.indexedCount + batch.size,
                            remainingCount = (session.discoveredCount - (session.indexedCount + batch.size)).coerceAtLeast(0),
                            peakRamMb = peakRam,
                            updatedAt = System.currentTimeMillis()
                        )
                        checkpoint = checkpoint.copy(
                            stage = STAGE_DISCOVERY,
                            lastProcessedOffset = offset,
                            lastProcessedMediaId = kind.name,
                            committedCount = session.indexedCount,
                            updatedAt = System.currentTimeMillis()
                        )
                        repo.commitDiscoveryBatch(batch, session, checkpoint)
                        ScanNotificationHelper.updateNotification(applicationContext, session)

                        if (telemetry.isLowMemory) {
                            photoEngine.releaseModels()
                            videoEngine.releaseModels()
                            delay(350)
                        }
                    }

                    if (seenIds.isNotEmpty() && !permissionStatus.isPartialVisualAccess && seenIds.size <= 900) {
                        mediaDao.markUnseenKindInaccessible(kind.name, seenIds)
                    }
                }

                // Scan persisted SAF folders (e.g., WhatsApp Media on Android 11+)
                val safFolders = db.vaultMetaDao().getSafFolders()
                for (folder in safFolders) {
                    if (isStoppedOrPaused(scanDao, sessionId)) {
                        markPausedOrStopped(scanDao, session)
                        return Result.success()
                    }
                    val safItems = discovery.discoverSafFolder(folder, maxItems = 1500)
                    if (safItems.isNotEmpty()) {
                        session = session.copy(
                            currentStage = "SAF Folder Scan",
                            currentCategory = folder.displayName,
                            indexedCount = session.indexedCount + safItems.size,
                            discoveredCount = max(session.discoveredCount, session.indexedCount + safItems.size),
                            updatedAt = System.currentTimeMillis()
                        )
                        repo.commitDiscoveryBatch(safItems, session, checkpoint)
                    }
                }

                checkpoint = checkpoint.copy(
                    stage = STAGE_ANALYSIS,
                    lastProcessedOffset = 0,
                    lastProcessedMediaId = null,
                    updatedAt = System.currentTimeMillis()
                )
                scanDao.upsertCheckpoint(checkpoint)
            }

            // 2. ANALYSIS STAGE (resumes directly from unanalyzed rows!)
            if (checkpoint.stage == STAGE_ANALYSIS) {
                while (true) {
                    if (isStoppedOrPaused(scanDao, sessionId)) {
                        markPausedOrStopped(scanDao, session)
                        return Result.success()
                    }

                    val telemetry = resourceMonitor.snapshot()
                    if (settings.pauseOnThermalThrottle && telemetry.isThermalThrottling) {
                        val throttled = session.copy(
                            status = ScanStatus.PAUSED.name,
                            currentStage = "Paused (Thermal Guard)",
                            currentCategory = telemetry.thermalStatusLabel,
                            updatedAt = System.currentTimeMillis()
                        )
                        scanDao.upsertSession(throttled)
                        ScanNotificationHelper.updateNotification(applicationContext, throttled)
                        return Result.success()
                    }
                    if (settings.pauseOnLowBattery && telemetry.batteryPercent <= 12 && !telemetry.isCharging) {
                        val lowBat = session.copy(
                            status = ScanStatus.PAUSED.name,
                            currentStage = "Paused (Low Battery ${telemetry.batteryPercent}%)",
                            currentCategory = "Battery Guard",
                            updatedAt = System.currentTimeMillis()
                        )
                        scanDao.upsertSession(lowBat)
                        ScanNotificationHelper.updateNotification(applicationContext, lowBat)
                        return Result.success()
                    }
                    if (telemetry.isLowMemory) {
                        photoEngine.releaseModels()
                        videoEngine.releaseModels()
                        System.gc()
                        delay(450)
                        val afterGc = resourceMonitor.snapshot()
                        if (afterGc.isLowMemory && afterGc.availableRamMb < 160L) {
                            val memPause = session.copy(
                                status = ScanStatus.PAUSED.name,
                                currentStage = "Paused (Low RAM Protection)",
                                currentCategory = "${afterGc.availableRamMb} MB free",
                                updatedAt = System.currentTimeMillis()
                            )
                            scanDao.upsertSession(memPause)
                            ScanNotificationHelper.updateNotification(applicationContext, memPause)
                            return Result.success()
                        }
                    }

                    val remainingBefore = mediaDao.countUnanalyzed()
                    if (remainingBefore == 0) break

                    val batchLimit = if (telemetry.isLowRamDevice || profile == ScanPerformanceProfile.LOW_RAM) {
                        profile.batchSize.coerceAtMost(25)
                    } else {
                        profile.batchSize
                    }
                    val batch = mediaDao.getUnanalyzedBatch(batchLimit)
                    if (batch.isEmpty()) break

                    val updatedItems = mutableListOf<MediaItemEntity>()
                    val batchTags = mutableListOf<MediaTagEntity>()
                    var photosDone = 0
                    var videosDone = 0
                    var audioDone = 0
                    var docsDone = 0
                    var failedDelta = 0
                    var reviewDelta = 0
                    var lastCat = session.currentCategory

                    for (item in batch) {
                        if (isStoppedOrPaused(scanDao, sessionId)) break
                        lastCat = item.sourceAlbum
                        try {
                            when (MediaKind.valueOf(item.mediaKind)) {
                                MediaKind.PHOTO -> {
                                    val res = photoEngine.analyzePhoto(
                                        item = item,
                                        profile = profile,
                                        faceAnalysisEnabled = settings.faceAnalysisEnabled,
                                        ocrEnabled = settings.ocrEnabled
                                    )
                                    updatedItems += res.updatedItem
                                    batchTags += res.tags
                                    photosDone++
                                    if (res.updatedItem.needsReview) reviewDelta++
                                }
                                MediaKind.VIDEO -> {
                                    val res = videoEngine.analyzeVideo(item, profile)
                                    updatedItems += res.updatedItem
                                    batchTags += res.tags
                                    videosDone++
                                    if (res.updatedItem.needsReview) reviewDelta++
                                }
                                MediaKind.AUDIO -> {
                                    val (upd, tags) = audioDocEngine.analyzeAudio(item)
                                    updatedItems += upd
                                    batchTags += tags
                                    audioDone++
                                }
                                MediaKind.DOCUMENT -> {
                                    val (upd, tags) = audioDocEngine.analyzeDocument(item)
                                    updatedItems += upd
                                    batchTags += tags
                                    docsDone++
                                    if (upd.needsReview) reviewDelta++
                                }
                            }
                        } catch (e: Exception) {
                            failedDelta++
                            updatedItems += item.copy(
                                isAnalyzed = true,
                                needsReview = true,
                                lastAnalyzedAt = System.currentTimeMillis()
                            )
                            scanDao.insertError(
                                ScanErrorEntity(
                                    sessionId = sessionId,
                                    mediaUri = item.contentUri,
                                    displayName = item.displayName,
                                    stage = "Analysis (${item.mediaKind})",
                                    errorMessage = e.localizedMessage ?: "Unreadable media item",
                                    occurredAt = System.currentTimeMillis()
                                )
                            )
                        }
                    }

                    val postTelemetry = resourceMonitor.snapshot()
                    val remainingAfter = (remainingBefore - updatedItems.size).coerceAtLeast(0)
                    session = session.copy(
                        currentStage = "Smart Tagging & Quality Check",
                        currentCategory = lastCat.replace('_', ' '),
                        photosAnalysed = session.photosAnalysed + photosDone,
                        videosAnalysed = session.videosAnalysed + videosDone,
                        audioAnalysed = session.audioAnalysed + audioDone,
                        documentsAnalysed = session.documentsAnalysed + docsDone,
                        tagsAssigned = session.tagsAssigned + batchTags.size,
                        needsReviewCount = session.needsReviewCount + reviewDelta,
                        failedCount = session.failedCount + failedDelta,
                        remainingCount = remainingAfter,
                        peakRamMb = max(session.peakRamMb, postTelemetry.appHeapUsedMb),
                        updatedAt = System.currentTimeMillis()
                    )
                    checkpoint = checkpoint.copy(
                        stage = STAGE_ANALYSIS,
                        lastProcessedMediaId = updatedItems.lastOrNull()?.mediaId,
                        committedCount = session.photosAnalysed + session.videosAnalysed +
                            session.audioAnalysed + session.documentsAnalysed,
                        updatedAt = System.currentTimeMillis()
                    )
                    repo.commitAnalysisBatch(updatedItems, batchTags, session, checkpoint)
                    ScanNotificationHelper.updateNotification(applicationContext, session)

                    // Release ML models between batches in Low RAM Mode
                    if (profile == ScanPerformanceProfile.LOW_RAM) {
                        photoEngine.releaseModels()
                        videoEngine.releaseModels()
                    }
                }

                checkpoint = checkpoint.copy(
                    stage = STAGE_DUPLICATES,
                    updatedAt = System.currentTimeMillis()
                )
                scanDao.upsertCheckpoint(checkpoint)
            }

            // 3. DUPLICATE DETECTION STAGE
            if (isStoppedOrPaused(scanDao, sessionId)) {
                markPausedOrStopped(scanDao, session)
                return Result.success()
            }

            session = session.copy(
                currentStage = "Duplicate Engines",
                currentCategory = "SHA-256 & Perceptual Hashing",
                updatedAt = System.currentTimeMillis()
            )
            scanDao.upsertSession(session)
            ScanNotificationHelper.updateNotification(applicationContext, session)

            val dupGroups = dupEngine.runAllEngines()

            // Record storage history snapshot for forecasting
            val storageSnap = StorageStatsProvider(applicationContext).readSnapshot()
            val kindRows = db.mediaItemDao().observeStorageByKind().first()
            val photoB = kindRows.firstOrNull { it.mediaKind == MediaKind.PHOTO.name }?.totalBytes ?: 0L
            val videoB = kindRows.firstOrNull { it.mediaKind == MediaKind.VIDEO.name }?.totalBytes ?: 0L
            val audioB = kindRows.firstOrNull { it.mediaKind == MediaKind.AUDIO.name }?.totalBytes ?: 0L
            val docB = kindRows.firstOrNull { it.mediaKind == MediaKind.DOCUMENT.name }?.totalBytes ?: 0L
            val dupSavings = db.duplicateDao().observeTotalPotentialSavings().first()
            db.vaultMetaDao().insertStorageHistory(
                StorageHistoryEntity(
                    timestamp = System.currentTimeMillis(),
                    totalBytes = storageSnap.primaryTotalBytes,
                    usedBytes = storageSnap.primaryUsedBytes,
                    freeBytes = storageSnap.primaryFreeBytes,
                    photoBytes = photoB,
                    videoBytes = videoB,
                    audioBytes = audioB,
                    documentBytes = docB,
                    duplicateBytes = dupSavings
                )
            )

            val finalStatus = when {
                permissionStatus.isPartialVisualAccess -> ScanStatus.PARTIAL
                session.needsReviewCount > 0 -> ScanStatus.NEEDS_REVIEW
                else -> ScanStatus.COMPLETED
            }
            val doneSession = session.copy(
                status = finalStatus.name,
                currentStage = "Completed",
                currentCategory = "All Libraries",
                duplicatesFound = dupGroups,
                remainingCount = 0,
                endedAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
            scanDao.upsertSession(doneSession)
            ScanNotificationHelper.updateNotification(applicationContext, doneSession)
            return Result.success()
        } catch (e: Exception) {
            val interrupted = session.copy(
                status = ScanStatus.INTERRUPTED.name,
                currentStage = "Interrupted (Checkpoint Saved)",
                updatedAt = System.currentTimeMillis()
            )
            scanDao.upsertSession(interrupted)
            scanDao.insertError(
                ScanErrorEntity(
                    sessionId = sessionId,
                    mediaUri = "",
                    displayName = "Scanner Worker",
                    stage = session.currentStage,
                    errorMessage = e.localizedMessage ?: "Worker interrupted",
                    occurredAt = System.currentTimeMillis()
                )
            )
            ScanNotificationHelper.updateNotification(applicationContext, interrupted)
            return if (runAttemptCount < 3) Result.retry() else Result.failure()
        } finally {
            photoEngine.releaseModels()
            videoEngine.releaseModels()
        }
    }

    private suspend fun isStoppedOrPaused(scanDao: com.example.data.db.ScanStateDao, sessionId: String): Boolean {
        if (isStopped) return true
        val latest = scanDao.getSession(sessionId) ?: return false
        return latest.status == ScanStatus.PAUSED.name || latest.status == ScanStatus.FAILED.name
    }

    private suspend fun markPausedOrStopped(scanDao: com.example.data.db.ScanStateDao, session: ScanSessionEntity) {
        val current = scanDao.getSession(session.sessionId)
        val status = if (current?.status == ScanStatus.FAILED.name) {
            ScanStatus.FAILED.name
        } else if (current?.status == ScanStatus.PAUSED.name) {
            ScanStatus.PAUSED.name
        } else {
            ScanStatus.INTERRUPTED.name
        }
        val updated = (current ?: session).copy(
            status = status,
            updatedAt = System.currentTimeMillis()
        )
        scanDao.upsertSession(updated)
        ScanNotificationHelper.updateNotification(applicationContext, updated)
    }

    private fun hasAccess(kind: MediaKind, status: com.example.engine.permissions.MediaPermissionStatus): Boolean {
        return when (kind) {
            MediaKind.PHOTO -> status.hasImages
            MediaKind.VIDEO -> status.hasVideos
            MediaKind.AUDIO -> status.hasAudio
            MediaKind.DOCUMENT -> status.hasAnyMediaAccess
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "sonic_ai_media_scan_unique"
        const val KEY_SESSION_ID = "key_session_id"
        const val KEY_FORCE_RESCAN = "key_force_rescan"

        private const val STAGE_DISCOVERY = "DISCOVERY"
        private const val STAGE_ANALYSIS = "ANALYSIS"
        private const val STAGE_DUPLICATES = "DUPLICATES"
    }
}
