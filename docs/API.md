# motalk API v1

🤔🤔🤔

所有需要登录的 HTTP 请求使用：

```http
Authorization: Bearer <token>
```

服务端错误统一返回：`{"error":"..."}`。

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/health` | 服务健康检查 |
| POST | `/api/v1/auth/register` | 创建账号 |
| POST | `/api/v1/auth/login` | 登录 |
| GET | `/api/v1/me` | 当前用户 |
| GET | `/api/v1/users/search?q=...` | 搜索用户名/显示名 |
| GET | `/api/v1/chats` | 会话列表 |
| POST | `/api/v1/chats/direct/{peerId}` | 创建或取得私聊 |
| GET | `/api/v1/chats/{chatId}/messages?beforeId=...` | 拉取最近/更早消息，每页最多 50 条 |
| POST | `/api/v1/chats/{chatId}/messages` | 发送文本消息 |
| WS | `/api/v1/ws` | 在线消息事件流 |

## 注册 / 登录

😋
```json
{
  "username": "mouya",
  "password": "at-least-10-chars",
  "displayName": "Mouya"
}
```

用户名只接受 `a-z`、数字和下划线，长度 3-24。密码至少 10 个字符，最多 72 个 UTF-8 字节（BCrypt 的输入限制）。

## 发消息

```json
{
  "text": "hello",
  "clientMessageId": "c6a3b1d2-8e9e-4e49-a8a7-2f1bbec07b6f"
}
```

`clientMessageId` 长度 8-64，只能使用字母、数字、下划线和连字符。重复请求会返回原消息记录。

## WebSocket 事件

```json
{
  "type": "message.new",
  "data": {
    "id": 12,
    "chatId": "...",
    "senderId": "...",
    "text": "hello",
    "createdAt": "2026-11-26 14:00:00.000000+00",
    "clientMessageId": "c6a3b1d2-8e9e-4e49-a8a7-2f1bbec07b6f"
  }
}
```

连接时在 WebSocket 握手请求中附带同样的 Bearer token。
