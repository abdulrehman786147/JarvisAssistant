package com.jarvis.assistant.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.jarvis.assistant.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Stores API configuration securely using EncryptedSharedPreferences.
 * The API key is never logged or exported in plain text.
 */
class SettingsStore(context: Context) {

    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "jarvis_secure_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<JarvisSettings> = _settings.asStateFlow()

    fun read(): JarvisSettings {
        return JarvisSettings(
            apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
            baseUrl = prefs.getString(KEY_BASE_URL, DEFAULT_BASE_URL) ?: DEFAULT_BASE_URL,
            modelName = prefs.getString(KEY_MODEL, DEFAULT_MODEL) ?: DEFAULT_MODEL,
            language = prefs.getString(KEY_LANGUAGE, "auto") ?: "auto",
            autoSpeak = prefs.getBoolean(KEY_AUTO_SPEAK, true),
            autoStartService = prefs.getBoolean(KEY_AUTO_START, false),
            darkMode = prefs.getBoolean(KEY_DARK_MODE, true),
            profileName = prefs.getString(KEY_PROFILE_NAME, "") ?: "",
            profileNickname = prefs.getString(KEY_PROFILE_NICKNAME, "") ?: "",
            voicePitch = prefs.getFloat(KEY_VOICE_PITCH, 1.12f),
            voiceRate = prefs.getFloat(KEY_VOICE_RATE, 1.10f),
            memoryEnabled = prefs.getBoolean(KEY_MEMORY_ENABLED, true),
            allowUrlActions = prefs.getBoolean(KEY_URL_ACTIONS, true),
            mood = prefs.getString(KEY_MOOD, "girlfriend") ?: "girlfriend",
            voicePreset = prefs.getString(KEY_VOICE_PRESET, "sweet") ?: "sweet",
            autoScreenAware = prefs.getBoolean(KEY_AUTO_SCREEN, true),
            wakeWordEnabled = prefs.getBoolean(KEY_WAKE_WORD, false),
            availableModels = (prefs.getString(KEY_AVAILABLE_MODELS, "") ?: "")
                .split("\n")
                .map { it.trim() }
                .filter { it.isNotBlank() },
            elevenLabsEnabled = prefs.getBoolean(
                KEY_ELEVENLABS_ENABLED,
                BuildConfig.ELEVENLABS_API_KEY.isNotBlank()
            ),
            elevenLabsApiKey = if (prefs.contains(KEY_ELEVENLABS_API_KEY)) {
                prefs.getString(KEY_ELEVENLABS_API_KEY, "") ?: ""
            } else {
                BuildConfig.ELEVENLABS_API_KEY
            },
            elevenLabsVoiceId = prefs.getString(KEY_ELEVENLABS_VOICE, ElevenLabsVoices.DEFAULT_ID)
                ?: ElevenLabsVoices.DEFAULT_ID
        )
    }

    fun save(settings: JarvisSettings) {
        prefs.edit()
            .putString(KEY_API_KEY, settings.apiKey.trim())
            .putString(KEY_BASE_URL, settings.baseUrl.trim().trimEnd('/'))
            .putString(KEY_MODEL, settings.modelName.trim())
            .putString(KEY_LANGUAGE, settings.language)
            .putBoolean(KEY_AUTO_SPEAK, settings.autoSpeak)
            .putBoolean(KEY_AUTO_START, settings.autoStartService)
            .putBoolean(KEY_DARK_MODE, settings.darkMode)
            .putString(KEY_PROFILE_NAME, settings.profileName)
            .putString(KEY_PROFILE_NICKNAME, settings.profileNickname)
            .putFloat(KEY_VOICE_PITCH, settings.voicePitch)
            .putFloat(KEY_VOICE_RATE, settings.voiceRate)
            .putBoolean(KEY_MEMORY_ENABLED, settings.memoryEnabled)
            .putBoolean(KEY_URL_ACTIONS, settings.allowUrlActions)
            .putString(KEY_MOOD, settings.mood)
            .putString(KEY_VOICE_PRESET, settings.voicePreset)
            .putBoolean(KEY_AUTO_SCREEN, settings.autoScreenAware)
            .putBoolean(KEY_WAKE_WORD, settings.wakeWordEnabled)
            .putString(KEY_AVAILABLE_MODELS, settings.availableModels.joinToString("\n"))
            .putBoolean(KEY_ELEVENLABS_ENABLED, settings.elevenLabsEnabled)
            .putString(KEY_ELEVENLABS_API_KEY, settings.elevenLabsApiKey.trim())
            .putString(KEY_ELEVENLABS_VOICE, settings.elevenLabsVoiceId)
            .apply()
        _settings.value = settings.copy(
            apiKey = settings.apiKey.trim(),
            baseUrl = settings.baseUrl.trim().trimEnd('/'),
            modelName = settings.modelName.trim(),
            elevenLabsApiKey = settings.elevenLabsApiKey.trim()
        )
    }

    fun updateLanguage(language: String) {
        save(read().copy(language = language))
    }

    companion object {
        private const val KEY_API_KEY = "api_key"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_MODEL = "model_name"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_AUTO_SPEAK = "auto_speak"
        private const val KEY_AUTO_START = "auto_start"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_PROFILE_NAME = "profile_name"
        private const val KEY_PROFILE_NICKNAME = "profile_nickname"
        private const val KEY_VOICE_PITCH = "voice_pitch"
        private const val KEY_VOICE_RATE = "voice_rate"
        private const val KEY_MEMORY_ENABLED = "memory_enabled"
        private const val KEY_URL_ACTIONS = "url_actions"
        private const val KEY_MOOD = "mood"
        private const val KEY_VOICE_PRESET = "voice_preset"
        private const val KEY_AUTO_SCREEN = "auto_screen_aware"
        private const val KEY_WAKE_WORD = "wake_word_enabled"
        private const val KEY_AVAILABLE_MODELS = "available_models"
        private const val KEY_ELEVENLABS_ENABLED = "elevenlabs_enabled"
        private const val KEY_ELEVENLABS_API_KEY = "elevenlabs_api_key"
        private const val KEY_ELEVENLABS_VOICE = "elevenlabs_voice_id"

        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"
        const val DEFAULT_MODEL = "gemini-1.5-flash"

        @Volatile
        private var INSTANCE: SettingsStore? = null

        fun getInstance(context: Context): SettingsStore {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SettingsStore(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}

data class JarvisSettings(
    val apiKey: String = "",
    val baseUrl: String = SettingsStore.DEFAULT_BASE_URL,
    val modelName: String = SettingsStore.DEFAULT_MODEL,
    val language: String = "auto", // auto, ur, en, hi, ar
    val autoSpeak: Boolean = true,
    val autoStartService: Boolean = false,
    val darkMode: Boolean = true,
    val profileName: String = "",
    val profileNickname: String = "",
    val voicePitch: Float = 1.12f,
    val voiceRate: Float = 1.10f,
    val memoryEnabled: Boolean = true,
    val allowUrlActions: Boolean = true,
    val mood: String = "girlfriend",
    // Built-in voice preset: sweet, soft, bright
    val voicePreset: String = "sweet",
    // When ON, Jarvis automatically observes visible screen text while running
    val autoScreenAware: Boolean = true,
    // When ON, Jarvis listens for the wake word "Hey Jarvis" while idle
    val wakeWordEnabled: Boolean = false,
    // Ordered list of models available for this API key.
    // Used to auto-switch to the next model when the current one is rate-limited/overloaded.
    val availableModels: List<String> = emptyList(),
    // ElevenLabs AI voice (optional premium voice; falls back to built-in TTS).
    val elevenLabsEnabled: Boolean = false,
    val elevenLabsApiKey: String = "",
    val elevenLabsVoiceId: String = ElevenLabsVoices.DEFAULT_ID
) {
    fun isConfigured(): Boolean = apiKey.isNotBlank() && baseUrl.isNotBlank() && modelName.isNotBlank()

    fun languageDisplayName(): String = Languages.labelFor(language)

    fun bcp47Tag(): String = Languages.bcp47For(language)
}
