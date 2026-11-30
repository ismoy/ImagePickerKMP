package io.github.ismoy.imagepickerkmp.domain.utils

import io.github.ismoy.imagepickerkmp.config.CameraCaptureConfig
import io.github.ismoy.imagepickerkmp.config.CropConfig
import io.github.ismoy.imagepickerkmp.crop.decodeDataUrl
import io.github.ismoy.imagepickerkmp.crop.encodeDataUrl
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import io.github.ismoy.imagepickerkmp.ui.PendingCropState
import io.github.ismoy.imagepickerkmp.ui.resolvePickerCropConfig
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PickerCropTest {

    @Test
    fun dataUrl_roundTrips() {
        val bytes = byteArrayOf(0, 1, 2, -1, 127, -128, 42)
        val url = encodeDataUrl(bytes, "image/png")
        assertTrue(url.startsWith("data:image/png;base64,"))
        assertContentEquals(bytes, decodeDataUrl(url))
    }

    @Test
    fun decodeDataUrl_rejectsOtherUris() {
        assertNull(decodeDataUrl("file:/tmp/a.png"))
        assertNull(decodeDataUrl("data:image/png,not-base64"))
        assertNull(decodeDataUrl("data:image/png;base64"))
    }

    @Test
    fun resolvePickerCropConfig_matchesMobileRules() {
        val custom = CropConfig(enabled = true, initialAspectRatio = "1:1")
        assertEquals(custom, resolvePickerCropConfig(false, CameraCaptureConfig(cropConfig = custom)))
        assertEquals(CropConfig(enabled = true), resolvePickerCropConfig(true, CameraCaptureConfig()))
        assertEquals(CropConfig(enabled = true), resolvePickerCropConfig(true, null))
        assertNull(resolvePickerCropConfig(false, CameraCaptureConfig()))
        assertNull(resolvePickerCropConfig(false, null))
    }

    @Test
    fun pendingCrop_holdsPhotoOnlyWhenCropIsOn() {
        val photo = PhotoResult(uri = "data:image/png;base64,AA==")
        val off = PendingCropState(null)
        assertFalse(off.offer(photo))
        assertNull(off.photo)

        val on = PendingCropState(CropConfig(enabled = true))
        assertTrue(on.offer(photo))
        assertEquals(photo, on.photo)
        on.clear()
        assertNull(on.photo)
    }
}
