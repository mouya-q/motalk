# 其实我也不知道画了一坨什么🫠（（

```text
┌────────────────       Android: 滚木·        ────────────────┐
│ Compose UI                                                 │
│  Login / Chat list / Search / Chat thread / Composer       │
│          │                                                 │
│          ▼                                                 │
│ MotalkApi (Ktor Client) ── HTTPS REST ─────────────────┐    │
│          └────────────── WSS event stream ─────────────┤    │
│ TokenStore (Android Keystore + encrypted prefs)        │    │
└────────────────────────────────────────────────────────┼────┘
                                                         │
                                      Caddy TLS reverse proxy
                                                         │
┌────────────────────── Ktor Server ─────────────────────┼────┐
│ Auth / Users / Direct chats / Message history / WS hub  │    │
│ BCrypt password hashes / JWT / membership checks       │    │
│                             │                           │    │
│                             ▼                           │    │
│                       PostgreSQL                         │    │
└─────────────────────────────────────────────────────────────┘
```

## 🤔

- REST 负责注册、登录、查用户、列会话、拉历史、提交消息（（（（
- WebSocket 目前只推送 `message.new`；客户端仍通过 REST 发消息（（（
- 每条消息带 `clientMessageId`，数据库唯一约束避免网络重试插出重复消息（（
- 每个聊天接口都校验当前用户是否是 chat member
- JWT 当前有效期 30 天，尚无 refresh token / token 撤销列表

## safe

- 密码用 BCrypt cost 12 哈希
- Android 登录令牌由 Android Keystore 生成 AES-GCM 密钥加密
- 服务端不少于 32 字符的 `JWT_SECRET`
- 公网连接走 Caddy HTTPS/WSS
- 消息正文当前在数据库中为明文；服务器管理员可以读取
- 目前没有注册限流、登录防爆破、内容举报、封禁系统和附件扫描。不要把开放注册接口暴露给陌生人长期使用，正式自用也建议在反代层先加访问限制或后续增加邀请码

## next 🤔

1. 消息送达/已读状态、离线拉取游标和断线重连补消息
2. 图片/文件上传：独立对象存储目录、大小限制（（、MIME 检查、文件哈希和访问鉴权（（
3. FCM 推送：只发不含消息正文的通知，再由客户端取消息
4. 多设备会话、设备列表、令牌撤销
5. 经过设计和审计的 E2EE
6. 群聊、语音/视频与桌面端

~大概就是如此~
