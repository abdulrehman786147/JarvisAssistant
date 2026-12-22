package com.jarvis.assistant.ui.screens

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.jarvis.assistant.MainViewModel
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.data.ChatRole
import com.jarvis.assistant.data.ElevenLabsVoices
import com.jarvis.assistant.data.Languages
import com.jarvis.assistant.data.Moods
import com.jarvis.assistant.data.Voices
import com.jarvis.assistant.ui.components.JarvisSectionCard
import com.jarvis.assistant.ui.components.JarvisSubScreen
import com.jarvis.assistant.voice.ListenState

// ---------------------------------------------------------------------------
// Shared helper visuals
// ---------------------------------------------------------------------------

@Composable
private fun InfoLine(
    label: String,
    value: String,
    valueColor: Color = Color(0xFFE2E8F0)
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color(0xFF93A4BE),
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color(0xFFE2E8F0), fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = Color(0xFF93A4BE), fontSize = 12.sp)
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF22D3EE),
                uncheckedThumbColor = Color(0xFF94A3B8),
                uncheckedTrackColor = Color(0xFF1E293B),
                uncheckedBorderColor = Color(0xFF334155)
            )
        )
    }
}

private fun providerLabel(baseUrl: String): String =
    if (baseUrl.contains("googleapis.com")) "Google Gemini" else "OpenAI-compatible"

private fun maskKey(key: String): String {
    val k = key.trim()
    if (k.isBlank()) return "Not set"
    return if (k.length <= 8) "••••" else k.take(4) + "••••" + k.takeLast(4)
}

// ---------------------------------------------------------------------------
// Profile & Account
// ---------------------------------------------------------------------------

@Composable
fun ProfileScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings = uiState.settings
    val context = LocalContext.current

    var name by remember(settings.profileName) { mutableStateOf(settings.profileName) }
    var nickname by remember(settings.profileNickname) { mutableStateOf(settings.profileNickname) }

    JarvisSubScreen(title = "Profile", onBack = onBack) {
        JarvisSectionCard("Your Profile") {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Your name") },
                placeholder = { Text("e.g. Ali") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = nickname,
                onValueChange = { nickname = it },
                label = { Text("What should Jarvis call you?") },
                placeholder = { Text("e.g. jaan, babu, sweetheart") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    viewModel.updateProfile(name, nickname)
                    Toast.makeText(context, "Profile saved", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save Profile") }
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Mood & Personality") {
            Text(
                text = "Jarvis ka mood/tone chunein — agla reply usi style me hoga:",
                color = Color(0xFFB6C4DA),
                fontSize = 13.sp
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Moods.all.forEach { mood ->
                    FilterChip(
                        selected = settings.mood.equals(mood.key, ignoreCase = true),
                        onClick = { viewModel.setMood(mood.key) },
                        label = { Text("${mood.emoji} ${mood.label}") }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = Moods.byKey(settings.mood).description,
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Your Jarvis") {
            Text(
                text = "Jarvis aapki caring AI girlfriend aur phone assistant hai — sweet, playful aur hamesha aapki baat maanti hai. " +
                    "Jo naam aap upar set karengi/karoge, woh baaton me pyar se use karegi.",
                color = Color(0xFFB6C4DA),
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Data & Storage
// ---------------------------------------------------------------------------

@Composable
fun PrivacySecurityScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings = uiState.settings
    val context = LocalContext.current

    JarvisSubScreen(title = "Data & Storage", onBack = onBack) {
        JarvisSectionCard("Data & Storage") {
            Text(
                text = "Chat history, personal memories and saved workspaces are stored encrypted on this device only (Android EncryptedSharedPreferences). " +
                    "Data leaves the phone only as the messages sent to your chosen AI provider to generate a reply. " +
                    "Jab Live Screen Awareness ON ho to current screen ka visible text bhi usi request ke saath AI provider ko bheja jata hai taake Jarvis bina bole aapki madad kar sake.",
                color = Color(0xFFB6C4DA),
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            Spacer(Modifier.height(10.dp))
            SwitchRow(
                title = "Personal memory",
                subtitle = "Let Jarvis remember your name, likes, dates and promises.",
                checked = settings.memoryEnabled,
                onCheckedChange = { viewModel.setMemoryEnabled(it) }
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (settings.memoryEnabled) {
                    "ON: saved facts are sent with each request so Jarvis remembers you."
                } else {
                    "OFF: saved facts are kept but not used, and new facts are not saved."
                },
                color = Color(0xFF93A4BE),
                fontSize = 12.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Stored on this device") {
            InfoLine(
                "Chat messages saved",
                uiState.messages.count { it.role == ChatRole.USER || it.role == ChatRole.ASSISTANT }.toString()
            )
            InfoLine("Personal facts remembered", uiState.memories.size.toString())
            InfoLine("Saved workspaces", uiState.workspaces.size.toString())
            InfoLine("AI provider key", if (settings.apiKey.isBlank()) "Not saved" else "Encrypted on device")
            InfoLine("ElevenLabs key", if (settings.elevenLabsApiKey.isBlank()) "Not set" else "Encrypted / build-injected")
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Clear data") {
            Button(
                onClick = {
                    viewModel.clearMemory()
                    Toast.makeText(context, "Chat history & personal memory cleared", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Clear chat history & memory") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    viewModel.clearApiKey()
                    Toast.makeText(context, "AI provider API key removed from device", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Remove AI provider key") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    viewModel.clearElevenLabsKey()
                    Toast.makeText(context, "ElevenLabs key removed from device", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Remove ElevenLabs key") }
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Safety") {
            Text(
                text = "Safety: Accessibility is used only for actions you ask for (open apps, install from Play Store, tap text, scroll, back/home, read screen) and, when Live Screen Awareness is ON, to observe visible screen text so Jarvis can help automatically. " +
                    "No payments, messages or destructive actions are done without your explicit request. Screen awareness can be turned OFF any time from Permissions & Integrations.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Voice & Audio Settings
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceAudioScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings = uiState.settings

    var languageExpanded by remember { mutableStateOf(false) }
    var pitch by remember(settings.voicePitch) { mutableStateOf(settings.voicePitch) }
    var rate by remember(settings.voiceRate) { mutableStateOf(settings.voiceRate) }
    var elevenKey by remember(settings.elevenLabsApiKey) { mutableStateOf(settings.elevenLabsApiKey) }
    var showElevenKey by remember { mutableStateOf(false) }

    JarvisSubScreen(title = "Voice", onBack = onBack) {
        JarvisSectionCard("Voice Replies") {
            SwitchRow(
                title = "Automatically speak replies",
                subtitle = "Jarvis reads her replies aloud in a sweet female voice.",
                checked = settings.autoSpeak,
                onCheckedChange = { viewModel.updateVoiceSettings(autoSpeak = it) }
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Agar device par female voice pack ho to Jarvis sabse sweet ladki wali voice chunti hai; " +
                    "warna device ki default voice par fallback ho jata hai.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Voice Tuning") {
            Text("Pitch: ${"%.2f".format(pitch)}", color = Color(0xFFE2E8F0), fontSize = 13.sp)
            Slider(
                value = pitch,
                onValueChange = { pitch = it },
                valueRange = 0.7f..1.6f,
                modifier = Modifier.fillMaxWidth()
            )
            Text("Speed: ${"%.2f".format(rate)}", color = Color(0xFFE2E8F0), fontSize = 13.sp)
            Slider(
                value = rate,
                onValueChange = { rate = it },
                valueRange = 0.6f..1.6f,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    viewModel.updateVoiceSettings(pitch = pitch, rate = rate)
                    viewModel.testVoice()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save & Play Test Voice") }
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Built-in Voices (3)") {
            val currentVoice = Voices.byKey(settings.voicePreset)
            InfoLine(
                "Current voice",
                "${currentVoice.emoji} ${currentVoice.label}",
                Color(0xFF67E8F9)
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Voices.all.forEach { voice ->
                    FilterChip(
                        selected = settings.voicePreset.equals(voice.key, ignoreCase = true),
                        onClick = { viewModel.setVoicePreset(voice.key) },
                        label = { Text("${voice.emoji} ${voice.label}") }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = currentVoice.description,
                color = Color(0xFFB6C4DA),
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { viewModel.testVoice() },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Test Selected Voice") }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Ye teeno built-in voices Android ke best available sweet female TTS engine se banti hain — bilkul free. Agar ElevenLabs ON ho aur network/key fail ho jaye to Jarvis inhi built-in voices par wapas aa jati hai.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("ElevenLabs AI Voice") {
            SwitchRow(
                title = "Use ElevenLabs voice",
                subtitle = "Zyada natural, emotional aur real female voice (internet zaroori hai).",
                checked = settings.elevenLabsEnabled,
                onCheckedChange = { viewModel.setElevenLabsEnabled(it) }
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = elevenKey,
                onValueChange = { elevenKey = it },
                label = { Text("ElevenLabs API Key") },
                placeholder = { Text("sk_...") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = if (showElevenKey) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    TextButton(onClick = { showElevenKey = !showElevenKey }) {
                        Text(if (showElevenKey) "Hide" else "Show")
                    }
                },
                supportingText = { Text("Encrypted on device. Key sirf ElevenLabs voice ke liye use hoti hai.") }
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    viewModel.saveElevenLabsKey(elevenKey)
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save ElevenLabs Key") }
            Spacer(Modifier.height(8.dp))
            InfoLine(
                "ElevenLabs key",
                if (settings.elevenLabsApiKey.isBlank()) "Not set" else maskKey(settings.elevenLabsApiKey),
                if (settings.elevenLabsApiKey.isBlank()) Color(0xFFFBBF24) else Color(0xFF4ADE80)
            )
            InfoLine(
                "Status",
                when {
                    !settings.elevenLabsEnabled -> "Off — built-in voice use ho rahi hai"
                    settings.elevenLabsApiKey.isBlank() -> "Key missing — built-in fallback"
                    else -> "ON — ${ElevenLabsVoices.byId(settings.elevenLabsVoiceId).label}"
                },
                if (settings.elevenLabsEnabled && settings.elevenLabsApiKey.isNotBlank()) Color(0xFF4ADE80) else Color(0xFFFBBF24)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "ElevenLabs Voice chunein:",
                color = Color(0xFFE2E8F0),
                fontSize = 13.sp
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ElevenLabsVoices.all.forEach { voice ->
                    FilterChip(
                        selected = settings.elevenLabsVoiceId == voice.id,
                        onClick = { viewModel.setElevenLabsVoice(voice.id) },
                        label = { Text("${voice.emoji} ${voice.label}") }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = ElevenLabsVoices.byId(settings.elevenLabsVoiceId).description,
                color = Color(0xFFB6C4DA),
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { viewModel.testVoice() },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Test ElevenLabs Voice") }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Agar ElevenLabs key galat ho, internet na ho ya limit khatam ho to Jarvis automatically built-in voice par switch kar deti hai taake aapki baat kabhi rukay na.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Language") {
            ExposedDropdownMenuBox(
                expanded = languageExpanded,
                onExpandedChange = { languageExpanded = !languageExpanded }
            ) {
                OutlinedTextField(
                    value = settings.languageDisplayName(),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Response & voice language") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = languageExpanded) },
                    modifier = Modifier
                        .menuAnchor()
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = languageExpanded,
                    onDismissRequest = { languageExpanded = false }
                ) {
                    Languages.all.forEach { lang ->
                        DropdownMenuItem(
                            text = { Text(lang.label) },
                            onClick = {
                                viewModel.setLanguage(lang.code)
                                languageExpanded = false
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Speech-to-Text (listening) aur Text-to-Speech (speaking) dono isi language ko follow karte hain. " +
                    "Missing voice pack ho to Android Settings → Languages & input → Text-to-speech output me install karein.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Voice Engine") {
            InfoLine(
                "State",
                when (uiState.listenState) {
                    ListenState.IDLE -> "Ready"
                    ListenState.LISTENING -> "Listening"
                    ListenState.THINKING -> "Thinking"
                    ListenState.SPEAKING -> "Speaking"
                    ListenState.ERROR -> "Error"
                }
            )
            InfoLine("Saved pitch", "%.2f".format(settings.voicePitch))
            InfoLine("Saved speed", "%.2f".format(settings.voiceRate))
            InfoLine("Built-in voice", Voices.labelFor(settings.voicePreset))
            InfoLine("Auto-speak", if (settings.autoSpeak) "On" else "Off")
            InfoLine(
                "Continuous mic",
                if (uiState.micActive) "ON — manual stop tak sun rahi hai" else "Off — tap mic to start",
                if (uiState.micActive) Color(0xFF4ADE80) else Color(0xFF93A4BE)
            )
            InfoLine(
                "ElevenLabs",
                if (settings.elevenLabsEnabled && settings.elevenLabsApiKey.isNotBlank()) "ON — ${ElevenLabsVoices.byId(settings.elevenLabsVoiceId).label}" else "OFF — built-in voice",
                if (settings.elevenLabsEnabled && settings.elevenLabsApiKey.isNotBlank()) Color(0xFF4ADE80) else Color(0xFFFBBF24)
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { viewModel.testVoice() },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Test Current Voice") }
        }
    }
}

// ---------------------------------------------------------------------------
// Saved Workspaces
// ---------------------------------------------------------------------------

@Composable
fun WorkspacesScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    var title by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }

    JarvisSubScreen(title = "Workspaces", onBack = onBack) {
        JarvisSectionCard("Add Workspace") {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Workspace name") },
                placeholder = { Text("e.g. Free Fire mode") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("Command / prompt") },
                placeholder = { Text("e.g. Free Fire kholo") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    viewModel.addWorkspace(title, prompt)
                    title = ""
                    prompt = ""
                    Toast.makeText(context, "Workspace saved", Toast.LENGTH_SHORT).show()
                },
                enabled = prompt.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save Workspace") }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Har qism ke ready-made workspaces Jarvis ne pehle se add kar diye hain — apne naye bhi add kar sakte ho. \"Run in Chat\" dabao aur Jarvis turant use kar legi.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Saved Workspaces (${uiState.workspaces.size})") {
            if (uiState.workspaces.isEmpty()) {
                Text(
                    text = "Abhi koi workspace save nahi hai. Upar se pehla workspace add karein — jaise \"Free Fire mode\".",
                    color = Color(0xFF93A4BE),
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            } else {
                uiState.workspaces.forEachIndexed { index, ws ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF111D37)),
                        border = BorderStroke(1.dp, Color(0xFF24345C))
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                text = ws.title,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = ws.prompt,
                                color = Color(0xFF93A4BE),
                                fontSize = 12.sp
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        viewModel.runWorkspace(index)
                                        onBack()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Run in Chat") }
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(
                                    onClick = {
                                        viewModel.deleteWorkspace(index)
                                        Toast.makeText(context, "Workspace deleted", Toast.LENGTH_SHORT).show()
                                    }
                                ) { Text("Delete") }
                            }
                        }
                    }
                    if (index != uiState.workspaces.lastIndex) Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Usage & Insights
// ---------------------------------------------------------------------------

@Composable
private fun StatTile(
    label: String,
    value: Int,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111D37)),
        border = BorderStroke(1.dp, Color(0xFF24345C))
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = value.toString(),
                color = Color(0xFF67E8F9),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                color = Color(0xFF93A4BE),
                fontSize = 11.sp
            )
        }
    }
}

@Composable
fun UsageInsightsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    JarvisSubScreen(title = "Usage", onBack = onBack) {
        JarvisSectionCard("Activity Overview") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatTile("Messages sent", uiState.usage.userMessages, Modifier.weight(1f))
                StatTile("Jarvis replies", uiState.usage.assistantReplies, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatTile("Chats started", uiState.usage.chatsStarted, Modifier.weight(1f))
                StatTile("Actions done", uiState.usage.actionsPerformed, Modifier.weight(1f))
            }
        }

        Spacer(Modifier.height(16.dp))

        OutlinedButton(
            onClick = {
                viewModel.resetUsageStats()
                Toast.makeText(context, "Usage stats reset", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Reset usage stats") }
    }
}

// ---------------------------------------------------------------------------
// Connected Integrations
// ---------------------------------------------------------------------------

@Composable
fun IntegrationsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onRequestMicPermission: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings = uiState.settings
    val context = LocalContext.current

    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var contactsGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> cameraGranted = granted }
    var callGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var smsGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val contactsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> contactsGranted = granted }
    val callLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> callGranted = granted }
    val smsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> smsGranted = granted }

    fun isJarvisDefaultAssistant(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val rm = context.getSystemService(RoleManager::class.java) ?: return false
        return rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)
    }
    var isDefaultAssistant by remember { mutableStateOf(isJarvisDefaultAssistant()) }
    val assistantSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val held = isJarvisDefaultAssistant()
        isDefaultAssistant = held
        Toast.makeText(
            context,
            if (held) "Jarvis ab aapka Default Assistant hai 💜"
            else "Settings me 'Digital assistant app' → Jarvis choose karein.",
            Toast.LENGTH_LONG
        ).show()
    }
    fun notificationPermissionGranted(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
    var notificationGranted by remember { mutableStateOf(notificationPermissionGranted()) }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notificationGranted = granted }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDefaultAssistant = isJarvisDefaultAssistant()
                notificationGranted = notificationPermissionGranted()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun openAssistantSettings() {
        // ROLE_ASSISTANT cannot be granted through createRequestRoleIntent on most
        // devices; open the system Digital assistant settings screen directly.
        val candidates = listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            try {
                assistantSettingsLauncher.launch(intent)
                return
            } catch (_: Exception) {
                try {
                    context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return
                } catch (_: Exception) {
                    // Try the next fallback screen.
                }
            }
        }
        Toast.makeText(
            context,
            "Settings khul nahi sake. Settings → Apps → Default apps → Digital assistant app me Jarvis choose karein.",
            Toast.LENGTH_LONG
        ).show()
    }

    fun openAppNotificationSettings() {
        try {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (_: Exception) {
            try {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
                Toast.makeText(context, "Notification settings khul nahi sake.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    JarvisSubScreen(title = "Permissions & Integrations", onBack = onBack) {
        JarvisSectionCard("Default Assistant") {
            Text(
                text = if (isDefaultAssistant) {
                    "Jarvis aapke phone ka Default Assistant hai 💜 Ab home button long-press / assist gesture se Jarvis seedha khul sakti hai."
                } else {
                    "Jarvis ko phone ka Default Assistant banayein taake home button long-press ya assist gesture se seedha Jarvis khule aur aapki baat sun sake."
                },
                color = Color(0xFFB6C4DA),
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { openAssistantSettings() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isDefaultAssistant) "✅ Jarvis is Default Assistant — Change" else "Set Jarvis as Default Assistant")
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Button dabane par system ki 'Digital assistant app' settings khulegi. Wahan list me Jarvis choose karein. Agar list na dikhe to Settings → Apps → Default apps → Digital assistant app me dekhein.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Phone Automation (Accessibility)") {
            InfoLine(
                "Status",
                if (uiState.accessibilityEnabled) "Enabled" else "Disabled",
                if (uiState.accessibilityEnabled) Color(0xFF4ADE80) else Color(0xFFFBBF24)
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { JarvisAccessibilityService.openAccessibilitySettings(context) },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (uiState.accessibilityEnabled) "Accessibility Settings" else "Enable Accessibility") }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Phone Control: open apps/games/websites, install/update/uninstall from Play Store (auto-tap Install), tap/long-press, type, scroll, swipe, volume, media play/pause/next, flashlight, brightness, call/dial, SMS, WhatsApp, email, Maps navigation, alarms/timers, share, settings panels, lock, screenshot aur screen read. Sab aapke command par.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Phone Control Permissions") {
            InfoLine(
                "Camera (flashlight)",
                if (cameraGranted) "Allowed" else "Not allowed",
                if (cameraGranted) Color(0xFF4ADE80) else Color(0xFFFBBF24)
            )
            if (!cameraGranted) {
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = { cameraLauncher.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Allow Camera for Flashlight") }
            }
            Spacer(Modifier.height(10.dp))
            InfoLine(
                "Contacts (call/message by name)",
                if (contactsGranted) "Allowed" else "Not allowed",
                if (contactsGranted) Color(0xFF4ADE80) else Color(0xFFFBBF24)
            )
            if (!contactsGranted) {
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Allow Contacts") }
            }
            Spacer(Modifier.height(10.dp))
            InfoLine(
                "Direct calls (CALL_PHONE)",
                if (callGranted) "Allowed" else "Not allowed — dialer opens instead",
                if (callGranted) Color(0xFF4ADE80) else Color(0xFFFBBF24)
            )
            if (!callGranted) {
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = { callLauncher.launch(Manifest.permission.CALL_PHONE) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Allow Direct Calls") }
            }
            Spacer(Modifier.height(10.dp))
            InfoLine(
                "Direct SMS (SEND_SMS)",
                if (smsGranted) "Allowed" else "Not allowed — SMS app opens instead",
                if (smsGranted) Color(0xFF4ADE80) else Color(0xFFFBBF24)
            )
            if (!smsGranted) {
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = { smsLauncher.launch(Manifest.permission.SEND_SMS) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Allow Direct SMS") }
            }
            Spacer(Modifier.height(10.dp))
            val writable = Settings.System.canWrite(context)
            InfoLine(
                "Brightness control (modify settings)",
                if (writable) "Allowed" else "Not allowed",
                if (writable) Color(0xFF4ADE80) else Color(0xFFFBBF24)
            )
            if (!writable) {
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { JarvisAccessibilityService.openWriteSettings(context) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Allow Brightness Control") }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Flashlight ke liye Camera, naam se call/message ke liye Contacts, direct call ke liye Call permission, direct SMS ke liye SMS permission aur brightness ke liye Modify Settings permission chahiye. Baqi phone control ke liye upar Accessibility ON honi chahiye.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Wake Word — \"Hey Jarvis\"") {
            SwitchRow(
                title = "Hands-free wake word",
                subtitle = "Jab mic off ho, tab bhi \"Hey Jarvis\" bolne par Jarvis khud sunna shuru kar degi.",
                checked = settings.wakeWordEnabled,
                onCheckedChange = { viewModel.setWakeWordEnabled(it) }
            )
            Spacer(Modifier.height(8.dp))
            InfoLine(
                "Status",
                if (settings.wakeWordEnabled) "ON — \"Hey Jarvis\" ka intezar" else "OFF",
                if (settings.wakeWordEnabled) Color(0xFF4ADE80) else Color(0xFFFBBF24)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Mic permission zaroori hai. Jab continuous mic khud ON ho to wake word ki zaroorat nahi — wo already sun rahi hoti hai.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Live Screen Awareness") {
            SwitchRow(
                title = "Automatic screen seeing",
                subtitle = "Jab app on ho, Jarvis khud aapki screen ka text dekhti rehti hai aur usi ke hisaab se madad karti hai.",
                checked = settings.autoScreenAware,
                onCheckedChange = { viewModel.setAutoScreenAware(it) }
            )
            Spacer(Modifier.height(8.dp))
            InfoLine(
                "Status",
                when {
                    !settings.autoScreenAware -> "OFF"
                    !uiState.accessibilityEnabled -> "ON — Accessibility enable karein"
                    else -> "ON — dekh rahi hoon"
                },
                when {
                    !settings.autoScreenAware -> Color(0xFFFBBF24)
                    !uiState.accessibilityEnabled -> Color(0xFFFBBF24)
                    else -> Color(0xFF4ADE80)
                }
            )
            if (uiState.screenContext.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "👁 Abhi dikh raha: ${uiState.screenContext.take(140)}…",
                    color = Color(0xFFB6C4DA),
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Jarvis apni app ke alawa doosri apps (jaise Free Fire, Play Store, Chrome) ka visible text bhi yaad rakhti hai, taake wapas aane par bina bole kaam kar sake. Apni hi screen ko woh context me nahi ginti.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Microphone & Voice") {
            InfoLine(
                "Microphone permission",
                if (uiState.micPermissionGranted) "Granted" else "Not granted",
                if (uiState.micPermissionGranted) Color(0xFF4ADE80) else Color(0xFFFBBF24)
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onRequestMicPermission,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (uiState.micPermissionGranted) "Microphone Already Allowed" else "Allow Microphone") }
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Notifications") {
            InfoLine(
                "Notification permission",
                if (notificationGranted) "Allowed" else "Not allowed",
                if (notificationGranted) Color(0xFF4ADE80) else Color(0xFFFBBF24)
            )
            Spacer(Modifier.height(8.dp))
            if (!notificationGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Button(
                    onClick = { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Allow Notifications") }
                Spacer(Modifier.height(8.dp))
            }
            OutlinedButton(
                onClick = { openAppNotificationSettings() },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Open Notification Settings") }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Background service chalne aur alerts dikhane ke liye Android 13+ par notification permission chahiye. Yahan se Allow dabayein ya system notification settings kholein.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Background Service") {
            SwitchRow(
                title = "Start service on app launch",
                checked = settings.autoStartService,
                onCheckedChange = {
                    viewModel.saveSettings(settings.copy(autoStartService = it))
                    if (it) viewModel.startService() else viewModel.stopService()
                }
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { viewModel.startService() },
                    modifier = Modifier.weight(1f)
                ) { Text("Start Now") }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { viewModel.stopService() },
                    modifier = Modifier.weight(1f)
                ) { Text("Stop") }
            }
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Browser & Web Actions") {
            SwitchRow(
                title = "Allow Jarvis to open websites",
                subtitle = "e.g. weather, web search, YouTube search",
                checked = settings.allowUrlActions,
                onCheckedChange = { viewModel.setUrlActionsEnabled(it) }
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "OFF karne par Jarvis koi bhi link ya web search nahi khol payegi, lekin apps aur baqi actions kaam karte rahenge.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Help & Support
// ---------------------------------------------------------------------------

@Composable
private fun HelpTip(title: String, text: String) {
    Column(modifier = Modifier.padding(vertical = 5.dp)) {
        Text(title, color = Color(0xFFE2E8F0), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(text, color = Color(0xFF93A4BE), fontSize = 12.sp, lineHeight = 18.sp)
    }
}

@Composable
fun HelpSupportScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()

    JarvisSubScreen(title = "Help", onBack = onBack) {
        JarvisSectionCard("How to use Jarvis") {
            HelpTip("🎤 Bol kar baat karein", "Home par \"Tap to speak\" ya glowing mic dabayein, phir apni baat bolein. Mic ek baar ON ho to manual stop tak continuous sunta rehta hai. Aapki boli hui baat screen par likhi nahi aati — bilkul Gemini voice mode ki tarah.")
            HelpTip("⚡ Fast phone control", "Volume, screenshot, flashlight, alarm, timer, music, WhatsApp, call, settings aur apps jaise clear commands bina wait kiye turant chalte hain.")
            HelpTip("⌨️ Type karein", "Neeche input bar me likh kar Send dabayein.")
            HelpTip("☰ Menu", "Top-left menu se Voice, Usage, Profile, Settings, Permissions & Integrations, Data & Storage aur Help kholein.")
            HelpTip("🎭 Moods", "Profile me mood chunein: Girlfriend, Boyfriend, Boss, Assistant, Best Friend ya Comedy.")
            HelpTip("💾 Memory", "Apni personal baatein bataein — Jarvis unhein yaad rakhegi (Data & Storage screen se ON/OFF kar sakte hain).")
            HelpTip("👁 Live Screen", "Jarvis app on hote hi khud aapki screen dekhti rehti hai (Permissions & Integrations se ON/OFF karein).")
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Example Commands") {
            listOf(
                "Free Fire kholo",
                "Play Store se Free Fire install karo",
                "volume kam karo",
                "screenshot lo",
                "flashlight on karo",
                "alarm lagao 7 baje",
                "next song chalao",
                "call karo 03001234567",
                "Ali ko whatsapp karo salam",
                "Karachi ka map kholo",
                "wifi kholo",
                "phone lock karo",
                "mujhe funny cats dikhao",
                "mera naam Ali hai",
                "mujhe neend aa rahi hai"
            ).forEach { example ->
                Text(
                    text = "•  $example",
                    color = Color(0xFFB6C4DA),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 3.dp)
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Troubleshooting") {
            HelpTip(
                "400 / Bad request error",
                "Aksar API key ghalat ya expired hoti hai. Settings me key dobara copy karein aur Test Connection dabayein. " +
                    "Agar model koi naya field na samajhe to app khud bina optional fields ke retry karti hai."
            )
            HelpTip(
                "Jarvis bolti nahi",
                "Voice & Audio Settings me \"Automatically speak replies\" ON karein, Built-in Voices me se Sweet/Soft/Bright chunein aur \"Test Selected Voice\" dabayein. " +
                    "Missing voice pack ho to Android Settings → Text-to-speech output me install karein."
            )
            HelpTip(
                "Mic baar baar off ho jata hai",
                "Ab mic ek baar ON karne ke baad manual stop tak continuous ON rehta hai — bolne ke baad khud dobara sunna shuru kar deti hai. Thinking beep/awaz bhi band kar di gayi hai."
            )
            HelpTip(
                "Play Store install nahi hota",
                "Accessibility ON honi chahiye. \"Play Store se Free Fire install karo\" bolne par Jarvis Play Store page khol kar Install par khud tap karti hai."
            )
            HelpTip(
                "Actions kaam nahi karte",
                "Connected Integrations se Accessibility ON karein. Flashlight ke liye Camera, naam se call/message ke liye Contacts aur brightness ke liye Modify Settings permission wahi se allow karein."
            )
            HelpTip(
                "Jarvis slow lagti hai",
                "Clear phone commands ab bina LLM ke turant chalte hain, listening pause 0.65s aur TTS speed bhi tez kar di gayi hai. Baqi baton ke liye fast model (jaise Gemini Flash) use karein."
            )
            HelpTip(
                "No internet / timeout",
                "Internet check karein. Busy ya rate-limited model par Jarvis automatically agla available model try karti hai."
            )
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Quick Test") {
            Button(
                onClick = { viewModel.testConnection(uiState.settings) },
                enabled = !uiState.isTestingConnection,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (uiState.isTestingConnection) "Testing..." else "Test AI Connection") }
            uiState.testResult?.let { result ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = result,
                    color = if (result.startsWith("✅")) Color(0xFF8BC34A) else Color(0xFFFF8A80),
                    fontSize = 12.sp
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("About") {
            InfoLine("App", "Jarvis Assistant")
            InfoLine("Version", "1.0.0")
            InfoLine("Persona", "Sweet AI girlfriend + assistant")
            InfoLine("Memory", "Encrypted on-device")
            InfoLine("Built with", "Jetpack Compose")
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Jarvis AI © 2026",
                color = Color(0xFF64748B),
                fontSize = 11.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}
