package com.subtitleedit.mobile.core

/**
 * 字幕格式接口 —— 对应 libse 中的 SubtitleFormat 抽象类，
 * 提供读取(parse)与保存(generate)两个方向，另附格式注册表。
 */
interface SubtitleFormat {
    val name: String
    val extensions: List<String>

    /** 解析文本到 sub.paragraphs；成功返回 true */
    fun parse(text: String, sub: Subtitle): Boolean

    /** 由 sub 生成文件文本 */
    fun generate(sub: Subtitle): String
}

/** 格式注册表与自动识别 —— 对应 Subtitle Edit 的“打开时按扩展名+内容嗅探” */
object SubtitleFormats {

    val srt = SrtFormat
    val vtt = WebVttFormat
    val ass = AssFormat
    val subViewer = SubViewerFormat

    val all: List<SubtitleFormat> = listOf(srt, vtt, ass, subViewer)

    fun byName(name: String): SubtitleFormat =
        all.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: srt

    /** 根据扩展名 + 内容开头嗅探格式 */
    fun detect(fileName: String, text: String): SubtitleFormat {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        all.firstOrNull { f -> f.extensions.any { it == ext } }?.let { return it }
        val head = text.removePrefix("\uFEFF").take(400)
        return when {
            head.contains("WEBVTT", ignoreCase = true) -> vtt
            head.contains("[Script Info]", ignoreCase = true) ||
                    head.contains("Dialogue:", ignoreCase = true) ||
                    head.contains("[V4+ Styles]", ignoreCase = true) -> ass
            head.contains("[IN]", ignoreCase = true) -> subViewer
            else -> srt
        }
    }
}
