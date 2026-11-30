package io.github.ismoy.imagepickerkmp.crop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.picker.PhotoResult

/**
 * Several photos cropped one after the other. Each photo ends up cropped, or unchanged when the
 * user skips it; [results] keeps the original order.
 */
internal class CropBatch(val photos: List<PhotoResult>) {
    private val finished = arrayOfNulls<PhotoResult>(photos.size)

    /** Position of the photo being edited, 0-based; equals the photo count when done. */
    var index by mutableIntStateOf(0)
        private set

    val current: PhotoResult? get() = photos.getOrNull(index)
    val isDone: Boolean get() = index >= photos.size
    val remaining: List<PhotoResult> get() = photos.drop(index)

    /** Stores [result] for the current photo and moves on; returns true when the batch is done. */
    fun accept(result: PhotoResult): Boolean {
        if (isDone) return true
        finished[index] = result
        index++
        return isDone
    }

    /** Keeps the current photo uncropped; returns true when the batch is done. */
    fun skip(): Boolean = current?.let(::accept) ?: true

    /** Stores [results] for the remaining photos, in order, and finishes the batch. */
    fun finishWith(results: List<PhotoResult>) {
        results.forEachIndexed { offset, result ->
            if (index + offset < photos.size) finished[index + offset] = result
        }
        index = photos.size
    }

    /** Cropped (or skipped) photos in the original order. */
    fun results(): List<PhotoResult> = photos.indices.map { finished[it] ?: photos[it] }
}

/**
 * A request that crops other photos "the same way" as [applied]: the same output shape centered
 * in each photo, with the same quarter turns, mirroring and circular mask. [resultWidth] ×
 * [resultHeight] is the size of the crop the user made. Straightening is specific to one photo
 * and is not repeated.
 */
internal fun sameShapeRequest(
    applied: CropRequest,
    resultWidth: Int?,
    resultHeight: Int?,
    output: CropOutputConfig
): CropRequest {
    val shape = if (resultWidth != null && resultHeight != null && resultWidth > 0 && resultHeight > 0) {
        // The area is measured before the turns, so odd turns swap the result's sides.
        val oddTurns = applied.normalizedQuarterTurns() % 2 == 1
        if (oddTurns) "$resultHeight:$resultWidth" else "$resultWidth:$resultHeight"
    } else {
        null
    }
    return applied.copy(
        area = shape?.let { CropArea.Centered(it) } ?: applied.area,
        straightenDegrees = 0f,
        output = output
    )
}
