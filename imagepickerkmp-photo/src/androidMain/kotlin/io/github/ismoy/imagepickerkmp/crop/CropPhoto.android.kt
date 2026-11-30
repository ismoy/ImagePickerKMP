package io.github.ismoy.imagepickerkmp.crop

import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.core.CoreServices
import io.github.ismoy.imagepickerkmp.picker.PhotoResult

internal actual suspend fun cropPhoto(
    photo: PhotoResult,
    isCircularCrop: Boolean,
    output: CropOutputConfig,
    planFor: (sourceWidth: Int, sourceHeight: Int) -> CropPlan?
): PhotoResult? = cropPhotoAndroid(CoreServices.applicationContext(), photo, isCircularCrop, output, planFor)
