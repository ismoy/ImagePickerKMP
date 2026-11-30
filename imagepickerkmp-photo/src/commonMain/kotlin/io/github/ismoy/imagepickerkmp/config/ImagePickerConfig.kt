package io.github.ismoy.imagepickerkmp.config

import androidx.compose.runtime.Composable
import io.github.ismoy.imagepickerkmp.picker.CompressionLevel
import io.github.ismoy.imagepickerkmp.picker.MimeType
import io.github.ismoy.imagepickerkmp.crop.CropRequest
import io.github.ismoy.imagepickerkmp.crop.cropImage
import io.github.ismoy.imagepickerkmp.picker.PhotoResult

data class PermissionAndConfirmationConfig(
    val customPermissionHandler: ((PermissionConfig) -> Unit)? = null,
    val customDeniedDialog: (@Composable (onRetry: () -> Unit, onDismiss: () -> Unit) -> Unit)? = null,
    val customSettingsDialog: (@Composable (onOpenSettings: () -> Unit, onDismiss: () -> Unit) -> Unit)? = null,
    val cancelButtonTextIOS: String? = null,
    val onCancelPermissionConfigIOS: (() -> Unit)? = null
)

data class GalleryConfig(
    val allowMultiple: Boolean = false,
    val mimeTypes: List<MimeType> = listOf(MimeType.IMAGE_ALL),
    val selectionLimit: Int = 30,
    val includeExif: Boolean = false,
    val redactGpsData: Boolean = true,
    val mimeTypeMismatchMessage: String? = null,
    val compressionLevel: CompressionLevel? = null
)

/**
 * Crop editor settings. With [enabled], the picker opens the editor after a single photo is taken
 * or picked; the same settings drive [io.github.ismoy.imagepickerkmp.ui.ImageCropView].
 */
data class CropConfig(
    /** Opens the crop editor after taking or picking a single photo. */
    val enabled: Boolean = false,
    /** Keeps the crop at [initialAspectRatio] and hides the aspect ratio selector. */
    val aspectRatioLocked: Boolean = false,
    /**
     * Offers the circular crop. With [squareCrop] also on, the user switches between both shapes;
     * with neither on, the editor uses a rectangle.
     */
    val circularCrop: Boolean = true,
    /** Offers the rectangular crop and its aspect ratio presets. */
    val squareCrop: Boolean = true,
    /** Offers the free (unconstrained) aspect ratio. When false, [FREE] is removed from [aspectRatios]. */
    val freeformCrop: Boolean = true,
    /**
     * Shape the editor opens with. Null keeps the default: a circle when [circularCrop] is on,
     * otherwise a rectangle. A shape that is not offered is ignored.
     */
    val initialShape: CropShape? = null,
    /** Initial image scale in the crop editor, between [minZoom] and [maxZoom]. */
    val initialZoom: Float = 1f,
    /** Lowest image scale the user can zoom out to (0.1 to [maxZoom]). */
    val minZoom: Float = 1f,
    /** Highest image scale the user can zoom in to (up to 10). Raise it for very large photos. */
    val maxZoom: Float = 3f,
    /**
     * Smallest crop the user can select, in pixels of the photo, for both width and height
     * (e.g. 256 for an avatar). 0 only keeps the handles usable. Ignored when the photo's size
     * is unknown or smaller than this.
     */
    val minCropSize: Int = 0,
    /** Keeps the crop region within the rendered image instead of the entire editor canvas. */
    val constrainCropToImageBounds: Boolean = true,
    /** Shows an action that returns the pending image without applying the crop operation. */
    val allowSkip: Boolean = false,
    /**
     * When several photos are picked, opens the editor for each one in turn, with a counter,
     * an action to keep a photo uncropped and one to apply the same shape to the rest.
     * Off by default: multiple selections are returned uncropped.
     */
    val cropMultiplePhotos: Boolean = false,
    /**
     * Aspect ratios offered in the editor, in order, as "width:height" (e.g. "1:1", "16:9"),
     * [FREE] or [ORIGINAL]. Invalid entries are ignored; an empty list uses [DefaultAspectRatios].
     */
    val aspectRatios: List<String> = DefaultAspectRatios,
    /** Aspect ratio selected when the editor opens. Null starts with [FREE] when it is offered. */
    val initialAspectRatio: String? = null,
    /** When the rule-of-thirds grid is drawn over the crop area. */
    val grid: CropGrid = CropGrid.ALWAYS,
    /**
     * Crop the editor opens with, e.g. one saved from [onCropApplied] to let the user edit it again.
     * Its area, rotation, mirroring and shape are restored; its output settings are ignored (the
     * editor uses [output]). Reset returns to it.
     */
    val initialCrop: CropRequest? = null,
    /**
     * Called with the crop the user applied, as a [CropRequest] that [cropImage] or [initialCrop]
     * can apply again (its area is relative, so it works at any resolution of the same photo).
     */
    val onCropApplied: ((CropRequest) -> Unit)? = null,
    /** Colors of the crop editor. Defaults to the dark editor theme. */
    val colors: CropColors = CropColors.Dark,
    /** Size, format and quality of the cropped image. */
    val output: CropOutputConfig = CropOutputConfig(),
    /** Tools the editor shows. */
    val tools: CropTools = CropTools(),
    /** Texts that replace the editor's built-in translations. */
    val texts: CropTexts = CropTexts(),
    /** Replaces the editor's top bar; it receives the editor's state and actions. */
    val header: (@Composable (CropEditorController) -> Unit)? = null,
    /** Replaces the editor's bottom panel; it receives the editor's state and actions. */
    val bottomBar: (@Composable (CropEditorController) -> Unit)? = null
) {
    companion object {
        /** Free aspect ratio: the crop can take any shape. */
        const val FREE = "Free"

        /** Aspect ratio of the image itself. */
        const val ORIGINAL = "Original"

        val DefaultAspectRatios: List<String> = listOf(
            FREE, ORIGINAL, "1:1", "4:5", "3:4", "2:3", "9:16", "5:4", "4:3", "3:2", "16:9"
        )
    }
}

data class CameraCaptureConfig(
    val compressionLevel: CompressionLevel? = null,
    val includeExif: Boolean = false,
    val redactGpsData: Boolean = true,
    val permissionAndConfirmationConfig: PermissionAndConfirmationConfig = PermissionAndConfirmationConfig(),
    val cropConfig: CropConfig = CropConfig()
)

internal data class ImagePickerConfig(
    val onPhotoCaptured: (PhotoResult) -> Unit,
    val onError: (Exception) -> Unit,
    val onDismiss: () -> Unit = {},
    val cameraCaptureConfig: CameraCaptureConfig = CameraCaptureConfig(),
    val enableCrop: Boolean = false,
    val onCropPending: () -> Unit = {}
)

internal data class CameraPermissionDialogConfig(
    val titleDialogConfig: String,
    val descriptionDialogConfig: String,
    val btnDialogConfig: String,
    val titleDialogDenied: String,
    val descriptionDialogDenied: String,
    val btnDialogDenied: String,
    val customDeniedDialog: (@Composable (onRetry: () -> Unit, onDismiss: () -> Unit) -> Unit)? = null,
    val customSettingsDialog: (@Composable (onOpenSettings: () -> Unit, onDismiss: () -> Unit) -> Unit)? = null,
    val cancelButtonText: String,
    val onCancelPermissionConfigIOS: (() -> Unit)? = null
)
