package com.subtitleedit.mobile.ui

import androidx.compose.foundation.lazy.LazyListState
import com.subtitleedit.mobile.core.ListReveal
import com.subtitleedit.mobile.core.RowGeom

/**
 * 把 core 层 ListReveal 的计算接到 Compose 列表上：
 * 目标行已经完整可见就什么都不做；否则平滑滚动，让它落在视口中部附近
 * （比视口还高的超长字幕行则贴顶显示）。
 */
suspend fun revealCueRow(listState: LazyListState, index: Int) {
    if (index < 0) return
    val info = listState.layoutInfo
    val viewport = info.viewportEndOffset - info.viewportStartOffset
    if (viewport <= 0) {
        // 列表尚未测量出高度（首帧之前），只能退化为顶部对齐
        listState.animateScrollToItem(index)
        return
    }
    val rows = info.visibleItemsInfo.map {
        RowGeom(it.index, it.offset - info.viewportStartOffset, it.size)
    }
    val jump = ListReveal.reveal(rows, index, viewport) ?: return
    listState.animateScrollToItem(jump.first, jump.second)
}
