package com.jarvis.assistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.MainViewModel
import com.jarvis.assistant.data.ChatRole
import com.jarvis.assistant.voice.ListenState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: MainViewModel,
    onRequestMicPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val listState = rememberLazyListState()

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.size - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Jarvis",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = statusLabel(state.listenState, state.statusMessage),
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColor(state.listenState),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            StatusDot(state = state.listenState)
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Language selector + accessibility status
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val langs = listOf("auto" to "Auto", "ur" to "Urdu", "en" to "English", "hi" to "Hindi", "ar" to "Arabic")
            langs.forEach { (code, label) ->
                AssistChip(
                    onClick = { viewModel.setLanguage(code) },
                    label = { Text(label, fontSize = 11.sp) },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = if (state.settings.language == code) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        labelColor = if (state.settings.language == code) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    border = null
                )
            }
        }

        if (!state.accessibilityEnabled) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF3A1F1F)),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Accessibility is OFF. Screen actions won't work.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFFB4B4),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onOpenSettings) { Text("Fix") }
                }
            }
        }

        // Quick commands
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssistChip(onClick = { viewModel.sendQuickCommand("Open Free Fire") }, label = { Text("Open Free Fire", fontSize = 11.sp) })
            AssistChip(onClick = { viewModel.sendQuickCommand("Open Free Fire MAX") }, label = { Text("Free Fire MAX", fontSize = 11.sp) })
            AssistChip(onClick = { viewModel.sendQuickCommand("Read my screen") }, label = { Text("Read screen", fontSize = 11.sp) })
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Messages
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(state.messages, key = { it.id }) { msg ->
                MessageBubble(
                    text = msg.text,
                    isUser = msg.role == ChatRole.USER,
                    actionSummary = msg.actionSummary
                )
            }
            if (state.partialSpeech.isNotBlank()) {
                item {
                    MessageBubble(text = "🎤 ${state.partialSpeech}", isUser = true, actionSummary = null, partial = true)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Input row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = state.inputText,
                onValueChange = { viewModel.onInputChanged(it) },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Type or speak a command...") },
                maxLines = 4,
                shape = RoundedCornerShape(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))

            // Mic / Stop listening button
            val isListening = state.listenState == ListenState.LISTENING
            FilledIconButton(
                onClick = {
                    if (isListening) viewModel.stopListening()
                    else {
                        if (!state.micPermissionGranted) onRequestMicPermission()
                        viewModel.startListening()
                    }
                },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (isListening) Color(0xFFFF5252) else MaterialTheme.colorScheme.primaryContainer
                ),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = if (isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                    contentDescription = if (isListening) "Stop listening" else "Start listening",
                    tint = if (isListening) Color.White else MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            FilledIconButton(
                onClick = { viewModel.sendCurrentInput() },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Filled.Send, contentDescription = "Send")
            }
        }

        if (state.listenState == ListenState.SPEAKING) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { viewModel.stopSpeaking() }) {
                    Icon(Icons.Filled.VolumeOff, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Stop speaking")
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(text: String, isUser: Boolean, actionSummary: String?, partial: Boolean = false) {
    val bg = when {
        partial -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        isUser -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val align = if (isUser) Alignment.CenterEnd else Alignment.CenterStart

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = align) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .clip(RoundedCornerShape(14.dp))
                .background(bg)
                .padding(12.dp)
        ) {
            Text(text = text, color = fg, style = MaterialTheme.typography.bodyMedium)
            if (!actionSummary.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "⚡ $actionSummary",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun StatusDot(state: ListenState) {
    val color = when (state) {
        ListenState.IDLE -> Color(0xFF4CAF50)
        ListenState.LISTENING -> Color(0xFFFF5252)
        ListenState.THINKING -> Color(0xFFFFC107)
        ListenState.SPEAKING -> Color(0xFF00E5FF)
        ListenState.ERROR -> Color(0xFFFF6B6B)
    }
    Box(
        modifier = Modifier
            .size(14.dp)
            .clip(CircleShape)
            .background(color)
    )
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

@Composable
private fun statusColor(state: ListenState): Color = when (state) {
    ListenState.IDLE -> Color(0xFF8BC34A)
    ListenState.LISTENING -> Color(0xFFFF8A80)
    ListenState.THINKING -> Color(0xFFFFD54F)
    ListenState.SPEAKING -> Color(0xFF80DEEA)
    ListenState.ERROR -> Color(0xFFFF6B6B)
}
