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
            rate = 1.02f,
            preferNetwork = true
        ),
        JarvisVoice(
            key = "soft",
            label = "Soft",
            emoji = "🌙",
            description = "Naram, dheemi aur soothing voice — raat aur relax ke liye.",
            pitch = 1.03f,
            rate = 0.93f,
            preferNetwork = false
        ),
        JarvisVoice(
            key = "bright",
            label = "Bright",
            emoji = "✨",
            description = "Chulbuli, energetic aur clear voice — thodi lively aur fast.",
            pitch = 1.21f,
            rate = 1.12f,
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
