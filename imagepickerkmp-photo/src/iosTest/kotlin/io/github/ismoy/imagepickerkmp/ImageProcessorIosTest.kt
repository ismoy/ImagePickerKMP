package io.github.ismoy.imagepickerkmp

import io.github.ismoy.imagepickerkmp.camera.ImageProcessor
import io.github.ismoy.imagepickerkmp.extensions.loadBytes
import io.github.ismoy.imagepickerkmp.picker.CompressionLevel
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.writeToURL
import platform.UIKit.UIColor
import platform.UIKit.UIGraphicsBeginImageContextWithOptions
import platform.UIKit.UIGraphicsEndImageContext
import platform.UIKit.UIGraphicsGetImageFromCurrentImageContext
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIRectFill
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Resizes dark photos whose target size is not a whole number of pixels (4001×3001 scaled to 2560
 * is 2560×1920.16) and checks that every edge keeps the photo's color.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class ImageProcessorIosTest {

    private val gray = 40
    private val landscape = 4001.0 to 3001.0
    private val portrait = 3001.0 to 4001.0

    private fun darkPhoto(size: Pair<Double, Double>): UIImage {
        val (width, height) = size
        UIGraphicsBeginImageContextWithOptions(CGSizeMake(width, height), true, 1.0)
        UIColor(white = gray / 255.0, alpha = 1.0).setFill()
        UIRectFill(CGRectMake(0.0, 0.0, width, height))
        val image = UIGraphicsGetImageFromCurrentImageContext()!!
        UIGraphicsEndImageContext()
        return image
    }

    /** Red (0–255) of the pixel at ([x], [y]) from the top-left corner. */
    private fun red(image: UIImage, x: Double, y: Double): Int = memScoped {
        val width = image.size.useContents { width }
        val height = image.size.useContents { height }
        val data = allocArray<UByteVar>(4)
        val context = CGBitmapContextCreate(
            data, 1u, 1u, 8u, 4u, CGColorSpaceCreateDeviceRGB(), CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value
        )
        CGContextDrawImage(context, CGRectMake(-x, -(height - 1 - y), width, height), image.CGImage)
        data[0].toInt()
    }

    private fun assertEdgesKeepColor(name: String, jpeg: NSData?) {
        val image = UIImage.imageWithData(assertNotNull(jpeg, name))!!
        val width = image.size.useContents { width }
        val height = image.size.useContents { height }
        mapOf(
            "left" to red(image, 0.0, height / 2),
            "top" to red(image, width / 2, 0.0),
            "right" to red(image, width - 1, height / 2),
            "bottom" to red(image, width / 2, height - 1)
        ).forEach { (edge, actual) ->
            assertTrue(abs(actual - gray) <= 3, "$name: $edge edge of ${width}x$height is $actual instead of $gray")
        }
    }

    @Test
    fun cameraResize_keepsTheEdges() {
        CompressionLevel.entries.forEach { level ->
            assertEdgesKeepColor("$level landscape", ImageProcessor.processImage(darkPhoto(landscape), level))
            assertEdgesKeepColor("$level portrait", ImageProcessor.processImage(darkPhoto(portrait), level))
        }
    }

    @Test
    fun galleryResize_keepsTheEdges() {
        CompressionLevel.entries.forEach { level ->
            assertEdgesKeepColor("$level landscape", ImageProcessor.processImageForGallery(darkPhoto(landscape), level))
            assertEdgesKeepColor("$level portrait", ImageProcessor.processImageForGallery(darkPhoto(portrait), level))
        }
    }

    @Test
    fun loadBytes_keepsTheEdges() {
        listOf("landscape" to landscape, "portrait" to portrait).forEach { (name, size) ->
            val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + "image_processor_$name.jpg")
            UIImageJPEGRepresentation(darkPhoto(size), 0.9)!!.writeToURL(url, true)
            val bytes = PhotoResult(uri = url.absoluteString!!, width = size.first.toInt(), height = size.second.toInt()).loadBytes()
            val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
            assertEdgesKeepColor("loadBytes $name", data)
        }
    }
}
