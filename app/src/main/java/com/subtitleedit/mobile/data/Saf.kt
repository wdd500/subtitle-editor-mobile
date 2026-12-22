package com.subtitleedit.mobile.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract

/**
 * SAF（系统文件选择器）辅助。
 *
 * 1.7 及之前这里还负责“把选择器停在上次浏览过的文件夹”（EXTRA_INITIAL_URI）。
 * 那条路走不通：起始位置只是**建议**，各家 ROM 自带的选择器（小米/澎湃实测）可以直接忽略，
 * 从哪开始由它自己决定，我们没法验证也没法纠正。所以整套“记住最后访问位置”的代码已删除，
 * 快速进入常用目录改由**收藏常用文件夹**实现：应用自己列目录内容、自己打开文件，完全不经过系统选择器
 * （见 core/FavoriteMemory.kt 与 ui/FolderBrowse.kt）。
 *
 * 这里只保留：构造三种系统入口的 Intent（都明确索要“可长期保存”的授权，
 * 这样重启后收藏的目录、最近记录里的文件仍然能直接打开）+ 三个 ActivityResultContract。
 */
object Saf {

    /** 外部存储 provider：内部存储（primary:）与 SD 卡卷（XXXX-XXXX:）都用它 */
    const val EXTERNAL_AUTHORITY = "com.android.externalstorage.documents"

    /** 字幕文件的 MIME 过滤（末尾的通用类型兜底，个别 provider 不返回准确类型） */
    val subtitleMimes = listOf(
        "text/plain", "application/x-subrip", "text/vtt",
        "text/x-ssa", "application/x-ssa", "*/*"
    )

    /** 视频/音频 MIME 过滤 */
    val mediaMimes = listOf("video/*", "audio/*")

    /** 读 + 可持久化：部分选择器只在请求里看到这个标志才给出可长期保存的授权 */
    private val readAndPersistableFlags =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION

    /** 打开单个文件：[mimes] 为允许的 MIME */
    fun openDocumentIntent(mimes: List<String>): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, mimes.toTypedArray())
            addFlags(readAndPersistableFlags)
        }

    /** 选择一个文件夹（收藏常用文件夹用）；返回的是 tree URI，可保存长期授权 */
    fun openTreeIntent(): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(readAndPersistableFlags)
        }

    /**
     * 新建文件（“另存为”）：[suggestedName] 为默认文件名。
     * 字幕都是纯文本，固定 text/plain；不再传以前那种把文件名当 MIME 的写法。
     */
    fun createDocumentIntent(suggestedName: String): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/plain"
            putExtra(Intent.EXTRA_TITLE, suggestedName)
            addFlags(readAndPersistableFlags)
        }
}

/** “打开文件”：输入 = 允许的 MIME 列表 */
class OpenDocumentContract : ActivityResultContract<List<String>, Uri?>() {
    override fun createIntent(context: Context, input: List<String>): Intent =
        Saf.openDocumentIntent(input)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode != Activity.RESULT_OK) null else intent?.data
}

/** “选择文件夹”（收藏用）：不需要输入 */
class OpenTreeContract : ActivityResultContract<Unit, Uri?>() {
    override fun createIntent(context: Context, input: Unit): Intent = Saf.openTreeIntent()

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode != Activity.RESULT_OK) null else intent?.data
}

/** “另存为”：输入 = 建议文件名 */
class CreateDocumentContract : ActivityResultContract<String, Uri?>() {
    override fun createIntent(context: Context, input: String): Intent =
        Saf.createDocumentIntent(input)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode != Activity.RESULT_OK) null else intent?.data
}
