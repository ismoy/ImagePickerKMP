package io.github.ismoy.imagepickerkmp.crop

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.ismoy.imagepickerkmp.camera.ImageOptimizer
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGContextAddEllipseInRect
import platform.CoreGraphics.CGContextClip
import platform.CoreGraphics.CGContextRotateCTM
import platform.CoreGraphics.CGContextScaleCTM
import platform.CoreGraphics.CGContextTranslateCTM
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSURL
import platform.UIKit.UIGraphicsBeginImageContextWithOptions
import platform.UIKit.UIGraphicsEndImageContext
import platform.UIKit.UIGraphicsGetCurrentContext
import platform.UIKit.UIGraphicsGetImageFromCurrentImageContext
import platform.UIKit.UIImage
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi

/** Share of the device's RAM one crop may use for decoded pixels (4 bytes per pixel). */
private const val DECODE_MEMORY_FRACTION = 24L
private const val MIN_DECODE_PIXELS = 2_000_000L


/** Crops the photo as the editor shows it; returns [photoResult] unchanged if cropping fails. */
@Suppress("LongParameterList")
internal fun applyCropUtilsIOS(
    photoResult: PhotoResult,
    cropRect: Rect,
    canvasSize: Size,
    isCircularCrop: Boolean,
    zoomLevel: Float,
    rotationAngle: Float,
    flipHorizontal: Boolean,
    output: CropOutputConfig
): PhotoResult = cropPhotoIOS(photoResult, isCircularCrop, output) { width, height ->
    planCrop(width, height, cropRect, canvasSize, zoomLevel, rotationAngle, flipHorizontal, output)
} ?: photoResult

/**
 * Crops the original photo. It is decoded once (EXIF orientation applied) at the resolution the
 * output needs, capped by the device's memory, and drawn straight at the output size with the
 * plan's transform, so no full-size rotated copy is made. [planFor] receives the photo's size
 * after EXIF orientation. Returns null when the photo cannot be cropped or [isCancelled] turns
 * true between steps.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class, NativeRuntimeApi::class)
internal fun cropPhotoIOS(
    photoResult: PhotoResult,
    isCircularCrop: Boolean,
    output: CropOutputConfig,
    isCancelled: () -> Boolean = { false },
    planFor: (sourceWidth: Int, sourceHeight: Int) -> CropPlan?
): PhotoResult? {
    var finalResult: PhotoResult? = null
    try {
        autoreleasepool {
            val url = NSURL.URLWithString(photoResult.uri) ?: return@autoreleasepool
            val path = url.path ?: return@autoreleasepool
            // Loading the file lazily gives the oriented size without decoding the pixels.
            val sourceSize = UIImage.imageWithContentsOfFile(path)?.size ?: return@autoreleasepool
            val sourceWidth = sourceSize.useContents { width }.toInt()
            val sourceHeight = sourceSize.useContents { height }.toInt()

            val plan = planFor(sourceWidth, sourceHeight) ?: return@autoreleasepool

            // ImageIO decodes the whole photo, so the memory cap applies to all of it.
            val budget = decodePixelBudget()
            val wholeImageScale = sqrt(budget.toDouble() / (sourceWidth.toDouble() * sourceHeight)).toFloat()
            val decodeScale = min(plan.decodeScale(budget), min(1f, wholeImageScale))
            val maxDimension = ceil(max(sourceWidth, sourceHeight) * decodeScale).toInt().coerceAtLeast(1)
            if (isCancelled()) return@autoreleasepool
            val image = ImageOptimizer.loadDownsampledUIImage(url, maxDimension) ?: return@autoreleasepool
            if (isCancelled()) return@autoreleasepool

            val cropped = renderPlan(image, plan, sourceWidth, isCircularCrop) ?: return@autoreleasepool
            if (isCancelled()) return@autoreleasepool
            val saved = saveCroppedImageIOS(
                image = cropped,
                originalPhotoResult = photoResult,
                preserveAlpha = isCircularCrop,
                output = output,
                sourcePath = path
            )
            // saveCroppedImageIOS returns the original photo when it cannot write the file.
            finalResult = saved.takeIf { it.uri != photoResult.uri }
        }
    } catch (_: Exception) {
    } finally {
        GC.collect()
    }
    return finalResult
}

/** Draws [plan]'s output from [image], the photo decoded at any scale of [sourceWidth]. */
@OptIn(ExperimentalForeignApi::class)
private fun renderPlan(image: UIImage, plan: CropPlan, sourceWidth: Int, isCircularCrop: Boolean): UIImage? {
    val decodedWidth = image.size.useContents { width }
    val decodedHeight = image.size.useContents { height }
    val decodedPerSource = decodedWidth / sourceWidth

    val outputWidth = plan.outputWidth.toDouble()
    val outputHeight = plan.outputHeight.toDouble()
    UIGraphicsBeginImageContextWithOptions(CGSizeMake(outputWidth, outputHeight), false, 1.0)
    try {
        val context = UIGraphicsGetCurrentContext() ?: return null
        if (isCircularCrop) {
            val diameter = min(outputWidth, outputHeight)
            CGContextAddEllipseInRect(
                context,
                CGRectMake((outputWidth - diameter) / 2.0, (outputHeight - diameter) / 2.0, diameter, diameter)
            )
            CGContextClip(context)
        }
        // Same steps as the editor, applied in reverse order like the Compose renderer.
        CGContextScaleCTM(context, plan.outputScale.toDouble(), plan.outputScale.toDouble())
        CGContextTranslateCTM(context, plan.translation.x.toDouble(), plan.translation.y.toDouble())
        CGContextRotateCTM(context, plan.rotationDegrees * PI / 180.0)
        if (plan.flipHorizontal) CGContextScaleCTM(context, -1.0, 1.0)
        CGContextTranslateCTM(context, -plan.sourceCenter.x.toDouble(), -plan.sourceCenter.y.toDouble())
        CGContextScaleCTM(context, 1.0 / decodedPerSource, 1.0 / decodedPerSource)
        image.drawInRect(CGRectMake(0.0, 0.0, decodedWidth, decodedHeight))
        return UIGraphicsGetImageFromCurrentImageContext()
    } finally {
        UIGraphicsEndImageContext()
    }
}

/** Pixels a crop may decode on this device: 1/24 of its RAM at 4 bytes per pixel, capped. */
private fun decodePixelBudget(): Long {
    val memoryBytes = NSProcessInfo.processInfo.physicalMemory.toLong()
    return (memoryBytes / DECODE_MEMORY_FRACTION / 4).coerceIn(MIN_DECODE_PIXELS, MAX_DECODE_PIXELS)
}
