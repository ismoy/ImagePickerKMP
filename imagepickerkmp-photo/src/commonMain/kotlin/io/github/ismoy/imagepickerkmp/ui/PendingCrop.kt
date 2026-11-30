package io.github.ismoy.imagepickerkmp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.ismoy.imagepickerkmp.config.CameraCaptureConfig
import io.github.ismoy.imagepickerkmp.config.CropConfig
import io.github.ismoy.imagepickerkmp.config.CropEditorController
import io.github.ismoy.imagepickerkmp.crop.CropBatch
import io.github.ismoy.imagepickerkmp.crop.CropRequest
import io.github.ismoy.imagepickerkmp.crop.cropImage
import io.github.ismoy.imagepickerkmp.crop.sameShapeRequest
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import kotlinx.coroutines.launch

/**
 * Crop settings for a picker flow, matching Android and iOS: the capture config's crop when it is
 * enabled, a default crop when only [enableCrop] is set, or null when cropping is off.
 */
internal fun resolvePickerCropConfig(enableCrop: Boolean, cameraCaptureConfig: CameraCaptureConfig?): CropConfig? {
    val configured = cameraCaptureConfig?.cropConfig
    return when {
        configured?.enabled == true -> configured
        enableCrop -> CropConfig(enabled = true)
        else -> null
    }
}

/** Holds picked photos while the user crops them: one photo, or a batch of several. */
internal class PendingCropState(private val cropConfig: CropConfig?) {
    var photo by mutableStateOf<PhotoResult?>(null)
        private set
    var batch by mutableStateOf<CropBatch?>(null)
        private set

    val config: CropConfig? get() = cropConfig

    /** Starts cropping [photo] and returns true, or returns false when cropping is off. */
    fun offer(photo: PhotoResult): Boolean {
        if (cropConfig == null) return false
        this.photo = photo
        return true
    }

    /**
     * Starts cropping [photos] and returns true, or false when they should be returned as they
     * are. Photos from a [multipleSelection] are only cropped with [CropConfig.cropMultiplePhotos].
     */
    fun offer(photos: List<PhotoResult>, multipleSelection: Boolean): Boolean {
        if (cropConfig == null || photos.isEmpty()) return false
        if (multipleSelection && !cropConfig.cropMultiplePhotos) return false
        if (photos.size == 1) return offer(photos.first())
        batch = CropBatch(photos)
        return true
    }

    fun clear() {
        photo = null
        batch = null
    }
}

@Composable
internal fun rememberPendingCropState(cropConfig: CropConfig?): PendingCropState =
    remember(cropConfig) { PendingCropState(cropConfig) }

/**
 * Shows the crop editor in a full-screen dialog while [state] holds photos. A single photo is
 * returned through [onResult] and a batch through [onBatchResult]. Skipping returns the original.
 */
@Composable
internal fun PendingCropHost(
    state: PendingCropState,
    onResult: (PhotoResult) -> Unit,
    onCancel: () -> Unit,
    onError: (Exception) -> Unit,
    onBatchResult: (List<PhotoResult>) -> Unit
) {
    val cropConfig = state.config ?: return
    val photo = state.photo
    val batch = state.batch
    if (photo == null && batch == null) return
    val currentOnResult by rememberUpdatedState(onResult)
    val currentOnCancel by rememberUpdatedState(onCancel)
    val currentOnError by rememberUpdatedState(onError)
    val currentOnBatchResult by rememberUpdatedState(onBatchResult)

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        if (batch != null) {
            BatchCropEditor(
                batch = batch,
                cropConfig = cropConfig,
                onFinished = { results ->
                    state.clear()
                    currentOnBatchResult(results)
                },
                onCancel = {
                    state.clear()
                    currentOnCancel()
                },
                onError = { error ->
                    state.clear()
                    currentOnError(error)
                }
            )
        } else if (photo != null) {
            ImageCropView(
                photoResult = photo,
                cropConfig = cropConfig,
                onAccept = { cropped ->
                    state.clear()
                    currentOnResult(cropped.copy(exif = cropped.exif ?: photo.exif))
                },
                onCancel = {
                    state.clear()
                    currentOnCancel()
                },
                onSkip = {
                    state.clear()
                    currentOnResult(photo)
                },
                onError = { error ->
                    state.clear()
                    currentOnError(error)
                }
            )
        }
    }
}

/**
 * Crops the photos of [batch] one after the other. The banner shows the position, keeps a photo
 * uncropped, or crops the current photo and then the rest with the same shape ([sameShapeRequest]).
 */
@Composable
internal fun BatchCropEditor(
    batch: CropBatch,
    cropConfig: CropConfig,
    onFinished: (List<PhotoResult>) -> Unit,
    onCancel: () -> Unit,
    onError: (Exception) -> Unit
) {
    val scope = rememberCoroutineScope()
    var applyToRemaining by remember(batch) { mutableStateOf(false) }
    var appliedRequest by remember(batch) { mutableStateOf<CropRequest?>(null) }
    var progress by remember(batch) { mutableStateOf<Pair<Int, Int>?>(null) }
    val current = batch.current ?: return
    val palette = rememberCropPalette(cropConfig.colors)

    fun finishRemainingLike(result: PhotoResult) {
        val applied = appliedRequest
        val rest = batch.remaining
        if (applied == null || rest.isEmpty()) {
            onFinished(batch.results())
            return
        }
        val request = sameShapeRequest(applied, result.width, result.height, cropConfig.output)
        scope.launch {
            val cropped = rest.mapIndexed { position, photo ->
                progress = position + 1 to rest.size
                // A photo that cannot be cropped is kept as it is.
                cropImage(photo, request).getOrElse { photo }
            }
            batch.finishWith(cropped)
            progress = null
            onFinished(batch.results())
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        key(batch.index) {
            ImageCropEditor(
                photoResult = current,
                cropConfig = cropConfig.copy(
                    onCropApplied = { request ->
                        appliedRequest = request
                        cropConfig.onCropApplied?.invoke(request)
                    }
                ),
                onAccept = { result ->
                    val done = batch.accept(result)
                    when {
                        done -> onFinished(batch.results())
                        applyToRemaining -> finishRemainingLike(result)
                    }
                },
                onCancel = onCancel,
                onSkip = if (cropConfig.allowSkip) ({ if (batch.skip()) onFinished(batch.results()) }) else null,
                onError = onError,
                banner = { controller ->
                    BatchBanner(
                        position = batch.index + 1,
                        total = batch.photos.size,
                        controller = controller,
                        onKeepOriginal = { if (batch.skip()) onFinished(batch.results()) },
                        onApplyToAll = {
                            applyToRemaining = true
                            controller.apply()
                        }
                    )
                }
            )
        }

        progress?.let { (done, total) ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = palette.accent, modifier = Modifier.size(48.dp))
                    Text(
                        text = "$done / $total",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                }
            }
        }
    }
}

/** Position in the batch, plus actions to keep this photo as it is or crop all the same way. */
@Composable
private fun BatchBanner(
    position: Int,
    total: Int,
    controller: CropEditorController,
    onKeepOriginal: () -> Unit,
    onApplyToAll: () -> Unit
) {
    val palette = LocalCropPalette.current
    val strings = LocalCropStrings.current
    val enabled = !controller.isApplying
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.background)
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "$position / $total",
            color = palette.content,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.weight(1f).width(8.dp))
        TextButton(
            onClick = onKeepOriginal,
            enabled = enabled,
            colors = ButtonDefaults.textButtonColors(contentColor = palette.contentMuted)
        ) {
            Text(strings.skipDescription, fontSize = 13.sp)
        }
        if (position < total) {
            TextButton(
                onClick = onApplyToAll,
                enabled = enabled,
                colors = ButtonDefaults.textButtonColors(contentColor = palette.accent)
            ) {
                Text(strings.applyToAll, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
