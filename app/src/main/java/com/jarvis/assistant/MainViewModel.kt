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
import com.jarvis.assistant.data.SettingsStore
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
    val detectedModels: List<String> = emptyList()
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
    }

    /** Starts a fresh chat (keeps persistent personal memories). */
    fun newChat() {
        voiceManager.stopSpeaking()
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
    }

    fun setDarkMode(enabled: Boolean) {
        settingsStore.save(settingsStore.read().copy(darkMode = enabled))
        _uiState.update { it.copy(statusMessage = if (enabled) "Dark mode on" else "Dark mode off") }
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
        persistMessages()

        if (!settings.isConfigured()) {
            val err = "API key is missing. Open Settings, paste your API key, set base URL/model, then tap Test Connection."
            appendAssistant(err, speak = false)
            _uiState.update { it.copy(isProcessing = false, listenState = ListenState.ERROR, statusMessage = err) }
            return
        }

        viewModelScope.launch {
            val history = _uiState.value.messages
            val memories = conversationStore.loadMemories()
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
        if (!action.remember.isNullOrBlank()) {
            conversationStore.addMemory(action.remember)
        }

        // Execute device action if needed
        val actionResult: ActionResult? = when (actionName) {
            "open_app", "click_text", "scroll", "back", "home", "read_screen" -> {
                executeDeviceAction(actionName, action.target)
            }
            "open_url" -> openUrl(action.target)
            else -> null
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
            voiceManager.speak(finalReply, speakLang)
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
        val msg = ChatMessage(role = ChatRole.ASSISTANT, text = text, actionSummary = actionSummary)
        _uiState.update { it.copy(messages = it.messages + msg) }
        persistMessages()
    }

    private fun bcpToShort(tag: String): String {
        val t = tag.lowercase()
        return when {
            t.startsWith("ur") -> "ur"
            t.startsWith("en") -> "en"
            t.startsWith("hi") -> "hi"
            t.startsWith("ar") -> "ar"
            else -> "auto"
        }
    }

    private fun languageLabel(code: String): String = when (code) {
        "ur" -> "Urdu"
        "en" -> "English"
        "hi" -> "Hindi"
        "ar" -> "Arabic"
        "auto" -> "Auto (detect)"
        else -> code
    }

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
