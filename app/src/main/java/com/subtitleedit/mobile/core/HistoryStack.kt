package com.subtitleedit.mobile.core

/**
 * 撤销/重做 —— 对应 libse 的 HistoryList：采用整文档快照（深拷贝），
 * 与 Subtitle Edit 的“每次修改前压入快照”策略一致。
 */
class HistoryStack(private val maxEntries: Int = Subtitle.MAX_HISTORY) {

    private val undoStack = ArrayDeque<Subtitle>()
    private val redoStack = ArrayDeque<Subtitle>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** 在修改 subtitle 之前调用，压入修改前状态 */
    fun snapshotBeforeChange(subtitle: Subtitle) {
        undoStack.addLast(subtitle.copy())
        if (undoStack.size > maxEntries) undoStack.removeFirst()
        redoStack.clear()
    }

    fun undo(current: Subtitle): Subtitle? {
        val prev = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current.copy())
        return prev
    }

    /** 放弃最近一次快照（用于“预检查失败”的回滚，不进入 redo 栈） */
    fun rollback(): Subtitle? = undoStack.removeLastOrNull()

    fun redo(current: Subtitle): Subtitle? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current.copy())
        return next
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
