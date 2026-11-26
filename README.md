<p align="center">
  <img src="motalk.png" alt="motalk" width="120">
</p>

<h1 align="center">LiquidFrame</h1>

~~名字怎么想的就别问了~~

即时通讯工具

**Android applicationId：** `com.mouya.motalk`
~~too~~

#### now 
账号、私聊、消息历史和在线收发

## what can I say

- 注册、登录，用户名和显示名称
- 通过用户名搜索其他用户((
- 创建私聊
- 拉取最近 50 条消息
- 发送文本消息，使用客户端消息 ID 做简单幂等
- WebSocket 在线推送新消息
- 服务端 PostgreSQL 持久化目前消息正文以明文存 PostgreSQL 中，传输安全依赖 HTTPS
- Android Keystore 加密保存登录令牌
- 会话列表/聊天页布局、输入栏和轻量转场
~~- 超椭圆连续曲率卡片与气泡~~

## need to do

群聊、频道、文件/图片/视频上传、语音/视频通话、消息编辑撤回、已读回执、离线推送（FCM）、多设备同步策略、端到端加密都还没有完成

~~目前消息正文以明文存 PostgreSQL 中，传输安全依赖 HTTPS~~
~~I wish you will not let me say"iamguy"~~

## 服务端

Ubuntu 24.04 + Docker Compose ，让 A/AAAA 记录指向服务器，then 开放 TCP 80/443

```bash
cd deploy
cp .env.example .env
nano .env
```

至少替换 `POSTGRES_PASSWORD`、`JWT_SECRET` 和 `DOMAIN` JWT 密钥可以在服务器上生成：

```bash
openssl rand -hex 48
```

然后启动（Caddy 会自动申请/续期 HTTPS 证书))))))))))))）：

```bash
docker compose --profile tls up -d --build
docker compose logs -f motalk-server
```

健康检查：

```bash
curl https://域名/health
```

预期返回：

```json
{"ok":true,"service":"motalk"}
```

数据库数据放在 Docker volume `motalk-db`，不是容器临时文件系统 备份时备份 PostgreSQL volume / 数据库转储和 .env 中的密钥

<del>本地调试时，默认后端地址是 Android 模拟器可访问的 `http://10.0.2.2:8080` `deploy/docker-compose.yml` 将 8080 只绑定在服务器本机回环地址</del>

## build

Android Studio、Android SDK 36、JDK 17

##114514

```bash
cd android
./gradlew assembleDebug -PmotalkApiUrl=http://10.0.2.2:8080
```
```bash
./gradlew assembleDebug -PmotalkApiUrl=https://域名
```

### where can i install apk?:

android/app/build/outputs/apk/debug/app-debug.apk

## develop

Kotlin!!!

more:`docs/`