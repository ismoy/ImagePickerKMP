package io.github.ismoy.imagepickerkmp.crop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import kotlin.io.encoding.Base64
import kotlin.math.min

/**
 * Draws the output of [plan] from [source], which holds the photo's pixels starting at
 * [sourceOrigin] (source pixels) and decoded at [sourceScale] (decoded pixels per source pixel).
 * Masks to a circle when [isCircularCrop]. Uses only Compose graphics, so it works on every
 * target with a Compose canvas.
 */
internal fun renderCroppedImage(
    source: ImageBitmap,
    plan: CropPlan,
    isCircularCrop: Boolean,
    sourceOrigin: Offset = Offset.Zero,
    sourceScale: Float = 1f
): ImageBitmap {
    val result = ImageBitmap(plan.outputWidth, plan.outputHeight, hasAlpha = true)
    val canvas = Canvas(result)
    if (isCircularCrop) {
        val diameter = min(plan.outputWidth, plan.outputHeight).toFloat()
        canvas.clipPath(
            Path().apply {
                addOval(
                    Rect(
                        offset = Offset((plan.outputWidth - diameter) / 2f, (plan.outputHeight - diameter) / 2f),
                        size = Size(diameter, diameter)
                    )
                )
            }
        )
    }
    // Canvas operations apply to the image in reverse order: place the decoded pixels in source
    // coordinates, center, mirror, rotate, move under the crop, then scale to the output.
    canvas.scale(plan.outputScale, plan.outputScale)
    canvas.translate(plan.translation.x, plan.translation.y)
    canvas.rotate(plan.rotationDegrees)
    if (plan.flipHorizontal) canvas.scale(-1f, 1f)
    canvas.translate(-plan.sourceCenter.x + sourceOrigin.x, -plan.sourceCenter.y + sourceOrigin.y)
    canvas.scale(1f / sourceScale, 1f / sourceScale)
    canvas.drawImage(source, Offset.Zero, Paint().apply { filterQuality = FilterQuality.High })
    return result
}

/** Bytes of a base64 `data:` URL, or null when [uri] is not one. */
internal fun decodeDataUrl(uri: String): ByteArray? {
    if (!uri.startsWith("data:")) return null
    val comma = uri.indexOf(',')
    if (comma < 0 || !uri.substring(0, comma).endsWith(";base64")) return null
    return runCatching { Base64.decode(uri.substring(comma + 1)) }.getOrNull()
}

internal fun encodeDataUrl(bytes: ByteArray, mimeType: String): String =
    "data:$mimeType;base64,${Base64.encode(bytes)}"
