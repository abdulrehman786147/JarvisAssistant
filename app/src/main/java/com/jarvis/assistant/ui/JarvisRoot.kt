package com.jarvis.assistant.ui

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
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.MainViewModel
import com.jarvis.assistant.ui.components.DrawerSection
import com.jarvis.assistant.ui.components.JarvisDrawerContent
import com.jarvis.assistant.ui.components.SpaceBackground
import com.jarvis.assistant.ui.screens.CallScreen
import com.jarvis.assistant.ui.screens.ChatScreen
import com.jarvis.assistant.ui.screens.CodeStudioScreen
import com.jarvis.assistant.ui.screens.HelpSupportScreen
import com.jarvis.assistant.ui.screens.MusicStudioScreen
import com.jarvis.assistant.ui.screens.VisionScreen
import com.jarvis.assistant.ui.screens.IntegrationsScreen
import com.jarvis.assistant.ui.screens.PrivacySecurityScreen
import com.jarvis.assistant.ui.screens.ProfileScreen
import com.jarvis.assistant.ui.screens.SettingsScreen
import com.jarvis.assistant.ui.screens.UsageInsightsScreen
import com.jarvis.assistant.ui.screens.VoiceAudioScreen
import com.jarvis.assistant.ui.screens.WorkspacesScreen
import kotlinx.coroutines.launch

@Composable
fun JarvisRoot(
    viewModel: MainViewModel,
    onRequestMicPermission: () -> Unit
) {
    // null = Chat/Home. Every other drawer entry opens its own dedicated screen.
    var screen by remember { mutableStateOf<DrawerSection?>(null) }
    var inCall by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val state by viewModel.uiState.collectAsState()

    BackHandler(enabled = screen != null) {
        screen = null
        viewModel.refreshAccessibilityStatus()
    }
    BackHandler(enabled = screen == null && drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = screen == null && !inCall,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(308.dp),
                drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
                drawerContainerColor = Color.Transparent
            ) {
                JarvisDrawerContent(
                    current = screen ?: DrawerSection.SETTINGS,
                    darkMode = state.settings.darkMode,
                    onDarkModeChange = { viewModel.setDarkMode(it) },
                    onClose = { scope.launch { drawerState.close() } },
                    onSelect = { section ->
                        scope.launch { drawerState.close() }
                        if (section == DrawerSection.NEW_CHAT) {
                            screen = null
                            viewModel.newChat()
                        } else {
                            screen = section
                        }
                        viewModel.refreshAccessibilityStatus()
                    }
                )
            }
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            SpaceBackground(modifier = Modifier.matchParentSize())

            val backToHome: () -> Unit = {
                screen = null
                viewModel.refreshAccessibilityStatus()
            }

            when (screen) {
                null, DrawerSection.NEW_CHAT -> ChatScreen(
                    viewModel = viewModel,
                    onRequestMicPermission = onRequestMicPermission,
                    onOpenSettings = {
                        screen = DrawerSection.SETTINGS
                        viewModel.refreshAccessibilityStatus()
                    },
                    onOpenMenu = { scope.launch { drawerState.open() } },
                    onStartCall = { inCall = true },
                    onOpenVision = { screen = DrawerSection.VISION },
                    onOpenCodeStudio = { screen = DrawerSection.CODE_STUDIO },
                    onOpenMusic = { screen = DrawerSection.MUSIC },
                    onOpenWorkspaces = { screen = DrawerSection.WORKSPACES }
                )

                DrawerSection.VISION -> VisionScreen(
                    viewModel = viewModel,
                    onBack = backToHome
                )

                DrawerSection.CODE_STUDIO -> CodeStudioScreen(
                    viewModel = viewModel,
                    onBack = backToHome
                )

                DrawerSection.MUSIC -> MusicStudioScreen(
                    viewModel = viewModel,
                    onBack = backToHome
                )

                DrawerSection.SETTINGS -> SettingsScreen(
                    viewModel = viewModel,
                    onBack = backToHome
                )

                DrawerSection.PROFILE -> ProfileScreen(
                    viewModel = viewModel,
                    onBack = backToHome
                )

                DrawerSection.PRIVACY -> PrivacySecurityScreen(
                    viewModel = viewModel,
                    onBack = backToHome
                )

                DrawerSection.WORKSPACES -> WorkspacesScreen(
                    viewModel = viewModel,
                    onBack = backToHome
                )

                DrawerSection.USAGE -> UsageInsightsScreen(
                    viewModel = viewModel,
                    onBack = backToHome
                )

                DrawerSection.VOICE -> VoiceAudioScreen(
                    viewModel = viewModel,
                    onBack = backToHome
                )

                DrawerSection.INTEGRATIONS -> IntegrationsScreen(
                    viewModel = viewModel,
                    onBack = backToHome,
                    onRequestMicPermission = onRequestMicPermission,
                    onOpenSettings = {
                        screen = DrawerSection.SETTINGS
                        viewModel.refreshAccessibilityStatus()
                    }
                )

                DrawerSection.HELP -> HelpSupportScreen(
                    viewModel = viewModel,
                    onBack = backToHome
                )
            }

            if (inCall) {
                CallScreen(
                    viewModel = viewModel,
                    onEndCall = { inCall = false },
                    onRequestMicPermission = onRequestMicPermission
                )
            }
        }
    }
}
