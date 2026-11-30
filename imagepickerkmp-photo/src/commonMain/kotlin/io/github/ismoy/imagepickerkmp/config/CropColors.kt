package io.github.ismoy.imagepickerkmp.config

import androidx.compose.ui.graphics.Color

/**
 * Colors of the crop editor. Muted, disabled and outline tones are derived from [content].
 * When [accent] is null, the editor uses the app's Material primary color if it contrasts well
 * with [panel], otherwise a readable fallback.
 */
data class CropColors(
    val background: Color,
    val panel: Color,
    val content: Color,
    val accent: Color? = null
) {
    companion object {
        /** Dark editor, like professional photo editors. This is the default. */
        val Dark = CropColors(
            background = Color(0xFF0C0C0E),
            panel = Color(0xFF141417),
            content = Color(0xFFF2F2F4)
        )

        /** Light editor for apps with a light look. */
        val Light = CropColors(
            background = Color(0xFFEDEEF1),
            panel = Color(0xFFFFFFFF),
            content = Color(0xFF1B1B1F)
        )
    }
}
