package com.jarvis.assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

enum class ListenState { IDLE, LISTENING, THINKING, SPEAKING, ERROR }

class VoiceManager(private val context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var recognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var ttsReady = false
    @Volatile private var pendingSpeak: String? = null
    @Volatile private var pendingLang: String? = null
    @Volatile private var pendingPitch: Float = 1.15f
    @Volatile private var pendingRate: Float = 1.08f

    var onStateChanged: ((ListenState) -> Unit)? = null
    var onPartialResult: ((String) -> Unit)? = null
    var onFinalResult: ((String) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onTtsDone: (() -> Unit)? = null

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) {
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    mainHandler.post { onStateChanged?.invoke(ListenState.SPEAKING) }
                }
                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        onStateChanged?.invoke(ListenState.IDLE)
                        onTtsDone?.invoke()
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        onStateChanged?.invoke(ListenState.ERROR)
                        onError?.invoke("TTS error while speaking.")
                    }
                }
                override fun onError(utteranceId: String?, errorCode: Int) {
                    mainHandler.post {
                        onStateChanged?.invoke(ListenState.ERROR)
                        onError?.invoke("TTS error (code $errorCode).")
                    }
                }
            })
            // Speak any pending utterance that arrived before TTS was ready
            val pending = pendingSpeak
            val lang = pendingLang
            if (!pending.isNullOrBlank()) {
                pendingSpeak = null
                pendingLang = null
                speak(pending, lang, pendingPitch, pendingRate)
            }
        } else {
            Log.e(TAG, "TTS init failed with status=$status")
        }
    }

    fun speak(text: String, languageTag: String?, pitch: Float = 1.15f, rate: Float = 1.08f) {
        if (text.isBlank()) return
        if (!ttsReady) {
            pendingSpeak = text
            pendingLang = languageTag
            pendingPitch = pitch
            pendingRate = rate
            return
        }
        val engine = tts ?: return
        val locale = resolveLocale(languageTag)
        var usedLocale = locale
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            // Fallback to default/device locale
            val fallback = Locale.getDefault()
            usedLocale = fallback
            val fallbackResult = engine.setLanguage(fallback)
            if (fallbackResult == TextToSpeech.LANG_MISSING_DATA || fallbackResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                mainHandler.post {
                    onError?.invoke("No TTS voice available for ${locale.displayLanguage}. Install a TTS voice pack in Android settings.")
                }
                // Still try to speak with whatever the engine has
            } else {
                mainHandler.post {
                    onError?.invoke("TTS voice for ${locale.displayLanguage} not installed; using ${fallback.displayLanguage} instead.")
                }
            }
        }
        // Sweet, feminine, slightly fast voice for Jarvis
        applySweetVoice(engine, usedLocale, pitch.coerceIn(0.6f, 1.8f), rate.coerceIn(0.5f, 2.0f))
        mainHandler.post { onStateChanged?.invoke(ListenState.SPEAKING) }
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_utterance_${System.currentTimeMillis()}")
    }

    /**
     * Picks the most feminine/sweet sounding voice available for the locale
     * (e.g. Google TTS "female" voices / names containing sfg) and tunes pitch/rate.
     */
    private fun applySweetVoice(engine: TextToSpeech, locale: Locale, pitch: Float, rate: Float) {
        try {
            engine.setPitch(pitch)
            engine.setSpeechRate(rate)
            val voices = engine.voices ?: return
            val matching = voices.filter {
                it.locale.language.equals(locale.language, ignoreCase = true)
            }
            if (matching.isEmpty()) return
            val best = matching.maxByOrNull { voice ->
                val name = voice.name.lowercase()
                val features = try {
                    voice.features?.map { it.lowercase() } ?: emptyList()
                } catch (_: Exception) {
                    emptyList()
                }
                var score = 0
                if (features.any { it.contains("female") }) score += 100
                if (name.contains("female")) score += 100
                // Common Google TTS female voice ids, e.g. en-us-x-sfg-local
                if (name.contains("-sfg") || name.contains("sfg-") || name.contains("tpf") || name.contains("gba")) score += 40
                if (name.contains("male") && !name.contains("female")) score -= 80
                if (features.any { it.contains("male") } && features.none { it.contains("female") }) score -= 80
                if (voice.locale.country.equals(locale.country, ignoreCase = true)) score += 15
                if (!voice.isNetworkConnectionRequired) score += 10
                score += voice.quality
                score
            }
            if (best != null) {
                engine.setVoice(best)
            }
        } catch (_: Exception) {
            // Keep the default voice if this engine doesn't expose voice lists
        }
    }

    fun stopSpeaking() {
        tts?.stop()
        onStateChanged?.invoke(ListenState.IDLE)
    }

    fun isSpeaking(): Boolean = tts?.isSpeaking == true

    fun startListening(languageTag: String?) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError?.invoke("Speech recognition is not available on this device.")
            onStateChanged?.invoke(ListenState.ERROR)
            return
        }
        stopListening()
        stopSpeaking()

        val sr = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                mainHandler.post { onStateChanged?.invoke(ListenState.LISTENING) }
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                mainHandler.post { onStateChanged?.invoke(ListenState.THINKING) }
            }
            override fun onError(error: Int) {
                val msg = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                    SpeechRecognizer.ERROR_CLIENT -> "Speech client error."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission denied."
                    SpeechRecognizer.ERROR_NETWORK -> "Network error during speech recognition."
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout during speech recognition."
                    SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Please try again."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy."
                    SpeechRecognizer.ERROR_SERVER -> "Speech server error."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Please try again."
                    else -> "Speech recognition error ($error)."
                }
                mainHandler.post {
                    onStateChanged?.invoke(ListenState.ERROR)
                    onError?.invoke(msg)
                }
            }
            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = matches?.firstOrNull()?.trim().orEmpty()
                mainHandler.post {
                    if (text.isNotBlank()) {
                        onFinalResult?.invoke(text)
                    } else {
                        onStateChanged?.invoke(ListenState.ERROR)
                        onError?.invoke("No speech recognized.")
                    }
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = matches?.firstOrNull()?.trim().orEmpty()
                if (text.isNotBlank()) {
                    mainHandler.post { onPartialResult?.invoke(text) }
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            val tag = resolveLanguageTag(languageTag)
            if (tag.isNotBlank()) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
            }
            // Allow mixed-language recognition to work better on many devices
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
        }

        try {
            sr.startListening(intent)
        } catch (e: Exception) {
            onError?.invoke("Could not start microphone: ${e.message}")
            onStateChanged?.invoke(ListenState.ERROR)
        }
    }

    fun stopListening() {
        try {
            recognizer?.stopListening()
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {}
        recognizer = null
    }

    fun shutdown() {
        stopListening()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {}
        tts = null
        ttsReady = false
    }

    private fun resolveLanguageTag(languageTag: String?): String {
        if (languageTag.isNullOrBlank() || languageTag == "auto") return ""
        return when (languageTag) {
            "ur" -> "ur-PK"
            "en" -> "en-US"
            "hi" -> "hi-IN"
            "ar" -> "ar-SA"
            else -> languageTag
        }
    }

    private fun resolveLocale(languageTag: String?): Locale {
        val tag = resolveLanguageTag(languageTag)
        if (tag.isBlank()) return Locale.getDefault()
        return try {
            Locale.forLanguageTag(tag)
        } catch (_: Exception) {
            Locale.getDefault()
        }
    }

    companion object {
        private const val TAG = "VoiceManager"
    }
}
