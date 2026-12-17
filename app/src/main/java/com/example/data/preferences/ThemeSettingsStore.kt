package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.SonicFontChoice
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.sonicSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "sonic_storage_settings")

enum class SonicSurfaceMode(val label: String) {
    LIQUID_GLASS("Liquid Glass"),
    AMOLED_BLACK("AMOLED Black"),
    SONIC_DARK("Sonic Dark"),
    CRISP_LIGHT("Crisp Light")
}

enum class SonicAccentPreset(val label: String, val primaryHex: Long, val secondaryHex: Long) {
    ELECTRIC_CYAN("Electric Cyan", 0xFF00E5FF, 0xFF6366F1),
    EMERALD_PULSE("Emerald Pulse", 0xFF10B981, 0xFF06B6D4),
    VIOLET_PRISM("Violet Prism", 0xFF8B5CF6, 0xFFEC4899),
    SOLAR_AMBER("Solar Amber", 0xFFF59E0B, 0xFFEF4444),
    COBALT_ICE("Cobalt Ice", 0xFF3B82F6, 0xFF22D3EE)
}

enum class SonicCornerStyle(val label: String, val cardDp: Int, val buttonDp: Int) {
    PILL("Fluid Pill", 26, 28),
    SQUIRCLE("Sonic Squircle", 20, 16),
    SHARP("Precision Edge", 10, 8)
}

enum class SonicButtonStyle(val label: String) {
    GLASS("Frosted Glass"),
    FILLED("Solid Glow"),
    OUTLINED("Crisp Outline")
}

enum class SonicAnimationPreset(val label: String, val durationScale: Float) {
    FLUID("Fluid Spring", 1.0f),
    CRISP("Crisp Fast", 0.55f),
    MINIMAL_LOW_RAM("Minimal (Low RAM)", 0.0f)
}

enum class ScanPerformanceProfile(
    val label: String,
    val batchSize: Int,
    val maxThumbnailDim: Int,
    val runDetailedVideoKeyframes: Boolean,
    val runOcrByDefault: Boolean,
    val description: String
) {
    LOW_RAM(
        label = "Low RAM Mode",
        batchSize = 30,
        maxThumbnailDim = 96,
        runDetailedVideoKeyframes = false,
        runOcrByDefault = false,
        description = "Default for 4 GB RAM devices: small batches, RGB_565 thumbnails, lazy AI, minimal animations."
    ),
    BALANCED(
        label = "Balanced Mode",
        batchSize = 60,
        maxThumbnailDim = 160,
        runDetailedVideoKeyframes = true,
        runOcrByDefault = false,
        description = "Moderate batches, standard thumbnails, controlled labeling & keyframe check."
    ),
    DETAILED(
        label = "Detailed Analysis",
        batchSize = 80,
        maxThumbnailDim = 224,
        runDetailedVideoKeyframes = true,
        runOcrByDefault = true,
        description = "Full multi-frame video sampling, OCR document analysis & deeper visual similarity."
    )
}

data class SonicThemePack(
    val id: String,
    val name: String,
    val author: String,
    val description: String,
    val surfaceMode: SonicSurfaceMode,
    val accent: SonicAccentPreset,
    val cornerStyle: SonicCornerStyle,
    val buttonStyle: SonicButtonStyle,
    val fontChoice: SonicFontChoice,
    val animationPreset: SonicAnimationPreset,
    val glassOpacity: Float
)

data class SonicSettingsState(
    val surfaceMode: SonicSurfaceMode = SonicSurfaceMode.LIQUID_GLASS,
    val accentPreset: SonicAccentPreset = SonicAccentPreset.ELECTRIC_CYAN,
    val cornerStyle: SonicCornerStyle = SonicCornerStyle.SQUIRCLE,
    val buttonStyle: SonicButtonStyle = SonicButtonStyle.GLASS,
    val fontChoice: SonicFontChoice = SonicFontChoice.SPACE_GROTESK,
    val animationPreset: SonicAnimationPreset = SonicAnimationPreset.MINIMAL_LOW_RAM,
    val glassOpacity: Float = 0.72f,
    val galleryBackgroundUri: String? = null,
    val scanProfile: ScanPerformanceProfile = ScanPerformanceProfile.LOW_RAM,
    val chargingOnlyDetailed: Boolean = true,
    val wifiOnlyCloudAi: Boolean = true,
    val faceAnalysisEnabled: Boolean = true,
    val ocrEnabled: Boolean = false,
    val appLockEnabled: Boolean = false,
    val useDynamicColor: Boolean = false,
    val pauseOnLowBattery: Boolean = true,
    val pauseOnThermalThrottle: Boolean = true
) {
    fun toJsonString(): String = moshiAdapter.toJson(
        SettingsJsonDto(
            schema = "sonic_ai_storage_settings_v1",
            surfaceMode = surfaceMode.name,
            accentPreset = accentPreset.name,
            cornerStyle = cornerStyle.name,
            buttonStyle = buttonStyle.name,
            fontChoice = fontChoice.name,
            animationPreset = animationPreset.name,
            glassOpacity = glassOpacity,
            scanProfile = scanProfile.name,
            chargingOnlyDetailed = chargingOnlyDetailed,
            wifiOnlyCloudAi = wifiOnlyCloudAi,
            faceAnalysisEnabled = faceAnalysisEnabled,
            ocrEnabled = ocrEnabled,
            appLockEnabled = appLockEnabled,
            useDynamicColor = useDynamicColor,
            pauseOnLowBattery = pauseOnLowBattery,
            pauseOnThermalThrottle = pauseOnThermalThrottle
        )
    )

    companion object {
        private val moshiAdapter by lazy {
            Moshi.Builder()
                .addLast(KotlinJsonAdapterFactory())
                .build()
                .adapter(SettingsJsonDto::class.java)
                .indent("  ")
        }

        fun fromJsonString(raw: String): SonicSettingsState? = runCatching {
            val dto = moshiAdapter.fromJson(raw) ?: return null
            SonicSettingsState(
                surfaceMode = runCatching { SonicSurfaceMode.valueOf(dto.surfaceMode) }.getOrDefault(SonicSurfaceMode.LIQUID_GLASS),
                accentPreset = runCatching { SonicAccentPreset.valueOf(dto.accentPreset) }.getOrDefault(SonicAccentPreset.ELECTRIC_CYAN),
                cornerStyle = runCatching { SonicCornerStyle.valueOf(dto.cornerStyle) }.getOrDefault(SonicCornerStyle.SQUIRCLE),
                buttonStyle = runCatching { SonicButtonStyle.valueOf(dto.buttonStyle) }.getOrDefault(SonicButtonStyle.GLASS),
                fontChoice = runCatching { SonicFontChoice.valueOf(dto.fontChoice) }.getOrDefault(SonicFontChoice.SPACE_GROTESK),
                animationPreset = runCatching { SonicAnimationPreset.valueOf(dto.animationPreset) }.getOrDefault(SonicAnimationPreset.MINIMAL_LOW_RAM),
                glassOpacity = dto.glassOpacity.coerceIn(0.35f, 0.95f),
                scanProfile = runCatching { ScanPerformanceProfile.valueOf(dto.scanProfile) }.getOrDefault(ScanPerformanceProfile.LOW_RAM),
                chargingOnlyDetailed = dto.chargingOnlyDetailed,
                wifiOnlyCloudAi = dto.wifiOnlyCloudAi,
                faceAnalysisEnabled = dto.faceAnalysisEnabled,
                ocrEnabled = dto.ocrEnabled,
                appLockEnabled = dto.appLockEnabled,
                useDynamicColor = dto.useDynamicColor,
                pauseOnLowBattery = dto.pauseOnLowBattery,
                pauseOnThermalThrottle = dto.pauseOnThermalThrottle
            )
        }.getOrNull()
    }
}

@JsonClass(generateAdapter = true)
data class SettingsJsonDto(
    val schema: String = "sonic_ai_storage_settings_v1",
    val surfaceMode: String = SonicSurfaceMode.LIQUID_GLASS.name,
    val accentPreset: String = SonicAccentPreset.ELECTRIC_CYAN.name,
    val cornerStyle: String = SonicCornerStyle.SQUIRCLE.name,
    val buttonStyle: String = SonicButtonStyle.GLASS.name,
    val fontChoice: String = SonicFontChoice.SPACE_GROTESK.name,
    val animationPreset: String = SonicAnimationPreset.MINIMAL_LOW_RAM.name,
    val glassOpacity: Float = 0.72f,
    val scanProfile: String = ScanPerformanceProfile.LOW_RAM.name,
    val chargingOnlyDetailed: Boolean = true,
    val wifiOnlyCloudAi: Boolean = true,
    val faceAnalysisEnabled: Boolean = true,
    val ocrEnabled: Boolean = false,
    val appLockEnabled: Boolean = false,
    val useDynamicColor: Boolean = false,
    val pauseOnLowBattery: Boolean = true,
    val pauseOnThermalThrottle: Boolean = true
)

object BuiltInThemeStoreCatalog {
    val packs: List<SonicThemePack> = listOf(
        SonicThemePack(
            id = "obsidian_glass",
            name = "Obsidian Liquid Glass",
            author = "Sonic Studio",
            description = "Signature translucent dark obsidian glass with electric cyan rim highlights.",
            surfaceMode = SonicSurfaceMode.LIQUID_GLASS,
            accent = SonicAccentPreset.ELECTRIC_CYAN,
            cornerStyle = SonicCornerStyle.SQUIRCLE,
            buttonStyle = SonicButtonStyle.GLASS,
            fontChoice = SonicFontChoice.SPACE_GROTESK,
            animationPreset = SonicAnimationPreset.FLUID,
            glassOpacity = 0.72f
        ),
        SonicThemePack(
            id = "amoled_stealth",
            name = "AMOLED Stealth Pro",
            author = "Sonic Studio",
            description = "Zero-pixel-draw pure #000000 OLED canvas tuned for 4 GB RAM battery life.",
            surfaceMode = SonicSurfaceMode.AMOLED_BLACK,
            accent = SonicAccentPreset.EMERALD_PULSE,
            cornerStyle = SonicCornerStyle.SHARP,
            buttonStyle = SonicButtonStyle.OUTLINED,
            fontChoice = SonicFontChoice.JETBRAINS_MONO,
            animationPreset = SonicAnimationPreset.MINIMAL_LOW_RAM,
            glassOpacity = 0.88f
        ),
        SonicThemePack(
            id = "prism_aurora",
            name = "Prism Aurora Glass",
            author = "Sonic Studio",
            description = "Soft pill geometry with violet-pink prism glow and Outfit typography.",
            surfaceMode = SonicSurfaceMode.LIQUID_GLASS,
            accent = SonicAccentPreset.VIOLET_PRISM,
            cornerStyle = SonicCornerStyle.PILL,
            buttonStyle = SonicButtonStyle.FILLED,
            fontChoice = SonicFontChoice.OUTFIT,
            animationPreset = SonicAnimationPreset.FLUID,
            glassOpacity = 0.65f
        ),
        SonicThemePack(
            id = "daylight_frost",
            name = "Daylight Frost",
            author = "Sonic Studio",
            description = "High-clarity daylight frosted canvas with crisp cobalt accents.",
            surfaceMode = SonicSurfaceMode.CRISP_LIGHT,
            accent = SonicAccentPreset.COBALT_ICE,
            cornerStyle = SonicCornerStyle.SQUIRCLE,
            buttonStyle = SonicButtonStyle.FILLED,
            fontChoice = SonicFontChoice.PLUS_JAKARTA,
            animationPreset = SonicAnimationPreset.CRISP,
            glassOpacity = 0.85f
        )
    )
}

class ThemeSettingsStore(private val context: Context) {
    private object Keys {
        val SURFACE_MODE = stringPreferencesKey("surface_mode")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val CORNER_STYLE = stringPreferencesKey("corner_style")
        val BUTTON_STYLE = stringPreferencesKey("button_style")
        val FONT_CHOICE = stringPreferencesKey("font_choice")
        val ANIMATION_PRESET = stringPreferencesKey("animation_preset")
        val GLASS_OPACITY = floatPreferencesKey("glass_opacity")
        val GALLERY_BG_URI = stringPreferencesKey("gallery_bg_uri")
        val SCAN_PROFILE = stringPreferencesKey("scan_profile")
        val CHARGING_ONLY_DETAILED = booleanPreferencesKey("charging_only_detailed")
        val WIFI_ONLY_CLOUD_AI = booleanPreferencesKey("wifi_only_cloud_ai")
        val FACE_ANALYSIS_ENABLED = booleanPreferencesKey("face_analysis_enabled")
        val OCR_ENABLED = booleanPreferencesKey("ocr_enabled")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val PAUSE_LOW_BATTERY = booleanPreferencesKey("pause_low_battery")
        val PAUSE_THERMAL = booleanPreferencesKey("pause_thermal")
    }

    val settingsFlow: Flow<SonicSettingsState> = context.sonicSettingsDataStore.data.map { prefs ->
        SonicSettingsState(
            surfaceMode = prefs[Keys.SURFACE_MODE]?.let { runCatching { SonicSurfaceMode.valueOf(it) }.getOrNull() }
                ?: SonicSurfaceMode.LIQUID_GLASS,
            accentPreset = prefs[Keys.ACCENT_PRESET]?.let { runCatching { SonicAccentPreset.valueOf(it) }.getOrNull() }
                ?: SonicAccentPreset.ELECTRIC_CYAN,
            cornerStyle = prefs[Keys.CORNER_STYLE]?.let { runCatching { SonicCornerStyle.valueOf(it) }.getOrNull() }
                ?: SonicCornerStyle.SQUIRCLE,
            buttonStyle = prefs[Keys.BUTTON_STYLE]?.let { runCatching { SonicButtonStyle.valueOf(it) }.getOrNull() }
                ?: SonicButtonStyle.GLASS,
            fontChoice = prefs[Keys.FONT_CHOICE]?.let { runCatching { SonicFontChoice.valueOf(it) }.getOrNull() }
                ?: SonicFontChoice.SPACE_GROTESK,
            animationPreset = prefs[Keys.ANIMATION_PRESET]?.let { runCatching { SonicAnimationPreset.valueOf(it) }.getOrNull() }
                ?: SonicAnimationPreset.MINIMAL_LOW_RAM,
            glassOpacity = prefs[Keys.GLASS_OPACITY] ?: 0.72f,
            galleryBackgroundUri = prefs[Keys.GALLERY_BG_URI],
            scanProfile = prefs[Keys.SCAN_PROFILE]?.let { runCatching { ScanPerformanceProfile.valueOf(it) }.getOrNull() }
                ?: ScanPerformanceProfile.LOW_RAM,
            chargingOnlyDetailed = prefs[Keys.CHARGING_ONLY_DETAILED] ?: true,
            wifiOnlyCloudAi = prefs[Keys.WIFI_ONLY_CLOUD_AI] ?: true,
            faceAnalysisEnabled = prefs[Keys.FACE_ANALYSIS_ENABLED] ?: true,
            ocrEnabled = prefs[Keys.OCR_ENABLED] ?: false,
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: false,
            pauseOnLowBattery = prefs[Keys.PAUSE_LOW_BATTERY] ?: true,
            pauseOnThermalThrottle = prefs[Keys.PAUSE_THERMAL] ?: true
        )
    }

    suspend fun update(transform: (SonicSettingsState) -> SonicSettingsState) {
        context.sonicSettingsDataStore.edit { prefs ->
            val current = SonicSettingsState(
                surfaceMode = prefs[Keys.SURFACE_MODE]?.let { runCatching { SonicSurfaceMode.valueOf(it) }.getOrNull() }
                    ?: SonicSurfaceMode.LIQUID_GLASS,
                accentPreset = prefs[Keys.ACCENT_PRESET]?.let { runCatching { SonicAccentPreset.valueOf(it) }.getOrNull() }
                    ?: SonicAccentPreset.ELECTRIC_CYAN,
                cornerStyle = prefs[Keys.CORNER_STYLE]?.let { runCatching { SonicCornerStyle.valueOf(it) }.getOrNull() }
                    ?: SonicCornerStyle.SQUIRCLE,
                buttonStyle = prefs[Keys.BUTTON_STYLE]?.let { runCatching { SonicButtonStyle.valueOf(it) }.getOrNull() }
                    ?: SonicButtonStyle.GLASS,
                fontChoice = prefs[Keys.FONT_CHOICE]?.let { runCatching { SonicFontChoice.valueOf(it) }.getOrNull() }
                    ?: SonicFontChoice.SPACE_GROTESK,
                animationPreset = prefs[Keys.ANIMATION_PRESET]?.let { runCatching { SonicAnimationPreset.valueOf(it) }.getOrNull() }
                    ?: SonicAnimationPreset.MINIMAL_LOW_RAM,
                glassOpacity = prefs[Keys.GLASS_OPACITY] ?: 0.72f,
                galleryBackgroundUri = prefs[Keys.GALLERY_BG_URI],
                scanProfile = prefs[Keys.SCAN_PROFILE]?.let { runCatching { ScanPerformanceProfile.valueOf(it) }.getOrNull() }
                    ?: ScanPerformanceProfile.LOW_RAM,
                chargingOnlyDetailed = prefs[Keys.CHARGING_ONLY_DETAILED] ?: true,
                wifiOnlyCloudAi = prefs[Keys.WIFI_ONLY_CLOUD_AI] ?: true,
                faceAnalysisEnabled = prefs[Keys.FACE_ANALYSIS_ENABLED] ?: true,
                ocrEnabled = prefs[Keys.OCR_ENABLED] ?: false,
                appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
                useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: false,
                pauseOnLowBattery = prefs[Keys.PAUSE_LOW_BATTERY] ?: true,
                pauseOnThermalThrottle = prefs[Keys.PAUSE_THERMAL] ?: true
            )
            val next = transform(current)
            prefs[Keys.SURFACE_MODE] = next.surfaceMode.name
            prefs[Keys.ACCENT_PRESET] = next.accentPreset.name
            prefs[Keys.CORNER_STYLE] = next.cornerStyle.name
            prefs[Keys.BUTTON_STYLE] = next.buttonStyle.name
            prefs[Keys.FONT_CHOICE] = next.fontChoice.name
            prefs[Keys.ANIMATION_PRESET] = next.animationPreset.name
            prefs[Keys.GLASS_OPACITY] = next.glassOpacity
            if (next.galleryBackgroundUri != null) {
                prefs[Keys.GALLERY_BG_URI] = next.galleryBackgroundUri
            } else {
                prefs.remove(Keys.GALLERY_BG_URI)
            }
            prefs[Keys.SCAN_PROFILE] = next.scanProfile.name
            prefs[Keys.CHARGING_ONLY_DETAILED] = next.chargingOnlyDetailed
            prefs[Keys.WIFI_ONLY_CLOUD_AI] = next.wifiOnlyCloudAi
            prefs[Keys.FACE_ANALYSIS_ENABLED] = next.faceAnalysisEnabled
            prefs[Keys.OCR_ENABLED] = next.ocrEnabled
            prefs[Keys.APP_LOCK_ENABLED] = next.appLockEnabled
            prefs[Keys.USE_DYNAMIC_COLOR] = next.useDynamicColor
            prefs[Keys.PAUSE_LOW_BATTERY] = next.pauseOnLowBattery
            prefs[Keys.PAUSE_THERMAL] = next.pauseOnThermalThrottle
        }
    }

    suspend fun applyPack(pack: SonicThemePack) {
        update {
            it.copy(
                surfaceMode = pack.surfaceMode,
                accentPreset = pack.accent,
                cornerStyle = pack.cornerStyle,
                buttonStyle = pack.buttonStyle,
                fontChoice = pack.fontChoice,
                animationPreset = pack.animationPreset,
                glassOpacity = pack.glassOpacity
            )
        }
    }
}
