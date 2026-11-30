package io.github.ismoy.imagepickerkmp.domain.utils

import io.github.ismoy.imagepickerkmp.config.CropConfig
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.config.CropOutputFormat
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.ismoy.imagepickerkmp.crop.PixelSize
import io.github.ismoy.imagepickerkmp.crop.aspectRatioOptions
import io.github.ismoy.imagepickerkmp.crop.planCrop
import io.github.ismoy.imagepickerkmp.crop.encodedFormat
import io.github.ismoy.imagepickerkmp.crop.fileExtension
import io.github.ismoy.imagepickerkmp.crop.mimeType
import io.github.ismoy.imagepickerkmp.crop.outputSize
import io.github.ismoy.imagepickerkmp.crop.qualityOr
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class CropOutputTest {

    @Test
    fun defaults_keepCurrentBehavior() {
        val output = CropConfig().output
        assertEquals(PixelSize(4000, 3000), output.outputSize(4000, 3000))
        assertEquals(CropOutputFormat.JPEG, output.encodedFormat(needsAlpha = false, webpSupported = true))
        assertEquals(CropOutputFormat.PNG, output.encodedFormat(needsAlpha = true, webpSupported = true))
        assertEquals(95, output.qualityOr(95))
    }

    @Test
    fun outputSize_scalesDownKeepingRatio() {
        val output = CropOutputConfig(maxWidth = 1000, maxHeight = 1000)
        assertEquals(PixelSize(1000, 750), output.outputSize(4000, 3000))
        assertEquals(PixelSize(750, 1000), output.outputSize(3000, 4000))
    }

    @Test
    fun outputSize_neverScalesUp() {
        assertEquals(PixelSize(300, 200), CropOutputConfig(maxWidth = 512, maxHeight = 512).outputSize(300, 200))
    }

    @Test
    fun outputSize_singleLimit() {
        assertEquals(PixelSize(800, 600), CropOutputConfig(maxWidth = 800).outputSize(4000, 3000))
        assertEquals(PixelSize(400, 300), CropOutputConfig(maxHeight = 300).outputSize(4000, 3000))
    }

    @Test
    fun outputSize_ignoresNonPositiveLimits() {
        assertEquals(PixelSize(4000, 3000), CropOutputConfig(maxWidth = 0, maxHeight = -5).outputSize(4000, 3000))
    }

    @Test
    fun encodedFormat_respectsExplicitChoice() {
        assertEquals(CropOutputFormat.JPEG, CropOutputConfig(format = CropOutputFormat.JPEG).encodedFormat(true, true))
        assertEquals(CropOutputFormat.PNG, CropOutputConfig(format = CropOutputFormat.PNG).encodedFormat(false, true))
    }

    @Test
    fun encodedFormat_webpFallsBackWhenUnsupported() {
        val webp = CropOutputConfig(format = CropOutputFormat.WEBP)
        assertEquals(CropOutputFormat.WEBP, webp.encodedFormat(needsAlpha = false, webpSupported = true))
        assertEquals(CropOutputFormat.JPEG, webp.encodedFormat(needsAlpha = false, webpSupported = false))
        assertEquals(CropOutputFormat.PNG, webp.encodedFormat(needsAlpha = true, webpSupported = false))
    }

    @Test
    fun quality_isClamped() {
        assertEquals(100, CropOutputConfig(quality = 250).qualityOr(95))
        assertEquals(1, CropOutputConfig(quality = -3).qualityOr(95))
        assertEquals(70, CropOutputConfig(quality = 70).qualityOr(95))
    }

    @Test
    fun formatMetadata() {
        assertEquals("webp" to "image/webp", CropOutputFormat.WEBP.fileExtension() to CropOutputFormat.WEBP.mimeType())
        assertEquals("png" to "image/png", CropOutputFormat.PNG.fileExtension() to CropOutputFormat.PNG.mimeType())
        assertEquals("jpg" to "image/jpeg", CropOutputFormat.JPEG.fileExtension() to CropOutputFormat.JPEG.mimeType())
    }

    // ───────────── exact size ─────────────

    @Test
    fun exactSize_isUsedAsIsAndCanScaleUp() {
        assertEquals(PixelSize(1080, 1350), CropOutputConfig(width = 1080, height = 1350).outputSize(300, 200))
        assertEquals(PixelSize(1200, 800), CropOutputConfig(width = 1200).outputSize(300, 200))
        assertEquals(PixelSize(600, 400), CropOutputConfig(height = 400).outputSize(3000, 2000))
    }

    @Test
    fun exactSize_takesPrecedenceOverMaximums() {
        assertEquals(PixelSize(1080, 1080), CropOutputConfig(width = 1080, height = 1080, maxWidth = 100).outputSize(4000, 3000))
    }

    @Test
    fun exactSize_locksTheEditorToItsShape() {
        val options = CropConfig(output = CropOutputConfig(width = 1080, height = 1350)).aspectRatioOptions()
        assertEquals(listOf("1080:1350"), options.presets)
        assertEquals("1080:1350", options.initial)
        assertEquals(false, options.selectable)
    }

    @Test
    fun exactSizeOfAnotherShape_fillsAndTrimsCentered() {
        // A 3000×2000 crop into 1080×1350 is scaled by 0.675 to cover it: 1600 source pixels wide
        // are kept around the crop's center (700…2300), the full height is kept.
        val crop = Rect(0f, 0f, 3000f, 2000f)
        val plan = assertNotNull(
            planCrop(6000, 4000, crop, Size(6000f, 4000f), 1f, 0f, false, CropOutputConfig(width = 1080, height = 1350))
        )
        assertEquals(1080, plan.outputWidth)
        assertEquals(1350, plan.outputHeight)
        val topLeft = plan.sourcePointFor(Offset.Zero)
        val bottomRight = plan.sourcePointFor(Offset(1080f, 1350f))
        assertEquals(700f, topLeft.x, 1f)
        assertEquals(0f, topLeft.y, 1f)
        assertEquals(2300f, bottomRight.x, 1f)
        assertEquals(2000f, bottomRight.y, 1f)
    }
}
