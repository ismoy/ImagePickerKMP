package io.github.ismoy.imagepickerkmp.domain.utils

import androidx.compose.ui.graphics.Color
import io.github.ismoy.imagepickerkmp.config.CropColors
import io.github.ismoy.imagepickerkmp.config.CropConfig
import io.github.ismoy.imagepickerkmp.crop.aspectRatioOptions
import io.github.ismoy.imagepickerkmp.ui.contrastRatio
import io.github.ismoy.imagepickerkmp.ui.resolveCropPalette
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CropConfigOptionsTest {

    // ───────────── aspect ratios ─────────────

    @Test
    fun defaults_offerAllPresetsAndStartFree() {
        val options = CropConfig().aspectRatioOptions()
        assertEquals(CropConfig.DefaultAspectRatios, options.presets)
        assertEquals(CropConfig.FREE, options.initial)
        assertTrue(options.selectable)
    }

    @Test
    fun customList_keepsOrderAndDropsInvalidOrDuplicateEntries() {
        val options = CropConfig(aspectRatios = listOf("16:9", "bad", " 1:1 ", "16:9", "0:3")).aspectRatioOptions()
        assertEquals(listOf("16:9", "1:1"), options.presets)
        assertEquals("16:9", options.initial)
    }

    @Test
    fun emptyOrAllInvalidList_fallsBackToDefaults() {
        assertEquals(CropConfig.DefaultAspectRatios, CropConfig(aspectRatios = emptyList()).aspectRatioOptions().presets)
        assertEquals(CropConfig.DefaultAspectRatios, CropConfig(aspectRatios = listOf("x")).aspectRatioOptions().presets)
    }

    @Test
    fun freeformDisabled_removesFreeAndStartsWithFirstPreset() {
        val options = CropConfig(freeformCrop = false).aspectRatioOptions()
        assertFalse(CropConfig.FREE in options.presets)
        assertEquals(CropConfig.ORIGINAL, options.initial)
    }

    @Test
    fun freeformDisabled_ignoresFreeAsInitial() {
        val options = CropConfig(freeformCrop = false, initialAspectRatio = CropConfig.FREE).aspectRatioOptions()
        assertEquals(CropConfig.ORIGINAL, options.initial)
    }

    @Test
    fun freeformDisabled_withOnlyFree_fallsBackToOriginal() {
        val options = CropConfig(freeformCrop = false, aspectRatios = listOf(CropConfig.FREE)).aspectRatioOptions()
        assertEquals(listOf(CropConfig.ORIGINAL), options.presets)
        assertFalse(options.selectable)
    }

    @Test
    fun initialRatio_isAddedWhenMissingFromPresets() {
        val options = CropConfig(aspectRatios = listOf("1:1", "4:5"), initialAspectRatio = "16:9").aspectRatioOptions()
        assertEquals("16:9", options.initial)
        assertEquals(listOf("16:9", "1:1", "4:5"), options.presets)
    }

    @Test
    fun invalidInitialRatio_isIgnored() {
        assertEquals(CropConfig.FREE, CropConfig(initialAspectRatio = "wide").aspectRatioOptions().initial)
    }

    @Test
    fun locked_keepsInitialRatioAndHidesSelector() {
        val options = CropConfig(aspectRatioLocked = true, initialAspectRatio = "1:1").aspectRatioOptions()
        assertEquals("1:1", options.initial)
        assertFalse(options.selectable)
    }

    @Test
    fun singlePreset_isNotSelectable() {
        assertFalse(CropConfig(aspectRatios = listOf("4:5")).aspectRatioOptions().selectable)
    }

    // ───────────── colors ─────────────

    @Test
    fun palette_usesConfiguredAccent() {
        val palette = resolveCropPalette(CropColors.Dark.copy(accent = Color.Red), listOf(Color.Blue))
        assertEquals(Color.Red, palette.accent)
    }

    @Test
    fun palette_picksThemeColorThatContrastsWithPanel() {
        val darkPurple = Color(0xFF6750A4)
        val lightPurple = Color(0xFFD0BCFF)
        assertEquals(lightPurple, resolveCropPalette(CropColors.Dark, listOf(darkPurple, lightPurple)).accent)
        assertEquals(darkPurple, resolveCropPalette(CropColors.Light, listOf(darkPurple, lightPurple)).accent)
    }

    @Test
    fun palette_fallsBackWhenThemeColorsLackContrast() {
        val palette = resolveCropPalette(CropColors.Dark, listOf(Color(0xFF111111)))
        assertTrue(contrastRatio(palette.accent, CropColors.Dark.panel) >= 3f)
        assertTrue(contrastRatio(resolveCropPalette(CropColors.Light, emptyList()).accent, CropColors.Light.panel) >= 3f)
    }

    @Test
    fun palette_lightThemeUsesDarkHandlesAndLightOverlay() {
        val light = resolveCropPalette(CropColors.Light, emptyList())
        assertEquals(CropColors.Light.content, light.handle)
        assertEquals(CropColors.Light.background, light.overlay)
        val dark = resolveCropPalette(CropColors.Dark, emptyList())
        assertEquals(Color.White, dark.handle)
        assertEquals(Color.Black, dark.overlay)
    }
}
