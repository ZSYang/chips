# Chips

A local multiplayer score management app for social gaming sessions, featuring Points mode and Texas Hold'em Poker mode.

## Features | 功能特点

### Points Mode | 积分模式
- Track personal scores for daily use | 日常积分管理
- Record income and expenses | 记录收支
- Manage borrowing between players | 管理借贷

### Poker Mode | 德扑模式
- Texas Hold'em game tracking | 德州扑克牌局追踪
- Real-time betting management | 实时下注管理
- Side pot settlement system | 边池结算系统
- Support for multiple players | 支持多名玩家

### General | 通用功能
- **Multi-device Support**: Built-in HTTP server allows any device on the same network to join via browser
- **QR Code Access**: Generate QR codes for quick joining
- **User Management**: Add, edit, delete users with avatars
- **Data Persistence**: Room database for reliable data storage
- **Admin Panel**: Server-side control panel for data management

| 功能 | 描述 |
|------|------|
| 多设备支持 | 内置 HTTP 服务器，同一局域网设备均可通过浏览器访问 |
| 二维码入口 | 生成二维码，扫码即可加入 |
| 用户管理 | 支持添加、编辑、删除用户，自定义头像 |
| 数据持久化 | Room 数据库存储，数据可靠 |
| 管理面板 | 服务端控制面板，方便数据管理 |

## Tech Stack | 技术栈

| Component | Technology |
|-----------|------------|
| Framework | Android (Kotlin) |
| UI | Jetpack Compose + WebView |
| Server | NanoHTTPD |
| Database | Room |
| QR Code | ZXing |
| Build System | Gradle (Kotlin DSL) |

## Requirements | 环境要求

- Android SDK 31+
- Min SDK 29
- Java 17

## Building | 构建

```bash
./gradlew assembleDebug
```

The APK will be generated at `app/build/outputs/apk/debug/app-debug.apk`

APK 文件位置：`app/build/outputs/apk/debug/app-debug.apk`

## Usage | 使用说明

1. Install the APK on an Android device | 在 Android 设备上安装 APK
2. Launch the app - the HTTP server starts automatically on port 8080 | 启动应用，HTTP 服务器自动在 8080 端口启动
3. Select a mode (Points or Poker) | 选择模式（积分或德扑）
4. Other devices on the same network can: | 其他同网络设备可以：
   - Scan the QR code to join | 扫描二维码加入
   - Or open `http://<device-ip>:8080` in their browser | 或在浏览器中打开 `http://<设备IP>:8080`

## Project Structure | 项目结构

```
app/src/main/
├── java/com/lcurase/chips/
│   ├── MainActivity.kt          # Main activity with Compose UI
│   ├── data/                    # Room database, entities, DAOs
│   ├── server/                  # HTTP server and game logic
│   └── util/                    # Utilities (Network, QR Code)
├── assets/                      # HTML/CSS/JS frontend files
│   ├── index.html              # Mode selection
│   ├── points.html             # Points mode UI
│   ├── poker.html              # Poker mode UI
│   └── common.js               # Shared JavaScript
└── res/                        # Android resources
```

## License | 许可证

MIT License
