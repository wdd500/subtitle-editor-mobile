package com.subtitleedit.mobile.core

import kotlin.math.roundToLong

/**
 * 字幕编辑操作 —— 对应 Subtitle Edit 主界面的右键菜单/工具栏命令：
 * 插入、删除、复制、合并、拆分、平移时间、调整时长、大小写、查找替换。
 * 全部为对 Subtitle 的原地修改，纯 Kotlin，可单元测试。
 */
object EditOps {

    /** 在 index 之后插入空行（index = -1 表示插到最前） */
    fun insertEmptyAfter(sub: Subtitle, index: Int, fps: Double = 25.0): Int {
        val p = sub.paragraphs.getOrNull(index)
        val newPara = if (p != null) {
            val dur = p.durationTotalMilliseconds
            Paragraph(0,
                TimeCode.fromTotalMillis(p.endTime.totalMilliseconds + 1),
                TimeCode.fromTotalMillis(p.endTime.totalMilliseconds + 1 + dur),
                ""
            )
        } else {
            Paragraph(0, TimeCode.ZERO, TimeCode.fromTotalMillis((1000.0 / fps * 45).roundToLong()), "")
        }
        sub.paragraphs.add(index + 1, newPara)
        sub.renumber()
        return index + 1
    }

    fun appendEmpty(sub: Subtitle, fps: Double = 25.0): Int =
        insertEmptyAfter(sub, sub.paragraphs.size - 1, fps)

    fun delete(sub: Subtitle, index: Int) {
        if (index in sub.paragraphs.indices) {
            sub.paragraphs.removeAt(index)
            sub.renumber()
        }
    }

    fun duplicate(sub: Subtitle, index: Int): Int {
        val p = sub.paragraphs.getOrNull(index) ?: return index
        val copy = p.copy()
        // 复制行整体后移原时长，避免与原行完全重叠
        copy.startTime = TimeCode.fromTotalMillis(p.startTime.totalMilliseconds + p.durationTotalMilliseconds)
        copy.endTime = TimeCode.fromTotalMillis(p.endTime.totalMilliseconds + p.durationTotalMilliseconds)
        sub.paragraphs.add(index + 1, copy)
        sub.renumber()
        return index + 1
    }

    /** 与下一条合并 —— 对应 SE “Merge with next”：时间取并集，文本以换行连接 */
    fun mergeWithNext(sub: Subtitle, index: Int): Boolean {
        if (index < 0 || index + 1 >= sub.paragraphs.size) return false
        val a = sub.paragraphs[index]
        val b = sub.paragraphs[index + 1]
        a.endTime = TimeCode.fromTotalMillis(maxOf(a.endTime.totalMilliseconds, b.endTime.totalMilliseconds))
        a.text = a.text.trimEnd() + "\n" + b.text.trimStart()
        sub.paragraphs.removeAt(index + 1)
        sub.renumber()
        return true
    }

    fun mergeWithPrevious(sub: Subtitle, index: Int): Boolean {
        if (index <= 0 || index >= sub.paragraphs.size) return false
        return mergeWithNext(sub, index - 1)
    }

    /**
     * 从光标处拆分当前行 —— 对应 SE “Split line at cursor position”：
     * 文本按光标拆两段，时间按字符数比例分割（SE 同款算法）。
     * 返回拆出的第二条的索引，-1 表示失败。
     */
    fun splitAtCaret(sub: Subtitle, index: Int, caret: Int): Int {
        val p = sub.paragraphs.getOrNull(index) ?: return -1
        if (caret <= 0 || caret >= p.text.length) return -1
        val first = p.text.substring(0, caret).trimEnd()
        val second = p.text.substring(caret).trimStart()
        if (first.isEmpty() || second.isEmpty()) return -1
        val durMs = p.durationTotalMilliseconds
        val ratio = first.length.toDouble() / p.text.length.coerceAtLeast(1)
        val offsetMs = (durMs * ratio).roundToLong()
            .coerceIn(1, (durMs - 1).coerceAtLeast(1))
        val secondPara = Paragraph(
            0,
            TimeCode.fromTotalMillis(p.startTime.totalMilliseconds + offsetMs),
            p.endTime.copy(),
            second
        )
        p.endTime = TimeCode.fromTotalMillis(p.startTime.totalMilliseconds + offsetMs - 1)
        p.text = first
        sub.paragraphs.add(index + 1, secondPara)
        sub.renumber()
        return index + 1
    }

    /** 平移 index 及之后的全部字幕（对应 SE “Shift times from selected line and forward”） */
    fun shiftTimesFrom(sub: Subtitle, fromIndex: Int, deltaMs: Long) {
        for (i in fromIndex until sub.paragraphs.size) {
            val p = sub.paragraphs[i]
            p.startTime = TimeCode.fromTotalMillis(p.startTime.totalMilliseconds + deltaMs)
            p.endTime = TimeCode.fromTotalMillis(p.endTime.totalMilliseconds + deltaMs)
        }
        sub.sortAndFix()
    }

    fun shiftAll(sub: Subtitle, deltaMs: Long) = shiftTimesFrom(sub, 0, deltaMs)

    /** 只调整结束时间（对应 SE 编辑框的“时长”字段） */
    fun setDuration(sub: Subtitle, index: Int, durationMs: Long) {
        val p = sub.paragraphs.getOrNull(index) ?: return
        p.endTime = TimeCode.fromTotalMillis(p.startTime.totalMilliseconds + durationMs.coerceAtLeast(1))
    }

    fun adjustDuration(sub: Subtitle, index: Int, deltaMs: Long) {
        val p = sub.paragraphs.getOrNull(index) ?: return
        setDuration(sub, index, p.durationTotalMilliseconds + deltaMs)
    }

    fun applyCasingAll(sub: Subtitle, mode: TextFormatting.CasingMode) {
        sub.paragraphs.forEach { it.text = TextFormatting.changeCasing(it.text, mode) }
    }

    /** 查找：从 fromIndex 开始（含），大小写不敏感；返回命中的行索引或 -1 */
    fun findNext(sub: Subtitle, query: String, fromIndex: Int, matchCase: Boolean = false): Int {
        if (query.isEmpty()) return -1
        for (i in fromIndex.coerceIn(0, sub.paragraphs.size) until sub.paragraphs.size) {
            val t = sub.paragraphs[i].text
            if (t.contains(query, ignoreCase = !matchCase)) return i
        }
        return -1
    }

    /** 替换当前行中的一处匹配，返回替换次数（0 或 1） */
    fun replaceOne(sub: Subtitle, index: Int, query: String, replacement: String, matchCase: Boolean = false): Int {
        val p = sub.paragraphs.getOrNull(index) ?: return 0
        val regex = if (matchCase) Regex(Regex.escape(query)) else Regex(Regex.escape(query), RegexOption.IGNORE_CASE)
        if (!regex.containsMatchIn(p.text)) return 0
        p.text = regex.replaceFirst(p.text, java.util.regex.Matcher.quoteReplacement(replacement))
        return 1
    }

    /** 全局替换，返回替换总数 */
    fun replaceAll(sub: Subtitle, query: String, replacement: String, matchCase: Boolean = false): Int {
        if (query.isEmpty()) return 0
        var total = 0
        val regex = if (matchCase) Regex(Regex.escape(query)) else Regex(Regex.escape(query), RegexOption.IGNORE_CASE)
        for (p in sub.paragraphs) {
            val count = regex.findAll(p.text).count()
            if (count > 0) {
                p.text = regex.replace(p.text, java.util.regex.Matcher.quoteReplacement(replacement))
                total += count
            }
        }
        return total
    }
}
