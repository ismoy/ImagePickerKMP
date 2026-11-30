package io.github.ismoy.imagepickerkmp.domain.utils

import androidx.compose.ui.geometry.Rect
import io.github.ismoy.imagepickerkmp.crop.nudgedWithin
import io.github.ismoy.imagepickerkmp.crop.scaledWithin
import kotlin.test.Test
import kotlin.test.assertEquals

class CropAdjustTest {

    private val limits = Rect(0f, 0f, 1000f, 800f)
    private val crop = Rect(300f, 200f, 500f, 400f)

    @Test
    fun nudge_movesAndStopsAtTheEdge() {
        assertEquals(Rect(320f, 200f, 520f, 400f), crop.nudgedWithin(20f, 0f, limits))
        assertEquals(Rect(800f, 200f, 1000f, 400f), crop.nudgedWithin(5000f, 0f, limits))
        assertEquals(Rect(300f, 0f, 500f, 200f), crop.nudgedWithin(0f, -5000f, limits))
    }

    @Test
    fun scale_keepsCenterAndShape() {
        val bigger = crop.scaledWithin(1.5f, limits, minSize = 50f)
        assertEquals(crop.center, bigger.center)
        assertEquals(300f, bigger.width, 0.01f)
        assertEquals(300f, bigger.height, 0.01f)
    }

    @Test
    fun scale_isLimitedByTheAreaAndTheMinimum() {
        val huge = crop.scaledWithin(100f, limits, minSize = 50f)
        assertEquals(800f, huge.width, 0.01f)
        assertEquals(800f, huge.height, 0.01f)
        val tiny = crop.scaledWithin(0.01f, limits, minSize = 50f)
        assertEquals(50f, tiny.width, 0.01f)
    }

    @Test
    fun scale_nearTheEdgeMovesInside() {
        val atEdge = Rect(900f, 700f, 1000f, 800f)
        val bigger = atEdge.scaledWithin(2f, limits, minSize = 10f)
        assertEquals(Rect(800f, 600f, 1000f, 800f), bigger)
    }
}
