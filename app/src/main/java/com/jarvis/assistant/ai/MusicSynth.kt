package com.jarvis.assistant.ai

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Offline AI-style music generator: creates a short original melody + bass/pad
 * based on the chosen mood and plays it with AudioTrack. No API key or network
 * is required, so "AI Music" always works on-device.
 */
class MusicSynth {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var track: AudioTrack? = null
    @Volatile private var playing = false
    private var worker: Thread? = null
    private var generation = 0

    fun isPlaying(): Boolean = playing

    /**
     * Generates a fresh track for [moodKey] ("romantic", "party", "sad", "lofi",
     * "energetic") and starts playing it. Returns the generated track title.
     */
    fun play(moodKey: String, onFinished: () -> Unit): String {
        stop()
        val gen = ++generation
        val seed = System.currentTimeMillis().toInt()
        val title = titleFor(moodKey, seed)
        playing = true

        val thread = Thread {
            var localTrack: AudioTrack? = null
            try {
                val pcm = buildPcm(moodKey, seed)
                if (gen != generation || !playing) return@Thread
                val bytes = pcm.size * 2
                localTrack = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bytes)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track = localTrack
                localTrack.write(pcm, 0, pcm.size)
                if (gen != generation || !playing) return@Thread
                localTrack.play()
                val durationMs = pcm.size * 1000L / SAMPLE_RATE
                Thread.sleep(durationMs)
            } catch (_: InterruptedException) {
                // stopped by user
            } catch (_: Exception) {
                // play failed; finish cleanly
            } finally {
                if (localTrack != null) {
                    try { localTrack.stop() } catch (_: Exception) {}
                    try { localTrack.release() } catch (_: Exception) {}
                }
                mainHandler.post {
                    if (gen == generation) {
                        playing = false
                        track = null
                        onFinished()
                    }
                }
            }
        }
        worker = thread
        thread.start()
        return title
    }

    fun stop() {
        playing = false
        generation++
        worker?.interrupt()
        worker = null
        val t = track
        track = null
        if (t != null) {
            try { t.pause() } catch (_: Exception) {}
            try { t.flush() } catch (_: Exception) {}
            try { t.stop() } catch (_: Exception) {}
            try { t.release() } catch (_: Exception) {}
        }
    }

    private data class MoodSpec(
        val bpm: Int,
        val root: Double,
        val scale: List<Int>,
        val chordRoots: List<Int>,
        val hasDrums: Boolean,
        val titlePrefix: String
    )

    private fun specFor(moodKey: String): MoodSpec = when (moodKey) {
        "party" -> MoodSpec(
            bpm = 124, root = 261.63, scale = listOf(0, 2, 4, 5, 7, 9, 11),
            chordRoots = listOf(0, 5, 7, 5), hasDrums = true, titlePrefix = "Party"
        )
        "sad" -> MoodSpec(
            bpm = 68, root = 220.0, scale = listOf(0, 2, 3, 5, 7, 8, 10),
            chordRoots = listOf(0, 8, 3, 10), hasDrums = false, titlePrefix = "Dil"
        )
        "lofi" -> MoodSpec(
            bpm = 82, root = 196.0, scale = listOf(0, 2, 3, 5, 7, 10),
            chordRoots = listOf(0, 3, 8, 10), hasDrums = true, titlePrefix = "LoFi"
        )
        "energetic" -> MoodSpec(
            bpm = 132, root = 246.94, scale = listOf(0, 3, 5, 7, 10),
            chordRoots = listOf(0, 7, 5, 10), hasDrums = true, titlePrefix = "Boost"
        )
        else -> MoodSpec(
            bpm = 76, root = 220.0, scale = listOf(0, 2, 4, 7, 9),
            chordRoots = listOf(0, 7, 5, 9), hasDrums = false, titlePrefix = "Romantic"
        )
    }

    private fun titleFor(moodKey: String, seed: Int): String {
        val spec = specFor(moodKey)
        val nouns = when (moodKey) {
            "party" -> listOf("Night", "Dhamaka", "Beat", "Nasha")
            "sad" -> listOf("Yaadein", "Tanhai", "Aansu", "Khamoshi")
            "lofi" -> listOf("Chill", "Rain", "Cafe", "Dreams")
            "energetic" -> listOf("Pulse", "Thunder", "Fire", "Rush")
            else -> listOf("Mohabbat", "Chandni", "Dhadkan", "Sitara")
        }
        val rnd = Random(seed)
        return "${spec.titlePrefix} ${nouns[rnd.nextInt(nouns.size)]} #${100 + rnd.nextInt(900)}"
    }

    private fun buildPcm(moodKey: String, seed: Int): ShortArray {
        val spec = specFor(moodKey)
        val rnd = Random(seed)
        val durationSec = 20.0
        val totalSamples = (SAMPLE_RATE * durationSec).toInt()
        val mix = DoubleArray(totalSamples)

        val stepSec = 60.0 / spec.bpm / 2.0 // eighth notes
        val stepSamples = (stepSec * SAMPLE_RATE).toInt()
        val totalSteps = (durationSec / stepSec).toInt()

        // ---------- Melody: random walk on the chosen scale ----------
        var degree = spec.scale.size
        var step = 0
        while (step < totalSteps) {
            val phrasePos = step % 16
            // small breather at the end of each 16-step phrase
            if (phrasePos == 15) {
                step += 1
                continue
            }
            val move = when (rnd.nextInt(10)) {
                0, 1, 2 -> -1
                3, 4, 5, 6 -> 1
                else -> rnd.nextInt(-2, 3)
            }
            degree = (degree + move).coerceIn(0, spec.scale.size * 2 - 1)
            val octave = degree / spec.scale.size
            val semitone = spec.scale[degree % spec.scale.size] + octave * 12
            val freq = spec.root * 2.0.pow(semitone / 12.0)
            val lengthSteps = if (rnd.nextInt(4) == 0) 3 else if (rnd.nextInt(3) == 0) 2 else 1
            val start = step * stepSamples
            val noteSamples = (lengthSteps * stepSamples).coerceAtMost(totalSamples - start)
            if (noteSamples > 0) {
                addMelodyNote(mix, start, noteSamples, freq, 0.23 + rnd.nextDouble() * 0.06)
            }
            step += lengthSteps
        }

        // ---------- Bass + warm pad chords ----------
        val chordLen = 8 * stepSamples
        var chordStart = 0
        var chordIdx = 0
        while (chordStart < totalSamples) {
            val chordRoot = spec.chordRoots[chordIdx % spec.chordRoots.size]
            val bassFreq = (spec.root / 2.0) * 2.0.pow(chordRoot / 24.0)
            val fifthFreq = bassFreq * 1.5
            val thirdFreq = bassFreq * 2.0 * 2.0.pow(spec.scale[2] / 12.0)
            val end = (chordStart + chordLen).coerceAtMost(totalSamples)
            addPad(mix, chordStart, end, bassFreq, 0.20)
            addPad(mix, chordStart, end, fifthFreq, 0.08)
            addPad(mix, chordStart, end, thirdFreq, 0.07)
            chordStart = end
            chordIdx++
        }

        // ---------- Soft drums (only for upbeat moods) ----------
        if (spec.hasDrums) {
            val beatSamples = (60.0 / spec.bpm * SAMPLE_RATE).toInt()
            var beatStart = 0
            var beatIdx = 0
            while (beatStart < totalSamples) {
                // Kick on every beat
                addKick(mix, beatStart, if (moodKey == "lofi") 0.22 else 0.34)
                // Soft hat on off-beats
                addHat(mix, beatStart + beatSamples / 2, 0.06 + rnd.nextDouble() * 0.03, rnd)
                if (beatIdx % 4 == 3) addHat(mix, beatStart, 0.05, rnd)
                beatStart += beatSamples
                beatIdx++
            }
        } else {
            // Gentle shimmer / sparkle notes for romantic & sad moods
            val sparkleStep = (2.5 * SAMPLE_RATE).toInt()
            var pos = sparkleStep
            while (pos < totalSamples - SAMPLE_RATE) {
                val deg = spec.scale[rnd.nextInt(spec.scale.size)] + 24
                val freq = spec.root * 2.0.pow(deg / 12.0)
                addShimmer(mix, pos, (1.8 * SAMPLE_RATE).toInt(), freq, 0.045)
                pos += sparkleStep + rnd.nextInt(SAMPLE_RATE / 2)
            }
        }

        // ---------- Master: fade in/out + normalize ----------
        val fade = (SAMPLE_RATE * 0.4).toInt()
        for (i in 0 until totalSamples) {
            var g = 1.0
            if (i < fade) g = i / fade.toDouble()
            if (i > totalSamples - fade) g = (totalSamples - i) / fade.toDouble()
            mix[i] *= g
        }
        var peak = 0.0001
        for (v in mix) {
            val a = if (v < 0) -v else v
            if (a > peak) peak = a
        }
        val norm = (0.88 / peak).coerceAtMost(1.6)
        return ShortArray(totalSamples) { i ->
            val v = (mix[i] * norm).coerceIn(-1.0, 1.0)
            (v * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun addMelodyNote(mix: DoubleArray, start: Int, len: Int, freq: Double, gain: Double) {
        val twoPiF = 2.0 * PI * freq
        for (i in 0 until len) {
            val idx = start + i
            if (idx >= mix.size) break
            val t = i / SAMPLE_RATE.toDouble()
            val attack = (t / 0.012).coerceAtMost(1.0)
            val decay = exp(-t * 2.6)
            val w = 0.62 * sin(twoPiF * t) +
                0.22 * sin(twoPiF * 2.0 * t) * exp(-t * 5.0) +
                0.10 * sin(twoPiF * 3.0 * t) * exp(-t * 8.0)
            mix[idx] += w * attack * decay * gain
        }
    }

    private fun addPad(mix: DoubleArray, start: Int, end: Int, freq: Double, gain: Double) {
        val len = end - start
        if (len <= 0) return
        val fadeLen = (SAMPLE_RATE * 0.7).toInt().coerceAtMost(len / 2)
        val twoPiF = 2.0 * PI * freq
        for (i in 0 until len) {
            val idx = start + i
            if (idx >= mix.size) break
            val t = i / SAMPLE_RATE.toDouble()
            val envIn = if (i < fadeLen) i / fadeLen.toDouble() else 1.0
            val envOut = if (i > len - fadeLen) (len - i) / fadeLen.toDouble() else 1.0
            val tremolo = 1.0 + 0.06 * sin(2.0 * PI * 0.35 * t)
            val w = sin(twoPiF * t) * 0.72 + sin(twoPiF * 2.0 * t) * 0.12
            mix[idx] += w * envIn * envOut * tremolo * gain
        }
    }

    private fun addKick(mix: DoubleArray, start: Int, gain: Double) {
        val len = (0.22 * SAMPLE_RATE).toInt()
        var phase = 0.0
        for (i in 0 until len) {
            val idx = start + i
            if (idx >= mix.size) break
            val t = i / SAMPLE_RATE.toDouble()
            val freq = 48.0 + 90.0 * exp(-t * 28.0)
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val env = exp(-t * 16.0)
            mix[idx] += sin(phase) * env * gain
        }
    }

    private fun addHat(mix: DoubleArray, start: Int, gain: Double, rnd: Random) {
        val len = (0.06 * SAMPLE_RATE).toInt()
        for (i in 0 until len) {
            val idx = start + i
            if (idx >= mix.size) break
            val t = i / SAMPLE_RATE.toDouble()
            val env = exp(-t * 70.0)
            mix[idx] += (rnd.nextDouble() * 2.0 - 1.0) * env * gain
        }
    }

    private fun addShimmer(mix: DoubleArray, start: Int, len: Int, freq: Double, gain: Double) {
        val twoPiF = 2.0 * PI * freq
        for (i in 0 until len) {
            val idx = start + i
            if (idx >= mix.size) break
            val t = i / SAMPLE_RATE.toDouble()
            val env = exp(-t * 2.2) * (t / 0.03).coerceAtMost(1.0)
            val w = sin(twoPiF * t) + 0.25 * sin(twoPiF * 2.0 * t)
            mix[idx] += w * env * gain
        }
    }

    companion object {
        private const val SAMPLE_RATE = 44100
    }
}
