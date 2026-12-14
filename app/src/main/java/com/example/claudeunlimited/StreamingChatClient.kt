package com.example.claudeunlimited

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

class StreamingChatClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS) // No timeout while tokens stream
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun streamCompletion(
        settings: BotSettings,
        systemPrompt: String,
        fullHistory: List<ChatMessage>
    ): Flow<String> = callbackFlow {
        val recentMessages = fullHistory
            .filter { it.content.isNotBlank() || it.imageBase64 != null }
            .takeLast(settings.maxContextMessages)
        // Build primary + backup candidate list for automatic free-tier failover
        val candidates = mutableListOf(
            Triple(settings.provider, settings.baseUrl, settings.model)
        )
        if (settings.autoFailover) {
            listOf(ApiProvider.GEMINI, ApiProvider.GROQ, ApiProvider.OPENROUTER).forEach { backup ->
                if (backup != settings.provider && !settings.apiKeys[backup].isNullOrBlank()) {
                    candidates.add(Triple(backup, backup.defaultUrl, backup.defaultModel))
                }
            }
        }

        var activeCall: okhttp3.Call? = null
        var succeeded = false
        var lastError: Exception? = null

        for ((index, candidate) in candidates.withIndex()) {
            val (provider, url, model) = candidate
            val apiKey = settings.apiKeys[provider].orEmpty().trim()

            try {
                val request = if (provider == ApiProvider.ANTHROPIC) {
                    buildAnthropicRequest(url, apiKey, model, systemPrompt, recentMessages)
                } else {
                    buildOpenAiRequest(url, apiKey, model, systemPrompt, recentMessages)
                }
                val call = client.newCall(request)
                activeCall = call
                val response = call.execute()

                if (!response.isSuccessful) {
                    val code = response.code
                    val errBody = response.body?.string().orEmpty()
                    response.close()
                    // Fail over on rate limit (429) or overloaded server (503) if another free key exists
                    if ((code == 429 || code == 503) && index < candidates.lastIndex) {
                        continue
                    }
                    throw IllegalStateException("HTTP $code (${provider.label}): $errBody ")
                }
                val body = response.body ?: throw IllegalStateException("Empty response stream")
                BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        val raw = line?.trim() ?: continue
                        if (!raw.startsWith("data:")) continue

                        val payload = raw.removePrefix("data:").trim()
                        if (payload == "[DONE]" || payload.isEmpty()) continue

                        val token = parseDeltaToken(provider, payload)
                        if (!token.isNullOrEmpty()) {
                            trySend(token)
                        }
                    }
                }
                succeeded = true
                break
            } catch (e: Exception) {
                lastError = e
            }
        }

        if (succeeded) {
            close()
        } else {
            close(lastError ?: IllegalStateException("Unable to reach AI provider"))
        }

        awaitClose { activeCall?.cancel() }
    }.flowOn(Dispatchers.IO)

    private fun buildAnthropicRequest(
        url: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        messages: List<ChatMessage>
    ): Request {
        val msgArray = JSONArray()
        messages.forEach { msg ->
            val obj = JSONObject().apply { put("role", msg.role) }
            if (msg.imageBase64 != null && msg.role == "user") {
                val contentParts = JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("type", "image")
                            put("source", JSONObject().apply {
                                put("type", "base64")
                                put("media_type", "image/jpeg")
                                put("data", msg.imageBase64)
                            })
                        }
                    )
                    put(
                        JSONObject().apply {
                            put("type", "text")
                            put("text", msg.content.ifBlank { "Analyze this image." })
                        }
                    )
                }
                obj.put("content", contentParts)
            } else {
                obj.put("content", msg.content)
            }
            msgArray.put(obj)
        }

        val jsonBody = JSONObject().apply {
            put("model", model)
            put("max_tokens", 8192)
            put("stream", true)
            if (systemPrompt.isNotBlank()) put("system", systemPrompt)
            put("messages", msgArray)
        }
        return Request.Builder()
            .url(url)
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("content-type", "application/json")
            .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
            .build()
    }

    private fun buildOpenAiRequest(
        url: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        messages: List<ChatMessage>
    ): Request {
        val msgArray = JSONArray()
        if (systemPrompt.isNotBlank()) {
            msgArray.put(
                JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                }
            )
        }
        messages.forEach { msg ->
            val obj = JSONObject().apply { put("role", msg.role) }
            if (msg.imageBase64 != null && msg.role == "user") {
                val contentParts = JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("type", "text")
                            put("text", msg.content.ifBlank { "Describe and analyze this image." })
                        }
                    )
                    put(
                        JSONObject().apply {
                            put("type", "image_url")
                            put("image_url", JSONObject().apply {
                                put("url", "data:image/jpe;base64,${msg.imageBase64}")
                            })
                        }
                    )
                }
                obj.put("content", contentParts)
            } else {
                obj.put("content", msg.content)
            }
            msgArray.put(obj)
        }

        val jsonBody = JSONObject().apply {
            put("model", model)
            put("stream", true)
            put("messages", msgArray)
        }
        val builder = Request.Builder()
            .url(url)
            .addHeader("content-type", "application/json")
            .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))

        if (apiKey.isNotBlank()) {
            builder.addHeader("Authorization", "Bearer $apiKey")
        }
        return builder.build()
    }

    private fun parseDeltaToken(provider: ApiProvider, jsonPayload: String): String? {
        return runCatching {
            val obj = JSONObject(jsonPayload)
            if (provider == ApiProvider.ANTHROPIC) {
                when (obj.optString("type")) {
                    "content_block_delta" -> {
                        val delta = obj.optJSONObject("delta")
                        if (delta?.optString("type") == "text_delta") delta.optString("text") else null
                    }

                    "error" -> "\n[Error: ${obj.optJSONObject("error")?.optString("content")}]"
                    else -> null
                }
            } else {
                val choices = obj.optJSONArray("choices") ?: return null
                if (choices.length() == 0) return null
                choices.getJSONObject(0).optJSONObject("delta")?.optString("content")
            }
        }.getOrNull()
    }
}