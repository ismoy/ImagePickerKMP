package io.github.ismoy.imagepickerkmp.crop

import io.github.ismoy.imagepickerkmp.camera.ImageIOHelper
import io.github.ismoy.imagepickerkmp.config.CropMetadata
import io.github.ismoy.imagepickerkmp.config.CropOutputFormat
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFMutableDataRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSDictionary
import platform.Foundation.NSMutableData
import platform.Foundation.NSMutableDictionary
import platform.Foundation.NSNumber
import platform.Foundation.NSString
import platform.ImageIO.CGImageDestinationAddImage
import platform.ImageIO.CGImageDestinationCreateWithData
import platform.ImageIO.CGImageDestinationFinalize
import platform.UIKit.UIImage

// Keys of ImageIO's property dictionaries (the values of the kCGImageProperty... constants).
private const val EXIF_DICTIONARY = "{Exif}"
private const val TIFF_DICTIONARY = "{TIFF}"
private const val GPS_DICTIONARY = "{GPS}"
private const val IPTC_DICTIONARY = "{IPTC}"
private const val ORIENTATION = "Orientation"
private const val PIXEL_X_DIMENSION = "PixelXDimension"
private const val PIXEL_Y_DIMENSION = "PixelYDimension"
private const val LOSSY_COMPRESSION_QUALITY = "kCGImageDestinationLossyCompressionQuality"

/**
 * Encodes [image] as JPEG or PNG with the original photo's metadata, as [metadata] allows:
 * EXIF and TIFF details, plus GPS and IPTC with [CropMetadata.ALL]. Orientation is reset (the
 * crop is already upright) and the EXIF pixel size is the crop's. Returns null when there is
 * nothing to keep or ImageIO fails, so the caller can encode without metadata.
 */
@OptIn(ExperimentalForeignApi::class)
internal fun encodeWithMetadata(
    image: UIImage,
    format: CropOutputFormat,
    quality: Double,
    metadata: CropMetadata,
    sourcePath: String?
): NSData? {
    if (metadata == CropMetadata.NONE || sourcePath == null) return null
    val cgImage = image.CGImage ?: return null
    val sourceProperties = ImageIOHelper.createImageSource(sourcePath)
        ?.let { ImageIOHelper.getImageProperties(it) } ?: return null

    val properties = NSMutableDictionary()
    val keys = buildList {
        add(EXIF_DICTIONARY)
        add(TIFF_DICTIONARY)
        if (metadata == CropMetadata.ALL) {
            add(GPS_DICTIONARY)
            add(IPTC_DICTIONARY)
        }
    }
    keys.forEach { key ->
        (sourceProperties.objectForKey(key.ns()) as? NSDictionary)?.let { dictionary ->
            properties.setObject(dictionary.mutableCopy() as NSMutableDictionary, forKey = key.ns())
        }
    }
    (properties.objectForKey(EXIF_DICTIONARY.ns()) as? NSMutableDictionary)?.apply {
        setObject(NSNumber(int = CGImageWidth(cgImage)), forKey = PIXEL_X_DIMENSION.ns())
        setObject(NSNumber(int = CGImageHeight(cgImage)), forKey = PIXEL_Y_DIMENSION.ns())
    }
    (properties.objectForKey(TIFF_DICTIONARY.ns()) as? NSMutableDictionary)
        ?.setObject(NSNumber(int = 1), forKey = ORIENTATION.ns())
    properties.setObject(NSNumber(int = 1), forKey = ORIENTATION.ns())
    if (format != CropOutputFormat.PNG) {
        properties.setObject(NSNumber(double = quality), forKey = LOSSY_COMPRESSION_QUALITY.ns())
    }

    val type = if (format == CropOutputFormat.PNG) "public.png" else "public.jpeg"
    val typeRef = CFStringCreateWithCString(null, type, kCFStringEncodingUTF8) ?: return null
    val data = NSMutableData()
    val dataRef = CFBridgingRetain(data)
    val propertiesRef = CFBridgingRetain(properties)
    try {
        @Suppress("UNCHECKED_CAST")
        val destination = CGImageDestinationCreateWithData(dataRef as CFMutableDataRef?, typeRef, 1u, null)
            ?: return null
        try {
            @Suppress("UNCHECKED_CAST")
            CGImageDestinationAddImage(destination, cgImage, propertiesRef as CFDictionaryRef?)
            if (!CGImageDestinationFinalize(destination)) return null
        } finally {
            CFRelease(destination)
        }
    } finally {
        CFRelease(typeRef)
        dataRef?.let { CFRelease(it) }
        propertiesRef?.let { CFRelease(it) }
    }
    return data.takeIf { it.length > 0u }
}

@Suppress("CAST_NEVER_SUCCEEDS")
private fun String.ns(): NSString = this as NSString

@OptIn(ExperimentalForeignApi::class)
private fun CGImageWidth(image: platform.CoreGraphics.CGImageRef): Int =
    platform.CoreGraphics.CGImageGetWidth(image).toInt()

@OptIn(ExperimentalForeignApi::class)
private fun CGImageHeight(image: platform.CoreGraphics.CGImageRef): Int =
    platform.CoreGraphics.CGImageGetHeight(image).toInt()
