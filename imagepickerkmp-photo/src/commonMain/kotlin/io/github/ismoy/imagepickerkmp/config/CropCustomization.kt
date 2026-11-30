package io.github.ismoy.imagepickerkmp.config

import androidx.compose.runtime.Stable

/**
 * Tools shown in the crop editor. A hidden tool also ignores its keyboard shortcut.
 * The aspect ratio selector is also hidden by [CropConfig.aspectRatioLocked], and the shape
 * toggle only appears when both [CropConfig.squareCrop] and [CropConfig.circularCrop] are on.
 */
data class CropTools(
    val straighten: Boolean = true,
    val zoom: Boolean = true,
    val aspectRatio: Boolean = true,
    val shape: Boolean = true,
    val rotate: Boolean = true,
    val flip: Boolean = true,
    val undoRedo: Boolean = true,
    val reset: Boolean = true
) {
    companion object {
        /** Only the crop rect: no straightening, zoom slider or buttons. */
        val Minimal = CropTools(
            straighten = false,
            zoom = false,
            aspectRatio = false,
            shape = false,
            rotate = false,
            flip = false,
            undoRedo = false,
            reset = false
        )
    }
}

/**
 * Texts of the crop editor. Each null text uses the library's translation for the device
 * language. Descriptions are read by screen readers.
 */
data class CropTexts(
    val title: String? = null,
    val apply: String? = null,
    val cancel: String? = null,
    val skipDescription: String? = null,
    val rotationLabel: String? = null,
    val zoomLabel: String? = null,
    val aspectRatioFree: String? = null,
    val aspectRatioOriginal: String? = null,
    val rectangularDescription: String? = null,
    val circularDescription: String? = null,
    val rotateLeftDescription: String? = null,
    val flipDescription: String? = null,
    val resetDescription: String? = null,
    val undoDescription: String? = null,
    val redoDescription: String? = null,
    /** Action that crops the remaining photos of a multiple selection the same way. */
    val applyToAll: String? = null,
    /** Screen reader name of the crop area. */
    val cropAreaDescription: String? = null,
    /** Screen reader actions that move and resize the crop area. */
    val moveUp: String? = null,
    val moveDown: String? = null,
    val moveLeft: String? = null,
    val moveRight: String? = null,
    val enlarge: String? = null,
    val shrink: String? = null
)

/**
 * State and actions of the crop editor, given to custom [CropConfig.header] and
 * [CropConfig.bottomBar] slots so they can drive it like the built-in controls.
 */
@Stable
interface CropEditorController {
    /** True while the crop is being applied; actions other than [cancel] are ignored. */
    val isApplying: Boolean
    val canUndo: Boolean
    val canRedo: Boolean
    val canReset: Boolean

    /** Selected aspect ratio key ("1:1", [CropConfig.FREE], [CropConfig.ORIGINAL], ...). */
    val aspectRatio: String

    /** Aspect ratio keys offered by this configuration. */
    val aspectRatios: List<String>
    val isCircularCrop: Boolean
    val zoom: Float
    val minZoom: Float
    val maxZoom: Float

    /** Fine rotation in degrees, from -45 to 45. */
    val straightenAngle: Float

    /** Crops the photo and returns it through the editor's callback. */
    fun apply()

    /** Closes the editor, or stops applying the crop while [isApplying]. */
    fun cancel()

    /** Returns the photo without cropping it; does nothing unless skipping is allowed. */
    fun skip()
    fun undo()
    fun redo()
    fun reset()
    fun rotateLeft()
    fun flip()
    fun setAspectRatio(aspectRatio: String)
    fun setCircularCrop(circular: Boolean)
    fun setZoom(zoom: Float)
    fun setStraightenAngle(degrees: Float)
}

/** Shape of the crop area. */
enum class CropShape { RECTANGLE, CIRCLE }

/** When the crop editor draws its rule-of-thirds grid. */
enum class CropGrid {
    /** Always, stronger while the user adjusts the crop. */
    ALWAYS,

    /** Only while the user drags, zooms or straightens. */
    WHILE_ADJUSTING,

    /** Never. */
    NONE
}
