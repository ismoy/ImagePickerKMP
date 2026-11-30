package io.github.ismoy.imagepickerkmp.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import io.github.ismoy.imagepickerkmp.config.CropGrid
import io.github.ismoy.imagepickerkmp.crop.CropHandle
import io.github.ismoy.imagepickerkmp.crop.MIN_CROP_SIZE
import io.github.ismoy.imagepickerkmp.crop.CropUtils.detectHandle
import io.github.ismoy.imagepickerkmp.crop.constrainTo
import io.github.ismoy.imagepickerkmp.crop.cropFrameBounds
import io.github.ismoy.imagepickerkmp.crop.cropImageScale
import io.github.ismoy.imagepickerkmp.crop.drawCropHandles
import io.github.ismoy.imagepickerkmp.crop.fitAspectRatio
import io.github.ismoy.imagepickerkmp.crop.resizeCropRect
import io.github.ismoy.imagepickerkmp.crop.resizeCropRectWithAspectRatio
import io.github.ismoy.imagepickerkmp.crop.straightenCoverScale
import io.github.ismoy.imagepickerkmp.crop.visibleCropBounds
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// Inset around the image so handles on the crop edges keep their full touch area
// and the fitted image has some breathing room.
private val CropTouchMargin = 40.dp

private const val IDLE_OVERLAY_ALPHA = 0.62f
private const val ACTIVE_OVERLAY_ALPHA = 0.38f
private const val STRAIGHTEN_GRID_LINES = 6

/**
 * Crop editing surface: shows the image with its zoom, rotation and mirroring, and lets the
 * user move and resize the crop rect. [rotationAngle] is added to [quarterTurns] 90° left turns.
 * When [lockedAspectRatio] is set, resizing keeps that width / height ratio. Pinching changes the
 * zoom through [onZoomChange] around the fingers. [panOffset] moves the image; dragging outside
 * the crop rect or with two fingers reports a new offset through [onPanChange].
 * [isAdjusting] shows a finer grid, e.g. while straightening. 90° turns and mirroring animate.
 * [onDoubleTap] reports double taps in canvas coordinates, [onTransformEnd] the end of a pinch,
 * and [suspendConstraint] pauses keeping the crop inside the image while the rect animates.
 * [minCropSize] is the smallest crop side in canvas pixels. When [waitForInitialCropRect], the
 * first crop rect is [initialCropRect] once it is known instead of the whole image.
 */
@Composable
internal fun CropImageCanvas(
    photoResult: PhotoResult,
    imageSize: Size,
    zoomLevel: Float,
    rotationAngle: Float,
    cropRect: Rect,
    canvasSize: Size,
    isDragging: Boolean,
    activeHandle: CropHandle?,
    dragStartOffset: Offset,
    isCircularCrop: Boolean,
    constrainCropToImageBounds: Boolean,
    onImageSizeChanged: (Size) -> Unit,
    onCropRectChanged: (Rect) -> Unit,
    onCanvasSizeChanged: (Size) -> Unit,
    onDragStateChanged: (Boolean, CropHandle?, Offset) -> Unit,
    quarterTurns: Int = 0,
    flipHorizontal: Boolean = false,
    lockedAspectRatio: Float? = null,
    isAdjusting: Boolean = false,
    minZoom: Float = 1f,
    maxZoom: Float = 3f,
    onZoomChange: ((Float) -> Unit)? = null,
    panOffset: Offset = Offset.Zero,
    onPanChange: ((Offset) -> Unit)? = null,
    onDoubleTap: ((Offset) -> Unit)? = null,
    onTransformEnd: (() -> Unit)? = null,
    suspendConstraint: Boolean = false,
    minCropSize: Float = MIN_CROP_SIZE,
    grid: CropGrid = CropGrid.ALWAYS,
    initialCropRect: Rect? = null,
    waitForInitialCropRect: Boolean = false,
    accessibilityDescription: String? = null,
    accessibilityState: String? = null,
    accessibilityActions: List<CustomAccessibilityAction> = emptyList(),
    accentColor: Color = Color.White,
    handleColor: Color = Color.White,
    overlayColor: Color = Color.Black,
    modifier: Modifier = Modifier
) {
    val imageBounds = cropFrameBounds(imageSize, canvasSize, quarterTurns, zoomLevel)?.translate(panOffset)
    val initialImageBounds = cropFrameBounds(imageSize, canvasSize, quarterTurns, 1f)?.translate(panOffset)
    val cropLimits = visibleCropBounds(imageBounds, canvasSize, constrainCropToImageBounds)

    // 90° turns animate along the shortest way round, and the refit after a turn animates too.
    var lastQuarterTurns by remember { mutableIntStateOf(quarterTurns) }
    var turnRotation by remember { mutableFloatStateOf(-90f * quarterTurns) }
    if (quarterTurns != lastQuarterTurns) {
        turnRotation += when (((quarterTurns - lastQuarterTurns) % 4 + 4) % 4) {
            1 -> -90f
            2 -> -180f
            3 -> 90f
            else -> 0f
        }
        lastQuarterTurns = quarterTurns
    }
    val animatedTurnRotation by animateFloatAsState(turnRotation)
    val animatedQuarterFit by animateFloatAsState(cropImageScale(imageSize, canvasSize, quarterTurns, 0f, 1f))
    val animatedFlip by animateFloatAsState(if (flipHorizontal) -1f else 1f)
    val frameSize = initialImageBounds?.size ?: Size.Zero
    val imageScale = zoomLevel * animatedQuarterFit * straightenCoverScale(frameSize, rotationAngle)

    LaunchedEffect(cropRect, cropLimits, constrainCropToImageBounds, suspendConstraint) {
        if (!suspendConstraint && constrainCropToImageBounds && cropRect != Rect.Zero && imageBounds != null) {
            val constrainedCropRect = cropRect.constrainTo(cropLimits)
            if (constrainedCropRect != cropRect) onCropRectChanged(constrainedCropRect)
        }
    }

    Column(modifier = modifier) {
        var localCropRect by remember { mutableStateOf(cropRect) }
        var localCanvasSize by remember(canvasSize) { mutableStateOf(canvasSize) }
        var localIsDragging by remember(isDragging) { mutableStateOf(isDragging) }
        var localActiveHandle by remember(activeHandle) { mutableStateOf(activeHandle) }
        var localIsPanning by remember { mutableStateOf(false) }

        LaunchedEffect(cropRect) {
            if (localCropRect != cropRect) localCropRect = cropRect
        }

        // Gesture handlers run in long-lived coroutines, so they read the latest values here.
        val currentImageBounds by rememberUpdatedState(imageBounds)
        val currentConstrain by rememberUpdatedState(constrainCropToImageBounds)
        val currentIsCircular by rememberUpdatedState(isCircularCrop)
        val currentLockedRatio by rememberUpdatedState(lockedAspectRatio)
        val currentMinCropSize by rememberUpdatedState(minCropSize)
        val currentZoom by rememberUpdatedState(zoomLevel)
        val currentOnZoomChange by rememberUpdatedState(onZoomChange)
        val currentPan by rememberUpdatedState(panOffset)
        val currentOnPanChange by rememberUpdatedState(onPanChange)
        val currentOnDoubleTap by rememberUpdatedState(onDoubleTap)
        val currentOnTransformEnd by rememberUpdatedState(onTransformEnd)
        val currentOnCropRectChanged by rememberUpdatedState(onCropRectChanged)
        val currentOnDragStateChanged by rememberUpdatedState(onDragStateChanged)

        val overlayAlpha by animateFloatAsState(
            targetValue = if (localIsDragging || localIsPanning || isAdjusting) ACTIVE_OVERLAY_ALPHA else IDLE_OVERLAY_ALPHA
        )
        val isAdjustingCrop = localIsDragging || localIsPanning || isAdjusting
        val gridAlpha by animateFloatAsState(
            targetValue = when {
                grid == CropGrid.NONE -> 0f
                isAdjustingCrop -> 0.55f
                grid == CropGrid.WHILE_ADJUSTING -> 0f
                else -> 0.22f
            }
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .pointerInput(Unit) {
                    val margin = CropTouchMargin.toPx()
                    detectTapGestures(
                        onDoubleTap = { offset -> currentOnDoubleTap?.invoke(offset - Offset(margin, margin)) }
                    )
                }
                .pointerInput(Unit) {
                    val margin = CropTouchMargin.toPx()

                    fun endDrag() {
                        localIsPanning = false
                        localIsDragging = false
                        localActiveHandle = null
                        currentOnDragStateChanged(false, null, Offset.Zero)
                    }

                    detectDragGestures(
                        onDragStart = { touchOffset ->
                            val offset = touchOffset - Offset(margin, margin)
                            val handle = detectHandle(offset, localCropRect)
                            if (handle != null) {
                                localActiveHandle = handle
                                localIsDragging = true
                                currentOnDragStateChanged(true, handle, offset)
                            } else if (localCropRect.contains(offset)) {
                                localActiveHandle = null
                                localIsDragging = true
                                currentOnDragStateChanged(true, null, offset)
                            } else if (currentOnPanChange != null) {
                                // Outside the crop rect the drag moves the image underneath it.
                                localIsPanning = true
                            }
                        },
                        onDragEnd = { endDrag() },
                        onDragCancel = { endDrag() },
                        onDrag = { _, dragAmount ->
                            if (localIsPanning) {
                                currentOnPanChange?.invoke(currentPan + dragAmount)
                                return@detectDragGestures
                            }
                            if (!localIsDragging) return@detectDragGestures

                            val bounds = if (currentConstrain) currentImageBounds else null
                            val dragBounds = visibleCropBounds(bounds, localCanvasSize, currentConstrain)
                            val handle = localActiveHandle
                            val ratio = currentLockedRatio

                            val updatedCropRect = when {
                                handle != null && currentIsCircular -> circularCropRect(
                                    localCropRect,
                                    resizeCropRect(localCropRect, handle, dragAmount, dragBounds, currentMinCropSize),
                                    handle
                                )
                                handle != null && ratio != null -> resizeCropRectWithAspectRatio(
                                    localCropRect, handle, dragAmount, dragBounds, ratio, currentMinCropSize
                                )
                                handle != null -> resizeCropRect(
                                    localCropRect, handle, dragAmount, dragBounds, currentMinCropSize
                                )
                                else -> Rect(
                                    offset = localCropRect.topLeft + dragAmount,
                                    size = localCropRect.size
                                ).constrainTo(dragBounds)
                            }

                            localCropRect = if (bounds != null) updatedCropRect.constrainTo(dragBounds) else updatedCropRect
                            currentOnCropRectChanged(localCropRect)
                        }
                    )
                }
                .pointerInput(Unit) {
                    // Two fingers zoom around their center and pan the image. Consuming the events
                    // cancels a crop drag.
                    val margin = CropTouchMargin.toPx()
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var transformed = false
                        do {
                            val event = awaitPointerEvent()
                            val onZoom = currentOnZoomChange
                            if (onZoom != null && event.changes.count { it.pressed } >= 2) {
                                val oldZoom = currentZoom
                                val newZoom = (oldZoom * event.calculateZoom()).coerceIn(minZoom, maxZoom)
                                if (newZoom != oldZoom) onZoom(newZoom)

                                currentOnPanChange?.let { onPan ->
                                    val canvasCenter = Offset(localCanvasSize.width / 2f, localCanvasSize.height / 2f)
                                    val focus = event.calculateCentroid(useCurrent = true) - Offset(margin, margin)
                                    val imageCenter = canvasCenter + currentPan
                                    val scaledCenter = focus + (imageCenter - focus) * (newZoom / oldZoom)
                                    onPan(scaledCenter + event.calculatePan() - canvasCenter)
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                transformed = true
                            }
                        } while (event.changes.any { it.pressed })
                        if (transformed) currentOnTransformEnd?.invoke()
                    }
                }
        ) {
            Box(modifier = Modifier.fillMaxSize().padding(CropTouchMargin)) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalPlatformContext.current)
                        .data(photoResult.uri)
                        .size(1000)
                        .memoryCachePolicy(CachePolicy.DISABLED)
                        .build(),
                    contentDescription = "Image to crop",
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = imageScale * animatedFlip,
                            scaleY = imageScale,
                            translationX = panOffset.x,
                            translationY = panOffset.y,
                            rotationZ = animatedTurnRotation + rotationAngle
                        ),
                    contentScale = ContentScale.Fit,
                    onSuccess = { state ->
                        val painter = state.painter
                        onImageSizeChanged(
                            Size(
                                painter.intrinsicSize.width,
                                painter.intrinsicSize.height
                            )
                        )
                    }
                )

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .semantics {
                            // The crop area is one control for screen readers, with move/resize actions.
                            accessibilityDescription?.let { contentDescription = it }
                            accessibilityState?.let { stateDescription = it }
                            if (accessibilityActions.isNotEmpty()) customActions = accessibilityActions
                        }
                ) {
                    localCanvasSize = size
                    onCanvasSizeChanged(size)

                    if (localCropRect == Rect.Zero && waitForInitialCropRect && initialCropRect != null) {
                        localCropRect = if (constrainCropToImageBounds && imageBounds != null) {
                            initialCropRect.constrainTo(cropLimits)
                        } else {
                            initialCropRect
                        }
                        onCropRectChanged(localCropRect)
                    } else if (localCropRect == Rect.Zero && !waitForInitialCropRect &&
                        (!constrainCropToImageBounds ||
                            (imageBounds != null && initialImageBounds != null))
                    ) {
                        val initialRect = if (constrainCropToImageBounds && imageBounds != null &&
                            initialImageBounds != null
                        ) {
                            initialCropRectForImage(initialImageBounds, isCircularCrop)
                                .constrainTo(imageBounds)
                        } else {
                            defaultCropRect(size, isCircularCrop)
                        }
                        // Start with the configured aspect ratio, if any.
                        localCropRect = lockedAspectRatio
                            ?.takeIf { !isCircularCrop }
                            ?.let { fitAspectRatio(initialRect, it) }
                            ?: initialRect
                        onCropRectChanged(localCropRect)
                    }

                    drawCropOverlay(
                        cropRect = localCropRect,
                        isCircularCrop = isCircularCrop,
                        canvasSize = size,
                        overlayAlpha = overlayAlpha,
                        gridAlpha = gridAlpha,
                        gridLines = if (isAdjusting && grid != CropGrid.NONE) STRAIGHTEN_GRID_LINES else 3,
                        activeHandle = localActiveHandle,
                        accentColor = accentColor,
                        handleColor = handleColor,
                        overlayColor = overlayColor
                    )
                }
            }
        }
    }
}

private fun initialCropRectForImage(imageBounds: Rect, isCircularCrop: Boolean): Rect {
    if (!isCircularCrop) return imageBounds

    val side = min(imageBounds.width, imageBounds.height)
    return Rect(
        left = imageBounds.center.x - side / 2f,
        top = imageBounds.center.y - side / 2f,
        right = imageBounds.center.x + side / 2f,
        bottom = imageBounds.center.y + side / 2f
    )
}

private fun defaultCropRect(canvasSize: Size, isCircularCrop: Boolean): Rect {
    val margin = 40f
    val availableWidth = canvasSize.width - margin * 2
    val availableHeight = canvasSize.height - margin * 2
    val rectSize = if (isCircularCrop) {
        val side = min(availableWidth, availableHeight) * 0.7f
        Size(side, side)
    } else {
        Size(availableWidth * 0.8f, availableHeight * 0.6f)
    }
    return Rect(
        left = canvasSize.width / 2f - rectSize.width / 2f,
        top = canvasSize.height / 2f - rectSize.height / 2f,
        right = canvasSize.width / 2f + rectSize.width / 2f,
        bottom = canvasSize.height / 2f + rectSize.height / 2f
    )
}

private fun circularCropRect(
    currentCropRect: Rect,
    resizedCropRect: Rect,
    activeHandle: CropHandle
): Rect {
    val centerX = currentCropRect.center.x
    val centerY = currentCropRect.center.y
    val deltaFromCenter = when (activeHandle) {
        CropHandle.TOP_LEFT, CropHandle.TOP_RIGHT,
        CropHandle.BOTTOM_LEFT, CropHandle.BOTTOM_RIGHT -> max(
            abs(resizedCropRect.left - resizedCropRect.center.x),
            abs(resizedCropRect.top - resizedCropRect.center.y)
        )
        CropHandle.TOP_CENTER, CropHandle.BOTTOM_CENTER -> resizedCropRect.height / 2f
        CropHandle.LEFT_CENTER, CropHandle.RIGHT_CENTER -> resizedCropRect.width / 2f
    }
    return Rect(
        left = centerX - deltaFromCenter,
        top = centerY - deltaFromCenter,
        right = centerX + deltaFromCenter,
        bottom = centerY + deltaFromCenter
    )
}

private fun DrawScope.drawCropOverlay(
    cropRect: Rect,
    isCircularCrop: Boolean,
    canvasSize: Size,
    overlayAlpha: Float,
    gridAlpha: Float,
    gridLines: Int,
    activeHandle: CropHandle?,
    accentColor: Color,
    handleColor: Color,
    overlayColor: Color
) {
    // Only the hole: a full-canvas rect plus the hole would union into the whole canvas.
    val overlayPath = Path().apply {
        if (isCircularCrop) {
            val radius = min(cropRect.width, cropRect.height) / 2f
            addOval(
                Rect(
                    cropRect.center.x - radius,
                    cropRect.center.y - radius,
                    cropRect.center.x + radius,
                    cropRect.center.y + radius
                )
            )
        } else {
            addRect(cropRect)
        }
    }

    // Extend the dimming over the touch margin so the image never shows undimmed at the edges.
    val margin = CropTouchMargin.toPx()
    clipPath(overlayPath, clipOp = ClipOp.Difference) {
        drawRect(
            color = overlayColor.copy(alpha = overlayAlpha),
            topLeft = Offset(-margin, -margin),
            size = Size(canvasSize.width + margin * 2, canvasSize.height + margin * 2)
        )
    }

    val borderWidth = 1.dp.toPx()
    if (isCircularCrop) {
        val radius = min(cropRect.width, cropRect.height) / 2f
        drawRect(
            color = handleColor.copy(alpha = gridAlpha * 0.6f),
            topLeft = cropRect.topLeft,
            size = cropRect.size,
            style = Stroke(width = borderWidth)
        )
        drawCircle(
            color = handleColor,
            radius = radius,
            center = cropRect.center,
            style = Stroke(width = borderWidth * 1.5f)
        )
    } else {
        drawGrid(cropRect, gridLines, handleColor.copy(alpha = gridAlpha), borderWidth * 0.75f)
        drawRect(
            color = handleColor.copy(alpha = 0.9f),
            topLeft = cropRect.topLeft,
            size = cropRect.size,
            style = Stroke(width = borderWidth)
        )
    }

    drawCropHandles(
        cropRect = cropRect,
        color = handleColor,
        activeColor = accentColor,
        activeHandle = activeHandle
    )
}

private fun DrawScope.drawGrid(cropRect: Rect, lines: Int, color: Color, strokeWidth: Float) {
    val cellWidth = cropRect.width / lines
    val cellHeight = cropRect.height / lines
    for (index in 1 until lines) {
        drawLine(
            color = color,
            start = Offset(cropRect.left + cellWidth * index, cropRect.top),
            end = Offset(cropRect.left + cellWidth * index, cropRect.bottom),
            strokeWidth = strokeWidth
        )
        drawLine(
            color = color,
            start = Offset(cropRect.left, cropRect.top + cellHeight * index),
            end = Offset(cropRect.right, cropRect.top + cellHeight * index),
            strokeWidth = strokeWidth
        )
    }
}
