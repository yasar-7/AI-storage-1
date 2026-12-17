package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.device.DeviceTelemetry
import com.example.data.db.ScanErrorEntity
import com.example.data.preferences.AiProviderConfigState
import com.example.data.preferences.AiProviderType
import com.example.data.preferences.BuiltInThemeStoreCatalog
import com.example.data.preferences.ScanPerformanceProfile
import com.example.data.preferences.SonicAccentPreset
import com.example.data.preferences.SonicAnimationPreset
import com.example.data.preferences.SonicButtonStyle
import com.example.data.preferences.SonicCornerStyle
import com.example.data.preferences.SonicSettingsState
import com.example.data.preferences.SonicSurfaceMode
import com.example.data.preferences.SonicThemePack
import com.example.ui.components.SonicActionButton
import com.example.ui.components.SonicBadge
import com.example.ui.components.SonicGlassCard
import com.example.ui.components.SonicSectionHeader
import com.example.ui.theme.SonicAmber
import com.example.ui.theme.SonicCoral
import com.example.ui.theme.SonicEmerald
import com.example.ui.theme.SonicFontChoice
import com.example.ui.viewmodel.AiChatMessage

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioAndAiScreen(
    settings: SonicSettingsState,
    aiConfig: AiProviderConfigState,
    aiMessages: List<AiChatMessage>,
    aiBusy: Boolean,
    providerCheckResult: String?,
    telemetry: DeviceTelemetry,
    unresolvedErrors: List<ScanErrorEntity>,
    onSendAiMessage: (String) -> Unit,
    onSelectAiProvider: (AiProviderType) -> Unit,
    onSaveProviderKey: (AiProviderType, String) -> Unit,
    onSaveProviderEndpoints: (String, String, String) -> Unit,
    onToggleAiFreeOnly: (Boolean) -> Unit,
    onToggleAiConsent: (Boolean) -> Unit,
    onTestProvider: (AiProviderType) -> Unit,
    onUpdateSurfaceMode: (SonicSurfaceMode) -> Unit,
    onUpdateAccent: (SonicAccentPreset) -> Unit,
    onUpdateCornerStyle: (SonicCornerStyle) -> Unit,
    onUpdateButtonStyle: (SonicButtonStyle) -> Unit,
    onUpdateFontChoice: (SonicFontChoice) -> Unit,
    onUpdateAnimationPreset: (SonicAnimationPreset) -> Unit,
    onUpdateGlassOpacity: (Float) -> Unit,
    onPickGalleryBackground: () -> Unit,
    onClearGalleryBackground: () -> Unit,
    onApplyThemePack: (SonicThemePack) -> Unit,
    onImportSettingsJson: (String) -> Unit,
    onUpdateScanProfile: (ScanPerformanceProfile) -> Unit,
    onUpdateChargingOnly: (Boolean) -> Unit,
    onUpdateWifiOnlyAi: (Boolean) -> Unit,
    onUpdateFaceAnalysis: (Boolean) -> Unit,
    onUpdateOcrEnabled: (Boolean) -> Unit,
    onUpdateAppLock: (Boolean) -> Unit,
    onUpdatePauseLowBattery: (Boolean) -> Unit,
    onUpdatePauseThermal: (Boolean) -> Unit,
    onRetryFailedItems: () -> Unit,
    onExportReport: () -> Unit,
    onClearDatabase: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp)
    ) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("AI Assistant") }, icon = { Icon(Icons.Filled.AutoAwesome, null) })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Theme Studio") }, icon = { Icon(Icons.Filled.Palette, null) })
            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Settings") }, icon = { Icon(Icons.Filled.Settings, null) })
        }

        when (selectedTab) {
            0 -> AiAssistantTab(
                aiConfig = aiConfig,
                messages = aiMessages,
                aiBusy = aiBusy,
                providerCheckResult = providerCheckResult,
                onSend = onSendAiMessage,
                onSelectProvider = onSelectAiProvider,
                onSaveKey = onSaveProviderKey,
                onSaveEndpoints = onSaveProviderEndpoints,
                onToggleFreeOnly = onToggleAiFreeOnly,
                onToggleConsent = onToggleAiConsent,
                onTestProvider = onTestProvider
            )
            1 -> ThemeStudioTab(
                settings = settings,
                context = context,
                onUpdateSurfaceMode = onUpdateSurfaceMode,
                onUpdateAccent = onUpdateAccent,
                onUpdateCornerStyle = onUpdateCornerStyle,
                onUpdateButtonStyle = onUpdateButtonStyle,
                onUpdateFontChoice = onUpdateFontChoice,
                onUpdateAnimationPreset = onUpdateAnimationPreset,
                onUpdateGlassOpacity = onUpdateGlassOpacity,
                onPickGalleryBackground = onPickGalleryBackground,
                onClearGalleryBackground = onClearGalleryBackground,
                onApplyThemePack = onApplyThemePack,
                onImportSettingsJson = onImportSettingsJson
            )
            2 -> EngineSettingsTab(
                settings = settings,
                telemetry = telemetry,
                unresolvedErrors = unresolvedErrors,
                onUpdateScanProfile = onUpdateScanProfile,
                onUpdateChargingOnly = onUpdateChargingOnly,
                onUpdateWifiOnlyAi = onUpdateWifiOnlyAi,
                onUpdateFaceAnalysis = onUpdateFaceAnalysis,
                onUpdateOcrEnabled = onUpdateOcrEnabled,
                onUpdateAppLock = onUpdateAppLock,
                onUpdatePauseLowBattery = onUpdatePauseLowBattery,
                onUpdatePauseThermal = onUpdatePauseThermal,
                onRetryFailedItems = onRetryFailedItems,
                onExportReport = onExportReport,
                onClearDatabase = onClearDatabase
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiAssistantTab(
    aiConfig: AiProviderConfigState,
    messages: List<AiChatMessage>,
    aiBusy: Boolean,
    providerCheckResult: String?,
    onSend: (String) -> Unit,
    onSelectProvider: (AiProviderType) -> Unit,
    onSaveKey: (AiProviderType, String) -> Unit,
    onSaveEndpoints: (String, String, String) -> Unit,
    onToggleFreeOnly: (Boolean) -> Unit,
    onToggleConsent: (Boolean) -> Unit,
    onTestProvider: (AiProviderType) -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    var showProviderSheet by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SonicGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(aiConfig.activeProvider.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Requests: ${aiConfig.totalRequests} • Rate-limits: ${aiConfig.rateLimitHits} • ${aiConfig.lastStatusMessage}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { showProviderSheet = true }) { Text("Providers") }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Share local summary context with Cloud AI", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = aiConfig.allowMetadataSharing, onCheckedChange = onToggleConsent)
                    }
                    if (!providerCheckResult.isNullOrBlank()) {
                        SonicBadge(providerCheckResult, MaterialTheme.colorScheme.primary, Modifier.padding(top = 4.dp))
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                SonicGlassCard(
                    accentBorder = if (msg.isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else null
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            if (msg.isUser) "You" else msg.providerLabel.ifBlank { "Sonic AI" },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (msg.isUser) MaterialTheme.colorScheme.primary else SonicEmerald
                        )
                        if (!msg.isUser && msg.isOffline) {
                            SonicBadge("Offline", SonicAmber)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(msg.text, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Ask Sonic AI about storage or cleanup...") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("ai_chat_input"),
                singleLine = true
            )
            IconButton(
                enabled = !aiBusy && inputText.isNotBlank(),
                onClick = {
                    onSend(inputText)
                    inputText = ""
                },
                modifier = Modifier.testTag("ai_send_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send prompt")
            }
        }
    }

    if (showProviderSheet) {
        var keyDraft by remember { mutableStateOf("") }
        var cfAcctDraft by remember(aiConfig.cloudflareAccountId) { mutableStateOf(aiConfig.cloudflareAccountId) }
        var customUrlDraft by remember(aiConfig.customBaseUrl) { mutableStateOf(aiConfig.customBaseUrl) }
        var customModelDraft by remember(aiConfig.customModelId) { mutableStateOf(aiConfig.customModelId) }

        AlertDialog(
            onDismissRequest = { showProviderSheet = false },
            title = { Text("AI Providers & Quotas") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Free-only mode", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = aiConfig.freeOnlyMode, onCheckedChange = onToggleFreeOnly)
                        }
                    }
                    items(AiProviderType.entries) { provider ->
                        FilterChip(
                            selected = aiConfig.activeProvider == provider,
                            onClick = { onSelectProvider(provider) },
                            label = { Text("${provider.displayName} • ${provider.freeTierHint}") }
                        )
                    }
                    if (aiConfig.activeProvider.requiresApiKey) {
                        item {
                            OutlinedTextField(
                                value = keyDraft,
                                onValueChange = { keyDraft = it },
                                label = { Text("${aiConfig.activeProvider.displayName} API Key") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextButton(onClick = {
                                onSaveKey(aiConfig.activeProvider, keyDraft)
                                keyDraft = ""
                            }) {
                                Icon(Icons.Filled.Key, contentDescription = null)
                                Text(" Save Key in Android Keystore")
                            }
                        }
                    }
                    if (aiConfig.activeProvider == AiProviderType.CLOUDFLARE_WORKERS_AI) {
                        item {
                            OutlinedTextField(
                                value = cfAcctDraft,
                                onValueChange = { cfAcctDraft = it },
                                label = { Text("Cloudflare Account ID") },
                                singleLine = true
                            )
                        }
                    }
                    if (aiConfig.activeProvider == AiProviderType.OPENAI_COMPATIBLE) {
                        item {
                            OutlinedTextField(
                                value = customUrlDraft,
                                onValueChange = { customUrlDraft = it },
                                label = { Text("Base URL (https://.../v1)") },
                                singleLine = true
                            )
                        }
                    }
                    if (aiConfig.activeProvider != AiProviderType.GEMINI_FIREBASE && aiConfig.activeProvider != AiProviderType.LOCAL_OFFLINE) {
                        item {
                            OutlinedTextField(
                                value = customModelDraft,
                                onValueChange = { customModelDraft = it },
                                label = { Text("Model ID (default: ${aiConfig.activeProvider.defaultModel})") },
                                singleLine = true
                            )
                            TextButton(onClick = {
                                onSaveEndpoints(cfAcctDraft, customUrlDraft, customModelDraft)
                            }) { Text("Save Endpoint & Model") }
                        }
                    }
                    item {
                        SonicActionButton(
                            text = "Test Availability",
                            onClick = { onTestProvider(aiConfig.activeProvider) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showProviderSheet = false }) { Text("Done") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemeStudioTab(
    settings: SonicSettingsState,
    context: Context,
    onUpdateSurfaceMode: (SonicSurfaceMode) -> Unit,
    onUpdateAccent: (SonicAccentPreset) -> Unit,
    onUpdateCornerStyle: (SonicCornerStyle) -> Unit,
    onUpdateButtonStyle: (SonicButtonStyle) -> Unit,
    onUpdateFontChoice: (SonicFontChoice) -> Unit,
    onUpdateAnimationPreset: (SonicAnimationPreset) -> Unit,
    onUpdateGlassOpacity: (Float) -> Unit,
    onPickGalleryBackground: () -> Unit,
    onClearGalleryBackground: () -> Unit,
    onApplyThemePack: (SonicThemePack) -> Unit,
    onImportSettingsJson: (String) -> Unit
) {
    var showImportDialog by remember { mutableStateOf(false) }
    var importJsonText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Live Preview Card
        item {
            SonicSectionHeader("Live Theme Preview", "Updates immediately across the entire app")
            SonicGlassCard(accentBorder = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)) {
                Text("Sonic Liquid Glass Card", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Surface: ${settings.surfaceMode.label} • Font: ${settings.fontChoice.label} • Shape: ${settings.cornerStyle.label}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(10.dp))
                SonicActionButton(text = "Sample Action Button", onClick = {})
            }
        }

        // Theme & Animation Store Packs
        item {
            SonicSectionHeader("Sonic Theme Store", "Curated themes & low-RAM animation packs")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BuiltInThemeStoreCatalog.packs.forEach { pack ->
                    SonicGlassCard(onClick = { onApplyThemePack(pack) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pack.name, style = MaterialTheme.typography.titleMedium)
                                Text(pack.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            SonicBadge("Apply", Color(pack.accent.primaryHex))
                        }
                    }
                }
            }
        }

        item {
            SonicGlassCard {
                Text("Surface Mode", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SonicSurfaceMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.surfaceMode == mode,
                            onClick = { onUpdateSurfaceMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Accent Palette", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SonicAccentPreset.entries.forEach { preset ->
                        val selected = settings.accentPreset == preset
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(preset.primaryHex))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) Color.White else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { onUpdateAccent(preset) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) Icon(Icons.Filled.CheckCircle, contentDescription = preset.label, tint = Color.Black)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Typography", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SonicFontChoice.entries.forEach { font ->
                        FilterChip(selected = settings.fontChoice == font, onClick = { onUpdateFontChoice(font) }, label = { Text(font.label) })
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Corner Shapes", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SonicCornerStyle.entries.forEach { corner ->
                        FilterChip(selected = settings.cornerStyle == corner, onClick = { onUpdateCornerStyle(corner) }, label = { Text(corner.label) })
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Button Style", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SonicButtonStyle.entries.forEach { btn ->
                        FilterChip(selected = settings.buttonStyle == btn, onClick = { onUpdateButtonStyle(btn) }, label = { Text(btn.label) })
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Animation Store Preset", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SonicAnimationPreset.entries.forEach { anim ->
                        FilterChip(selected = settings.animationPreset == anim, onClick = { onUpdateAnimationPreset(anim) }, label = { Text(anim.label) })
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Glass Opacity (${(settings.glassOpacity * 100).toInt()}%)", style = MaterialTheme.typography.titleMedium)
                Slider(
                    value = settings.glassOpacity,
                    onValueChange = onUpdateGlassOpacity,
                    valueRange = 0.40f..0.95f
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SonicActionButton(
                        text = "Gallery Wallpaper",
                        icon = Icons.Filled.Image,
                        onClick = onPickGalleryBackground,
                        modifier = Modifier.weight(1f)
                    )
                    if (settings.galleryBackgroundUri != null) {
                        TextButton(onClick = onClearGalleryBackground) { Text("Clear") }
                    }
                }
            }
        }

        // JSON Theme & Settings Export / Import
        item {
            SonicGlassCard {
                Text("Theme & Settings JSON Backup", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SonicActionButton(
                        text = "Copy JSON",
                        icon = Icons.Filled.Upload,
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Sonic Theme JSON", settings.toJsonString()))
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SonicActionButton(
                        text = "Import JSON",
                        icon = Icons.Filled.Download,
                        onClick = { showImportDialog = true },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Sonic JSON") },
            text = {
                OutlinedTextField(
                    value = importJsonText,
                    onValueChange = { importJsonText = it },
                    label = { Text("Paste exported JSON") },
                    minLines = 4
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onImportSettingsJson(importJsonText)
                    showImportDialog = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun EngineSettingsTab(
    settings: SonicSettingsState,
    telemetry: DeviceTelemetry,
    unresolvedErrors: List<ScanErrorEntity>,
    onUpdateScanProfile: (ScanPerformanceProfile) -> Unit,
    onUpdateChargingOnly: (Boolean) -> Unit,
    onUpdateWifiOnlyAi: (Boolean) -> Unit,
    onUpdateFaceAnalysis: (Boolean) -> Unit,
    onUpdateOcrEnabled: (Boolean) -> Unit,
    onUpdateAppLock: (Boolean) -> Unit,
    onUpdatePauseLowBattery: (Boolean) -> Unit,
    onUpdatePauseThermal: (Boolean) -> Unit,
    onRetryFailedItems: () -> Unit,
    onExportReport: () -> Unit,
    onClearDatabase: () -> Unit
) {
    var settingsQuery by remember { mutableStateOf("") }
    var showClearDbConfirm by remember { mutableStateOf(false) }

    val q = settingsQuery.trim().lowercase()
    fun matches(title: String) = q.isBlank() || q in title.lowercase()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = settingsQuery,
                onValueChange = { settingsQuery = it },
                placeholder = { Text("Search settings (e.g., RAM, face, OCR, lock, battery)...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (matches("Performance Profile Low RAM Balanced Detailed")) {
            item {
                SonicSectionHeader("Performance Profile", "Tuned for ${telemetry.totalRamMb} MB RAM device")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScanPerformanceProfile.entries.forEach { profile ->
                        SonicGlassCard(
                            onClick = { onUpdateScanProfile(profile) },
                            accentBorder = if (settings.scanProfile == profile) MaterialTheme.colorScheme.primary else null
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(profile.label, style = MaterialTheme.typography.titleMedium)
                                if (settings.scanProfile == profile) {
                                    SonicBadge("Active", SonicEmerald)
                                }
                            }
                            Text(profile.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item {
            SonicGlassCard {
                if (matches("Charging only Detailed mode")) {
                    SettingToggleRow("Charging-Only Detailed Analysis", settings.chargingOnlyDetailed, onUpdateChargingOnly)
                }
                if (matches("Wi-Fi only Cloud AI")) {
                    SettingToggleRow("Wi-Fi Only Cloud AI", settings.wifiOnlyCloudAi, onUpdateWifiOnlyAi)
                }
                if (matches("Low Battery Guard")) {
                    SettingToggleRow("Pause Scan on Low Battery (<=12%)", settings.pauseOnLowBattery, onUpdatePauseLowBattery)
                }
                if (matches("Thermal Overheat Throttle Guard")) {
                    SettingToggleRow("Pause Scan on Thermal Throttling", settings.pauseOnThermalThrottle, onUpdatePauseThermal)
                }
                if (matches("Local Face Analysis People Grouping")) {
                    SettingToggleRow("Local Face Analysis & Grouping", settings.faceAnalysisEnabled, onUpdateFaceAnalysis)
                }
                if (matches("OCR Document Text Detection")) {
                    SettingToggleRow("Optional Local OCR Document Detection", settings.ocrEnabled, onUpdateOcrEnabled)
                }
                if (matches("App Lock Biometric Fingerprint PIN Security")) {
                    SettingToggleRow("App Lock (Biometric / Device PIN)", settings.appLockEnabled, onUpdateAppLock)
                }
            }
        }

        if (matches("Errors Checkpoints Recovery Failed Items")) {
            item {
                SonicGlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.BugReport, contentDescription = null, tint = if (unresolvedErrors.isEmpty()) SonicEmerald else SonicAmber)
                        Text("Checkpoint & Error Recovery (${unresolvedErrors.size})", style = MaterialTheme.typography.titleMedium)
                    }
                    unresolvedErrors.take(5).forEach { err ->
                        Text(
                            "• ${err.displayName}: ${err.errorMessage}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (unresolvedErrors.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        SonicActionButton(text = "Retry Failed Items", onClick = onRetryFailedItems, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        if (matches("Export Report Clear Scan Database Backup")) {
            item {
                SonicGlassCard {
                    Text("Reports & Database Maintenance", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    SonicActionButton(
                        text = "Export Scan Report (JSON)",
                        onClick = onExportReport,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { showClearDbConfirm = true }) {
                        Text("Clear Scan Database (Keeps Original Files)", color = SonicCoral)
                    }
                }
            }
        }
    }

    if (showClearDbConfirm) {
        AlertDialog(
            onDismissRequest = { showClearDbConfirm = false },
            title = { Text("Clear Scan Database?") },
            text = { Text("This wipes indexed metadata, tags, and duplicate records from Sonic AI Storage. Your original photos, videos, and documents on device storage are untouched.") },
            confirmButton = {
                TextButton(onClick = {
                    onClearDatabase()
                    showClearDbConfirm = false
                }) { Text("Clear Database", color = SonicCoral) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDbConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
