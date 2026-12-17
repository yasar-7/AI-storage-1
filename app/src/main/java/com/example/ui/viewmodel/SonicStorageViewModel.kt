package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.device.DeviceResourceMonitor
import com.example.core.device.DeviceTelemetry
import com.example.core.device.RealDeviceStorageSnapshot
import com.example.core.device.StorageStatsProvider
import com.example.core.device.formatBytes
import com.example.data.db.AlbumSummaryRow
import com.example.data.db.DuplicateGroupEntity
import com.example.data.db.FaceGroupEntity
import com.example.data.db.KindStorageRow
import com.example.data.db.MediaItemEntity
import com.example.data.db.MediaKind
import com.example.data.db.MediaTagEntity
import com.example.data.db.SafFolderEntity
import com.example.data.db.ScanErrorEntity
import com.example.data.db.ScanSessionEntity
import com.example.data.db.SonicDatabase
import com.example.data.db.StorageHistoryEntity
import com.example.data.db.TagCategory
import com.example.data.db.TagSummaryRow
import com.example.data.db.UserCorrectionEntity
import com.example.data.preferences.AiProviderConfigState
import com.example.data.preferences.AiProviderConfigStore
import com.example.data.preferences.AiProviderType
import com.example.data.preferences.ScanPerformanceProfile
import com.example.data.preferences.SonicAccentPreset
import com.example.data.preferences.SonicAnimationPreset
import com.example.data.preferences.SonicButtonStyle
import com.example.data.preferences.SonicCornerStyle
import com.example.data.preferences.SonicSettingsState
import com.example.data.preferences.SonicSurfaceMode
import com.example.data.preferences.SonicThemePack
import com.example.data.preferences.ThemeSettingsStore
import com.example.data.repository.MediaVaultRepository
import com.example.engine.ai.AiAssistantService
import com.example.engine.eraser.DeletionOutcome
import com.example.engine.eraser.EmptyFolderCandidate
import com.example.engine.eraser.SmartEraserEngine
import com.example.engine.permissions.MediaPermissionManager
import com.example.engine.permissions.MediaPermissionStatus
import com.example.engine.search.SmartSearchEngine
import com.example.engine.search.TimelineBucket
import com.example.engine.search.TimelineGranularity
import com.example.engine.worker.ScanCoordinator
import com.example.ui.theme.SonicFontChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val providerLabel: String = "",
    val isOffline: Boolean = false
)

class SonicStorageViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val db = SonicDatabase.getInstance(appContext)
    private val repo = MediaVaultRepository(db)
    val settingsStore = ThemeSettingsStore(appContext)
    val aiConfigStore = AiProviderConfigStore(appContext)
    private val scanCoordinator = ScanCoordinator(appContext)
    private val resourceMonitor = DeviceResourceMonitor(appContext)
    private val storageStatsProvider = StorageStatsProvider(appContext)
    private val searchEngine = SmartSearchEngine(db)
    private val eraserEngine = SmartEraserEngine(appContext, db)
    private val aiService = AiAssistantService(appContext, db, aiConfigStore, settingsStore)

    val settings: StateFlow<SonicSettingsState> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, SonicSettingsState())

    val aiConfig: StateFlow<AiProviderConfigState> = aiConfigStore.stateFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AiProviderConfigState())

    val accessibleCount = repo.accessibleCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    val needsReviewCount = repo.needsReviewCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    val needsReviewItems = repo.needsReviewItems.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val storageByKind: StateFlow<List<KindStorageRow>> = repo.storageByKind
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val topTags: StateFlow<List<TagSummaryRow>> = repo.topTags
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val totalTagCount = repo.totalTagCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    val duplicateGroups: StateFlow<List<DuplicateGroupEntity>> = repo.duplicateGroups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val duplicateSavingsBytes = repo.duplicateSavingsBytes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)
    val latestScanSession: StateFlow<ScanSessionEntity?> = repo.latestScanSession
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val scanHistory: StateFlow<List<ScanSessionEntity>> = repo.scanHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val unresolvedErrors: StateFlow<List<ScanErrorEntity>> = repo.unresolvedErrors
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val favouriteIds = repo.favouriteIds.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val protectedIds = repo.protectedIds.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val favouriteMedia = repo.favouriteMedia.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val protectedMedia = repo.protectedMedia.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val faceGroups: StateFlow<List<FaceGroupEntity>> = repo.faceGroups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val safFolders: StateFlow<List<SafFolderEntity>> = repo.safFolders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val storageHistory: StateFlow<List<StorageHistoryEntity>> = repo.storageHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val corrections: StateFlow<List<UserCorrectionEntity>> = repo.corrections
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val thumbnailCacheBytes = repo.thumbnailCacheBytes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val photoAlbums: StateFlow<List<AlbumSummaryRow>> = repo.observeAlbums(MediaKind.PHOTO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val videoAlbums: StateFlow<List<AlbumSummaryRow>> = repo.observeAlbums(MediaKind.VIDEO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val audioAlbums: StateFlow<List<AlbumSummaryRow>> = repo.observeAlbums(MediaKind.AUDIO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val documentAlbums: StateFlow<List<AlbumSummaryRow>> = repo.observeAlbums(MediaKind.DOCUMENT)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val whatsAppAlbums: StateFlow<List<AlbumSummaryRow>> = repo.observeWhatsAppAlbums()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val largeFiles = repo.observeLargeFiles().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val corruptedFiles = repo.observeCorruptedFiles().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val apkFiles = repo.observeApks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val oldDownloads = repo.observeOldDownloads((System.currentTimeMillis() / 1000L) - (30L * 86_400L))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _telemetry = MutableStateFlow(resourceMonitor.snapshot())
    val telemetry: StateFlow<DeviceTelemetry> = _telemetry.asStateFlow()

    private val _storageSnapshot = MutableStateFlow(storageStatsProvider.readSnapshot())
    val storageSnapshot: StateFlow<RealDeviceStorageSnapshot> = _storageSnapshot.asStateFlow()

    private val _permissionStatus = MutableStateFlow(MediaPermissionManager.checkStatus(appContext))
    val permissionStatus: StateFlow<MediaPermissionStatus> = _permissionStatus.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<MediaItemEntity>>(emptyList())
    val searchResults: StateFlow<List<MediaItemEntity>> = _searchResults.asStateFlow()

    private val _timelineGranularity = MutableStateFlow(TimelineGranularity.MONTH)
    val timelineGranularity: StateFlow<TimelineGranularity> = _timelineGranularity.asStateFlow()

    private val _timelineBuckets = MutableStateFlow<List<TimelineBucket>>(emptyList())
    val timelineBuckets: StateFlow<List<TimelineBucket>> = _timelineBuckets.asStateFlow()

    private val _inspectedItem = MutableStateFlow<MediaItemEntity?>(null)
    val inspectedItem: StateFlow<MediaItemEntity?> = _inspectedItem.asStateFlow()

    private val _inspectedTags = MutableStateFlow<List<MediaTagEntity>>(emptyList())
    val inspectedTags: StateFlow<List<MediaTagEntity>> = _inspectedTags.asStateFlow()

    private val _emptyFolders = MutableStateFlow<List<EmptyFolderCandidate>>(emptyList())
    val emptyFolders: StateFlow<List<EmptyFolderCandidate>> = _emptyFolders.asStateFlow()

    private val _pendingDeleteIds = MutableStateFlow<List<String>>(emptyList())
    private val _pendingIntentSender = MutableStateFlow<IntentSender?>(null)
    val pendingIntentSender: StateFlow<IntentSender?> = _pendingIntentSender.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _aiMessages = MutableStateFlow(
        listOf(
            AiChatMessage(
                id = "welcome",
                isUser = false,
                text = "Sonic AI Storage Assistant is ready. Ask about large files, WhatsApp clutter, duplicate savings, or switch between Gemini, Groq, OpenRouter, Cloudflare Workers AI, and 100% Offline mode.",
                providerLabel = "Sonic Intelligence",
                isOffline = true
            )
        )
    )
    val aiMessages: StateFlow<List<AiChatMessage>> = _aiMessages.asStateFlow()

    private val _aiBusy = MutableStateFlow(false)
    val aiBusy: StateFlow<Boolean> = _aiBusy.asStateFlow()

    private val _providerCheckResult = MutableStateFlow<String?>(null)
    val providerCheckResult: StateFlow<String?> = _providerCheckResult.asStateFlow()

    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    private var telemetryJob: Job? = null

    init {
        viewModelScope.launch {
            settings.collect { state ->
                if (state.appLockEnabled && !_isLocked.value && accessibleCount.value == 0) {
                    // Only lock on initial launch if enabled
                }
            }
        }
        startTelemetryRefresh()
        refreshTimeline()
    }

    fun initializeAppLockOnLaunch() {
        viewModelScope.launch {
            if (settings.value.appLockEnabled) {
                _isLocked.value = true
            }
        }
    }

    fun unlockApp() {
        _isLocked.value = false
    }

    private fun startTelemetryRefresh() {
        telemetryJob?.cancel()
        telemetryJob = viewModelScope.launch(Dispatchers.IO) {
            while (true) {
                _telemetry.value = resourceMonitor.snapshot()
                _storageSnapshot.value = storageStatsProvider.readSnapshot()
                _permissionStatus.value = MediaPermissionManager.checkStatus(appContext)
                delay(4000L)
            }
        }
    }

    fun refreshPermissionsAndStorage() {
        viewModelScope.launch(Dispatchers.IO) {
            _permissionStatus.value = MediaPermissionManager.checkStatus(appContext)
            _storageSnapshot.value = storageStatsProvider.readSnapshot()
            _telemetry.value = resourceMonitor.snapshot()
        }
    }

    fun startScan(forceRescan: Boolean = false) {
        refreshPermissionsAndStorage()
        scanCoordinator.startNewScan(forceRescan)
    }

    fun resumeScan() {
        viewModelScope.launch { scanCoordinator.resumeScan() }
    }

    fun pauseScan() {
        viewModelScope.launch { scanCoordinator.pauseScan() }
    }

    fun cancelScan() {
        viewModelScope.launch { scanCoordinator.cancelScan() }
    }

    fun retryFailedItems() {
        viewModelScope.launch {
            db.scanStateDao().clearErrors()
            scanCoordinator.resumeScan()
            _statusBanner.value = "Retrying interrupted/failed items from checkpoint."
        }
    }

    fun addSafFolder(uri: Uri, displayName: String, purpose: String = "WhatsApp / Custom Media") {
        MediaPermissionManager.persistTreePermission(appContext, uri)
        viewModelScope.launch {
            db.vaultMetaDao().addSafFolder(
                SafFolderEntity(
                    treeUri = uri.toString(),
                    displayName = displayName,
                    purpose = purpose,
                    addedAt = System.currentTimeMillis()
                )
            )
            _statusBanner.value = "Linked SAF folder: $displayName. Run scan to index."
        }
    }

    fun removeSafFolder(uri: String) {
        viewModelScope.launch {
            db.vaultMetaDao().removeSafFolder(uri)
        }
    }

    fun runSearch(query: String) {
        _searchQuery.value = query
        viewModelScope.launch(Dispatchers.IO) {
            _searchResults.value = if (query.isBlank()) emptyList() else searchEngine.search(query)
        }
    }

    fun setTimelineGranularity(granularity: TimelineGranularity) {
        _timelineGranularity.value = granularity
        refreshTimeline()
    }

    fun refreshTimeline() {
        viewModelScope.launch(Dispatchers.IO) {
            val items = db.mediaItemDao().getAccessiblePaged(limit = 1500, offset = 0)
            _timelineBuckets.value = searchEngine.groupByTimeline(items, _timelineGranularity.value)
        }
    }

    fun observeAlbumItems(albumName: String) = repo.observeByAlbum(albumName)
    fun observeTagItems(tag: String) = repo.observeByTag(tag)
    fun observeKindItems(kind: MediaKind) = repo.observeByKind(kind)
    fun observeFaceGroupMedia(groupId: String) = repo.observeFaceGroupMedia(groupId)

    suspend fun getDuplicateGroupDetails(groupId: String): List<MediaItemEntity> =
        repo.getDuplicateMembers(groupId)

    fun inspectMedia(item: MediaItemEntity?) {
        _inspectedItem.value = item
        if (item == null) {
            _inspectedTags.value = emptyList()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _inspectedTags.value = db.mediaTagDao().getForMedia(item.mediaId)
        }
    }

    fun addUserTag(mediaId: String, tag: String, category: TagCategory) {
        viewModelScope.launch {
            repo.addUserTag(mediaId, tag, category)
            _inspectedTags.value = db.mediaTagDao().getForMedia(mediaId)
        }
    }

    fun rejectTag(mediaId: String, tag: String) {
        viewModelScope.launch {
            repo.rejectTag(mediaId, tag)
            _inspectedTags.value = db.mediaTagDao().getForMedia(mediaId)
        }
    }

    fun renameTag(mediaId: String, oldTag: String, newTag: String) {
        viewModelScope.launch {
            repo.renameTag(mediaId, oldTag, newTag)
            _inspectedTags.value = db.mediaTagDao().getForMedia(mediaId)
        }
    }

    fun correctSourceAlbum(mediaId: String, newAlbumName: String) {
        viewModelScope.launch {
            repo.correctSourceAlbum(mediaId, newAlbumName)
            _inspectedItem.value = db.mediaItemDao().getById(mediaId)
        }
    }

    fun toggleFavourite(mediaId: String) {
        viewModelScope.launch {
            val isFav = mediaId in favouriteIds.value
            repo.toggleFavourite(mediaId, !isFav)
        }
    }

    fun toggleProtected(mediaId: String) {
        viewModelScope.launch {
            val isProt = mediaId in protectedIds.value
            repo.toggleProtected(mediaId, !isProt)
        }
    }

    fun renameFaceGroup(groupId: String, name: String) {
        viewModelScope.launch { repo.renameFaceGroup(groupId, name) }
    }

    fun mergeFaceGroups(sourceId: String, targetId: String) {
        viewModelScope.launch { repo.mergeFaceGroups(sourceId, targetId) }
    }

    fun separateFromFaceGroup(mediaId: String, groupId: String) {
        viewModelScope.launch { repo.separateFromFaceGroup(mediaId, groupId) }
    }

    fun requestDeleteItems(items: List<MediaItemEntity>, overrideProtected: Boolean = false) {
        viewModelScope.launch {
            when (val outcome = eraserEngine.requestDeletion(items, overrideProtected)) {
                is DeletionOutcome.RequiresSystemConfirmation -> {
                    _pendingDeleteIds.value = outcome.pendingIds
                    _pendingIntentSender.value = outcome.intentSender
                }
                is DeletionOutcome.Completed -> {
                    _statusBanner.value = "Deleted ${outcome.deletedCount} item(s) • Freed ${formatBytes(outcome.freedBytes)}"
                    _inspectedItem.value = null
                    refreshPermissionsAndStorage()
                }
                is DeletionOutcome.BlockedProtected -> {
                    _statusBanner.value = outcome.message
                }
                is DeletionOutcome.Failed -> {
                    _statusBanner.value = outcome.message
                }
            }
        }
    }

    fun onSystemDeleteConfirmationResult(confirmed: Boolean) {
        val ids = _pendingDeleteIds.value
        _pendingIntentSender.value = null
        _pendingDeleteIds.value = emptyList()
        viewModelScope.launch {
            when (val outcome = eraserEngine.confirmSystemDeletionResult(confirmed, ids)) {
                is DeletionOutcome.Completed -> {
                    _statusBanner.value = "Confirmed deletion of ${outcome.deletedCount} file(s) • Freed ${formatBytes(outcome.freedBytes)}"
                    _inspectedItem.value = null
                    refreshPermissionsAndStorage()
                }
                is DeletionOutcome.Failed -> _statusBanner.value = outcome.message
                else -> Unit
            }
        }
    }

    fun renameMedia(item: MediaItemEntity, newName: String) {
        viewModelScope.launch {
            val ok = eraserEngine.renameMediaItem(item, newName)
            _statusBanner.value = if (ok) "Renamed to $newName" else "OS denied rename for this file."
            _inspectedItem.value = db.mediaItemDao().getById(item.mediaId)
        }
    }

    fun scanEmptyFolders() {
        viewModelScope.launch {
            _emptyFolders.value = eraserEngine.findEmptyFolders()
        }
    }

    fun clearThumbnailCache() {
        viewModelScope.launch {
            val freed = eraserEngine.clearAppThumbnailCache()
            _statusBanner.value = "Cleared app cache (${formatBytes(freed)})"
        }
    }

    fun clearScanDatabase() {
        viewModelScope.launch {
            repo.clearScanDatabase()
            _statusBanner.value = "Scan database cleared. Original device media was untouched."
        }
    }

    fun exportAndShareReport() {
        viewModelScope.launch {
            val uri = eraserEngine.exportScanReportJson()
            if (uri != null) {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(Intent.createChooser(share, "Export Sonic Scan Report").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } else {
                _statusBanner.value = "Failed to export scan report."
            }
        }
    }

    fun importSettingsJson(json: String) {
        val parsed = SonicSettingsState.fromJsonString(json)
        if (parsed != null) {
            viewModelScope.launch {
                settingsStore.update { parsed }
                _statusBanner.value = "Imported Sonic settings & theme configuration."
            }
        } else {
            _statusBanner.value = "Invalid Sonic settings JSON."
        }
    }

    fun applyThemePack(pack: SonicThemePack) {
        viewModelScope.launch { settingsStore.applyPack(pack) }
    }

    fun updateSurfaceMode(mode: SonicSurfaceMode) = viewModelScope.launch { settingsStore.update { it.copy(surfaceMode = mode) } }
    fun updateAccent(accent: SonicAccentPreset) = viewModelScope.launch { settingsStore.update { it.copy(accentPreset = accent) } }
    fun updateCornerStyle(corner: SonicCornerStyle) = viewModelScope.launch { settingsStore.update { it.copy(cornerStyle = corner) } }
    fun updateButtonStyle(btn: SonicButtonStyle) = viewModelScope.launch { settingsStore.update { it.copy(buttonStyle = btn) } }
    fun updateFontChoice(font: SonicFontChoice) = viewModelScope.launch { settingsStore.update { it.copy(fontChoice = font) } }
    fun updateAnimationPreset(anim: SonicAnimationPreset) = viewModelScope.launch { settingsStore.update { it.copy(animationPreset = anim) } }
    fun updateGlassOpacity(opacity: Float) = viewModelScope.launch { settingsStore.update { it.copy(glassOpacity = opacity) } }
    fun updateGalleryBackground(uri: String?) = viewModelScope.launch { settingsStore.update { it.copy(galleryBackgroundUri = uri) } }
    fun updateScanProfile(profile: ScanPerformanceProfile) = viewModelScope.launch { settingsStore.update { it.copy(scanProfile = profile) } }
    fun updateChargingOnly(enabled: Boolean) = viewModelScope.launch { settingsStore.update { it.copy(chargingOnlyDetailed = enabled) } }
    fun updateWifiOnlyAi(enabled: Boolean) = viewModelScope.launch { settingsStore.update { it.copy(wifiOnlyCloudAi = enabled) } }
    fun updateFaceAnalysis(enabled: Boolean) = viewModelScope.launch { settingsStore.update { it.copy(faceAnalysisEnabled = enabled) } }
    fun updateOcrEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.update { it.copy(ocrEnabled = enabled) } }
    fun updateAppLockEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.update { it.copy(appLockEnabled = enabled) } }
    fun updatePauseLowBattery(enabled: Boolean) = viewModelScope.launch { settingsStore.update { it.copy(pauseOnLowBattery = enabled) } }
    fun updatePauseThermal(enabled: Boolean) = viewModelScope.launch { settingsStore.update { it.copy(pauseOnThermalThrottle = enabled) } }

    // AI Assistant controls
    fun setAiProvider(provider: AiProviderType) = viewModelScope.launch {
        aiConfigStore.setProvider(provider)
        _providerCheckResult.value = null
    }

    fun setAiFreeOnly(enabled: Boolean) = viewModelScope.launch { aiConfigStore.setFreeOnlyMode(enabled) }
    fun setAiMetadataConsent(allowed: Boolean) = viewModelScope.launch { aiConfigStore.setAllowMetadataSharing(allowed) }
    fun saveProviderKey(provider: AiProviderType, key: String) {
        aiConfigStore.saveApiKey(provider, key)
        _statusBanner.value = "Saved encrypted API key for ${provider.displayName}."
    }

    fun saveProviderEndpoints(cfAccountId: String, customUrl: String, customModel: String) {
        viewModelScope.launch {
            aiConfigStore.updateEndpoints(cfAccountId, customUrl, customModel)
            _statusBanner.value = "Updated AI provider endpoints."
        }
    }

    fun testProviderConnection(provider: AiProviderType) {
        viewModelScope.launch {
            _providerCheckResult.value = "Checking ${provider.displayName}..."
            _providerCheckResult.value = aiService.checkProviderConnection(provider)
        }
    }

    fun sendAiMessage(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty() || _aiBusy.value) return
        val userMsg = AiChatMessage("u_${System.currentTimeMillis()}", true, trimmed)
        val replyId = "a_${System.currentTimeMillis() + 1}"
        _aiMessages.value = _aiMessages.value + userMsg + AiChatMessage(replyId, false, "Thinking...", "Sonic AI")
        _aiBusy.value = true

        viewModelScope.launch {
            val reply = aiService.ask(trimmed) { partial ->
                _aiMessages.value = _aiMessages.value.map { msg ->
                    if (msg.id == replyId) msg.copy(text = partial, providerLabel = "Streaming...") else msg
                }
            }
            _aiMessages.value = _aiMessages.value.map { msg ->
                if (msg.id == replyId) {
                    msg.copy(
                        text = reply.text,
                        providerLabel = reply.providerUsed,
                        isOffline = reply.isOfflineFallback
                    )
                } else msg
            }
            _aiBusy.value = false
        }
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }
}
