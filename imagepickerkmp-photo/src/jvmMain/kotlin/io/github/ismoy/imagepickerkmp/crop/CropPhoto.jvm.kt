package io.github.ismoy.imagepickerkmp.crop

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.config.CropOutputFormat
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import java.net.URI

private const val DEFAULT_QUALITY = 95


internal actual suspend fun cropPhoto(
    photo: PhotoResult,
    isCircularCrop: Boolean,
    output: CropOutputConfig,
    planFor: (sourceWidth: Int, sourceHeight: Int) -> CropPlan?
): PhotoResult? = withContext(Dispatchers.IO) {
    val job = coroutineContext.job
    runCatching { cropToFile(photo, isCircularCrop, output, isCancelled = { !job.isActive }, planFor = planFor) }
        .getOrNull()
        .also { ensureActive() }
}

/**
 * Crops the photo into a temporary file. Returns null when it cannot be cropped or [isCancelled]
 * turns true between steps.
 */
private fun cropToFile(
    photoResult: PhotoResult,
    isCircularCrop: Boolean,
    output: CropOutputConfig,
    isCancelled: () -> Boolean,
    planFor: (sourceWidth: Int, sourceHeight: Int) -> CropPlan?
): PhotoResult? {
    val bytes = readImageBytes(photoResult.uri) ?: return null
    // Same decoder as Coil on desktop, so the crop matches what the editor showed.
    val source = Image.makeFromEncoded(bytes).use { it.toComposeImageBitmap() }
    if (isCancelled()) return null
    val plan = planFor(source.width, source.height) ?: return null
    val cropped = renderCroppedImage(source, plan, isCircularCrop)
    if (isCancelled()) return null

    val format = output.encodedFormat(needsAlpha = isCircularCrop, webpSupported = true)
    val encoded = Image.makeFromBitmap(cropped.asSkiaBitmap()).use { image ->
        image.encodeToData(format.toSkiaFormat(), output.qualityOr(DEFAULT_QUALITY))?.bytes
    } ?: return null
    if (isCancelled()) return null

    val file = File.createTempFile("cropped_image_", ".${format.fileExtension()}").apply {
        writeBytes(encoded)
        deleteOnExit()
    }
    return PhotoResult(
        uri = file.toURI().toString(),
        width = cropped.width,
        height = cropped.height,
        fileName = file.name,
        fileSize = file.length(),
        mimeType = format.mimeType(),
        exif = photoResult.exif
    )
}

private fun readImageBytes(uri: String): ByteArray? {
    decodeDataUrl(uri)?.let { return it }
    val file = if (uri.startsWith("file:")) File(URI(uri)) else File(uri)
    return file.takeIf { it.isFile }?.readBytes()
}

private fun CropOutputFormat.toSkiaFormat(): EncodedImageFormat = when (this) {
    CropOutputFormat.PNG -> EncodedImageFormat.PNG
    CropOutputFormat.WEBP -> EncodedImageFormat.WEBP
    CropOutputFormat.JPEG, CropOutputFormat.AUTO -> EncodedImageFormat.JPEG
}
