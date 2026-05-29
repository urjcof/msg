package com.example.mess.data.api

import com.google.gson.annotations.SerializedName
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class AuthRequest(
    val username: String,
    val password: String,
    @SerializedName("display_name") val displayName: String? = null
)

data class AuthResponse(
    @SerializedName("user_id") val userId: Int,
    @SerializedName("display_name") val displayName: String
)

data class User(
    val id: Int,
    val username: String,
    @SerializedName("display_name") val displayName: String
)

data class Conversation(
    @SerializedName("conversation_id") val conversationId: Int,
    val name: String,
    val description: String?,
    @SerializedName("created_by") val createdBy: Int,
    @SerializedName("last_message") val lastMessage: String?,
    @SerializedName("last_message_at") val lastMessageAt: String?
)

data class ConversationCreateRequest(
    val name: String,
    val description: String? = null,
    @SerializedName("created_by") val createdBy: Int
)

data class AddUserRequest(
    @SerializedName("user_id") val userId: Int
)

data class ConversationCreateResponse(
    @SerializedName("conversation_id") val conversationId: Int
)

data class Message(
    val id: Int,
    @SerializedName("sender_id") val senderId: Int,
    @SerializedName("sender_display") val senderDisplay: String? = null,
    val content: String,
    val timestamp: String,
    val clientMsgId: String? = null
)

data class ChatMessage(
    @SerializedName("id") val id: Int,
    @SerializedName("conversation_id") val conversationId: Int,
    @SerializedName("sender_id") val senderId: Int,
    @SerializedName("sender_display") val senderDisplay: String? = null,
    val content: String,
    val timestamp: String,
    @SerializedName("is_echo") val isEcho: Boolean = false,
    @SerializedName("client_msg_id") val clientMsgId: String? = null
)

fun formatTimestamp(timestamp: String?): String {
    if (timestamp == null) return ""
    return try {
        val instant = Instant.parse(timestamp)
        val localDateTime = LocalDateTime.ofInstant(instant, ZoneId.systemDefault())
        localDateTime.format(DateTimeFormatter.ofPattern("HH:mm"))
    } catch (e: Exception) {
        try {
            val cleanIso = timestamp.split(".")[0].replace(" ", "T")
            val local = LocalDateTime.parse(cleanIso)
            local.format(DateTimeFormatter.ofPattern("HH:mm"))
        } catch (e2: Exception) {
            if (timestamp.length >= 16) timestamp.substring(11, 16) else ""
        }
    }
}
