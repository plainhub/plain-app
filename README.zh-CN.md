# PlainApp

[English](README.md) · 简体中文

在电脑浏览器里管理安卓手机：看照片、传文件、听音乐、投屏。手机和电脑连同一个网络就能用，不用注册账号，也不用给电脑装软件。

**[在线体验](https://demo.plain.icu/)**：用示例文件和照片试用，不需要连接手机。演示是新版界面，和你安装的版本可能有些不同。

[<img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="从 Google Play 下载" height="80">](https://play.google.com/store/apps/details?id=com.ismartcoding.plain)
[<img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png" alt="从 F-Droid 下载" height="80">](https://f-droid.org/packages/com.ismartcoding.plain/)
[<img src="assets/get-it-on-github.png" alt="从 GitHub 下载" height="80">](https://github.com/plainhub/plain-app/releases/latest)

需要 **Android 9 或以上**。Google Play 版不含短信和通话记录功能。需要这两项，请安装 F-Droid 或 GitHub 版并在手机上授权。

[![PlainApp 网页相册中的周末示例照片](https://plainapp.app/screenshots/home-hero/zh/web-2-768.webp)](https://demo.plain.icu/)

[看 9 秒文件下载演示](https://plainapp.app/guides/android-to-pc/zh/files.mp4)

## 三步连上手机

1. 手机和电脑连同一个 Wi-Fi。
2. 在手机打开 PlainApp，开启网页访问。
3. 把手机显示的完整网址输入电脑浏览器。按提示登录；如果手机弹出请求，就在手机上确认。

[连不上？看常见问题](https://plainapp.app/zh/docs/faq)

## 能做什么

| 功能 | 可以做什么 |
|---|---|
| **文件** | 搜索、打标签、移动、复制、重命名、上传、压缩、回收站恢复 |
| **照片** | 相册、标签、放大查看、编辑、下载原图 |
| **视频和音乐** | 浏览器播放，按歌手和目录浏览，管理歌单和播放队列 |
| **共享链接** | 给文件或文件夹生成只读链接，可设有效期和密码 |
| **附近聊天** | 给已配对设备发消息、附件和文件夹链接 |
| **屏幕镜像** | 在浏览器看手机画面、听声音、控制手机 |
| **短信、通话和联系人** | 收发短信，查看通话记录和联系人 |
| **通知和剪贴板** | 在浏览器看手机通知，传递复制的文字 |
| **应用和设备信息** | 导出 APK，查看存储、电量和网络 |
| **笔记和 RSS** | 写 Markdown 笔记、订阅和阅读网站更新 |
| **电视投放** | 投到支持 DLNA 的设备，也能作为 DLNA 接收端 |
| **小工具** | 番茄钟、书签、分贝仪 |
| **USB 直连** | 在电脑 Chrome 里用数据线访问安卓手机文件 |
| **开发者工具** | GraphQL API，可选远程终端 |

部分功能取决于版本、设备和授权。附近聊天可使用局域网、Wi-Fi Aware 或蓝牙，取决于设备支持情况。[USB 连接方法](https://plain.icu/zh/usb) · [API 文档](https://plainapp.app/zh/api-docs)

## 架构与性能

- **Rust 核心。** [plain-core](https://github.com/plainhub/plain-core) 负责本地 HTTP 服务、GraphQL、文件操作和 SQLite 索引。安卓界面用 Kotlin 和 Compose，通过 JNI 调用 Rust。
- **一套网页界面。** [plain-desktop](https://github.com/plainhub/plain-desktop) 用 Vue 和 TypeScript 构建网页和 Tauri 桌面界面。原生客户端和 HTTP 客户端用同一套主 GraphQL schema。
- **大文件边读边发。** 直传每次最多读取 64 KiB，不把整个文件读进内存。浏览器用 HTTP Range 只请求视频需要的那一段。
- **先看缩略图。** 相册用缓存的小图，点开照片再看大图。

## 安全和隐私

局域网访问不需要注册账号，文件不用经过云端中转。

| 用在哪 | 当前 Core 的做法 |
|---|---|
| HTTPS | TLS 1.3 / 1.2；客户端支持时可用混合密钥交换 `X25519MLKEM768` |
| 网页登录后 | 加密模式下，HTTP 和 WebSocket 业务消息用 XChaCha20-Poly1305 |
| 密码登录 | OPAQUE 验证密码，不在网络上传送密码本身 |
| 设备配对 | Ed25519 签名，ML-KEM-768 建立聊天密钥 |
| 一对一聊天 | 用配对密钥和 XChaCha20-Poly1305 加密 |
| 防重放 | 校验请求 ID 和 WebSocket 序号 |

ML-KEM-768 使用 1,184 字节的临时公钥和 1,088 字节的密文。看到配对码时，先核对两台设备上的数字。聊天配对不等于给对方开放文件权限。网页本身要用 HTTPS 才有 TLS 保护；这里说的是传输加密，不是磁盘加密。

[登录验证](https://plainapp.app/zh/api-docs/auth) · [设备配对](https://plainapp.app/zh/docs/pairing-flow) · [设备间通信](https://plainapp.app/zh/api-docs/peer-graphql)

## 和其他工具比

| 功能 | **PlainApp** | AirDroid | KDE Connect | AnExplorer | Pushbullet |
|---|---|---|---|---|---|
| 开源 | AGPL-3.0 | ✗ | GPL | 公开源码 | ✗ |
| 不经云端中转 | 局域网网页 | Lite 模式 | 本地配对 | 本地网页 | 走账号 |
| 加密 | TLS + XChaCha¹ | HTTPS / 端到端² | TLS | HTTP / HTTPS | 可开端到端³ |
| 无广告 | 有 | 付费版 | 有 | Pro 版 | 有 |
| 付费版 | ✗ | Premium | ✗ | Pro | Pro |
| 浏览器访问 | 网页管理 | 网页 / Lite | 桌面应用 | 网页文件管理 | 网页 / 扩展 |
| 浏览手机文件 | 网页 | 网页 | 桌面应用 | 网页 | 只能发送 |
| 电脑发短信 | 部分安卓构建 | 有 | 桌面应用 | ✗ | 应用 / 扩展 |
| 手机屏幕镜像 | 网页 | 网页 / 桌面 | ✗ | ✗ | ✗ |
| 网页播放媒体 | 有 | 有 | ✗ | 有 | ✗ |
| 同步通知 | 网页 | 有 | 有 | ✗ | 有 |
| RSS 阅读器 | 有 | ✗ | ✗ | ✗ | ✗ |
| Markdown 笔记 | 有 | ✗ | ✗ | Markdown 编辑器 | ✗ |
| 聊天和传文件 | 直连 | 附近传输 | 文件直传 | 局域网传文件 | 走账号 |
| 电视投放 | DLNA | 屏幕镜像 | ✗ | DLNA / Chromecast | ✗ |
| 网页可安装（PWA） | 支持的浏览器 | ✗ | ✗ | ✗ | ✗ |
| 不用注册账号 | 有 | Lite 模式 | 有 | 本地访问 | ✗ |

¹ PlainApp 指上文的加密模式。² AirDroid Lite 使用 HTTP，端到端加密用于其桌面客户端。³ Pushbullet 的端到端加密覆盖短信、通知和剪贴板。

## 帮助与社区

[官网文档](https://plainapp.app/zh/docs) · [报告问题](https://github.com/plainhub/plain-app/issues) · [Reddit](https://www.reddit.com/r/plainapp) · [Discord](https://discord.gg/RQWcS6DEEe)

QQ群：812409393

## 捐赠

[通过 Ko-fi 支持 PlainApp](https://ko-fi.com/ismartcoding)，或用微信扫描二维码。

<img src="assets/donate-wechat.jpeg" alt="微信捐赠二维码" width="160" />

## 从源码构建

安装 JDK 21、Android SDK、NDK，并用 rustup 安装 Rust。在仓库根目录运行：

```bash
./gradlew :app:assembleGithubDebug
```

Debug 构建不需要发布签名。APK 在 `app/build/outputs/apk/` 下。[Core 联调和发布构建](README.md#work-on-plain-core) · [发布签名](https://plainapp.app/zh/docs/release-signing)

## 许可证

[GNU AGPL v3](LICENSE)
