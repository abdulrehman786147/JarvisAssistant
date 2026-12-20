package com.jarvis.assistant.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** A saved command/prompt the user can re-run from the Saved Workspaces screen. */
data class SavedWorkspace(
    val title: String = "",
    val prompt: String = ""
)

/** Lifetime local usage counters shown in Usage & Insights. */
data class UsageStats(
    val userMessages: Int = 0,
    val assistantReplies: Int = 0,
    val chatsStarted: Int = 0,
    val actionsPerformed: Int = 0
)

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

    fun loadWorkspaces(): List<SavedWorkspace> {
        val json = prefs.getString(KEY_WORKSPACES, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<SavedWorkspace>>() {}.type
            gson.fromJson<List<SavedWorkspace>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveWorkspaces(workspaces: List<SavedWorkspace>) {
        prefs.edit().putString(KEY_WORKSPACES, gson.toJson(workspaces.takeLast(MAX_WORKSPACES))).apply()
    }

    /**
     * Adds Jarvis's ready-made workspaces (games, social, media, tools, time,
     * lifestyle) once, so the user gets useful shortcuts of every kind out of
     * the box. Existing user workspaces are kept, and if the user later deletes
     * any default workspace it will not be re-added.
     */
    fun ensureDefaultWorkspaces() {
        if (prefs.getBoolean(KEY_WORKSPACES_SEEDED, false)) return
        val existing = loadWorkspaces()
        val existingTitles = existing.map { it.title.trim().lowercase() }.toSet()
        val defaults = defaultWorkspaces().filter {
            it.title.trim().lowercase() !in existingTitles
        }
        saveWorkspaces(defaults + existing)
        prefs.edit().putBoolean(KEY_WORKSPACES_SEEDED, true).apply()
    }

    private fun defaultWorkspaces(): List<SavedWorkspace> = listOf(
        // Games
        SavedWorkspace("🎮 Free Fire Mode", "Free Fire kholo"),
        SavedWorkspace("🎮 Free Fire MAX", "Free Fire MAX kholo"),
        // Social
        SavedWorkspace("💬 WhatsApp", "WhatsApp kholo"),
        SavedWorkspace("📸 Instagram", "Instagram kholo"),
        SavedWorkspace("👥 Facebook", "Facebook kholo"),
        SavedWorkspace("✈️ Telegram", "Telegram kholo"),
        SavedWorkspace("👻 Snapchat", "Snapchat kholo"),
        SavedWorkspace("🎵 TikTok", "TikTok kholo"),
        // Media
        SavedWorkspace("▶️ YouTube", "YouTube kholo"),
        SavedWorkspace("🎧 Spotify Music", "Spotify kholo"),
        SavedWorkspace("⏭️ Next Song", "next song chalao"),
        SavedWorkspace("⏸️ Music Pause", "music pause karo"),
        // Tools & quick phone control
        SavedWorkspace("📸 Screenshot", "screenshot lo"),
        SavedWorkspace("🔦 Flashlight On", "flashlight on karo"),
        SavedWorkspace("🔦 Flashlight Off", "flashlight off karo"),
        SavedWorkspace("🔉 Volume Kam", "volume kam karo"),
        SavedWorkspace("🔊 Volume Tez", "volume tez karo"),
        SavedWorkspace("🔒 Phone Lock", "phone lock karo"),
        SavedWorkspace("🌐 WiFi Panel", "wifi kholo"),
        SavedWorkspace("📶 Bluetooth Settings", "bluetooth settings kholo"),
        SavedWorkspace("🔋 Battery Settings", "battery settings kholo"),
        SavedWorkspace("⚙️ Settings", "settings kholo"),
        SavedWorkspace("🛍️ Play Store", "Play Store kholo"),
        SavedWorkspace("🌍 Chrome", "Chrome kholo"),
        SavedWorkspace("📧 Gmail", "Gmail kholo"),
        SavedWorkspace("🗺️ Maps", "maps kholo"),
        // Time
        SavedWorkspace("⏰ Alarm 7 AM", "alarm lagao 7 baje"),
        SavedWorkspace("⏳ 10 Min Timer", "10 minute ka timer lagao"),
        // AI & lifestyle
        SavedWorkspace("📅 Aaj Ka Plan", "aaj ka mera din ka plan bana do"),
        SavedWorkspace("💗 Mood Theek Karo", "mujhe bura mood hai, kuch acha sunao aur mood theek karo"),
        SavedWorkspace("😂 Funny Cats", "mujhe funny cats dikhao"),
        SavedWorkspace("🎂 Birthday Wish", "mujhe kisi ke liye pyara birthday wish likh kar do")
    )

    fun loadUsage(): UsageStats = UsageStats(
        userMessages = prefs.getInt(KEY_USAGE_USER, 0),
        assistantReplies = prefs.getInt(KEY_USAGE_ASSISTANT, 0),
        chatsStarted = prefs.getInt(KEY_USAGE_CHATS, 0),
        actionsPerformed = prefs.getInt(KEY_USAGE_ACTIONS, 0)
    )

    fun incrementUserMessages() {
        prefs.edit().putInt(KEY_USAGE_USER, loadUsage().userMessages + 1).apply()
    }

    fun incrementAssistantReplies() {
        prefs.edit().putInt(KEY_USAGE_ASSISTANT, loadUsage().assistantReplies + 1).apply()
    }

    fun incrementChatsStarted() {
        prefs.edit().putInt(KEY_USAGE_CHATS, loadUsage().chatsStarted + 1).apply()
    }

    fun incrementActionsPerformed() {
        prefs.edit().putInt(KEY_USAGE_ACTIONS, loadUsage().actionsPerformed + 1).apply()
    }

    fun resetUsage() {
        prefs.edit()
            .remove(KEY_USAGE_USER)
            .remove(KEY_USAGE_ASSISTANT)
            .remove(KEY_USAGE_CHATS)
            .remove(KEY_USAGE_ACTIONS)
            .apply()
    }

    fun clearAll() {
        prefs.edit().remove(KEY_MESSAGES).remove(KEY_MEMORIES).apply()
    }

    companion object {
        private const val KEY_MESSAGES = "chat_messages"
        private const val KEY_MEMORIES = "personal_memories"
        private const val KEY_WORKSPACES = "saved_workspaces"
        private const val KEY_WORKSPACES_SEEDED = "saved_workspaces_seeded_v1"
        private const val KEY_USAGE_USER = "usage_user_messages"
        private const val KEY_USAGE_ASSISTANT = "usage_assistant_replies"
        private const val KEY_USAGE_CHATS = "usage_chats_started"
        private const val KEY_USAGE_ACTIONS = "usage_actions_performed"
        private const val MAX_MESSAGES = 60
        private const val MAX_MEMORIES = 40
        private const val MAX_WORKSPACES = 60

        @Volatile
        private var INSTANCE: ConversationStore? = null

        fun getInstance(context: Context): ConversationStore {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: ConversationStore(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
