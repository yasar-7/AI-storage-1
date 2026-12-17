package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.Coil
import coil.ImageLoader
import coil.memory.MemoryCache
import com.example.core.security.AppLockManager
import com.example.core.security.configureAppCheck
import com.example.engine.permissions.MediaPermissionManager
import com.example.ui.components.MediaInspectorSheet
import com.example.ui.components.SonicActionButton
import com.example.ui.components.SonicBackdrop
import com.example.ui.components.SonicGlassCard
import com.example.ui.screens.CleanupScreen
import com.example.ui.screens.ExploreScreen
import com.example.ui.screens.StudioAndAiScreen
import com.example.ui.screens.VaultDashboardScreen
import com.example.ui.screens.WhatsAppScreen
import com.example.ui.theme.SonicStorageTheme
import com.example.ui.viewmodel.SonicStorageViewModel

private enum class SonicTab(val label: String, val icon: ImageVector, val testTag: String) {
    VAULT("Vault", Icons.Filled.Storage, "nav_vault"),
    EXPLORE("Explore", Icons.Filled.Explore, "nav_explore"),
    WHATSAPP("WhatsApp", Icons.Filled.Chat, "nav_whatsapp"),
    CLEANUP("Cleanup", Icons.Filled.CleaningServices, "nav_cleanup"),
    STUDIO("Studio", Icons.Filled.AutoAwesome, "nav_studio")
}

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)

        // Configure Low-RAM Coil ImageLoader (caps memory cache to 12% of heap)
        val imageLoader = ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.12)
                    .build()
            }
            .allowRgb565(true)
            .crossfade(false)
            .build()
        Coil.setImageLoader(imageLoader)

        enableEdgeToEdge()

        setContent {
            val vm: SonicStorageViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            val isLocked by vm.isLocked.collectAsStateWithLifecycle()

            LaunchedEffect(Unit) {
                vm.initializeAppLockOnLaunch()
            }

            SonicStorageTheme(settings = settings) {
                if (isLocked) {
                    AppLockGate(
                        onUnlockClick = {
                            AppLockManager.promptUnlock(
                                activity = this@MainActivity,
                                onSuccess = { vm.unlockApp() },
                                onError = { /* Stay locked until authenticated */ }
                            )
                        }
                    )
                } else {
                    SonicStorageRoot(vm = vm)
                }
            }
        }
    }
}

@Composable
private fun AppLockGate(onUnlockClick: () -> Unit) {
    SonicBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            SonicGlassCard {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = "Locked",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("Sonic AI Storage Locked", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Authenticate with your fingerprint, face, or device PIN to access your storage intelligence.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(16.dp))
                    SonicActionButton(text = "Unlock Vault", onClick = onUnlockClick)
                }
            }
        }
    }
}

@Composable
private fun SonicStorageRoot(vm: SonicStorageViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var currentTabIdx by rememberSaveable { mutableIntStateOf(0) }
    var exploreInitialSubTab by rememberSaveable { mutableIntStateOf(0) }

    val settings by vm.settings.collectAsStateWithLifecycle()
    val aiConfig by vm.aiConfig.collectAsStateWithLifecycle()
    val telemetry by vm.telemetry.collectAsStateWithLifecycle()
    val storageSnapshot by vm.storageSnapshot.collectAsStateWithLifecycle()
    val permissionStatus by vm.permissionStatus.collectAsStateWithLifecycle()
    val scanSession by vm.latestScanSession.collectAsStateWithLifecycle()
    val storageByKind by vm.storageByKind.collectAsStateWithLifecycle()
    val duplicateSavingsBytes by vm.duplicateSavingsBytes.collectAsStateWithLifecycle()
    val needsReviewCount by vm.needsReviewCount.collectAsStateWithLifecycle()
    val accessibleCount by vm.accessibleCount.collectAsStateWithLifecycle()
    val totalTagCount by vm.totalTagCount.collectAsStateWithLifecycle()
    val scanHistory by vm.scanHistory.collectAsStateWithLifecycle()
    val storageHistory by vm.storageHistory.collectAsStateWithLifecycle()
    val photoAlbums by vm.photoAlbums.collectAsStateWithLifecycle()
    val videoAlbums by vm.videoAlbums.collectAsStateWithLifecycle()
    val audioAlbums by vm.audioAlbums.collectAsStateWithLifecycle()
    val documentAlbums by vm.documentAlbums.collectAsStateWithLifecycle()
    val whatsAppAlbums by vm.whatsAppAlbums.collectAsStateWithLifecycle()
    val topTags by vm.topTags.collectAsStateWithLifecycle()
    val faceGroups by vm.faceGroups.collectAsStateWithLifecycle()
    val needsReviewItems by vm.needsReviewItems.collectAsStateWithLifecycle()
    val favouriteMedia by vm.favouriteMedia.collectAsStateWithLifecycle()
    val protectedMedia by vm.protectedMedia.collectAsStateWithLifecycle()
    val duplicateGroups by vm.duplicateGroups.collectAsStateWithLifecycle()
    val largeFiles by vm.largeFiles.collectAsStateWithLifecycle()
    val oldDownloads by vm.oldDownloads.collectAsStateWithLifecycle()
    val apkFiles by vm.apkFiles.collectAsStateWithLifecycle()
    val corruptedFiles by vm.corruptedFiles.collectAsStateWithLifecycle()
    val emptyFolders by vm.emptyFolders.collectAsStateWithLifecycle()
    val thumbnailCacheBytes by vm.thumbnailCacheBytes.collectAsStateWithLifecycle()
    val safFolders by vm.safFolders.collectAsStateWithLifecycle()
    val unresolvedErrors by vm.unresolvedErrors.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val searchResults by vm.searchResults.collectAsStateWithLifecycle()
    val timelineGranularity by vm.timelineGranularity.collectAsStateWithLifecycle()
    val timelineBuckets by vm.timelineBuckets.collectAsStateWithLifecycle()
    val inspectedItem by vm.inspectedItem.collectAsStateWithLifecycle()
    val inspectedTags by vm.inspectedTags.collectAsStateWithLifecycle()
    val favouriteIds by vm.favouriteIds.collectAsStateWithLifecycle()
    val protectedIds by vm.protectedIds.collectAsStateWithLifecycle()
    val pendingIntentSender by vm.pendingIntentSender.collectAsStateWithLifecycle()
    val statusBanner by vm.statusBanner.collectAsStateWithLifecycle()
    val aiMessages by vm.aiMessages.collectAsStateWithLifecycle()
    val aiBusy by vm.aiBusy.collectAsStateWithLifecycle()
    val providerCheckResult by vm.providerCheckResult.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.dismissBanner()
        }
    }

    // Back button from secondary tabs returns to Vault dashboard cleanly
    BackHandler(enabled = currentTabIdx != 0) {
        currentTabIdx = 0
    }

    // Media & Notification Runtime Permissions
    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        vm.refreshPermissionsAndStorage()
    }

    // OS MediaStore.createDeleteRequest confirmation launcher
    val deleteRequestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        vm.onSystemDeleteConfirmationResult(result.resultCode == android.app.Activity.RESULT_OK)
    }

    LaunchedEffect(pendingIntentSender) {
        val sender = pendingIntentSender ?: return@LaunchedEffect
        deleteRequestLauncher.launch(IntentSenderRequest.Builder(sender).build())
    }

    // SAF Folder Picker for WhatsApp/Legacy/Custom folders
    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val doc = DocumentFile.fromTreeUri(context, uri)
            vm.addSafFolder(uri, doc?.name ?: "Selected Folder")
        }
    }

    // Zero-permission Photo Picker for Theme Studio Gallery Wallpaper
    val wallpaperPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            vm.updateGalleryBackground(uri.toString())
        }
    }

    val requestAllPermissions = {
        val perms = buildList {
            addAll(MediaPermissionManager.requiredMediaPermissions())
            MediaPermissionManager.notificationPermissionIfNeeded()?.let { add(it) }
        }.toTypedArray()
        permissionsLauncher.launch(perms)
    }

    SonicBackdrop {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar {
                            SonicTab.entries.forEachIndexed { idx, tab ->
                                NavigationBarItem(
                                    selected = currentTabIdx == idx,
                                    onClick = { currentTabIdx = idx },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label, maxLines = 1) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail {
                            SonicTab.entries.forEachIndexed { idx, tab ->
                                NavigationRailItem(
                                    selected = currentTabIdx == idx,
                                    onClick = { currentTabIdx = idx },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        when (SonicTab.entries[currentTabIdx]) {
                            SonicTab.VAULT -> VaultDashboardScreen(
                                storageSnapshot = storageSnapshot,
                                telemetry = telemetry,
                                permissionStatus = permissionStatus,
                                scanSession = scanSession,
                                storageByKind = storageByKind,
                                duplicateSavingsBytes = duplicateSavingsBytes,
                                needsReviewCount = needsReviewCount,
                                accessibleCount = accessibleCount,
                                totalTagCount = totalTagCount,
                                scanHistory = scanHistory,
                                storageHistory = storageHistory,
                                activeProfile = settings.scanProfile,
                                onRequestPermissions = requestAllPermissions,
                                onStartScan = { full ->
                                    if (!permissionStatus.hasAnyMediaAccess) {
                                        requestAllPermissions()
                                    } else {
                                        vm.startScan(full)
                                    }
                                },
                                onPauseScan = { vm.pauseScan() },
                                onResumeScan = { vm.resumeScan() },
                                onCancelScan = { vm.cancelScan() },
                                onOpenNeedsReview = {
                                    exploreInitialSubTab = 5
                                    currentTabIdx = SonicTab.EXPLORE.ordinal
                                },
                                onOpenCleanup = {
                                    currentTabIdx = SonicTab.CLEANUP.ordinal
                                }
                            )

                            SonicTab.EXPLORE -> ExploreScreen(
                                searchQuery = searchQuery,
                                searchResults = searchResults,
                                photoAlbums = photoAlbums,
                                videoAlbums = videoAlbums,
                                audioAlbums = audioAlbums,
                                documentAlbums = documentAlbums,
                                topTags = topTags,
                                faceGroups = faceGroups,
                                needsReviewItems = needsReviewItems,
                                favouriteMedia = favouriteMedia,
                                protectedMedia = protectedMedia,
                                timelineGranularity = timelineGranularity,
                                timelineBuckets = timelineBuckets,
                                observeAlbumItems = vm::observeAlbumItems,
                                observeTagItems = vm::observeTagItems,
                                observeFaceGroupItems = vm::observeFaceGroupMedia,
                                onSearchChange = vm::runSearch,
                                onTimelineGranularityChange = vm::setTimelineGranularity,
                                onInspectMedia = vm::inspectMedia,
                                onRenameFaceGroup = vm::renameFaceGroup,
                                onMergeFaceGroups = vm::mergeFaceGroups,
                                initialTab = exploreInitialSubTab
                            )

                            SonicTab.WHATSAPP -> WhatsAppScreen(
                                whatsAppAlbums = whatsAppAlbums,
                                safFolders = safFolders,
                                observeAlbumItems = vm::observeAlbumItems,
                                onPickSafFolder = { safTreeLauncher.launch(null) },
                                onRemoveSafFolder = vm::removeSafFolder,
                                onInspectMedia = vm::inspectMedia
                            )

                            SonicTab.CLEANUP -> CleanupScreen(
                                duplicateGroups = duplicateGroups,
                                duplicateSavingsBytes = duplicateSavingsBytes,
                                largeFiles = largeFiles,
                                oldDownloads = oldDownloads,
                                apkFiles = apkFiles,
                                corruptedFiles = corruptedFiles,
                                emptyFolders = emptyFolders,
                                thumbnailCacheBytes = thumbnailCacheBytes,
                                loadDuplicateMembers = vm::getDuplicateGroupDetails,
                                onScanEmptyFolders = vm::scanEmptyFolders,
                                onClearCache = vm::clearThumbnailCache,
                                onRequestDelete = vm::requestDeleteItems,
                                onInspectMedia = vm::inspectMedia
                            )

                            SonicTab.STUDIO -> StudioAndAiScreen(
                                settings = settings,
                                aiConfig = aiConfig,
                                aiMessages = aiMessages,
                                aiBusy = aiBusy,
                                providerCheckResult = providerCheckResult,
                                telemetry = telemetry,
                                unresolvedErrors = unresolvedErrors,
                                onSendAiMessage = vm::sendAiMessage,
                                onSelectAiProvider = vm::setAiProvider,
                                onSaveProviderKey = vm::saveProviderKey,
                                onSaveProviderEndpoints = vm::saveProviderEndpoints,
                                onToggleAiFreeOnly = vm::setAiFreeOnly,
                                onToggleAiConsent = vm::setAiMetadataConsent,
                                onTestProvider = vm::testProviderConnection,
                                onUpdateSurfaceMode = vm::updateSurfaceMode,
                                onUpdateAccent = vm::updateAccent,
                                onUpdateCornerStyle = vm::updateCornerStyle,
                                onUpdateButtonStyle = vm::updateButtonStyle,
                                onUpdateFontChoice = vm::updateFontChoice,
                                onUpdateAnimationPreset = vm::updateAnimationPreset,
                                onUpdateGlassOpacity = vm::updateGlassOpacity,
                                onPickGalleryBackground = {
                                    wallpaperPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onClearGalleryBackground = { vm.updateGalleryBackground(null) },
                                onApplyThemePack = vm::applyThemePack,
                                onImportSettingsJson = vm::importSettingsJson,
                                onUpdateScanProfile = vm::updateScanProfile,
                                onUpdateChargingOnly = vm::updateChargingOnly,
                                onUpdateWifiOnlyAi = vm::updateWifiOnlyAi,
                                onUpdateFaceAnalysis = vm::updateFaceAnalysis,
                                onUpdateOcrEnabled = vm::updateOcrEnabled,
                                onUpdateAppLock = vm::updateAppLockEnabled,
                                onUpdatePauseLowBattery = vm::updatePauseLowBattery,
                                onUpdatePauseThermal = vm::updatePauseThermal,
                                onRetryFailedItems = vm::retryFailedItems,
                                onExportReport = vm::exportAndShareReport,
                                onClearDatabase = vm::clearScanDatabase
                            )
                        }
                    }
                }
            }
        }
    }

    inspectedItem?.let { item ->
        MediaInspectorSheet(
            item = item,
            tags = inspectedTags,
            isFavourite = item.mediaId in favouriteIds,
            isProtected = item.mediaId in protectedIds,
            onDismiss = { vm.inspectMedia(null) },
            onToggleFavourite = { vm.toggleFavourite(item.mediaId) },
            onToggleProtected = { vm.toggleProtected(item.mediaId) },
            onAddTag = { tag, cat -> vm.addUserTag(item.mediaId, tag, cat) },
            onRejectTag = { tag -> vm.rejectTag(item.mediaId, tag) },
            onCorrectSource = { newAlbum -> vm.correctSourceAlbum(item.mediaId, newAlbum) },
            onRename = { newName -> vm.renameMedia(item, newName) },
            onDelete = { vm.requestDeleteItems(listOf(item), overrideProtected = true) }
        )
    }
}
