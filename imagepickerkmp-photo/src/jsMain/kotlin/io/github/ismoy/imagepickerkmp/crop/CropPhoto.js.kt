package io.github.ismoy.imagepickerkmp.crop

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.config.CropOutputFormat
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import kotlinx.coroutines.yield
import org.jetbrains.skia.EncodedImageFormat
import kotlin.coroutines.cancellation.CancellationException
import org.jetbrains.skia.Image

private const val DEFAULT_QUALITY = 95


internal actual suspend fun cropPhoto(
    photo: PhotoResult,
    isCircularCrop: Boolean,
    output: CropOutputConfig,
    planFor: (sourceWidth: Int, sourceHeight: Int) -> CropPlan?
): PhotoResult? = try {
    cropToDataUrl(photo, isCircularCrop, output, planFor)
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (_: Exception) {
    null
}

/**
 * Crops a photo picked in the browser (a `data:` URL) into a `data:` URL, or returns null.
 * The browser runs it on the UI thread, so it yields between steps: the UI stays responsive
 * and a cancel stops it before the next step.
 */
private suspend fun cropToDataUrl(
    photoResult: PhotoResult,
    isCircularCrop: Boolean,
    output: CropOutputConfig,
    planFor: (sourceWidth: Int, sourceHeight: Int) -> CropPlan?
): PhotoResult? {
    val bytes = decodeDataUrl(photoResult.uri) ?: return null
    yield()
    // Same decoder as Coil on the web, so the crop matches what the editor showed.
    val sourceImage = Image.makeFromEncoded(bytes)
    val source = try {
        sourceImage.toComposeImageBitmap()
    } finally {
        sourceImage.close()
    }
    yield()
    val plan = planFor(source.width, source.height) ?: return null
    val cropped = renderCroppedImage(source, plan, isCircularCrop)
    yield()

    val format = output.encodedFormat(needsAlpha = isCircularCrop, webpSupported = true)
    val croppedImage = Image.makeFromBitmap(cropped.asSkiaBitmap())
    val encoded = try {
        croppedImage.encodeToData(format.toSkiaFormat(), output.qualityOr(DEFAULT_QUALITY))?.bytes
    } finally {
        croppedImage.close()
    } ?: return null
    yield()

    val fileName = photoResult.fileName
        ?.substringBeforeLast('.')
        ?.let { "${it}_cropped.${format.fileExtension()}" }
        ?: "cropped_image.${format.fileExtension()}"
    return PhotoResult(
        uri = encodeDataUrl(encoded, format.mimeType()),
        width = cropped.width,
        height = cropped.height,
        fileName = fileName,
        fileSize = encoded.size.toLong(),
        mimeType = format.mimeType(),
        exif = photoResult.exif
    )
}

private fun CropOutputFormat.toSkiaFormat(): EncodedImageFormat = when (this) {
    CropOutputFormat.PNG -> EncodedImageFormat.PNG
    CropOutputFormat.WEBP -> EncodedImageFormat.WEBP
    CropOutputFormat.JPEG, CropOutputFormat.AUTO -> EncodedImageFormat.JPEG
}
