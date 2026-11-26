package com.mouya.motalk.server

import kotlinx.serialization.Serializable

@Serializable
data class AuthRequest(
    val username: String,
    val password: String,
    val displayName: String? = null
)

@Serializable
data class UserDto(
    val id: String,
    val username: String,
    val displayName: String
)

@Serializable
data class SessionDto(
    val token: String,
    val user: UserDto
)

@Serializable
data class SearchUserDto(
    val id: String,
    val username: String,
    val displayName: String
)

@Serializable
data class DirectChatDto(
    val id: String,
    val peer: UserDto
)

@Serializable
data class ChatPreviewDto(
    val id: String,
    val peer: UserDto,
    val lastMessage: String = "",
    val lastMessageAt: String = ""
)

@Serializable
data class SendMessageRequest(
    val text: String,
    val clientMessageId: String
)

@Serializable
data class MessageDto(
    val id: Long,
    val chatId: String,
    val senderId: String,
    val text: String,
    val createdAt: String,
    val clientMessageId: String
)

@Serializable
data class SocketEvent(
    val type: String,
    val data: MessageDto
)

@Serializable
data class ErrorDto(val error: String)

@Serializable
data class HealthDto(val ok: Boolean, val service: String)
