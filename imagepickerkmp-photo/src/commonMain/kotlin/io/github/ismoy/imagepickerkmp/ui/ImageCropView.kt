package io.github.ismoy.imagepickerkmp.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ismoy.imagepickerkmp.config.CropConfig
import io.github.ismoy.imagepickerkmp.config.CropEditorController
import io.github.ismoy.imagepickerkmp.config.CropShape
import io.github.ismoy.imagepickerkmp.crop.CropException
import io.github.ismoy.imagepickerkmp.crop.CropPlan
import io.github.ismoy.imagepickerkmp.crop.MIN_CROP_SIZE
import io.github.ismoy.imagepickerkmp.crop.cropPhoto
import io.github.ismoy.imagepickerkmp.crop.editorCropRect
import io.github.ismoy.imagepickerkmp.crop.nudgedWithin
import io.github.ismoy.imagepickerkmp.crop.scaledWithin
import io.github.ismoy.imagepickerkmp.crop.orientedSourceSize
import io.github.ismoy.imagepickerkmp.crop.planCrop
import io.github.ismoy.imagepickerkmp.crop.toCropRequest
import io.github.ismoy.imagepickerkmp.crop.CropEditorSnapshot
import io.github.ismoy.imagepickerkmp.crop.CropHandle
import io.github.ismoy.imagepickerkmp.crop.CropHistory
import io.github.ismoy.imagepickerkmp.crop.aspectRatioOptions
import io.github.ismoy.imagepickerkmp.crop.aspectRatioValue
import io.github.ismoy.imagepickerkmp.crop.clampPanOffset
import io.github.ismoy.imagepickerkmp.crop.cropFrameBounds
import io.github.ismoy.imagepickerkmp.crop.cropImageScale
import io.github.ismoy.imagepickerkmp.crop.estimatedOutputSize
import io.github.ismoy.imagepickerkmp.crop.fitAspectRatio
import io.github.ismoy.imagepickerkmp.crop.mirrorHorizontally
import io.github.ismoy.imagepickerkmp.crop.totalRotationDegrees
import io.github.ismoy.imagepickerkmp.crop.visibleCropBounds
import io.github.ismoy.imagepickerkmp.crop.withExifOf
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min

private const val MIN_SUPPORTED_ZOOM = 0.1f
private const val MAX_SUPPORTED_ZOOM = 10f
private const val DOUBLE_TAP_ZOOM = 2f
private const val KEYBOARD_ZOOM_STEP = 0.1f
private const val CROP_ANIMATION_MILLIS = 220
private val KEYBOARD_MOVE_STEP = 8.dp
private const val CROP_SCALE_STEP = 1.1f

/** Arrow keys move 4× further with Shift. */
private fun stepMultiplier(event: KeyEvent): Float = if (event.isShiftPressed) 4f else 1f

/**
 * Full-screen crop editor for [photoResult]. [onAccept] receives the cropped photo, [onCancel]
 * is called when the user closes the editor, and [onSkip] when skipping is allowed
 * ([CropConfig.allowSkip]) and used. With [onError], a failed crop is reported there and the
 * editor stays open; without it, a failed crop returns the original photo through [onAccept].
 */
@Composable
fun ImageCropView(
    photoResult: PhotoResult,
    cropConfig: CropConfig,
    onAccept: (PhotoResult) -> Unit,
    onCancel: () -> Unit,
    onSkip: (() -> Unit)? = null,
    onError: ((Exception) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    ImageCropEditor(photoResult, cropConfig, onAccept, onCancel, onSkip, onError, modifier)
}

/** The editor behind [ImageCropView]; [banner] is shown under the top bar (e.g. for batches). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ImageCropEditor(
    photoResult: PhotoResult,
    cropConfig: CropConfig,
    onAccept: (PhotoResult) -> Unit,
    onCancel: () -> Unit,
    onSkip: (() -> Unit)? = null,
    onError: ((Exception) -> Unit)? = null,
    modifier: Modifier = Modifier,
    banner: (@Composable (CropEditorController) -> Unit)? = null
) {
    val palette = rememberCropPalette(cropConfig.colors)
    val strings = remember(cropConfig.texts) { CropStrings(cropConfig.texts) }
    val tools = cropConfig.tools
    val ratioOptions = remember(cropConfig) { cropConfig.aspectRatioOptions() }
    val maximumZoom = cropConfig.maxZoom.coerceIn(1f, MAX_SUPPORTED_ZOOM)
    val minimumZoom = cropConfig.minZoom.coerceIn(MIN_SUPPORTED_ZOOM, maximumZoom)
    val initialZoom = cropConfig.initialZoom.coerceIn(minimumZoom, maximumZoom)
    val initial = remember(cropConfig, ratioOptions) { initialEditorState(cropConfig, ratioOptions.initial, ratioOptions.presets) }
    var cropRect by remember { mutableStateOf(Rect.Zero) }
    var imageSize by remember { mutableStateOf(Size.Zero) }
    var canvasSize by remember { mutableStateOf(Size.Zero) }
    var isDragging by remember { mutableStateOf(false) }
    var activeHandle by remember { mutableStateOf<CropHandle?>(null) }
    var dragStartOffset by remember { mutableStateOf(Offset.Zero) }
    var aspectRatio by remember(initial) { mutableStateOf(initial.aspectRatio) }
    var zoomLevel by remember(initialZoom) { mutableFloatStateOf(initialZoom) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var quarterTurns by remember(initial) { mutableIntStateOf(initial.quarterTurns) }
    var straightenAngle by remember(initial) { mutableFloatStateOf(initial.straightenAngle) }
    var isStraightening by remember { mutableStateOf(false) }
    var flipHorizontal by remember(initial) { mutableStateOf(initial.flipHorizontal) }
    var isCircularCrop by remember(initial) { mutableStateOf(initial.isCircularCrop) }
    var hasMovedCrop by remember { mutableStateOf(false) }
    var isCropAnimating by remember { mutableStateOf(false) }
    var shouldApplyCrop by remember { mutableStateOf(false) }
    val loadingInteractionSource = remember { MutableInteractionSource() }
    val history = remember { CropHistory() }
    val cropAnimation = remember { Animatable(Rect.Zero, Rect.VectorConverter) }
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val keyboardStep = with(LocalDensity.current) { KEYBOARD_MOVE_STEP.toPx() }

    val originalAspectRatio = cropFrameBounds(imageSize, canvasSize, quarterTurns, 1f)
        ?.let { it.width / it.height }
    val lockedAspectRatio = if (isCircularCrop) null else aspectRatioValue(aspectRatio, originalAspectRatio)
    val imageScale = cropImageScale(imageSize, canvasSize, quarterTurns, straightenAngle, zoomLevel)
    val canReset = hasMovedCrop || panOffset != Offset.Zero || quarterTurns != initial.quarterTurns ||
        straightenAngle != initial.straightenAngle || flipHorizontal != initial.flipHorizontal ||
        zoomLevel != initialZoom || aspectRatio != initial.aspectRatio || isCircularCrop != initial.isCircularCrop
    // Where the initial crop sits in the canvas; null until the image and canvas sizes are known.
    val initialCropRect = cropConfig.initialCrop?.editorCropRect(
        displayedImageSize = imageSize,
        sourceWidth = photoResult.width,
        sourceHeight = photoResult.height,
        canvasSize = canvasSize,
        imageScale = cropImageScale(imageSize, canvasSize, initial.quarterTurns, initial.straightenAngle, initialZoom)
    )
    // Smallest crop in canvas pixels: the configured photo pixels, but never below a usable size.
    val minCropCanvasSize = orientedSourceSize(imageSize, photoResult.width, photoResult.height)
        ?.takeIf { cropConfig.minCropSize > 0 && canvasSize.width > 0f }
        ?.let { source ->
            val canvasPerSourcePixel = min(canvasSize.width / source.width, canvasSize.height / source.height) * imageScale
            max(MIN_CROP_SIZE, cropConfig.minCropSize * canvasPerSourcePixel)
        } ?: MIN_CROP_SIZE
    val outputSize = cropConfig.output.estimatedOutputSize(
        cropRect = cropRect,
        canvasSize = canvasSize,
        displayedImageSize = imageSize,
        sourceWidth = photoResult.width,
        sourceHeight = photoResult.height,
        imageScale = imageScale
    )

    fun snapshot() = CropEditorSnapshot(
        cropRect = cropRect,
        zoomLevel = zoomLevel,
        panOffset = panOffset,
        quarterTurns = quarterTurns,
        straightenAngle = straightenAngle,
        flipHorizontal = flipHorizontal,
        isCircularCrop = isCircularCrop,
        aspectRatio = aspectRatio
    )

    fun commit() {
        if (!isCropAnimating) history.commit(snapshot())
    }

    // Crop area the rect may use: the visible part of the image frame when constrained,
    // otherwise the whole canvas.
    fun cropBounds(turns: Int = quarterTurns, pan: Offset = panOffset): Rect = visibleCropBounds(
        frame = cropFrameBounds(imageSize, canvasSize, turns, zoomLevel)?.translate(pan),
        canvasSize = canvasSize,
        constrainToImage = cropConfig.constrainCropToImageBounds
    )

    fun fitCropRect(ratio: Float?, turns: Int = quarterTurns, pan: Offset = panOffset): Rect {
        val bounds = cropBounds(turns, pan)
        return if (ratio != null) fitAspectRatio(bounds, ratio) else bounds
    }

    // Keeps the image covering the crop rect (or on screen) after a pan or zoom change.
    fun clampedPan(pan: Offset, zoom: Float = zoomLevel): Offset {
        val frame = cropFrameBounds(imageSize, canvasSize, quarterTurns, zoom) ?: return Offset.Zero
        return clampPanOffset(pan, frame, cropRect, canvasSize, cropConfig.constrainCropToImageBounds)
    }

    fun changeZoom(zoom: Float) {
        zoomLevel = zoom
        panOffset = clampedPan(panOffset, zoom)
    }

    // Animates the crop rect for button actions; drags update it directly.
    fun animateCropTo(target: Rect, commitWhenDone: Boolean = true) {
        if (cropRect == Rect.Zero || target == cropRect) {
            cropRect = target
            if (commitWhenDone) commit()
            return
        }
        scope.launch {
            isCropAnimating = true
            try {
                cropAnimation.snapTo(cropRect)
                cropAnimation.animateTo(target, tween(CROP_ANIMATION_MILLIS)) { cropRect = value }
            } finally {
                isCropAnimating = false
            }
            if (commitWhenDone) commit()
        }
    }

    fun restore(state: CropEditorSnapshot) {
        zoomLevel = state.zoomLevel
        panOffset = state.panOffset
        quarterTurns = state.quarterTurns
        straightenAngle = state.straightenAngle
        flipHorizontal = state.flipHorizontal
        isCircularCrop = state.isCircularCrop
        aspectRatio = state.aspectRatio
        animateCropTo(state.cropRect, commitWhenDone = false)
    }

    fun undo() {
        if (!shouldApplyCrop && !isCropAnimating) history.undo(snapshot())?.let(::restore)
    }

    fun redo() {
        if (!shouldApplyCrop && !isCropAnimating) history.redo(snapshot())?.let(::restore)
    }

    fun toggleCropShape(isCircular: Boolean) {
        if (shouldApplyCrop) return
        isCircularCrop = isCircular
        if (isCircular) {
            aspectRatio = "1:1"
            animateCropTo(fitCropRect(1f))
        } else {
            commit()
        }
    }

    fun changeAspectRatio(ratio: String) {
        if (shouldApplyCrop || isCircularCrop) return
        aspectRatio = ratio
        val value = aspectRatioValue(ratio, originalAspectRatio)
        if (value != null) animateCropTo(fitCropRect(value)) else commit()
    }

    fun rotateLeft() {
        if (shouldApplyCrop) return
        val turns = (quarterTurns + 1) % 4
        val newFrame = cropFrameBounds(imageSize, canvasSize, turns, 1f)
        val newOriginalRatio = newFrame?.let { it.width / it.height }
        val ratio = if (isCircularCrop) 1f else aspectRatioValue(aspectRatio, newOriginalRatio)
        quarterTurns = turns
        panOffset = Offset.Zero
        animateCropTo(fitCropRect(ratio, turns, Offset.Zero))
    }

    fun flip() {
        if (shouldApplyCrop) return
        flipHorizontal = !flipHorizontal
        // Mirror around the image's vertical center line, which moves with the pan.
        animateCropTo(cropRect.mirrorHorizontally(canvasSize.width + 2f * panOffset.x))
    }

    fun reset() {
        if (shouldApplyCrop) return
        zoomLevel = initialZoom
        panOffset = Offset.Zero
        quarterTurns = initial.quarterTurns
        straightenAngle = initial.straightenAngle
        flipHorizontal = initial.flipHorizontal
        isCircularCrop = initial.isCircularCrop
        aspectRatio = initial.aspectRatio
        hasMovedCrop = false
        // The canvas recreates its initial crop rect when it receives Rect.Zero; that new rect
        // is committed, so a reset can be undone.
        cropRect = Rect.Zero
    }

    // Double tap zooms in around the tapped point, or back to the initial zoom.
    fun toggleZoomAt(focus: Offset) {
        if (shouldApplyCrop) return
        val startZoom = zoomLevel
        val startPan = panOffset
        val targetZoom = if (zoomLevel < DOUBLE_TAP_ZOOM - 0.01f) {
            DOUBLE_TAP_ZOOM.coerceIn(minimumZoom, maximumZoom)
        } else {
            initialZoom
        }
        val canvasCenter = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
        val targetPan = if (targetZoom > startZoom) {
            focus + (canvasCenter + startPan - focus) * (targetZoom / startZoom) - canvasCenter
        } else {
            Offset.Zero
        }
        scope.launch {
            animate(0f, 1f, animationSpec = tween(CROP_ANIMATION_MILLIS)) { progress, _ ->
                zoomLevel = startZoom + (targetZoom - startZoom) * progress
                panOffset = clampedPan(startPan + (targetPan - startPan) * progress)
            }
            commit()
        }
    }

    // Moves and resizes the crop for the keyboard and screen readers, as one undoable edit each.
    fun nudgeCrop(dx: Float, dy: Float) {
        if (shouldApplyCrop || cropRect == Rect.Zero) return
        cropRect = cropRect.nudgedWithin(dx, dy, cropBounds())
        hasMovedCrop = true
        commit()
    }

    fun scaleCrop(factor: Float) {
        if (shouldApplyCrop || cropRect == Rect.Zero) return
        cropRect = cropRect.scaledWithin(factor, cropBounds(), minCropCanvasSize)
        hasMovedCrop = true
        commit()
    }

    fun zoomBy(step: Float) {
        if (shouldApplyCrop) return
        changeZoom((zoomLevel + step).coerceIn(minimumZoom, maximumZoom))
        commit()
    }

    fun handleKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        if (shouldApplyCrop) {
            // While the crop is being applied, Esc cancels it and returns to the editor.
            if (event.key != Key.Escape) return false
            shouldApplyCrop = false
            return true
        }
        val shortcut = event.isCtrlPressed || event.isMetaPressed
        when {
            shortcut && event.key == Key.Z && event.isShiftPressed && tools.undoRedo -> redo()
            shortcut && event.key == Key.Z && tools.undoRedo -> undo()
            shortcut && event.key == Key.Y && tools.undoRedo -> redo()
            event.key == Key.Enter || event.key == Key.NumPadEnter -> shouldApplyCrop = true
            event.key == Key.Escape -> onCancel()
            shortcut -> return false
            event.isAltPressed && event.key == Key.DirectionUp -> scaleCrop(CROP_SCALE_STEP)
            event.isAltPressed && event.key == Key.DirectionDown -> scaleCrop(1f / CROP_SCALE_STEP)
            event.key == Key.DirectionLeft -> nudgeCrop(-keyboardStep * stepMultiplier(event), 0f)
            event.key == Key.DirectionRight -> nudgeCrop(keyboardStep * stepMultiplier(event), 0f)
            event.key == Key.DirectionUp -> nudgeCrop(0f, -keyboardStep * stepMultiplier(event))
            event.key == Key.DirectionDown -> nudgeCrop(0f, keyboardStep * stepMultiplier(event))
            event.key == Key.R && tools.rotate -> rotateLeft()
            event.key == Key.F && tools.flip -> flip()
            (event.key == Key.Plus || event.key == Key.Equals || event.key == Key.NumPadAdd) && tools.zoom ->
                zoomBy(KEYBOARD_ZOOM_STEP)
            (event.key == Key.Minus || event.key == Key.NumPadSubtract) && tools.zoom -> zoomBy(-KEYBOARD_ZOOM_STEP)
            else -> return false
        }
        return true
    }

    // Inside the object, names like undo() or aspectRatio would refer to its own members,
    // so it reads the editor through these references. It is rebuilt on every recomposition.
    val currentAspectRatio = aspectRatio
    val currentIsCircular = isCircularCrop
    val currentStraighten = straightenAngle
    val currentZoom = zoomLevel
    val resetAvailable = canReset
    val undoAction: () -> Unit = ::undo
    val redoAction: () -> Unit = ::redo
    val resetAction: () -> Unit = ::reset
    val rotateAction: () -> Unit = ::rotateLeft
    val flipAction: () -> Unit = ::flip
    val controller = object : CropEditorController {
        override val isApplying = shouldApplyCrop
        override val canUndo = history.canUndo && !shouldApplyCrop
        override val canRedo = history.canRedo && !shouldApplyCrop
        override val canReset = resetAvailable && !shouldApplyCrop
        override val aspectRatio = currentAspectRatio
        override val aspectRatios = ratioOptions.presets
        override val isCircularCrop = currentIsCircular
        override val zoom = currentZoom
        override val minZoom = minimumZoom
        override val maxZoom = maximumZoom
        override val straightenAngle = currentStraighten
        override fun apply() {
            if (!shouldApplyCrop) shouldApplyCrop = true
        }
        override fun cancel() {
            if (shouldApplyCrop) shouldApplyCrop = false else onCancel()
        }
        override fun skip() {
            if (cropConfig.allowSkip && !shouldApplyCrop) onSkip?.invoke()
        }
        override fun undo() = undoAction()
        override fun redo() = redoAction()
        override fun reset() = resetAction()
        override fun rotateLeft() = rotateAction()
        override fun flip() = flipAction()
        override fun setAspectRatio(aspectRatio: String) {
            if (aspectRatio in ratioOptions.presets) changeAspectRatio(aspectRatio)
        }
        override fun setCircularCrop(circular: Boolean) {
            val allowed = if (circular) cropConfig.circularCrop else cropConfig.squareCrop
            if (allowed) toggleCropShape(circular)
        }
        override fun setZoom(zoom: Float) {
            if (!shouldApplyCrop) {
                changeZoom(zoom.coerceIn(minimumZoom, maximumZoom))
                commit()
            }
        }
        override fun setStraightenAngle(degrees: Float) {
            if (!shouldApplyCrop) {
                straightenAngle = degrees.coerceIn(-MAX_STRAIGHTEN_DEGREES, MAX_STRAIGHTEN_DEGREES)
                commit()
            }
        }
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val currentOnAccept by rememberUpdatedState(onAccept)
    val currentOnError by rememberUpdatedState(onError)
    // Applying runs while shouldApplyCrop is true; setting it to false (Cancel, Esc) cancels it.
    LaunchedEffect(shouldApplyCrop) {
        if (!shouldApplyCrop) return@LaunchedEffect
        // The crop plan expects the image centered in the canvas, so undo the pan on the crop rect.
        val rect = cropRect.translate(-panOffset)
        val rotation = totalRotationDegrees(quarterTurns, straightenAngle)
        val turns = quarterTurns
        val straighten = straightenAngle
        val circular = isCircularCrop
        val flip = flipHorizontal
        var appliedPlan: CropPlan? = null
        val result = try {
            cropPhoto(photoResult, circular, cropConfig.output) { width, height ->
                planCrop(width, height, rect, canvasSize, imageScale, rotation, flip, cropConfig.output)
                    .also { appliedPlan = it }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
        val plan = appliedPlan
        when {
            result != null -> {
                if (plan != null) {
                    cropConfig.onCropApplied?.invoke(plan.toCropRequest(turns, straighten, circular, cropConfig.output))
                }
                currentOnAccept(result.withExifOf(photoResult, cropConfig.output.metadata))
            }
            currentOnError != null -> {
                shouldApplyCrop = false
                currentOnError?.invoke(CropException("Could not crop ${photoResult.fileName ?: photoResult.uri}"))
            }
            // Without onError, keep the previous behavior: return the photo uncropped.
            else -> currentOnAccept(photoResult)
        }
    }

    CompositionLocalProvider(LocalCropPalette provides palette, LocalCropStrings provides strings) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(palette.background)
                .focusRequester(focusRequester)
                .onPreviewKeyEvent(::handleKey)
                .focusable()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                val header = cropConfig.header
                if (header != null) {
                    header(controller)
                } else {
                    CropHeaderControls(
                        onCancel = { if (!shouldApplyCrop) onCancel() },
                        onSkip = if (cropConfig.allowSkip && !shouldApplyCrop) onSkip else null,
                        applyCrop = { if (!shouldApplyCrop) shouldApplyCrop = true }
                    )
                }
                banner?.invoke(controller)
                Box(modifier = Modifier.weight(1f)) {
                    CropImageCanvas(
                        photoResult = photoResult,
                        imageSize = imageSize,
                        zoomLevel = zoomLevel,
                        rotationAngle = straightenAngle,
                        cropRect = cropRect,
                        canvasSize = canvasSize,
                        isDragging = isDragging,
                        activeHandle = activeHandle,
                        dragStartOffset = dragStartOffset,
                        isCircularCrop = isCircularCrop,
                        constrainCropToImageBounds = cropConfig.constrainCropToImageBounds,
                        onImageSizeChanged = { newSize -> imageSize = newSize },
                        onCropRectChanged = { newRect ->
                            if (!shouldApplyCrop) {
                                val wasEmpty = cropRect == Rect.Zero
                                cropRect = newRect
                                // The first rect (on open or after a reset) is a history point.
                                if (wasEmpty) commit()
                            }
                        },
                        onCanvasSizeChanged = { newSize -> canvasSize = newSize },
                        onDragStateChanged = { dragging, handle, startOffset ->
                            if (!shouldApplyCrop) {
                                isDragging = dragging
                                activeHandle = handle
                                dragStartOffset = startOffset
                                if (dragging) {
                                    hasMovedCrop = true
                                    scope.launch { cropAnimation.stop() }
                                } else {
                                    commit()
                                }
                            }
                        },
                        quarterTurns = quarterTurns,
                        flipHorizontal = flipHorizontal,
                        lockedAspectRatio = lockedAspectRatio,
                        isAdjusting = isStraightening,
                        minZoom = minimumZoom,
                        maxZoom = maximumZoom,
                        onZoomChange = if (tools.zoom) {
                            { if (!shouldApplyCrop) changeZoom(it) }
                        } else {
                            null
                        },
                        panOffset = panOffset,
                        onPanChange = { if (!shouldApplyCrop) panOffset = clampedPan(it) },
                        onDoubleTap = if (tools.zoom) ::toggleZoomAt else null,
                        onTransformEnd = ::commit,
                        accessibilityDescription = strings.cropAreaDescription,
                        accessibilityState = outputSize?.let { "${it.width} × ${it.height} px" },
                        accessibilityActions = run {
                            // Screen reader steps: a twentieth of the available area.
                            val limits = cropBounds()
                            val step = max(keyboardStep, min(limits.width, limits.height) / 20f)
                            listOf(
                                CustomAccessibilityAction(strings.moveUp) { nudgeCrop(0f, -step); true },
                                CustomAccessibilityAction(strings.moveDown) { nudgeCrop(0f, step); true },
                                CustomAccessibilityAction(strings.moveLeft) { nudgeCrop(-step, 0f); true },
                                CustomAccessibilityAction(strings.moveRight) { nudgeCrop(step, 0f); true },
                                CustomAccessibilityAction(strings.enlarge) { scaleCrop(CROP_SCALE_STEP); true },
                                CustomAccessibilityAction(strings.shrink) { scaleCrop(1f / CROP_SCALE_STEP); true }
                            )
                        },
                        suspendConstraint = isCropAnimating,
                        minCropSize = minCropCanvasSize,
                        grid = cropConfig.grid,
                        initialCropRect = initialCropRect,
                        waitForInitialCropRect = cropConfig.initialCrop != null,
                        accentColor = palette.accent,
                        handleColor = palette.handle,
                        overlayColor = palette.overlay
                    )

                    OutputSizeBadge(
                        size = outputSize?.let { it.width to it.height },
                        visible = isDragging || isStraightening,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp)
                    )
                }
                val bottomBar = cropConfig.bottomBar
                if (bottomBar != null) {
                    bottomBar(controller)
                } else CropToolsPanel(
                    cropConfig = cropConfig,
                    tools = tools,
                    isCircularCrop = isCircularCrop,
                    aspectRatio = aspectRatio,
                    aspectRatioPresets = ratioOptions.presets,
                    isAspectRatioSelectable = ratioOptions.selectable,
                    originalAspectRatio = originalAspectRatio,
                    zoomLevel = zoomLevel,
                    minZoom = minimumZoom,
                    maxZoom = maximumZoom,
                    straightenAngle = straightenAngle,
                    canReset = canReset && !shouldApplyCrop,
                    canUndo = history.canUndo && !shouldApplyCrop,
                    canRedo = history.canRedo && !shouldApplyCrop,
                    onToggleCropShape = ::toggleCropShape,
                    onAspectRatioChange = ::changeAspectRatio,
                    onZoomChange = { if (!shouldApplyCrop) changeZoom(it) },
                    onZoomChangeFinished = ::commit,
                    onStraightenChange = { angle ->
                        if (!shouldApplyCrop) {
                            straightenAngle = angle
                            // Taps (reset to 0°) end immediately; drags commit when released.
                            if (!isStraightening) commit()
                        }
                    },
                    onStraighteningChange = { active ->
                        isStraightening = active
                        if (!active) commit()
                    },
                    onRotateLeft = ::rotateLeft,
                    onFlip = ::flip,
                    onReset = ::reset,
                    onUndo = ::undo,
                    onRedo = ::redo
                )
            }

            if (shouldApplyCrop) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(
                            interactionSource = loadingInteractionSource,
                            indication = null,
                            onClick = {}
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularWavyProgressIndicator(
                            modifier = Modifier.size(56.dp),
                            color = palette.accent,
                            trackColor = palette.accent.copy(alpha = 0.2f)
                        )
                        // Leaving the composition cancels ApplyCrop's work and drops its result.
                        TextButton(
                            onClick = { shouldApplyCrop = false },
                            modifier = Modifier.padding(top = 20.dp),
                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
                        ) {
                            Text(
                                text = strings.cancel,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Pill with the pixel size the crop will produce, shown while the user adjusts it. */
@Composable
private fun OutputSizeBadge(size: Pair<Int, Int>?, visible: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = size != null && visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        if (size != null) {
            Text(
                text = "${size.first} × ${size.second} px",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

/** What the editor opens with, and what Reset returns to. */
internal data class InitialEditorState(
    val quarterTurns: Int,
    val straightenAngle: Float,
    val flipHorizontal: Boolean,
    val isCircularCrop: Boolean,
    val aspectRatio: String
)

internal fun initialEditorState(config: CropConfig, initialAspectRatio: String, presets: List<String>): InitialEditorState {
    val crop = config.initialCrop
    // A rectangle is always available when the circle is not.
    val circleOffered = config.circularCrop
    val rectangleOffered = config.squareCrop || !config.circularCrop
    val wantsCircle = crop?.circular ?: config.initialShape?.let { it == CropShape.CIRCLE } ?: config.circularCrop
    val circular = when {
        wantsCircle && circleOffered -> true
        !wantsCircle && rectangleOffered -> false
        else -> circleOffered
    }
    val turnsClockwise = crop?.let { ((it.quarterTurnsClockwise % 4) + 4) % 4 } ?: 0
    return InitialEditorState(
        quarterTurns = (4 - turnsClockwise) % 4,
        straightenAngle = crop?.straightenDegrees?.coerceIn(-MAX_STRAIGHTEN_DEGREES, MAX_STRAIGHTEN_DEGREES) ?: 0f,
        flipHorizontal = crop?.flipHorizontal ?: false,
        isCircularCrop = circular,
        // A restored crop keeps its own shape, so it starts free when that is offered.
        aspectRatio = if (crop != null && !circular && CropConfig.FREE in presets) CropConfig.FREE else initialAspectRatio
    )
}
