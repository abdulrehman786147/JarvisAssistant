package com.jarvis.assistant.data

import java.util.UUID

enum class ChatRole { USER, ASSISTANT, SYSTEM, ACTION }

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: ChatRole,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val actionSummary: String? = null,
    // Voice conversations stay text-free in the UI (like Gemini voice mode).
    // Hidden messages are still kept in history so Jarvis remembers context.
    val hidden: Boolean = false
)
