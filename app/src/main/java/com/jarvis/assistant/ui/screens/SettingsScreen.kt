package com.jarvis.assistant.ui.screens

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.MainViewModel
import com.jarvis.assistant.R
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.data.Languages
import com.jarvis.assistant.ui.components.AtomLogo
import com.jarvis.assistant.ui.components.SpaceBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val settings = uiState.settings

    var apiKey by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var baseUrl by remember(settings.baseUrl) { mutableStateOf(settings.baseUrl) }
    var modelName by remember(settings.modelName) { mutableStateOf(settings.modelName) }
    var showKey by remember { mutableStateOf(false) }
    var languageExpanded by remember { mutableStateOf(false) }
    var autoSpeak by remember(settings.autoSpeak) { mutableStateOf(settings.autoSpeak) }
    var autoStart by remember(settings.autoStartService) { mutableStateOf(settings.autoStartService) }

    // Reflect auto-detected provider/base URL and model into the editable fields
    LaunchedEffect(uiState.detectedBaseUrl, uiState.detectedModel) {
        uiState.detectedBaseUrl?.takeIf { it.isNotBlank() }?.let { baseUrl = it }
        uiState.detectedModel?.takeIf { it.isNotBlank() }?.let { modelName = it }
    }

    val scrollState = rememberScrollState()

    // Android "Default digital assistant" role support
    fun isJarvisDefaultAssistant(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val rm = context.getSystemService(RoleManager::class.java) ?: return false
        return rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)
    }
    var isDefaultAssistant by remember { mutableStateOf(isJarvisDefaultAssistant()) }
    val assistantRoleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        isDefaultAssistant = isJarvisDefaultAssistant()
        Toast.makeText(
            context,
            if (isDefaultAssistant) "Jarvis ab aapka Default Assistant hai 💜"
            else "Default Assistant abhi ON nahi hua — dobara try karein.",
            Toast.LENGTH_LONG
        ).show()
    }
    val openAssistantPicker = {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = context.getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
                    assistantRoleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
                } else {
                    assistantRoleLauncher.launch(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                }
            } else {
                assistantRoleLauncher.launch(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
            }
        } catch (_: Exception) {
            try {
                assistantRoleLauncher.launch(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(
                    context,
                    "Settings me 'Default digital assistant app' se Jarvis chunein.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        SpaceBackground(modifier = Modifier.matchParentSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(16.dp)
        ) {
            // Top bar matching the home screen
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color(0xFFE2E8F0)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                AtomLogo(logoSize = 26.dp)
                Spacer(modifier = Modifier.width(8.dp))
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
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    "Settings",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))

        // Default assistant section
        SectionCard(title = "Default Assistant") {
            Text(
                text = if (isDefaultAssistant) {
                    "Jarvis aapke phone ka Default Assistant hai 💜 Ab home button long-press / assist gesture se Jarvis seedha khul sakti hai."
                } else {
                    "Jarvis ko phone ka Default Assistant banayein taake home button long-press ya assist gesture se seedha Jarvis khule aur aapki baat sun sake."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = { openAssistantPicker() },
                modifier = Modifier.fillMaxWidth(),
                enabled = !isDefaultAssistant
            ) {
                Text(if (isDefaultAssistant) "✅ Jarvis is Default Assistant" else "Set Jarvis as Default Assistant")
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Agar phone ka apna assistant (Gemini / Google) bar bar khul raha ho to upar button dabayein aur list me Jarvis choose karein. Kuch phones me Settings → Apps → Default apps → Digital assistant app me bhi milta hai.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // API key section
        SectionCard(title = "AI Provider") {
            OutlinedTextField(
                value = apiKey,
                onValueChange = {
                    apiKey = it
                    // Auto-detect provider + best model as soon as a key is pasted/typed
                    viewModel.autoDetectFromApiKey(it, baseUrl)
                },
                label = { Text("API Key") },
                placeholder = { Text("AIza... or sk-...") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    androidx.compose.material3.TextButton(onClick = { showKey = !showKey }) {
                        Text(if (showKey) "Hide" else "Show")
                    }
                },
                supportingText = { Text("Stored encrypted on device. Provider & model auto-detect when you paste the key.") }
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("Base URL") },
                placeholder = { Text("https://generativelanguage.googleapis.com") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = modelName,
                onValueChange = { modelName = it },
                label = { Text("Model Name") },
                placeholder = { Text("gemini-1.5-flash") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                trailingIcon = {
                    androidx.compose.material3.TextButton(
                        onClick = { viewModel.autoDetectFromApiKey(apiKey, baseUrl, force = true) },
                        enabled = apiKey.isNotBlank() && !uiState.isDetectingModels
                    ) {
                        Text(if (uiState.isDetectingModels) "..." else "Auto")
                    }
                },
                supportingText = {
                    val msg = uiState.modelDetectionMessage
                    when {
                        uiState.isDetectingModels -> Text("Detecting best model...")
                        msg != null -> Text(msg)
                        settings.availableModels.size > 1 ->
                            Text("Auto-fallback chain (${settings.availableModels.size} models): ${settings.availableModels.joinToString(", ")}")
                        else -> Text("Paste API key to auto-select. If this model is busy, next model is tried automatically.")
                    }
                }
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Examples:\n• Gemini: key starts with AIza → base URL and model are chosen automatically (e.g. gemini-2.5-flash)\n• OpenAI-compatible: key starts with sk- → OpenAI models auto-selected (e.g. gpt-4o-mini)\n• Overloaded / rate-limited model → Jarvis automatically switches to the next available model.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row {
                Button(
                    onClick = {
                        val draft = settings.copy(
                            apiKey = apiKey,
                            baseUrl = baseUrl,
                            modelName = modelName,
                            autoSpeak = autoSpeak,
                            autoStartService = autoStart
                        )
                        viewModel.saveSettings(draft)
                        Toast.makeText(context, "Settings saved", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Save") }

                Spacer(modifier = Modifier.width(8.dp))

                Button(
                    onClick = {
                        if (apiKey.isBlank()) {
                            Toast.makeText(context, "API key is empty. Paste a key first.", Toast.LENGTH_LONG).show()
                            return@Button
                        }
                        if (baseUrl.isBlank()) {
                            Toast.makeText(context, "Base URL is empty.", Toast.LENGTH_LONG).show()
                            return@Button
                        }
                        if (modelName.isBlank()) {
                            Toast.makeText(context, "Model name is empty.", Toast.LENGTH_LONG).show()
                            return@Button
                        }
                        val draft = settings.copy(
                            apiKey = apiKey,
                            baseUrl = baseUrl,
                            modelName = modelName,
                            autoSpeak = autoSpeak,
                            autoStartService = autoStart
                        )
                        viewModel.testConnection(draft)
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !uiState.isTestingConnection
                ) {
                    Text(if (uiState.isTestingConnection) "Testing..." else "Test Connection")
                }
            }

            uiState.testResult?.let { result ->
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (result.startsWith("✅")) Color(0xFF123A22) else Color(0xFF3A1F1F)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = result,
                        color = if (result.startsWith("✅")) Color(0xFFB9F6CA) else Color(0xFFFFB4B4),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Memory section
        SectionCard(title = "Memory & Chat History") {
            Text(
                text = "Jarvis remembers your conversation and personal details (name, likes, important dates, promises) across app restarts. Everything is stored encrypted on this device only.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = {
                    viewModel.clearMemory()
                    Toast.makeText(context, "Chat history & memory cleared", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Clear chat history & memory") }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Language section
        SectionCard(title = "Voice & Language") {
            ExposedDropdownMenuBox(
                expanded = languageExpanded,
                onExpandedChange = { languageExpanded = !languageExpanded }
            ) {
                OutlinedTextField(
                    value = settings.languageDisplayName(),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Response Language") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = languageExpanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth()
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

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Speech-to-Text and Text-to-Speech follow this language. If a device voice pack is missing, Jarvis falls back to the device default and shows a message. Install voice packs in Android Settings → Languages & input → Text-to-speech output.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = autoSpeak, onCheckedChange = {
                    autoSpeak = it
                    viewModel.saveSettings(settings.copy(autoSpeak = it))
                })
                Text("Automatically speak replies")
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = autoStart, onCheckedChange = {
                    autoStart = it
                    viewModel.saveSettings(settings.copy(autoStartService = it))
                    if (it) viewModel.startService() else viewModel.stopService()
                })
                Text("Start background service on app launch")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Permissions section
        SectionCard(title = "Permissions & Background") {
            Text(
                text = "Accessibility status: ${if (uiState.accessibilityEnabled) "ENABLED" else "DISABLED"}",
                color = if (uiState.accessibilityEnabled) Color(0xFF8BC34A) else Color(0xFFFF8A80),
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = { JarvisAccessibilityService.openAccessibilitySettings(context) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Open Accessibility Settings") }

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { JarvisAccessibilityService.openOverlaySettings(context) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Open Overlay Permission Settings") }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Floating bubble: Not enabled by default. To add one, implement a floating overlay using SYSTEM_ALERT_WINDOW on top of this service. Enable overlay permission only if you use the bubble.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))
            Row {
                Button(onClick = { viewModel.startService() }, modifier = Modifier.weight(1f)) { Text("Start Service") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = { viewModel.stopService() }, modifier = Modifier.weight(1f)) { Text("Stop Service") }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Safety section
        SectionCard(title = "Safety Note") {
            Text(
                text = "AccessibilityService is for UI automation and accessibility only. It is NOT for real-time competitive gaming, macros, or anti-cheat bypass. Use it for user-requested tasks like launching Free Fire, reading the screen, or tapping a labeled button. You can open Free Fire with: com.dts.freefireth or Free Fire MAX with com.dts.freefiremax.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xCC0E1830)),
        border = BorderStroke(1.dp, Color(0xFF22345C))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}
