package com.subtitleedit.mobile.core

import kotlin.math.ceil
import kotlin.math.max

/**
 * 字幕文本的排版尺寸估算（纯函数，可单元测试）。
 *
 * Compose 自己会做精确换行，这里只回答两个问题：
 *  1) 这条字幕在当前宽度下大概要几“视觉行”—— 用于判断列表行会不会被裁掉；
 *  2) 视频叠加字幕在当前画面高度下需要多高 / 用多大字号才能整条显示 —— 用于自动增高与自动适配。
 *
 * 宽度以 “em” 为容量单位：中日韩全角字符 ≈ 1em，拉丁/数字/标点 ≈ 0.55em。
 * 这是保守估计（宁可多算一行），所以不会出现“以为放得下结果被裁”的情况。
 */
object CueMetrics {

    /** 折叠模式下一行字幕最多显示的视觉行数 */
    const val COLLAPSED_LINES = 2

    /** 行高与字号的经验比值（Compose 默认字体约 1.2–1.35，取偏大值） */
    const val LINE_HEIGHT_FACTOR = 1.35f

    /** 估算一段文本的排版宽度（单位 em） */
    fun widthInEm(s: String): Double {
        var w = 0.0
        for (c in s) w += if (isWide(c)) 1.0 else 0.55
        return w
    }

    private fun isWide(c: Char): Boolean {
        val cp = c.code
        return cp in 0x1100..0x115F ||   // Hangul Jamo 初声
            cp in 0x2E80..0x303E ||      // CJK 部首 / 标点 / 假名
            cp in 0x3041..0x33FF ||      // 假名、CJK 兼容符号
            cp in 0x3400..0x4DBF ||      // CJK 扩展 A
            cp in 0x4E00..0x9FFF ||      // CJK 基本
            cp in 0xA000..0xA4CF ||      // Yi
            cp in 0xAC00..0xD7A3 ||      // Hangul 音节
            cp in 0xF900..0xFAFF ||      // CJK 兼容表意
            cp in 0xFE10..0xFE6F ||      // 竖排/兼容标点
            cp in 0xFF00..0xFF60 ||      // 全角 ASCII
            cp in 0xFFE0..0xFFE6
    }

    /**
     * 估算视觉行数。
     * @param capacityEm 一行能容纳的 em 数（= 可用宽度 / 字号）
     * 返回 0 表示这条字幕没有可见文本。
     */
    fun visualLineCount(text: String, capacityEm: Double): Int {
        val plain = TextFormatting.stripMarkup(text)
        if (plain.isBlank()) return 0
        if (capacityEm <= 0.0) return 1
        var lines = 0
        for (src in plain.split('\n')) {
            val w = widthInEm(src)
            lines += if (w <= 0.0) 1 else max(1, ceil(w / capacityEm).toInt())
        }
        return max(1, lines)
    }

    /** 列表/叠加通用：给定可用宽度(dp) 与字号(sp)，估算需要几个视觉行 */
    fun estimatedLines(text: String, availableWidthDp: Float, fontSp: Float): Int {
        if (fontSp <= 0f || availableWidthDp <= 0f) return 1
        return visualLineCount(text, (availableWidthDp / fontSp).toDouble())
    }

    /** 按 maxLines 折叠时会不会被裁掉（决定要不要给这一行“展开全文”） */
    fun isClipped(text: String, availableWidthDp: Float, fontSp: Float, maxLines: Int): Boolean =
        estimatedLines(text, availableWidthDp, fontSp) > maxLines

    /** 纯文本里有几个非空换行段（1 = 单行字幕） */
    fun sourceLineCount(text: String): Int =
        TextFormatting.stripMarkup(text).split('\n').count { it.isNotBlank() }

    /**
     * 单行字幕（只有一个换行段）在折叠高度下放不下了 —— 这时不折叠、不省略，
     * 直接让这一行自动增高直到整条字幕可见。多行字幕仍走“展开全文”开关。
     */
    fun shouldAutoGrowSingleLine(
        text: String,
        availableWidthDp: Float,
        fontSp: Float,
        collapsedLines: Int = COLLAPSED_LINES
    ): Boolean {
        if (sourceLineCount(text) > 1) return false
        return isClipped(text, availableWidthDp, fontSp, collapsedLines)
    }

    /** 在当前可用高度下完整显示这条字幕需要的高度（dp） */
    fun neededHeightDp(text: String, fontSp: Float, availableWidthDp: Float): Int {
        if (fontSp <= 0f) return 0
        val lines = visualLineCount(text, (availableWidthDp / fontSp).toDouble())
        return ceil(lines * LINE_HEIGHT_FACTOR * fontSp).toInt()
    }

    /**
     * 视频叠加字幕的自动适配字号：优先用期望字号，
     * 放不下就逐级缩小（最多缩到 minFactor 倍），保证整条字幕（包括不换行的超长单行字幕）
     * 都能落在画面里，而不是被上/下沿裁掉。
     */
    fun fitOverlayFontSp(
        desiredSp: Float,
        availableWidthDp: Float,
        availableHeightDp: Float,
        text: String,
        minFactor: Float = 0.45f
    ): Float {
        if (desiredSp <= 0f || availableWidthDp <= 0f || availableHeightDp <= 0f) return desiredSp
        val floor = desiredSp * minFactor
        var sp = desiredSp
        while (sp > floor) {
            if (neededHeightDp(text, sp, availableWidthDp) <= availableHeightDp) return sp
            sp *= 0.95f
        }
        return floor
    }
}
