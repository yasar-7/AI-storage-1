package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.preferences.SonicButtonStyle
import com.example.data.preferences.SonicSurfaceMode
import com.example.ui.theme.LocalSonicTokens

@Composable
fun SonicBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val tokens = LocalSonicTokens.current
    val galleryUri = tokens.settings.galleryBackgroundUri
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                when (tokens.settings.surfaceMode) {
                    SonicSurfaceMode.AMOLED_BLACK -> Brush.verticalGradient(
                        listOf(Color.Black, Color(0xFF04070E), Color.Black)
                    )
                    SonicSurfaceMode.CRISP_LIGHT -> Brush.verticalGradient(
                        listOf(
                            Color(0xFFF3F7FD),
                            tokens.glowPrimary.copy(alpha = 0.06f),
                            Color(0xFFEAF0F9)
                        )
                    )
                    else -> Brush.radialGradient(
                        colors = listOf(
                            tokens.glowPrimary.copy(alpha = 0.14f),
                            tokens.glowSecondary.copy(alpha = 0.08f),
                            MaterialTheme.colorScheme.background
                        )
                    )
                }
            )
    ) {
        if (!galleryUri.isNullOrBlank()) {
            AsyncImage(
                model = galleryUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = if (tokens.isLight) 0.14f else 0.22f,
                modifier = Modifier.fillMaxSize()
            )
        }
        content()
    }
}

@Composable
fun SonicGlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    accentBorder: Color? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val tokens = LocalSonicTokens.current
    val shape = RoundedCornerShape(tokens.cardRadius)
    val borderColor = accentBorder ?: tokens.glassBorderColor
    val surfaceModifier = modifier
        .clip(shape)
        .background(
            brush = Brush.linearGradient(
                colors = listOf(
                    tokens.glassFillColor,
                    tokens.glassFillColor.copy(alpha = (tokens.glassFillColor.alpha * 0.86f).coerceIn(0.4f, 1f))
                )
            ),
            shape = shape
        )
        .border(BorderStroke(1.dp, borderColor), shape)
        .let { base ->
            if (onClick != null) {
                base.clickable(onClick = onClick)
            } else {
                base
            }
        }
        .padding(contentPadding)

    Column(modifier = surfaceModifier, content = content)
}

@Composable
fun SonicActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    testTag: String? = null
) {
    val tokens = LocalSonicTokens.current
    val shape = RoundedCornerShape(tokens.buttonRadius)
    val taggedModifier = if (testTag != null) modifier.testTag(testTag) else modifier

    when (tokens.settings.buttonStyle) {
        SonicButtonStyle.OUTLINED -> {
            OutlinedButton(
                onClick = onClick,
                enabled = enabled,
                shape = shape,
                border = BorderStroke(1.dp, tokens.glowPrimary.copy(alpha = 0.7f)),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = taggedModifier.minimumInteractiveComponentSize()
            ) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        SonicButtonStyle.GLASS -> {
            Button(
                onClick = onClick,
                enabled = enabled,
                shape = shape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.glowPrimary.copy(alpha = 0.18f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                border = BorderStroke(1.dp, tokens.glowPrimary.copy(alpha = 0.45f)),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = taggedModifier.minimumInteractiveComponentSize()
            ) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = tokens.glowPrimary)
                    Spacer(Modifier.width(8.dp))
                }
                Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            }
        }
        SonicButtonStyle.FILLED -> {
            Button(
                onClick = onClick,
                enabled = enabled,
                shape = shape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = taggedModifier.minimumInteractiveComponentSize()
            ) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun SonicBadge(
    label: String,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Surface(
        color = color.copy(alpha = 0.15f),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun SonicSectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
fun SonicEmptyState(
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    SonicGlassCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_vault_1797491486344),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(128.dp)
                    .clip(RoundedCornerShape(20.dp))
            )
            Spacer(Modifier.height(12.dp))
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(14.dp))
                SonicActionButton(text = actionLabel, onClick = onAction)
            }
        }
    }
}
