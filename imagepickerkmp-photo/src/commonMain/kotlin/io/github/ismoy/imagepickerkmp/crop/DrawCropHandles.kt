package io.github.ismoy.imagepickerkmp.crop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import kotlin.math.min

/**
 * Draws L-shaped corner handles and short bars at the middle of each edge.
 * The handle being dragged is drawn in [activeColor].
 */
internal fun DrawScope.drawCropHandles(
    cropRect: Rect,
    color: Color = Color.White,
    activeColor: Color = Color.White,
    activeHandle: CropHandle? = null
) {
    val strokeWidth = 3.dp.toPx()
    val cornerLength = min(22.dp.toPx(), min(cropRect.width, cropRect.height) / 3f)
    val edgeLength = min(26.dp.toPx(), min(cropRect.width, cropRect.height) / 4f)
    // Keep the stroke centered on the crop border so it hugs the outside edge.
    val inset = strokeWidth / 2f - 1.dp.toPx()

    fun handleColor(handle: CropHandle) = if (handle == activeHandle) activeColor else color

    fun corner(handle: CropHandle, corner: Offset, horizontal: Float, vertical: Float) {
        val start = Offset(corner.x - horizontal * inset, corner.y - vertical * inset)
        drawLine(
            color = handleColor(handle),
            start = start,
            end = Offset(start.x + horizontal * cornerLength, start.y),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Square
        )
        drawLine(
            color = handleColor(handle),
            start = start,
            end = Offset(start.x, start.y + vertical * cornerLength),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Square
        )
    }

    fun edge(handle: CropHandle, center: Offset, horizontal: Boolean) {
        val half = edgeLength / 2f
        drawLine(
            color = handleColor(handle),
            start = if (horizontal) Offset(center.x - half, center.y) else Offset(center.x, center.y - half),
            end = if (horizontal) Offset(center.x + half, center.y) else Offset(center.x, center.y + half),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }

    corner(CropHandle.TOP_LEFT, cropRect.topLeft, horizontal = 1f, vertical = 1f)
    corner(CropHandle.TOP_RIGHT, cropRect.topRight, horizontal = -1f, vertical = 1f)
    corner(CropHandle.BOTTOM_LEFT, cropRect.bottomLeft, horizontal = 1f, vertical = -1f)
    corner(CropHandle.BOTTOM_RIGHT, cropRect.bottomRight, horizontal = -1f, vertical = -1f)

    edge(CropHandle.TOP_CENTER, Offset(cropRect.centerX, cropRect.top - inset), horizontal = true)
    edge(CropHandle.BOTTOM_CENTER, Offset(cropRect.centerX, cropRect.bottom + inset), horizontal = true)
    edge(CropHandle.LEFT_CENTER, Offset(cropRect.left - inset, cropRect.centerY), horizontal = false)
    edge(CropHandle.RIGHT_CENTER, Offset(cropRect.right + inset, cropRect.centerY), horizontal = false)
}
