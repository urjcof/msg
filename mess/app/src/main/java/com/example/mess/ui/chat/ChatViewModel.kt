package com.example.mess.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.mess.data.api.Message
import com.example.mess.data.api.RetrofitClient
import com.example.mess.data.websocket.ChatWebSocket
import com.example.mess.data.prefs.PreferencesManager
import com.google.gson.Gson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.UUID

class ChatViewModel(
    private val conversationId: Int,
    private val otherUserId: Int,
    private val preferencesManager: PreferencesManager
) : ViewModel() {

    private val _messages = MutableStateFlow<List<Message>>(emptyList())
    val messages: StateFlow<List<Message>> = _messages

    private var chatWebSocket: ChatWebSocket? = null
    private var currentUserId: Int = -1
    private val gson = Gson()

    init {
        currentUserId = preferencesManager.getUserId()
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
            userId = currentUserId,
            receiverId = otherUserId,
            onMessageReceived = { chatMsg ->
                if (chatMsg.conversationId == conversationId) {
                    if (chatMsg.isEcho && chatMsg.clientMsgId != null) {
                        // C'est une confirmation (écho) : on met à jour le message existant
                        _messages.value = _messages.value.map { msg ->
                            if (msg.clientMsgId == chatMsg.clientMsgId) {
                                msg.copy(id = chatMsg.id, timestamp = chatMsg.timestamp)
                            } else {
                                msg
                            }
                        }
                    } else if (!chatMsg.isEcho) {
                        // C'est un nouveau message entrant du destinataire
                        val newMessage = Message(
                            id = chatMsg.id,
                            senderId = chatMsg.senderId,
                            content = chatMsg.content,
                            timestamp = chatMsg.timestamp
                        )
                        _messages.value = _messages.value + newMessage
                    }
                }
            },
            onError = {
                it.printStackTrace()
            }
        )
        chatWebSocket?.connect()
    }

    fun sendMessage(content: String) {
        if (content.isBlank()) return

        val clientMsgId = UUID.randomUUID().toString()
        
        // Créer l'objet JSON à envoyer au serveur
        val payload = mapOf(
            "content" to content,
            "client_msg_id" to clientMsgId
        )
        chatWebSocket?.sendMessage(gson.toJson(payload))
        
        // Mise à jour optimiste immédiate
        val optimisticMessage = Message(
            id = -1, // ID temporaire
            senderId = currentUserId,
            content+ = content,
            timestamp = Instant.now().toString(), // Heure locale provisoire
            clientMsgId = clientMsgId
        )
        _messages.value = _messages.value + optimisticMessage
    }

    override fun onCleared() {
        super.onCleared()
        chatWebSocket?.disconnect()
    }
}
