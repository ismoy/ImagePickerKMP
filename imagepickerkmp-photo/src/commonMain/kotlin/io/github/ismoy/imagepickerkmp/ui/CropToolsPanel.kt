package io.github.ismoy.imagepickerkmp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ismoy.imagepickerkmp.config.CropConfig
import io.github.ismoy.imagepickerkmp.config.CropTools
import io.github.ismoy.imagepickerkmp.crop.ASPECT_RATIO_FREE
import io.github.ismoy.imagepickerkmp.crop.ASPECT_RATIO_ORIGINAL
import io.github.ismoy.imagepickerkmp.crop.aspectRatioValue
import io.github.ismoy.imagepickerkmp.ui.icons.Circle
import io.github.ismoy.imagepickerkmp.ui.icons.Crop
import io.github.ismoy.imagepickerkmp.ui.icons.Flip
import io.github.ismoy.imagepickerkmp.ui.icons.Redo
import io.github.ismoy.imagepickerkmp.ui.icons.Undo
import io.github.ismoy.imagepickerkmp.ui.icons.RestartAlt
import io.github.ismoy.imagepickerkmp.ui.icons.Rotate90DegreesCcw
import io.github.ismoy.imagepickerkmp.ui.icons.ZoomIn
import io.github.ismoy.imagepickerkmp.ui.icons.ZoomOut
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val MAX_STRAIGHTEN_DEGREES = 45f
private const val STRAIGHTEN_SNAP_DEGREES = 0.75f

@Composable
internal fun CropToolsPanel(
    cropConfig: CropConfig,
    tools: CropTools,
    isCircularCrop: Boolean,
    aspectRatio: String,
    aspectRatioPresets: List<String>,
    isAspectRatioSelectable: Boolean,
    originalAspectRatio: Float?,
    zoomLevel: Float,
    minZoom: Float,
    maxZoom: Float,
    straightenAngle: Float,
    canReset: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onToggleCropShape: (Boolean) -> Unit,
    onAspectRatioChange: (String) -> Unit,
    onZoomChange: (Float) -> Unit,
    onZoomChangeFinished: () -> Unit,
    onStraightenChange: (Float) -> Unit,
    onStraighteningChange: (Boolean) -> Unit,
    onRotateLeft: () -> Unit,
    onFlip: () -> Unit,
    onReset: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit
) {
    val strings = LocalCropStrings.current
    val palette = LocalCropPalette.current
    val accent = palette.accent
    val showBothShapes = cropConfig.circularCrop && cropConfig.squareCrop
    val showRectangle = showBothShapes || cropConfig.squareCrop
    val showCircle = showBothShapes || cropConfig.circularCrop
    val showShapeToggle = tools.shape && showRectangle && showCircle
    val showToolRow = showShapeToggle || tools.undoRedo || tools.rotate || tools.flip || tools.reset
    val showAspectRatios = tools.aspectRatio && showRectangle && isAspectRatioSelectable
    if (!tools.straighten && !tools.zoom && !showAspectRatios && !showToolRow) {
        // Nothing to show: only keep clear of the system navigation bar.
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.panel)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(top = 14.dp, bottom = 10.dp)
    ) {
        if (tools.straighten) {
            StraightenSection(
                angle = straightenAngle,
                accent = accent,
                onAngleChange = onStraightenChange,
                onActiveChange = onStraighteningChange
            )
        }

        if (tools.zoom) {
            ZoomRow(
                zoomLevel = zoomLevel,
                minZoom = minZoom,
                maxZoom = maxZoom,
                accent = accent,
                onZoomChange = onZoomChange,
                onZoomChangeFinished = onZoomChangeFinished
            )
        }

        if (showAspectRatios) {
            AspectRatioRow(
                presets = aspectRatioPresets,
                selected = aspectRatio,
                originalAspectRatio = originalAspectRatio,
                enabled = !isCircularCrop,
                accent = accent,
                onSelect = onAspectRatioChange
            )
        }

        if (showToolRow) Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showShapeToggle) {
                ShapeToggle(isCircularCrop = isCircularCrop, accent = accent, onToggle = onToggleCropShape)
            }
            Spacer(modifier = Modifier.weight(1f))
            if (tools.undoRedo) ToolButton(
                icon = Icons.AutoMirrored.Filled.Undo,
                description = strings.undoDescription,
                enabled = canUndo,
                onClick = onUndo
            )
            if (tools.undoRedo) ToolButton(
                icon = Icons.AutoMirrored.Filled.Redo,
                description = strings.redoDescription,
                enabled = canRedo,
                onClick = onRedo
            )
            if (tools.rotate) ToolButton(
                icon = Icons.Filled.Rotate90DegreesCcw,
                description = strings.rotateLeftDescription,
                onClick = onRotateLeft
            )
            if (tools.flip) ToolButton(
                icon = Icons.Filled.Flip,
                description = strings.flipDescription,
                onClick = onFlip
            )
            if (tools.reset) ToolButton(
                icon = Icons.Filled.RestartAlt,
                description = strings.resetDescription,
                enabled = canReset,
                onClick = onReset
            )
        }
    }
}

@Composable
private fun StraightenSection(
    angle: Float,
    accent: Color,
    onAngleChange: (Float) -> Unit,
    onActiveChange: (Boolean) -> Unit
) {
    val strings = LocalCropStrings.current
    val palette = LocalCropPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = strings.rotationLabel,
            color = palette.contentMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.4.sp
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = formatDegrees(angle),
            color = if (angle == 0f) palette.content else accent,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(enabled = angle != 0f) { onAngleChange(0f) }
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
    StraightenRuler(
        angle = angle,
        accent = accent,
        onAngleChange = onAngleChange,
        onActiveChange = onActiveChange,
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .padding(horizontal = 12.dp)
            .semantics {
                // An adjustable control for screen readers: swipe up/down or set a value.
                contentDescription = strings.rotationLabel
                stateDescription = formatDegrees(angle)
                progressBarRangeInfo = ProgressBarRangeInfo(angle, -MAX_STRAIGHTEN_DEGREES..MAX_STRAIGHTEN_DEGREES)
                setProgress { value ->
                    onAngleChange(value.coerceIn(-MAX_STRAIGHTEN_DEGREES, MAX_STRAIGHTEN_DEGREES))
                    true
                }
            }
    )
}

/**
 * Horizontal ruler for fine rotation between -45° and 45°. Dragging moves the scale under the
 * fixed center marker, it snaps to 0° with a haptic tick, and a double tap resets it.
 */
@Composable
private fun StraightenRuler(
    angle: Float,
    accent: Color,
    onAngleChange: (Float) -> Unit,
    onActiveChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalCropPalette.current
    val haptic = LocalHapticFeedback.current
    val currentAngle by rememberUpdatedState(angle)
    val currentOnAngleChange by rememberUpdatedState(onAngleChange)
    val currentOnActiveChange by rememberUpdatedState(onActiveChange)
    var rawAngle by remember { mutableFloatStateOf(angle) }

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                val pixelsPerDegree = 7.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = {
                        rawAngle = currentAngle
                        currentOnActiveChange(true)
                    },
                    onDragEnd = { currentOnActiveChange(false) },
                    onDragCancel = { currentOnActiveChange(false) },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        rawAngle = (rawAngle - dragAmount / pixelsPerDegree)
                            .coerceIn(-MAX_STRAIGHTEN_DEGREES, MAX_STRAIGHTEN_DEGREES)
                        val snapped = if (abs(rawAngle) < STRAIGHTEN_SNAP_DEGREES) 0f else rawAngle
                        if (snapped == 0f && currentAngle != 0f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        currentOnAngleChange(snapped)
                    }
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { currentOnAngleChange(0f) })
            }
    ) {
        val pixelsPerDegree = 7.dp.toPx()
        val centerX = size.width / 2f
        val baseline = size.height * 0.72f
        val tickWidth = 1.5.dp.toPx()

        for (degree in -MAX_STRAIGHTEN_DEGREES.toInt()..MAX_STRAIGHTEN_DEGREES.toInt()) {
            val x = centerX + (degree - angle) * pixelsPerDegree
            if (x < 0f || x > size.width) continue
            val fade = 1f - (abs(x - centerX) / centerX).coerceIn(0f, 1f) * 0.85f
            val tickHeight = when {
                degree == 0 -> 18.dp.toPx()
                degree % 15 == 0 -> 14.dp.toPx()
                degree % 5 == 0 -> 10.dp.toPx()
                else -> 6.dp.toPx()
            }
            drawLine(
                color = palette.content.copy(alpha = (if (degree % 5 == 0) 0.85f else 0.45f) * fade),
                start = Offset(x, baseline),
                end = Offset(x, baseline - tickHeight),
                strokeWidth = tickWidth,
                cap = StrokeCap.Round
            )
            if (degree == 0) {
                drawCircle(
                    color = palette.content.copy(alpha = fade),
                    radius = 2.dp.toPx(),
                    center = Offset(x, baseline + 6.dp.toPx())
                )
            }
        }

        val markerTop = baseline - 24.dp.toPx()
        drawLine(
            color = accent,
            start = Offset(centerX, markerTop),
            end = Offset(centerX, baseline + 2.dp.toPx()),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round
        )
        val pointer = Path().apply {
            moveTo(centerX - 5.dp.toPx(), markerTop - 4.dp.toPx())
            lineTo(centerX + 5.dp.toPx(), markerTop - 4.dp.toPx())
            lineTo(centerX, markerTop + 2.dp.toPx())
            close()
        }
        drawPath(pointer, color = accent)
    }
}

@Composable
private fun ZoomRow(
    zoomLevel: Float,
    minZoom: Float,
    maxZoom: Float,
    accent: Color,
    onZoomChange: (Float) -> Unit,
    onZoomChangeFinished: () -> Unit
) {
    val strings = LocalCropStrings.current
    val palette = LocalCropPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.ZoomOut,
            contentDescription = null,
            tint = palette.contentMuted,
            modifier = Modifier.size(18.dp)
        )
        Slider(
            value = zoomLevel,
            onValueChange = onZoomChange,
            onValueChangeFinished = onZoomChangeFinished,
            valueRange = minZoom..maxZoom,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
                .semantics { contentDescription = strings.zoomLabel },
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = palette.outline,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent
            )
        )
        Icon(
            imageVector = Icons.Filled.ZoomIn,
            contentDescription = null,
            tint = palette.contentMuted,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = formatZoom(zoomLevel),
            color = palette.content,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .width(44.dp)
                .padding(start = 8.dp)
        )
    }
}

@Composable
private fun AspectRatioRow(
    presets: List<String>,
    selected: String,
    originalAspectRatio: Float?,
    enabled: Boolean,
    accent: Color,
    onSelect: (String) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.4f),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(presets) { key ->
            AspectRatioChip(
                key = key,
                isSelected = enabled && key == selected,
                ratio = aspectRatioValue(key, originalAspectRatio),
                enabled = enabled,
                accent = accent,
                onClick = { onSelect(key) }
            )
        }
    }
}

@Composable
private fun AspectRatioChip(
    key: String,
    isSelected: Boolean,
    ratio: Float?,
    enabled: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val strings = LocalCropStrings.current
    val palette = LocalCropPalette.current
    val label = when (key) {
        ASPECT_RATIO_FREE -> strings.aspectRatioFree
        ASPECT_RATIO_ORIGINAL -> strings.aspectRatioOriginal
        else -> key
    }
    val contentColor = if (isSelected) accent else palette.content

    Row(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) accent.copy(alpha = 0.14f) else Color.Transparent)
            .border(
                BorderStroke(1.dp, if (isSelected) accent else palette.outline),
                RoundedCornerShape(10.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { this.selected = isSelected }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AspectRatioGlyph(ratio = ratio, isFree = key == ASPECT_RATIO_FREE, color = contentColor)
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = label,
            color = contentColor,
            fontSize = 12.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

/** Small outline that previews the shape of an aspect ratio; dashed corners mean free. */
@Composable
private fun AspectRatioGlyph(ratio: Float?, isFree: Boolean, color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val stroke = 1.5.dp.toPx()
        val glyphRatio = ratio ?: 1f
        val glyphSize = if (glyphRatio >= 1f) {
            Size(size.width, size.width / glyphRatio)
        } else {
            Size(size.height * glyphRatio, size.height)
        }
        val topLeft = Offset((size.width - glyphSize.width) / 2f, (size.height - glyphSize.height) / 2f)
        drawRoundRect(
            color = color,
            topLeft = topLeft,
            size = glyphSize,
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
            style = Stroke(
                width = stroke,
                pathEffect = if (isFree) PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())) else null
            )
        )
    }
}

@Composable
private fun ShapeToggle(isCircularCrop: Boolean, accent: Color, onToggle: (Boolean) -> Unit) {
    val strings = LocalCropStrings.current
    val palette = LocalCropPalette.current
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(palette.subtleFill)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ShapeOption(
            icon = Icons.Filled.Crop,
            description = strings.rectangularDescription,
            isSelected = !isCircularCrop,
            accent = accent,
            onClick = { onToggle(false) }
        )
        ShapeOption(
            icon = Icons.Outlined.Circle,
            description = strings.circularDescription,
            isSelected = isCircularCrop,
            accent = accent,
            onClick = { onToggle(true) }
        )
    }
}

@Composable
private fun ShapeOption(
    icon: ImageVector,
    description: String,
    isSelected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val palette = LocalCropPalette.current
    Box(
        modifier = Modifier
            .size(width = 44.dp, height = 34.dp)
            .clip(CircleShape)
            .background(if (isSelected) accent else Color.Transparent)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = description
                selected = isSelected
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isSelected) palette.onAccent else palette.content,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ToolButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    val palette = LocalCropPalette.current
    IconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = palette.content,
            disabledContentColor = palette.contentDisabled
        )
    ) {
        Icon(imageVector = icon, contentDescription = description, modifier = Modifier.size(22.dp))
    }
}

private fun formatDegrees(angle: Float): String {
    val tenths = (angle * 10f).roundToInt()
    if (tenths == 0) return "0°"
    val sign = if (tenths < 0) "−" else ""
    val absolute = abs(tenths)
    val decimal = absolute % 10
    return if (decimal == 0) "$sign${absolute / 10}°" else "$sign${absolute / 10}.$decimal°"
}

private fun formatZoom(zoom: Float): String {
    val tenths = (zoom * 10f).roundToInt()
    return "${tenths / 10}.${tenths % 10}×"
}
