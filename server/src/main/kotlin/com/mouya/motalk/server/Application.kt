package com.mouya.motalk.server

import org.mindrot.jbcrypt.BCrypt
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.netty.Netty
import io.ktor.server.engine.embeddedServer
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import kotlinx.serialization.encodeToString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.slf4j.event.Level
import java.sql.SQLException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private val db by lazy { Database() }
private val wireJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

private suspend fun <T> onDb(work: Database.() -> T): T = withContext(Dispatchers.IO) { db.work() }
private suspend fun hashPassword(password: String): String =
    withContext(Dispatchers.Default) { BCrypt.hashpw(password, BCrypt.gensalt(12)) }
private suspend fun checkPassword(password: String, hash: String): Boolean =
    withContext(Dispatchers.Default) { BCrypt.checkpw(password, hash) }

fun main() {
    require((System.getenv("JWT_SECRET")?.length ?: 0) >= 32) {
        "JWT_SECRET must be at least 32 characters; generate one with openssl rand -hex 48"
    }
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    embeddedServer(Netty, host = "0.0.0.0", port = port) { module() }.start(wait = true)
}

@Suppress("unused")
fun Application.module() {
    install(ContentNegotiation) {
        json(Json { ignoreUnknownKeys = true; encodeDefaults = true })
    }
    install(WebSockets)
    install(CallLogging) { level = Level.INFO }
    install(StatusPages) {
        exception<BadRequestException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorDto("request body is not valid"))
        }
        exception<Throwable> { call, cause ->
            environment.log.error("request failed", cause)
            if (!call.response.isCommitted) {
                call.respond(HttpStatusCode.InternalServerError, ErrorDto("server error"))
            }
        }
    }

    routing {
        get("/health") {
            val ok = onDb { ping() }
            call.respond(HealthDto(ok = ok, service = "motalk"))
        }

        route("/api/v1") {
            route("/auth") {
                post("/register") {
                    val body = call.receive<AuthRequest>()
                    val username = body.username.trim().lowercase(Locale.ROOT)
                    val password = body.password
                    val displayName = body.displayName?.trim().takeUnless { it.isNullOrBlank() } ?: username

                    if (!username.matches(Regex("^[a-z0-9_]{3,24}$"))) {
                        call.respond(HttpStatusCode.BadRequest, ErrorDto("username must be 3-24 letters, digits or _"))
                        return@post
                    }
                    if (password.length < 10 || password.toByteArray().size > 72) {
                        call.respond(HttpStatusCode.BadRequest, ErrorDto("password must be at least 10 characters and at most 72 bytes"))
                        return@post
                    }
                    if (displayName.length !in 1..48) {
                        call.respond(HttpStatusCode.BadRequest, ErrorDto("display name must be 1-48 characters"))
                        return@post
                    }

                    val hash = hashPassword(password)
                    val user = try {
                        onDb { createUser(username, displayName, hash) }
                    } catch (error: SQLException) {
                        if (error.sqlState == "23505") null else throw error
                    }
                    if (user == null) {
                        call.respond(HttpStatusCode.Conflict, ErrorDto("username already exists"))
                        return@post
                    }
                    call.respond(HttpStatusCode.Created, SessionDto(Tokens.make(UUID.fromString(user.id)), user))
                }

                post("/login") {
                    val body = call.receive<AuthRequest>()
                    val username = body.username.trim().lowercase(Locale.ROOT)
                    val found = onDb { loginUser(username) }
                    if (found == null || !checkPassword(body.password, found.second)) {
                        call.respond(HttpStatusCode.Unauthorized, ErrorDto("username or password is wrong"))
                        return@post
                    }
                    call.respond(SessionDto(Tokens.make(UUID.fromString(found.first.id)), found.first))
                }
            }

            get("/me") {
                val userId = call.motalkUserId()
                if (userId == null) {
                    call.respond(HttpStatusCode.Unauthorized, ErrorDto("sign in first"))
                    return@get
                }
                val user = onDb { userById(userId) }
                if (user == null) call.respond(HttpStatusCode.Unauthorized, ErrorDto("account not found"))
                else call.respond(user)
            }

            get("/users/search") {
                val userId = call.motalkUserId()
                if (userId == null) {
                    call.respond(HttpStatusCode.Unauthorized, ErrorDto("sign in first"))
                    return@get
                }
                val q = call.request.queryParameters["q"]?.trim().orEmpty()
                if (q.length < 2) {
                    call.respond(emptyList<SearchUserDto>())
                    return@get
                }
                call.respond(onDb { searchUsers(q.take(48), userId) })
            }

            get("/chats") {
                val userId = call.motalkUserId()
                if (userId == null) {
                    call.respond(HttpStatusCode.Unauthorized, ErrorDto("sign in first"))
                    return@get
                }
                call.respond(onDb { chatPreviews(userId) })
            }

            post("/chats/direct/{peerId}") {
                val userId = call.motalkUserId()
                if (userId == null) {
                    call.respond(HttpStatusCode.Unauthorized, ErrorDto("sign in first"))
                    return@post
                }
                val peerId = call.parameters["peerId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                if (peerId == null || peerId == userId) {
                    call.respond(HttpStatusCode.BadRequest, ErrorDto("invalid user id"))
                    return@post
                }
                val (chatId, peer) = onDb {
                    val newChat = createDirectChat(userId, peerId)
                    newChat to userById(peerId)
                }
                if (chatId == null || peer == null) {
                    call.respond(HttpStatusCode.NotFound, ErrorDto("user not found"))
                    return@post
                }
                call.respond(DirectChatDto(chatId.toString(), peer))
            }

            get("/chats/{chatId}/messages") {
                val userId = call.motalkUserId()
                if (userId == null) {
                    call.respond(HttpStatusCode.Unauthorized, ErrorDto("sign in first"))
                    return@get
                }
                val chatId = call.parameters["chatId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                if (chatId == null || !onDb { isMember(chatId, userId) }) {
                    call.respond(HttpStatusCode.NotFound, ErrorDto("chat not found"))
                    return@get
                }
                val beforeId = call.request.queryParameters["beforeId"]?.toLongOrNull()
                call.respond(onDb { messages(chatId, beforeId) })
            }

            post("/chats/{chatId}/messages") {
                val userId = call.motalkUserId()
                if (userId == null) {
                    call.respond(HttpStatusCode.Unauthorized, ErrorDto("sign in first"))
                    return@post
                }
                val chatId = call.parameters["chatId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                if (chatId == null || !onDb { isMember(chatId, userId) }) {
                    call.respond(HttpStatusCode.NotFound, ErrorDto("chat not found"))
                    return@post
                }
                val body = call.receive<SendMessageRequest>()
                val text = body.text.trim()
                if (text.isEmpty() || text.length > 4096) {
                    call.respond(HttpStatusCode.BadRequest, ErrorDto("message must be 1-4096 characters"))
                    return@post
                }
                if (!body.clientMessageId.matches(Regex("^[a-zA-Z0-9_-]{8,64}$"))) {
                    call.respond(HttpStatusCode.BadRequest, ErrorDto("clientMessageId must be 8-64 safe characters"))
                    return@post
                }
                val saved = onDb {
                    saveMessage(chatId, userId, text, body.clientMessageId) to chatParticipants(chatId)
                }
                LiveSockets.sendTo(saved.second, SocketEvent("message.new", saved.first))
                call.respond(HttpStatusCode.Created, saved.first)
            }
        }

        webSocket("/api/v1/ws") {
            val userId = call.motalkUserId()
            if (userId == null) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "sign in first"))
                return@webSocket
            }
            val mine = LiveSockets.add(userId, this)
            try {
                for (frame in incoming) {
                    // 目前只收服务端事件，客户端帧先放着。
                    if (frame is Frame.Text) continue
                }
            } finally {
                LiveSockets.remove(userId, mine, this)
            }
        }
    }
}

private object LiveSockets {
    private val online = ConcurrentHashMap<UUID, MutableSet<DefaultWebSocketServerSession>>()

    fun add(userId: UUID, socket: DefaultWebSocketServerSession): MutableSet<DefaultWebSocketServerSession> =
        online.computeIfAbsent(userId) { ConcurrentHashMap.newKeySet() }.also { it.add(socket) }

    fun remove(userId: UUID, set: MutableSet<DefaultWebSocketServerSession>, socket: DefaultWebSocketServerSession) {
        set.remove(socket)
        if (set.isEmpty()) online.remove(userId, set)
    }

    suspend fun sendTo(users: List<UUID>, event: SocketEvent) {
        val payload = wireJson.encodeToString(event)
        users.distinct().forEach { userId ->
            online[userId]?.toList()?.forEach { socket ->
                runCatching { socket.send(Frame.Text(payload)) }
            }
        }
    }
}
