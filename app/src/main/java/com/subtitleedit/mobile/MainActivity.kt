package com.subtitleedit.mobile

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.subtitleedit.mobile.ui.App
import com.subtitleedit.mobile.ui.theme.SubtitleEditTheme
import com.subtitleedit.mobile.vm.EditorViewModel

class MainActivity : ComponentActivity() {

    private var editorVm: EditorViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: EditorViewModel = viewModel()
            editorVm = vm
            val doc by vm.doc.collectAsState()
            // 从文件管理器“打开方式为”传入的字幕文件
            val viewUri = if (intent?.action == Intent.ACTION_VIEW) intent.data else null
            SubtitleEditTheme(mode = doc.themeMode) {
                App(editorVm = vm, initialSubtitleUri = viewUri)
            }
        }
    }

    /** 退到后台/退出时保存阅读位置 */
    override fun onStop() {
        super.onStop()
        editorVm?.persistReadingPosition()
    }
}
