package com.jarvis.assistant.data

/** A selectable reply/voice language. `code` is stored, `bcp47` is used for TTS/STT. */
data class LanguageOption(
    val code: String,
    val label: String,
    val bcp47: String
)

/**
 * World languages supported for replies, speech-to-text and text-to-speech.
 * "auto" mirrors whatever language the user speaks/writes.
 */
object Languages {

    val all: List<LanguageOption> = listOf(
        LanguageOption("auto", "Auto (detect my language)", ""),
        LanguageOption("ur", "Urdu", "ur-PK"),
        LanguageOption("en", "English", "en-US"),
        LanguageOption("hi", "Hindi", "hi-IN"),
        LanguageOption("ar", "Arabic", "ar-SA"),
        LanguageOption("bn", "Bengali", "bn-BD"),
        LanguageOption("fa", "Persian", "fa-IR"),
        LanguageOption("tr", "Turkish", "tr-TR"),
        LanguageOption("id", "Indonesian", "id-ID"),
        LanguageOption("ms", "Malay", "ms-MY"),
        LanguageOption("zh", "Chinese", "zh-CN"),
        LanguageOption("ja", "Japanese", "ja-JP"),
        LanguageOption("ko", "Korean", "ko-KR"),
        LanguageOption("ru", "Russian", "ru-RU"),
        LanguageOption("de", "German", "de-DE"),
        LanguageOption("fr", "French", "fr-FR"),
        LanguageOption("es", "Spanish", "es-ES"),
        LanguageOption("pt", "Portuguese", "pt-BR"),
        LanguageOption("it", "Italian", "it-IT"),
        LanguageOption("nl", "Dutch", "nl-NL"),
        LanguageOption("pl", "Polish", "pl-PL"),
        LanguageOption("uk", "Ukrainian", "uk-UA"),
        LanguageOption("ro", "Romanian", "ro-RO"),
        LanguageOption("el", "Greek", "el-GR"),
        LanguageOption("sv", "Swedish", "sv-SE"),
        LanguageOption("no", "Norwegian", "no-NO"),
        LanguageOption("da", "Danish", "da-DK"),
        LanguageOption("fi", "Finnish", "fi-FI"),
        LanguageOption("cs", "Czech", "cs-CZ"),
        LanguageOption("sk", "Slovak", "sk-SK"),
        LanguageOption("hu", "Hungarian", "hu-HU"),
        LanguageOption("bg", "Bulgarian", "bg-BG"),
        LanguageOption("hr", "Croatian", "hr-HR"),
        LanguageOption("sr", "Serbian", "sr-RS"),
        LanguageOption("sl", "Slovenian", "sl-SI"),
        LanguageOption("he", "Hebrew", "he-IL"),
        LanguageOption("th", "Thai", "th-TH"),
        LanguageOption("vi", "Vietnamese", "vi-VN"),
        LanguageOption("ta", "Tamil", "ta-IN"),
        LanguageOption("te", "Telugu", "te-IN"),
        LanguageOption("ml", "Malayalam", "ml-IN"),
        LanguageOption("kn", "Kannada", "kn-IN"),
        LanguageOption("gu", "Gujarati", "gu-IN"),
        LanguageOption("mr", "Marathi", "mr-IN"),
        LanguageOption("pa", "Punjabi", "pa-IN"),
        LanguageOption("ne", "Nepali", "ne-NP"),
        LanguageOption("si", "Sinhala", "si-LK"),
        LanguageOption("sw", "Swahili", "sw-KE"),
        LanguageOption("am", "Amharic", "am-ET"),
        LanguageOption("ha", "Hausa", "ha-NG"),
        LanguageOption("yo", "Yoruba", "yo-NG"),
        LanguageOption("zu", "Zulu", "zu-ZA"),
        LanguageOption("af", "Afrikaans", "af-ZA"),
        LanguageOption("sq", "Albanian", "sq-AL"),
        LanguageOption("az", "Azerbaijani", "az-AZ"),
        LanguageOption("kk", "Kazakh", "kk-KZ"),
        LanguageOption("uz", "Uzbek", "uz-UZ"),
        LanguageOption("ky", "Kyrgyz", "ky-KG"),
        LanguageOption("tg", "Tajik", "tg-TJ"),
        LanguageOption("mn", "Mongolian", "mn-MN"),
        LanguageOption("ka", "Georgian", "ka-GE"),
        LanguageOption("hy", "Armenian", "hy-AM"),
        LanguageOption("my", "Burmese", "my-MM"),
        LanguageOption("km", "Khmer", "km-KH"),
        LanguageOption("lo", "Lao", "lo-LA"),
        LanguageOption("fil", "Filipino", "fil-PH")
    )

    fun labelFor(code: String): String =
        all.firstOrNull { it.code.equals(code, ignoreCase = true) }?.label ?: code

    fun bcp47For(code: String): String {
        val c = code.trim()
        if (c.isBlank() || c.equals("auto", ignoreCase = true)) return ""
        val match = all.firstOrNull { it.code.equals(c, ignoreCase = true) }
        if (match != null) return match.bcp47
        // Already a BCP-47 tag such as "ur-PK"
        return if (c.contains("-")) c else ""
    }

    /** Maps a model-provided tag like "ur-PK" back to a stored short code. */
    fun codeForBcp47(tag: String?): String {
        val t = tag?.trim()?.lowercase().orEmpty()
        if (t.isBlank() || t == "auto") return "auto"
        val primary = t.substringBefore('-')
        return all.firstOrNull { it.code.equals(primary, ignoreCase = true) }?.code ?: primary
    }
}
