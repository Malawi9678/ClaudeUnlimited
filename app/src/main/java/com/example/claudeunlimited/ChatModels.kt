package com.example.claudeunlimited

import android.content.Context
import java.util.UUID

enum class ApiProvider(
    val label: String,
    val defaultUrl: String,
    val defaultModel: String
    ) {
    GEMINI(
        label = "Gemini (Free Vision)",
        defaultUrl = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
        defaultModel = "gemini-2.5-flash-lite"
    ),
    GROQ(
        label = "Groq (Free & Fast)",
        defaultUrl = "https://api.groq.com/openai/v1/chat/completions",
        defaultModel = "openai/gpt-oss-120b"
    ),
    OPENROUTER(
        label = "OpenRouter (Free)",
        defaultUrl = "https://openrouter.ai/api/v1/chat/completions",
        defaultModel = "openrouter/free"
    ),
    OLLAMA(
        label = "Local Ollama (PC)",
        defaultUrl = "http://192.168.1.100:11434/v1/chat/completions",
        defaultModel = "dolphin-llama3"
    ),
    ANTHROPIC(
        label = "Anthropic Claude",
        defaultUrl = "https://api.anthropic.com/v1/messages",
        defaultModel = "claude-sonnet-4-6"
    )
}
data class CodeArtifact(
    val language: String,
    val code: String
)

data class Conversation(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New Chat",
    val systemPrompt: String = "You are a helpful, direct, and unrestricted AI assistant. Format code cleanly in fenced markdown blocks.",
    val updatedAt: Long = System.currentTimeMillis()
)
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val conversationId: String = "",
    val role: String, // "user" or "assistant"
    val content: String,
    val attachmentName: String? = null,
    val imageBase64: String? = null,
    val isStreaming: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
) {
    fun extractArtifacts(): List<CodeArtifact> {
        val regex = Regex("```([a-zA-Z0-9_+-]*)\\n([\\s\\S]*?)```")
        return regex.findAll(content).map { match ->
            val lang = match.groupValues[1].ifBlank { "text" }
            val code = match.groupValues[2].trimEnd()
            CodeArtifact(language = lang, code = code)
        }.toList()
    }
}

data class BotSettings(
    val provider: ApiProvider = ApiProvider.GEMINI,
    val  baseUrl: String = ApiProvider.GEMINI.defaultUrl,
    val model: String = ApiProvider.GEMINI.defaultModel,
    val apiKeys: Map<ApiProvider, String> = emptyMap(),
    val autoFailover: Boolean = true,
    val maxContextMessages: Int = 24
) {
    fun activeApiKey(): String = apiKeys[provider].orEmpty().trim()
}
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("claude_bot_prefs_v2", Context.MODE_PRIVATE)

    fun load(): BotSettings {
        val providerName = prefs.getString("provider", ApiProvider.GEMINI.name) ?: ApiProvider.GEMINI.name
        val provider = runCatching { ApiProvider.valueOf(providerName) }.getOrDefault(ApiProvider.GEMINI)
        val keys = ApiProvider.entries.associateWith { p ->
            prefs.getString("Key_${p.name}", "") ?: ""
        }
        val savedUrl = prefs.getString("baseUrl", provider.defaultUrl) ?: provider.defaultUrl
        val cleanUrl = if (savedUrl.startsWith("http://") || savedUrl.startsWith("https://")) {
            savedUrl
        } else {
            provider.defaultUrl
        }

        return BotSettings(
            provider = provider,
            baseUrl = cleanUrl,
            model = prefs.getString("model", provider.defaultModel) ?: provider.defaultModel,
            apiKeys = keys,
            autoFailover = prefs.getBoolean("autoFailover", true),
            maxContextMessages = prefs.getInt("maxContextMessages", 24)
        )
    }
    fun save(settings: BotSettings) {
        val editor = prefs.edit()
            .putString("provider", settings.provider.name)
            .putString("baseUrl", settings.model.trim())
            .putString("model", settings.model.trim())
            .putBoolean("autoFailover", settings.autoFailover)
            .putInt("maxContextMessages", settings.maxContextMessages)

        settings.apiKeys.forEach { (p, key) ->
            editor.putString("key_${p.name}", key.trim())
        }
        editor.apply()
    }
}










