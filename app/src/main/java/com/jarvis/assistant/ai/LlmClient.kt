package com.jarvis.assistant.ai

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.data.ChatMessage
import com.jarvis.assistant.data.ChatRole
import com.jarvis.assistant.data.JarvisSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

sealed class LlmResult {
    data class Success(
        val action: JarvisAction,
        val raw: String,
        val modelUsed: String = ""
    ) : LlmResult()

    data class Error(val message: String) : LlmResult()
}

sealed class ModelDiscoveryResult {
    data class Success(
        val provider: String,
        val baseUrl: String,
        val models: List<String>
    ) : ModelDiscoveryResult()

    data class Error(val message: String) : ModelDiscoveryResult()
}

/**
 * Small LLM client supporting:
 * - Google Gemini (generativelanguage.googleapis.com) via :generateContent
 * - OpenAI-compatible chat completions (/v1/chat/completions)
 *
 * The endpoint style is inferred from the base URL.
 *
 * Features:
 * - discoverModels(): given an API key, detects the provider/base URL and returns a ranked
 *   list of chat models the key can use + the base URL to use.
 * - Automatic fallback: if the primary model is rate-limited (429), overloaded (5xx),
 *   missing (404), timed out, etc., the next model in the list is tried automatically.
 */
class LlmClient {

    private val gson = Gson()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun send(
        settings: JarvisSettings,
        history: List<ChatMessage>,
        userText: String,
        memories: List<String> = emptyList(),
        screenContext: String = ""
    ): LlmResult = withContext(Dispatchers.IO) {
        validateSettings(settings)?.let { return@withContext LlmResult.Error(it) }

        val chain = buildModelChain(settings)
        var lastError = ""
        for (model in chain) {
            try {
                val raw = callModel(settings, model, history, userText, memories, screenContext)
                val action = ActionParser.parse(raw)
                return@withContext LlmResult.Success(action, raw, model)
            } catch (e: ApiException) {
                lastError = e.message ?: "API error"
                if (!e.retryable) return@withContext LlmResult.Error(lastError)
            } catch (e: SocketTimeoutException) {
                lastError = "Network timeout: ${e.message ?: "model too slow"}".trim()
            } catch (e: UnknownHostException) {
                return@withContext LlmResult.Error("Network error: no internet connection (${e.message ?: "host not found"})")
            } catch (e: ConnectException) {
                return@withContext LlmResult.Error("Network error: cannot connect (${e.message ?: "connection refused"})")
            } catch (e: IOException) {
                lastError = "Network error: ${e.message ?: "check your internet connection"}"
            } catch (e: Exception) {
                lastError = "Unexpected error: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        LlmResult.Error(
            if (chain.size > 1) "$lastError (all ${chain.size} models busy/failed)"
            else lastError
        )
    }

    suspend fun testConnection(settings: JarvisSettings): LlmResult = withContext(Dispatchers.IO) {
        validateSettings(settings)?.let { return@withContext LlmResult.Error(it) }

        val chain = buildModelChain(settings)
        var lastError = ""
        for (model in chain) {
            try {
                val raw = callModel(settings, model, emptyList(), TEST_PROMPT, emptyList(), "")
                val action = ActionParser.parse(raw)
                return@withContext LlmResult.Success(action, raw, model)
            } catch (e: ApiException) {
                lastError = e.message ?: "API error"
                if (!e.retryable) return@withContext LlmResult.Error(lastError)
            } catch (e: UnknownHostException) {
                return@withContext LlmResult.Error("Network error: ${e.message ?: "check connection"}")
            } catch (e: ConnectException) {
                return@withContext LlmResult.Error("Network error: ${e.message ?: "check connection"}")
            } catch (e: IOException) {
                lastError = "Network error: ${e.message ?: "check connection"}"
            } catch (e: Exception) {
                lastError = "Unexpected error: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        LlmResult.Error(
            if (chain.size > 1) "$lastError (all ${chain.size} models busy/failed)"
            else lastError
        )
    }

    /**
     * Uses the API key to infer the provider/base URL, lists the available chat models
     * from the provider, and returns them ranked (best first for this assistant).
     * The first model in the returned list should be auto-selected; the rest are fallbacks.
     */
    suspend fun discoverModels(
        rawKey: String,
        currentBaseUrl: String
    ): ModelDiscoveryResult = withContext(Dispatchers.IO) {
        val key = rawKey.trim()
        if (key.isBlank()) return@withContext ModelDiscoveryResult.Error("API key is empty.")

        val baseUrl = inferBaseUrl(key, currentBaseUrl.trim().trimEnd('/'))
        val isGemini = isGeminiBase(baseUrl)
        try {
            val models = if (isGemini) fetchGeminiModels(baseUrl, key) else fetchOpenAiModels(baseUrl, key)
            if (models.isEmpty()) {
                ModelDiscoveryResult.Error("API key works, but no chat models were found for this provider.")
            } else {
                ModelDiscoveryResult.Success(
                    provider = if (isGemini) "Gemini" else "OpenAI-compatible",
                    baseUrl = baseUrl,
                    models = models
                )
            }
        } catch (e: ApiException) {
            ModelDiscoveryResult.Error(e.message ?: "API error")
        } catch (e: IOException) {
            ModelDiscoveryResult.Error("Network error: ${e.message ?: "check your internet connection"}")
        } catch (e: Exception) {
            ModelDiscoveryResult.Error("Unexpected error: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun validateSettings(settings: JarvisSettings): String? = when {
        settings.apiKey.isBlank() -> "API key missing. Open Settings and paste your API key."
        settings.baseUrl.isBlank() -> "Base URL missing. Open Settings and set a base URL."
        settings.modelName.isBlank() -> "Model name missing. Open Settings and set a model name."
        else -> null
    }

    private fun callModel(
        settings: JarvisSettings,
        model: String,
        history: List<ChatMessage>,
        userText: String,
        memories: List<String>,
        screenContext: String
    ): String {
        return if (isGeminiBase(settings.baseUrl)) {
            callGemini(settings, model, history, userText, memories, screenContext)
        } else {
            callOpenAiCompatible(settings, model, history, userText, memories, screenContext)
        }
    }

    /**
     * Ordered model list to try: user's selected model first, then discovered available
     * models, then built-in defaults for the provider as a last resort.
     */
    private fun buildModelChain(settings: JarvisSettings): List<String> {
        val isGemini = isGeminiBase(settings.baseUrl)
        val ordered = LinkedHashSet<String>()
        settings.modelName.trim().takeIf { it.isNotBlank() }?.let { ordered.add(it) }
        settings.availableModels.forEach { m ->
            m.trim().takeIf { it.isNotBlank() }?.let { ordered.add(it) }
        }
        val defaults = if (isGemini) GEMINI_PREFERRED else OPENAI_PREFERRED
        defaults.forEach { ordered.add(it) }
        return ordered.toList().take(MAX_ATTEMPTS)
    }

    private fun isGeminiBase(baseUrl: String): Boolean {
        val b = baseUrl.lowercase()
        return b.contains("generativelanguage.googleapis.com") || b.contains("googleapis.com")
    }

    /**
     * Infers the correct base URL from the API key prefix, unless the user already
     * entered a matching custom base URL.
     */
    private fun inferBaseUrl(key: String, current: String): String {
        val geminiDefault = "https://generativelanguage.googleapis.com"
        val openAiDefault = "https://api.openai.com/v1"
        val openRouterDefault = "https://openrouter.ai/api/v1"
        val groqDefault = "https://api.groq.com/openai/v1"
        return when {
            key.startsWith("AIza") -> geminiDefault
            key.startsWith("sk-or-") -> openRouterDefault
            key.startsWith("gsk_") -> groqDefault
            key.startsWith("sk-") ->
                if (current.isBlank() || current.contains("googleapis.com")) openAiDefault else current
            else -> if (current.isBlank()) geminiDefault else current
        }
    }

    private fun fetchGeminiModels(base: String, key: String): List<String> {
        val encodedKey = URLEncoder.encode(key, "UTF-8")
        val url = "$base/v1beta/models?key=$encodedKey&pageSize=1000"
        val request = Request.Builder().url(url).get().build()
        client.newCall(request).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw apiException(response.code, responseBody)
            val root = JsonParser.parseString(responseBody).asJsonObject
            val arr = root.getAsJsonArray("models") ?: return emptyList()
            val names = mutableListOf<String>()
            for (el in arr) {
                val obj = el.asJsonObject
                val name = obj.get("name")?.asString?.removePrefix("models/") ?: continue
                val methods = obj.getAsJsonArray("supportedGenerationMethods")
                val supportsGenerate = methods?.any { it.isJsonPrimitive && it.asString == "generateContent" } ?: false
                if (!supportsGenerate) continue
                val lower = name.lowercase()
                if (GEMINI_EXCLUDED_PARTS.any { lower.contains(it) }) continue
                names.add(name)
            }
            return rankGemini(names).take(MAX_AVAILABLE_MODELS)
        }
    }

    private fun fetchOpenAiModels(base: String, key: String): List<String> {
        val url = if (base.endsWith("/v1")) "$base/models" else "$base/v1/models"
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Authorization", "Bearer $key")
            .header("Content-Type", "application/json")
            .build()
        client.newCall(request).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw apiException(response.code, responseBody)
            val root = JsonParser.parseString(responseBody).asJsonObject
            val arr = root.getAsJsonArray("data") ?: return emptyList()
            val ids = mutableListOf<String>()
            for (el in arr) {
                val id = el.asJsonObject.get("id")?.asString ?: continue
                val lower = id.lowercase()
                if (OPENAI_EXCLUDED_PARTS.any { lower.contains(it) }) continue
                ids.add(id)
            }
            return rankOpenAi(ids).take(MAX_AVAILABLE_MODELS)
        }
    }

    private fun rankGemini(models: List<String>): List<String> {
        return models.distinct().sortedWith(
            compareByDescending<String> { geminiScore(it) }.thenBy { it }
        )
    }

    private fun geminiScore(model: String): Int {
        val m = model.lowercase()
        var score = 0
        val version = Regex("gemini-(\\d+(?:\\.\\d+)?)").find(m)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
        score += (version * 100).toInt()
        score += when {
            m.contains("flash-lite") -> 260
            m.contains("flash") -> 200
            else -> 0
        }
        if (m.contains("pro")) score -= 50
        if (m.contains("thinking")) score -= 150
        if (m.contains("latest")) score += 20
        if (m.contains("preview")) score -= 150
        if (m.contains("exp")) score -= 400
        if (Regex("-(001|002|003)$").containsMatchIn(m)) score -= 10
        return score
    }

    private fun rankOpenAi(models: List<String>): List<String> {
        return models.distinct().sortedWith(
            compareByDescending<String> { openAiScore(it) }.thenBy { it }
        )
    }

    private fun openAiScore(model: String): Int {
        val m = model.lowercase()
        var score = 0
        val idx = OPENAI_PREFERRED.indexOfFirst {
            m == it || m.endsWith("/$it") || m.startsWith("$it-") ||
                m.contains("$it-") || m.contains("/$it-")
        }
        if (idx >= 0) score += 5000 - idx * 300
        if (m.contains("mini") || m.contains("flash")) score += 300
        if (m.contains(":free") || m.endsWith("-free")) score += 150
        if (m.contains("preview")) score -= 300
        if (m.contains("exp")) score -= 500
        if (m.contains("thinking")) score -= 100
        if (m.contains("coder")) score -= 50
        return score
    }

    private fun callGemini(
        settings: JarvisSettings,
        model: String,
        history: List<ChatMessage>,
        userText: String,
        memories: List<String>,
        screenContext: String
    ): String {
        return try {
            executeGemini(settings, model, history, userText, memories, screenContext, minimal = false)
        } catch (e: ApiException) {
            // Some Gemini models reject newer optional fields (thinkingConfig / responseMimeType).
            // Retry once with a minimal, widely-supported body before giving up.
            if (e.code == 400) {
                executeGemini(settings, model, history, userText, memories, screenContext, minimal = true)
            } else {
                throw e
            }
        }
    }

    private fun executeGemini(
        settings: JarvisSettings,
        model: String,
        history: List<ChatMessage>,
        userText: String,
        memories: List<String>,
        screenContext: String,
        minimal: Boolean
    ): String {
        val base = settings.baseUrl.trimEnd('/')
        val url = "$base/v1beta/models/$model:generateContent?key=${settings.apiKey.trim()}"

        val systemInstruction = JsonObject().apply {
            add("parts", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty(
                        "text",
                        ActionSchema.systemPrompt(settings.language, memories, settings.mood, screenContext)
                    )
                })
            })
        }

        val contents = JsonArray()
        // include recent history for context (last 16 messages)
        val recent = history.takeLast(16).filter { it.role == ChatRole.USER || it.role == ChatRole.ASSISTANT }
        for (msg in recent) {
            contents.add(JsonObject().apply {
                addProperty("role", if (msg.role == ChatRole.USER) "user" else "model")
                add("parts", JsonArray().apply {
                    add(JsonObject().apply { addProperty("text", msg.text) })
                })
            })
        }
        // current user message
        contents.add(JsonObject().apply {
            addProperty("role", "user")
            add("parts", JsonArray().apply {
                add(JsonObject().apply { addProperty("text", userText) })
            })
        })

        val lowerModel = model.lowercase()
        val generationConfig = JsonObject().apply {
            addProperty("temperature", 0.4)
            addProperty("topP", 0.95)
            addProperty("maxOutputTokens", 512)
            if (!minimal) {
                addProperty("responseMimeType", "application/json")
                // Disable slow "thinking" on Gemini 2.5/3 Flash models for fast replies
                if (lowerModel.contains("flash") && (lowerModel.contains("2.5") || lowerModel.contains("3"))) {
                    add("thinkingConfig", JsonObject().apply { addProperty("thinkingBudget", 0) })
                }
            }
        }
        val body = JsonObject().apply {
            add("system_instruction", systemInstruction)
            add("contents", contents)
            add("generationConfig", generationConfig)
        }

        val request = Request.Builder()
            .url(url)
            .post(gson.toJson(body).toRequestBody(jsonMedia))
            .header("Content-Type", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw apiException(response.code, responseBody)
            }
            val root = JsonParser.parseString(responseBody).asJsonObject
            val candidates = root.getAsJsonArray("candidates")
                ?: throw ApiException("Gemini response missing candidates. Raw: ${responseBody.take(300)}")
            if (candidates.size() == 0) throw ApiException("Gemini returned no candidates.")
            val content = candidates[0].asJsonObject.getAsJsonObject("content")
                ?: throw ApiException("Gemini candidate missing content.")
            val parts = content.getAsJsonArray("parts")
                ?: throw ApiException("Gemini content missing parts.")
            val text = parts[0].asJsonObject.get("text")?.asString
                ?: throw ApiException("Gemini part missing text.")
            return text
        }
    }

    private fun callOpenAiCompatible(
        settings: JarvisSettings,
        model: String,
        history: List<ChatMessage>,
        userText: String,
        memories: List<String>,
        screenContext: String
    ): String {
        return try {
            executeOpenAi(settings, model, history, userText, memories, screenContext, minimal = false)
        } catch (e: ApiException) {
            // Some OpenAI-compatible providers/models reject response_format or temperature.
            // Retry once with only model + messages (widely supported).
            if (e.code == 400) {
                executeOpenAi(settings, model, history, userText, memories, screenContext, minimal = true)
            } else {
                throw e
            }
        }
    }

    private fun executeOpenAi(
        settings: JarvisSettings,
        model: String,
        history: List<ChatMessage>,
        userText: String,
        memories: List<String>,
        screenContext: String,
        minimal: Boolean
    ): String {
        val base = settings.baseUrl.trimEnd('/')
        val url = if (base.endsWith("/v1")) "$base/chat/completions" else "$base/v1/chat/completions"

        val messages = JsonArray()
        messages.add(JsonObject().apply {
            addProperty("role", "system")
            addProperty(
                "content",
                ActionSchema.systemPrompt(settings.language, memories, settings.mood, screenContext)
            )
        })
        val recent = history.takeLast(16).filter { it.role == ChatRole.USER || it.role == ChatRole.ASSISTANT }
        for (msg in recent) {
            messages.add(JsonObject().apply {
                addProperty("role", if (msg.role == ChatRole.USER) "user" else "assistant")
                addProperty("content", msg.text)
            })
        }
        messages.add(JsonObject().apply {
            addProperty("role", "user")
            addProperty("content", userText)
        })

        val body = JsonObject().apply {
            addProperty("model", model)
            add("messages", messages)
            if (!minimal) {
                addProperty("temperature", 0.4)
                addProperty("max_tokens", 512)
                // Ask for JSON mode when supported; ignored by servers that don't support it.
                add("response_format", JsonObject().apply { addProperty("type", "json_object") })
            }
        }

        val request = Request.Builder()
            .url(url)
            .post(gson.toJson(body).toRequestBody(jsonMedia))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer ${settings.apiKey.trim()}")
            .build()

        client.newCall(request).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw apiException(response.code, responseBody)
            }
            val root = JsonParser.parseString(responseBody).asJsonObject
            val choices = root.getAsJsonArray("choices")
                ?: throw ApiException("OpenAI response missing choices. Raw: ${responseBody.take(300)}")
            if (choices.size() == 0) throw ApiException("OpenAI returned no choices.")
            val message = choices[0].asJsonObject.getAsJsonObject("message")
                ?: throw ApiException("Choice missing message.")
            val content = message.get("content")?.asString
                ?: throw ApiException("Message missing content.")
            return content
        }
    }

    private fun apiException(code: Int, body: String): ApiException {
        val detail = try {
            val root = JsonParser.parseString(body).asJsonObject
            when {
                root.has("error") && root.get("error").isJsonObject -> {
                    val err = root.getAsJsonObject("error")
                    err.get("message")?.asString ?: err.toString()
                }
                root.has("error") && root.get("error").isJsonPrimitive -> root.get("error").asString
                else -> body.take(300)
            }
        } catch (_: Exception) {
            body.take(300)
        }
        val message = when (code) {
            400 -> {
                val lower = detail.lowercase()
                if (lower.contains("api key not valid") || lower.contains("api_key_invalid") ||
                    lower.contains("api key expired") || lower.contains("invalid api key")
                ) {
                    "API key is not valid (400). Copy the key again from your provider and re-enter it in Settings. Details: $detail"
                } else {
                    "Bad request (400): $detail"
                }
            }
            401, 403 -> "Invalid or unauthorized API key ($code): $detail"
            404 -> "Model or endpoint not found (404): $detail. Check base URL and model name."
            429 -> "Rate limited (429): $detail"
            in 500..599 -> "Server error ($code): $detail"
            else -> "API error ($code): $detail"
        }
        val retryable = code == 404 || code == 408 || code == 409 || code == 425 ||
            code == 429 || code in 500..599
        return ApiException(message, code, retryable)
    }

    companion object {
        private const val MAX_ATTEMPTS = 5
        private const val MAX_AVAILABLE_MODELS = 10
        private const val TEST_PROMPT =
            "Reply with JSON only: {\"action\":\"speak_only\",\"reply\":\"Connection OK\",\"target\":null,\"language\":\"en-US\",\"confidence\":1.0}"

        private val GEMINI_PREFERRED = listOf(
            "gemini-2.5-flash",
            "gemini-2.5-flash-lite",
            "gemini-2.0-flash",
            "gemini-2.0-flash-lite",
            "gemini-1.5-flash",
            "gemini-1.5-flash-8b",
            "gemini-2.5-pro",
            "gemini-1.5-pro"
        )

        private val OPENAI_PREFERRED = listOf(
            "gpt-4o-mini",
            "gpt-4.1-mini",
            "gpt-5-mini",
            "gpt-4o",
            "gpt-4.1",
            "gpt-5",
            "o4-mini",
            "o3-mini",
            "gpt-4-turbo",
            "gpt-3.5-turbo"
        )

        private val GEMINI_EXCLUDED_PARTS = listOf(
            "embed", "aqa", "imagen", "veo", "tts", "audio", "native-audio",
            "robotics", "learnlm", "computer-use", "deep-research", "antigravity", "gemma"
        )

        private val OPENAI_EXCLUDED_PARTS = listOf(
            "embed", "whisper", "tts", "dall-e", "moderation", "audio", "realtime",
            "image", "sora", "transcribe", "search", "babbage", "davinci", "curie",
            "text-", "codex", "computer-use", "deep-research", "robotics", "aqa",
            "veo", "imagen", "flux", "stable-diffusion", "sdxl", "recraft", "midjourney",
            "seedream", "kling", "runway", "lyria", "llama-guard", "guard"
        )
    }
}

class ApiException(
    message: String,
    val code: Int = 0,
    val retryable: Boolean = false
) : Exception(message)
