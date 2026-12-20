package com.jarvis.assistant.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.MainViewModel
import com.jarvis.assistant.ui.components.JarvisDrawerContent
import com.jarvis.assistant.ui.components.SpaceBackground
import com.jarvis.assistant.ui.screens.ChatScreen
import com.jarvis.assistant.ui.screens.SettingsScreen
import kotlinx.coroutines.launch

@Composable
fun JarvisRoot(
    viewModel: MainViewModel,
    onRequestMicPermission: () -> Unit
) {
    var showSettings by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()

    BackHandler(enabled = showSettings) {
        showSettings = false
        viewModel.refreshAccessibilityStatus()
    }
    BackHandler(enabled = !showSettings && drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !showSettings,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(308.dp),
                drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
                drawerContainerColor = Color.Transparent
            ) {
                JarvisDrawerContent(
                    darkMode = state.settings.darkMode,
                    onDarkModeChange = { viewModel.setDarkMode(it) },
                    onClose = { scope.launch { drawerState.close() } },
                    onNewChat = {
                        scope.launch { drawerState.close() }
                        showSettings = false
                        viewModel.newChat()
                    },
                    onOpenSettings = {
                        scope.launch { drawerState.close() }
                        showSettings = true
                        viewModel.refreshAccessibilityStatus()
                    },
                    onOtherItem = { title ->
                        scope.launch { drawerState.close() }
                        Toast.makeText(context, "$title — coming soon", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            SpaceBackground(modifier = Modifier.matchParentSize())
            if (!showSettings) {
                ChatScreen(
                    viewModel = viewModel,
                    onRequestMicPermission = onRequestMicPermission,
                    onOpenSettings = {
                        showSettings = true
                        viewModel.refreshAccessibilityStatus()
                    },
                    onOpenMenu = { scope.launch { drawerState.open() } }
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
}
