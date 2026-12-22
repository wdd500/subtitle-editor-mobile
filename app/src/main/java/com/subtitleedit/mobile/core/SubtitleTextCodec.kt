package com.subtitleedit.mobile.core

import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * 文本编码自动识别 —— 对应 Subtitle Edit 打开文件时的编码探测：
 * BOM → UTF-8 严格解码 → GB18030 兜底（常见中文字幕旧编码）。
 */
object SubtitleTextCodec {

    data class Decoded(val text: String, val charsetName: String)

    fun decode(bytes: ByteArray): Decoded {
        // BOM 检测
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return Decoded(String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8), "utf-8-bom")
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return Decoded(String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE), "utf-16le")
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return Decoded(String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE), "utf-16be")
        }
        // 严格 UTF-8
        try {
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            return Decoded(decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString(), "utf-8")
        } catch (_: CharacterCodingException) {
            // fall through
        }
        // GB18030（兼容 GBK/GB2312/Big5 常见误标场景由系统映射尽力处理）
        val gb = runCatching { Charset.forName("GB18030") }.getOrNull()
        if (gb != null) {
            return Decoded(String(bytes, gb), "gb18030")
        }
        return Decoded(String(bytes, StandardCharsets.ISO_8859_1), "windows-1252")
    }

    /** 保存统一使用 UTF-8（无 BOM），与 Subtitle Edit 现代默认一致 */
    fun encode(text: String): ByteArray = text.toByteArray(StandardCharsets.UTF_8)
}
