package com.example.claudeunlimited

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class PendingAttachment(
    val name: String,
    val imageBase64: String? = null,
    val extractedText: String? = null
)
data class ChatUiState(
    val conversations: List<Conversation> = emptyList(),
    val currentConversation: Conversation = Conversation(),
    val messages: List<ChatMessage> = emptyList(),
    val inputText: String = "",
    val pendingAttachment: PendingAttachment? = null,
    val isGenerating: Boolean = false,
    val settings: BotSettings = BotSettings(),
    val activeArtifact: CodeArtifact? = null,
    val showSettings: Boolean = false
)

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = SettingsStore(application)
    private val database = ChatDatabase(application)
    private val chatClient = StreamingChatClient()
    private var streamJob: Job? = null

    private val _uiState = MutableStateFlow(
        ChatUiState(settings = settingsStore.load())
    )
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val savedConvs = database.getAllConversations()
            if (savedConvs.isNotEmpty()) {
                val latest = savedConvs.first()
                val msgs = database.getMessages(latest.id)
                _uiState.update {
                    it.copy(
                        conversations = savedConvs,
                        currentConversation = latest,
                        messages = msgs
                    )
                }
            }
        }
    }

    fun updateInput(text: String) {
        _uiState.update { it.copy(inputText = text) }
    }

    fun toggleSettings(show: Boolean) {
        _uiState.update { it.copy(showSettings = show) }
    }

    fun openArtifact(artifact: CodeArtifact?) {
        _uiState.update { it.copy(activeArtifact = artifact) }
    }

    fun clearAttachment() {
        _uiState.update { it.copy(pendingAttachment = null) }
    }

    fun updateSystemPrompt(prompt: String) {
        val updated = _uiState.value.currentConversation.copy(
            systemPrompt = prompt,
            updatedAt = System.currentTimeMillis()
        )
        _uiState.update { it.copy(currentConversation = updated) }
        viewModelScope.launch(Dispatchers.IO) {
            if (_uiState.value.messages.isNotEmpty()) {
                database.upsertConversation(updated)
                refreshConversationList()
            }
        }
    }

    fun saveSettings(newSettings: BotSettings) {
        settingsStore.save(newSettings)
        _uiState.update { it.copy(settings = newSettings, showSettings = false) }
    }

    fun startNewChat() {
        stopGeneration()
        _uiState.update {
            it.copy(
                currentConversation = Conversation(),
                messages = emptyList(),
                pendingAttachment = null
            )
        }
    }

    fun selectConversation(conversation: Conversation) {
        stopGeneration()
        viewModelScope.launch(Dispatchers.IO) {
            val msgs = database.getMessages(conversation.id)
            _uiState.update {
                it.copy(
                    currentConversation = conversation,
                    messages = msgs,
                    pendingAttachment = null
                )
            }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            database.deleteConversation(conversationId)
            val remaining = database.getAllConversations()
            if (_uiState.value.currentConversation.id == conversationId) {
                val next = remaining.firstOrNull() ?: Conversation()
                val nextMsgs = if (remaining.isNotEmpty()) database.getMessages(next.id) else emptyList()
                _uiState.update {
                    it.copy(
                        conversations = remaining,
                        currentConversation = next,
                        messages = nextMsgs
                    )
                }
            } else {
                _uiState.update { it.copy(conversations = remaining) }
            }
        }
    }

    fun attachUri(uri: Uri) {
        val context = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val mimeType = context.contentResolver.getType(uri).orEmpty()
            val fileName = queryFileName(uri) ?: "Attached file"

            if (mimeType.startsWith("image/")) {
                val base64 = encodeResizedImage(uri)
                if (base64 != null) {
                    _uiState.update {
                        it.copy(pendingAttachment = PendingAttachment(name = fileName, imageBase64 = base64))
                    }
                }
            } else {
                val text = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                        reader.readText().take(24_000)
                    }
                }.getOrNull()
                if (!text.isNullOrBlank()) {
                    _uiState.update {
                        it.copy(pendingAttachment = PendingAttachment(name = fileName, extractedText = text))
                    }
                }
            }
        }
    }

    fun stopGeneration() {
        streamJob?.cancel()
        streamJob = null
        _uiState.update { state ->
            state.copy(
                isGenerating = false,
                messages = state.messages.map { it.copy(isStreaming = false) }
            )
        }
    }

    fun sendMessage() {
        val prompt = _uiState.value.inputText.trim()
        val attachment = _uiState.value.pendingAttachment
        if ((prompt.isEmpty() && attachment == null) || _uiState.value.isGenerating) return

        val currentSettings = _uiState.value.settings
        if (currentSettings.provider != ApiProvider.OLLAMA && currentSettings.activeApiKey().isBlank()) {
            _uiState.update { it.copy(showSettings = true) }
            return
        }

        val combinedContent = buildString {
            if (attachment?.extractedText != null) {
                append("[Attached File: ${attachment.name}]\n```\n${attachment.extractedText}\n```\n\n")
            }
            append(prompt.ifBlank { "Analyze the attached file." })
        }

        val isFirstMessage = _uiState.value.messages.isEmpty()
        val convTitle = if (isFirstMessage) {
            (prompt.ifBlank { attachment?.name ?: "New Chat" }).take(42)
        } else {
            _uiState.value.currentConversation.title
        }
        val activeConv = _uiState.value.currentConversation.copy(
            title = convTitle,
            updatedAt = System.currentTimeMillis()
        )

        val userMsg = ChatMessage(
            conversationId = activeConv.id,
            role = "user",
            content = combinedContent,
            attachmentName = attachment?.name,
            imageBase64 = attachment?.imageBase64
        )
        val assistantMsg = ChatMessage(
            conversationId = activeConv.id,
            role = "assistant",
            content = "",
            isStreaming = true
        )
        val historyForApi = _uiState.value.messages + userMsg

        _uiState.update {
            it.copy(
                currentConversation = activeConv,
                messages = historyForApi + assistantMsg,
                inputText = "",
                pendingAttachment = null,
                isGenerating = true
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            database.upsertConversation(activeConv)
            database.insertMessage(userMsg)
            database.insertMessage(assistantMsg)
            refreshConversationList()
        }

        streamJob = viewModelScope.launch {
            val buffer = StringBuilder()
            chatClient.streamCompletion(currentSettings, activeConv.systemPrompt, historyForApi)
                .catch { throwable ->
                    val err = "\n\n[Connection Error: ${throwable.localizedMessage ?: "Unknown error"}]"
                    buffer.append(err)
                    updateAssistantMessage(assistantMsg.id, buffer.toString())
                }
                .onCompletion {
                    val finalContent = buffer.toString()
                    _uiState.update { state ->
                        state.copy(
                            isGenerating = false,
                            messages = state.messages.map { msg ->
                                if (msg.id == assistantMsg.id) msg.copy(isStreaming = false) else msg
                            }
                        )
                    }
                    withContext(Dispatchers.IO) {
                        database.updateMessageContent(assistantMsg.id, finalContent)
                    }
                }
                .collect { token ->
                    buffer.append(token)
                    updateAssistantMessage(assistantMsg.id, buffer.toString())
                }
        }
    }

    private fun updateAssistantMessage(messageId: String, fullContent: String) {
        _uiState.update { state ->
            state.copy(
                messages = state.messages.map { msg ->
                    if (msg.id == messageId) msg.copy(content = fullContent) else msg
                }
            )
        }
    }

    private fun refreshConversationList() {
        val list = database.getAllConversations()
        _uiState.update { it.copy(conversations = list) }
    }

    private fun queryFileName(uri: Uri): String? {
        val context = getApplication<Application>()
        return context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToNext()) cursor.getString(index) else null
        }
    }

    private fun encodeResizedImage(uri: Uri): String? {
        val context = getApplication<Application>()
        return runCatching {
            val original = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it)
            } ?: return null
            val maxDim = 800
            val scale = minOf(1f, maxDim.toFloat() / maxOf(original.width, original.height))
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    original,
                    (original.width * scale).toInt(),
                    (original.height * scale).toInt(),
                    true
                )
            } else {
                original
            }

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 75, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }
}