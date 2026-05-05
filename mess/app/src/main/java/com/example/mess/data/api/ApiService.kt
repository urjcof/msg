package com.example.mess.data.api

import retrofit2.http.*

interface ApiService {
    @POST("/auth/login")
    suspend fun login(@Body request: AuthRequest): AuthResponse

    @POST("/auth/register")
    suspend fun register(@Body request: AuthRequest): AuthResponse

    @GET("/users")
    suspend fun getUsers(): List<User>

    @GET("/conversations/{user_id}")
    suspend fun getConversations(@Path("user_id") userId: Int): List<Conversation>

    @POST("/conversations")
    suspend fun createConversation(
        @Query("user_a") userA: Int,
        @Query("user_b") userB: Int
    ): ConversationCreateResponse

    @GET("/messages/{conversation_id}")
    suspend fun getMessages(@Path("conversation_id") conversationId: Int): List<Message>
}
