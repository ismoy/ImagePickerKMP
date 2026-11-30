package io.github.ismoy.imagepickerkmp.domain.utils

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import io.github.ismoy.imagepickerkmp.config.CropConfig
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.crop.CropArea
import io.github.ismoy.imagepickerkmp.crop.CropRequest
import io.github.ismoy.imagepickerkmp.crop.cropImage
import io.github.ismoy.imagepickerkmp.crop.sourceRect
import io.github.ismoy.imagepickerkmp.crop.toPlan
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CropRequestTest {

    private fun assertNear(expected: Offset, actual: Offset) {
        assertTrue(abs(expected.x - actual.x) <= 1f && abs(expected.y - actual.y) <= 1f, "$expected != $actual")
    }

    // ───────────── areas ─────────────

    @Test
    fun centered_fitsTheRatioInTheMiddle() {
        assertEquals(Rect(1000f, 0f, 5000f, 4000f), CropArea.Centered("1:1").sourceRect(6000, 4000))
        assertEquals(Rect(0f, 0f, 6000f, 4000f), CropArea.Centered(CropConfig.ORIGINAL).sourceRect(6000, 4000))
        assertEquals(Rect(0f, 0f, 6000f, 4000f), CropArea.Centered(CropConfig.FREE).sourceRect(6000, 4000))
    }

    @Test
    fun pixels_areClippedToThePhoto() {
        assertEquals(Rect(5000f, 3000f, 6000f, 4000f), CropArea.Pixels(5000, 3000, 2000, 2000).sourceRect(6000, 4000))
        assertNull(CropArea.Pixels(7000, 0, 100, 100).sourceRect(6000, 4000))
    }

    @Test
    fun relative_scalesWithResolution() {
        val area = CropArea.Relative(0.25f, 0.5f, 0.75f, 1f)
        assertEquals(Rect(1500f, 2000f, 4500f, 4000f), area.sourceRect(6000, 4000))
        assertEquals(Rect(750f, 1000f, 2250f, 2000f), area.sourceRect(3000, 2000))
    }

    // ───────────── plans ─────────────

    @Test
    fun plainRequest_cropsTheAreaAtFullResolution() {
        val plan = assertNotNull(CropRequest(CropArea.Pixels(0, 0, 3000, 2000)).toPlan(6000, 4000))
        assertEquals(3000, plan.outputWidth)
        assertEquals(2000, plan.outputHeight)
        assertNear(Offset.Zero, plan.sourcePointFor(Offset.Zero))
        assertNear(Offset(3000f, 2000f), plan.sourcePointFor(Offset(3000f, 2000f)))
    }

    @Test
    fun clockwiseTurn_startsAtTheAreasBottomLeft() {
        val plan = assertNotNull(CropRequest(CropArea.Pixels(0, 0, 3000, 2000), quarterTurnsClockwise = 1).toPlan(6000, 4000))
        assertEquals(2000, plan.outputWidth)
        assertEquals(3000, plan.outputHeight)
        assertNear(Offset(0f, 2000f), plan.sourcePointFor(Offset.Zero))
        assertNear(Offset(3000f, 0f), plan.sourcePointFor(Offset(2000f, 3000f)))
    }

    @Test
    fun negativeTurns_matchTheEquivalentPositiveOnes() {
        val left = assertNotNull(CropRequest(CropArea.Pixels(0, 0, 3000, 2000), quarterTurnsClockwise = -1).toPlan(6000, 4000))
        val three = assertNotNull(CropRequest(CropArea.Pixels(0, 0, 3000, 2000), quarterTurnsClockwise = 3).toPlan(6000, 4000))
        assertNear(three.sourcePointFor(Offset.Zero), left.sourcePointFor(Offset.Zero))
        assertNear(Offset(3000f, 0f), left.sourcePointFor(Offset.Zero))
    }

    @Test
    fun flip_startsAtTheAreasTopRight() {
        val plan = assertNotNull(CropRequest(CropArea.Pixels(0, 0, 3000, 2000), flipHorizontal = true).toPlan(6000, 4000))
        assertEquals(3000, plan.outputWidth)
        assertNear(Offset(3000f, 0f), plan.sourcePointFor(Offset.Zero))
    }

    @Test
    fun outputLimit_applies() {
        val plan = assertNotNull(CropRequest(CropArea.Centered("1:1"), output = CropOutputConfig(512, 512)).toPlan(6000, 4000))
        assertEquals(512, plan.outputWidth)
        assertEquals(512, plan.outputHeight)
    }

    // ───────────── validation ─────────────

    @Test
    fun invalidRequests_failWithoutTouchingThePhoto() = runTest {
        val photo = PhotoResult(uri = "file:/does/not/matter.jpg")
        assertIs<IllegalArgumentException>(cropImage(photo, CropRequest(CropArea.Pixels(0, 0, 0, 10))).exceptionOrNull())
        assertIs<IllegalArgumentException>(cropImage(photo, CropRequest(CropArea.Relative(0.5f, 0f, 0.2f, 1f))).exceptionOrNull())
        assertIs<IllegalArgumentException>(cropImage(photo, CropRequest(CropArea.Centered("wide"))).exceptionOrNull())
    }
}
