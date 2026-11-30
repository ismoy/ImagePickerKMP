package io.github.ismoy.imagepickerkmp.crop

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.config.CropOutputFormat
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal data class PixelSize(val width: Int, val height: Int)

/** The exact [CropOutputConfig.width] × [CropOutputConfig.height], when both are set and positive. */
internal val CropOutputConfig.exactSize: PixelSize?
    get() {
        val exactWidth = this.width?.takeIf { it > 0 } ?: return null
        val exactHeight = this.height?.takeIf { it > 0 } ?: return null
        return PixelSize(exactWidth, exactHeight)
    }

/**
 * Output size for a crop of [width] × [height] source pixels: the exact size when configured
 * (one exact side scales the other proportionally), otherwise the crop fitted inside the
 * maximums, keeping the aspect ratio and never scaling up.
 */
internal fun CropOutputConfig.outputSize(width: Int, height: Int): PixelSize {
    if (width <= 0 || height <= 0) return PixelSize(width, height)
    exactSize?.let { return it }
    this.width?.takeIf { it > 0 }?.let { exactWidth ->
        return PixelSize(exactWidth, max(1, (exactWidth.toFloat() * height / width).roundToInt()))
    }
    this.height?.takeIf { it > 0 }?.let { exactHeight ->
        return PixelSize(max(1, (exactHeight.toFloat() * width / height).roundToInt()), exactHeight)
    }
    val widthScale = maxWidth?.takeIf { it > 0 }?.let { it.toFloat() / width } ?: 1f
    val heightScale = maxHeight?.takeIf { it > 0 }?.let { it.toFloat() / height } ?: 1f
    val scale = min(1f, min(widthScale, heightScale))
    if (scale >= 1f) return PixelSize(width, height)
    return PixelSize(
        width = max(1, (width * scale).roundToInt()),
        height = max(1, (height * scale).roundToInt())
    )
}

/** Concrete format to write: AUTO and unsupported WebP become PNG with transparency, else JPEG. */
internal fun CropOutputConfig.encodedFormat(needsAlpha: Boolean, webpSupported: Boolean): CropOutputFormat =
    when (format) {
        CropOutputFormat.JPEG, CropOutputFormat.PNG -> format
        CropOutputFormat.WEBP -> if (webpSupported) CropOutputFormat.WEBP else autoFormat(needsAlpha)
        CropOutputFormat.AUTO -> autoFormat(needsAlpha)
    }

private fun autoFormat(needsAlpha: Boolean) = if (needsAlpha) CropOutputFormat.PNG else CropOutputFormat.JPEG

internal fun CropOutputConfig.qualityOr(platformDefault: Int): Int = (quality ?: platformDefault).coerceIn(1, 100)

internal fun CropOutputFormat.fileExtension(): String = when (this) {
    CropOutputFormat.PNG -> "png"
    CropOutputFormat.WEBP -> "webp"
    CropOutputFormat.JPEG, CropOutputFormat.AUTO -> "jpg"
}

internal fun CropOutputFormat.mimeType(): String = when (this) {
    CropOutputFormat.PNG -> "image/png"
    CropOutputFormat.WEBP -> "image/webp"
    CropOutputFormat.JPEG, CropOutputFormat.AUTO -> "image/jpeg"
}

/**
 * Pixel size the crop will produce. [sourceWidth] × [sourceHeight] are the photo's real pixels
 * (swapped if needed to match the orientation of [displayedImageSize]); [imageScale] is the scale
 * passed to ApplyCrop. Returns null when the photo size is unknown.
 */
@Suppress("LongParameterList")
internal fun CropOutputConfig.estimatedOutputSize(
    cropRect: Rect,
    canvasSize: Size,
    displayedImageSize: Size,
    sourceWidth: Int?,
    sourceHeight: Int?,
    imageScale: Float
): PixelSize? {
    if (sourceWidth == null || sourceHeight == null || sourceWidth <= 0 || sourceHeight <= 0) return null
    if (cropRect.width <= 0f || canvasSize.width <= 0f || canvasSize.height <= 0f || imageScale <= 0f) return null

    val oriented = orientedSourceSize(displayedImageSize, sourceWidth, sourceHeight) ?: return null
    val width = oriented.width
    val height = oriented.height
    val displayScale = min(canvasSize.width / width, canvasSize.height / height) * imageScale
    val cropWidth = (cropRect.width / displayScale).roundToInt()
    val cropHeight = (cropRect.height / displayScale).roundToInt()
    if (cropWidth <= 0 || cropHeight <= 0) return null
    return outputSize(cropWidth, cropHeight)
}
