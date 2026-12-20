package com.jarvis.assistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.MainViewModel
import com.jarvis.assistant.data.ChatRole
import com.jarvis.assistant.ui.components.AtomLogo
import com.jarvis.assistant.ui.components.GlowingMicButton
import com.jarvis.assistant.ui.components.JarvisAvatar
import com.jarvis.assistant.voice.ListenState

@Composable
fun ChatScreen(
    viewModel: MainViewModel,
    onRequestMicPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMenu: () -> Unit,
    onStartCall: () -> Unit,
    onOpenVision: () -> Unit,
    onOpenCodeStudio: () -> Unit,
    onOpenMusic: () -> Unit,
    onOpenWorkspaces: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val listState = rememberLazyListState()
    val visibleMessages = remember(state.messages) { state.messages.filter { !it.hidden } }
    // Count hidden voice messages too: voice input stays invisible in the UI, but
    // Jarvis's replies to it must still open the conversation view.
    val hasConversation = state.messages.any { it.role == ChatRole.USER }

    val onMicClick: () -> Unit = {
        if (state.micActive) {
            viewModel.stopListening()
        } else {
            if (!state.micPermissionGranted) onRequestMicPermission()
            viewModel.startListening()
        }
    }

    LaunchedEffect(visibleMessages.size) {
        if (hasConversation && visibleMessages.isNotEmpty()) {
            listState.animateScrollToItem(visibleMessages.size - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        // ---------- Top bar ----------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onOpenMenu, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Filled.Menu, contentDescription = "Menu", tint = Color(0xFFE2E8F0))
            }
            Spacer(Modifier.width(4.dp))
            AtomLogo(logoSize = 28.dp)
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "JARVIS",
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp,
                    letterSpacing = 1.sp
                )
                Text(
                    " AI",
                    color = Color(0xFFB388FF),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp,
                    letterSpacing = 1.sp
                )
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color(0x2210B981))
                    .border(1.dp, Color(0x664ADE80), CircleShape)
                    .clickable(onClick = onStartCall),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Call,
                    contentDescription = "Voice Call",
                    tint = Color(0xFF4ADE80),
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            ActivePill(state.listenState)
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color(0x33111830))
                    .border(
                        1.2.dp,
                        Brush.linearGradient(listOf(Color(0xFF22D3EE), Color(0xFFA855F7))),
                        CircleShape
                    )
                    .clickable(onClick = onOpenSettings),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Person,
                    contentDescription = "Profile & Settings",
                    tint = Color(0xFFB388FF),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (!hasConversation) {
            // ---------- Home / hero view (Yesmin AI style) ----------
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(2.dp))
                JarvisAvatar(
                    state = state.listenState,
                    avatarSize = 228.dp
                )
                Text(
                    "Hi, I'm Jarvis",
                    color = Color.White,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "Aapki AI girlfriend & phone assistant",
                    color = Color(0xFF93A4BE),
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlowingMicButton(
                        isListening = state.micActive,
                        onClick = onMicClick,
                        buttonSize = 76.dp
                    )
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(
                            if (state.micActive) "Sun rahi hoon... stop karne ke liye tap karo" else "Tap to speak",
                            color = Color(0xFFB6C4DA),
                            fontSize = 12.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = onStartCall,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                Icons.Filled.Call,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Voice Call", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (state.listenState != ListenState.IDLE) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = statusLabel(state.listenState, state.statusMessage),
                        color = statusColor(state.listenState),
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!state.accessibilityEnabled) {
                    Spacer(Modifier.height(8.dp))
                    AccessibilityWarning(onOpenSettings = onOpenSettings)
                }
                Spacer(Modifier.height(14.dp))

                Text(
                    "EXPLORE JARVIS",
                    color = Color(0xFF7C8BA1),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FeatureCard(
                        emoji = "📷",
                        title = "Live Vision",
                        subtitle = "Camera se dekho",
                        onClick = onOpenVision,
                        modifier = Modifier.weight(1f)
                    )
                    FeatureCard(
                        emoji = "💻",
                        title = "Code Studio",
                        subtitle = "AI app banaye",
                        onClick = onOpenCodeStudio,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FeatureCard(
                        emoji = "🎵",
                        title = "Music Studio",
                        subtitle = "AI music banaye",
                        onClick = onOpenMusic,
                        modifier = Modifier.weight(1f)
                    )
                    FeatureCard(
                        emoji = "🗂️",
                        title = "Workspaces",
                        subtitle = "Saved commands",
                        onClick = onOpenWorkspaces,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
        } else {
            // ---------- Conversation view ----------
            Text(
                text = statusLabel(state.listenState, state.statusMessage),
                color = statusColor(state.listenState),
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 2.dp)
            )
            if (!state.accessibilityEnabled) {
                Spacer(Modifier.height(4.dp))
                AccessibilityWarning(onOpenSettings = onOpenSettings)
            }
            Spacer(Modifier.height(4.dp))
            QuickCommandsRow(onClick = { viewModel.sendQuickCommand(it) })

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 6.dp)
            ) {
                items(visibleMessages, key = { it.id }) { msg ->
                    if (msg.role != ChatRole.SYSTEM) {
                        MessageBubble(
                            text = msg.text,
                            isUser = msg.role == ChatRole.USER,
                            actionSummary = msg.actionSummary
                        )
                    }
                }
            }
        }

        if (state.listenState == ListenState.SPEAKING) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { viewModel.stopSpeaking() }) {
                    Icon(
                        Icons.Filled.VolumeOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = Color(0xFF93A4BE)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Stop speaking", color = Color(0xFF93A4BE), fontSize = 12.sp)
                }
            }
        }

        // ---------- Glowing input bar ----------
        InputBar(
            value = state.inputText,
            isListening = state.micActive,
            onValueChange = { viewModel.onInputChanged(it) },
            onSend = { viewModel.sendCurrentInput() },
            onMic = onMicClick
        )
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun FeatureCard(
    emoji: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(Color(0xCC0E1830))
            .border(1.dp, Color(0xFF22345C), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp)
    ) {
        Text(emoji, fontSize = 21.sp)
        Spacer(Modifier.height(5.dp))
        Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = Color(0xFF93A4BE), fontSize = 11.sp)
    }
}

@Composable
private fun ActivePill(state: ListenState) {
    val (label, color) = when (state) {
        ListenState.IDLE -> "Active" to Color(0xFF4ADE80)
        ListenState.LISTENING -> "Listening" to Color(0xFFF472B6)
        ListenState.THINKING -> "Thinking" to Color(0xFFFBBF24)
        ListenState.SPEAKING -> "Speaking" to Color(0xFF67E8F9)
        ListenState.ERROR -> "Error" to Color(0xFFF87171)
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF0C2A26))
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(5.dp))
        Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun AccessibilityWarning(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xCC3A1F1F))
            .border(1.dp, Color(0x55F87171), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "Accessibility is OFF. Screen actions won't work.",
            color = Color(0xFFFFB4B4),
            fontSize = 11.sp,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onOpenSettings) {
            Text("Fix", color = Color(0xFF67E8F9), fontSize = 12.sp)
        }
    }
}

@Composable
private fun QuickCommandsRow(onClick: (String) -> Unit) {
    val commands = listOf(
        "Volume kam" to "Volume kam karo",
        "Screenshot" to "Screenshot lo",
        "Flashlight" to "Flashlight on karo",
        "Alarm" to "Alarm lagao 7 baje",
        "Next song" to "Next song chalao",
        "Free Fire" to "Open Free Fire",
        "Read screen" to "Read my screen"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        commands.forEach { (label, command) ->
            SelectablePill(label = label, selected = false, onClick = { onClick(command) })
        }
    }
}

@Composable
private fun SelectablePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    fontSize: TextUnit = 11.sp
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .then(
                if (selected) {
                    Modifier.background(
                        Brush.horizontalGradient(listOf(Color(0xFF0EA5E9), Color(0xFF8B5CF6)))
                    )
                } else {
                    Modifier
                        .background(Color(0xCC111D37))
                        .border(1.dp, Color(0xFF24345C), RoundedCornerShape(50))
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            label,
            color = if (selected) Color.White else Color(0xFFB6C4DA),
            fontSize = fontSize,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun InputBar(
    value: String,
    isListening: Boolean,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onMic: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xCC0C152B))
            .border(
                1.5.dp,
                Brush.horizontalGradient(
                    listOf(Color(0xFF22D3EE), Color(0xFF8B5CF6), Color(0xFFEC4899))
                ),
                RoundedCornerShape(28.dp)
            )
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                textStyle = TextStyle(color = Color(0xFFE2E8F0), fontSize = 15.sp),
                cursorBrush = SolidColor(Color(0xFF22D3EE)),
                maxLines = 4,
                decorationBox = { innerTextField ->
                    Box {
                        if (value.isEmpty()) {
                            Text(
                                "Ask Jarvis anything...",
                                color = Color(0xFF7C8BA1),
                                fontSize = 15.sp
                            )
                        }
                        innerTextField()
                    }
                }
            )

            // Mic / Stop listening
            IconButton(onClick = onMic, modifier = Modifier.size(40.dp)) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (isListening) Color(0x33FF5252) else Color(0x22111830)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = if (isListening) "Stop listening" else "Start listening",
                        tint = if (isListening) Color(0xFFFF5252) else Color(0xFF93A4BE),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.width(4.dp))

            // Gradient send button
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF22D3EE), Color(0xFF6366F1), Color(0xFFEC4899))
                        )
                    )
                    .clickable(onClick = onSend),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Send,
                    contentDescription = "Send",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun MessageBubble(
    text: String,
    isUser: Boolean,
    actionSummary: String?,
    partial: Boolean = false
) {
    val align = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = align) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .clip(RoundedCornerShape(18.dp))
                .then(
                    if (partial) {
                        Modifier
                            .background(Color(0x992A1E4D))
                            .border(1.dp, Color(0x668B5CF6), RoundedCornerShape(18.dp))
                    } else if (isUser) {
                        Modifier.background(
                            Brush.horizontalGradient(listOf(Color(0xFF1D4ED8), Color(0xFF7C3AED)))
                        )
                    } else {
                        Modifier
                            .background(Color(0xCC101B33))
                            .border(1.dp, Color(0xFF24345C), RoundedCornerShape(18.dp))
                    }
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(
                text = text,
                color = if (isUser) Color.White else Color(0xFFE2E8F0),
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
            if (!actionSummary.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "⚡ $actionSummary",
                    color = Color(0xFF67E8F9),
                    fontSize = 11.sp
                )
            }
        }
    }
}

private fun statusLabel(state: ListenState, message: String): String {
    val prefix = when (state) {
        ListenState.IDLE -> "🟢"
        ListenState.LISTENING -> "🎤"
        ListenState.THINKING -> "🧠"
        ListenState.SPEAKING -> "🔊"
        ListenState.ERROR -> "⚠️"
    }
    return "$prefix $message"
}

private fun statusColor(state: ListenState): Color = when (state) {
    ListenState.IDLE -> Color(0xFF4ADE80)
    ListenState.LISTENING -> Color(0xFFF472B6)
    ListenState.THINKING -> Color(0xFFFBBF24)
    ListenState.SPEAKING -> Color(0xFF67E8F9)
    ListenState.ERROR -> Color(0xFFF87171)
}
