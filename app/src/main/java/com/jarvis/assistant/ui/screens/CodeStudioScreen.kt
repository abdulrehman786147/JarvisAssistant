package com.jarvis.assistant.ui.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.webkit.WebView
import android.widget.Toast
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.jarvis.assistant.MainViewModel
import com.jarvis.assistant.ui.components.JarvisSectionCard
import com.jarvis.assistant.ui.components.JarvisSubScreen

/**
 * AI Code Studio: describe any website / mini-app and Jarvis writes a complete
 * single-file HTML app (HTML + CSS + JS) and previews it live inside the app.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CodeStudioScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var prompt by remember { mutableStateOf("") }

    val examples = listOf(
        "Login page" to "Ek beautiful modern login page banao with email/password and validation",
        "Calculator" to "Working calculator app banao",
        "To-Do App" to "Working to-do list app banao with add/complete/delete",
        "Portfolio" to "Mera personal portfolio website banao",
        "Snake Game" to "Playable snake game banao keyboard aur touch controls ke saath",
        "Weather UI" to "Ek beautiful weather dashboard UI banao"
    )

    val webView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            try {
                webView.destroy()
            } catch (_: Exception) {}
        }
    }
    LaunchedEffect(state.codeStudioCode) {
        if (state.codeStudioCode.isNotBlank()) {
            try {
                webView.loadDataWithBaseURL(null, state.codeStudioCode, "text/html", "UTF-8", null)
            } catch (_: Exception) {
                // ignore render failure
            }
        }
    }

    JarvisSubScreen(title = "Code Studio", onBack = onBack) {
        JarvisSectionCard("AI Code Studio 💻") {
            Text(
                text = "Koi bhi website ya mini app bolo — login page, calculator, game, portfolio — Jarvis poora HTML/CSS/JS code likhegi aur yahin live preview dikhega. Bilkul \"Sara AI\" coding demo ki tarah!",
                color = Color(0xFF93A4BE),
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("Kya banana hai?") },
                placeholder = { Text("e.g. Ek pyara sa login page banao...") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                examples.forEach { (label, fullPrompt) ->
                    FilterChip(
                        selected = false,
                        onClick = { prompt = fullPrompt },
                        label = { Text(label, fontSize = 11.sp) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { viewModel.generateCode(prompt) },
                    enabled = prompt.isNotBlank() && !state.codeStudioLoading,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (state.codeStudioLoading) "Code likh rahi hoon..." else "✨ Generate Code")
                }
                if (state.codeStudioCode.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Jarvis code", state.codeStudioCode))
                            Toast.makeText(context, "Code copied!", Toast.LENGTH_SHORT).show()
                        }
                    ) { Text("Copy Code") }
                }
            }

            if (state.codeStudioLoading) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color(0xFF67E8F9)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Jarvis code likh rahi hai... thoda wait karo ✨", color = Color(0xFF67E8F9), fontSize = 13.sp)
                }
            }

            state.codeStudioError?.let { error ->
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

            if (state.settings.apiKey.isBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "⚠️ Code generate karne ke liye pehle Settings me API key add karein.",
                    color = Color(0xFFFBBF24),
                    fontSize = 12.sp
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        JarvisSectionCard("Live Preview") {
            val code = state.codeStudioCode
            if (code.isBlank()) {
                Text(
                    "Abhi koi app generate nahi hui. Upar prompt likh kar \"Generate Code\" dabayein.",
                    color = Color(0xFF93A4BE),
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            } else {
                Text(
                    "Aapka app live preview (${code.length / 1024} KB) — interact bhi kar sakte ho!",
                    color = Color(0xFF67E8F9),
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0xFF24345C), RoundedCornerShape(16.dp))
                ) {
                    AndroidView(
                        factory = { webView },
                        modifier = Modifier.fillMaxWidth().height(380.dp)
                    )
                }
            }
        }
    }
}
