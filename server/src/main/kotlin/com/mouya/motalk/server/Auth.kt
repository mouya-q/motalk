package com.mouya.motalk.server

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import java.util.Date
import java.util.UUID

object Tokens {
    private const val ISSUER = "motalk"
    private val secret = System.getenv("JWT_SECRET")
        ?.takeIf { it.length >= 32 }
        ?: error("JWT_SECRET is missing or shorter than 32 characters")
    private val algorithm = Algorithm.HMAC256(secret)
    private val verifier = JWT.require(algorithm).withIssuer(ISSUER).build()

    fun make(userId: UUID): String = JWT.create()
        .withIssuer(ISSUER)
        .withSubject(userId.toString())
        .withIssuedAt(Date())
        .withExpiresAt(Date(System.currentTimeMillis() + 30L * 24 * 60 * 60 * 1000))
        .sign(algorithm)

    fun read(token: String): UUID? = runCatching {
        UUID.fromString(verifier.verify(token).subject)
    }.getOrNull()
}

fun ApplicationCall.motalkUserId(): UUID? {
    val bearer = request.headers[HttpHeaders.Authorization]
        ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
        ?.substringAfter(' ')
        ?.trim()
        ?: return null
    return Tokens.read(bearer)
}
