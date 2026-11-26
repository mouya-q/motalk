package com.mouya.motalk.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mouya.motalk.BuildConfig
import com.mouya.motalk.data.ApiException
import com.mouya.motalk.data.ChatPreviewDto
import com.mouya.motalk.data.MessageDto
import com.mouya.motalk.data.MotalkApi
import com.mouya.motalk.data.SearchUserDto
import com.mouya.motalk.data.TokenStore
import com.mouya.motalk.data.UserDto
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

private val Ink = Color(0xFF18233B)
private val Muted = Color(0xFF8993A6)
private val Canvas = Color(0xFFF4F6FB)
private val Blue = Color(0xFF246BFE)
private val SoftBlue = Color(0xFFE7EFFF)
private val CardShape = SuperellipseShape(24.dp)
private val TelegramEaseOutQuint = CubicBezierEasing(.23f, 1f, .32f, 1f)

@Composable
fun MoTalkApp() {
    val context = LocalContext.current
    val api = remember { MotalkApi(BuildConfig.API_BASE_URL) }
    val tokenStore = remember { TokenStore(context) }
    val scope = rememberCoroutineScope()

    var token by remember { mutableStateOf(tokenStore.get()) }
    var me by remember { mutableStateOf<UserDto?>(null) }
    var chats by remember { mutableStateOf(emptyList<ChatPreviewDto>()) }
    var activeChat by remember { mutableStateOf<ChatPreviewDto?>(null) }
    var messages by remember { mutableStateOf(emptyList<MessageDto>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val activeChatId by rememberUpdatedState(activeChat?.id)

    LaunchedEffect(token) {
        val t = token ?: return@LaunchedEffect
        runCatching {
            me = api.me(t)
            chats = api.chats(t)
        }.onFailure {
            error = it.message ?: "连接失败"
            if (it is ApiException && error.contains("sign in")) {
                tokenStore.clear()
                token = null
                me = null
            }
        }
    }

    LaunchedEffect(token) {
        val t = token ?: return@LaunchedEffect
        while (isActive) {
            try {
                api.listen(t) { event ->
                    if (event.type == "message.new") {
                        if (event.data.chatId == activeChatId) {
                            messages = (messages + event.data).distinctBy { it.id }.sortedBy { it.id }
                        }
                        scope.launch { runCatching { chats = api.chats(t) } }
                    }
                }
            } catch (_: Exception) {
                // 网络抽风，，，，，，，，，，，，，，，，，，
            }
            delay(1200)
        }
    }

    LaunchedEffect(token, activeChat?.id) {
        val t = token ?: return@LaunchedEffect
        val chatId = activeChat?.id ?: return@LaunchedEffect
        runCatching { api.messages(t, chatId) }
            .onSuccess { messages = it }
            .onFailure { error = it.message ?: "消息加载失败" }
    }

    fun authenticate(username: String, displayName: String, password: String, register: Boolean) {
        scope.launch {
            busy = true
            error = ""
            runCatching {
                if (register) api.register(username, displayName, password)
                else api.login(username, password)
            }.onSuccess { session ->
                tokenStore.save(session.token)
                token = session.token
                me = session.user
                chats = runCatching { api.chats(session.token) }.getOrDefault(emptyList())
            }.onFailure { error = it.message ?: "登录失败" }
            busy = false
        }
    }

    fun openUser(user: SearchUserDto) {
        val t = token ?: return
        scope.launch {
            busy = true
            runCatching { api.createDirectChat(t, user.id) }
                .onSuccess { direct ->
                    val preview = ChatPreviewDto(direct.id, direct.peer)
                    chats = (listOf(preview) + chats.filterNot { it.id == preview.id }).sortedByDescending { it.lastMessageAt }
                    activeChat = preview
                    error = ""
                }
                .onFailure { error = it.message ?: "没能打开会话" }
            busy = false
        }
    }

    fun send(text: String, afterSent: () -> Unit) {
        val t = token ?: return
        val chat = activeChat ?: return
        if (text.isBlank()) return
        scope.launch {
            runCatching { api.sendMessage(t, chat.id, text.trim()) }
                .onSuccess { sent ->
                    messages = (messages + sent).distinctBy { it.id }.sortedBy { it.id }
                    chats = runCatching { api.chats(t) }.getOrDefault(chats)
                    error = ""
                    afterSent()
                }
                .onFailure { error = it.message ?: "消息发送失败" }
        }
    }

    Box(Modifier.fillMaxSize().background(Canvas)) {
        AnimatedContent(
            targetState = token != null && me != null,
            transitionSpec = {
                (fadeIn(tween(280, easing = TelegramEaseOutQuint)) +
                    scaleIn(initialScale = .985f, animationSpec = tween(350, easing = TelegramEaseOutQuint))) togetherWith
                    fadeOut(tween(160, easing = TelegramEaseOutQuint))
            },
            label = "login-to-app"
        ) { loggedIn ->
            if (!loggedIn) {
                LoginScreen(
                    busy = busy,
                    error = error,
                    onSubmit = ::authenticate
                )
            } else {
                AnimatedContent(
                    targetState = activeChat,
                    transitionSpec = {
                        (fadeIn(tween(260, easing = TelegramEaseOutQuint)) +
                            scaleIn(initialScale = .99f, animationSpec = tween(300, easing = TelegramEaseOutQuint))) togetherWith
                            fadeOut(tween(150, easing = TelegramEaseOutQuint))
                    },
                    label = "conversation-switch"
                ) { chat ->
                    if (chat == null) {
                        ChatListScreen(
                            me = me!!,
                            chats = chats,
                            busy = busy,
                            error = error,
                            api = api,
                            token = token!!,
                            onOpen = { activeChat = it },
                            onSearchUser = ::openUser,
                            onLogout = {
                                tokenStore.clear()
                                token = null
                                me = null
                                activeChat = null
                                chats = emptyList()
                                messages = emptyList()
                                error = ""
                            }
                        )
                    } else {
                        ChatScreen(
                            me = me!!,
                            chat = chat,
                            messages = messages,
                            error = error,
                            onBack = {
                                activeChat = null
                                messages = emptyList()
                                error = ""
                            },
                            onSend = ::send
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoginScreen(
    busy: Boolean,
    error: String,
    onSubmit: (String, String, String, Boolean) -> Unit
) {
    var register by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.size(88.dp).clip(SuperellipseShape(27.dp)).background(
                Brush.linearGradient(listOf(Color(0xFF20B8F7), Blue, Color(0xFF5637E8)))
            ),
            contentAlignment = Alignment.Center
        ) {
            Text("m", color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(20.dp))
        Text("motalk", color = Ink, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("消息，终于回到自己手里", color = Muted, fontSize = 14.sp)
        Spacer(Modifier.height(32.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = CardShape,
            color = Color.White,
            shadowElevation = 2.dp
        ) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (register) "创建账号" else "登录 motalk", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("用户名") },
                    singleLine = true,
                    shape = SuperellipseShape(15.dp)
                )
                if (register) {
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("显示名称") },
                        singleLine = true,
                        shape = SuperellipseShape(15.dp)
                    )
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("密码（至少 10 位）") },   //🤣
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = SuperellipseShape(15.dp)
                )
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                Button(
                    onClick = { onSubmit(username.trim(), displayName.trim(), password, register) },
                    enabled = !busy && username.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = SuperellipseShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Blue)
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    else Text(if (register) "注册" else "登录", fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = { register = !register; }) {
                    Text(if (register) "已有账号？去登录" else "第一次来？创建账号", color = Blue)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("自托管 · 私有部署 · 早期滚木", color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun ChatListScreen(
    me: UserDto,
    chats: List<ChatPreviewDto>,
    busy: Boolean,
    error: String,
    api: MotalkApi,
    token: String,
    onOpen: (ChatPreviewDto) -> Unit,
    onSearchUser: (SearchUserDto) -> Unit,
    onLogout: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<SearchUserDto>()) }

    LaunchedEffect(query, token) {
        if (query.trim().length < 2) {
            results = emptyList()
        } else {
            delay(280)
            runCatching { api.searchUsers(token, query.trim()) }
                .onSuccess { results = it }
                .onFailure { results = emptyList() }
        }
    }

    Column(
        Modifier.fillMaxSize().padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
            .padding(horizontal = 18.dp)
            .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = 13.dp, bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("motalk", color = Ink, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("sayhi", color = Muted, fontSize = 12.sp)
            }
            Avatar(me.displayName, me.id, 44.dp)
            Spacer(Modifier.width(12.dp))
            TextButton(onClick = onLogout) { Text("退出", color = Muted) }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("搜索用户名") },
            singleLine = true,
            shape = SuperellipseShape(18.dp)
        )
        if (error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            if (query.trim().length >= 2) {
                item {
                    SectionLabel("搜索结果")
                }
                if (results.isEmpty()) {
                    item {
                        Text("没有找到用户", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
                    }
                } else {
                    items(results, key = { "user-${it.id}" }) { user ->
                        SearchUserRow(user = user, onClick = { onSearchUser(user) })
                    }
                }
            }

            item {
                SectionLabel(if (query.isBlank()) "最近消息" else "已有会话")
            }
            if (chats.isEmpty()) {
                item { EmptyChats() }
            } else {
                items(chats, key = { it.id }) { chat ->
                    ChatRow(chat = chat, onClick = { onOpen(chat) })
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 5.dp, top = 8.dp, bottom = 2.dp))
}

@Composable
private fun EmptyChats() {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        shape = CardShape,
        color = Color.White
    ) {
        Column(Modifier.fillMaxWidth().padding(vertical = 42.dp, horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("✳", color = Blue, fontSize = 32.sp)
            Spacer(Modifier.height(12.dp))
            Text("滚木", color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text("搜索一个用户名，开始第一段对话", color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SearchUserRow(user: SearchUserDto, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier.fillMaxWidth().pressScale(press).clickable(interactionSource = press, indication = null, onClick = onClick),
        shape = SuperellipseShape(18.dp),
        color = Color.White
    ) {
        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(user.displayName, user.id, 43.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(user.displayName, color = Ink, fontWeight = FontWeight.SemiBold)
                Text("@${user.username}", color = Muted, fontSize = 12.sp)
            }
            Text("＋", color = Blue, fontSize = 25.sp)
        }
    }
}

@Composable
private fun ChatRow(chat: ChatPreviewDto, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier.fillMaxWidth().pressScale(press).clickable(interactionSource = press, indication = null, onClick = onClick),
        shape = SuperellipseShape(19.dp),
        color = Color.White
    ) {
        Row(Modifier.padding(horizontal = 13.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(chat.peer.displayName, chat.peer.id, 50.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(chat.peer.displayName, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(chat.lastMessage.ifBlank { "开始和 @${chat.peer.username} 聊天" }, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Text(timeLabel(chat.lastMessageAt), color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun ChatScreen(
    me: UserDto,
    chat: ChatPreviewDto,
    messages: List<MessageDto>,
    error: String,
    onBack: () -> Unit,
    onSend: (String, () -> Unit) -> Unit
) {
    var draft by remember(chat.id) { mutableStateOf("") }
    val listState = rememberLazyListState()
    val sendPress = remember { MutableInteractionSource() }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Column(
        Modifier.fillMaxSize().padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
            .imePadding()
            .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
    ) {
        Row(
            Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("‹", color = Blue, fontSize = 34.sp, modifier = Modifier.clickable(onClick = onBack).padding(horizontal = 6.dp))
            Avatar(chat.peer.displayName, chat.peer.id, 41.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(chat.peer.displayName, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text("@${chat.peer.username}", color = Muted, fontSize = 11.sp)
            }
            Text("⋯", color = Muted, fontSize = 26.sp, modifier = Modifier.padding(horizontal = 8.dp))
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages, key = { it.id }) { message ->
                MessageBubble(message, isMine = message.senderId == me.id)
            }
        }

        if (error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp))
        }

        Row(
            Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Box(
                Modifier.weight(1f).clip(SuperellipseShape(20.dp)).background(Canvas).padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                if (draft.isBlank()) Text("写点什么…", color = Muted, fontSize = 14.sp)
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = androidx.compose.ui.text.TextStyle(color = Ink, fontSize = 14.sp),
                    maxLines = 5
                )
            }
            Spacer(Modifier.width(9.dp))
            Box(
                Modifier.size(46.dp).pressScale(sendPress).clip(SuperellipseShape(16.dp)).background(Blue)
                    .clickable(interactionSource = sendPress, indication = null, enabled = draft.isNotBlank()) {
                        onSend(draft) { draft = "" }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("➤", color = Color.White, fontSize = 20.sp)
            }
        }
    }
}

@Composable
private fun MessageBubble(message: MessageDto, isMine: Boolean) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
    ) {
        Column(
            Modifier.clip(SuperellipseShape(19.dp))
                .background(if (isMine) SoftBlue else Color.White)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .widthIn(max = 320.dp),
            horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
        ) {
            Text(message.text, color = Ink, fontSize = 14.sp, lineHeight = 20.sp)
            Spacer(Modifier.height(3.dp))
            Text(timeLabel(message.createdAt), color = Muted, fontSize = 9.sp)
        }
    }
}


@Composable
private fun Avatar(name: String, seed: String, size: Dp) {
    val palette = listOf(
        listOf(Color(0xFF37B5E8), Color(0xFF4D6CFF)),
        listOf(Color(0xFF9775F5), Color(0xFF5D5FEF)),
        listOf(Color(0xFF30C6A6), Color(0xFF2587B8)),
        listOf(Color(0xFFF3A35B), Color(0xFFE86E8A)),
        listOf(Color(0xFF6590C8), Color(0xFF4F62B5))
    )
    val colors = palette[(seed.hashCode().ushr(1)) % palette.size]
    Box(
        Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center
    ) {
        Text(name.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * .38f).sp)
    }
}

private fun timeLabel(raw: String): String {
    if (raw.isBlank()) return ""
    return runCatching {
        val instant = Instant.parse(raw)
        DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault()).format(instant)
    }.getOrElse {
        raw.take(16).takeLast(5)
    }
}

@Composable
private fun Modifier.pressScale(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) .94f else 1f,
        animationSpec = if (pressed) {
            tween(60, easing = TelegramEaseOutQuint)
        } else {
            spring(dampingRatio = .58f, stiffness = 720f)
        },
        label = "a little bounce"
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

private class SuperellipseShape(
    private val corner: Dp,
    private val exponent: Double = 5.0
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { corner.toPx() }.coerceAtMost(minOf(size.width, size.height) / 2f)
        if (r <= 0f) return Outline.Rectangle(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))

        val path = Path()
        fun quarter(cx: Float, cy: Float, from: Double, to: Double) {
            val steps = 28
            for (i in 1..steps) {
                val angle = from + (to - from) * i / steps
                val c = cos(angle)
                val s = sin(angle)
                val x = cx + r * (if (c < 0) -1 else 1) * abs(c).pow(2.0 / exponent).toFloat()
                val y = cy + r * (if (s < 0) -1 else 1) * abs(s).pow(2.0 / exponent).toFloat()
                path.lineTo(x, y)
            }
        }

        path.moveTo(r, 0f)
        path.lineTo(size.width - r, 0f)
        quarter(size.width - r, r, -PI / 2.0, 0.0)
        path.lineTo(size.width, size.height - r)
        quarter(size.width - r, size.height - r, 0.0, PI / 2.0)
        path.lineTo(r, size.height)
        quarter(r, size.height - r, PI / 2.0, PI)
        path.lineTo(0f, r)
        quarter(r, r, PI, PI * 1.5)
        path.close()
        return Outline.Generic(path)
    }
}
