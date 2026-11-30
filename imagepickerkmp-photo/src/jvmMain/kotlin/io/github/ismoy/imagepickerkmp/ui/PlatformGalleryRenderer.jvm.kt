package io.github.ismoy.imagepickerkmp.ui

import androidx.compose.runtime.Composable
import io.github.ismoy.imagepickerkmp.config.CameraCaptureConfig
import io.github.ismoy.imagepickerkmp.picker.CompressionLevel
import io.github.ismoy.imagepickerkmp.picker.GalleryPhotoResult
import io.github.ismoy.imagepickerkmp.picker.MimeType
import io.github.ismoy.imagepickerkmp.domain.utils.JvmFilePicker

@Suppress("LongParameterList")
@Composable
internal actual fun PlatformGalleryRenderer(
    onPhotosSelected: (List<GalleryPhotoResult>) -> Unit,
    onError: (Exception) -> Unit,
    onDismiss: () -> Unit,
    allowMultiple: Boolean,
    mimeTypes: List<MimeType>,
    selectionLimit: Long,
    cameraCaptureConfig: CameraCaptureConfig?,
    enableCrop: Boolean,
    fileFilterDescription: String,
    includeExif: Boolean,
    mimeTypeMismatchMessage: String?,
    compressionLevel: CompressionLevel?,
    onCropPending: () -> Unit
) {
    val pendingCrop = rememberPendingCropState(resolvePickerCropConfig(enableCrop, cameraCaptureConfig))

    JvmFilePicker(
        onPhotosSelected = { photos ->
            if (pendingCrop.offer(photos, multipleSelection = allowMultiple)) {
                onCropPending()
            } else {
                onPhotosSelected(photos)
            }
        },
        onError = onError,
        onDismiss = onDismiss,
        allowMultiple = allowMultiple,
        mimeTypes = mimeTypes,
        selectionLimit = selectionLimit,
        fileFilterDescription = fileFilterDescription
    )

    PendingCropHost(
        state = pendingCrop,
        onResult = { onPhotosSelected(listOf(it)) },
        onCancel = onDismiss,
        onError = onError,
        onBatchResult = onPhotosSelected
    )
}