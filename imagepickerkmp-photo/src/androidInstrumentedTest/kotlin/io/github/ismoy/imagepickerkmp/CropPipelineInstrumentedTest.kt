package io.github.ismoy.imagepickerkmp

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.ismoy.imagepickerkmp.config.CropMetadata
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.crop.CropArea
import io.github.ismoy.imagepickerkmp.crop.CropRequest
import io.github.ismoy.imagepickerkmp.crop.applyCropUtils
import io.github.ismoy.imagepickerkmp.crop.cropImage
import io.github.ismoy.imagepickerkmp.crop.cropImageScale
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Crops a large photo with the real Android pipeline (region decoding). The 6000×4000 photo has
 * four colored quadrants: red (top-left), green (top-right), blue (bottom-left), yellow (bottom-right).
 */
@RunWith(AndroidJUnit4::class)
class CropPipelineInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val canvas = Size(1000f, 1000f)
    private val imageTop = (1000f - 4000f / 6f) / 2f
    private val topLeftQuadrant = Rect(0f, imageTop, 500f, imageTop + 4000f / 12f)
    private lateinit var photo: PhotoResult

    @Before
    fun createPhoto() {
        val bitmap = Bitmap.createBitmap(6000, 4000, Bitmap.Config.ARGB_8888)
        val paint = Paint()
        Canvas(bitmap).apply {
            listOf(
                Color.RED to android.graphics.Rect(0, 0, 3000, 2000),
                Color.GREEN to android.graphics.Rect(3000, 0, 6000, 2000),
                Color.BLUE to android.graphics.Rect(0, 2000, 3000, 4000),
                Color.YELLOW to android.graphics.Rect(3000, 2000, 6000, 4000)
            ).forEach { (color, rect) ->
                paint.color = color
                drawRect(rect, paint)
            }
        }
        val file = File(context.cacheDir, "crop_pipeline_quadrants.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        photo = PhotoResult(uri = Uri.fromFile(file).toString(), width = 6000, height = 4000)
    }

    private fun crop(
        rect: Rect,
        source: PhotoResult = photo,
        scale: Float = 1f,
        rotation: Float = 0f,
        flip: Boolean = false,
        output: CropOutputConfig = CropOutputConfig()
    ) = runBlocking { applyCropUtils(context, source, rect, canvas, false, scale, rotation, flip, output) }

    private fun load(result: PhotoResult): Bitmap {
        assertNotEquals("the crop failed and returned the original photo", photo.uri, result.uri)
        return BitmapFactory.decodeFile(result.uri)
    }

    private fun assertColor(expected: Int, actual: Int) {
        val close = abs(Color.red(expected) - Color.red(actual)) <= 40 &&
            abs(Color.green(expected) - Color.green(actual)) <= 40 &&
            abs(Color.blue(expected) - Color.blue(actual)) <= 40
        assertTrue("expected ${Integer.toHexString(expected)} but was ${Integer.toHexString(actual)}", close)
    }

    @Test
    fun crop_keepsFullResolution() {
        val result = crop(topLeftQuadrant)
        assertEquals(3000, result.width)
        assertEquals(2000, result.height)
        assertEquals("image/jpeg", result.mimeType)
        assertColor(Color.RED, load(result).getPixel(1500, 1000))
    }

    @Test
    fun crop_respectsOutputLimit() {
        val result = crop(topLeftQuadrant, output = CropOutputConfig(maxWidth = 600))
        assertEquals(600, result.width)
        assertEquals(400, result.height)
        assertColor(Color.RED, load(result).getPixel(300, 200))
    }

    @Test
    fun flip_readsTheMirroredQuadrant() {
        assertColor(Color.GREEN, load(crop(topLeftQuadrant, flip = true)).getPixel(1500, 1000))
    }

    @Test
    fun quarterTurnLeft_putsTheTopRightQuadrantFirst() {
        val scale = cropImageScale(Size(6000f, 4000f), canvas, 1, 0f, 1f)
        val frame = Rect(500f - 4000f / 12f, 0f, 500f + 4000f / 12f, 1000f)
        val result = crop(frame, scale = scale, rotation = -90f)
        assertEquals(4000, result.width)
        assertEquals(6000, result.height)
        val bitmap = load(result)
        assertColor(Color.GREEN, bitmap.getPixel(500, 500))
        assertColor(Color.RED, bitmap.getPixel(500, 5500))
    }

    @Test
    fun exifRotatedPhoto_isCroppedAsDisplayed() {
        // Stored landscape with "rotate 90°": shown portrait, 4000×6000, red quadrant at top-right.
        val file = File(context.cacheDir, "crop_pipeline_exif.jpg")
        File(Uri.parse(photo.uri).path!!).copyTo(file, overwrite = true)
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val rotated = PhotoResult(uri = Uri.fromFile(file).toString(), width = 4000, height = 6000)
        // Portrait 4000×6000 in the canvas: 666.67×1000 from x = 166.67; crop its top half.
        val left = (1000f - 4000f / 6f) / 2f
        val result = crop(Rect(left, 0f, left + 4000f / 6f, 500f), source = rotated)
        assertEquals(4000, result.width)
        assertEquals(3000, result.height)
        val bitmap = load(result)
        assertColor(Color.BLUE, bitmap.getPixel(1000, 1500))
        assertColor(Color.RED, bitmap.getPixel(3000, 1500))
    }

    // ───────────── headless cropImage ─────────────

    @Test
    fun cropImage_centeredSquare() = runBlocking {
        val result = cropImage(photo, CropRequest(CropArea.Centered("1:1"))).getOrThrow()
        assertEquals(4000, result.width)
        assertEquals(4000, result.height)
        val bitmap = load(result)
        assertColor(Color.RED, bitmap.getPixel(500, 500))
        assertColor(Color.GREEN, bitmap.getPixel(3500, 500))
    }

    @Test
    fun cropImage_turnsClockwise() = runBlocking {
        // Top half (red | green) turned clockwise: red ends up on top, green at the bottom.
        val result = cropImage(photo, CropRequest(CropArea.Pixels(0, 0, 6000, 2000), quarterTurnsClockwise = 1)).getOrThrow()
        assertEquals(2000, result.width)
        assertEquals(6000, result.height)
        val bitmap = load(result)
        assertColor(Color.RED, bitmap.getPixel(1000, 1000))
        assertColor(Color.GREEN, bitmap.getPixel(1000, 5000))
    }

    @Test
    fun cropImage_missingPhoto_fails() = runBlocking {
        val missing = PhotoResult(uri = Uri.fromFile(File(context.cacheDir, "missing.jpg")).toString())
        assertTrue(cropImage(missing).isFailure)
    }

    // ───────────── cancellation ─────────────

    @Test
    fun cancelledCrop_returnsNoResult() = runBlocking {
        // A cancelled crop must propagate the cancellation, not report a result or an error.
        assertNull(withTimeoutOrNull(1) { cropImage(photo) })
    }

    // ───────────── metadata ─────────────

    private fun photoWithMetadata(): PhotoResult {
        val file = File(context.cacheDir, "crop_pipeline_metadata.jpg")
        File(Uri.parse(photo.uri).path!!).copyTo(file, overwrite = true)
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2024:05:06 07:08:09")
            setAttribute(ExifInterface.TAG_MAKE, "TestMake")
            setLatLong(40.4, -3.7)
            saveAttributes()
        }
        return PhotoResult(uri = Uri.fromFile(file).toString(), width = 6000, height = 4000)
    }

    @Test
    fun metadata_keptWithoutLocationByDefault() {
        val result = crop(topLeftQuadrant, source = photoWithMetadata())
        val exif = ExifInterface(result.uri)
        assertEquals("2024:05:06 07:08:09", exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        assertEquals("TestMake", exif.getAttribute(ExifInterface.TAG_MAKE))
        assertNull(exif.latLong)
        assertEquals(ExifInterface.ORIENTATION_NORMAL, exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
        assertEquals("3000", exif.getAttribute(ExifInterface.TAG_PIXEL_X_DIMENSION))
    }

    @Test
    fun metadata_allKeepsLocation() {
        val result = crop(topLeftQuadrant, source = photoWithMetadata(), output = CropOutputConfig(metadata = CropMetadata.ALL))
        val latLong = ExifInterface(result.uri).latLong
        assertTrue(latLong != null && abs(latLong[0] - 40.4) < 0.01 && abs(latLong[1] + 3.7) < 0.01)
    }

    @Test
    fun metadata_noneKeepsNothing() {
        val result = crop(topLeftQuadrant, source = photoWithMetadata(), output = CropOutputConfig(metadata = CropMetadata.NONE))
        val exif = ExifInterface(result.uri)
        assertNull(exif.getAttribute(ExifInterface.TAG_MAKE))
        assertNull(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
    }

    // ───────────── exact size ─────────────

    @Test
    fun exactSize_fillsTheRequestedSize() {
        val result = crop(topLeftQuadrant, output = CropOutputConfig(width = 1080, height = 1350))
        assertEquals(1080, result.width)
        assertEquals(1350, result.height)
        assertColor(Color.RED, load(result).getPixel(540, 675))
    }

    @Test
    fun exactWidth_scalesUp() = runBlocking {
        val result = cropImage(photo, CropRequest(CropArea.Pixels(0, 0, 300, 200), output = CropOutputConfig(width = 1200))).getOrThrow()
        assertEquals(1200, result.width)
        assertEquals(800, result.height)
    }
}
