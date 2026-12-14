package com.example.claudeunlimited

import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch

val ClaudeBg = Color(0xFF191918)
val ClaudeSurface = Color(0xFF262624)
val ClaudeUserBubble = Color(0xFF30302E)
val ClaudeAccent = Color(0xFFD97757)
val ClaudeText = Color(0xFFECECEC)
val ClaudeMuted = Color(0xFF9E9D99)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(viewModel: ChatViewModel) {
    val state by viewModel.uiState.collectAsState()
    val listState = rememberLazyListState()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null){
            viewModel.attachUri(uri)
        }
    }
    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.content?.length) {
        if (state.messages.isNotEmpty()){
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = ClaudeSurface,
                modifier = Modifier.width(290.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    Text(
                        text = "Claude Unlimited",
                        color = ClaudeText,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            viewModel.startNewChat()
                            scope.launch { drawerState.close() }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ClaudeAccent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("New Chat", color = Color.White)
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("Saved History", color = ClaudeMuted, fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(8.dp))

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(state.conversations, key = { it.id}) { conv ->
                            val isSelected = conv.id == state.currentConversation.id
                            Surface(
                                color = if (isSelected) ClaudeUserBubble else Color.Transparent,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable{
                                        viewModel.selectConversation(conv)
                                        scope.launch { drawerState.close() }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = conv.title,
                                        color = ClaudeText,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { viewModel.deleteConversation(conv.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = "Delete",
                                            tint = ClaudeMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    ) {
        Scaffold(
            containerColor = ClaudeBg,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = ClaudeBg,
                        titleContentColor = ClaudeText
                    ),
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "History", tint = ClaudeText)
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = state.currentConversation.title,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${state.settings.model} • ${state.settings.provider.label}",
                                fontSize = 11.sp,
                                color = ClaudeMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.startNewChat() }) {
                            Icon(Icons.Default.Add, contentDescription = "New Chat", tint = ClaudeText)
                        }
                        IconButton(onClick = { viewModel.toggleSettings(true) }) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings", tint = ClaudeText)
                        }
                    }
                )
            },
            bottomBar = {
                ChatInputBar(
                    text = state.inputText,
                    attachment = state.pendingAttachment,
                    isGenerating = state.isGenerating,
                    onTextChange = viewModel::updateInput,
                    onAttachClick = {
                        filePickerLauncher.launch(arrayOf("image/*", "text/*", "application/json"))
                    },
                    onClearAttachment = viewModel::clearAttachment,
                    onSend = viewModel::sendMessage,
                    onStop = viewModel::stopGeneration
                )
            }
        ) { paddingValues ->
            if (state.messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "What can i help you build?",
                            color = ClaudeText,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Attach photos or code files with the paperclip, or tap Settings to add your free Gemini / Groq API key.",
                            color = ClaudeMuted,
                            fontSize = 14.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    items(state.messages, key = { it.id }) { message ->
                        MessageBubble(
                            message = message,
                            onOpenArtifact = { viewModel.openArtifact(it) }
                        )
                    }
                }
            }
        }
    }

    if (state.showSettings) {
        SettingsBottomSheet(
            current = state.settings,
            systemPrompt = state.currentConversation.systemPrompt,
            onDismiss = { viewModel.toggleSettings(false) },
            onSave = { newSettings, newPrompt ->
                viewModel.updateSystemPrompt(newPrompt)
                viewModel.saveSettings(newSettings)
            }
        )
    }

    state.activeArtifact?.let { artifact ->
        ArtifactBottomSheet(
            artifact = artifact,
            onDismiss = { viewModel.openArtifact(null)}
        )
    }
}
@Composable
private fun MessageBubble(
    message: ChatMessage,
    onOpenArtifact: (CodeArtifact) -> Unit
) {
    val isUser = message.role == "user"
    val clipboard = LocalClipboardManager.current
    val artifacts = remember(message.content, message.isStreaming) {
        if (!isUser && !message.isStreaming) message.extractArtifacts() else emptyList()
    }

    val formattedText = remember(message.content) {
        formatMarkdownText(message.content)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        if (message.attachmentName != null) {
            Surface(
                color = ClaudeSurface,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.padding(bottom = 4.dp)
            ) {
                Text(
                    text = "🔗 ${message.attachmentName}",
                    color = ClaudeAccent,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Surface(
            color = if (isUser) ClaudeUserBubble else Color.Transparent,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.widthIn(max = 350.dp)
        ) {
            Text(
                text = if (message.content.isEmpty() && message.isStreaming) {
                    AnnotatedString("●")
                } else {
                    formattedText
                },
                color = ClaudeText,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                modifier = Modifier.padding(if (isUser) 12.dp else 4.dp)
            )
        }

        artifacts.forEachIndexed { index, artifact ->
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                color = ClaudeSurface,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.clickable { onOpenArtifact(artifact) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Code,
                        contentDescription = null,
                        tint = ClaudeAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Open Artifact #${index + 1} (${artifact.language.uppercase()})",
                        color = ClaudeText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
        if (!isUser && !message.isStreaming && message.content.isNotBlank()) {
            IconButton(
                onClick = { clipboard.setText(AnnotatedString(message.content)) },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.Default.ContentCopy,
                    contentDescription = "Copy response",
                    tint = ClaudeMuted,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

private fun formatMarkdownText(raw: String): AnnotatedString {
    return buildAnnotatedString {
        val lines = raw.lines()
        lines.forEachIndexed { idx, line ->
            val cleanLine = when {
                line.startsWith("###") -> line.removePrefix("### ")
                line.startsWith("## ") -> line.removePrefix("## ")
                line.startsWith("# ") -> line.removePrefix("# ")
                line.startsWith("- ") -> "• " + line.removePrefix("- ")
                line.startsWith("* ") -> "• " + line.removePrefix("* ")
                else -> line
            }
            val isHeading = line.startsWith("#")

            var cursor = 0
            val tokenRegex = Regex("(\\*\\*(.+?)\\*\\*|`([^`]+?)`)")
            for (match in tokenRegex.findAll(cleanLine)) {
                if (match.range.first > cursor) {
                    val plain = cleanLine.substring(cursor, match.range.first)
                    if (isHeading) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White)) {
                            append(plain)
                        }
                    } else {
                        append(plain)
                    }
                }
                val boldContent = match.groups[2]?.value
                val codeContent = match.groups[3]?.value
                if (boldContent != null) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White)) {
                        append(boldContent)
                    }
                } else if (codeContent != null) {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = Color(0xFF2D2D2A),
                            color = ClaudeAccent
                        )
                    ) {
                        append( " $codeContent ")
                    }
                }
                cursor = match.range.last + 1
            }
            if (cursor < cleanLine.length) {
                val tail = cleanLine.substring(cursor)
                if (isHeading) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White)) {
                        append(tail)
                    }
                } else {
                    append(tail)
                }
            }
            if (idx < lines.lastIndex) append("\n")
        }
    }
}

@Composable
private fun ChatInputBar(
    text: String,
    attachment: PendingAttachment?,
    isGenerating: Boolean,
    onTextChange: (String) -> Unit,
    onAttachClick: () -> Unit,
    onClearAttachment: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    Surface(
        color = ClaudeSurface,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            if (attachment != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(bottom = 6.dp, start = 4.dp)
                        .background(ClaudeUserBubble, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "🔗 ${attachment.name}",
                        color = ClaudeText,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Remove",
                        tint = ClaudeMuted,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { onClearAttachment() }
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onAttachClick) {
                    Icon(Icons.Default.AttachFile, contentDescription = "Attach", tint = ClaudeMuted)
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = onTextChange,
                    placeholder = { Text("Message Claude...", color = ClaudeMuted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = ClaudeText,
                        unfocusedTextColor = ClaudeText,
                        focusedBorderColor = ClaudeAccent,
                        unfocusedLabelColor = Color(0xFF3E3E3B)
                    ),
                    maxLines = 5,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                FilledIconButton(
                    onClick = { if (isGenerating) onStop() else onSend() },
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = ClaudeAccent)
                ) {
                    Icon(
                        imageVector = if (isGenerating) Icons.Default.Stop else Icons.AutoMirrored.Filled.Send,
                        contentDescription = if (isGenerating) "Stop" else "Send",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsBottomSheet(
    current: BotSettings,
    systemPrompt: String,
    onDismiss: () -> Unit,
    onSave: (BotSettings, String) -> Unit
) {
    var provider by remember { mutableStateOf(current.provider) }
    var baseUrl by remember { mutableStateOf(current.baseUrl) }
    var model by remember { mutableStateOf(current.model) }
    var keysMap by remember { mutableStateOf(current.apiKeys) }
    var promptText by remember { mutableStateOf(systemPrompt) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ClaudeSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Free AI Engines & System Prompt", color = ClaudeText, fontSize = 18.sp, fontWeight = FontWeight.Bold)

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ApiProvider.entries.forEach { item ->
                    FilterChip(
                        selected = provider == item,
                        onClick = {
                            provider = item
                            baseUrl = item.defaultUrl
                            model = item.defaultModel
                        },
                        label = { Text(item.label, fontSize = 12.sp) }
                    )
                }
            }

            OutlinedTextField(
                value = keysMap[provider].orEmpty(),
                onValueChange = { newKey ->
                    keysMap = keysMap.toMutableMap().apply { put(provider, newKey) }
                },
                label = { Text("${provider.label} API key") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                label = { Text("Model ID") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("Custom Instructions / Persona") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    onSave(
                        current.copy(
                            provider = provider,
                            baseUrl = baseUrl,
                            model = model,
                            apiKeys = keysMap
                        ),
                        promptText
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = ClaudeAccent),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save & Apply", color = Color.White)
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArtifactBottomSheet(
    artifact: CodeArtifact,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val canPreviewHtml = artifact.language.equals("html", ignoreCase = true ) ||
            artifact.code.contains("<html", ignoreCase = true)
    var showPreview by remember { mutableStateOf(canPreviewHtml) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ClaudeSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Artifact • ${artifact.language.uppercase()}",
                    color = ClaudeText,
                    fontWeight = FontWeight.Bold
                )
                Row {
                    if (canPreviewHtml) {
                        TextButton(onClick = { showPreview = !showPreview }) {
                            Icon(
                                if (showPreview) Icons.Default.Code else Icons.Default.Visibility,
                                contentDescription = null,
                                tint = ClaudeAccent
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (showPreview) "Code" else "Preview", color = ClaudeAccent)
                        }
                    }
                    TextButton(onClick = { clipboard.setText(AnnotatedString(artifact.code)) }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, tint = ClaudeAccent)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Copy", color = ClaudeAccent)
                    }
                }
            }
            HorizontalDivider(color = Color(0xFF3A3A37))
            Spacer(modifier = Modifier.height(8.dp))

            if (showPreview && canPreviewHtml) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            loadDataWithBaseURL(null, artifact.code, "text/html", "UTF-8", null)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .background(ClaudeBg, RoundedCornerShape(8.dp))
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp)
                ) {
                    Text(
                        text = artifact.code,
                        color = ClaudeText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp
                    )
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}