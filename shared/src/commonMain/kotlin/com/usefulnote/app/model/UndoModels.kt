package com.usefulnote.app.model

/**
 * Snapshot-based reversible page edit action for fast, reliable ↩ / ↪ Undo/Redo.
 */
data class PageSnapshot(
    val pageIndex: Int,
    val strokes: List<Stroke>,
    val images: List<PastedImage>,
    val textBoxes: List<TextBoxItem> = emptyList(),
    val maskTapes: List<MaskTapeItem> = emptyList(),
    val description: String = ""
)

class UndoHistory(private val maxHistory: Int = 60) {
    private val undoStack = ArrayDeque<PageSnapshot>()
    private val redoStack = ArrayDeque<PageSnapshot>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun recordBeforeChange(snapshot: PageSnapshot) {
        undoStack.addLast(snapshot)
        while (undoStack.size > maxHistory) {
            undoStack.removeFirst()
        }
        redoStack.clear()
    }

    fun undo(currentSnapshot: PageSnapshot): PageSnapshot? {
        if (undoStack.isEmpty()) return null
        val previous = undoStack.removeLast()
        redoStack.addLast(currentSnapshot)
        return previous
    }

    fun redo(currentSnapshot: PageSnapshot): PageSnapshot? {
        if (redoStack.isEmpty()) return null
        val next = redoStack.removeLast()
        undoStack.addLast(currentSnapshot)
        return next
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
