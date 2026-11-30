package io.github.ismoy.imagepickerkmp.camera

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.reinterpret
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFMutableDataRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreFoundation.CFStringRef
import platform.CoreGraphics.CGImageRef
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSDictionary
import platform.Foundation.NSMutableData
import platform.Foundation.NSMutableDictionary
import platform.Foundation.setValue
import platform.ImageIO.CGImageDestinationAddImage
import platform.ImageIO.CGImageDestinationCreateWithData
import platform.ImageIO.CGImageDestinationFinalize
import platform.ImageIO.kCGImageDestinationLossyCompressionQuality
import platform.ImageIO.kCGImagePropertyOrientation
import platform.UIKit.UIImage
import platform.UIKit.UIImageOrientation

private const val JPEG_TYPE_IDENTIFIER = "public.jpeg"

// EXIF / CGImagePropertyOrientation values
private const val EXIF_ORIENTATION_UP = 1
private const val EXIF_ORIENTATION_UP_MIRRORED = 2
private const val EXIF_ORIENTATION_DOWN = 3
private const val EXIF_ORIENTATION_DOWN_MIRRORED = 4
private const val EXIF_ORIENTATION_LEFT_MIRRORED = 5
private const val EXIF_ORIENTATION_RIGHT = 6
private const val EXIF_ORIENTATION_RIGHT_MIRRORED = 7
private const val EXIF_ORIENTATION_LEFT = 8

/**
 * Encodes a captured photo as JPEG through ImageIO so the capture metadata
 * (`UIImagePickerControllerMediaMetadata`: EXIF, TIFF, maker notes) ends up in the file.
 * `UIImageJPEGRepresentation` / `UIImagePNGRepresentation` only see the decoded pixels and drop it.
 *
 * The pixels are written as the [UIImage]'s `CGImage` is stored, and the orientation tag is taken
 * from the image itself, so a camera photo keeps its sensor pixels plus the tag (like the system
 * Camera app), while an image redrawn upright gets orientation 1.
 */
@OptIn(ExperimentalForeignApi::class)
internal object JpegMetadataEncoder {

    fun encode(image: UIImage, metadata: Map<*, *>?, quality: Double): NSData? {
        val cgImage = image.CGImage ?: return null
        val data = NSMutableData()
        val written = writeJpeg(data, cgImage, jpegProperties(image, metadata, quality))
        return data.takeIf { written }
    }

    private fun jpegProperties(image: UIImage, metadata: Map<*, *>?, quality: Double): NSDictionary {
        val properties = NSMutableDictionary()
        metadata?.forEach { (key, value) ->
            if (key is String && value != null) properties.setValue(value, forKey = key)
        }
        properties.setValue(image.imageOrientation.toExifOrientation(), forKey = kCGImagePropertyOrientation.asKey())
        properties.setValue(quality, forKey = kCGImageDestinationLossyCompressionQuality.asKey())
        return properties
    }

    private fun writeJpeg(data: NSMutableData, cgImage: CGImageRef, properties: NSDictionary): Boolean {
        val cfData: CFMutableDataRef? = CFBridgingRetain(data)?.reinterpret()
        val cfType: CFStringRef? = CFBridgingRetain(JPEG_TYPE_IDENTIFIER)?.reinterpret()
        val cfProperties: CFDictionaryRef? = CFBridgingRetain(properties)?.reinterpret()
        val destination = CGImageDestinationCreateWithData(cfData, cfType, 1u, null)

        val written = destination != null && run {
            CGImageDestinationAddImage(destination, cgImage, cfProperties)
            CGImageDestinationFinalize(destination)
        }

        destination?.let { CFRelease(it) }
        cfProperties?.let { CFRelease(it) }
        cfType?.let { CFRelease(it) }
        cfData?.let { CFRelease(it) }
        return written
    }

    private fun CFStringRef?.asKey(): String = CFBridgingRelease(CFRetain(this)) as String

    @Suppress("REDUNDANT_ELSE_IN_WHEN")
    private fun UIImageOrientation.toExifOrientation(): Int = when (this) {
        UIImageOrientation.UIImageOrientationUp -> EXIF_ORIENTATION_UP
        UIImageOrientation.UIImageOrientationUpMirrored -> EXIF_ORIENTATION_UP_MIRRORED
        UIImageOrientation.UIImageOrientationDown -> EXIF_ORIENTATION_DOWN
        UIImageOrientation.UIImageOrientationDownMirrored -> EXIF_ORIENTATION_DOWN_MIRRORED
        UIImageOrientation.UIImageOrientationLeftMirrored -> EXIF_ORIENTATION_LEFT_MIRRORED
        UIImageOrientation.UIImageOrientationRight -> EXIF_ORIENTATION_RIGHT
        UIImageOrientation.UIImageOrientationRightMirrored -> EXIF_ORIENTATION_RIGHT_MIRRORED
        UIImageOrientation.UIImageOrientationLeft -> EXIF_ORIENTATION_LEFT
        else -> EXIF_ORIENTATION_UP // the shared iosMain metadata compilation needs it (expect enum)
    }
}
