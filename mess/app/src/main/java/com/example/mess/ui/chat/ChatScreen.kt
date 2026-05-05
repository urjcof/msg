package com.example.mess.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mess.data.api.Message
import com.example.mess.data.api.formatTimestamp
import com.example.mess.data.prefs.PreferencesManager
import java.time.LocalDateTime
import java.time.Duration
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    conversationId: Int,
    otherUserId: Int,
    otherDisplayName: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { PreferencesManager(context) }
    val currentUserId = remember { prefs.getUserId() }
    
    val viewModel: ChatViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ChatViewModel(conversationId, otherUserId, prefs) as T
            }
        }
    )

    val messages by viewModel.messages.collectAsState()
    var textState by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    // On détecte la hauteur du clavier
    val isKeyboardVisible = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp

    // Scroll automatique quand un nouveau message arrive
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    // Scroll automatique quand le clavier apparaît
    LaunchedEffect(isKeyboardVisible) {
        if (isKeyboardVisible && messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(otherDisplayName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 2.dp) {
                Row(
                    modifier = Modifier
                        .padding(8.dp)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding(), // Pousse la barre de texte au dessus du clavier
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextField(
                        value = textState,
                        onValueChange = { textState = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Message") },
                        colors = TextFieldDefaults.colors(
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        )
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(onClick = {
                        if (textState.isNotBlank()) {
                            viewModel.sendMessage(textState)
                            textState = ""
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    ) { padding ->
        // LazyColumn s'adapte au "padding" fourni par Scaffold, 
        // et Scaffold réagit au clavier grâce à adjustResize dans le Manifest
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 8.dp)
        ) {
            itemsIndexed(messages) { index, message ->
                val prevMessage = if (index > 0) messages[index - 1] else null
                val nextMessage = if (index < messages.size - 1) messages[index + 1] else null
                
                val isMe = message.senderId == currentUserId
                
                val isFromSameUserAsPrev = prevMessage?.senderId == message.senderId
                val isWithinOneMinuteOfPrev = prevMessage?.let { isWithinOneMinute(it.timestamp, message.timestamp) } ?: false
                
                val isFromSameUserAsNext = nextMessage?.senderId == message.senderId
                val isWithinOneMinuteOfNext = nextMessage?.let { isWithinOneMinute(message.timestamp, it.timestamp) } ?: false

                val isFirstInGroup = !(isFromSameUserAsPrev && isWithinOneMinuteOfPrev)
                val isLastInGroup = !(isFromSameUserAsNext && isWithinOneMinuteOfNext)

                MessageBubble(
                    message = message,
                    isMe = isMe,
                    isFirstInGroup = isFirstInGroup,
                    isLastInGroup = isLastInGroup
                )
            }
        }
    }
}

fun isWithinOneMinute(ts1: String, ts2: String): Boolean {
    return try {
        val t1String = ts1.split(".")[0].replace(" ", "T").replace("Z", "")
        val t2String = ts2.split(".")[0].replace(" ", "T").replace("Z", "")
        val t1 = LocalDateTime.parse(t1String)
        val t2 = LocalDateTime.parse(t2String)
        Duration.between(t1, t2).abs().toMinutes() < 1
    } catch (e: Exception) {
        false
    }
}

@Composable
fun MessageBubble(
    message: Message,
    isMe: Boolean,
    isFirstInGroup: Boolean,
    isLastInGroup: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = if (isFirstInGroup) 4.dp else 1.dp),
        horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .clip(
                    RoundedCornerShape(
                        topStart = if (!isMe && !isFirstInGroup) 4.dp else 12.dp,
                        topEnd = if (isMe && !isFirstInGroup) 4.dp else 12.dp,
                        bottomStart = if (!isMe && !isLastInGroup) 4.dp else 12.dp,
                        bottomEnd = if (isMe && !isLastInGroup) 4.dp else 12.dp
                    )
                )
                .background(if (isMe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = message.content,
                color = if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        
        if (isLastInGroup) {
            Text(
                text = formatTimestamp(message.timestamp),
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray,
                modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp)
            )
        }
    }
}
