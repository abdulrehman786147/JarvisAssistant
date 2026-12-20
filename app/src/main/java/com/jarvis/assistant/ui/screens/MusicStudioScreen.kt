package com.jarvis.assistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.MainViewModel
import com.jarvis.assistant.ai.MusicSynth
import com.jarvis.assistant.ui.components.JarvisAvatar
import com.jarvis.assistant.ui.components.JarvisSectionCard
import com.jarvis.assistant.ui.components.JarvisSubScreen
import com.jarvis.assistant.voice.ListenState

/**
 * AI Music Studio: Jarvis composes and plays original mood-based music fully
 * on-device (no API key needed), matching the channel's "AI creates music" update.
 */
@Composable
fun MusicStudioScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val synth = remember { MusicSynth() }
    var moodKey by remember { mutableStateOf("romantic") }
    var playing by remember { mutableStateOf(false) }
    var trackTitle by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose { synth.stop() }
    }

    val moods = listOf(
        "romantic" to "🌹 Romantic",
        "party" to "🎉 Party",
        "sad" to "💔 Sad",
        "lofi" to "🌙 LoFi",
        "energetic" to "⚡ Energetic"
    )

    JarvisSubScreen(title = "Music Studio", onBack = onBack) {
        JarvisSectionCard("AI Music Studio 🎵") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                JarvisAvatar(
                    state = if (playing) ListenState.SPEAKING else ListenState.IDLE,
                    avatarSize = 170.dp
                )
                Text(
                    text = if (playing) "Jarvis music bana rahi hai..." else "Apna mood chuno, Jarvis naya music banayegi",
                    color = Color(0xFFB6C4DA),
                    fontSize = 13.sp
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                moods.forEach { (key, label) ->
                    FilterChip(
                        selected = moodKey == key,
                        onClick = { moodKey = key },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    if (playing) {
                        synth.stop()
                        playing = false
                    } else {
                        playing = true
                        trackTitle = synth.play(moodKey) {
                            playing = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (playing) "⏹ Stop Music" else "🎵 Generate & Play Music")
            }
            if (playing || trackTitle.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xCC101B33))
                        .border(1.dp, Color(0xFF24345C), RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Column {
                        Text(
                            text = if (playing) "NOW PLAYING" else "LAST TRACK",
                            color = Color(0xFF67E8F9),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = trackTitle.ifBlank { "Jarvis melody" },
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Original melody • Bass + pad + rhythm • 20 sec",
                            color = Color(0xFF93A4BE),
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Kaise kaam karta hai?") {
            Text(
                text = "Jarvis har baar ek nayi melody, chords aur rhythm generate karti hai aur phone ke speaker par play karti hai. " +
                    "Yeh 100% on-device hai — na internet chahiye, na API key. Volume hardware buttons se adjust karein.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }
}
