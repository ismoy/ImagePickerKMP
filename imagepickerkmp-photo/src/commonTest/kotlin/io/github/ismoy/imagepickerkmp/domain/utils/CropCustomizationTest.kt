package io.github.ismoy.imagepickerkmp.domain.utils

import io.github.ismoy.imagepickerkmp.config.CropConfig
import io.github.ismoy.imagepickerkmp.config.CropTexts
import io.github.ismoy.imagepickerkmp.config.CropTools
import io.github.ismoy.imagepickerkmp.ui.CropStrings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CropCustomizationTest {

    @Test
    fun texts_overrideOnlyWhatIsSet() {
        val defaults = CropStrings(CropTexts())
        val custom = CropStrings(CropTexts(title = "Recorta tu avatar", apply = "Listo"))
        assertEquals("Recorta tu avatar", custom.title)
        assertEquals("Listo", custom.apply)
        assertEquals(defaults.cancel, custom.cancel)
        assertEquals(defaults.rotationLabel, custom.rotationLabel)
    }

    @Test
    fun defaultTexts_areNeverBlank() {
        val strings = CropStrings(CropTexts())
        listOf(
            strings.title, strings.apply, strings.cancel, strings.skipDescription, strings.rotationLabel,
            strings.zoomLabel, strings.aspectRatioFree, strings.aspectRatioOriginal, strings.rectangularDescription,
            strings.circularDescription, strings.rotateLeftDescription, strings.flipDescription,
            strings.resetDescription, strings.undoDescription, strings.redoDescription
        ).forEach { assertTrue(it.isNotBlank()) }
    }

    @Test
    fun defaults_showEveryToolAndNoSlots() {
        val config = CropConfig()
        assertEquals(CropTools(), config.tools)
        listOf(
            config.tools.straighten, config.tools.zoom, config.tools.aspectRatio, config.tools.shape,
            config.tools.rotate, config.tools.flip, config.tools.undoRedo, config.tools.reset
        ).forEach { assertTrue(it) }
        assertNull(config.header)
        assertNull(config.bottomBar)
    }

    @Test
    fun minimalTools_hideEverything() {
        with(CropTools.Minimal) {
            listOf(straighten, zoom, aspectRatio, shape, rotate, flip, undoRedo, reset).forEach { assertFalse(it) }
        }
    }
}
