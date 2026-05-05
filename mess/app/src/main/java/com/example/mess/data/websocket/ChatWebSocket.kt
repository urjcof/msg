package com.example.mess.data.websocket

import com.example.mess.data.api.ChatMessage
import com.example.mess.data.api.RetrofitClient
import com.google.gson.Gson
import okhttp3.*
import okio.ByteString

class ChatWebSocket(
    private val userId: Int,
    private val receiverId: Int,
    private val onMessageReceived: (ChatMessage) -> Unit,
    private val onError: (Throwable) -> Unit
) {
    private val client = OkHttpClient()
    private var webSocket: WebSocket? = null
    private val gson = Gson()

    fun connect() {
        val request = Request.Builder()
            .url("ws://${RetrofitClient.IP_ADDRESS}:8000/chat/$userId/$receiverId")
            .build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val message = gson.fromJson(text, ChatMessage::class.java)
                    onMessageReceived(message)
                } catch (e: Exception) {
                    onError(e)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onError(t)
            }
        })
    }

    // On accepte maintenant un JSON string ou un simple texte
    fun sendMessage(json: String) {
        webSocket?.send(json)
    }

    fun disconnect() {
        webSocket?.close(1000, "User exited chat")
        webSocket = null
    }
}
