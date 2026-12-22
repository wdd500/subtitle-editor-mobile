package com.subtitleedit.mobile.core

/**
 * 字幕 ↔ 媒体（视频/音频）“同名配对”规则（纯函数，可单元测试）。
 *
 * 规则与桌面版 Subtitle Edit 一致：打开字幕时若同目录有同名视频/音频就一起打开，
 * 打开媒体时若同目录有同名字幕也一起打开。名字比较忽略扩展名与大小写，
 * 并且允许媒体带有常见的附加后缀（如 "movie.cd1"、"movie.1080p"、"movie[字幕组]"）。
 */
object CompanionMedia {

    /** 可直接播放/识别的媒体扩展名 */
    val mediaExtensions = listOf(
        "mp4", "mkv", "mov", "avi", "webm", "ts", "m2ts", "flv", "wmv", "mpg", "mpeg", "m4v", "3gp",
        "mp3", "m4a", "aac", "flac", "wav", "opus", "ogg", "oga", "wma", "ac3", "ape"
    )

    /** 字幕扩展名（与 SubtitleFormats 保持一致，额外收 .ssa） */
    val subtitleExtensions = (SubtitleFormats.all.flatMap { f -> f.extensions } + "ssa").distinct()

    /** 去掉扩展名，得到用于配对的基名 */
    fun baseName(fileName: String): String = fileName.substringBeforeLast('.', fileName).trim()

    /** 扩展名（小写，不含点） */
    fun extension(fileName: String): String =
        if (fileName.contains('.')) fileName.substringAfterLast('.').lowercase() else ""

    /**
     * 媒体基名是否与该文件基名配对。
     * 允许媒体名在字幕名之后带分隔符跟修饰词："movie" ↔ "movie.1080p" / "movie[grp]"。
     */
    fun baseMatches(subtitleBase: String, mediaBase: String): Boolean {
        val a = normalize(subtitleBase)
        val b = normalize(mediaBase)
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        return (b.startsWith(a) && isSeparator(b[a.length])) ||
            (a.startsWith(b) && isSeparator(a[b.length]))
    }

    private fun normalize(s: String): String =
        s.lowercase().replace(Regex("""[\s_\-]+"""), "").trim()

    private fun isSeparator(c: Char): Boolean = c in charArrayOf('.', '[', '(', '~', '+', ' ')

    /** 完整文件名配对：先看扩展名类别，再看基名 */
    fun isMedia(name: String): Boolean = extension(name) in mediaExtensions

    fun isSubtitle(name: String): Boolean = extension(name) in subtitleExtensions

    /**
     * 从同目录候选里挑最合适的一个媒体文件：
     * 1) 基名完全相同优先；2) 名字更短的（修饰词更少）优先；3) 体积大的优先（更可能是正片）。
     */
    fun pickBestMedia(subtitleName: String, candidates: List<Candidate>): Candidate? =
        pick(subtitleName, candidates.filter { isMedia(it.name) })

    /** 从同目录候选里挑最合适的一个字幕文件（同样的优先级） */
    fun pickBestSubtitle(mediaName: String, candidates: List<Candidate>): Candidate? =
        pick(mediaName, candidates.filter { isSubtitle(it.name) })

    private fun pick(referenceName: String, candidates: List<Candidate>): Candidate? {
        if (candidates.isEmpty()) return null
        val base = normalize(baseName(referenceName))
        return candidates.sortedWith(
            compareByDescending<Candidate> { normalize(baseName(it.name)) == base }
                .thenByDescending { it.sizeBytes }
                .thenBy { it.name.length }
        ).first()
    }

    /** 同目录里的一个候选文件 */
    data class Candidate(val name: String, val sizeBytes: Long = 0L)
}
