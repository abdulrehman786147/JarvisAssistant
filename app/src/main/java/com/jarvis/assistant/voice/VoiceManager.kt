package com.jarvis.assistant.voice

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.google.gson.JsonObject
import com.jarvis.assistant.data.Languages
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class ListenState { IDLE, LISTENING, THINKING, SPEAKING, ERROR }

class VoiceManager(private val context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var recognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var ttsReady = false
    @Volatile private var pendingSpeak: String? = null
    @Volatile private var pendingLang: String? = null
    @Volatile private var pendingPitch: Float = 1.12f
    @Volatile private var pendingRate: Float = 1.02f

    private var elevenPlayer: MediaPlayer? = null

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
                speakLocal(pending, lang, pendingPitch, pendingRate)
            }
        } else {
            Log.e(TAG, "TTS init failed with status=$status")
        }
    }

    /**
     * Speaks a reply. If an ElevenLabs API key is configured, uses the premium
     * natural voice first and silently falls back to the best local female TTS voice.
     */
    fun speak(
        text: String,
        languageTag: String?,
        pitch: Float = 1.12f,
        rate: Float = 1.02f,
        elevenLabsKey: String? = null,
        elevenLabsVoiceId: String? = null
    ) {
        if (text.isBlank()) return
        val key = elevenLabsKey?.trim().orEmpty()
        if (key.isNotBlank()) {
            speakElevenLabs(text, key, elevenLabsVoiceId, languageTag, pitch, rate)
        } else {
            speakLocal(text, languageTag, pitch, rate)
        }
    }

    private fun speakLocal(text: String, languageTag: String?, pitch: Float, rate: Float) {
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

    private fun speakElevenLabs(
        text: String,
        apiKey: String,
        voiceId: String?,
        languageTag: String?,
        pitch: Float,
        rate: Float
    ) {
        stopSpeaking()
        mainHandler.post { onStateChanged?.invoke(ListenState.SPEAKING) }
        Thread {
            try {
                val vid = voiceId?.trim()?.takeIf { it.isNotBlank() } ?: DEFAULT_ELEVEN_VOICE
                val url = "https://api.elevenlabs.io/v1/text-to-speech/$vid?output_format=mp3_44100_128"
                val body = JsonObject().apply {
                    addProperty("text", text)
                    addProperty("model_id", "eleven_multilingual_v2")
                    add("voice_settings", JsonObject().apply {
                        addProperty("stability", 0.38)
                        addProperty("similarity_boost", 0.82)
                        addProperty("style", 0.38)
                        addProperty("use_speaker_boost", true)
                    })
                }
                val request = Request.Builder()
                    .url(url)
                    .addHeader("xi-api-key", apiKey)
                    .addHeader("Content-Type", "application/json")
                    .post(body.toString().toRequestBody(JSON_MEDIA))
                    .build()
                elevenClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        val detail = response.body?.string()?.take(180).orEmpty()
                        throw IOException("HTTP ${response.code} ${detail}")
                    }
                    val bytes = response.body?.bytes() ?: throw IOException("empty audio response")
                    if (bytes.isEmpty()) throw IOException("empty audio response")
                    val file = File(context.cacheDir, "jarvis_eleven_${System.currentTimeMillis()}.mp3")
                    file.writeBytes(bytes)
                    mainHandler.post { playAudioFile(file) }
                }
            } catch (e: Exception) {
                Log.w(TAG, "ElevenLabs TTS failed, falling back to device voice", e)
                mainHandler.post {
                    onError?.invoke("Premium voice unavailable (${e.message ?: "network"}), using device voice.")
                    speakLocal(text, languageTag, pitch, rate)
                }
            }
        }.start()
    }

    private fun playAudioFile(file: File) {
        try {
            releaseElevenPlayer()
            val player = MediaPlayer()
            elevenPlayer = player
            player.setDataSource(file.absolutePath)
            player.setOnPreparedListener { it.start() }
            player.setOnCompletionListener {
                it.release()
                if (elevenPlayer === it) elevenPlayer = null
                file.delete()
                onStateChanged?.invoke(ListenState.IDLE)
                onTtsDone?.invoke()
            }
            player.setOnErrorListener { mp, _, _ ->
                mp.release()
                if (elevenPlayer === mp) elevenPlayer = null
                file.delete()
                onStateChanged?.invoke(ListenState.ERROR)
                onError?.invoke("Could not play premium voice audio.")
                true
            }
            player.prepareAsync()
        } catch (e: Exception) {
            file.delete()
            onStateChanged?.invoke(ListenState.ERROR)
            onError?.invoke("Could not play premium voice audio: ${e.message}")
        }
    }

    private fun releaseElevenPlayer() {
        try {
            elevenPlayer?.stop()
            elevenPlayer?.release()
        } catch (_: Exception) {
        }
        elevenPlayer = null
    }

    /**
     * Picks the sweetest, highest-quality feminine voice available for the locale:
     * prefers explicit "female" voices, neural/network high-quality voices and
     * common Google TTS female voice ids, and tunes pitch/rate.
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
                if (features.any { it.contains("female") }) score += 120
                if (name.contains("female")) score += 120
                // Common Google TTS female voice ids, e.g. en-us-x-sfg-local
                if (name.contains("-sfg") || name.contains("sfg-") || name.contains("tpf") || name.contains("gba")) score += 60
                if (name.contains("network") || name.contains("neural")) score += 45
                if (name.contains("male") && !name.contains("female")) score -= 100
                if (features.any { it.contains("male") } && features.none { it.contains("female") }) score -= 100
                if (voice.locale.country.equals(locale.country, ignoreCase = true)) score += 20
                if (!voice.isNetworkConnectionRequired) score += 15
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
        try {
            tts?.stop()
        } catch (_: Exception) {}
        releaseElevenPlayer()
        onStateChanged?.invoke(ListenState.IDLE)
    }

    fun isSpeaking(): Boolean = tts?.isSpeaking == true || elevenPlayer?.isPlaying == true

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
        releaseElevenPlayer()
        tts = null
        ttsReady = false
    }

    private fun resolveLanguageTag(languageTag: String?): String {
        if (languageTag.isNullOrBlank() || languageTag == "auto") return ""
        val mapped = Languages.bcp47For(languageTag)
        return mapped.ifBlank { if (languageTag.contains("-")) languageTag else "" }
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
        private const val DEFAULT_ELEVEN_VOICE = "EXAVITQu4vr4xnSDxMaL" // Bella
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private val elevenClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .build()
        }
    }
}
