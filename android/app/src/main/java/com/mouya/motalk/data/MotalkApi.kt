package com.mouya.motalk.data

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.util.UUID
//不烧心
class MotalkApi(apiBase: String) {
    private val base = apiBase.trimEnd('/')
    private val wsBase = base.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://")
    private val json = Json { ignoreUnknownKeys = true }
    
    //滚木

    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(this@MotalkApi.json) }
        install(WebSockets)
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = 20_000
            socketTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
        }
    }

    suspend fun register(username: String, displayName: String, password: String) =
        auth("/api/v1/auth/register", AuthBody(username, password, displayName))

    suspend fun login(username: String, password: String) =
        auth("/api/v1/auth/login", AuthBody(username, password))

    private suspend fun auth(path: String, body: AuthBody): SessionDto {
        val response = client.post("$base$path") {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        if (!response.status.isSuccess()) throw ApiException(runCatching { response.body<ErrorDto>().error }.getOrDefault("request failed"))
        return response.body()
    }

    suspend fun me(token: String): UserDto = get("/api/v1/me", token)

    suspend fun chats(token: String): List<ChatPreviewDto> = get("/api/v1/chats", token)

    suspend fun searchUsers(token: String, query: String): List<SearchUserDto> =
        get("/api/v1/users/search?q=${query.encodeUrl()}", token)

    suspend fun createDirectChat(token: String, userId: String): DirectChatDto {
        val response = client.post("$base/api/v1/chats/direct/$userId") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        if (!response.status.isSuccess()) throw ApiException(runCatching { response.body<ErrorDto>().error }.getOrDefault("request failed"))
        return response.body()
    }

    suspend fun messages(token: String, chatId: String): List<MessageDto> =
        get("/api/v1/chats/$chatId/messages", token)

    suspend fun sendMessage(token: String, chatId: String, text: String): MessageDto =
        post("/api/v1/chats/$chatId/messages", token, SendMessageBody(text, UUID.randomUUID().toString()))

    suspend fun listen(token: String, onEvent: (SocketEvent) -> Unit) {
        client.webSocket(
            urlString = "$wsBase/api/v1/ws",
            request = { header(HttpHeaders.Authorization, "Bearer $token") }
        ) {
            for (frame in incoming) {
                if (frame is Frame.Text) {
                    runCatching { json.decodeFromString<SocketEvent>(frame.readText()) }
                        .getOrNull()
                        ?.let(onEvent)
                }
            }
        }
    }

    private suspend inline fun <reified T> get(path: String, token: String): T {
        val response = client.get("$base$path") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        if (!response.status.isSuccess()) throw ApiException(runCatching { response.body<ErrorDto>().error }.getOrDefault("request failed"))
        return response.body()
    }

    private suspend inline fun <reified T, reified B> post(path: String, token: String, body: B): T {
        val response = client.post("$base$path") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        if (!response.status.isSuccess()) throw ApiException(runCatching { response.body<ErrorDto>().error }.getOrDefault("request failed"))
        return response.body()
    }
}

class ApiException(message: String) : Exception(message)

private fun String.encodeUrl(): String =
    java.net.URLEncoder.encode(this, Charsets.UTF_8.name())
    
//自己改