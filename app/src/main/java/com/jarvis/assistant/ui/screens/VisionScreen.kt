package com.jarvis.assistant.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.jarvis.assistant.MainViewModel
import com.jarvis.assistant.ui.components.JarvisSectionCard
import com.jarvis.assistant.ui.components.JarvisSubScreen

/**
 * Live camera vision: capture a photo and let Jarvis actually see it
 * (Gemini multimodal / compatible vision model) and answer warmly.
 */
@Composable
fun VisionScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var question by remember { mutableStateOf("") }
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            viewModel.analyzeImage(bitmap, question)
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
        if (granted) {
            try {
                cameraLauncher.launch(null)
            } catch (_: Exception) {
                // Camera app not available
            }
        }
    }

    JarvisSubScreen(title = "Live Vision", onBack = onBack) {
        JarvisSectionCard("Camera Vision 👁️") {
            Text(
                text = "Camera se photo lo aur Jarvis ko dikhao — wo photo dekh kar batayegi kya hai, kitab/text padhegi, ya aapke sawal ka jawab degi. Bilkul Yesmin AI ki live vision ki tarah.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )

            val image = state.visionImage
            if (image != null) {
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0xFF24345C), RoundedCornerShape(16.dp))
                ) {
                    Image(
                        bitmap = image.asImageBitmap(),
                        contentDescription = "Captured photo",
                        modifier = Modifier.fillMaxWidth().height(220.dp),
                        contentScale = ContentScale.Crop
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                label = { Text("Sawal (optional)") },
                placeholder = { Text("e.g. Isme kya likha hai? / Yeh kya cheez hai?") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        if (cameraGranted) {
                            try {
                                cameraLauncher.launch(null)
                            } catch (_: Exception) {
                                viewModel.clearVision()
                            }
                        } else {
                            permissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    enabled = !state.visionLoading,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (image == null) "📷 Photo Lo & Poocho" else "📷 Nayi Photo Lo")
                }
                if (image != null || state.visionReply != null) {
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            question = ""
                            viewModel.clearVision()
                        },
                        enabled = !state.visionLoading
                    ) { Text("Clear") }
                }
            }

            if (state.visionLoading) {
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color(0xFF67E8F9)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Jarvis photo dekh rahi hai...", color = Color(0xFF67E8F9), fontSize = 13.sp)
                }
            }

            state.visionError?.let { error ->
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xCC3A1F1F))
                        .border(1.dp, Color(0x55F87171), RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Text("❌ $error", color = Color(0xFFFFB4B4), fontSize = 12.sp, lineHeight = 18.sp)
                }
            }

            state.visionReply?.let { reply ->
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xCC101B33))
                        .border(1.dp, Color(0xFF3B4F86), RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Column {
                        Text(
                            "JARVIS",
                            color = Color(0xFF67E8F9),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            reply,
                            color = Color(0xFFE2E8F0),
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                }
            }

            if (state.settings.apiKey.isBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "⚠️ Photo dekhne ke liye pehle Settings me Gemini API key add karein.",
                    color = Color(0xFFFBBF24),
                    fontSize = 12.sp
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Tips") {
            Text(
                "• Saaf roshni me photo lo taake Jarvis clearly dekh sake.\n" +
                    "• Text padhwane ke liye photo close-up lo aur poocho \"Isme kya likha hai?\".\n" +
                    "• Photo aur Jarvis ka jawab chat history me bhi save rehta hai.\n" +
                    "• Jawab sunne ke liye Voice & Audio me auto-speak ON rakhein.",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 19.sp
            )
        }
    }
}
