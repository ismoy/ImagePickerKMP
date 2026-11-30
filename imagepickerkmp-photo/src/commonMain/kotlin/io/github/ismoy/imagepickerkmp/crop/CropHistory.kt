package io.github.ismoy.imagepickerkmp.crop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/** Everything the user can change in the crop editor, for undo and redo. */
internal data class CropEditorSnapshot(
    val cropRect: Rect,
    val zoomLevel: Float,
    val panOffset: Offset,
    val quarterTurns: Int,
    val straightenAngle: Float,
    val flipHorizontal: Boolean,
    val isCircularCrop: Boolean,
    val aspectRatio: String
)

/**
 * Undo/redo history. Call [commit] when an edit is finished (end of a drag, a button press);
 * consecutive commits of the same state are ignored, and a new edit clears the redo list.
 */
internal class CropHistory(private val limit: Int = 50) {
    private val past = ArrayDeque<CropEditorSnapshot>()
    private val future = ArrayDeque<CropEditorSnapshot>()
    private var committed: CropEditorSnapshot? = null

    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    fun commit(current: CropEditorSnapshot) {
        if (current.cropRect == Rect.Zero) return
        val previous = committed
        if (previous == null) {
            committed = current
            return
        }
        if (previous == current) return
        past.addLast(previous)
        if (past.size > limit) past.removeFirst()
        future.clear()
        committed = current
        updateFlags()
    }

    /** Returns the state to restore, after committing any unfinished edit in [current]. */
    fun undo(current: CropEditorSnapshot): CropEditorSnapshot? {
        commit(current)
        val target = past.removeLastOrNull() ?: return null
        committed?.let { future.addLast(it) }
        committed = target
        updateFlags()
        return target
    }

    fun redo(current: CropEditorSnapshot): CropEditorSnapshot? {
        if (current != committed) return null
        val target = future.removeLastOrNull() ?: return null
        committed?.let { past.addLast(it) }
        committed = target
        updateFlags()
        return target
    }

    private fun updateFlags() {
        canUndo = past.isNotEmpty()
        canRedo = future.isNotEmpty()
    }
}
