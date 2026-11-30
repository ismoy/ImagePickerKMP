package io.github.ismoy.imagepickerkmp.domain.utils

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.ismoy.imagepickerkmp.config.CropConfig
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.config.CropShape
import io.github.ismoy.imagepickerkmp.crop.CropArea
import io.github.ismoy.imagepickerkmp.crop.CropHandle
import io.github.ismoy.imagepickerkmp.crop.CropPlan
import io.github.ismoy.imagepickerkmp.crop.CropRequest
import io.github.ismoy.imagepickerkmp.crop.cropImageScale
import io.github.ismoy.imagepickerkmp.crop.editorCropRect
import io.github.ismoy.imagepickerkmp.crop.planCrop
import io.github.ismoy.imagepickerkmp.crop.resizeCropRect
import io.github.ismoy.imagepickerkmp.crop.toCropRequest
import io.github.ismoy.imagepickerkmp.crop.toPlan
import io.github.ismoy.imagepickerkmp.crop.totalRotationDegrees
import io.github.ismoy.imagepickerkmp.ui.initialEditorState
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CropRoundTripTest {

    private val source = Size(6000f, 4000f)
    private val canvas = Size(1000f, 1300f)

    private fun corners(plan: CropPlan) = listOf(
        Offset.Zero,
        Offset(plan.outputWidth.toFloat(), 0f),
        Offset(0f, plan.outputHeight.toFloat()),
        Offset(plan.outputWidth.toFloat(), plan.outputHeight.toFloat()),
        Offset(plan.outputWidth / 2f, plan.outputHeight / 2f)
    ).map(plan::sourcePointFor)

    private fun assertSamePixels(expected: CropPlan, actual: CropPlan) {
        assertTrue(abs(expected.outputWidth - actual.outputWidth) <= 2, "width ${expected.outputWidth} vs ${actual.outputWidth}")
        assertTrue(abs(expected.outputHeight - actual.outputHeight) <= 2, "height ${expected.outputHeight} vs ${actual.outputHeight}")
        corners(expected).zip(corners(actual)).forEach { (e, a) ->
            assertTrue(abs(e.x - a.x) <= 3f && abs(e.y - a.y) <= 3f, "$e != $a")
        }
    }

    /** An editor crop: [quarterTurnsLeft] 90° left turns, straighten, mirror and zoom. */
    private fun editorPlan(quarterTurnsLeft: Int, straighten: Float, flip: Boolean, zoom: Float, rect: Rect): CropPlan {
        val scale = cropImageScale(source, canvas, quarterTurnsLeft, straighten, zoom)
        return assertNotNull(
            planCrop(6000, 4000, rect, canvas, scale, totalRotationDegrees(quarterTurnsLeft, straighten), flip, CropOutputConfig())
        )
    }

    @Test
    fun editorCrop_replaysExactlyThroughCropRequest() {
        data class Case(val turns: Int, val straighten: Float, val flip: Boolean, val zoom: Float)
        listOf(
            Case(0, 0f, false, 1f),
            Case(1, 0f, false, 1f),
            Case(3, 12.5f, true, 1.6f),
            Case(2, -8f, false, 2.2f),
            Case(1, 30f, true, 1f)
        ).forEach { (turns, straighten, flip, zoom) ->
            val rect = Rect(310f, 420f, 720f, 860f)
            val editor = editorPlan(turns, straighten, flip, zoom, rect)
            val request = editor.toCropRequest(turns, straighten, circular = false, output = CropOutputConfig())
            val replayed = assertNotNull(request.toPlan(6000, 4000), "turns=$turns")
            assertSamePixels(editor, replayed)
        }
    }

    @Test
    fun cropRequest_reopensInTheEditorAtTheSamePlace() {
        val request = CropRequest(
            area = CropArea.Relative(0.2f, 0.25f, 0.6f, 0.75f),
            quarterTurnsClockwise = 1,
            straightenDegrees = 6f,
            flipHorizontal = true
        )
        val turnsLeft = 3
        val scale = cropImageScale(source, canvas, turnsLeft, 6f, 1f)
        val rect = assertNotNull(request.editorCropRect(source, 6000, 4000, canvas, scale))
        val editor = editorPlan(turnsLeft, 6f, true, 1f, rect)
        assertSamePixels(assertNotNull(request.toPlan(6000, 4000)), editor)
    }

    @Test
    fun editorCropRect_worksWithTheDownscaledPreview() {
        // The editor shows a 1000 px preview; the rect must not depend on that resolution.
        val request = CropRequest(area = CropArea.Relative(0.1f, 0.1f, 0.5f, 0.6f))
        val full = assertNotNull(request.editorCropRect(source, 6000, 4000, canvas, 1f))
        val preview = assertNotNull(request.editorCropRect(Size(1000f, 666.6667f), 6000, 4000, canvas, 1f))
        assertTrue(abs(full.left - preview.left) < 1f && abs(full.bottom - preview.bottom) < 1f)
    }

    @Test
    fun straightenedRequest_keepsTheAreaCenter() {
        val request = CropRequest(area = CropArea.Pixels(1000, 1000, 2000, 1000), straightenDegrees = 20f)
        val plan = assertNotNull(request.toPlan(6000, 4000))
        val center = plan.sourcePointFor(Offset(plan.outputWidth / 2f, plan.outputHeight / 2f))
        assertTrue(abs(center.x - 2000f) < 2f && abs(center.y - 1500f) < 2f, "$center")
        assertEquals(2000, plan.outputWidth)
    }

    // ───────────── initial shape ─────────────

    @Test
    fun initialShape_defaultsToCircleWhenOffered() {
        assertTrue(initialEditorState(CropConfig(), CropConfig.FREE, CropConfig.DefaultAspectRatios).isCircularCrop)
        assertFalse(initialEditorState(CropConfig(circularCrop = false), CropConfig.FREE, CropConfig.DefaultAspectRatios).isCircularCrop)
    }

    @Test
    fun initialShape_isRespectedWhenOffered() {
        assertFalse(
            initialEditorState(CropConfig(initialShape = CropShape.RECTANGLE), CropConfig.FREE, CropConfig.DefaultAspectRatios).isCircularCrop
        )
        // A circle that is not offered falls back to the rectangle.
        assertFalse(
            initialEditorState(CropConfig(circularCrop = false, initialShape = CropShape.CIRCLE), CropConfig.FREE, emptyList()).isCircularCrop
        )
        // Only the circle offered: a rectangle request falls back to it.
        assertTrue(
            initialEditorState(CropConfig(squareCrop = false, initialShape = CropShape.RECTANGLE), CropConfig.FREE, emptyList()).isCircularCrop
        )
    }

    @Test
    fun initialCrop_setsTurnsStraightenFlipAndShape() {
        val state = initialEditorState(
            CropConfig(initialCrop = CropRequest(quarterTurnsClockwise = 1, straightenDegrees = 60f, flipHorizontal = true)),
            "4:3",
            CropConfig.DefaultAspectRatios
        )
        assertEquals(3, state.quarterTurns)
        assertEquals(45f, state.straightenAngle)
        assertTrue(state.flipHorizontal)
        assertFalse(state.isCircularCrop)
        assertEquals(CropConfig.FREE, state.aspectRatio)
    }

    // ───────────── minimum size ─────────────

    @Test
    fun resize_respectsACustomMinimum() {
        val rect = Rect(100f, 100f, 500f, 500f)
        val result = resizeCropRect(rect, CropHandle.BOTTOM_RIGHT, Offset(-1000f, -1000f), Rect(0f, 0f, 1000f, 1000f), minSize = 250f)
        assertEquals(250f, result.width, 0.01f)
        assertEquals(250f, result.height, 0.01f)
    }
}
