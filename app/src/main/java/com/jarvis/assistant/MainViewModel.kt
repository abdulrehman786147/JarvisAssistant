package com.jarvis.assistant

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.accessibility.ActionResult
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.ai.JarvisAction
import com.jarvis.assistant.ai.LlmClient
import com.jarvis.assistant.ai.LlmResult
import com.jarvis.assistant.ai.ModelDiscoveryResult
import com.jarvis.assistant.ai.PhoneCommandParser
import com.jarvis.assistant.data.ChatMessage
import com.jarvis.assistant.data.ChatRole
import com.jarvis.assistant.data.ConversationStore
import com.jarvis.assistant.data.ElevenLabsVoices
import com.jarvis.assistant.data.JarvisSettings
import com.jarvis.assistant.data.Languages
import com.jarvis.assistant.data.PlayStoreCatalog
import com.jarvis.assistant.data.SavedWorkspace
import com.jarvis.assistant.data.SettingsStore
import com.jarvis.assistant.data.UsageStats
import com.jarvis.assistant.data.Voices
import com.jarvis.assistant.voice.ListenState
import com.jarvis.assistant.voice.VoiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class UiState(
    val settings: JarvisSettings = JarvisSettings(),
    val messages: List<ChatMessage> = emptyList(),
    val inputText: String = "",
    val listenState: ListenState = ListenState.IDLE,
    val micActive: Boolean = false,
    val partialSpeech: String = "",
    val screenContext: String = "",
    val statusMessage: String = "Ready",
    val micPermissionGranted: Boolean = false,
    val isTestingConnection: Boolean = false,
    val testResult: String? = null,
    val isProcessing: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val isDetectingModels: Boolean = false,
    val modelDetectionMessage: String? = null,
    val detectedBaseUrl: String? = null,
    val detectedModel: String? = null,
    val detectedModels: List<String> = emptyList(),
    val workspaces: List<SavedWorkspace> = emptyList(),
    val memories: List<String> = emptyList(),
    val usage: UsageStats = UsageStats(),
    // Camera / live vision
    val visionImage: Bitmap? = null,
    val visionQuestion: String = "",
    val visionReply: String? = null,
    val visionLoading: Boolean = false,
    val visionError: String? = null,
    // AI Code Studio
    val codeStudioCode: String = "",
    val codeStudioLoading: Boolean = false,
    val codeStudioError: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app: Application = application
    private val settingsStore = SettingsStore.getInstance(application)
    private val conversationStore = ConversationStore.getInstance(application)
    private val llmClient = LlmClient()
    private val voiceManager = VoiceManager(application)
    private var detectJob: Job? = null
    private var chatJob: Job? = null
    private var lastVoiceText: String = ""
    private var lastVoiceAt: Long = 0L

    private val _uiState = MutableStateFlow(UiState(settings = settingsStore.read()))
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settingsStore.settings.collect { s ->
                val prev = _uiState.value.settings
                JarvisAccessibilityService.screenWatchEnabled = s.autoScreenAware
                _uiState.update { st ->
                    val ctx = if (s.autoScreenAware) st.screenContext else ""
                    st.copy(settings = s, screenContext = ctx)
                }
                if (s.wakeWordEnabled != prev.wakeWordEnabled ||
                    (s.wakeWordEnabled && s.language != prev.language)
                ) {
                    syncWakeMode()
                }
            }
        }

        voiceManager.onStateChanged = { state ->
            _uiState.update { st ->
                // Mic keeps running while Jarvis thinks, but the UI should still say
                // "Soch rahi hoon..." until the answer is ready.
                val effective = if (state == ListenState.LISTENING && st.isProcessing) {
                    ListenState.THINKING
                } else state
                val status = when (effective) {
                    ListenState.IDLE -> if (st.micActive) "Sun rahi hoon..." else "Ready"
                    ListenState.LISTENING -> "Sun rahi hoon..."
                    ListenState.THINKING -> "Soch rahi hoon..."
                    ListenState.SPEAKING -> "Bol rahi hoon..."
                    ListenState.ERROR -> st.statusMessage
                }
                st.copy(listenState = effective, statusMessage = status)
            }
        }
        voiceManager.onPartialResult = { partial ->
            _uiState.update { it.copy(partialSpeech = partial) }
        }
        voiceManager.onFinalResult = { text ->
            val clean = text.trim()
            if (clean.isNotBlank()) {
                val now = System.currentTimeMillis()
                val duplicate = clean.equals(lastVoiceText, ignoreCase = true) && now - lastVoiceAt < 1200L
                if (!duplicate) {
                    lastVoiceText = clean
                    lastVoiceAt = now
                    // If she is still thinking, drop the old request and answer the
                    // new sentence right away instead of ignoring the user.
                    if (_uiState.value.isProcessing) chatJob?.cancel()
                    _uiState.update { it.copy(partialSpeech = "", inputText = "") }
                    sendUserMessage(clean, fromVoice = true)
                }
            }
        }
        voiceManager.onError = { err ->
            _uiState.update { st ->
                st.copy(
                    statusMessage = err,
                    listenState = when {
                        st.micActive -> ListenState.LISTENING
                        st.listenState == ListenState.SPEAKING -> ListenState.IDLE
                        else -> ListenState.ERROR
                    }
                )
            }
        }
        voiceManager.onWakeWord = {
            val st = _uiState.value
            if (!st.micActive && st.micPermissionGranted) {
                _uiState.update { it.copy(statusMessage = "\"Hey Jarvis\" suna — sun rahi hoon...") }
                startListening()
            }
        }

        // Keep live screen context in sync with the AccessibilityService observer.
        val initial = settingsStore.read()
        JarvisAccessibilityService.screenWatchEnabled = initial.autoScreenAware
        viewModelScope.launch {
            while (true) {
                val s = settingsStore.read()
                JarvisAccessibilityService.screenWatchEnabled = s.autoScreenAware
                val ctx = if (s.autoScreenAware) JarvisAccessibilityService.freshScreenText() else ""
                _uiState.update { st ->
                    if (st.screenContext != ctx) st.copy(screenContext = ctx) else st
                }
                delay(1500)
            }
        }

        refreshAccessibilityStatus()
        maybeAutoStartService()
        conversationStore.ensureDefaultWorkspaces()
        loadConversation()
        refreshMemoryState()
    }

    private fun refreshMemoryState() {
        _uiState.update {
            it.copy(
                workspaces = conversationStore.loadWorkspaces(),
                memories = conversationStore.loadMemories(),
                usage = conversationStore.loadUsage()
            )
        }
    }

    private fun loadConversation() {
        val saved = conversationStore.loadMessages()
        if (saved.isNotEmpty()) {
            _uiState.update { it.copy(messages = saved) }
        } else {
            addSystemGreeting()
        }
    }

    private fun persistMessages() {
        conversationStore.saveMessages(_uiState.value.messages)
    }

    fun clearMemory() {
        conversationStore.clearAll()
        _uiState.update { it.copy(messages = emptyList(), statusMessage = "Memory cleared.") }
        addSystemGreeting()
        refreshMemoryState()
    }

    /** Starts a fresh chat (keeps persistent personal memories). */
    fun newChat() {
        voiceManager.stopSpeaking()
        voiceManager.stopListening()
        conversationStore.incrementChatsStarted()
        _uiState.update {
            it.copy(
                messages = emptyList(),
                inputText = "",
                partialSpeech = "",
                micActive = false,
                listenState = ListenState.IDLE,
                statusMessage = "New chat"
            )
        }
        addSystemGreeting()
        refreshMemoryState()
    }

    fun setDarkMode(enabled: Boolean) {
        settingsStore.save(settingsStore.read().copy(darkMode = enabled))
        _uiState.update { it.copy(statusMessage = if (enabled) "Dark mode on" else "Dark mode off") }
    }

    fun updateProfile(name: String, nickname: String) {
        settingsStore.save(
            settingsStore.read().copy(
                profileName = name.trim(),
                profileNickname = nickname.trim()
            )
        )
        _uiState.update { it.copy(statusMessage = "Profile saved") }
    }

    fun updateVoiceSettings(autoSpeak: Boolean? = null, pitch: Float? = null, rate: Float? = null) {
        val cur = settingsStore.read()
        settingsStore.save(
            cur.copy(
                autoSpeak = autoSpeak ?: cur.autoSpeak,
                voicePitch = pitch ?: cur.voicePitch,
                voiceRate = rate ?: cur.voiceRate
            )
        )
    }

    /** Selects one of the built-in voice presets (sweet / soft / bright). */
    fun setVoicePreset(presetKey: String) {
        val voice = Voices.byKey(presetKey)
        val cur = settingsStore.read()
        settingsStore.save(
            cur.copy(
                voicePreset = voice.key,
                voicePitch = voice.pitch,
                voiceRate = voice.rate
            )
        )
        _uiState.update { it.copy(statusMessage = "Voice: ${voice.label}") }
    }

    fun setElevenLabsEnabled(enabled: Boolean) {
        settingsStore.save(settingsStore.read().copy(elevenLabsEnabled = enabled))
        _uiState.update {
            it.copy(statusMessage = if (enabled) "ElevenLabs voice ON" else "Built-in voice ON")
        }
    }

    fun saveElevenLabsKey(key: String) {
        val clean = key.trim()
        settingsStore.save(
            settingsStore.read().copy(
                elevenLabsApiKey = clean,
                elevenLabsEnabled = if (clean.isBlank()) false else true
            )
        )
        _uiState.update {
            it.copy(statusMessage = if (clean.isBlank()) "ElevenLabs key cleared" else "ElevenLabs key saved")
        }
    }

    fun setElevenLabsVoice(voiceId: String) {
        val voice = ElevenLabsVoices.byId(voiceId)
        settingsStore.save(settingsStore.read().copy(elevenLabsVoiceId = voice.id))
        _uiState.update { it.copy(statusMessage = "ElevenLabs voice: ${voice.label}") }
    }

    fun clearElevenLabsKey() {
        settingsStore.save(
            settingsStore.read().copy(
                elevenLabsApiKey = "",
                elevenLabsEnabled = false
            )
        )
        _uiState.update { it.copy(statusMessage = "ElevenLabs key removed from device.") }
    }

    fun setAutoScreenAware(enabled: Boolean) {
        settingsStore.save(settingsStore.read().copy(autoScreenAware = enabled))
        JarvisAccessibilityService.setScreenWatch(enabled)
        _uiState.update {
            it.copy(
                screenContext = if (enabled) it.screenContext else "",
                statusMessage = if (enabled) "Screen awareness ON — Jarvis dekh rahi hai" else "Screen awareness OFF"
            )
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        val updated = settingsStore.read().copy(wakeWordEnabled = enabled)
        settingsStore.save(updated)
        _uiState.update {
            it.copy(
                settings = updated,
                statusMessage = if (enabled) "\"Hey Jarvis\" wake word ON" else "Wake word OFF"
            )
        }
        syncWakeMode()
    }

    private fun syncWakeMode() {
        val st = _uiState.value
        if (!st.settings.wakeWordEnabled) {
            voiceManager.stopWakeMode()
        } else if (st.micPermissionGranted && !st.micActive) {
            voiceManager.startWakeMode(st.settings.language)
        }
    }

    fun setMood(moodKey: String) {
        settingsStore.save(settingsStore.read().copy(mood = moodKey))
        _uiState.update { it.copy(statusMessage = "Mood: $moodKey") }
    }

    fun testVoice() {
        val s = settingsStore.read()
        voiceManager.speak(
            "Assalam o alaikum jaan! Main Jarvis hoon, tumhari pyari AI companion. Kaisi ho tum? Aaj tumhara din kaisa gaya?",
            s.language,
            s.voicePitch,
            s.voiceRate,
            s.voicePreset,
            s.elevenLabsEnabled,
            s.elevenLabsApiKey,
            s.elevenLabsVoiceId
        )
    }

    fun setMemoryEnabled(enabled: Boolean) {
        settingsStore.save(settingsStore.read().copy(memoryEnabled = enabled))
        _uiState.update { it.copy(statusMessage = if (enabled) "Personal memory ON" else "Personal memory OFF") }
    }

    fun setUrlActionsEnabled(enabled: Boolean) {
        settingsStore.save(settingsStore.read().copy(allowUrlActions = enabled))
        _uiState.update { it.copy(statusMessage = if (enabled) "Web actions ON" else "Web actions OFF") }
    }

    fun clearApiKey() {
        settingsStore.save(settingsStore.read().copy(apiKey = "", availableModels = emptyList()))
        _uiState.update {
            it.copy(
                detectedModel = null,
                detectedModels = emptyList(),
                detectedBaseUrl = null,
                modelDetectionMessage = null,
                testResult = null,
                statusMessage = "API key removed from device."
            )
        }
    }

    fun addWorkspace(title: String, prompt: String) {
        val p = prompt.trim()
        if (p.isBlank()) return
        val t = title.trim().ifBlank { "Workspace" }
        val all = conversationStore.loadWorkspaces().toMutableList()
        all.add(SavedWorkspace(title = t, prompt = p))
        conversationStore.saveWorkspaces(all)
        refreshMemoryState()
    }

    fun deleteWorkspace(index: Int) {
        val all = conversationStore.loadWorkspaces().toMutableList()
        if (index in all.indices) {
            all.removeAt(index)
            conversationStore.saveWorkspaces(all)
            refreshMemoryState()
        }
    }

    fun runWorkspace(index: Int) {
        val ws = conversationStore.loadWorkspaces().getOrNull(index) ?: return
        _uiState.update { it.copy(inputText = "") }
        sendUserMessage(ws.prompt)
    }

    fun analyzeImage(bitmap: Bitmap, question: String) {
        val settings = settingsStore.read()
        if (!settings.isConfigured()) {
            _uiState.update {
                it.copy(visionError = "API key missing. Open Settings and paste your API key first.")
            }
            return
        }
        val q = question.trim()
        _uiState.update {
            it.copy(
                visionImage = bitmap,
                visionQuestion = q,
                visionReply = null,
                visionError = null,
                visionLoading = true,
                isProcessing = true
            )
        }
        viewModelScope.launch {
            val base64 = withContext(Dispatchers.Default) { bitmapToBase64Jpeg(bitmap) }
            val memories = if (settings.memoryEnabled) conversationStore.loadMemories() else emptyList()
            when (val result = llmClient.analyzeImage(settings, base64, q, memories)) {
                is LlmResult.Success -> {
                    applyModelSwitch(settings, result.modelUsed)
                    val reply = result.action.reply.ifBlank { "Yeh photo dekh kar mujhe yeh laga." }
                    conversationStore.incrementUserMessages()
                    val userMsg = ChatMessage(
                        role = ChatRole.USER,
                        text = if (q.isBlank()) "📷 Photo dekho" else "📷 $q"
                    )
                    _uiState.update {
                        it.copy(
                            visionLoading = false,
                            visionReply = reply,
                            visionError = null,
                            messages = it.messages + userMsg
                        )
                    }
                    persistMessages()
                    appendAssistant(reply, speak = settings.autoSpeak, actionSummary = "vision -> ok", language = settings.language)
                    speakOrListen(settings, reply, settings.language)
                }
                is LlmResult.Error -> {
                    _uiState.update {
                        it.copy(visionLoading = false, visionError = result.message)
                    }
                    resumeOrError(result.message)
                }
            }
        }
    }

    fun clearVision() {
        _uiState.update {
            it.copy(visionImage = null, visionQuestion = "", visionReply = null, visionError = null)
        }
    }

    fun generateCode(prompt: String) {
        val p = prompt.trim()
        if (p.isBlank()) return
        val settings = settingsStore.read()
        if (!settings.isConfigured()) {
            _uiState.update {
                it.copy(codeStudioError = "API key missing. Open Settings and paste your API key first.")
            }
            return
        }
        _uiState.update { it.copy(codeStudioLoading = true, codeStudioError = null) }
        viewModelScope.launch {
            when (val result = llmClient.generateHtml(settings, p)) {
                is LlmResult.Success -> {
                    applyModelSwitch(settings, result.modelUsed)
                    _uiState.update {
                        it.copy(
                            codeStudioLoading = false,
                            codeStudioCode = result.action.reply,
                            codeStudioError = null
                        )
                    }
                    _uiState.update { it.copy(statusMessage = "Code tayyar hai ✨") }
                }
                is LlmResult.Error -> {
                    _uiState.update {
                        it.copy(codeStudioLoading = false, codeStudioError = result.message)
                    }
                }
            }
        }
    }

    private fun bitmapToBase64Jpeg(bitmap: Bitmap): String {
        val maxDim = 768
        val scaled = if (bitmap.width > maxDim || bitmap.height > maxDim) {
            val ratio = maxDim.toFloat() / maxOf(bitmap.width, bitmap.height)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else bitmap
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
        return android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
    }

    fun resetUsageStats() {
        conversationStore.resetUsage()
        refreshMemoryState()
    }

    private fun addSystemGreeting() {
        val s = settingsStore.read()
        val configured = s.isConfigured()
        val msg = if (configured) {
            "Hi jaan! Main Jarvis hoon — tumhari apni AI girlfriend aur assistant. Kuch bhi poocho ya bolo, main sun rahi hoon 😊"
        } else {
            "Hi jaan! Main Jarvis hoon. Pehle Settings me apna API key daal do (Gemini ya OpenAI-compatible), phir main tumse baat shuru karti hoon."
        }
        _uiState.update { it.copy(messages = listOf(ChatMessage(role = ChatRole.ASSISTANT, text = msg))) }
        persistMessages()
    }

    private fun maybeAutoStartService() {
        val s = settingsStore.read()
        if (s.autoStartService) {
            JarvisService.start(app)
        }
    }

    fun refreshAccessibilityStatus() {
        _uiState.update { it.copy(accessibilityEnabled = JarvisAccessibilityService.isEnabled()) }
    }

    fun onMicPermissionResult(granted: Boolean) {
        _uiState.update { it.copy(micPermissionGranted = granted) }
        if (!granted) {
            _uiState.update { it.copy(statusMessage = "Microphone permission is required for voice input.") }
        } else {
            syncWakeMode()
        }
    }

    fun onInputChanged(text: String) {
        _uiState.update { it.copy(inputText = text) }
    }

    fun setLanguage(language: String) {
        settingsStore.updateLanguage(language)
        _uiState.update { it.copy(statusMessage = "Language set to ${languageLabel(language)}") }
    }

    fun saveSettings(settings: JarvisSettings) {
        settingsStore.save(settings)
        _uiState.update { it.copy(settings = settings, testResult = null, statusMessage = "Settings saved.") }
        if (settings.autoStartService) {
            JarvisService.start(app)
        }
    }

    /**
     * Called whenever the API key field changes (debounced). Detects the provider from the key,
     * fetches the available models, and auto-selects the best one. The rest are kept as a
     * fallback chain for automatic switching when a model is busy/rate-limited.
     */
    fun autoDetectFromApiKey(apiKey: String, baseUrl: String, force: Boolean = false) {
        detectJob?.cancel()
        val key = apiKey.trim()
        if (key.isBlank() || (!force && key.length < 12)) return
        detectJob = viewModelScope.launch {
            if (!force) delay(900)
            _uiState.update {
                it.copy(isDetectingModels = true, modelDetectionMessage = "Detecting provider & best model...")
            }
            when (val result = llmClient.discoverModels(key, baseUrl)) {
                is ModelDiscoveryResult.Success -> {
                    val best = result.models.firstOrNull()
                    _uiState.update {
                        it.copy(
                            isDetectingModels = false,
                            detectedBaseUrl = result.baseUrl,
                            detectedModel = best,
                            detectedModels = result.models,
                            modelDetectionMessage = if (best != null) {
                                "✅ ${result.provider}: auto-selected $best (${result.models.size} models available for auto-fallback)"
                            } else {
                                "No models available for this key."
                            }
                        )
                    }
                    if (best != null) {
                        val current = settingsStore.read()
                        val updated = current.copy(
                            apiKey = key,
                            baseUrl = result.baseUrl,
                            modelName = best,
                            availableModels = result.models
                        )
                        settingsStore.save(updated)
                        _uiState.update { it.copy(settings = updated, statusMessage = "Model auto-selected: $best") }
                    }
                }
                is ModelDiscoveryResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isDetectingModels = false,
                            modelDetectionMessage = "⚠️ Auto-detect failed: ${result.message}"
                        )
                    }
                }
            }
        }
    }

    fun testConnection(settings: JarvisSettings) {
        // Save first so the test uses the latest values
        settingsStore.save(settings)
        _uiState.update { it.copy(isTestingConnection = true, testResult = null, statusMessage = "Testing connection...") }
        viewModelScope.launch {
            when (val result = llmClient.testConnection(settings)) {
                is LlmResult.Success -> {
                    val switched = applyModelSwitch(settings, result.modelUsed)
                    _uiState.update {
                        it.copy(
                            isTestingConnection = false,
                            testResult = "✅ Connection OK" +
                                (if (result.modelUsed.isNotBlank()) " (model: ${result.modelUsed})" else "") +
                                ". Model replied: ${result.action.reply}",
                            statusMessage = if (switched != null) "Switched to ${switched} (previous model busy)" else "Connection OK"
                        )
                    }
                }
                is LlmResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isTestingConnection = false,
                            testResult = "❌ ${result.message}",
                            statusMessage = "Connection failed"
                        )
                    }
                }
            }
        }
    }

    /**
     * If the model that actually answered differs from the configured one, remember it as the
     * new active model (and put it first in the fallback chain). Returns the new model name or null.
     */
    private fun applyModelSwitch(settings: JarvisSettings, modelUsed: String): String? {
        val used = modelUsed.trim()
        if (used.isBlank() || used == settings.modelName.trim()) return null
        val updated = settings.copy(
            modelName = used,
            availableModels = (listOf(used) + settings.availableModels.filter { it != used }).distinct()
        )
        settingsStore.save(updated)
        _uiState.update {
            it.copy(
                settings = updated,
                detectedModel = used,
                detectedModels = updated.availableModels,
                modelDetectionMessage = "Auto-switched to $used (previous model was busy/rate-limited)"
            )
        }
        return used
    }

    fun startListening() {
        val state = _uiState.value
        if (!state.micPermissionGranted) {
            _uiState.update { it.copy(statusMessage = "Microphone permission not granted.") }
            return
        }
        _uiState.update {
            it.copy(
                partialSpeech = "",
                micActive = true,
                listenState = ListenState.LISTENING,
                statusMessage = "Sun rahi hoon..."
            )
        }
        voiceManager.startListening(state.settings.language)
    }

    fun stopListening() {
        voiceManager.stopListening()
        _uiState.update {
            it.copy(
                micActive = false,
                partialSpeech = "",
                listenState = if (it.listenState == ListenState.SPEAKING) ListenState.SPEAKING else ListenState.IDLE,
                statusMessage = if (it.listenState == ListenState.SPEAKING) "Bol rahi hoon..." else "Ready"
            )
        }
        syncWakeMode()
    }

    fun stopSpeaking() {
        voiceManager.stopSpeaking()
        if (_uiState.value.micActive) {
            _uiState.update { it.copy(listenState = ListenState.LISTENING, statusMessage = "Sun rahi hoon...") }
        }
    }

    fun sendCurrentInput() {
        val text = _uiState.value.inputText.trim()
        if (text.isBlank()) return
        _uiState.update { it.copy(inputText = "") }
        sendUserMessage(text)
    }

    fun sendQuickCommand(text: String) {
        _uiState.update { it.copy(inputText = "") }
        sendUserMessage(text)
    }

    private fun sendUserMessage(text: String, fromVoice: Boolean = false) {
        val settings = settingsStore.read()
        // A new sentence always wins: stop any previous LLM request so Jarvis can
        // answer the latest thing the user said without waiting.
        chatJob?.cancel()
        // Voice input is intentionally NOT shown as written text in the UI (like Gemini voice mode),
        // but it stays in the hidden history so Jarvis remembers the conversation context.
        val userMsg = ChatMessage(role = ChatRole.USER, text = text, hidden = fromVoice)
        _uiState.update {
            it.copy(
                messages = it.messages + userMsg,
                isProcessing = true,
                partialSpeech = "",
                listenState = ListenState.THINKING,
                statusMessage = "Soch rahi hoon..."
            )
        }
        // Mic intentionally keeps listening while she thinks, so the user can
        // interrupt or add something without pressing the mic again.
        conversationStore.incrementUserMessages()
        persistMessages()

        // FAST PATH: clear phone-control commands run instantly, without waiting for the LLM.
        // Also means phone control still works even before an API key is added.
        val localAction = PhoneCommandParser.parse(text)
        if (localAction != null && PhoneCommandParser.isSimpleCommand(text)) {
            val withReply = localAction.copy(
                reply = localAction.reply.ifBlank { localCommandReply(localAction.action, text) }
            )
            handleAction(withReply)
            return
        }

        if (!settings.isConfigured()) {
            val err = "API key is missing. Open Settings, paste your API key, set base URL/model, then tap Test Connection."
            appendAssistant(err, speak = false)
            resumeOrError(err)
            return
        }

        chatJob = viewModelScope.launch {
            // Exclude the current user message because it is passed separately to the LLM.
            val history = _uiState.value.messages.dropLast(1)
            val memories = if (settings.memoryEnabled) conversationStore.loadMemories() else emptyList()
            val screenCtx = if (settings.autoScreenAware) {
                JarvisAccessibilityService.freshScreenText().take(800)
            } else ""
            when (val result = llmClient.send(settings, history, text, memories, screenCtx)) {
                is LlmResult.Success -> {
                    applyModelSwitch(settings, result.modelUsed)
                    handleAction(maybeFixAction(text, result.action, settings))
                }
                is LlmResult.Error -> {
                    appendAssistant("Error: ${result.message}", speak = false)
                    resumeOrError(result.message)
                }
            }
        }
    }

    /** If mic session is active, keep listening; otherwise show the error state. */
    private fun resumeOrError(message: String) {
        val s = settingsStore.read()
        if (_uiState.value.micActive) {
            voiceManager.resumeRecognition(s.language)
            _uiState.update {
                it.copy(
                    isProcessing = false,
                    listenState = ListenState.LISTENING,
                    statusMessage = "Sun rahi hoon..."
                )
            }
        } else {
            _uiState.update {
                it.copy(isProcessing = false, listenState = ListenState.ERROR, statusMessage = message)
            }
        }
    }

    /**
     * Combines the deterministic install fix and fast local phone-command parser:
     * if the model mis-parses a clear device command (especially as speak_only), the
     * local parser's specific action is used so the phone actually gets controlled.
     */
    private fun maybeFixAction(
        userText: String,
        action: JarvisAction,
        settings: JarvisSettings
    ): JarvisAction {
        val fixedInstall = maybeFixInstallAction(userText, action, settings)
        val a = fixedInstall.action.lowercase()
        val local = PhoneCommandParser.parse(userText)
        if (local != null) {
            if (a.isBlank() || a == "speak_only") {
                return fixedInstall.copy(
                    action = local.action,
                    target = local.target,
                    reply = fixedInstall.reply.ifBlank {
                        localCommandReply(local.action, userText)
                    }
                )
            }
            // Generic wrong guesses (open_app/open_url) for a clear special command
            // like volume, call, wifi panel, timer, etc. are corrected.
            if ((a == "open_app" || a == "open_url") &&
                local.action !in setOf("open_app", "install_app", "open_url") &&
                PhoneCommandParser.isSimpleCommand(userText)
            ) {
                return fixedInstall.copy(action = local.action, target = local.target)
            }
        }
        return fixedInstall
    }

    /** Short warm reply for commands executed on the instant local fast path. */
    private fun localCommandReply(actionName: String, userText: String): String {
        val lower = userText.lowercase()
        val romanUrduWords = listOf(
            "karo", "kar", "kro", "kholo", "lagao", "baje", "lo", "chalao", "jao",
            "bhejo", "band", "chalu", "hai", "mujhe", "mera", "meri", "awaaz",
            "awaz", "kam", "zyada", "tez", "dheema", "batti", "roshni", "wapas",
            "sunao", "dikhao", "batao", "karde", "dedo", "laga", "chala"
        )
        val english = lower.split(Regex("\\s+")).none { it in romanUrduWords }
        return if (english) {
            when (actionName) {
                "install_app" -> "Sure jaan, installing it from Play Store now ✨"
                "open_app" -> "Opening it for you, jaan 😊"
                "screenshot" -> "Screenshot taken 📸"
                "flashlight" -> "Flashlight toggled ✨"
                "volume" -> "Volume adjusted 🎵"
                "brightness" -> "Brightness adjusted ✨"
                "media_control" -> "Done, jaan 🎵"
                "set_alarm" -> "Alarm set ⏰"
                "set_timer" -> "Timer set ⏱️"
                "dial" -> "Opening the dialer, jaan 📞"
                "compose_sms" -> "Opening your messaging app 💬"
                "whatsapp" -> "Opening WhatsApp, jaan 💬"
                "navigate" -> "Opening directions, jaan 🗺️"
                "lock_screen" -> "Locking the phone now 🥺"
                "home" -> "Going home, jaan 😊"
                "back" -> "Going back, jaan"
                "recents" -> "Here are your recent apps"
                "notifications" -> "Opening notifications"
                "quick_settings" -> "Opening quick settings"
                "open_panel" -> "Opening the Wi-Fi panel ✨"
                "open_settings" -> "Opening Settings"
                "uninstall_app" -> "Opening the uninstall screen"
                "app_info" -> "Opening app info"
                "share_text" -> "Opening the share menu"
                else -> "Done, jaan 😊"
            }
        } else {
            when (actionName) {
                "install_app" -> "Haan jaan, Play Store se install kar rahi hoon ✨ Ek second."
                "open_app" -> "Haan jaan, abhi khol rahi hoon 😊"
                "screenshot" -> "Screenshot le liya, jaan 📸"
                "flashlight" -> "Flashlight set kar diya, jaan ✨"
                "volume" -> "Volume set kar diya, jaan 🎵"
                "brightness" -> "Brightness set kar di, jaan ✨"
                "media_control" -> "Ho gaya, jaan 🎵"
                "set_alarm" -> "Alarm lag gaya, jaan ⏰"
                "set_timer" -> "Timer lag gaya, jaan ⏱️"
                "dial" -> "Dialer khol rahi hoon, jaan 📞"
                "compose_sms" -> "Message app khol rahi hoon, jaan 💬"
                "whatsapp" -> "WhatsApp khol rahi hoon, jaan 💬"
                "navigate" -> "Maps me directions khol rahi hoon, jaan 🗺️"
                "lock_screen" -> "Phone lock kar diya, jaan 🥺"
                "home" -> "Home screen par aa gayi, jaan 😊"
                "back" -> "Back kar diya, jaan"
                "recents" -> "Recent apps khol diye, jaan"
                "notifications" -> "Notifications khol diye, jaan"
                "quick_settings" -> "Quick settings khol diye, jaan"
                "open_panel" -> "Wi-Fi panel khol diya, jaan ✨"
                "open_settings" -> "Settings khol di, jaan"
                "uninstall_app" -> "Uninstall screen khol di, jaan"
                "app_info" -> "App info khol di, jaan"
                "share_text" -> "Share menu khol diya, jaan"
                else -> "Ho gaya, jaan 😊"
            }
        }
    }

    /**
     * Makes sure "Play Store khol kar Free Fire install karo" always becomes an
     * install_app action even if the model replied with speak_only/open_app.
     */
    private fun maybeFixInstallAction(
        userText: String,
        action: JarvisAction,
        settings: JarvisSettings
    ): JarvisAction {
        val lower = userText.lowercase()
        val wantsInstall = lower.contains("install") || lower.contains("download") ||
            lower.contains("ڈاؤن لوڈ") || lower.contains("انسٹال")
        if (!wantsInstall) return action

        val targetLower = action.target?.trim()?.lowercase().orEmpty()
        val storeTarget = targetLower.contains("vending") || targetLower.contains("play store") ||
            targetLower.contains("playstore") || targetLower.contains("google play")
        val appName = PlayStoreCatalog.extractKnownApp(userText)
            ?: action.target?.trim()?.takeIf { it.isNotBlank() && !storeTarget }
            ?: return action

        val a = action.action.lowercase()
        val isInstall = a in setOf("install_app", "play_store_install", "install_from_play_store", "open_play_store")
        val canOverride = a.isBlank() || a == "speak_only" || isInstall || a == "open_app" || a == "open_url"
        if (!canOverride) return action

        val display = PlayStoreCatalog.canonicalName(appName)
        val defaultReply = if (settings.language == "en") {
            "Sure jaan, installing $display from Play Store now ✨ Hang on a second."
        } else {
            "Haan jaan, Play Store se $display install kar rahi hoon ✨ Thoda wait karo."
        }
        val keepReply = a == "install_app" && action.reply.isNotBlank()
        return action.copy(
            action = "install_app",
            target = display,
            reply = if (keepReply) action.reply else defaultReply
        )
    }

    private fun handleAction(action: JarvisAction) {
        val settings = settingsStore.read()
        val replyText = action.reply.ifBlank { "Done." }
        val actionName = action.action.lowercase()

        // Save personal facts the model wants to remember forever
        if (!action.remember.isNullOrBlank() && settings.memoryEnabled) {
            conversationStore.addMemory(action.remember)
        }

        // Execute device action if needed
        val actionResult: ActionResult? = when (actionName) {
            "open_app", "install_app", "play_store_install", "install_from_play_store",
            "open_play_store", "open_play_store_home", "uninstall_app", "app_info",
            "click_text", "tap", "long_press", "scroll", "scroll_down", "scroll_up",
            "swipe", "type_text", "back", "home", "recents", "recent_apps",
            "notifications", "notification_shade", "quick_settings", "volume",
            "media_control", "media", "flashlight", "torch", "brightness",
            "lock_screen", "screenshot", "power_menu", "open_settings", "open_panel",
            "dial", "call", "compose_sms", "send_sms", "whatsapp", "send_whatsapp",
            "email", "send_email", "navigate", "maps", "navigation", "set_alarm",
            "alarm", "set_timer", "timer", "share_text", "share", "read_screen" -> {
                executeDeviceAction(actionName, action.target)
            }
            "open_url" -> if (settings.allowUrlActions) {
                openUrl(action.target)
            } else {
                ActionResult(false, "Browser/web actions are turned off in Connected Integrations.")
            }
            else -> null
        }

        if (actionResult != null) {
            conversationStore.incrementActionsPerformed()
        }

        val finalReply = when {
            actionName == "read_screen" && actionResult != null && actionResult.success -> {
                // Feed screen text back to LLM for a natural summary? For simplicity, summarize locally by asking LLM next time.
                // We include the screen content in the reply so the user sees it and TTS reads a short version.
                val screenText = actionResult.message
                val short = if (screenText.length > 500) screenText.take(500) + "..." else screenText
                if (replyText.contains("read", ignoreCase = true) || replyText.contains("screen", ignoreCase = true) || replyText.length < 20) {
                    "Screen text: $short"
                } else {
                    replyText + "\n\nScreen text: $short"
                }
            }
            actionResult != null && !actionResult.success -> {
                "$replyText\n\n(Action failed: ${actionResult.message})"
            }
            actionResult != null && actionResult.success -> {
                replyText
            }
            else -> replyText
        }

        val actionSummary = if (actionResult != null) {
            "${actionName}(${action.target ?: ""}) -> ${if (actionResult.success) "ok" else "failed"}"
        } else null

        appendAssistant(finalReply, speak = settings.autoSpeak, actionSummary = actionSummary, language = action.language)
        speakOrListen(settings, finalReply, action.language)
    }

    private fun speakOrListen(settings: JarvisSettings, text: String, language: String?) {
        if (settings.autoSpeak) {
            _uiState.update { it.copy(isProcessing = false) }
            val speakLang = if (language.isNullOrBlank()) settings.language else bcpToShort(language)
            voiceManager.speak(
                text,
                speakLang,
                settings.voicePitch,
                settings.voiceRate,
                settings.voicePreset,
                settings.elevenLabsEnabled,
                settings.elevenLabsApiKey,
                settings.elevenLabsVoiceId
            )
        } else if (_uiState.value.micActive) {
            // Continuous mic: resume listening right away after replying silently.
            voiceManager.resumeRecognition(settings.language)
            _uiState.update {
                it.copy(
                    isProcessing = false,
                    listenState = ListenState.LISTENING,
                    statusMessage = "Sun rahi hoon..."
                )
            }
        } else {
            _uiState.update {
                it.copy(isProcessing = false, listenState = ListenState.IDLE, statusMessage = "Ready")
            }
        }
    }

    private fun executeDeviceAction(action: String, target: String?): ActionResult {
        refreshAccessibilityStatus()
        val service = JarvisAccessibilityService.instance
        if (service == null) {
            return ActionResult(
                false,
                "Accessibility service is not enabled. Open Settings and enable 'Jarvis Assistant' in Accessibility."
            )
        }
        return try {
            service.performAction(action, target)
        } catch (e: Exception) {
            ActionResult(false, "Action error: ${e.message}")
        }
    }

    private fun openUrl(target: String?): ActionResult {
        val raw = target?.trim().orEmpty()
        if (raw.isBlank()) return ActionResult(false, "No URL provided to open.")
        val fixed = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(fixed)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(intent)
            ActionResult(true, "Opened $fixed")
        } catch (e: Exception) {
            ActionResult(false, "Could not open URL: ${e.message}")
        }
    }

    private fun appendAssistant(text: String, speak: Boolean, actionSummary: String? = null, language: String? = null) {
        conversationStore.incrementAssistantReplies()
        val msg = ChatMessage(role = ChatRole.ASSISTANT, text = text, actionSummary = actionSummary)
        _uiState.update { it.copy(messages = it.messages + msg) }
        persistMessages()
        refreshMemoryState()
    }

    private fun bcpToShort(tag: String): String {
        val code = Languages.codeForBcp47(tag)
        return if (code == "auto") "auto" else code
    }

    private fun languageLabel(code: String): String = Languages.labelFor(code)

    fun startService() {
        JarvisService.start(app)
        _uiState.update { it.copy(statusMessage = "Jarvis background service started.") }
    }

    fun stopService() {
        JarvisService.stop(app)
        _uiState.update { it.copy(statusMessage = "Jarvis background service stopped.") }
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.shutdown()
    }
}
