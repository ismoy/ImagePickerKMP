package io.github.ismoy.imagepickerkmp.domain.utils

import io.github.ismoy.imagepickerkmp.config.CropMetadata
import io.github.ismoy.imagepickerkmp.crop.forCrop
import io.github.ismoy.imagepickerkmp.crop.withExifOf
import io.github.ismoy.imagepickerkmp.picker.ExifData
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class CropExifTest {

    private val exif = ExifData(
        latitude = -33.45,
        longitude = -70.66,
        altitude = 570.0,
        dateTaken = "2026:11:30 10:00:00",
        cameraModel = "iPhone XR",
        orientation = "Rotate 90° CW [6]",
        iso = "100",
        imageWidth = 4032,
        imageHeight = 3024,
        thumbnail = "abc"
    )
    private val original = PhotoResult(uri = "file:/original.heic", width = 3024, height = 4032, exif = exif)
    private val cropped = PhotoResult(uri = "file:/cropped.png", width = 1451, height = 1451)

    @Test
    fun withoutLocation_keepsTheDescriptiveTagsAndDropsGps() {
        val result = assertNotNull(cropped.withExifOf(original, CropMetadata.WITHOUT_LOCATION).exif)
        assertEquals("iPhone XR", result.cameraModel)
        assertEquals("2026:11:30 10:00:00", result.dateTaken)
        assertEquals("100", result.iso)
        assertNull(result.latitude)
        assertNull(result.longitude)
        assertNull(result.altitude)
    }

    @Test
    fun all_keepsGps() {
        val result = assertNotNull(exif.forCrop(CropMetadata.ALL, 10, 20))
        assertEquals(-33.45, result.latitude)
        assertEquals(-70.66, result.longitude)
    }

    @Test
    fun none_keepsNothing() {
        assertNull(cropped.withExifOf(original, CropMetadata.NONE).exif)
    }

    @Test
    fun crop_isUprightWithItsOwnSizeAndNoOldThumbnail() {
        val result = assertNotNull(cropped.withExifOf(original, CropMetadata.ALL).exif)
        assertEquals("Normal [1]", result.orientation)
        assertEquals(1451, result.imageWidth)
        assertEquals(1451, result.imageHeight)
        assertNull(result.thumbnail)
    }

    @Test
    fun missingValuesStayMissing() {
        val result = assertNotNull(ExifData(cameraModel = "Pixel").forCrop(CropMetadata.ALL, null, null))
        assertNull(result.orientation)
        assertNull(result.imageWidth)
        assertNull(original.copy(exif = null).let { cropped.withExifOf(it, CropMetadata.ALL).exif })
    }

    @Test
    fun exifAlreadyOnTheCrop_isKept() {
        val own = cropped.copy(exif = ExifData(cameraModel = "Own"))
        assertSame(own, own.withExifOf(original, CropMetadata.ALL))
    }
}
