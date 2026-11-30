package io.github.ismoy.imagepickerkmp.ui

import androidx.compose.runtime.staticCompositionLocalOf
import io.github.ismoy.imagepickerkmp.I18nKonfig
import io.github.ismoy.imagepickerkmp.config.CropTexts

/** Texts of the crop editor: the app's [CropTexts] where set, the library's translations otherwise. */
internal class CropStrings(texts: CropTexts) {
    val title = texts.title ?: I18nKonfig.General.image_crop_view_title
    val apply = texts.apply ?: I18nKonfig.General.image_crop_view_apply_description
    val cancel = texts.cancel ?: I18nKonfig.Common.image_crop_view_cancel_description
    val skipDescription = texts.skipDescription ?: I18nKonfig.General.image_crop_view_skip_description
    val rotationLabel = texts.rotationLabel ?: I18nKonfig.General.image_crop_view_rotation_label
    val zoomLabel = texts.zoomLabel ?: I18nKonfig.General.image_crop_view_zoom_label
    val aspectRatioFree = texts.aspectRatioFree ?: I18nKonfig.General.image_crop_view_aspect_free
    val aspectRatioOriginal = texts.aspectRatioOriginal ?: I18nKonfig.General.image_crop_view_aspect_original
    val rectangularDescription =
        texts.rectangularDescription ?: I18nKonfig.General.image_crop_view_rectangular_description
    val circularDescription = texts.circularDescription ?: I18nKonfig.General.image_crop_view_circular_description
    val rotateLeftDescription =
        texts.rotateLeftDescription ?: I18nKonfig.General.image_crop_view_rotate_left_description
    val flipDescription = texts.flipDescription ?: I18nKonfig.General.image_crop_view_flip_description
    val resetDescription = texts.resetDescription ?: I18nKonfig.General.image_crop_view_reset_description
    val undoDescription = texts.undoDescription ?: I18nKonfig.General.image_crop_view_undo_description
    val redoDescription = texts.redoDescription ?: I18nKonfig.General.image_crop_view_redo_description
    val applyToAll = texts.applyToAll ?: I18nKonfig.General.image_crop_view_apply_to_all
    val cropAreaDescription = texts.cropAreaDescription ?: I18nKonfig.General.image_crop_view_crop_area
    val moveUp = texts.moveUp ?: I18nKonfig.General.image_crop_view_move_up
    val moveDown = texts.moveDown ?: I18nKonfig.General.image_crop_view_move_down
    val moveLeft = texts.moveLeft ?: I18nKonfig.General.image_crop_view_move_left
    val moveRight = texts.moveRight ?: I18nKonfig.General.image_crop_view_move_right
    val enlarge = texts.enlarge ?: I18nKonfig.General.image_crop_view_enlarge
    val shrink = texts.shrink ?: I18nKonfig.General.image_crop_view_shrink
}

internal val LocalCropStrings = staticCompositionLocalOf { CropStrings(CropTexts()) }
