package com.mouya.motalk.server

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.nio.charset.StandardCharsets
import java.util.UUID

class Database {
    private val pool: HikariDataSource

    init {
        val config = HikariConfig().apply {
            jdbcUrl = env("DATABASE_URL", "jdbc:postgresql://localhost:5432/motalk")
            username = env("DATABASE_USER", "motalk")
            password = env("DATABASE_PASSWORD", "motalk-dev")
            maximumPoolSize = env("DB_POOL_SIZE", "8").toIntOrNull()?.coerceIn(2, 32) ?: 8
            minimumIdle = 1
            connectionTimeout = 10_000
            poolName = "motalk-db"
        }
        pool = HikariDataSource(config)
        migrate()
    }

    private fun migrate() {
        val sql = listOf(
            """CREATE TABLE IF NOT EXISTS users (
                id UUID PRIMARY KEY,
                username VARCHAR(24) NOT NULL UNIQUE,
                display_name VARCHAR(48) NOT NULL,
                password_hash VARCHAR(100) NOT NULL,
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            )""",
            """CREATE TABLE IF NOT EXISTS chats (
                id UUID PRIMARY KEY,
                kind VARCHAR(16) NOT NULL DEFAULT 'direct',
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            )""",
            """CREATE TABLE IF NOT EXISTS chat_members (
                chat_id UUID NOT NULL REFERENCES chats(id) ON DELETE CASCADE,
                user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                joined_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                PRIMARY KEY (chat_id, user_id)
            )""",
            """CREATE TABLE IF NOT EXISTS messages (
                id BIGSERIAL PRIMARY KEY,
                chat_id UUID NOT NULL REFERENCES chats(id) ON DELETE CASCADE,
                sender_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                body TEXT NOT NULL,
                client_message_id VARCHAR(64) NOT NULL,
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                UNIQUE (chat_id, sender_id, client_message_id)
            )""",
            "CREATE INDEX IF NOT EXISTS idx_chat_members_user ON chat_members(user_id, chat_id)",
            "CREATE INDEX IF NOT EXISTS idx_messages_chat_id ON messages(chat_id, id DESC)",
            "CREATE INDEX IF NOT EXISTS idx_users_username ON users(username)"
        )
        pool.connection.use { connection ->
            connection.createStatement().use { statement -> sql.forEach { statement.execute(it) } }
        }
    }

    fun createUser(username: String, displayName: String, passwordHash: String): UserDto? =
        pool.connection.use { connection ->
            val id = UUID.randomUUID()
            connection.prepareStatement(
                "INSERT INTO users(id, username, display_name, password_hash) VALUES (?, ?, ?, ?) RETURNING id, username, display_name"
            ).use { statement ->
                statement.setObject(1, id)
                statement.setString(2, username)
                statement.setString(3, displayName)
                statement.setString(4, passwordHash)
                statement.executeQuery().use { rows -> if (rows.next()) rows.toUser() else null }
            }
        }

    fun loginUser(username: String): Pair<UserDto, String>? = pool.connection.use { connection ->
        connection.prepareStatement(
            "SELECT id, username, display_name, password_hash FROM users WHERE username = ?"
        ).use { statement ->
            statement.setString(1, username)
            statement.executeQuery().use { rows ->
                if (!rows.next()) null else {
                    val user = rows.toUser()
                    user to rows.getString("password_hash")
                }
            }
        }
    }

    fun userById(id: UUID): UserDto? = pool.connection.use { connection ->
        connection.prepareStatement("SELECT id, username, display_name FROM users WHERE id = ?").use { statement ->
            statement.setObject(1, id)
            statement.executeQuery().use { rows -> if (rows.next()) rows.toUser() else null }
        }
    }

    fun searchUsers(query: String, except: UUID): List<SearchUserDto> = pool.connection.use { connection ->
        connection.prepareStatement(
            """SELECT id, username, display_name FROM users
               WHERE id <> ? AND (username ILIKE ? OR display_name ILIKE ?)
               ORDER BY username LIMIT 25"""
        ).use { statement ->
            val like = "%${query.replace("%", "\\%").replace("_", "\\_")}%"
            statement.setObject(1, except)
            statement.setString(2, like)
            statement.setString(3, like)
            statement.executeQuery().use { rows ->
                buildList { while (rows.next()) add(rows.toSearchUser()) }
            }
        }
    }

    fun createDirectChat(owner: UUID, peer: UUID): UUID? {
        if (owner == peer || userById(peer) == null) return null
        val first = minOf(owner.toString(), peer.toString())
        val second = maxOf(owner.toString(), peer.toString())
        val pairKey = "$first|$second"
        val chatId = UUID.nameUUIDFromBytes(pairKey.toByteArray(StandardCharsets.UTF_8))

        pool.connection.use { connection ->
            connection.autoCommit = false
            try {
                connection.prepareStatement("INSERT INTO chats(id, kind) VALUES (?, 'direct') ON CONFLICT DO NOTHING").use {
                    it.setObject(1, chatId)
                    it.executeUpdate()
                }
                connection.prepareStatement("INSERT INTO chat_members(chat_id, user_id) VALUES (?, ?) ON CONFLICT DO NOTHING").use {
                    it.setObject(1, chatId)
                    it.setObject(2, owner)
                    it.addBatch()
                    it.setObject(1, chatId)
                    it.setObject(2, peer)
                    it.addBatch()
                    it.executeBatch()
                }
                connection.commit()
                return chatId
            } catch (error: Throwable) {
                connection.rollback()
                throw error
            } finally {
                connection.autoCommit = true
            }
        }
    }

    fun chatPreviews(userId: UUID): List<ChatPreviewDto> = pool.connection.use { connection ->
        val sql = """SELECT c.id AS chat_id, u.id AS peer_id, u.username, u.display_name,
                         COALESCE(last.body, '') AS last_body,
                         COALESCE(last.created_at::text, '') AS last_at
                  FROM chats c
                  JOIN chat_members mine ON mine.chat_id = c.id AND mine.user_id = ?
                  JOIN chat_members other ON other.chat_id = c.id AND other.user_id <> ?
                  JOIN users u ON u.id = other.user_id
                  LEFT JOIN LATERAL (
                      SELECT body, created_at FROM messages WHERE chat_id = c.id ORDER BY id DESC LIMIT 1
                  ) last ON TRUE
                  ORDER BY COALESCE(last.created_at, c.created_at) DESC"""
        connection.prepareStatement(sql).use { statement ->
            statement.setObject(1, userId)
            statement.setObject(2, userId)
            statement.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) {
                        add(
                            ChatPreviewDto(
                                id = rows.getObject("chat_id", UUID::class.java).toString(),
                                peer = UserDto(
                                    id = rows.getObject("peer_id", UUID::class.java).toString(),
                                    username = rows.getString("username"),
                                    displayName = rows.getString("display_name")
                                ),
                                lastMessage = rows.getString("last_body"),
                                lastMessageAt = rows.getString("last_at")
                            )
                        )
                    }
                }
            }
        }
    }

    fun isMember(chatId: UUID, userId: UUID): Boolean = pool.connection.use { connection ->
        connection.prepareStatement("SELECT 1 FROM chat_members WHERE chat_id = ? AND user_id = ?").use { statement ->
            statement.setObject(1, chatId)
            statement.setObject(2, userId)
            statement.executeQuery().use { it.next() }
        }
    }

    fun chatParticipants(chatId: UUID): List<UUID> = pool.connection.use { connection ->
        connection.prepareStatement("SELECT user_id FROM chat_members WHERE chat_id = ?").use { statement ->
            statement.setObject(1, chatId)
            statement.executeQuery().use { rows ->
                buildList { while (rows.next()) add(rows.getObject(1, UUID::class.java)) }
            }
        }
    }

    fun messages(chatId: UUID, beforeId: Long?): List<MessageDto> = pool.connection.use { connection ->
        val sql = if (beforeId == null) {
            "SELECT id, chat_id, sender_id, body, created_at::text AS created_at, client_message_id FROM messages WHERE chat_id = ? ORDER BY id DESC LIMIT 50"
        } else {
            "SELECT id, chat_id, sender_id, body, created_at::text AS created_at, client_message_id FROM messages WHERE chat_id = ? AND id < ? ORDER BY id DESC LIMIT 50"
        }
        connection.prepareStatement(sql).use { statement ->
            statement.setObject(1, chatId)
            if (beforeId != null) statement.setLong(2, beforeId)
            statement.executeQuery().use { rows ->
                buildList { while (rows.next()) add(rows.toMessage()) }.asReversed()
            }
        }
    }

    fun saveMessage(chatId: UUID, senderId: UUID, text: String, clientId: String): MessageDto =
        pool.connection.use { connection ->
            var inserted: MessageDto? = null
            connection.prepareStatement(
                """INSERT INTO messages(chat_id, sender_id, body, client_message_id)
                   VALUES (?, ?, ?, ?) ON CONFLICT(chat_id, sender_id, client_message_id) DO NOTHING
                   RETURNING id, chat_id, sender_id, body, created_at::text AS created_at, client_message_id"""
            ).use { statement ->
                statement.setObject(1, chatId)
                statement.setObject(2, senderId)
                statement.setString(3, text)
                statement.setString(4, clientId)
                statement.executeQuery().use { rows ->
                    if (rows.next()) inserted = rows.toMessage()
                }
            }
            inserted ?: connection.prepareStatement(
                "SELECT id, chat_id, sender_id, body, created_at::text AS created_at, client_message_id FROM messages WHERE chat_id = ? AND sender_id = ? AND client_message_id = ?"
            ).use { statement ->
                statement.setObject(1, chatId)
                statement.setObject(2, senderId)
                statement.setString(3, clientId)
                statement.executeQuery().use { rows ->
                    check(rows.next()) { "Message insert failed without an existing idempotency row" }
                    rows.toMessage()
                }
            }
        }

    fun ping(): Boolean = pool.connection.use { connection ->
        connection.createStatement().use { it.execute("SELECT 1") }
    }

    fun close() = pool.close()

    private fun java.sql.ResultSet.toUser() = UserDto(
        id = getObject("id", UUID::class.java).toString(),
        username = getString("username"),
        displayName = getString("display_name")
    )

    private fun java.sql.ResultSet.toSearchUser() = SearchUserDto(
        id = getObject("id", UUID::class.java).toString(),
        username = getString("username"),
        displayName = getString("display_name")
    )

    private fun java.sql.ResultSet.toMessage() = MessageDto(
        id = getLong("id"),
        chatId = getObject("chat_id", UUID::class.java).toString(),
        senderId = getObject("sender_id", UUID::class.java).toString(),
        text = getString("body"),
        createdAt = getString("created_at"),
        clientMessageId = getString("client_message_id")
    )

    private fun env(key: String, fallback: String) = System.getenv(key)?.takeIf(String::isNotBlank) ?: fallback
}
