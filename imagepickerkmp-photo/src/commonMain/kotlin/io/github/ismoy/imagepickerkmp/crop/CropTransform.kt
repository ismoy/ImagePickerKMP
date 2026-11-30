package io.github.ismoy.imagepickerkmp.crop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.ismoy.imagepickerkmp.config.CropConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal const val ASPECT_RATIO_FREE = CropConfig.FREE
internal const val ASPECT_RATIO_ORIGINAL = CropConfig.ORIGINAL

/** Default aspect ratio presets shown in the crop editor, in display order. */
internal val CropAspectRatioPresets = CropConfig.DefaultAspectRatios

/** Aspect ratios the editor offers, the one it starts with, and whether the user may change it. */
internal data class CropAspectRatioOptions(
    val presets: List<String>,
    val initial: String,
    val selectable: Boolean
)

internal fun isValidAspectRatioKey(key: String): Boolean =
    key == ASPECT_RATIO_FREE || key == ASPECT_RATIO_ORIGINAL || aspectRatioValue(key, null) != null

internal fun CropConfig.aspectRatioOptions(): CropAspectRatioOptions {
    // An exact output size only has one shape that is not stretched.
    output.exactSize?.let { size ->
        val key = "${size.width}:${size.height}"
        return CropAspectRatioOptions(presets = listOf(key), initial = key, selectable = false)
    }
    val configured = aspectRatios.map { it.trim() }.filter(::isValidAspectRatioKey).distinct()
    var presets = configured.ifEmpty { CropAspectRatioPresets }
    if (!freeformCrop) presets = presets - ASPECT_RATIO_FREE
    if (presets.isEmpty()) presets = listOf(ASPECT_RATIO_ORIGINAL)

    val requested = initialAspectRatio?.trim()?.takeIf {
        isValidAspectRatioKey(it) && (freeformCrop || it != ASPECT_RATIO_FREE)
    }
    val initial = requested ?: if (ASPECT_RATIO_FREE in presets) ASPECT_RATIO_FREE else presets.first()
    if (initial !in presets) presets = listOf(initial) + presets

    return CropAspectRatioOptions(
        presets = presets,
        initial = initial,
        selectable = !aspectRatioLocked && presets.size > 1
    )
}

/**
 * Returns the width / height ratio for a preset key, or null for a free crop.
 * [originalRatio] is used for [ASPECT_RATIO_ORIGINAL].
 */
internal fun aspectRatioValue(key: String, originalRatio: Float?): Float? = when (key) {
    ASPECT_RATIO_FREE -> null
    ASPECT_RATIO_ORIGINAL -> originalRatio?.takeIf { it.isFinite() && it > 0f }
    else -> {
        val parts = key.split(":")
        val width = parts.getOrNull(0)?.toFloatOrNull()
        val height = parts.getOrNull(1)?.toFloatOrNull()
        if (width != null && height != null && width > 0f && height > 0f) width / height else null
    }
}

internal fun isOddQuarterTurn(quarterTurns: Int): Boolean = quarterTurns % 2 != 0

/** Total rotation applied to the image: 90° left steps plus the fine straighten angle. */
internal fun totalRotationDegrees(quarterTurns: Int, straightenDegrees: Float): Float =
    -90f * quarterTurns + straightenDegrees

/**
 * Bounds of the image frame on the canvas after the 90° turns, refitted to the canvas and
 * scaled by [zoom]. The crop rect lives inside this frame.
 */
internal fun cropFrameBounds(imageSize: Size, canvasSize: Size, quarterTurns: Int, zoom: Float): Rect? {
    if (!imageSize.isValid() || !canvasSize.isValid()) return null

    val frameWidth = if (isOddQuarterTurn(quarterTurns)) imageSize.height else imageSize.width
    val frameHeight = if (isOddQuarterTurn(quarterTurns)) imageSize.width else imageSize.height
    val fitScale = min(canvasSize.width / frameWidth, canvasSize.height / frameHeight)
    val scaledSize = Size(frameWidth * fitScale * zoom, frameHeight * fitScale * zoom)
    return Rect(
        offset = Offset(
            x = (canvasSize.width - scaledSize.width) / 2f,
            y = (canvasSize.height - scaledSize.height) / 2f
        ),
        size = scaledSize
    )
}

/**
 * Scale to apply to the image, relative to fitting it unrotated in the canvas. It refits the
 * image after 90° turns and zooms in while straightening so the frame never shows empty corners.
 * The same value is passed to [ApplyCrop] as its zoom level.
 */
internal fun cropImageScale(
    imageSize: Size,
    canvasSize: Size,
    quarterTurns: Int,
    straightenDegrees: Float,
    zoom: Float
): Float {
    if (!imageSize.isValid() || !canvasSize.isValid()) return zoom

    val unrotatedFit = min(canvasSize.width / imageSize.width, canvasSize.height / imageSize.height)
    val frame = cropFrameBounds(imageSize, canvasSize, quarterTurns, 1f) ?: return zoom
    val frameWidth = if (isOddQuarterTurn(quarterTurns)) frame.height else frame.width
    val quarterTurnFit = frameWidth / (imageSize.width * unrotatedFit)
    return zoom * quarterTurnFit * straightenCoverScale(frame.size, straightenDegrees)
}

/** Scale that lets a [frameSize] image rotated by [degrees] still cover the whole frame. */
internal fun straightenCoverScale(frameSize: Size, degrees: Float): Float {
    if (degrees == 0f || !frameSize.isValid()) return 1f
    val radians = degrees * PI.toFloat() / 180f
    val cosine = abs(cos(radians))
    val sine = abs(sin(radians))
    return max(
        cosine + frameSize.height / frameSize.width * sine,
        frameSize.width / frameSize.height * sine + cosine
    )
}

/** Largest rect with the given [ratio] that fits in [bounds], centered on it. */
internal fun fitAspectRatio(bounds: Rect, ratio: Float): Rect {
    if (bounds.width <= 0f || bounds.height <= 0f || ratio <= 0f) return bounds
    val width = min(bounds.width, bounds.height * ratio)
    val height = width / ratio
    return Rect(
        left = bounds.center.x - width / 2f,
        top = bounds.center.y - height / 2f,
        right = bounds.center.x + width / 2f,
        bottom = bounds.center.y + height / 2f
    )
}

/**
 * Area the crop rect may use: the image frame moved by the pan offset, limited to the visible
 * canvas so the crop never goes off-screen. Without [constrainToImage] it is the whole canvas.
 */
internal fun visibleCropBounds(frame: Rect?, canvasSize: Size, constrainToImage: Boolean): Rect {
    val canvas = Rect(0f, 0f, canvasSize.width, canvasSize.height)
    if (!constrainToImage || frame == null) return canvas
    val visible = frame.intersect(canvas)
    return if (visible.width > 0f && visible.height > 0f) visible else canvas
}

/**
 * Limits the pan offset of the image. When the crop is constrained to the image, the panned
 * [frame] must keep covering [cropRect]; when the frame is smaller than the crop along an axis it
 * is centered on the crop instead. Otherwise the image center only has to stay inside the canvas.
 */
internal fun clampPanOffset(
    pan: Offset,
    frame: Rect,
    cropRect: Rect,
    canvasSize: Size,
    constrainToImage: Boolean
): Offset {
    if (!constrainToImage || cropRect.width <= 0f || cropRect.height <= 0f) {
        return Offset(
            x = pan.x.coerceIn(-canvasSize.width / 2f, canvasSize.width / 2f),
            y = pan.y.coerceIn(-canvasSize.height / 2f, canvasSize.height / 2f)
        )
    }

    fun clampAxis(value: Float, frameStart: Float, frameEnd: Float, cropStart: Float, cropEnd: Float): Float {
        val min = cropEnd - frameEnd
        val max = cropStart - frameStart
        return if (min <= max) value.coerceIn(min, max) else (min + max) / 2f
    }

    return Offset(
        x = clampAxis(pan.x, frame.left, frame.right, cropRect.left, cropRect.right),
        y = clampAxis(pan.y, frame.top, frame.bottom, cropRect.top, cropRect.bottom)
    )
}

/** Mirrors [rect] around the vertical center line of a canvas of [canvasWidth]. */
internal fun Rect.mirrorHorizontally(canvasWidth: Float): Rect =
    Rect(left = canvasWidth - right, top = top, right = canvasWidth - left, bottom = bottom)

/** Shrinks and moves the rect so it stays inside [bounds], keeping its aspect ratio. */
internal fun Rect.constrainTo(bounds: Rect): Rect {
    if (width <= 0f || height <= 0f || bounds.width <= 0f || bounds.height <= 0f) {
        return this
    }

    val scale = min(1f, min(bounds.width / width, bounds.height / height))
    val constrainedWidth = min(width * scale, bounds.width)
    val constrainedHeight = min(height * scale, bounds.height)
    val maxLeft = max(bounds.left, bounds.right - constrainedWidth)
    val maxTop = max(bounds.top, bounds.bottom - constrainedHeight)
    val constrainedLeft = left.coerceIn(bounds.left, maxLeft)
    val constrainedTop = top.coerceIn(bounds.top, maxTop)
    return Rect(
        left = constrainedLeft,
        top = constrainedTop,
        right = constrainedLeft + constrainedWidth,
        bottom = constrainedTop + constrainedHeight
    )
}

/**
 * Resizes the crop rect from [handle] while keeping [ratio] (width / height). Corner handles
 * keep the opposite corner fixed; edge handles keep the opposite edge and the center line.
 */
internal fun resizeCropRectWithAspectRatio(
    currentRect: Rect,
    handle: CropHandle,
    dragAmount: Offset,
    bounds: Rect,
    ratio: Float,
    minSize: Float = MIN_CROP_SIZE
): Rect {
    if (ratio <= 0f || currentRect.width <= 0f || currentRect.height <= 0f) return currentRect

    val growsRight = handle == CropHandle.TOP_RIGHT || handle == CropHandle.BOTTOM_RIGHT ||
        handle == CropHandle.RIGHT_CENTER
    val growsDown = handle == CropHandle.BOTTOM_LEFT || handle == CropHandle.BOTTOM_RIGHT ||
        handle == CropHandle.BOTTOM_CENTER
    val minWidth = max(minSize, minSize * ratio)

    return when (handle) {
        CropHandle.TOP_LEFT, CropHandle.TOP_RIGHT,
        CropHandle.BOTTOM_LEFT, CropHandle.BOTTOM_RIGHT -> {
            val anchorX = if (growsRight) currentRect.left else currentRect.right
            val anchorY = if (growsDown) currentRect.top else currentRect.bottom
            val proposedWidth = currentRect.width + if (growsRight) dragAmount.x else -dragAmount.x
            val proposedHeight = currentRect.height + if (growsDown) dragAmount.y else -dragAmount.y
            val widthChange = abs(proposedWidth / currentRect.width - 1f)
            val heightChange = abs(proposedHeight / currentRect.height - 1f)
            val desiredWidth = if (widthChange >= heightChange) proposedWidth else proposedHeight * ratio

            val maxWidth = if (growsRight) bounds.right - anchorX else anchorX - bounds.left
            val maxHeight = if (growsDown) bounds.bottom - anchorY else anchorY - bounds.top
            val widthLimit = min(maxWidth, maxHeight * ratio)
            val width = desiredWidth.coerceAtMost(widthLimit).coerceAtLeast(min(minWidth, widthLimit))
            val height = width / ratio

            val left = if (growsRight) anchorX else anchorX - width
            val top = if (growsDown) anchorY else anchorY - height
            Rect(left, top, left + width, top + height)
        }

        CropHandle.TOP_CENTER, CropHandle.BOTTOM_CENTER -> {
            val anchorY = if (growsDown) currentRect.top else currentRect.bottom
            val centerX = currentRect.center.x
            val desiredHeight = currentRect.height + if (growsDown) dragAmount.y else -dragAmount.y
            val maxHeight = if (growsDown) bounds.bottom - anchorY else anchorY - bounds.top
            val maxWidth = 2f * min(centerX - bounds.left, bounds.right - centerX)
            val widthLimit = min(maxHeight * ratio, maxWidth)
            val width = (desiredHeight * ratio).coerceAtMost(widthLimit)
                .coerceAtLeast(min(minWidth, widthLimit))
            val height = width / ratio
            val top = if (growsDown) anchorY else anchorY - height
            Rect(centerX - width / 2f, top, centerX + width / 2f, top + height)
        }

        CropHandle.LEFT_CENTER, CropHandle.RIGHT_CENTER -> {
            val anchorX = if (growsRight) currentRect.left else currentRect.right
            val centerY = currentRect.center.y
            val desiredWidth = currentRect.width + if (growsRight) dragAmount.x else -dragAmount.x
            val maxWidth = if (growsRight) bounds.right - anchorX else anchorX - bounds.left
            val maxHeight = 2f * min(centerY - bounds.top, bounds.bottom - centerY)
            val widthLimit = min(maxWidth, maxHeight * ratio)
            val width = desiredWidth.coerceAtMost(widthLimit).coerceAtLeast(min(minWidth, widthLimit))
            val height = width / ratio
            val left = if (growsRight) anchorX else anchorX - width
            Rect(left, centerY - height / 2f, left + width, centerY + height / 2f)
        }
    }
}

private fun Size.isValid(): Boolean = width > 0f && height > 0f && width.isFinite() && height.isFinite()
