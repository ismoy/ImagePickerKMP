package io.github.ismoy.imagepickerkmp.crop

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.config.CropOutputFormat
import io.github.ismoy.imagepickerkmp.config.ImagePickerUiConstants.NUMBER_HUNDRED
import io.github.ismoy.imagepickerkmp.config.ImagePickerUiConstants.PREFIX_CROPPED_IMAGE
import io.github.ismoy.imagepickerkmp.logger.PhotoLogger
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.floor
import android.graphics.Rect as AndroidRect

/** Attempts per crop; each retry after running out of memory decodes at half the resolution. */
private const val MAX_DECODE_ATTEMPTS = 3

/** Crops the photo as the editor shows it; returns [photoResult] unchanged if cropping fails. */
internal suspend fun applyCropUtils(
    context: Context,
    photoResult: PhotoResult,
    cropRect: Rect,
    canvasSize: Size,
    isCircularCrop: Boolean,
    zoomLevel: Float = 1f,
    rotationAngle: Float = 0f,
    flipHorizontal: Boolean = false,
    output: CropOutputConfig = CropOutputConfig()
): PhotoResult = cropPhotoAndroid(context, photoResult, isCircularCrop, output) { width, height ->
    planCrop(width, height, cropRect, canvasSize, zoomLevel, rotationAngle, flipHorizontal, output)
} ?: photoResult

/**
 * Crops the original photo without decoding all of it: only the region the crop needs is decoded,
 * subsampled when the output is smaller, and the result is drawn straight at the output size.
 * Running out of memory retries at a lower resolution instead of crashing. [planFor] receives the
 * photo's size after EXIF orientation. Returns null when the photo cannot be cropped.
 */
internal suspend fun cropPhotoAndroid(
    context: Context,
    photoResult: PhotoResult,
    isCircularCrop: Boolean,
    output: CropOutputConfig,
    planFor: (sourceWidth: Int, sourceHeight: Int) -> CropPlan?
): PhotoResult? = withContext(Dispatchers.IO) {
    try {
        val uri = photoResult.uri.toUri()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

        // The editor shows the photo with its EXIF orientation applied; decoders work on raw pixels.
        val exifMatrix = exifTransform(readExifOrientation(context, uri), bounds.outWidth, bounds.outHeight)
        val oriented = RectF(0f, 0f, bounds.outWidth.toFloat(), bounds.outHeight.toFloat())
            .also { exifMatrix.mapRect(it) }
        val plan = planFor(oriented.width().toInt(), oriented.height().toInt()) ?: return@withContext null

        var sampleSize = plan.sampleSize()
        var croppedBitmap: Bitmap? = null
        for (attempt in 1..MAX_DECODE_ATTEMPTS) {
            ensureActive()
            try {
                croppedBitmap = renderPlan(context, uri, plan, exifMatrix, bounds.outWidth, bounds.outHeight, sampleSize)
                break
            } catch (error: OutOfMemoryError) {
                PhotoLogger.debug("applyCropUtils out of memory at sample $sampleSize, retrying")
                sampleSize *= 2
            }
        }
        val renderedBitmap = croppedBitmap ?: return@withContext null
        ensureActive()

        val finalBitmap = if (isCircularCrop) {
            createCircularBitmap(renderedBitmap).also { renderedBitmap.recycle() }
        } else {
            renderedBitmap
        }
        val croppedWidth = finalBitmap.width
        val croppedHeight = finalBitmap.height

        context.cacheDir.listFiles { file -> file.name.startsWith(PREFIX_CROPPED_IMAGE) }
            ?.forEach { it.delete() }

        val format = output.encodedFormat(
            needsAlpha = isCircularCrop || finalBitmap.hasAlpha(),
            webpSupported = true
        )
        val outputFile = File(
            context.cacheDir,
            "$PREFIX_CROPPED_IMAGE${System.currentTimeMillis()}.${format.fileExtension()}"
        )
        try {
            FileOutputStream(outputFile).use { outputStream ->
                val quality = if (format == CropOutputFormat.PNG) NUMBER_HUNDRED else output.qualityOr(95)
                finalBitmap.compress(format.toCompressFormat(quality), quality, outputStream)
            }
        } finally {
            finalBitmap.recycle()
        }
        ensureActive()
        copyCropMetadata(context, uri, outputFile, output.metadata, croppedWidth, croppedHeight)

        PhotoResult(
            uri = outputFile.absolutePath,
            width = croppedWidth,
            height = croppedHeight,
            fileName = outputFile.name,
            fileSize = outputFile.length(),
            mimeType = format.mimeType()
        )
    } catch (exception: Exception) {
        if (exception is kotlinx.coroutines.CancellationException) throw exception
        PhotoLogger.debug("applyCropUtils error: ${exception.javaClass.simpleName}")
        null
    } catch (error: OutOfMemoryError) {
        PhotoLogger.debug("applyCropUtils out of memory")
        null
    }
}

/** Decodes the region [plan] needs at [sampleSize] and draws it at the output size. */
@Suppress("LongParameterList")
private fun renderPlan(
    context: Context,
    uri: Uri,
    plan: CropPlan,
    exifMatrix: Matrix,
    rawWidth: Int,
    rawHeight: Int,
    sampleSize: Int
): Bitmap? {
    val rawToOriented = Matrix(exifMatrix)
    val orientedToRaw = Matrix().also { rawToOriented.invert(it) }
    val rawRegionF = RectF(
        plan.sourceRegion.left, plan.sourceRegion.top, plan.sourceRegion.right, plan.sourceRegion.bottom
    ).also { orientedToRaw.mapRect(it) }
    val rawRegion = AndroidRect(
        floor(rawRegionF.left).toInt().coerceIn(0, rawWidth - 1),
        floor(rawRegionF.top).toInt().coerceIn(0, rawHeight - 1),
        ceil(rawRegionF.right).toInt().coerceIn(1, rawWidth),
        ceil(rawRegionF.bottom).toInt().coerceIn(1, rawHeight)
    )
    val (decoded, decodedRegion) = decodeRegion(context, uri, rawRegion, rawWidth, rawHeight, sampleSize)
        ?: return null

    try {
        val output = Bitmap.createBitmap(plan.outputWidth, plan.outputHeight, Bitmap.Config.ARGB_8888)
        output.setHasAlpha(decoded.hasAlpha())
        // Decoded pixels -> raw pixels -> oriented source -> output, the same steps as the editor.
        val matrix = Matrix().apply {
            setScale(
                decodedRegion.width().toFloat() / decoded.width,
                decodedRegion.height().toFloat() / decoded.height
            )
            postTranslate(decodedRegion.left.toFloat(), decodedRegion.top.toFloat())
            postConcat(rawToOriented)
            postTranslate(-plan.sourceCenter.x, -plan.sourceCenter.y)
            if (plan.flipHorizontal) postScale(-1f, 1f)
            postRotate(plan.rotationDegrees)
            postTranslate(plan.translation.x, plan.translation.y)
            postScale(plan.outputScale, plan.outputScale)
        }
        Canvas(output).drawBitmap(decoded, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return output
    } finally {
        decoded.recycle()
    }
}

/**
 * Decodes [region] of the raw photo at [sampleSize]. Formats the region decoder cannot read fall
 * back to decoding the whole photo, subsampled to stay within [MAX_DECODE_PIXELS].
 * Returns the bitmap and the raw region it covers.
 */
@Suppress("LongParameterList")
private fun decodeRegion(
    context: Context,
    uri: Uri,
    region: AndroidRect,
    rawWidth: Int,
    rawHeight: Int,
    sampleSize: Int
): Pair<Bitmap, AndroidRect>? {
    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val regionBitmap = try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val decoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                BitmapRegionDecoder.newInstance(stream)
            } else {
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(stream, false)
            }
            try {
                decoder?.decodeRegion(region, options)
            } finally {
                decoder?.recycle()
            }
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
    if (regionBitmap != null) return regionBitmap to region

    var fullSample = sampleSize
    while (rawWidth.toLong() * rawHeight / (fullSample.toLong() * fullSample) > MAX_DECODE_PIXELS) fullSample *= 2
    options.inSampleSize = fullSample
    val fullBitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?: return null
    return fullBitmap to AndroidRect(0, 0, rawWidth, rawHeight)
}

private fun readExifOrientation(context: Context, uri: Uri): Int = try {
    context.contentResolver.openInputStream(uri)?.use { stream ->
        ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } ?: ExifInterface.ORIENTATION_NORMAL
} catch (_: Exception) {
    ExifInterface.ORIENTATION_NORMAL
}

/** Maps raw pixels to EXIF-oriented pixels, moved so the oriented image starts at (0, 0). */
private fun exifTransform(orientation: Int, width: Int, height: Int): Matrix {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(1f, -1f)
        }
    }
    val bounds = RectF(0f, 0f, width.toFloat(), height.toFloat()).also { matrix.mapRect(it) }
    matrix.postTranslate(-bounds.left, -bounds.top)
    return matrix
}

@Suppress("DEPRECATION")
private fun CropOutputFormat.toCompressFormat(quality: Int): Bitmap.CompressFormat = when (this) {
    CropOutputFormat.PNG -> Bitmap.CompressFormat.PNG
    CropOutputFormat.WEBP -> when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R -> Bitmap.CompressFormat.WEBP
        quality >= NUMBER_HUNDRED -> Bitmap.CompressFormat.WEBP_LOSSLESS
        else -> Bitmap.CompressFormat.WEBP_LOSSY
    }
    CropOutputFormat.JPEG, CropOutputFormat.AUTO -> Bitmap.CompressFormat.JPEG
}
