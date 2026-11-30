package io.github.ismoy.imagepickerkmp.domain.utils

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.ismoy.imagepickerkmp.crop.ASPECT_RATIO_FREE
import io.github.ismoy.imagepickerkmp.crop.ASPECT_RATIO_ORIGINAL
import io.github.ismoy.imagepickerkmp.crop.CropAspectRatioPresets
import io.github.ismoy.imagepickerkmp.crop.CropHandle
import io.github.ismoy.imagepickerkmp.crop.aspectRatioValue
import io.github.ismoy.imagepickerkmp.crop.clampPanOffset
import io.github.ismoy.imagepickerkmp.crop.cropFrameBounds
import io.github.ismoy.imagepickerkmp.crop.cropImageScale
import io.github.ismoy.imagepickerkmp.crop.fitAspectRatio
import io.github.ismoy.imagepickerkmp.crop.mirrorHorizontally
import io.github.ismoy.imagepickerkmp.crop.resizeCropRect
import io.github.ismoy.imagepickerkmp.crop.resizeCropRectWithAspectRatio
import io.github.ismoy.imagepickerkmp.crop.straightenCoverScale
import io.github.ismoy.imagepickerkmp.crop.totalRotationDegrees
import io.github.ismoy.imagepickerkmp.crop.visibleCropBounds
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CropTransformTest {

    private val canvas = Size(1000f, 1500f)
    private val portraitImage = Size(3000f, 4000f) // 3:4

    // ───────────── aspect ratios ─────────────

    @Test
    fun aspectRatioValue_parsesPresets() {
        assertNull(aspectRatioValue(ASPECT_RATIO_FREE, 1.5f))
        assertEquals(1.5f, aspectRatioValue(ASPECT_RATIO_ORIGINAL, 1.5f))
        assertEquals(16f / 9f, aspectRatioValue("16:9", null)!!, 0.0001f)
        assertEquals(4f / 5f, aspectRatioValue("4:5", null)!!, 0.0001f)
        assertNull(aspectRatioValue("bad", null))
    }

    @Test
    fun presets_keepTheRatiosOfThePreviousEditor() {
        listOf("1:1", "4:3", "16:9", "9:16").forEach { assertTrue(it in CropAspectRatioPresets, it) }
        CropAspectRatioPresets.filter { it != ASPECT_RATIO_FREE && it != ASPECT_RATIO_ORIGINAL }
            .forEach { assertTrue(aspectRatioValue(it, null) != null, it) }
    }

    @Test
    fun fitAspectRatio_returnsLargestCenteredRect() {
        val bounds = Rect(0f, 0f, 800f, 600f)
        val square = fitAspectRatio(bounds, 1f)
        assertEquals(600f, square.width, 0.01f)
        assertEquals(600f, square.height, 0.01f)
        assertEquals(bounds.center, square.center)

        val wide = fitAspectRatio(bounds, 16f / 9f)
        assertEquals(800f, wide.width, 0.01f)
        assertEquals(450f, wide.height, 0.01f)
    }

    // ───────────── frame & scale ─────────────

    @Test
    fun cropFrameBounds_fitsImageAndSwapsOnOddQuarterTurns() {
        val upright = cropFrameBounds(portraitImage, canvas, 0, 1f)!!
        assertEquals(1000f, upright.width, 0.01f)
        assertEquals(1333.33f, upright.height, 0.01f)

        val turned = cropFrameBounds(portraitImage, canvas, 1, 1f)!!
        assertEquals(1000f, turned.width, 0.01f)
        assertEquals(750f, turned.height, 0.01f)
        assertEquals(Offset(500f, 750f), turned.center)
    }

    @Test
    fun cropFrameBounds_invalidSizes_returnNull() {
        assertNull(cropFrameBounds(Size.Zero, canvas, 0, 1f))
        assertNull(cropFrameBounds(portraitImage, Size.Zero, 0, 1f))
    }

    @Test
    fun cropImageScale_isZoomWhenUprightAndStraight() {
        assertEquals(1.7f, cropImageScale(portraitImage, canvas, 0, 0f, 1.7f), 0.0001f)
    }

    @Test
    fun cropImageScale_refitsAfterQuarterTurn() {
        // Fitted upright the image is 1000×1333; turned it must fit 1000 wide, so its long side
        // (shown horizontally) shrinks from 1333 to 1000.
        assertEquals(0.75f, cropImageScale(portraitImage, canvas, 1, 0f, 1f), 0.001f)
        assertEquals(1f, cropImageScale(portraitImage, canvas, 2, 0f, 1f), 0.001f)
    }

    @Test
    fun straightenCoverScale_coversFrame() {
        assertEquals(1f, straightenCoverScale(Size(100f, 100f), 0f))
        assertEquals(sqrt(2f), straightenCoverScale(Size(100f, 100f), 45f), 0.001f)
        assertEquals(
            straightenCoverScale(Size(300f, 400f), 10f),
            straightenCoverScale(Size(300f, 400f), -10f),
            0.0001f
        )
        assertTrue(straightenCoverScale(Size(300f, 400f), 10f) > 1f)
    }

    @Test
    fun totalRotation_combinesTurnsAndStraighten() {
        assertEquals(0f, totalRotationDegrees(0, 0f))
        assertEquals(-90f + 5f, totalRotationDegrees(1, 5f))
        assertEquals(-270f, totalRotationDegrees(3, 0f))
    }

    @Test
    fun mirrorHorizontally_reflectsAroundCanvasCenter() {
        val mirrored = Rect(100f, 50f, 300f, 250f).mirrorHorizontally(1000f)
        assertEquals(Rect(700f, 50f, 900f, 250f), mirrored)
    }

    // ───────────── ratio-locked resize ─────────────

    private val bounds = Rect(0f, 0f, 1000f, 1000f)
    private val square = Rect(300f, 300f, 600f, 600f)

    private fun assertRatio(expected: Float, rect: Rect) =
        assertEquals(expected, rect.width / rect.height, 0.001f)

    @Test
    fun ratioResize_corner_keepsRatioAndOppositeCorner() {
        val result = resizeCropRectWithAspectRatio(square, CropHandle.BOTTOM_RIGHT, Offset(100f, 20f), bounds, 1f)
        assertRatio(1f, result)
        assertEquals(square.topLeft, result.topLeft)
        assertEquals(400f, result.width, 0.01f)
    }

    @Test
    fun ratioResize_topLeft_anchorsBottomRight() {
        val wide = Rect(200f, 400f, 600f, 625f) // 16:9
        val result = resizeCropRectWithAspectRatio(wide, CropHandle.TOP_LEFT, Offset(-80f, 0f), bounds, 16f / 9f)
        assertRatio(16f / 9f, result)
        assertEquals(wide.bottomRight.x, result.right, 0.01f)
        assertEquals(wide.bottomRight.y, result.bottom, 0.01f)
    }

    @Test
    fun ratioResize_edge_keepsCenterLine() {
        val result = resizeCropRectWithAspectRatio(square, CropHandle.TOP_CENTER, Offset(0f, -60f), bounds, 1f)
        assertRatio(1f, result)
        assertEquals(square.bottom, result.bottom, 0.01f)
        assertEquals(square.center.x, result.center.x, 0.01f)
    }

    @Test
    fun ratioResize_staysInsideBounds() {
        val result = resizeCropRectWithAspectRatio(square, CropHandle.BOTTOM_RIGHT, Offset(5000f, 5000f), bounds, 1f)
        assertRatio(1f, result)
        assertTrue(result.right <= bounds.right + 0.01f && result.bottom <= bounds.bottom + 0.01f)
    }

    @Test
    fun ratioResize_respectsMinimumSize() {
        val result = resizeCropRectWithAspectRatio(square, CropHandle.BOTTOM_RIGHT, Offset(-5000f, -5000f), bounds, 1f)
        assertRatio(1f, result)
        assertEquals(100f, result.width, 0.01f)
    }

    // ───────────── free resize clipped to bounds ─────────────

    @Test
    fun freeResize_clipsToBoundsWithoutMovingOppositeEdge() {
        val image = Rect(100f, 100f, 900f, 900f)
        val rect = Rect(150f, 200f, 700f, 800f)
        val result = resizeCropRect(rect, CropHandle.LEFT_CENTER, Offset(-200f, 0f), image)
        assertEquals(image.left, result.left, 0.01f)
        assertEquals(rect.right, result.right, 0.01f)
    }

    // ───────────── pan ─────────────

    private val panCanvas = Size(1000f, 1000f)

    @Test
    fun visibleCropBounds_limitsZoomedFrameToCanvas() {
        val zoomedFrame = Rect(-500f, -500f, 1500f, 1500f)
        assertEquals(Rect(0f, 0f, 1000f, 1000f), visibleCropBounds(zoomedFrame, panCanvas, true))
        val smallFrame = Rect(200f, 100f, 800f, 900f)
        assertEquals(smallFrame, visibleCropBounds(smallFrame, panCanvas, true))
        assertEquals(Rect(0f, 0f, 1000f, 1000f), visibleCropBounds(smallFrame, panCanvas, false))
    }

    @Test
    fun clampPan_keepsZoomedImageCoveringCrop() {
        val frame = Rect(-500f, -500f, 1500f, 1500f) // 2× zoom, unpanned
        val crop = Rect(300f, 300f, 700f, 700f)
        val pan = clampPanOffset(Offset(2000f, -2000f), frame, crop, panCanvas, true)
        // The frame may move until its left edge reaches the crop's left edge, and its bottom the crop's bottom.
        assertEquals(800f, pan.x, 0.01f)
        assertEquals(-800f, pan.y, 0.01f)
        assertEquals(Offset(120f, -40f), clampPanOffset(Offset(120f, -40f), frame, crop, panCanvas, true))
    }

    @Test
    fun clampPan_centersFrameSmallerThanCrop() {
        val frame = Rect(400f, 0f, 600f, 1000f) // narrower than the crop
        val crop = Rect(100f, 100f, 900f, 900f)
        val pan = clampPanOffset(Offset(300f, 0f), frame, crop, panCanvas, true)
        assertEquals(0f, pan.x, 0.01f)
    }

    @Test
    fun clampPan_unconstrained_keepsImageCenterOnCanvas() {
        val pan = clampPanOffset(Offset(5000f, -5000f), Rect(0f, 0f, 1000f, 1000f), Rect.Zero, panCanvas, false)
        assertEquals(Offset(500f, -500f), pan)
    }
}
