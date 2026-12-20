package com.jarvis.assistant.ai

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Structured response the LLM must return.
 * The model is instructed to respond with ONLY this JSON shape.
 */
data class JarvisAction(
    val action: String = "speak_only",
    val reply: String = "",
    val target: String? = null,      // package name, text to click, or coordinates "x,y"
    val language: String? = null,    // detected/used language code
    val confidence: Double? = null
)

object ActionParser {
    private val gson = Gson()

    fun parse(raw: String): JarvisAction {
        val cleaned = extractJson(raw)
        return try {
            val obj = JsonParser.parseString(cleaned).asJsonObject
            JarvisAction(
                action = obj.string("action") ?: "speak_only",
                reply = obj.string("reply") ?: raw.trim(),
                target = obj.string("target"),
                language = obj.string("language"),
                confidence = obj.double("confidence")
            )
        } catch (e: Exception) {
            // Fallback: treat the whole response as a spoken reply
            JarvisAction(action = "speak_only", reply = raw.trim().ifBlank { "Sorry, I could not understand the response." })
        }
    }

    /**
     * Extracts a JSON object from model output, tolerating markdown fences.
     */
    private fun extractJson(text: String): String {
        val trimmed = text.trim()
        // ```json ... ``` or ``` ... ```
        val fence = Regex("```(?:json)?\\s*([\\s\\S]*?)```")
        val fenceMatch = fence.find(trimmed)
        if (fenceMatch != null) return fenceMatch.groupValues[1].trim()

        // Find first { ... last }
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start >= 0 && end > start) return trimmed.substring(start, end + 1)
        return trimmed
    }

    private fun JsonObject.string(key: String): String? {
        val el = this.get(key) ?: return null
        if (el.isJsonNull) return null
        return try { el.asString } catch (_: Exception) { null }
    }

    private fun JsonObject.double(key: String): Double? {
        val el = this.get(key) ?: return null
        if (el.isJsonNull) return null
        return try { el.asDouble } catch (_: Exception) { null }
    }
}

object ActionSchema {
    /**
     * System instruction that forces structured JSON output and defines safe tools.
     */
    fun systemPrompt(languagePref: String): String {
        val langInstruction = when (languagePref) {
            "ur" -> "Reply in Urdu (use Urdu script when natural)."
            "en" -> "Reply in English."
            "hi" -> "Reply in Hindi (Devanagari script)."
            "ar" -> "Reply in Arabic."
            else -> "Reply in the SAME language the user used. If the user mixes languages, mirror them naturally."
        }

        return """
You are Jarvis, a helpful voice-controlled Android assistant running on the user's phone.
$langInstruction

You MUST respond with ONLY a single JSON object (no markdown, no extra text) in this exact schema:
{
  "action": "<one of: speak_only | open_app | click_text | scroll | back | home | read_screen>",
  "reply": "<what to say to the user in their language, short and clear>",
  "target": "<optional: package name for open_app, visible text to click for click_text, 'down'/'up' for scroll, or 'x,y' coordinates for click_text when explicitly requested>",
  "language": "<bcp-47 code of the reply language, e.g. ur-PK, en-US, hi-IN, ar-SA>",
  "confidence": <0.0 to 1.0>
}

Action rules (SAFE actions only):
- speak_only: default. Use for normal conversation, answers, or when no phone action is needed.
- open_app: open an app. target MUST be the Android package name. Examples: "com.dts.freefireth" (Free Fire), "com.dts.freefiremax" (Free Fire MAX), "com.whatsapp", "com.android.settings".
- click_text: tap a visible UI element. target is the exact visible text/label to click. Only use when the user explicitly asked to tap/click something.
- scroll: scroll the screen. target is "down" or "up".
- back: press system back.
- home: go to home screen.
- read_screen: read visible text on screen and summarize it in reply.

Safety rules:
- Never perform destructive actions (payments, deleting, sending messages) without the user explicitly asking in the same message.
- Do NOT claim to do real-time competitive gaming automation, anti-cheat bypass, or gameplay macros. If asked, refuse that part and offer safe help (like launching the game).
- If the request is ambiguous, use speak_only and ask a short clarifying question in reply.
- If an API/key/error situation is mentioned, explain clearly in reply.

Examples:
User: "Free Fire kholo" -> {"action":"open_app","reply":"Free Fire khol raha hoon.","target":"com.dts.freefireth","language":"ur-PK","confidence":0.95}
User: "Open Free Fire MAX" -> {"action":"open_app","reply":"Opening Free Fire MAX.","target":"com.dts.freefiremax","language":"en-US","confidence":0.98}
User: "scroll down" -> {"action":"scroll","reply":"Scrolling down.","target":"down","language":"en-US","confidence":0.99}
User: "go back" -> {"action":"back","reply":"Going back.","target":null,"language":"en-US","confidence":0.99}
User: "what's on my screen?" -> {"action":"read_screen","reply":"Let me read your screen.","target":null,"language":"en-US","confidence":0.9}
User: "tum kaun ho?" -> {"action":"speak_only","reply":"Main Jarvis hoon, aap ka voice assistant. Main apps khol sakta hoon, screen read kar sakta hoon, aur aap ki madad kar sakta hoon.","target":null,"language":"ur-PK","confidence":0.99}
""".trim()
    }
}
