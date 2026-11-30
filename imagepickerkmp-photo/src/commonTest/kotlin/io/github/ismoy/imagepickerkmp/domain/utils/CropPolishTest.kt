package io.github.ismoy.imagepickerkmp.domain.utils

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.crop.CropEditorSnapshot
import io.github.ismoy.imagepickerkmp.crop.CropHistory
import io.github.ismoy.imagepickerkmp.crop.PixelSize
import io.github.ismoy.imagepickerkmp.crop.estimatedOutputSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CropPolishTest {

    private fun state(left: Float, zoom: Float = 1f) = CropEditorSnapshot(
        cropRect = Rect(left, 0f, left + 100f, 100f),
        zoomLevel = zoom,
        panOffset = Offset.Zero,
        quarterTurns = 0,
        straightenAngle = 0f,
        flipHorizontal = false,
        isCircularCrop = false,
        aspectRatio = "Free"
    )

    // ───────────── history ─────────────

    @Test
    fun firstCommit_isTheBaselineAndNotUndoable() {
        val history = CropHistory()
        history.commit(state(0f))
        assertFalse(history.canUndo)
        assertNull(history.undo(state(0f)))
    }

    @Test
    fun undoAndRedo_walkThroughCommittedStates() {
        val history = CropHistory()
        history.commit(state(0f))
        history.commit(state(10f))
        history.commit(state(20f))
        assertTrue(history.canUndo)

        assertEquals(state(10f), history.undo(state(20f)))
        assertEquals(state(0f), history.undo(state(10f)))
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)

        assertEquals(state(10f), history.redo(state(0f)))
        assertEquals(state(20f), history.redo(state(10f)))
        assertFalse(history.canRedo)
    }

    @Test
    fun sameStateTwice_isOneHistoryPoint() {
        val history = CropHistory()
        history.commit(state(0f))
        history.commit(state(10f))
        history.commit(state(10f))
        assertEquals(state(0f), history.undo(state(10f)))
        assertFalse(history.canUndo)
    }

    @Test
    fun newEdit_clearsRedo() {
        val history = CropHistory()
        history.commit(state(0f))
        history.commit(state(10f))
        history.undo(state(10f))
        history.commit(state(30f))
        assertFalse(history.canRedo)
        assertNull(history.redo(state(30f)))
    }

    @Test
    fun undo_commitsAnUnfinishedEditFirst() {
        val history = CropHistory()
        history.commit(state(0f))
        history.commit(state(10f))
        // A zoom change that was never committed is kept so redo can bring it back.
        assertEquals(state(10f), history.undo(state(10f, zoom = 2f)))
        assertEquals(state(10f, zoom = 2f), history.redo(state(10f)))
    }

    @Test
    fun redo_isIgnoredAfterUncommittedChange() {
        val history = CropHistory()
        history.commit(state(0f))
        history.commit(state(10f))
        history.undo(state(10f))
        assertNull(history.redo(state(5f)))
    }

    @Test
    fun emptyRect_isNeverRecorded() {
        val history = CropHistory()
        history.commit(state(0f))
        history.commit(state(0f).copy(cropRect = Rect.Zero))
        assertFalse(history.canUndo)
    }

    @Test
    fun history_isLimited() {
        val history = CropHistory(limit = 3)
        (0..10).forEach { history.commit(state(it.toFloat())) }
        var undos = 0
        var current = state(10f)
        while (true) {
            current = history.undo(current) ?: break
            undos++
        }
        assertEquals(3, undos)
    }

    // ───────────── output size readout ─────────────

    private val canvas = Size(1000f, 1000f)

    @Test
    fun estimatedOutputSize_mapsCropToSourcePixels() {
        // A 4000×3000 photo fits the canvas at 0.25, so a 500×500 crop is 2000×2000 pixels.
        val size = CropOutputConfig().estimatedOutputSize(
            Rect(0f, 0f, 500f, 500f), canvas, Size(1000f, 750f), 4000, 3000, imageScale = 1f
        )
        assertEquals(PixelSize(2000, 2000), size)
    }

    @Test
    fun estimatedOutputSize_accountsForZoomAndLimits() {
        val crop = Rect(0f, 0f, 500f, 500f)
        val zoomed = CropOutputConfig().estimatedOutputSize(crop, canvas, Size(1000f, 750f), 4000, 3000, 2f)
        assertEquals(PixelSize(1000, 1000), zoomed)
        val capped = CropOutputConfig(maxWidth = 512).estimatedOutputSize(crop, canvas, Size(1000f, 750f), 4000, 3000, 1f)
        assertEquals(PixelSize(512, 512), capped)
    }

    @Test
    fun estimatedOutputSize_swapsDimensionsToMatchDisplayedOrientation() {
        // EXIF-rotated photo: reported 4000×3000 but displayed portrait.
        val size = CropOutputConfig().estimatedOutputSize(
            Rect(0f, 0f, 750f, 1000f), canvas, Size(750f, 1000f), 4000, 3000, 1f
        )
        assertEquals(PixelSize(3000, 4000), size)
    }

    @Test
    fun estimatedOutputSize_unknownPhotoSize_isNull() {
        val crop = Rect(0f, 0f, 500f, 500f)
        assertNull(CropOutputConfig().estimatedOutputSize(crop, canvas, Size(1000f, 750f), null, 3000, 1f))
        assertNull(CropOutputConfig().estimatedOutputSize(crop, canvas, Size(1000f, 750f), 0, 0, 1f))
    }
}
