package io.github.ismoy.imagepickerkmp.crop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Largest number of source pixels decoded for one crop (about 192 MB as ARGB). */
internal const val MAX_DECODE_PIXELS = 48_000_000L

/**
 * How to produce the cropped image from the original photo, in the photo's own pixels
 * (after EXIF orientation). An output pixel `o` comes from the source pixel
 * `center + flip⁻¹(rotate⁻¹(o / outputScale - translation))`, which is the inverse of what the
 * editor shows: the image centered, mirrored, rotated, moved under the crop rect, then scaled.
 *
 * [sourceRegion] is the part of the photo the crop needs, so platforms can decode only that.
 */
internal data class CropPlan(
    val sourceWidth: Int,
    val sourceHeight: Int,
    val outputWidth: Int,
    val outputHeight: Int,
    /** Output pixels per source pixel; above 1 only when an exact output size scales up. */
    val outputScale: Float,
    /** Position of the source center relative to the crop's top-left corner, in source pixels. */
    val translation: Offset,
    val rotationDegrees: Float,
    val flipHorizontal: Boolean,
    val sourceRegion: Rect
) {
    val sourceCenter: Offset get() = Offset(sourceWidth / 2f, sourceHeight / 2f)

    /** Source pixel (EXIF-oriented coordinates) that lands on output pixel [output]. */
    fun sourcePointFor(output: Offset): Offset {
        val local = Offset(output.x / outputScale - translation.x, output.y / outputScale - translation.y)
        val radians = -rotationDegrees * PI.toFloat() / 180f
        val cosine = cos(radians)
        val sine = sin(radians)
        val unrotated = Offset(local.x * cosine - local.y * sine, local.x * sine + local.y * cosine)
        val unflipped = if (flipHorizontal) Offset(-unrotated.x, unrotated.y) else unrotated
        return unflipped + sourceCenter
    }

    /**
     * Uniform scale at which to decode the source: enough detail for the output, but no more
     * than [maxDecodePixels] pixels for [sourceRegion]. At most 1 (full resolution).
     */
    fun decodeScale(maxDecodePixels: Long = MAX_DECODE_PIXELS): Float {
        val regionPixels = sourceRegion.width.toDouble() * sourceRegion.height.toDouble()
        val memoryScale = if (regionPixels > maxDecodePixels) sqrt(maxDecodePixels / regionPixels).toFloat() else 1f
        return min(1f, min(outputScale, memoryScale)).coerceAtLeast(1e-4f)
    }

    /**
     * Power-of-two subsampling (as Android's `inSampleSize`) that keeps at least the detail the
     * output needs, made larger when the region would not fit in [maxDecodePixels].
     */
    fun sampleSize(maxDecodePixels: Long = MAX_DECODE_PIXELS): Int {
        var sample = 1
        while (sample * 2 <= 1f / outputScale) sample *= 2
        val regionPixels = sourceRegion.width.toDouble() * sourceRegion.height.toDouble()
        while (regionPixels / (sample.toDouble() * sample) > maxDecodePixels) sample *= 2
        return sample
    }
}

/**
 * Builds the [CropPlan] for the editor state. [cropRect] must already be relative to an image
 * centered in the canvas (pan removed); [imageScale] is the scale given to ApplyCrop.
 * Returns null when sizes are invalid.
 */
@Suppress("LongParameterList")
internal fun planCrop(
    sourceWidth: Int,
    sourceHeight: Int,
    cropRect: Rect,
    canvasSize: Size,
    imageScale: Float,
    rotationDegrees: Float,
    flipHorizontal: Boolean,
    output: CropOutputConfig
): CropPlan? {
    if (sourceWidth <= 0 || sourceHeight <= 0 || canvasSize.width <= 0f || canvasSize.height <= 0f) return null
    val displayScale = min(canvasSize.width / sourceWidth, canvasSize.height / sourceHeight) * imageScale
    if (!displayScale.isFinite() || displayScale <= 0f) return null

    // Snap to the photo's own size when the crop is within a pixel of it (float rounding).
    val cropWidth = snapToSide((cropRect.width / displayScale), sourceWidth, sourceHeight)
    val cropHeight = snapToSide((cropRect.height / displayScale), sourceHeight, sourceWidth)
    if (cropWidth <= 0 || cropHeight <= 0) return null
    val target = output.outputSize(cropWidth, cropHeight)
    // Fill the target: with an exact size of another shape the crop is scaled to cover it and
    // the extra is trimmed equally on both sides, so nothing is stretched.
    val outputScale = max(target.width.toFloat() / cropWidth, target.height.toFloat() / cropHeight)
    val trim = Offset(
        (cropWidth * outputScale - target.width) / (2f * outputScale),
        (cropHeight * outputScale - target.height) / (2f * outputScale)
    )

    val partial = CropPlan(
        sourceWidth = sourceWidth,
        sourceHeight = sourceHeight,
        outputWidth = target.width,
        outputHeight = target.height,
        outputScale = outputScale,
        translation = Offset(
            canvasSize.width / (2f * displayScale) - cropRect.left / displayScale - trim.x,
            canvasSize.height / (2f * displayScale) - cropRect.top / displayScale - trim.y
        ),
        rotationDegrees = rotationDegrees,
        flipHorizontal = flipHorizontal,
        sourceRegion = Rect.Zero
    )

    // Bounding box of the output corners in the source, padded for filtering, inside the photo.
    val corners = listOf(
        Offset.Zero,
        Offset(target.width.toFloat(), 0f),
        Offset(0f, target.height.toFloat()),
        Offset(target.width.toFloat(), target.height.toFloat())
    ).map(partial::sourcePointFor)
    val region = Rect(
        left = (floor(corners.minOf { it.x }) - 2f).coerceIn(0f, sourceWidth.toFloat()),
        top = (floor(corners.minOf { it.y }) - 2f).coerceIn(0f, sourceHeight.toFloat()),
        right = (ceil(corners.maxOf { it.x }) + 2f).coerceIn(0f, sourceWidth.toFloat()),
        bottom = (ceil(corners.maxOf { it.y }) + 2f).coerceIn(0f, sourceHeight.toFloat())
    )
    return partial.copy(
        // A crop entirely outside the photo (possible when not constrained) needs no pixels.
        sourceRegion = if (region.width >= 1f && region.height >= 1f) region else Rect(0f, 0f, 1f, 1f)
    )
}

/** [size] rounded, or exactly one of the photo's sides when it is within a pixel of it. */
private fun snapToSide(size: Float, side: Int, otherSide: Int): Int = when {
    abs(size - side) < 1f -> side
    abs(size - otherSide) < 1f -> otherSide
    else -> size.roundToInt()
}
