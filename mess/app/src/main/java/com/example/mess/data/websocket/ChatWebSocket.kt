package com.example.mess.data.websocket

import com.example.mess.data.api.ChatMessage
import com.example.mess.data.api.RetrofitClient
import com.google.gson.Gson
import okhttp3.*

class ChatWebSocket(
    private val conversationId: Int,
    private val userId: Int,
    private val onMessageReceived: (ChatMessage) -> Unit,
    private val onError: (Throwable) -> Unit
) {
    private var webSocket: WebSocket? = null
    private val gson = Gson()

    fun connect() {
        // Nouvelle URL de WebSocket basée sur la conversation
        val request = Request.Builder()
            .url("ws://${RetrofitClient.IP_ADDRESS}:8000/ws/chat/$conversationId/$userId")
            .build()

        webSocket = RetrofitClient.okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val message = gson.fromJson(text, ChatMessage::class.java)
                    onMessageReceived(message)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onError(t)
            }
        })
    }

    fun sendMessage(json: String) {
        webSocket?.send(json)
    }

    fun disconnect() {
        webSocket?.close(1000, "User exited")
        webSocket = null
    }
}
