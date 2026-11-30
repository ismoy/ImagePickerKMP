package io.github.ismoy.imagepickerkmp.crop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.ismoy.imagepickerkmp.config.CropConfig
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Part of the photo to keep, in the photo as it is displayed (EXIF orientation applied). */
sealed interface CropArea {
    /**
     * The largest area with [aspectRatio] centered in the photo: "width:height" (e.g. "1:1"),
     * [CropConfig.ORIGINAL] or [CropConfig.FREE] (both keep the whole photo).
     */
    data class Centered(val aspectRatio: String = CropConfig.ORIGINAL) : CropArea

    /** A rectangle in the photo's pixels. Parts outside the photo are ignored. */
    data class Pixels(val left: Int, val top: Int, val width: Int, val height: Int) : CropArea

    /**
     * A rectangle as fractions (0–1) of the photo's width and height. Useful to save a crop and
     * apply it again to the same photo at another resolution.
     */
    data class Relative(val left: Float, val top: Float, val right: Float, val bottom: Float) : CropArea
}

/**
 * What [cropImage] does: keeps [area], mirrors it horizontally when [flipHorizontal], then turns
 * it [quarterTurnsClockwise] times by 90° plus [straightenDegrees] (−45° to 45°, clockwise, like
 * the editor's straighten ruler). The area keeps its size and center, so when straightened it is
 * tilted in the photo. [circular] masks the result to a circle (use a square area); [output] sets
 * the size, format and quality. [CropConfig.onCropApplied] returns the editor's crops in this form.
 */
data class CropRequest(
    val area: CropArea = CropArea.Centered(),
    val quarterTurnsClockwise: Int = 0,
    val straightenDegrees: Float = 0f,
    val flipHorizontal: Boolean = false,
    val circular: Boolean = false,
    val output: CropOutputConfig = CropOutputConfig()
)

/** Thrown inside the [Result] of [cropImage] when the photo cannot be cropped. */
class CropException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Crops [photo] without showing the editor, e.g. a centered 1:1 avatar, a batch of photos or a
 * saved crop. It reads the original photo, decodes only what the crop needs and runs off the
 * main thread; it can be cancelled with its coroutine. The result is a new [PhotoResult] in the
 * same place the editor writes its crops (cache file, or a `data:` URL on the web).
 *
 * ```
 * val avatar = cropImage(photo, CropRequest(CropArea.Centered("1:1"), output = CropOutputConfig(512, 512)))
 *     .getOrElse { return showError(it) }
 * ```
 */
suspend fun cropImage(photo: PhotoResult, request: CropRequest = CropRequest()): Result<PhotoResult> {
    request.area.validate()?.let { return Result.failure(IllegalArgumentException(it)) }
    return try {
        val result = cropPhoto(photo, request.circular, request.output) { width, height ->
            request.toPlan(width, height)
        }
        if (result != null) {
            Result.success(result.withExifOf(photo, request.output.metadata))
        } else {
            Result.failure(CropException("Could not crop ${photo.fileName ?: photo.uri}"))
        }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Result.failure(CropException("Could not crop ${photo.fileName ?: photo.uri}", error))
    }
}

/**
 * Crops [photo] with the platform's memory-safe pipeline. [planFor] receives the photo's size
 * after EXIF orientation. Returns null when the photo cannot be read or cropped.
 */
internal expect suspend fun cropPhoto(
    photo: PhotoResult,
    isCircularCrop: Boolean,
    output: CropOutputConfig,
    planFor: (sourceWidth: Int, sourceHeight: Int) -> CropPlan?
): PhotoResult?

private fun CropArea.validate(): String? = when (this) {
    is CropArea.Centered -> if (isValidAspectRatioKey(aspectRatio)) null else "Invalid aspect ratio: $aspectRatio"
    is CropArea.Pixels -> if (width > 0 && height > 0) null else "Crop width and height must be positive"
    is CropArea.Relative -> if (right > left && bottom > top) null else "Crop right/bottom must be greater than left/top"
}

/** Area to keep in source pixels, limited to the photo; null when nothing of it is inside. */
internal fun CropArea.sourceRect(sourceWidth: Int, sourceHeight: Int): Rect? {
    val photo = Rect(0f, 0f, sourceWidth.toFloat(), sourceHeight.toFloat())
    val rect = when (this) {
        is CropArea.Centered -> aspectRatioValue(aspectRatio, sourceWidth.toFloat() / sourceHeight)
            ?.let { fitAspectRatio(photo, it) } ?: photo
        is CropArea.Pixels -> Rect(left.toFloat(), top.toFloat(), (left + width).toFloat(), (top + height).toFloat())
        is CropArea.Relative -> Rect(left * sourceWidth, top * sourceHeight, right * sourceWidth, bottom * sourceHeight)
    }.intersect(photo)
    return rect.takeIf { it.width >= 1f && it.height >= 1f }
}

/** Clockwise quarter turns as 0–3. */
internal fun CropRequest.normalizedQuarterTurns(): Int = ((quarterTurnsClockwise % 4) + 4) % 4

internal fun CropRequest.clampedStraighten(): Float = straightenDegrees.coerceIn(-45f, 45f)

/** Mirrors and rotates [vector] like the editor shows the image: mirror first, then rotate. */
internal fun transformLikeEditor(vector: Offset, rotationDegrees: Float, flipHorizontal: Boolean): Offset {
    val mirrored = if (flipHorizontal) Offset(-vector.x, vector.y) else vector
    val radians = rotationDegrees * PI.toFloat() / 180f
    val cosine = cos(radians)
    val sine = sin(radians)
    return Offset(mirrored.x * cosine - mirrored.y * sine, mirrored.x * sine + mirrored.y * cosine)
}

/**
 * Expresses the request as an editor state, so it reuses [planCrop]: the canvas is the photo at
 * 1:1, the image is mirrored and rotated around its center, and the crop rect is the area's size
 * (swapped by odd quarter turns) around where the area's center ends up.
 */
internal fun CropRequest.toPlan(sourceWidth: Int, sourceHeight: Int): CropPlan? {
    if (sourceWidth <= 0 || sourceHeight <= 0) return null
    val areaRect = area.sourceRect(sourceWidth, sourceHeight) ?: return null
    val turns = normalizedQuarterTurns()
    val rotation = 90f * turns + clampedStraighten()
    val center = Offset(sourceWidth / 2f, sourceHeight / 2f)
    val cropCenter = center + transformLikeEditor(areaRect.center - center, rotation, flipHorizontal)
    val cropSize = if (turns % 2 == 1) Size(areaRect.height, areaRect.width) else areaRect.size
    return planCrop(
        sourceWidth = sourceWidth,
        sourceHeight = sourceHeight,
        cropRect = Rect(cropCenter - Offset(cropSize.width / 2f, cropSize.height / 2f), cropSize),
        canvasSize = Size(sourceWidth.toFloat(), sourceHeight.toFloat()),
        imageScale = 1f,
        rotationDegrees = rotation,
        flipHorizontal = flipHorizontal,
        output = output
    )
}

/**
 * The crop this plan produces as a [CropRequest] with a relative area, so it can be applied again
 * with [cropImage] or reopened with [CropConfig.initialCrop]. [quarterTurnsLeft] and
 * [straightenDegrees] are the editor's.
 */
internal fun CropPlan.toCropRequest(
    quarterTurnsLeft: Int,
    straightenDegrees: Float,
    circular: Boolean,
    output: CropOutputConfig
): CropRequest {
    val turns = ((-quarterTurnsLeft % 4) + 4) % 4
    val center = sourcePointFor(Offset(outputWidth / 2f, outputHeight / 2f))
    val width = outputWidth / outputScale
    val height = outputHeight / outputScale
    val areaWidth = if (turns % 2 == 1) height else width
    val areaHeight = if (turns % 2 == 1) width else height
    return CropRequest(
        area = CropArea.Relative(
            left = (center.x - areaWidth / 2f) / sourceWidth,
            top = (center.y - areaHeight / 2f) / sourceHeight,
            right = (center.x + areaWidth / 2f) / sourceWidth,
            bottom = (center.y + areaHeight / 2f) / sourceHeight
        ),
        quarterTurnsClockwise = turns,
        straightenDegrees = straightenDegrees,
        flipHorizontal = flipHorizontal,
        circular = circular,
        output = output
    )
}

/**
 * Crop rect in editor canvas coordinates (no pan) that shows this request's area.
 * [displayedImageSize] is the image as the editor loaded it; [sourceWidth] × [sourceHeight] is
 * the photo's real size when known, needed to place a [CropArea.Pixels] area.
 */
@Suppress("LongParameterList")
internal fun CropRequest.editorCropRect(
    displayedImageSize: Size,
    sourceWidth: Int?,
    sourceHeight: Int?,
    canvasSize: Size,
    imageScale: Float
): Rect? {
    if (displayedImageSize.width <= 0f || displayedImageSize.height <= 0f) return null
    if (canvasSize.width <= 0f || canvasSize.height <= 0f) return null
    val source = orientedSourceSize(displayedImageSize, sourceWidth, sourceHeight)
        ?: Size(displayedImageSize.width, displayedImageSize.height)
    val areaRect = area.sourceRect(source.width.toInt(), source.height.toInt()) ?: return null
    val toDisplay = displayedImageSize.width / source.width
    val turns = normalizedQuarterTurns()
    val rotation = 90f * turns + clampedStraighten()

    val displayScale = min(
        canvasSize.width / displayedImageSize.width,
        canvasSize.height / displayedImageSize.height
    ) * imageScale
    val imageCenter = Offset(displayedImageSize.width / 2f, displayedImageSize.height / 2f)
    val areaCenter = areaRect.center * toDisplay
    val canvasCenter = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
    val center = canvasCenter + transformLikeEditor(areaCenter - imageCenter, rotation, flipHorizontal) * displayScale
    val width = (if (turns % 2 == 1) areaRect.height else areaRect.width) * toDisplay * displayScale
    val height = (if (turns % 2 == 1) areaRect.width else areaRect.height) * toDisplay * displayScale
    return Rect(center - Offset(width / 2f, height / 2f), Size(width, height))
}

/**
 * The photo's real size oriented like [displayedImageSize] (swapped when EXIF rotation made the
 * reported size landscape but the image is shown portrait, or the other way round), or null
 * when it is unknown.
 */
internal fun orientedSourceSize(displayedImageSize: Size, sourceWidth: Int?, sourceHeight: Int?): Size? {
    if (sourceWidth == null || sourceHeight == null || sourceWidth <= 0 || sourceHeight <= 0) return null
    val swap = displayedImageSize.width > 0f && displayedImageSize.width != displayedImageSize.height &&
        sourceWidth != sourceHeight && (sourceWidth > sourceHeight) != (displayedImageSize.width > displayedImageSize.height)
    return if (swap) Size(sourceHeight.toFloat(), sourceWidth.toFloat()) else Size(sourceWidth.toFloat(), sourceHeight.toFloat())
}
