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
    suspend fun createConversation(@Body request: ConversationCreateRequest): ConversationCreateResponse

    @POST("/conversations/{conversation_id}/users")
    suspend fun addUserToConversation(
        @Path("conversation_id") conversationId: Int,
        @Body request: AddUserRequest
    )

    @GET("/messages/{conversation_id}")
    suspend fun getMessages(@Path("conversation_id") conversationId: Int): List<Message>

    @PUT("/users/{user_id}")
    suspend fun updateProfile(
        @Path("user_id") userId: Int,
        @Body request: AuthRequest
    ): AuthResponse
}
