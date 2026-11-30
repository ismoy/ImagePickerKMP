package io.github.ismoy.imagepickerkmp

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import io.github.ismoy.imagepickerkmp.camera.ImageIOHelper
import io.github.ismoy.imagepickerkmp.config.CropMetadata
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.crop.CropArea
import io.github.ismoy.imagepickerkmp.crop.CropRequest
import io.github.ismoy.imagepickerkmp.crop.applyCropUtilsIOS
import io.github.ismoy.imagepickerkmp.crop.cropImage
import io.github.ismoy.imagepickerkmp.crop.cropPhotoIOS
import io.github.ismoy.imagepickerkmp.crop.toPlan
import io.github.ismoy.imagepickerkmp.crop.cropImageScale
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.useContents
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSTemporaryDirectory
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFURLCreateWithFileSystemPath
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFURLPOSIXPathStyle
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSDictionary
import platform.Foundation.NSMutableDictionary
import platform.Foundation.NSNumber
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.ImageIO.CGImageDestinationAddImage
import platform.ImageIO.CGImageDestinationCreateWithURL
import platform.ImageIO.CGImageDestinationFinalize
import platform.Foundation.writeToURL
import platform.UIKit.UIColor
import platform.UIKit.UIGraphicsBeginImageContextWithOptions
import platform.UIKit.UIGraphicsEndImageContext
import platform.UIKit.UIGraphicsGetImageFromCurrentImageContext
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIRectFill
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Crops a large photo with the real iOS pipeline. The 6000×4000 photo has four colored
 * quadrants: red (top-left), green (top-right), blue (bottom-left) and yellow (bottom-right).
 */
@OptIn(ExperimentalForeignApi::class)
class CropPipelineIosTest {

    private val canvas = Size(1000f, 1000f)
    private val imageTop = (1000f - 4000f / 6f) / 2f
    private val topLeftQuadrant = Rect(0f, imageTop, 500f, imageTop + 4000f / 12f)
    private lateinit var photo: PhotoResult

    @BeforeTest
    fun createPhoto() {
        val path = NSTemporaryDirectory() + "crop_pipeline_quadrants.jpg"
        UIGraphicsBeginImageContextWithOptions(CGSizeMake(6000.0, 4000.0), true, 1.0)
        listOf(
            UIColor.redColor to CGRectMake(0.0, 0.0, 3000.0, 2000.0),
            UIColor.greenColor to CGRectMake(3000.0, 0.0, 3000.0, 2000.0),
            UIColor.blueColor to CGRectMake(0.0, 2000.0, 3000.0, 2000.0),
            UIColor.yellowColor to CGRectMake(3000.0, 2000.0, 3000.0, 2000.0)
        ).forEach { (color, rect) ->
            color.setFill()
            UIRectFill(rect)
        }
        val image = UIGraphicsGetImageFromCurrentImageContext()!!
        UIGraphicsEndImageContext()
        UIImageJPEGRepresentation(image, 0.9)!!.writeToURL(NSURL.fileURLWithPath(path), true)
        photo = PhotoResult(uri = NSURL.fileURLWithPath(path).absoluteString!!, width = 6000, height = 4000)
    }

    private fun crop(rect: Rect, scale: Float = 1f, rotation: Float = 0f, flip: Boolean = false, output: CropOutputConfig = CropOutputConfig()) =
        applyCropUtilsIOS(photo, rect, canvas, false, scale, rotation, flip, output)

    private fun loadImage(result: PhotoResult): UIImage {
        assertNotEquals(photo.uri, result.uri, "the crop failed and returned the original photo")
        return UIImage.imageWithContentsOfFile(NSURL.URLWithString(result.uri)!!.path!!)!!
    }

    /** Red, green and blue (0–255) of the pixel at ([x], [y]) from the top-left corner. */
    private fun pixel(image: UIImage, x: Int, y: Int): Triple<Int, Int, Int> = memScoped {
        val width = image.size.useContents { width }
        val height = image.size.useContents { height }
        val data = allocArray<UByteVar>(4)
        val context = CGBitmapContextCreate(
            data, 1u, 1u, 8u, 4u, CGColorSpaceCreateDeviceRGB(), CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value
        )
        CGContextDrawImage(context, CGRectMake(-x.toDouble(), -(height - 1 - y), width, height), image.CGImage)
        Triple(data[0].toInt(), data[1].toInt(), data[2].toInt())
    }

    private fun assertColor(expected: Triple<Int, Int, Int>, actual: Triple<Int, Int, Int>) {
        val close = listOf(expected.first to actual.first, expected.second to actual.second, expected.third to actual.third)
            .all { (e, a) -> kotlin.math.abs(e - a) <= 40 }
        assertTrue(close, "expected $expected but was $actual")
    }

    private val red = Triple(255, 0, 0)
    private val green = Triple(0, 255, 0)

    @Test
    fun crop_keepsFullResolution() {
        val result = crop(topLeftQuadrant)
        assertEquals(3000, result.width)
        assertEquals(2000, result.height)
        assertColor(red, pixel(loadImage(result), 1500, 1000))
    }

    @Test
    fun crop_respectsOutputLimit() {
        val result = crop(topLeftQuadrant, output = CropOutputConfig(maxWidth = 600))
        assertEquals(600, result.width)
        assertEquals(400, result.height)
        assertColor(red, pixel(loadImage(result), 300, 200))
    }

    @Test
    fun flip_readsTheMirroredQuadrant() {
        val image = loadImage(crop(topLeftQuadrant, flip = true))
        assertColor(green, pixel(image, 1500, 1000))
    }

    @Test
    fun quarterTurnLeft_putsTheTopRightQuadrantFirst() {
        val scale = cropImageScale(Size(6000f, 4000f), canvas, 1, 0f, 1f)
        val frame = Rect(500f - 4000f / 12f, 0f, 500f + 4000f / 12f, 1000f)
        val result = crop(frame, scale = scale, rotation = -90f)
        assertEquals(4000, result.width)
        assertEquals(6000, result.height)
        val image = loadImage(result)
        assertColor(green, pixel(image, 500, 500))
        assertColor(red, pixel(image, 500, 5500))
    }

    // ───────────── headless cropImage ─────────────

    @Test
    fun cropImage_centeredSquare() = runBlocking {
        val result = cropImage(photo, CropRequest(CropArea.Centered("1:1"))).getOrThrow()
        assertEquals(4000, result.width)
        assertEquals(4000, result.height)
        val image = loadImage(result)
        assertColor(red, pixel(image, 500, 500))
        assertColor(green, pixel(image, 3500, 500))
    }

    @Test
    fun cropImage_turnsClockwise() = runBlocking {
        // Top half (red | green) turned clockwise: red ends up on top, green at the bottom.
        val result = cropImage(photo, CropRequest(CropArea.Pixels(0, 0, 6000, 2000), quarterTurnsClockwise = 1)).getOrThrow()
        assertEquals(2000, result.width)
        assertEquals(6000, result.height)
        val image = loadImage(result)
        assertColor(red, pixel(image, 1000, 1000))
        assertColor(green, pixel(image, 1000, 5000))
    }

    @Test
    fun cropImage_missingPhoto_fails() = runBlocking {
        val missing = PhotoResult(uri = NSURL.fileURLWithPath(NSTemporaryDirectory() + "missing.jpg").absoluteString!!)
        assertTrue(cropImage(missing).isFailure)
    }

    // ───────────── cancellation ─────────────

    @Test
    fun cancelledCrop_returnsNoResult() = runBlocking {
        // A cancelled crop must propagate the cancellation, not report a result or an error.
        assertNull(withTimeoutOrNull(1) { cropImage(photo) })
    }

    @Test
    fun pipeline_stopsWhenCancelled() {
        val result = cropPhotoIOS(photo, false, CropOutputConfig(), isCancelled = { true }) { width, height ->
            CropRequest().toPlan(width, height)
        }
        assertNull(result)
    }

    // ───────────── metadata ─────────────

    @Suppress("CAST_NEVER_SUCCEEDS")
    private fun String.ns(): NSString = this as NSString

    private fun dictionary(vararg entries: Pair<String, Any>) = NSMutableDictionary().apply {
        entries.forEach { (key, value) -> setObject(value, forKey = key.ns()) }
    }

    /** A 600×400 JPEG with a capture date, camera make and GPS location. */
    private fun photoWithMetadata(): PhotoResult {
        val path = NSTemporaryDirectory() + "crop_pipeline_metadata.jpg"
        UIGraphicsBeginImageContextWithOptions(CGSizeMake(600.0, 400.0), true, 1.0)
        UIColor.redColor.setFill()
        UIRectFill(CGRectMake(0.0, 0.0, 600.0, 400.0))
        val image = UIGraphicsGetImageFromCurrentImageContext()!!
        UIGraphicsEndImageContext()
        val properties = dictionary(
            "{Exif}" to dictionary("DateTimeOriginal" to "2024:05:06 07:08:09"),
            "{TIFF}" to dictionary("Make" to "TestMake"),
            "{GPS}" to dictionary(
                "Latitude" to NSNumber(double = 40.4), "LatitudeRef" to "N",
                "Longitude" to NSNumber(double = 3.7), "LongitudeRef" to "W"
            )
        )
        val pathRef = CFStringCreateWithCString(null, path, kCFStringEncodingUTF8)
        val url = CFURLCreateWithFileSystemPath(null, pathRef, kCFURLPOSIXPathStyle, false)
        val type = CFStringCreateWithCString(null, "public.jpeg", kCFStringEncodingUTF8)
        val destination = CGImageDestinationCreateWithURL(url, type, 1u, null)!!
        val propertiesRef = CFBridgingRetain(properties)
        @Suppress("UNCHECKED_CAST")
        CGImageDestinationAddImage(destination, image.CGImage, propertiesRef as CFDictionaryRef?)
        assertTrue(CGImageDestinationFinalize(destination))
        CFRelease(destination)
        propertiesRef?.let { CFRelease(it) }
        return PhotoResult(uri = NSURL.fileURLWithPath(path).absoluteString!!, width = 600, height = 400)
    }

    private fun metadataOf(result: PhotoResult): NSDictionary {
        assertNotEquals(photo.uri, result.uri)
        val path = NSURL.URLWithString(result.uri)!!.path!!
        return assertNotNull(ImageIOHelper.createImageSource(path)?.let { ImageIOHelper.getImageProperties(it) })
    }

    private fun NSDictionary.sub(key: String) = objectForKey(key.ns()) as? NSDictionary

    private suspend fun cropMetadataPhoto(metadata: CropMetadata) = cropImage(
        photoWithMetadata(),
        CropRequest(CropArea.Pixels(0, 0, 300, 200), output = CropOutputConfig(metadata = metadata))
    )

    @Test
    fun metadata_keptWithoutLocationByDefault() = runBlocking {
        val properties = metadataOf(cropMetadataPhoto(CropMetadata.WITHOUT_LOCATION).getOrThrow())
        assertEquals("2024:05:06 07:08:09", properties.sub("{Exif}")?.objectForKey("DateTimeOriginal".ns()))
        assertEquals("TestMake", properties.sub("{TIFF}")?.objectForKey("Make".ns()))
        assertNull(properties.sub("{GPS}"))
        assertEquals(1, (properties.objectForKey("Orientation".ns()) as? NSNumber)?.intValue)
        assertEquals(300, (properties.sub("{Exif}")?.objectForKey("PixelXDimension".ns()) as? NSNumber)?.intValue)
    }

    @Test
    fun metadata_allKeepsLocation() = runBlocking {
        val gps = metadataOf(cropMetadataPhoto(CropMetadata.ALL).getOrThrow()).sub("{GPS}")
        assertEquals(40.4, (gps?.objectForKey("Latitude".ns()) as? NSNumber)?.doubleValue ?: 0.0, 0.01)
    }

    @Test
    fun metadata_noneKeepsNothing() = runBlocking {
        val properties = metadataOf(cropMetadataPhoto(CropMetadata.NONE).getOrThrow())
        assertNull(properties.sub("{TIFF}")?.objectForKey("Make".ns()))
        assertNull(properties.sub("{Exif}")?.objectForKey("DateTimeOriginal".ns()))
    }

    @Test
    fun metadata_keptInCircularPngCrops() = runBlocking {
        val result = cropImage(
            photoWithMetadata(),
            CropRequest(CropArea.Pixels(0, 0, 200, 200), circular = true)
        ).getOrThrow()
        assertEquals("image/png", result.mimeType)
        val properties = metadataOf(result)
        assertEquals("2024:05:06 07:08:09", properties.sub("{Exif}")?.objectForKey("DateTimeOriginal".ns()))
        assertEquals("TestMake", properties.sub("{TIFF}")?.objectForKey("Make".ns()))
    }

    // ───────────── exact size ─────────────

    @Test
    fun exactSize_fillsTheRequestedSize() {
        val result = crop(topLeftQuadrant, output = CropOutputConfig(width = 1080, height = 1350))
        assertEquals(1080, result.width)
        assertEquals(1350, result.height)
        assertColor(red, pixel(loadImage(result), 540, 675))
    }

    @Test
    fun exactWidth_scalesUp() = runBlocking {
        val result = cropImage(photo, CropRequest(CropArea.Pixels(0, 0, 300, 200), output = CropOutputConfig(width = 1200))).getOrThrow()
        assertEquals(1200, result.width)
        assertEquals(800, result.height)
    }
}
