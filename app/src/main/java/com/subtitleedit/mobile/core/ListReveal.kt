package com.subtitleedit.mobile.core

/** 一行字幕在列表视口中的几何信息：行号、相对视口顶部的偏移、行高（均为像素） */
data class RowGeom(val index: Int, val offset: Int, val size: Int)

/**
 * 纯函数层：把“让某一行字幕滚动到可见”这件事与 Compose 解耦，方便单元测试。
 *
 * 约定（与 LazyListState.animateScrollToItem 一致）：
 * scrollOffset 为负时，该行顶部位于视口顶部下方 |scrollOffset| 像素处。
 *
 * 超长字幕会把行撑得比视口还高，这种行无法“完整可见”，按贴顶处理即可。
 */
object ListReveal {

    /**
     * 该行是否已经足够可见：
     * - 普通行：完整落在视口 [0, viewportPx] 内（半遮半露算不可见）；
     * - 比视口还高的行：只要它铺满整个视口就算可见（避免每帧继续滚动造成抖动）。
     */
    fun isFullyVisible(rows: List<RowGeom>, index: Int, viewportPx: Int): Boolean {
        val r = rows.firstOrNull { it.index == index } ?: return false
        if (viewportPx <= 0) return false
        return if (r.size > viewportPx) {
            r.offset <= 0 && r.offset + r.size >= viewportPx
        } else {
            r.offset >= 0 && r.offset + r.size <= viewportPx
        }
    }

    /**
     * 需要滚动时返回 (行号, 滚动偏移)，让目标行落在视口中部附近；
     * 已经足够可见、或参数非法时返回 null（表示不用动）。
     */
    fun reveal(rows: List<RowGeom>, index: Int, viewportPx: Int): Pair<Int, Int>? {
        if (index < 0 || viewportPx <= 0) return null
        if (isFullyVisible(rows, index, viewportPx)) return null
        val target = rows.firstOrNull { it.index == index }
        if (target != null && target.size > viewportPx) return index to 0
        val sizes = rows.map { it.size }.filter { it > 0 }
        val avgRowHeight = if (sizes.isEmpty()) 0 else sizes.sum() / sizes.size
        val slack = if (avgRowHeight > 0) {
            ((viewportPx - avgRowHeight) / 2).coerceAtLeast(0)
        } else {
            viewportPx / 3
        }
        return index to -slack
    }
}
