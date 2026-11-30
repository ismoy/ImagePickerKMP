package io.github.ismoy.imagepickerkmp.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.ismoy.imagepickerkmp.config.CropColors

private const val MIN_ACCENT_CONTRAST = 3f
private val DarkFallbackAccent = Color(0xFF8AB4F8)
private val LightFallbackAccent = Color(0xFF1A73E8)

/** Resolved colors used by the crop editor composables. */
internal class CropPalette(
    val background: Color,
    val panel: Color,
    val content: Color,
    val accent: Color
) {
    val contentMuted: Color = content.copy(alpha = 0.62f)
    val contentDisabled: Color = content.copy(alpha = 0.28f)
    val outline: Color = content.copy(alpha = 0.16f)
    val subtleFill: Color = content.copy(alpha = 0.06f)
    val onAccent: Color = if (accent.luminance() > 0.4f) Color(0xFF0C0C0E) else Color.White
    private val isDark = panel.luminance() < 0.5f

    /** Crop border, grid and handles. */
    val handle: Color = if (isDark) Color.White else content

    /** Tint that dims the image outside the crop rect. */
    val overlay: Color = if (isDark) Color.Black else background
}

internal val LocalCropPalette = staticCompositionLocalOf {
    resolveCropPalette(CropColors.Dark, themeAccents = emptyList())
}

/** Resolves [colors] against the Material theme, which provides the accent when none is set. */
@Composable
internal fun rememberCropPalette(colors: CropColors): CropPalette {
    val scheme = MaterialTheme.colorScheme
    return remember(colors, scheme.primary, scheme.inversePrimary) {
        resolveCropPalette(colors, listOf(scheme.primary, scheme.inversePrimary))
    }
}

internal fun resolveCropPalette(colors: CropColors, themeAccents: List<Color>): CropPalette {
    val accent = colors.accent ?: themeAccents
        .maxByOrNull { contrastRatio(it, colors.panel) }
        ?.takeIf { contrastRatio(it, colors.panel) >= MIN_ACCENT_CONTRAST }
        ?: if (colors.panel.luminance() < 0.5f) DarkFallbackAccent else LightFallbackAccent
    return CropPalette(
        background = colors.background,
        panel = colors.panel,
        content = colors.content,
        accent = accent
    )
}

/** WCAG contrast ratio between two colors, from 1 to 21. */
internal fun contrastRatio(first: Color, second: Color): Float {
    val lighter = maxOf(first.luminance(), second.luminance())
    val darker = minOf(first.luminance(), second.luminance())
    return (lighter + 0.05f) / (darker + 0.05f)
}
