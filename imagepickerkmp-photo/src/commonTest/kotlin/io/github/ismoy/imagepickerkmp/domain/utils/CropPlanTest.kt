package io.github.ismoy.imagepickerkmp.domain.utils

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.crop.cropImageScale
import io.github.ismoy.imagepickerkmp.crop.planCrop
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CropPlanTest {

    // A 6000×4000 photo in a 1000×1000 canvas is shown at 1/6: 1000×666.67, from y = 166.67.
    private val canvas = Size(1000f, 1000f)
    private val imageTop = (1000f - 4000f / 6f) / 2f
    private val topLeftQuadrant = Rect(0f, imageTop, 500f, imageTop + 4000f / 12f)

    private fun assertNear(expected: Offset, actual: Offset, tolerance: Float = 1f) {
        assertTrue(abs(expected.x - actual.x) <= tolerance && abs(expected.y - actual.y) <= tolerance, "$expected != $actual")
    }

    @Test
    fun plainCrop_usesFullResolutionSourcePixels() {
        val plan = assertNotNull(planCrop(6000, 4000, topLeftQuadrant, canvas, 1f, 0f, false, CropOutputConfig()))
        assertEquals(3000, plan.outputWidth)
        assertEquals(2000, plan.outputHeight)
        assertEquals(1f, plan.outputScale, 0.001f)
        assertNear(Offset.Zero, plan.sourcePointFor(Offset.Zero))
        assertNear(Offset(3000f, 2000f), plan.sourcePointFor(Offset(3000f, 2000f)))
        assertTrue(plan.sourceRegion.right <= 3002f && plan.sourceRegion.bottom <= 2002f)
    }

    @Test
    fun flip_readsTheMirroredSide() {
        val plan = assertNotNull(planCrop(6000, 4000, topLeftQuadrant, canvas, 1f, 0f, true, CropOutputConfig()))
        // The top-left of the screen shows the photo's top-right corner.
        assertNear(Offset(6000f, 0f), plan.sourcePointFor(Offset.Zero))
        assertTrue(plan.sourceRegion.left >= 2998f)
    }

    @Test
    fun quarterTurnLeft_readsTheTopRightCornerFirst() {
        val scale = cropImageScale(Size(6000f, 4000f), canvas, 1, 0f, 1f)
        // Turned, the photo is shown 666.67 wide and 1000 tall.
        val frame = Rect(500f - 4000f / 12f, 0f, 500f + 4000f / 12f, 1000f)
        val plan = assertNotNull(planCrop(6000, 4000, frame, canvas, scale, -90f, false, CropOutputConfig()))
        assertEquals(4000, plan.outputWidth)
        assertEquals(6000, plan.outputHeight)
        assertNear(Offset(6000f, 0f), plan.sourcePointFor(Offset.Zero), tolerance = 2f)
        assertNear(Offset(0f, 4000f), plan.sourcePointFor(Offset(4000f, 6000f)), tolerance = 2f)
    }

    @Test
    fun outputLimit_scalesTheOutputAndAllowsSubsampling() {
        val plan = assertNotNull(
            planCrop(6000, 4000, topLeftQuadrant, canvas, 1f, 0f, false, CropOutputConfig(maxWidth = 750))
        )
        assertEquals(750, plan.outputWidth)
        assertEquals(0.25f, plan.outputScale, 0.001f)
        assertEquals(4, plan.sampleSize())
        assertEquals(0.25f, plan.decodeScale(), 0.001f)
    }

    @Test
    fun memoryCap_raisesSampleSizeAndLowersDecodeScale() {
        val plan = assertNotNull(planCrop(6000, 4000, topLeftQuadrant, canvas, 1f, 0f, false, CropOutputConfig()))
        // The 3000×2000 region is 6 MP; with a 1 MP cap it must be decoded at a quarter or less.
        assertEquals(4, plan.sampleSize(maxDecodePixels = 1_000_000))
        assertTrue(plan.decodeScale(maxDecodePixels = 1_000_000) <= 0.41f)
        assertEquals(1, plan.sampleSize())
        assertEquals(1f, plan.decodeScale(), 0.001f)
    }

    @Test
    fun straightened_regionCoversTheRotatedCrop() {
        val plan = assertNotNull(planCrop(6000, 4000, topLeftQuadrant, canvas, 1.2f, 10f, false, CropOutputConfig()))
        val corners = listOf(
            Offset.Zero,
            Offset(plan.outputWidth.toFloat(), 0f),
            Offset(0f, plan.outputHeight.toFloat()),
            Offset(plan.outputWidth.toFloat(), plan.outputHeight.toFloat())
        ).map(plan::sourcePointFor)
        corners.forEach { corner ->
            val inside = corner.x.coerceIn(0f, 6000f) to corner.y.coerceIn(0f, 4000f)
            assertTrue(plan.sourceRegion.contains(Offset(inside.first, inside.second)) ||
                inside.first == plan.sourceRegion.right || inside.second == plan.sourceRegion.bottom)
        }
    }

    @Test
    fun invalidSizes_returnNull() {
        assertNull(planCrop(0, 4000, topLeftQuadrant, canvas, 1f, 0f, false, CropOutputConfig()))
        assertNull(planCrop(6000, 4000, topLeftQuadrant, Size.Zero, 1f, 0f, false, CropOutputConfig()))
        assertNull(planCrop(6000, 4000, Rect.Zero, canvas, 1f, 0f, false, CropOutputConfig()))
    }
}
