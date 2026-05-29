package com.example.mess.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.mess.data.api.AddUserRequest
import com.example.mess.data.api.Message
import com.example.mess.data.api.RetrofitClient
import com.example.mess.data.websocket.ChatWebSocket
import com.example.mess.data.prefs.PreferencesManager
import com.google.gson.Gson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID

class ChatViewModel(
    private val conversationId: Int,
    private val preferencesManager: PreferencesManager
) : ViewModel() {

    private val _messages = MutableStateFlow<List<Message>>(emptyList())
    val messages: StateFlow<List<Message>> = _messages

    private var chatWebSocket: ChatWebSocket? = null
    private val currentUserId = preferencesManager.getUserId()
    private val gson = Gson()

    init {
        loadMessages()
        connectWebSocket()
    }

    private fun loadMessages() {
        viewModelScope.launch {
            try {
                val history = RetrofitClient.instance.getMessages(conversationId)
                _messages.value = history
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun connectWebSocket() {
        chatWebSocket = ChatWebSocket(
            conversationId = conversationId,
            userId = currentUserId,
            onMessageReceived = { chatMsg ->
                if (chatMsg.conversationId == conversationId) {
                    if (chatMsg.isEcho && chatMsg.clientMsgId != null) {
                        _messages.value = _messages.value.map { msg ->
                            if (msg.clientMsgId == chatMsg.clientMsgId) {
                                msg.copy(id = chatMsg.id, timestamp = chatMsg.timestamp)
                            } else {
                                msg
                            }
                        }
                    } else if (!chatMsg.isEcho) {
                        val newMessage = Message(
                            id = chatMsg.id,
                            senderId = chatMsg.senderId,
                            content = chatMsg.content,
                            timestamp = chatMsg.timestamp,
                            senderDisplay = chatMsg.senderDisplay
                        )
                        _messages.value = _messages.value + newMessage
                    }
                }
            },
            onError = { it.printStackTrace() }
        )
        chatWebSocket?.connect()
    }

    fun sendMessage(content: String) {
        if (content.isBlank()) return
        val clientMsgId = UUID.randomUUID().toString()
        val payload = mapOf("content" to content, "client_msg_id" to clientMsgId)
        chatWebSocket?.sendMessage(gson.toJson(payload))
        
        val optimisticMessage = Message(
            id = -1,
            senderId = currentUserId,
            content = content,
            timestamp = Instant.now().toString(),
            clientMsgId = clientMsgId
        )
        _messages.value = _messages.value + optimisticMessage
    }

    fun inviteUser(username: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val allUsers = RetrofitClient.instance.getUsers()
                val targetUser = allUsers.find { it.username == username.trim() }
                if (targetUser != null) {
                    RetrofitClient.instance.addUserToConversation(
                        conversationId,
                        AddUserRequest(targetUser.id)
                    )
                    onSuccess()
                } else {
                    onError("Utilisateur introuvable")
                }
            } catch (e: Exception) {
                onError("Erreur réseau")
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        chatWebSocket?.disconnect()
    }
}
