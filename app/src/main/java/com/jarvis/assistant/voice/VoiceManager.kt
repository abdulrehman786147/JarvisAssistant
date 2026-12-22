package com.jarvis.assistant.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.jarvis.assistant.data.ElevenLabsVoices
import com.jarvis.assistant.data.Languages
import com.jarvis.assistant.data.Voices
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

enum class ListenState { IDLE, LISTENING, THINKING, SPEAKING, ERROR }

/**
 * Voice engine for Jarvis:
 * - Sweet built-in female TTS profiles (Sweet / Soft / Bright) — no external API needed.
 * - Continuous hands-free microphone: once started, listening auto-restarts after every
 *   utterance/error and stays active until the user manually turns the mic off.
 * - System speech-recognizer beeps are silenced around each recognition start.
 */
class VoiceManager(private val context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var recognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.applicationContext
        .getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile private var ttsReady = false
    @Volatile private var ttsInitFinished = false
    @Volatile private var pendingSpeak: String? = null
    @Volatile private var pendingLang: String? = null
    @Volatile private var pendingPitch: Float = 1.12f
    @Volatile private var pendingRate: Float = 1.02f
    @Volatile private var pendingPreset: String = "sweet"

    @Volatile private var continuousListening = false
    @Volatile private var listeningLanguage: String? = null
    private var recognizerGeneration = 0
    private var restartRunnable: Runnable? = null
    private var speechResumeRunnable: Runnable? = null
    private var ttsFinishRunnable: Runnable? = null
    @Volatile private var ignoreTtsDoneUntil = 0L

    // Barge-in support: keep the mic alive while Jarvis thinks/speaks, ignore her
    // own voice echo, and stop talking when the user starts a new sentence.
    @Volatile private var activeTtsText: String = ""
    @Volatile private var lastTtsText: String = ""
    @Volatile private var echoCooldownUntil = 0L

    // Wake word ("Hey Jarvis") listening while the continuous mic is off.
    @Volatile private var wakeWanted = false
    @Volatile private var wakeLanguage: String? = null
    private var wakeRecognizer: SpeechRecognizer? = null
    private var wakeGeneration = 0
    private var wakeRestartRunnable: Runnable? = null

    private val savedVolumes = HashMap<Int, Int>()
    private val voiceCache = HashMap<String, Voice>()
    private var restoreSoundsRunnable: Runnable? = null

    // ElevenLabs AI voice (optional; Android TTS stays as automatic fallback).
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()
    private val elevenExecutor = Executors.newSingleThreadExecutor()
    @Volatile private var elevenCall: Call? = null
    private var elevenPlayer: MediaPlayer? = null
    private var elevenTempFile: File? = null
    @Volatile private var speakGeneration = 0

    var onStateChanged: ((ListenState) -> Unit)? = null
    var onPartialResult: ((String) -> Unit)? = null
    var onFinalResult: ((String) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onTtsDone: (() -> Unit)? = null
    var onWakeWord: (() -> Unit)? = null

    override fun onInit(status: Int) {
        ttsInitFinished = true
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) {
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    mainHandler.post { onStateChanged?.invoke(ListenState.SPEAKING) }
                }
                override fun onDone(utteranceId: String?) {
                    onTtsFinished()
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        activeTtsText = ""
                        if (continuousListening) {
                            keepOrResumeRecognition()
                        } else {
                            onStateChanged?.invoke(ListenState.ERROR)
                            onError?.invoke("TTS error while speaking.")
                        }
                    }
                }
                override fun onError(utteranceId: String?, errorCode: Int) {
                    mainHandler.post {
                        activeTtsText = ""
                        if (continuousListening) {
                            keepOrResumeRecognition()
                        } else {
                            onStateChanged?.invoke(ListenState.ERROR)
                            onError?.invoke("TTS error (code $errorCode).")
                        }
                    }
                }
            })
            // Speak any pending utterance that arrived before TTS was ready
            val pending = pendingSpeak
            val lang = pendingLang
            val preset = pendingPreset
            if (!pending.isNullOrBlank()) {
                pendingSpeak = null
                pendingLang = null
                speakLocal(pending, lang, pendingPitch, pendingRate, preset)
            }
        } else {
            Log.e(TAG, "TTS init failed with status=$status")
            pendingSpeak = null
            pendingLang = null
            if (continuousListening) {
                keepOrResumeRecognition()
            } else {
                onStateChanged?.invoke(ListenState.IDLE)
                resumeWakeIfWanted()
            }
        }
    }

    /**
     * Speaks a reply with the selected built-in voice preset.
     * The microphone keeps listening even while Jarvis is thinking or speaking;
     * her own voice is filtered out and the user can barge in naturally.
     */
    fun speak(
        text: String,
        languageTag: String?,
        pitch: Float = 1.12f,
        rate: Float = 1.02f,
        voicePreset: String = "sweet",
        elevenLabsEnabled: Boolean = false,
        elevenLabsApiKey: String = "",
        elevenLabsVoiceId: String = ElevenLabsVoices.DEFAULT_ID
    ) {
        if (text.isBlank()) return
        val key = elevenLabsApiKey.trim()
        if (elevenLabsEnabled && key.isNotBlank()) {
            speakElevenLabs(text, languageTag, pitch, rate, voicePreset, key, elevenLabsVoiceId)
        } else {
            speakLocal(text, languageTag, pitch, rate, voicePreset)
        }
    }

    private fun speakElevenLabs(
        text: String,
        languageTag: String?,
        pitch: Float,
        rate: Float,
        voicePreset: String,
        apiKey: String,
        voiceId: String
    ) {
        speakGeneration++
        val gen = speakGeneration
        cancelElevenLabsInternal()
        // Never let the recognizer's beep-mute overlap Jarvis's voice.
        restoreSoundsRunnable?.let { mainHandler.removeCallbacks(it) }
        restoreSoundsRunnable = null
        restoreSystemSounds()
        pauseWakeInternal()
        ttsFinishRunnable?.let { mainHandler.removeCallbacks(it) }
        ttsFinishRunnable = null
        try { tts?.stop() } catch (_: Exception) {}

        activeTtsText = text
        lastTtsText = text
        echoCooldownUntil = 0L
        mainHandler.post { onStateChanged?.invoke(ListenState.SPEAKING) }

        val safeVoiceId = voiceId.ifBlank { ElevenLabsVoices.DEFAULT_ID }
        elevenExecutor.execute {
            var lastError = "unknown"
            val models = listOf("eleven_flash_v2_5", "eleven_multilingual_v2")
            for (modelId in models) {
                if (gen != speakGeneration) return@execute
                val url = "https://api.elevenlabs.io/v1/text-to-speech/$safeVoiceId?output_format=mp3_44100_128"
                val payload = JSONObject().apply {
                    put("text", text)
                    put("model_id", modelId)
                    put("voice_settings", JSONObject().apply {
                        put("stability", 0.45)
                        put("similarity_boost", 0.8)
                        put("use_speaker_boost", true)
                    })
                }.toString()
                val request = Request.Builder()
                    .url(url)
                    .addHeader("xi-api-key", apiKey)
                    .addHeader("Accept", "audio/mpeg")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                val call = httpClient.newCall(request)
                elevenCall = call
                var invalidKey = false
                try {
                    call.execute().use { response ->
                        if (response.isSuccessful) {
                            val bytes = response.body?.bytes()
                            if (bytes != null && bytes.isNotEmpty()) {
                                val file = File(context.cacheDir, "jarvis_elevenlabs_$gen.mp3")
                                file.writeBytes(bytes)
                                mainHandler.post {
                                    if (gen == speakGeneration) {
                                        playElevenLabsFile(gen, file, text, languageTag, pitch, rate, voicePreset)
                                    } else {
                                        file.delete()
                                    }
                                }
                                return@execute
                            }
                            lastError = "empty audio"
                        } else {
                            lastError = "HTTP ${response.code}"
                            if (response.code == 401 || response.code == 403) invalidKey = true
                        }
                    }
                } catch (e: Exception) {
                    lastError = e.message ?: "network error"
                    if (gen != speakGeneration) return@execute
                } finally {
                    if (elevenCall === call) elevenCall = null
                }
                if (invalidKey) break
            }
            Log.w(TAG, "ElevenLabs TTS failed ($lastError); using built-in voice")
            mainHandler.post {
                if (gen == speakGeneration) {
                    speakLocal(text, languageTag, pitch, rate, voicePreset)
                }
            }
        }
    }

    private fun playElevenLabsFile(
        gen: Int,
        file: File,
        text: String,
        languageTag: String?,
        pitch: Float,
        rate: Float,
        voicePreset: String
    ) {
        if (gen != speakGeneration) {
            file.delete()
            return
        }
        releaseElevenPlayerInternal()
        elevenTempFile = file
        val player = MediaPlayer()
        elevenPlayer = player
        try {
            player.setAudioStreamType(AudioManager.STREAM_MUSIC)
            player.setDataSource(file.absolutePath)
            player.setOnPreparedListener { mp ->
                if (gen != speakGeneration) {
                    if (elevenPlayer === mp) releaseElevenPlayerInternal()
                    return@setOnPreparedListener
                }
                mainHandler.post { onStateChanged?.invoke(ListenState.SPEAKING) }
                try {
                    mp.start()
                } catch (_: Exception) {
                    if (elevenPlayer === mp) {
                        releaseElevenPlayerInternal()
                        speakLocal(text, languageTag, pitch, rate, voicePreset)
                    }
                }
            }
            player.setOnCompletionListener { mp ->
                if (elevenPlayer === mp) {
                    releaseElevenPlayerInternal()
                    onTtsFinished()
                }
            }
            player.setOnErrorListener { mp, _, _ ->
                if (elevenPlayer === mp) {
                    releaseElevenPlayerInternal()
                    activeTtsText = ""
                    speakLocal(text, languageTag, pitch, rate, voicePreset)
                }
                true
            }
            player.prepareAsync()
        } catch (e: Exception) {
            Log.w(TAG, "ElevenLabs playback failed", e)
            if (elevenPlayer === player) releaseElevenPlayerInternal()
            activeTtsText = ""
            speakLocal(text, languageTag, pitch, rate, voicePreset)
        }
    }

    private fun cancelElevenLabsInternal() {
        try { elevenCall?.cancel() } catch (_: Exception) {}
        elevenCall = null
        releaseElevenPlayerInternal()
    }

    private fun releaseElevenPlayerInternal() {
        val mp = elevenPlayer
        elevenPlayer = null
        if (mp != null) {
            try { mp.setOnPreparedListener(null) } catch (_: Exception) {}
            try { mp.setOnCompletionListener(null) } catch (_: Exception) {}
            try { mp.setOnErrorListener(null) } catch (_: Exception) {}
            try { mp.stop() } catch (_: Exception) {}
            try { mp.release() } catch (_: Exception) {}
        }
        try { elevenTempFile?.delete() } catch (_: Exception) {}
        elevenTempFile = null
    }

    private fun speakLocal(
        text: String,
        languageTag: String?,
        pitch: Float,
        rate: Float,
        voicePreset: String
    ) {
        if (text.isBlank()) return
        speakGeneration++
        cancelElevenLabsInternal()
        if (!ttsReady) {
            if (ttsInitFinished) {
                // TTS engine unavailable: skip speech but keep continuous mic alive.
                mainHandler.post {
                    activeTtsText = ""
                    onError?.invoke("No TTS engine available on this device.")
                    if (continuousListening) {
                        keepOrResumeRecognition()
                    } else {
                        onStateChanged?.invoke(ListenState.IDLE)
                        resumeWakeIfWanted()
                    }
                }
                return
            }
            pendingSpeak = text
            pendingLang = languageTag
            pendingPitch = pitch
            pendingRate = rate
            pendingPreset = voicePreset
            return
        }
        val engine = tts ?: return

        // Keep the continuous recognizer alive while speaking. Echo is filtered in
        // the recognition callbacks, and real user speech interrupts the voice.
        // Also make sure any beep-mute never silences the TTS audio stream itself.
        restoreSoundsRunnable?.let { mainHandler.removeCallbacks(it) }
        restoreSoundsRunnable = null
        restoreSystemSounds()
        pauseWakeInternal()
        ttsFinishRunnable?.let { mainHandler.removeCallbacks(it) }
        ttsFinishRunnable = null

        val locale = resolveLocale(languageTag)
        var usedLocale = locale
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            val fallback = Locale.getDefault()
            usedLocale = fallback
            val fallbackResult = engine.setLanguage(fallback)
            if (fallbackResult == TextToSpeech.LANG_MISSING_DATA || fallbackResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                mainHandler.post {
                    onError?.invoke("No TTS voice available for ${locale.displayLanguage}. Install a TTS voice pack in Android settings.")
                }
            } else {
                mainHandler.post {
                    onError?.invoke("TTS voice for ${locale.displayLanguage} not installed; using ${fallback.displayLanguage} instead.")
                }
            }
        }
        applyVoiceProfile(engine, usedLocale, pitch, rate, voicePreset)
        activeTtsText = text
        lastTtsText = text
        echoCooldownUntil = 0L
        mainHandler.post { onStateChanged?.invoke(ListenState.SPEAKING) }
        val speakResult = try {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_utterance_${System.currentTimeMillis()}")
        } catch (e: Exception) {
            Log.w(TAG, "TTS speak failed", e)
            TextToSpeech.ERROR
        }
        if (speakResult == TextToSpeech.ERROR) {
            activeTtsText = ""
            onTtsFinished()
        }
    }

    private fun onTtsFinished() {
        if (System.currentTimeMillis() < ignoreTtsDoneUntil) return
        if (activeTtsText.isNotEmpty()) {
            lastTtsText = activeTtsText
            echoCooldownUntil = System.currentTimeMillis() + 1200L
        }
        activeTtsText = ""
        ttsFinishRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            ttsFinishRunnable = null
            if (System.currentTimeMillis() < ignoreTtsDoneUntil) return@Runnable
            if (continuousListening) {
                keepOrResumeRecognition()
            } else {
                onStateChanged?.invoke(ListenState.IDLE)
                onTtsDone?.invoke()
                resumeWakeIfWanted()
            }
        }
        ttsFinishRunnable = runnable
        mainHandler.postDelayed(runnable, 25)
    }

    /**
     * Picks the sweetest, highest-quality feminine voice available matching the
     * chosen preset (Sweet / Soft / Bright) and tunes pitch/rate.
     */
    private fun applyVoiceProfile(
        engine: TextToSpeech,
        locale: Locale,
        pitch: Float,
        rate: Float,
        presetKey: String
    ) {
        try {
            engine.setPitch(pitch.coerceIn(0.6f, 1.8f))
            // Slight speed-up so Jarvis sounds prompt and lively on every preset.
            engine.setSpeechRate((rate + 0.12f).coerceIn(0.6f, 2.0f))
            val preset = Voices.byKey(presetKey)
            val cacheKey = "${locale.language}-${locale.country}|${preset.key}"
            voiceCache[cacheKey]?.let { cached ->
                engine.setVoice(cached)
                return
            }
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
                if (features.any { it.contains("female") }) score += 140
                if (name.contains("female")) score += 140
                // Common Google TTS female voice ids, e.g. en-us-x-sfg-local
                if (name.contains("-sfg") || name.contains("sfg-") || name.contains("tpf") || name.contains("gba")) score += 70
                if (name.contains("male") && !name.contains("female")) score -= 180
                if (features.any { it.contains("male") } && features.none { it.contains("female") }) score -= 180

                val network = name.contains("network") || name.contains("neural") ||
                    features.any { it.contains("network") || it.contains("neural") }
                val offline = !voice.isNetworkConnectionRequired || name.contains("local")
                when {
                    preset.key == "bright" -> if (network) score += 80 else score += 10
                    preset.key == "soft" -> if (offline) score += 45 else score += 15
                    else -> {
                        if (network) score += 55
                        if (offline) score += 20
                    }
                }
                if (voice.locale.country.equals(locale.country, ignoreCase = true)) score += 20
                score += voice.quality
                score
            }
            if (best != null) {
                voiceCache[cacheKey] = best
                engine.setVoice(best)
            }
        } catch (_: Exception) {
            // Keep the default voice if this engine doesn't expose voice lists
        }
    }

    // -----------------------------------------------------------------------
    // Continuous microphone listening
    // -----------------------------------------------------------------------

    /**
     * Starts a continuous mic session: listens, sends each phrase, and keeps
     * listening again automatically until [stopListening] is called manually.
     */
    fun startListening(languageTag: String?) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError?.invoke("Speech recognition is not available on this device.")
            onStateChanged?.invoke(ListenState.ERROR)
            return
        }
        continuousListening = true
        listeningLanguage = languageTag
        pauseWakeInternal()
        cancelRestart()
        cancelSpeechResume()
        ttsFinishRunnable?.let { mainHandler.removeCallbacks(it) }
        ttsFinishRunnable = null
        ignoreTtsDoneUntil = System.currentTimeMillis() + 300
        stopTtsOnly()
        beginRecognition(languageTag)
    }

    /** Pauses recognition (e.g. while Jarvis is thinking) but keeps mic session active. */
    fun pauseRecognition() {
        cancelRestart()
        cancelSpeechResume()
        recognizerGeneration++
        destroyRecognizerOnly()
    }

    /** Resumes continuous recognition if the mic session is still active. */
    fun resumeRecognition(languageTag: String? = null) {
        if (!continuousListening) return
        if (!languageTag.isNullOrBlank()) listeningLanguage = languageTag
        cancelSpeechResume()
        val runnable = Runnable {
            speechResumeRunnable = null
            if (continuousListening) {
                beginRecognition(listeningLanguage)
            }
        }
        speechResumeRunnable = runnable
        mainHandler.postDelayed(runnable, 30)
    }

    /**
     * TTS finished/stopped while continuous mic is on: keep the existing recognizer
     * (so an in-progress user sentence is not cut) and only restart if it is gone.
     */
    private fun keepOrResumeRecognition() {
        if (!continuousListening) return
        if (recognizer == null) {
            resumeRecognition()
        } else {
            onStateChanged?.invoke(
                if (isSpeakingNow()) ListenState.SPEAKING else ListenState.LISTENING
            )
        }
    }

    private fun beginRecognition(languageTag: String?) {
        if (!continuousListening) return
        pauseWakeInternal()
        cancelRestart()
        recognizerGeneration++
        val gen = recognizerGeneration
        destroyRecognizerOnly()

        // Mute the system "ding" the recognizer plays on start, but never while
        // Jarvis is speaking (that would mute her own voice briefly).
        if (!isSpeakingNow()) silenceForBeep()

        val sr = try {
            SpeechRecognizer.createSpeechRecognizer(context)
        } catch (e: Exception) {
            onError?.invoke("Could not start microphone: ${e.message}")
            onStateChanged?.invoke(ListenState.ERROR)
            return
        }
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                mainHandler.post {
                    if (gen != recognizerGeneration || !continuousListening) return@post
                    onStateChanged?.invoke(
                        if (isSpeakingNow()) ListenState.SPEAKING else ListenState.LISTENING
                    )
                }
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                // Keep listening — results arrive next; never shut the mic off here.
                // Mute the recognizer's end chime too so no "thinking" sound is heard.
                mainHandler.post { if (!isSpeakingNow()) silenceForBeep(350L) }
            }
            override fun onError(error: Int) {
                mainHandler.post {
                    if (gen != recognizerGeneration || !continuousListening) return@post
                    val fatal = error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                    if (fatal) {
                        continuousListening = false
                        onStateChanged?.invoke(ListenState.ERROR)
                        onError?.invoke("Microphone permission is required for voice input.")
                    } else {
                        // Silence/no-match/network/busy errors are normal in continuous
                        // mode: quietly restart without any beep or "thinking" sound.
                        val delayMs = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> 120L
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 140L
                            SpeechRecognizer.ERROR_NETWORK,
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                            SpeechRecognizer.ERROR_SERVER -> 600L
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 500L
                            else -> 280L
                        }
                        scheduleRestart(delayMs, gen)
                    }
                }
            }
            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = matches?.firstOrNull()?.trim().orEmpty()
                mainHandler.post {
                    if (gen != recognizerGeneration || !continuousListening) return@post
                    if (text.isNotBlank() && !isOwnVoiceEcho(text)) {
                        // If Jarvis is talking, the user is barging in: stop her voice
                        // immediately so she can listen and answer the new sentence.
                        if (isSpeakingNow()) stopTtsForBargeIn()
                        onFinalResult?.invoke(text)
                    }
                    if (continuousListening && gen == recognizerGeneration) {
                        scheduleRestart(60L, gen)
                    }
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = matches?.firstOrNull()?.trim().orEmpty()
                if (text.isNotBlank()) {
                    mainHandler.post {
                        if (gen != recognizerGeneration || !continuousListening) return@post
                        if (!isOwnVoiceEcho(text)) onPartialResult?.invoke(text)
                    }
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
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            // Quick end-of-speech detection so Jarvis answers fast while still
            // allowing a small natural pause between words.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 450L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 450L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 300L)
        }

        try {
            sr.startListening(intent)
        } catch (e: Exception) {
            scheduleRestart(400L, gen)
        }
    }

    private fun scheduleRestart(delayMs: Long, fromGen: Int) {
        if (!continuousListening) return
        // If ViewModel paused recognition during processing, a newer generation exists.
        if (fromGen != recognizerGeneration) return
        cancelRestart()
        val runnable = Runnable {
            restartRunnable = null
            if (continuousListening && fromGen == recognizerGeneration) {
                beginRecognition(listeningLanguage)
            }
        }
        restartRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelRestart() {
        restartRunnable?.let { mainHandler.removeCallbacks(it) }
        restartRunnable = null
    }

    private fun cancelSpeechResume() {
        speechResumeRunnable?.let { mainHandler.removeCallbacks(it) }
        speechResumeRunnable = null
    }

    private fun destroyRecognizerOnly() {
        val r = recognizer
        recognizer = null
        try {
            r?.cancel()
            r?.destroy()
        } catch (_: Exception) {}
    }

    /** Stops the microphone session completely (manual mic OFF). */
    fun stopListening() {
        continuousListening = false
        cancelRestart()
        cancelSpeechResume()
        recognizerGeneration++
        destroyRecognizerOnly()
        if (isTtsSpeaking()) {
            onStateChanged?.invoke(ListenState.SPEAKING)
        } else {
            onStateChanged?.invoke(ListenState.IDLE)
            resumeWakeIfWanted()
        }
    }

    /**
     * Temporarily pauses recognition for processing. Only call [pauseRecognition]
     * when the mic should stay active afterwards (continuous mode).
     */
    private fun pauseRecognitionInternal() {
        cancelRestart()
        cancelSpeechResume()
        recognizerGeneration++
        destroyRecognizerOnly()
    }

    // -----------------------------------------------------------------------
    // Wake word ("Hey Jarvis") listening
    // -----------------------------------------------------------------------

    /**
     * Starts a lightweight idle wake-word loop. It only reports when the user says
     * "Jarvis" (or "Hey Jarvis") and stays silent otherwise; it is paused while the
     * continuous mic or Jarvis's voice is active.
     */
    fun startWakeMode(languageTag: String? = null) {
        wakeWanted = true
        if (!languageTag.isNullOrBlank() || languageTag == "auto") wakeLanguage = languageTag
        if (!continuousListening && !isTtsSpeaking()) beginWakeRecognition()
    }

    fun stopWakeMode() {
        wakeWanted = false
        pauseWakeInternal()
    }

    fun isWakeModeWanted(): Boolean = wakeWanted

    private fun pauseWakeInternal() {
        cancelWakeRestart()
        wakeGeneration++
        destroyWakeRecognizer()
    }

    private fun destroyWakeRecognizer() {
        val r = wakeRecognizer
        wakeRecognizer = null
        try {
            r?.cancel()
            r?.destroy()
        } catch (_: Exception) {}
    }

    private fun cancelWakeRestart() {
        wakeRestartRunnable?.let { mainHandler.removeCallbacks(it) }
        wakeRestartRunnable = null
    }

    private fun resumeWakeIfWanted() {
        if (wakeWanted && !continuousListening && !isTtsSpeaking()) {
            beginWakeRecognition()
        }
    }

    private fun beginWakeRecognition() {
        if (!wakeWanted || continuousListening || isTtsSpeaking()) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return
        cancelWakeRestart()
        wakeGeneration++
        val gen = wakeGeneration
        destroyWakeRecognizer()
        val sr = try {
            SpeechRecognizer.createSpeechRecognizer(context)
        } catch (_: Exception) {
            scheduleWakeRestart(1500L, gen)
            return
        }
        wakeRecognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                mainHandler.post {
                    if (gen != wakeGeneration || !wakeWanted) return@post
                    val delayMs = when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> 4000L
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 350L
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 900L
                        else -> 700L
                    }
                    scheduleWakeRestart(delayMs, gen)
                }
            }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                mainHandler.post {
                    if (gen != wakeGeneration || !wakeWanted) return@post
                    if (isWakePhrase(text)) triggerWakeWord() else scheduleWakeRestart(160L, gen)
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                if (isWakePhrase(text)) {
                    mainHandler.post {
                        if (gen == wakeGeneration && wakeWanted) triggerWakeWord()
                    }
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            val tag = resolveLanguageTag(wakeLanguage)
            if (tag.isNotBlank()) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
            }
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 250L)
        }
        try {
            sr.startListening(intent)
        } catch (_: Exception) {
            scheduleWakeRestart(900L, gen)
        }
    }

    private fun scheduleWakeRestart(delayMs: Long, fromGen: Int) {
        if (!wakeWanted || continuousListening || isTtsSpeaking()) return
        if (fromGen != wakeGeneration) return
        cancelWakeRestart()
        val runnable = Runnable {
            wakeRestartRunnable = null
            if (wakeWanted && fromGen == wakeGeneration && !continuousListening && !isTtsSpeaking()) {
                beginWakeRecognition()
            }
        }
        wakeRestartRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun isWakePhrase(text: String): Boolean {
        val t = text.lowercase(Locale.ROOT)
        return t.contains("jarvis") || t.contains("javis") ||
            t.contains("جارویس") || t.contains("جروس")
    }

    private fun triggerWakeWord() {
        if (!wakeWanted) return
        pauseWakeInternal()
        mainHandler.post { onWakeWord?.invoke() }
    }

    // -----------------------------------------------------------------------
    // Recognition beep muting
    // -----------------------------------------------------------------------

    private fun silenceForBeep(durationMs: Long = 450L) {
        val am = audioManager ?: return
        try {
            if (savedVolumes.isEmpty()) {
                for (stream in BEEP_STREAMS) {
                    try {
                        savedVolumes[stream] = am.getStreamVolume(stream)
                    } catch (_: Exception) {}
                }
                for (stream in savedVolumes.keys.toList()) {
                    try {
                        am.setStreamVolume(stream, 0, 0)
                    } catch (_: Exception) {}
                }
            }
            restoreSoundsRunnable?.let { mainHandler.removeCallbacks(it) }
            val restore = Runnable {
                restoreSoundsRunnable = null
                restoreSystemSounds()
            }
            restoreSoundsRunnable = restore
            mainHandler.postDelayed(restore, durationMs)
        } catch (_: Exception) {
            restoreSystemSounds()
        }
    }

    private fun restoreSystemSounds() {
        val am = audioManager ?: return
        if (savedVolumes.isEmpty()) return
        val copy = HashMap(savedVolumes)
        savedVolumes.clear()
        for ((stream, vol) in copy) {
            try {
                am.setStreamVolume(stream, vol, 0)
            } catch (_: Exception) {}
        }
    }

    // -----------------------------------------------------------------------
    // Speech output control
    // -----------------------------------------------------------------------

    private fun stopTtsOnly() {
        if (activeTtsText.isNotEmpty()) {
            lastTtsText = activeTtsText
            echoCooldownUntil = System.currentTimeMillis() + 900L
        }
        activeTtsText = ""
        speakGeneration++
        cancelElevenLabsInternal()
        try {
            tts?.stop()
        } catch (_: Exception) {}
    }

    fun stopSpeaking() {
        cancelSpeechResume()
        ttsFinishRunnable?.let { mainHandler.removeCallbacks(it) }
        ttsFinishRunnable = null
        ignoreTtsDoneUntil = System.currentTimeMillis() + 300
        stopTtsOnly()
        if (continuousListening) {
            keepOrResumeRecognition()
        } else {
            onStateChanged?.invoke(ListenState.IDLE)
            resumeWakeIfWanted()
        }
    }

    /** Stops Jarvis mid-sentence when the user starts talking over her. */
    private fun stopTtsForBargeIn() {
        lastTtsText = activeTtsText
        activeTtsText = ""
        echoCooldownUntil = System.currentTimeMillis() + 500L
        ttsFinishRunnable?.let { mainHandler.removeCallbacks(it) }
        ttsFinishRunnable = null
        ignoreTtsDoneUntil = System.currentTimeMillis() + 250L
        speakGeneration++
        cancelElevenLabsInternal()
        try {
            tts?.stop()
        } catch (_: Exception) {}
        if (continuousListening) onStateChanged?.invoke(ListenState.LISTENING)
    }

    fun isSpeaking(): Boolean = isSpeakingNow()

    private fun isSpeakingNow(): Boolean =
        activeTtsText.isNotEmpty() || tts?.isSpeaking == true || elevenPlayer?.isPlaying == true

    private fun isTtsSpeaking(): Boolean = isSpeakingNow()

    // -----------------------------------------------------------------------
    // Echo / barge-in filtering
    // -----------------------------------------------------------------------

    private fun wordsOf(text: String): List<String> =
        text.lowercase(Locale.ROOT)
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.isNotBlank() }

    /**
     * True when a recognizer result is just Jarvis's own speaker output bouncing
     * back into the mic. Compares words with what she is (or just was) saying, so
     * genuine user speech still gets through and can interrupt her.
     */
    private fun isOwnVoiceEcho(text: String): Boolean {
        val reference = when {
            activeTtsText.isNotEmpty() -> activeTtsText
            System.currentTimeMillis() < echoCooldownUntil -> lastTtsText
            else -> return false
        }
        val ttsWords = wordsOf(reference)
        if (ttsWords.isEmpty()) return false
        val words = wordsOf(text)
        if (words.isEmpty()) return true
        // Long sentence captured while Jarvis is talking is almost always her own
        // voice bouncing back (even if the recognizer changed the script/spelling).
        if (activeTtsText.isNotEmpty() && ttsWords.size >= 6 && words.size >= 6) return true
        val ttsSet = ttsWords.toHashSet()
        val matched = words.count { w ->
            ttsSet.contains(w) || ttsWords.any { t -> t.length >= 3 && w.length >= 3 && (t.startsWith(w) || w.startsWith(t)) }
        }
        val needed = if (words.size <= 2) words.size else (words.size * 0.6).toInt().coerceAtLeast(2)
        // Mostly the same words -> echo. A short fresh phrase from the user still
        // gets through and interrupts her.
        return matched >= needed
    }

    fun shutdown() {
        continuousListening = false
        activeTtsText = ""
        lastTtsText = ""
        wakeWanted = false
        speakGeneration++
        cancelElevenLabsInternal()
        elevenExecutor.shutdownNow()
        pauseWakeInternal()
        cancelRestart()
        cancelSpeechResume()
        restoreSoundsRunnable?.let { mainHandler.removeCallbacks(it) }
        restoreSystemSounds()
        recognizerGeneration++
        destroyRecognizerOnly()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {}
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
        private val BEEP_STREAMS = listOf(
            AudioManager.STREAM_SYSTEM,
            AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_RING,
            AudioManager.STREAM_MUSIC
        )
    }
}
