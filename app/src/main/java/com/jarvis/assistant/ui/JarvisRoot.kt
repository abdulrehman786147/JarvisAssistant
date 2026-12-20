package com.jarvis.assistant.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.jarvis.assistant.MainViewModel
import com.jarvis.assistant.ui.components.SpaceBackground
import com.jarvis.assistant.ui.screens.ChatScreen
import com.jarvis.assistant.ui.screens.SettingsScreen

@Composable
fun JarvisRoot(
    viewModel: MainViewModel,
    onRequestMicPermission: () -> Unit
) {
    var showSettings by remember { mutableStateOf(false) }

    BackHandler(enabled = showSettings) {
        showSettings = false
        viewModel.refreshAccessibilityStatus()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SpaceBackground(modifier = Modifier.matchParentSize())
        if (!showSettings) {
            ChatScreen(
                viewModel = viewModel,
                onRequestMicPermission = onRequestMicPermission,
                onOpenSettings = {
                    showSettings = true
                    viewModel.refreshAccessibilityStatus()
                }
            )
        } else {
            SettingsScreen(
                viewModel = viewModel,
                onBack = {
                    showSettings = false
                    viewModel.refreshAccessibilityStatus()
                }
            )
        }
    }
}
