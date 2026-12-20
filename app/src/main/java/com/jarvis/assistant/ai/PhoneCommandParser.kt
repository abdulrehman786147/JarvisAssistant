package com.jarvis.assistant.ai

import com.jarvis.assistant.data.PlayStoreCatalog
import java.util.Locale

/**
 * Fast, deterministic parser for clear phone-control commands.
 *
 * When a command is obvious (e.g. "volume kam karo", "screenshot lo",
 * "Free Fire kholo", "alarm lagao 7 baje") we can execute it immediately
 * without waiting for the LLM. This makes phone control feel instant and
 * also works when no API key is configured.
 *
 * Anything conversational or ambiguous is left to the LLM.
 */
object PhoneCommandParser {

    private val questionStarts = listOf(
        "kya ", "kaise ", "kyun ", "kab ", "kahan ", "how ", "what ", "why ", "when ", "where "
    )

    private val commandWords = setOf(
        "volume", "awaaz", "awaz", "sada", "brightness", "roshni", "screenshot",
        "screen", "flashlight", "torch", "batti", "alarm", "timer", "wifi",
        "wi-fi", "internet", "bluetooth", "data", "airplane", "hotspot",
        "location", "gps", "battery", "sound", "display", "settings",
        "notification", "notifications", "lock", "home", "back", "recents",
        "recent", "call", "dial", "sms", "message", "whatsapp", "navigate",
        "navigation", "map", "maps", "share", "uninstall", "delete", "music",
        "song", "gana", "gaana", "media", "playback", "app"
    )

    fun parse(text: String): JarvisAction? {
        val raw = text.trim()
        if (raw.isBlank() || raw.length > 180) return null
        val lower = raw.lowercase(Locale.ROOT)
        if (lower.endsWith("?")) return null
        if (questionStarts.any { lower.startsWith(it) }) return null
        if (lower.contains(" kaise ") || lower.contains(" kya ")) return null

        // --- install / update from Play Store ---------------------------------
        if (containsAny(lower, "install", "download", "انسٹال", "ڈاؤن لوڈ")) {
            extractInstallTarget(raw)?.let { app ->
                return JarvisAction(
                    action = "install_app",
                    reply = "",
                    target = app,
                    language = "auto",
                    confidence = 0.96
                )
            }
        }

        // --- screenshot -------------------------------------------------------
        if (lower.contains("screenshot") || lower.contains("screen shot") ||
            lower.contains("سکرین شاٹ")
        ) {
            return action("screenshot")
        }

        // --- flashlight -------------------------------------------------------
        if (containsAny(lower, "flashlight", "torch", "batti", "ٹارچ")) {
            val target = when {
                containsAny(lower, "off", "band", "بند") -> "off"
                containsAny(lower, "on", "chalu", "jalo", "چالو") -> "on"
                else -> "toggle"
            }
            return action("flashlight", target)
        }

        // --- volume -----------------------------------------------------------
        if (containsAny(lower, "volume", "awaaz", "awaz", "sada", "آواز")) {
            val target = when {
                containsAny(lower, "unmute", "un-mute") -> "unmute"
                containsAny(lower, "mute", "silent", "band", "بند") -> "mute"
                containsAny(lower, "up", "barha", "barhao", "increase", "zyada", "tez", "high") -> "up"
                containsAny(lower, "down", "kam", "decrease", "reduce", "dheema", "low") -> "down"
                else -> {
                    val pct = Regex("(\\d{1,3})\\s*%?").find(lower)?.groupValues?.get(1)?.toIntOrNull()
                    if (pct != null && pct in 0..100) "set:$pct" else "up"
                }
            }
            return action("volume", target)
        }

        // --- brightness -------------------------------------------------------
        if (containsAny(lower, "brightness", "roshni", "screen light", "روشنی")) {
            val target = when {
                containsAny(lower, "auto") -> "auto"
                containsAny(lower, "up", "barha", "barhao", "increase", "zyada", "high") -> "up"
                containsAny(lower, "down", "kam", "decrease", "reduce", "dheema", "low") -> "down"
                else -> {
                    val pct = Regex("(\\d{1,3})\\s*%?").find(lower)?.groupValues?.get(1)?.toIntOrNull()
                    if (pct != null && pct in 0..100) "set:$pct" else "up"
                }
            }
            return action("brightness", target)
        }

        // --- media playback ---------------------------------------------------
        if (containsAny(lower, "song", "music", "gana", "gaana", "media", "playback", "گانا")) {
            val target = when {
                containsAny(lower, "next", "agla", "aglay", "skip") -> "next"
                containsAny(lower, "previous", "prev", "pichla", "pichlay", "back") -> "previous"
                containsAny(lower, "pause", "stop", "rok", "band") -> "pause"
                containsAny(lower, "play", "chalao", "bajao", "start") -> "play"
                else -> "toggle"
            }
            return action("media_control", target)
        }

        // --- alarm / timer ----------------------------------------------------
        if (lower.contains("alarm") || lower.contains("الارم")) {
            val time = extractTime(raw) ?: return null
            return action("set_alarm", time)
        }
        if (lower.contains("timer") || lower.contains("ٹائمر")) {
            val duration = extractDuration(raw) ?: return null
            return action("set_timer", duration)
        }

        // --- settings panels --------------------------------------------------
        if (containsAny(lower, "wifi", "wi-fi", "internet", "bluetooth", "data",
                "airplane", "hotspot", "location", "gps", "battery", "sound",
                "display", "accessibility", "settings", "notification")
        ) {
            settingsAction(lower)?.let { return it }
        }

        // --- navigation -------------------------------------------------------
        if (containsAny(lower, "navigate", "navigation", "directions", "raasta", "map", "maps")) {
            val target = cleanTarget(raw, listOf(
                "navigate", "navigation", "directions", "raasta", "map", "maps",
                "karo", "kar", "do", "par", "pe", "tak", "ka", "ki", "please", "abhi"
            ))
            if (target.isBlank() || target == "kholo" || target == "open") {
                return action("open_app", "com.google.android.apps.maps")
            }
            return action("navigate", target)
        }

        // --- calls ------------------------------------------------------------
        if (containsAny(lower, "call", "dial", "phone karo", "phone lagao", "کال")) {
            val target = cleanTarget(raw, listOf(
                "call", "dial", "phone", "karo", "kar", "do", "lagao", "laga",
                "milao", "ko", "please", "abhi", "jaan", "par", "pe", "ki", "ka"
            ))
            return action("dial", target.ifBlank { null })
        }

        // --- WhatsApp ---------------------------------------------------------
        if (lower.contains("whatsapp") || lower.contains("واٹس اپ")) {
            if (containsAny(lower, "kholo", "open", "launch") &&
                !lower.contains(Regex("\\d{5,}"))
            ) {
                return action("open_app", "com.whatsapp")
            }
            val after = Regex("(?i)whatsapp|واٹس\\s*اپ")
                .find(raw)
                ?.let { raw.substring(it.range.last + 1) }
                .orEmpty()
            val cleaned = after
                .replace(Regex("(?i)^\\s*(karo|kar|do|par|pe|ko|se|message|msg|bhejo|send)\\s+"), "")
                .trim()
            if (cleaned.isNotBlank() && cleaned != "kholo") {
                return action("whatsapp", cleaned)
            }
            return action("open_app", "com.whatsapp")
        }

        // --- SMS by number ----------------------------------------------------
        if (containsAny(lower, "sms", "message bhejo", "msg bhejo", "text karo")) {
            val digits = Regex("\\+?\\d[\\d\\s-]{5,}").find(raw)?.value?.trim()
            if (digits != null) {
                val body = raw
                    .replace(digits, " ")
                    .replace(Regex("(?i)\\b(sms|message|msg|text|bhejo|send|karo|kar|do|ko|par|pe)\\b"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                return action("compose_sms", "$digits|$body")
            }
        }

        // --- share / uninstall / app info ------------------------------------
        if (containsAny(lower, "share", "شیئر")) {
            val target = cleanTarget(raw, listOf("share", "karo", "kar", "do", "please"))
            if (target.isNotBlank()) return action("share_text", target)
        }
        if (containsAny(lower, "uninstall", "delete app", "app delete")) {
            val target = cleanTarget(raw, listOf(
                "uninstall", "delete", "app", "karo", "kar", "do", "ko", "please"
            ))
            if (target.isNotBlank()) return action("uninstall_app", target)
        }
        if (containsAny(lower, "app info", "app settings", "app details")) {
            val target = cleanTarget(raw, listOf(
                "app", "info", "settings", "details", "kholo", "open", "karo", "kar", "do", "ki", "ka"
            ))
            if (target.isNotBlank()) return action("app_info", target)
        }

        // --- system navigation / lock ----------------------------------------
        if (containsAny(lower, "lock") && containsAny(lower, "phone", "screen", "mobile")) {
            return action("lock_screen")
        }
        if (lower.contains("recent apps") || lower.contains("recents")) {
            return action("recents")
        }
        if (lower.contains("notification") && containsAny(lower, "kholo", "open", "dikhao", "show")) {
            return action("notifications")
        }
        if (lower.contains("quick settings")) {
            return action("quick_settings")
        }
        if (lower == "home" || lower.contains("home jao") || lower.contains("home screen")) {
            return action("home")
        }
        if (lower == "back" || lower.contains("back jao") || lower.contains("wapas jao")) {
            return action("back")
        }

        // --- open app ---------------------------------------------------------
        extractOpenTarget(raw)?.let { app ->
            return action("open_app", app)
        }

        return null
    }

    /** True when the command is short and has a single clear intent. */
    fun isSimpleCommand(text: String): Boolean {
        val lower = text.trim().lowercase(Locale.ROOT)
        if (lower.isBlank()) return false
        if (lower.contains(" aur ") || lower.contains(" and ") ||
            lower.contains(" phir ") || lower.contains(" then ")
        ) return false
        return lower.split(Regex("\\s+")).size <= 10
    }

    private fun settingsAction(lower: String): JarvisAction? {
        val openish = containsAny(
            lower, "kholo", "open", "settings", "panel", "jao", "dikhao",
            "on", "off", "band", "chalu", "enable", "disable"
        )
        if (!openish) return null
        return when {
            containsAny(lower, "wifi", "wi-fi", "internet") -> action("open_panel", "wifi")
            containsAny(lower, "bluetooth") -> action("open_settings", "bluetooth")
            containsAny(lower, "airplane") -> action("open_settings", "airplane")
            containsAny(lower, "hotspot", "tether") -> action("open_settings", "hotspot")
            containsAny(lower, "location", "gps") -> action("open_settings", "location")
            containsAny(lower, "battery") -> action("open_settings", "battery")
            containsAny(lower, "sound") -> action("open_settings", "sound")
            containsAny(lower, "display") -> action("open_settings", "display")
            containsAny(lower, "accessibility") -> action("open_settings", "accessibility")
            containsAny(lower, "notification") -> action("open_settings", "notifications")
            containsAny(lower, "data") -> action("open_settings", "data")
            lower.contains("settings") -> action("open_settings", null)
            else -> null
        }
    }

    private fun extractInstallTarget(raw: String): String? {
        PlayStoreCatalog.extractKnownApp(raw)?.let { return it }
        val cleaned = raw
            .replace(Regex("(?i)\\b(play\\s*store|google\\s*play|install|download|update|karo|kar|do|se|open|karke|kar\\s+ke|par|pe|ko|app)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.length in 2..40 && cleaned.lowercase(Locale.ROOT) !in setOf("play store", "store", "app")) {
            return cleaned
        }
        return null
    }

    private fun extractOpenTarget(raw: String): String? {
        val lower = raw.lowercase(Locale.ROOT)
        if (lower.contains(" par ") || lower.contains(" me ") || lower.contains(" on ")) return null
        val patterns = listOf(
            Regex("(?i)^(?:open|launch|start)\\s+(.+)$"),
            Regex("(?i)^(.+?)\\s+(?:kholo|khol|open|launch|chalao|chala\\s+do)$")
        )
        var target: String? = null
        for (pattern in patterns) {
            val m = pattern.find(raw) ?: continue
            target = m.groupValues[1].trim()
            break
        }
        if (target.isNullOrBlank()) return null
        target = target
            .replace(Regex("(?i)\\b(please|abhi|jaan|babu|app|application|ko|par|pe|zara)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (target.isBlank() || target.length > 40) return null
        if (target.split(Regex("\\s+")).size > 4) return null
        val first = target.split(Regex("\\s+")).first().lowercase(Locale.ROOT)
        if (first in commandWords) return null
        return target
    }

    private fun extractTime(raw: String): String? {
        val regex = Regex("(?i)(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm|baje|bajay|o'?clock)?")
        val match = regex.find(raw) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        if (hour !in 0..23) return null
        val minute = match.groupValues[2].ifBlank { "00" }
        val suffix = match.groupValues[3].ifBlank { "" }
        return "$hour:$minute${if (suffix.isNotBlank()) " $suffix" else ""}"
    }

    private fun extractDuration(raw: String): String? {
        val regex = Regex("(?i)(\\d+)\\s*(hour|hr|ghanta|ghante|minute|min|mint|second|sec|seconds)")
        val matches = regex.findAll(raw).toList()
        if (matches.isEmpty()) return null
        return matches.joinToString(" ") { it.value }
    }

    private fun cleanTarget(raw: String, words: List<String>): String {
        var result = raw
        for (word in words.sortedByDescending { it.length }) {
            result = result.replace(Regex("(?i)\\b${Regex.escape(word)}\\b"), " ")
        }
        return result
            .replace(Regex("[\\p{Punct}]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun containsAny(text: String, vararg needles: String): Boolean =
        needles.any { text.contains(it, ignoreCase = true) }

    private fun action(name: String, target: String? = null): JarvisAction =
        JarvisAction(
            action = name,
            reply = "",
            target = target,
            language = "auto",
            confidence = 0.92
        )
}
