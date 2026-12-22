package com.jarvis.assistant.data

/**
 * Built-in Jarvis voice styles. Each preset tunes the Android TTS selection,
 * pitch and speed so the user can pick a personality without any external API.
 */
data class JarvisVoice(
    val key: String,
    val label: String,
    val emoji: String,
    val description: String,
    val pitch: Float,
    val rate: Float,
    val preferNetwork: Boolean
)

object Voices {

    val all: List<JarvisVoice> = listOf(
        JarvisVoice(
            key = "sweet",
            label = "Sweet",
            emoji = "🌸",
            description = "Pyari, caring aur sweet female voice — default Jarvis tone.",
            pitch = 1.12f,
            rate = 1.10f,
            preferNetwork = true
        ),
        JarvisVoice(
            key = "soft",
            label = "Soft",
            emoji = "🌙",
            description = "Naram, dheemi aur soothing voice — raat aur relax ke liye.",
            pitch = 1.03f,
            rate = 0.98f,
            preferNetwork = false
        ),
        JarvisVoice(
            key = "bright",
            label = "Bright",
            emoji = "✨",
            description = "Chulbuli, energetic aur clear voice — thodi lively aur fast.",
            pitch = 1.21f,
            rate = 1.16f,
            preferNetwork = true
        )
    )

    fun byKey(key: String?): JarvisVoice =
        all.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: all.first()

    fun labelFor(key: String?): String = byKey(key).label

    fun labelWithEmoji(key: String?): String {
        val v = byKey(key)
        return "${v.emoji} ${v.label}"
    }
}


/**
 * ElevenLabs AI voices. Audio is generated with the user's own ElevenLabs key
 * (stored encrypted on device; the built-in Android voices remain as fallback).
 */
data class ElevenLabsVoice(
    val id: String,
    val label: String,
    val emoji: String,
    val description: String
)

object ElevenLabsVoices {
    // Default voice that works on the free ElevenLabs API tier too.
    const val DEFAULT_ID = "EXAVITQu4vr4xnSDxMaL"

    val all: List<ElevenLabsVoice> = listOf(
        ElevenLabsVoice(
            id = "EXAVITQu4vr4xnSDxMaL",
            label = "Sarah",
            emoji = "🌸",
            description = "Soft, sweet aur pyari female voice — default Jarvis ElevenLabs tone."
        ),
        ElevenLabsVoice(
            id = "Xb7hH8MSUJpSbSDYk0k2",
            label = "Alice",
            emoji = "✨",
            description = "Clear, bright aur lively female voice — energetic aur fast replies."
        ),
        ElevenLabsVoice(
            id = "cgSgspJ2msm6clMCkdW9",
            label = "Jessica",
            emoji = "💜",
            description = "Warm, expressive female voice — loving aur emotional baaton ke liye."
        ),
        ElevenLabsVoice(
            id = "FGY2WhTYpPnrIDTdsKH5",
            label = "Laura",
            emoji = "🌹",
            description = "Natural, caring female voice — calm aur soothing tone."
        )
    )

    fun byId(id: String?): ElevenLabsVoice =
        all.firstOrNull { it.id == id } ?: all.first()

    fun labelFor(id: String?): String = byId(id).label
}
