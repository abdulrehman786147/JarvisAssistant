package com.jarvis.assistant.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.MainViewModel
import com.jarvis.assistant.data.ChatRole
import com.jarvis.assistant.data.Moods
import com.jarvis.assistant.ui.components.JarvisAvatar
import com.jarvis.assistant.voice.ListenState
import kotlinx.coroutines.delay

/**
 * Full-screen Yesmin-style voice call UI: animated female avatar, live call timer,
 * mute / stop-voice / end-call controls, and a subtitle of Jarvis's latest reply.
 */
@Composable
fun CallScreen(
    viewModel: MainViewModel,
    onEndCall: () -> Unit,
    onRequestMicPermission: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val settings = state.settings
    var seconds by remember { mutableStateOf(0) }
    var muted by remember { mutableStateOf(false) }
    val visible = remember(state.messages) { state.messages.filter { !it.hidden } }
    val lastReply = visible.lastOrNull { it.role == ChatRole.ASSISTANT }?.text.orEmpty()

    val endCall: () -> Unit = {
        muted = false
        viewModel.stopListening()
        viewModel.stopSpeaking()
        onEndCall()
    }

    BackHandler { endCall() }

    LaunchedEffect(Unit) {
        if (!state.micPermissionGranted) onRequestMicPermission()
    }
    LaunchedEffect(state.micPermissionGranted) {
        if (state.micPermissionGranted && !state.micActive && !muted) {
            viewModel.startListening()
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            seconds++
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF050A1C),
                        Color(0xFF0B1230),
                        Color(0xFF160B2E),
                        Color(0xFF040817)
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ---------- Top call bar ----------
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF4ADE80))
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        "JARVIS AI",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        "Voice Call • ${Moods.byKey(settings.mood).label}",
                        color = Color(0xFF93A4BE),
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF0C2A26))
                        .border(1.dp, Color(0xFF4ADE80).copy(alpha = 0.55f), RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        String.format("%02d:%02d", seconds / 60, seconds % 60),
                        color = Color(0xFF4ADE80),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(Modifier.weight(0.6f))

            // ---------- Avatar ----------
            Box(contentAlignment = Alignment.Center) {
                JarvisAvatar(state = state.listenState, avatarSize = 300.dp)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "JARVIS",
                color = Color.White,
                fontSize = 25.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 4.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = callStatusText(state.listenState, state.statusMessage, muted),
                color = callStatusColor(state.listenState),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )

            Spacer(Modifier.height(18.dp))

            // ---------- Latest reply subtitle ----------
            val subtitle = lastReply.ifBlank {
                "Bol kar baat karo, main sun rahi hoon... jaise \"Free Fire kholo\" ya \"mood kaisa hai?\""
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xCC0C152B))
                    .border(1.dp, Color(0xFF24345C), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 13.dp)
            ) {
                Text(
                    text = subtitle,
                    color = Color(0xFFE2E8F0),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.weight(1f))

            // ---------- Call controls ----------
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Top
            ) {
                CallControl(
                    icon = if (muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                    label = if (muted) "Unmute" else "Mute",
                    active = muted,
                    activeColor = Color(0xFFFBBF24),
                    onClick = {
                        muted = !muted
                        if (muted) {
                            viewModel.stopListening()
                        } else {
                            if (!state.micPermissionGranted) onRequestMicPermission()
                            viewModel.startListening()
                        }
                    }
                )
                CallControl(
                    icon = Icons.Filled.VolumeOff,
                    label = "Stop Voice",
                    active = state.listenState == ListenState.SPEAKING,
                    activeColor = Color(0xFF22D3EE),
                    onClick = { viewModel.stopSpeaking() }
                )
                CallControl(
                    icon = Icons.Filled.CallEnd,
                    label = "End Call",
                    active = false,
                    activeColor = Color(0xFFEF4444),
                    background = Color(0xFFDC2626),
                    iconTint = Color.White,
                    onClick = endCall
                )
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun CallControl(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    background: Color? = null,
    iconTint: Color? = null
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(
                    background ?: if (active) activeColor.copy(alpha = 0.25f) else Color(0xFF111D37)
                )
                .border(
                    1.5.dp,
                    if (background != null) Color.White.copy(alpha = 0.25f) else activeColor.copy(alpha = 0.65f),
                    CircleShape
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint ?: if (active) activeColor else Color(0xFFE2E8F0),
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(label, color = Color(0xFFB6C4DA), fontSize = 11.sp)
    }
}

private fun callStatusText(state: ListenState, message: String, muted: Boolean): String = when {
    muted -> "Microphone muted"
    state == ListenState.LISTENING -> "Sun rahi hoon..."
    state == ListenState.THINKING -> "Soch rahi hoon..."
    state == ListenState.SPEAKING -> "Bol rahi hoon..."
    state == ListenState.ERROR -> message
    else -> "Call connected"
}

private fun callStatusColor(state: ListenState): Color = when (state) {
    ListenState.LISTENING -> Color(0xFFF472B6)
    ListenState.THINKING -> Color(0xFFFBBF24)
    ListenState.SPEAKING -> Color(0xFF67E8F9)
    ListenState.ERROR -> Color(0xFFF87171)
    ListenState.IDLE -> Color(0xFF4ADE80)
}
