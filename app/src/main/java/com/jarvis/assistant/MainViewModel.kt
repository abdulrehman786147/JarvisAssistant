package com.jarvis.assistant

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.accessibility.ActionResult
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.ai.JarvisAction
import com.jarvis.assistant.ai.LlmClient
import com.jarvis.assistant.ai.LlmResult
import com.jarvis.assistant.ai.ModelDiscoveryResult
import com.jarvis.assistant.data.ChatMessage
import com.jarvis.assistant.data.ChatRole
import com.jarvis.assistant.data.ConversationStore
import com.jarvis.assistant.data.JarvisSettings
import com.jarvis.assistant.data.Languages
import com.jarvis.assistant.data.SavedWorkspace
import com.jarvis.assistant.data.SettingsStore
import com.jarvis.assistant.data.UsageStats
import com.jarvis.assistant.voice.ListenState
import com.jarvis.assistant.voice.VoiceManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UiState(
    val settings: JarvisSettings = JarvisSettings(),
    val messages: List<ChatMessage> = emptyList(),
    val inputText: String = "",
    val listenState: ListenState = ListenState.IDLE,
    val partialSpeech: String = "",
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
    val usage: UsageStats = UsageStats()
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app: Application = application
    private val settingsStore = SettingsStore.getInstance(application)
    private val conversationStore = ConversationStore.getInstance(application)
    private val llmClient = LlmClient()
    private val voiceManager = VoiceManager(application)
    private var detectJob: Job? = null

    private val _uiState = MutableStateFlow(UiState(settings = settingsStore.read()))
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settingsStore.settings.collect { s ->
                _uiState.update { it.copy(settings = s) }
            }
        }

        voiceManager.onStateChanged = { state ->
            _uiState.update {
                it.copy(
                    listenState = state,
                    statusMessage = when (state) {
                        ListenState.IDLE -> "Ready"
                        ListenState.LISTENING -> "Listening..."
                        ListenState.THINKING -> "Thinking..."
                        ListenState.SPEAKING -> "Speaking..."
                        ListenState.ERROR -> it.statusMessage
                    }
                )
            }
        }
        voiceManager.onPartialResult = { partial ->
            _uiState.update { it.copy(partialSpeech = partial) }
        }
        voiceManager.onFinalResult = { text ->
            _uiState.update { it.copy(partialSpeech = "", inputText = text) }
            sendUserMessage(text)
        }
        voiceManager.onError = { err ->
            _uiState.update {
                it.copy(
                    statusMessage = err,
                    listenState = if (it.listenState == ListenState.SPEAKING) ListenState.IDLE else ListenState.ERROR
                )
            }
        }

        refreshAccessibilityStatus()
        maybeAutoStartService()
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
        conversationStore.incrementChatsStarted()
        _uiState.update {
            it.copy(
                messages = emptyList(),
                inputText = "",
                partialSpeech = "",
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

    fun updateElevenLabs(apiKey: String, voiceId: String) {
        val cur = settingsStore.read()
        settingsStore.save(
            cur.copy(
                elevenLabsApiKey = apiKey.trim(),
                elevenLabsVoiceId = voiceId.trim().ifBlank { "EXAVITQu4vr4xnSDxMaL" }
            )
        )
        _uiState.update {
            it.copy(
                statusMessage = if (apiKey.isBlank()) "Using best Android female voice"
                else "ElevenLabs premium voice enabled"
            )
        }
    }

    fun setMood(moodKey: String) {
        settingsStore.save(settingsStore.read().copy(mood = moodKey))
        _uiState.update { it.copy(statusMessage = "Mood: $moodKey") }
    }

    fun testVoice() {
        val s = settingsStore.read()
        voiceManager.speak(
            "Assalam o alaikum jaan! Main Jarvis hoon, tumhari pyari AI companion. Kaisi ho tum?",
            s.language,
            s.voicePitch,
            s.voiceRate,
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
        _uiState.update { it.copy(partialSpeech = "", listenState = ListenState.LISTENING, statusMessage = "Listening...") }
        voiceManager.startListening(state.settings.language)
    }

    fun stopListening() {
        voiceManager.stopListening()
        _uiState.update { it.copy(listenState = ListenState.IDLE, statusMessage = "Ready") }
    }

    fun stopSpeaking() {
        voiceManager.stopSpeaking()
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

    private fun sendUserMessage(text: String) {
        val settings = settingsStore.read()
        val userMsg = ChatMessage(role = ChatRole.USER, text = text)
        _uiState.update {
            it.copy(
                messages = it.messages + userMsg,
                isProcessing = true,
                listenState = ListenState.THINKING,
                statusMessage = "Thinking..."
            )
        }
        conversationStore.incrementUserMessages()
        persistMessages()
        refreshMemoryState()

        if (!settings.isConfigured()) {
            val err = "API key is missing. Open Settings, paste your API key, set base URL/model, then tap Test Connection."
            appendAssistant(err, speak = false)
            _uiState.update { it.copy(isProcessing = false, listenState = ListenState.ERROR, statusMessage = err) }
            return
        }

        viewModelScope.launch {
            val history = _uiState.value.messages
            val memories = if (settings.memoryEnabled) conversationStore.loadMemories() else emptyList()
            when (val result = llmClient.send(settings, history, text, memories)) {
                is LlmResult.Success -> {
                    applyModelSwitch(settings, result.modelUsed)
                    handleAction(result.action)
                }
                is LlmResult.Error -> {
                    appendAssistant("Error: ${result.message}", speak = false)
                    _uiState.update { it.copy(isProcessing = false, listenState = ListenState.ERROR, statusMessage = result.message) }
                }
            }
        }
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
            "open_app", "click_text", "scroll", "scroll_down", "scroll_up", "type_text",
            "back", "home", "recents", "recent_apps", "notifications", "notification_shade",
            "quick_settings", "lock_screen", "screenshot", "power_menu", "open_settings",
            "read_screen" -> {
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

        _uiState.update { it.copy(isProcessing = false) }

        if (settings.autoSpeak) {
            val speakLang = action.language?.let { bcpToShort(it) } ?: settings.language
            voiceManager.speak(
                finalReply,
                speakLang,
                settings.voicePitch,
                settings.voiceRate,
                settings.elevenLabsApiKey,
                settings.elevenLabsVoiceId
            )
        } else {
            _uiState.update { it.copy(listenState = ListenState.IDLE, statusMessage = "Ready") }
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
