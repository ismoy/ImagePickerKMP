package io.github.ismoy.imagepickerkmp.domain.utils

import io.github.ismoy.imagepickerkmp.config.CropConfig
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.crop.CropArea
import io.github.ismoy.imagepickerkmp.crop.CropBatch
import io.github.ismoy.imagepickerkmp.crop.CropRequest
import io.github.ismoy.imagepickerkmp.crop.sameShapeRequest
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import io.github.ismoy.imagepickerkmp.ui.PendingCropState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CropBatchTest {

    private val photos = (1..3).map { PhotoResult(uri = "file:/photo$it.jpg") }
    private fun cropped(n: Int) = PhotoResult(uri = "file:/cropped$n.jpg")

    @Test
    fun batch_walksThroughPhotosKeepingOrder() {
        val batch = CropBatch(photos)
        assertEquals(photos[0], batch.current)
        assertFalse(batch.accept(cropped(1)))
        assertFalse(batch.skip())
        assertTrue(batch.accept(cropped(3)))
        assertTrue(batch.isDone)
        assertNull(batch.current)
        assertEquals(listOf(cropped(1), photos[1], cropped(3)), batch.results())
    }

    @Test
    fun finishWith_fillsTheRemainingPhotos() {
        val batch = CropBatch(photos)
        batch.accept(cropped(1))
        assertEquals(photos.drop(1), batch.remaining)
        batch.finishWith(listOf(cropped(2), cropped(3)))
        assertTrue(batch.isDone)
        assertEquals(listOf(cropped(1), cropped(2), cropped(3)), batch.results())
    }

    @Test
    fun sameShape_centersTheResultRatioAndDropsStraightening() {
        val applied = CropRequest(
            area = CropArea.Relative(0.1f, 0.1f, 0.5f, 0.6f),
            straightenDegrees = 7f,
            flipHorizontal = true,
            output = CropOutputConfig(maxWidth = 100)
        )
        val request = sameShapeRequest(applied, 1080, 1350, CropOutputConfig(maxWidth = 512))
        assertEquals(CropArea.Centered("1080:1350"), request.area)
        assertEquals(0f, request.straightenDegrees)
        assertTrue(request.flipHorizontal)
        assertEquals(512, request.output.maxWidth)
    }

    @Test
    fun sameShape_swapsSidesForOddTurns() {
        val applied = CropRequest(quarterTurnsClockwise = 1)
        assertEquals(CropArea.Centered("1350:1080"), sameShapeRequest(applied, 1080, 1350, CropOutputConfig()).area)
    }

    @Test
    fun sameShape_withUnknownSizeKeepsTheArea() {
        val applied = CropRequest(area = CropArea.Relative(0.1f, 0.1f, 0.5f, 0.6f))
        assertEquals(applied.area, sameShapeRequest(applied, null, null, CropOutputConfig()).area)
    }

    // ───────────── pending crops from a picker ─────────────

    @Test
    fun multipleSelection_needsCropMultiplePhotos() {
        val off = PendingCropState(CropConfig(enabled = true))
        assertFalse(off.offer(photos, multipleSelection = true))
        assertFalse(off.offer(photos.take(1), multipleSelection = true))

        val on = PendingCropState(CropConfig(enabled = true, cropMultiplePhotos = true))
        assertTrue(on.offer(photos, multipleSelection = true))
        assertEquals(photos, assertNotNull(on.batch).photos)
        on.clear()
        assertTrue(on.offer(photos.take(1), multipleSelection = true))
        assertEquals(photos[0], on.photo)
        assertNull(on.batch)
    }

    @Test
    fun singleSelection_isCroppedAsBefore() {
        val state = PendingCropState(CropConfig(enabled = true))
        assertTrue(state.offer(photos.take(1), multipleSelection = false))
        assertEquals(photos[0], state.photo)
        assertFalse(PendingCropState(null).offer(photos.take(1), multipleSelection = false))
    }
}
