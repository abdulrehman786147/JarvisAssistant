package com.jarvis.assistant.ui.screens

import android.widget.Toast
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

    // Reflect auto-detected provider/base URL and model into the editable fields
    LaunchedEffect(uiState.detectedBaseUrl, uiState.detectedModel) {
        uiState.detectedBaseUrl?.takeIf { it.isNotBlank() }?.let { baseUrl = it }
        uiState.detectedModel?.takeIf { it.isNotBlank() }?.let { modelName = it }
    }

    val scrollState = rememberScrollState()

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
                            modelName = modelName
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
                            modelName = modelName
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
