package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.preferences.SonicSettingsState
import com.example.data.preferences.SonicSurfaceMode

data class SonicDesignTokens(
    val settings: SonicSettingsState = SonicSettingsState(),
    val glassBorderColor: Color = Color(0x33FFFFFF),
    val glassFillColor: Color = Color(0xB8121B2F),
    val glowPrimary: Color = SonicCyan,
    val glowSecondary: Color = SonicIndigo,
    val cardRadius: Dp = 20.dp,
    val buttonRadius: Dp = 16.dp,
    val isAmoled: Boolean = false,
    val isLight: Boolean = false
)

val LocalSonicTokens = staticCompositionLocalOf { SonicDesignTokens() }

@Composable
fun SonicStorageTheme(
    settings: SonicSettingsState = SonicSettingsState(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val primaryColor = Color(settings.accentPreset.primaryHex)
    val secondaryColor = Color(settings.accentPreset.secondaryHex)
    val isLight = settings.surfaceMode == SonicSurfaceMode.CRISP_LIGHT
    val isAmoled = settings.surfaceMode == SonicSurfaceMode.AMOLED_BLACK

    val colorScheme = when {
        settings.useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isLight) dynamicLightColorScheme(context) else dynamicDarkColorScheme(context)
        }
        isLight -> lightColorScheme(
            primary = primaryColor,
            onPrimary = Color.White,
            secondary = secondaryColor,
            onSecondary = Color.White,
            tertiary = SonicEmerald,
            background = LightCanvas,
            onBackground = LightDeepInk,
            surface = LightSurface,
            onSurface = LightDeepInk,
            surfaceVariant = LightSurfaceVariant,
            onSurfaceVariant = LightMutedInk,
            outline = Color(0xFFCBD5E1),
            error = SonicCoral
        )
        isAmoled -> darkColorScheme(
            primary = primaryColor,
            onPrimary = Color.Black,
            secondary = secondaryColor,
            onSecondary = Color.White,
            tertiary = SonicEmerald,
            background = AmoledBlack,
            onBackground = Color(0xFFF8FAFC),
            surface = AmoledSurface,
            onSurface = Color(0xFFF8FAFC),
            surfaceVariant = AmoledElevated,
            onSurfaceVariant = Color(0xFF94A3B8),
            outline = Color(0xFF1E293B),
            error = SonicCoral
        )
        else -> darkColorScheme(
            primary = primaryColor,
            onPrimary = Color(0xFF04101B),
            secondary = secondaryColor,
            onSecondary = Color.White,
            tertiary = SonicEmerald,
            background = SonicObsidian,
            onBackground = Color(0xFFF1F5F9),
            surface = SonicGlassSurface,
            onSurface = Color(0xFFF1F5F9),
            surfaceVariant = SonicGlassElevated,
            onSurfaceVariant = Color(0xFFA3B3C9),
            outline = Color(0xFF28354E),
            error = SonicCoral
        )
    }

    val cardRadius = settings.cornerStyle.cardDp.dp
    val buttonRadius = settings.cornerStyle.buttonDp.dp
    val shapes = Shapes(
        small = RoundedCornerShape(buttonRadius),
        medium = RoundedCornerShape(cardRadius),
        large = RoundedCornerShape((cardRadius.value + 6f).dp)
    )

    val glassFill = when (settings.surfaceMode) {
        SonicSurfaceMode.LIQUID_GLASS -> SonicGlassSurface.copy(alpha = settings.glassOpacity)
        SonicSurfaceMode.AMOLED_BLACK -> AmoledSurface.copy(alpha = 0.94f)
        SonicSurfaceMode.SONIC_DARK -> SonicDeepNavy.copy(alpha = 0.92f)
        SonicSurfaceMode.CRISP_LIGHT -> LightSurface.copy(alpha = settings.glassOpacity.coerceAtLeast(0.82f))
    }
    val glassBorder = when {
        isLight -> primaryColor.copy(alpha = 0.20f)
        isAmoled -> primaryColor.copy(alpha = 0.28f)
        else -> Color.White.copy(alpha = 0.14f)
    }

    val tokens = SonicDesignTokens(
        settings = settings,
        glassBorderColor = glassBorder,
        glassFillColor = glassFill,
        glowPrimary = primaryColor,
        glowSecondary = secondaryColor,
        cardRadius = cardRadius,
        buttonRadius = buttonRadius,
        isAmoled = isAmoled,
        isLight = isLight
    )

    CompositionLocalProvider(LocalSonicTokens provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildSonicTypography(settings.fontChoice),
            shapes = shapes,
            content = content
        )
    }
}
