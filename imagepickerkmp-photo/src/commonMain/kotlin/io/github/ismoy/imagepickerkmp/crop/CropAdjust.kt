package io.github.ismoy.imagepickerkmp.crop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.min

/** The rect moved by ([dx], [dy]) and kept inside [limits]. */
internal fun Rect.nudgedWithin(dx: Float, dy: Float, limits: Rect): Rect =
    translate(dx, dy).constrainTo(limits)

/**
 * The rect scaled by [factor] around its center, keeping its shape: no smaller than [minSize]
 * on its shorter side and no larger than [limits], then moved inside them.
 */
internal fun Rect.scaledWithin(factor: Float, limits: Rect, minSize: Float): Rect {
    if (width <= 0f || height <= 0f || limits.width <= 0f || limits.height <= 0f) return this
    val maxFactor = min(limits.width / width, limits.height / height)
    val minFactor = (minSize / min(width, height)).coerceAtMost(maxFactor)
    val applied = factor.coerceIn(minFactor, maxFactor)
    val size = Size(width * applied, height * applied)
    return Rect(center - Offset(size.width / 2f, size.height / 2f), size).constrainTo(limits)
}
