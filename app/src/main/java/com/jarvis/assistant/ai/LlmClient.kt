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
import java.util.concurrent.TimeUnit

sealed class LlmResult {
    data class Success(val action: JarvisAction, val raw: String) : LlmResult()
    data class Error(val message: String) : LlmResult()
}

/**
 * Small LLM client supporting:
 * - Google Gemini (generativelanguage.googleapis.com) via :generateContent
 * - OpenAI-compatible chat completions (/v1/chat/completions)
 *
 * The endpoint style is inferred from the base URL.
 */
class LlmClient {

    private val gson = Gson()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun send(
        settings: JarvisSettings,
        history: List<ChatMessage>,
        userText: String
    ): LlmResult = withContext(Dispatchers.IO) {
        if (settings.apiKey.isBlank()) {
            return@withContext LlmResult.Error("API key missing. Open Settings and paste your API key.")
        }
        if (settings.baseUrl.isBlank()) {
            return@withContext LlmResult.Error("Base URL missing. Open Settings and set a base URL.")
        }
        if (settings.modelName.isBlank()) {
            return@withContext LlmResult.Error("Model name missing. Open Settings and set a model name.")
        }

        try {
            val isGemini = settings.baseUrl.contains("generativelanguage.googleapis.com") ||
                    settings.baseUrl.contains("googleapis.com")
            val raw = if (isGemini) {
                callGemini(settings, history, userText)
            } else {
                callOpenAiCompatible(settings, history, userText)
            }
            val action = ActionParser.parse(raw)
            LlmResult.Success(action, raw)
        } catch (e: IOException) {
            LlmResult.Error("Network error: ${e.message ?: "check your internet connection"}")
        } catch (e: ApiException) {
            LlmResult.Error(e.message ?: "API error")
        } catch (e: Exception) {
            LlmResult.Error("Unexpected error: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    suspend fun testConnection(settings: JarvisSettings): LlmResult = withContext(Dispatchers.IO) {
        if (settings.apiKey.isBlank()) return@withContext LlmResult.Error("API key is empty.")
        if (settings.baseUrl.isBlank()) return@withContext LlmResult.Error("Base URL is empty.")
        if (settings.modelName.isBlank()) return@withContext LlmResult.Error("Model name is empty.")
        try {
            val isGemini = settings.baseUrl.contains("generativelanguage.googleapis.com") ||
                    settings.baseUrl.contains("googleapis.com")
            val raw = if (isGemini) {
                callGemini(settings, emptyList(), "Reply with JSON only: {\"action\":\"speak_only\",\"reply\":\"Connection OK\",\"target\":null,\"language\":\"en-US\",\"confidence\":1.0}")
            } else {
                callOpenAiCompatible(settings, emptyList(), "Reply with JSON only: {\"action\":\"speak_only\",\"reply\":\"Connection OK\",\"target\":null,\"language\":\"en-US\",\"confidence\":1.0}")
            }
            val action = ActionParser.parse(raw)
            LlmResult.Success(action, raw)
        } catch (e: IOException) {
            LlmResult.Error("Network error: ${e.message ?: "check connection"}")
        } catch (e: ApiException) {
            LlmResult.Error(e.message ?: "API error")
        } catch (e: Exception) {
            LlmResult.Error("Unexpected error: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun callGemini(settings: JarvisSettings, history: List<ChatMessage>, userText: String): String {
        val base = settings.baseUrl.trimEnd('/')
        val model = settings.modelName.trim()
        val url = "$base/v1beta/models/$model:generateContent?key=${settings.apiKey.trim()}"

        val systemInstruction = JsonObject().apply {
            add("parts", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("text", ActionSchema.systemPrompt(settings.language))
                })
            })
        }

        val contents = JsonArray()
        // include recent history for context (last 10 turns)
        val recent = history.takeLast(10).filter { it.role == ChatRole.USER || it.role == ChatRole.ASSISTANT }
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

        val body = JsonObject().apply {
            add("system_instruction", systemInstruction)
            add("contents", contents)
            add("generationConfig", JsonObject().apply {
                addProperty("temperature", 0.4)
                addProperty("topP", 0.95)
                addProperty("maxOutputTokens", 1024)
                addProperty("responseMimeType", "application/json")
            })
        }

        val request = Request.Builder()
            .url(url)
            .post(gson.toJson(body).toRequestBody(jsonMedia))
            .header("Content-Type", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw ApiException(formatApiError(response.code, responseBody))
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

    private fun callOpenAiCompatible(settings: JarvisSettings, history: List<ChatMessage>, userText: String): String {
        val base = settings.baseUrl.trimEnd('/')
        val url = if (base.endsWith("/v1")) "$base/chat/completions" else "$base/v1/chat/completions"

        val messages = JsonArray()
        messages.add(JsonObject().apply {
            addProperty("role", "system")
            addProperty("content", ActionSchema.systemPrompt(settings.language))
        })
        val recent = history.takeLast(10).filter { it.role == ChatRole.USER || it.role == ChatRole.ASSISTANT }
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
            addProperty("model", settings.modelName.trim())
            add("messages", messages)
            addProperty("temperature", 0.4)
            addProperty("max_tokens", 1024)
            // Ask for JSON mode when supported; ignored by servers that don't support it.
            add("response_format", JsonObject().apply { addProperty("type", "json_object") })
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
                throw ApiException(formatApiError(response.code, responseBody))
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

    private fun formatApiError(code: Int, body: String): String {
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
        return when (code) {
            400 -> "Bad request (400): $detail"
            401, 403 -> "Invalid or unauthorized API key ($code): $detail"
            404 -> "Model or endpoint not found (404): $detail. Check base URL and model name."
            429 -> "Rate limited (429): $detail"
            in 500..599 -> "Server error ($code): $detail"
            else -> "API error ($code): $detail"
        }
    }
}

class ApiException(message: String) : Exception(message)
