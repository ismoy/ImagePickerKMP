package io.github.ismoy.imagepickerkmp.crop

import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

internal actual suspend fun cropPhoto(
    photo: PhotoResult,
    isCircularCrop: Boolean,
    output: CropOutputConfig,
    planFor: (sourceWidth: Int, sourceHeight: Int) -> CropPlan?
): PhotoResult? = withContext(Dispatchers.Default) {
    val job = coroutineContext.job
    cropPhotoIOS(photo, isCircularCrop, output, isCancelled = { !job.isActive }, planFor = planFor)
        .also { ensureActive() }
}
