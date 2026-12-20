package com.jarvis.assistant.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Persists chat history and personal memories (facts Jarvis learns about the user)
 * encrypted on-device, so Jarvis remembers everything across app restarts.
 */
class ConversationStore(context: Context) {

    private val gson = Gson()
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "jarvis_memory_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun loadMessages(): List<ChatMessage> {
        val json = prefs.getString(KEY_MESSAGES, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<ChatMessage>>() {}.type
            gson.fromJson<List<ChatMessage>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveMessages(messages: List<ChatMessage>) {
        val keep = messages
            .filter { it.role == ChatRole.USER || it.role == ChatRole.ASSISTANT }
            .takeLast(MAX_MESSAGES)
        prefs.edit().putString(KEY_MESSAGES, gson.toJson(keep)).apply()
    }

    fun loadMemories(): List<String> {
        val json = prefs.getString(KEY_MEMORIES, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<String>>() {}.type
            gson.fromJson<List<String>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addMemory(fact: String) {
        val cleaned = fact.trim().trimStart('-', '*', '•').trim()
        if (cleaned.isBlank() || cleaned.length > 200) return
        val all = loadMemories().toMutableList()
        if (all.any { it.equals(cleaned, ignoreCase = true) }) return
        all.add(cleaned)
        while (all.size > MAX_MEMORIES) all.removeAt(0)
        prefs.edit().putString(KEY_MEMORIES, gson.toJson(all)).apply()
    }

    fun addMemories(facts: List<String>) {
        facts.forEach { addMemory(it) }
    }

    fun clearAll() {
        prefs.edit().remove(KEY_MESSAGES).remove(KEY_MEMORIES).apply()
    }

    companion object {
        private const val KEY_MESSAGES = "chat_messages"
        private const val KEY_MEMORIES = "personal_memories"
        private const val MAX_MESSAGES = 60
        private const val MAX_MEMORIES = 40

        @Volatile
        private var INSTANCE: ConversationStore? = null

        fun getInstance(context: Context): ConversationStore {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: ConversationStore(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
