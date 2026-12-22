package com.subtitleedit.mobile.ui

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.subtitleedit.mobile.vm.EditorViewModel

/**
 * 应用根：两段式导航（首页 ↔ 编辑器），全局 Snackbar。
 */
@Composable
fun App(editorVm: EditorViewModel, initialSubtitleUri: Uri?) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    var openedInitial by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(initialSubtitleUri) {
        if (initialSubtitleUri != null && !openedInitial) {
            editorVm.openSubtitle(initialSubtitleUri)
            openedInitial = true
        }
    }

    // 全局消息通道
    LaunchedEffect(Unit) {
        editorVm.snack.collect { s -> snackbarHostState.showSnackbar(s.text) }
    }

    Box(Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = if (initialSubtitleUri != null) "editor" else "home"
        ) {
            composable("home") {
                HomeScreen(
                    vm = editorVm,
                    onOpenEditor = { navController.navigate("editor") }
                )
            }
            composable("editor") {
                EditorScreen(
                    vm = editorVm,
                    onExit = {
                        navController.navigateUp()
                    }
                )
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)
        )
    }
}
