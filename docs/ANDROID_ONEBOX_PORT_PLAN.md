# jootm2 深度研究与 Android 一体端移植方案

> 状态：第一轮源码核查完成；Android 代码移植尚未完成。
> 研究基准：`jootm2/jootm2`，默认分支 `main`。
> 移植目标：本仓库的独立 `android/` 子项目；现有 Crystal Windows 客户端与服务端保持原样。

## 1. 目标与边界

目标是在一个 Android APK 中运行 HTML5 传奇客户端和本机游戏服务端。APK 启动后完成资源检查、服务端启动、客户端连接；本机单人和未来 LAN 模式复用同一套服务端游戏逻辑。

第一阶段优先复用 jootm2 的 HTML5 客户端与 Java 服务端，不先重写为 Kotlin/LibGDX。Android 适配层只负责生命周期、文件访问、进程内服务端启动、WebView 容器和平台能力。若实机性能数据证明 WebView Canvas 不满足要求，再单独评估原生渲染替换，不提前双线重写。

不把 jootm2 的游戏素材复制进仓库。运行时读取用户自行准备且有权使用的十周年客户端资源。

## 2. jootm2 已核实的运行架构

README 明确说明：
- 后端：Java 11、Netty、SQLite。
- 前端：原生 Canvas 2D + DOM GUI，ES Modules，无前端框架依赖。
- 一个 HTTP 端口同时提供静态前端、REST/API、WebSocket 游戏协议与资源服务；默认 8080。
- WebSocket 路径为 `/ws`，JSON 文本帧。
- 默认游戏 Tick 100ms，玩家周期保存 30 秒。
- 资源不随项目分发；需要外部准备 Data/WIL、Map、Wav 等资源和服务端地图/配置数据。
- 项目代码采用 MIT；资源素材不在 MIT 授权范围内。

### 2.1 服务端启动链

源码：`src/main/java/com/jootm2/server/Main.java`

实际启动顺序：
1. 读取 `config/server.properties`。
2. 解析 web、resources、gamedata、database 路径。
3. 创建 Database，并从 `gamedata/mud2/DB` 导入模板数据。
4. 创建 GameService；GameService 构造 GameWorld 并加载物品、怪物、技能模板。
5. GameWorld 读取 StartPoint、默认地图、MapInfo、MiniMap、MonGen、NPC、任务、掉落表、城堡等数据。
6. 生成资源索引 `resources.json`。
7. 启动 Netty HTTP/WebSocket 服务。
8. 启动固定频率 Tick（默认 100ms）和周期存档（默认 30 秒）。
9. JVM ShutdownHook 保存玩家、停止调度器、关闭 Netty 和数据库。

Android 适配重点：不能照搬基于 JAR 位置和当前工作目录的 projectRoot/resolve 规则；Android assets、应用私有目录和用户授权的外部资源目录必须通过统一 Path/ResourceProvider 抽象提供。ShutdownHook 不能作为 Android 生命周期的唯一清理机制。

### 2.2 服务端职责

- `GameWorld`：内存中的地图、Actor、Player、Monster、NPC、掉落物、任务、地图门、刷怪和世界状态。其注释明确规定消息处理与 Tick 通过同一把 lock 串行化世界状态修改。
- `GameService`：网络层与游戏引擎之间的 Facade；解析消息类型并调用登录、注册、角色、移动、聊天、攻击、施法、NPC、物品等处理逻辑。
- `PlayerSession`：客户端会话抽象。
- `NettyServer` / `HttpServerHandler` / `WebSocketFrameHandler`：HTTP 静态文件、资源请求和 WebSocket 消息入口。
- `Database` / DAO：SQLite 持久化与模板数据。

重要设计原则：GameWorld/GameService 不应依赖 Android Activity 或 WebView；Android 只负责宿主和适配。

### 2.3 前端职责

- `frontend/main.mjs`：前端启动入口。
- `frontend/core/loop.mjs`：客户端更新与渲染循环。
- `frontend/net/Connection.mjs`：WebSocket 连接与消息收发。
- `frontend/scene`、`frontend/ui`：场景管理、登录、公告、角色选择。
- `frontend/map`：地图解析、实体绘制和寻路。
- `frontend/actor`：角色/实体动画与外观。
- `frontend/gfx/wil.mjs`、`scheduler.mjs`：WIL/WIX 图像资源解包、调度与缓存。

前端的渲染循环必须与服务端 100ms Tick 解耦。触摸输入不应直接修改权威角色坐标；输入转换为协议消息，由服务端校验和广播，再由客户端平滑插值显示。

### 2.4 资源与数据边界

客户端渲染资源与服务端逻辑数据是两类不同资源：
- 客户端：Data 图片库（WIL/WIX）、Map 资源、Wav 等。
- 服务端：`gamedata/Mir200/Map` 地图栅格、`Mir200/Envir` 配置/NPC/刷怪/任务脚本、`mud2/DB` 模板 CSV、Notice 等。

不可仅检查一个 WIL 文件就认定资源完整。资源清单应根据配置、MapInfo、地图引用和资源索引建立依赖闭包；缺失报告应列出具体文件及其引用来源。

## 3. Android 一体端目标结构

建议独立目录：

```
android/
  settings.gradle.kts
  build.gradle.kts
  gradle.properties
  app/
    build.gradle.kts
    src/main/
      AndroidManifest.xml
      java/.../
        MainActivity.kt
        MirServerService.kt
        ServerController.kt
        ResourceAccess.kt
        LocalWebViewClient.kt
      assets/web/                 # jootm2 前端静态资源的受控副本
  docs/
    ANDROID_PORT_STATUS.md
```

逻辑层次：
1. Android Host：权限、前台服务、启动/停止、恢复和通知。
2. Local Server Adapter：绑定本机回环地址；协调 HTTP/WebSocket 服务。
3. Game Core：尽可能复用 jootm2 Java 游戏逻辑。
4. Persistence Adapter：Android SQLite 实现替换/适配 JDBC。
5. Resource Provider：区分 APK assets、应用私有可写目录和用户授权的 `/storage/emulated/0/mir2/`。
6. HTML5 Client：WebView 加载本机 HTTP 页面，WebSocket 连接 `127.0.0.1`。

推荐首版只监听 loopback（127.0.0.1），LAN 开放是后续明确开启的房主模式，不允许默认把本机服务端暴露到局域网。

## 4. 必须解决的 Android 技术适配

### 4.1 SQLite

上游 `pom.xml` 使用 Xerial `sqlite-jdbc 3.46.1.0`。它包含桌面/服务器平台的原生驱动，不能假设能在 Android ART 上工作。

实施方案：
- 先盘点 Database、DAO 的 JDBC API 使用范围。
- 将数据库操作收敛到接口。
- Android 实现使用 Android SQLiteDatabase（或经过真机验证的 Android SQLite 驱动）。
- 保留 SQL schema、事务语义和 CSV 首次导入规则。
- 对 schema 初始化、升级、崩溃恢复和备份做测试。

不应在未验证前把 sqlite-jdbc 打进 APK。

### 4.2 Netty 与 HTTP 资源服务

- 先用 Android API 级别实际编译/运行验证 Netty NIO；避免 epoll/native transport。
- 使用本机 loopback 地址，固定随机/受控端口策略并防止端口冲突。
- 正确设置 WebView 的本机源、CORS、WebSocket 地址和缓存策略。
- 对应用进程被杀、服务重建、端口占用、WebSocket 重连做处理。
- 若 Netty 在目标 Android 版本存在依赖/兼容问题，保留 GameService 与协议接口，替换 HTTP/WebSocket transport，而不是重写游戏逻辑。

### 4.3 文件访问

用户当前资源根目录约定为 `/storage/emulated/0/mir2/`。启动流程：
1. 检查 Android 版本与 MANAGE_EXTERNAL_STORAGE 授权状态。
2. 未授权时说明用途并引导系统设置页；授权后重新检测。
3. 验证目录可读、必需子目录存在、文件大小非零。
4. 生成资源清单与校验报告；区分客户端资源和服务端数据。
5. 数据库、日志、缓存和存档写入应用私有目录，不写回原始客户端资源。

不要在 UI 线程扫描/解包大型资源文件。

### 4.4 生命周期与线程

- Activity 只负责 UI；服务端生命周期由独立 Android Service 管理。
- 需要持续运行时按目标 Android 版本实现合规的前台服务与通知。
- 应用进入后台时暂停/降频渲染，但不能无意停止世界 Tick。
- 显式退出时先保存玩家，再停止 Tick、网络服务和数据库。
- 进程被系统终止时依靠周期存档与可恢复状态，不依赖 ShutdownHook。

## 5. 移植实施顺序

### P0：源码基线与可复现运行
- 锁定 jootm2 上游 commit。
- 本地构建并运行上游项目。
- 走通注册、登录、建角、选角、公告、进图、移动。
- 保存协议抓包/消息清单和资源依赖清单。
- 建立 Android 兼容性风险清单。

### P1：Android 工程骨架
- 创建独立 Gradle Android App。
- 固定应用名“东夷蛮荒”、既定图标与启动权限流程。
- WebView 加载本地静态页。
- 建立 Service/Controller 生命周期。
- 建立资源目录检查与诊断页。

### P2：内置服务端
- 把上游 Java 服务端整理为可嵌入的核心模块。
- 抽象路径与资源访问。
- 替换 SQLite JDBC。
- 在 Android 设备启动 HTTP/WebSocket。
- 验证浏览器端和 WebSocket 端到端通信。

### P3：原版资源
- 对照十周年客户端实际文件确认 WIL/WIX 解析兼容。
- 验证 MAP 文件格式与服务端地图栅格。
- 逐项验证地图、地砖、建筑、角色、怪物、NPC、动画、音效。
- 采用按需解包、并发限流、LRU 缓存与视野预取。
- 不将用户素材提交到公开仓库。

### P4：移动交互与状态同步
- 触控摇杆支持按住连续输入、松手停止、方向归一化。
- 客户端预测只用于视觉响应；服务端坐标为权威状态。
- 处理寻路、阻挡、斜向移动、碰撞、地图切换和重连。
- 以真实设备测量帧率、输入延迟、内存和发热。

### P5：LAN 房主模式
- 显式切换服务端监听地址。
- 显示本机 LAN 地址/端口和连接状态。
- 验证两台设备账号、角色、地图和实体同步。
- 加入房主停止、断线和存档一致性测试。

## 6. 验收标准

### 构建与启动
- Android Gradle 构建成功，安装启动无闪退。
- 首次启动能正确引导所有文件访问权限。
- 资源缺失时显示可操作的具体诊断，不黑屏、不静默失败。
- APK 自动启动内置服务端，WebView 自动连接 loopback。

### 游戏流程
- 注册/登录/创建角色/选择角色/公告/进入地图完整闭环。
- 十周年原版资源能正确显示地图、角色和动画。
- 触控摇杆按住时连续移动，松手及时停止。
- 客户端显示位置与服务端权威位置最终一致。
- 定时与退出存档可恢复。

### 稳定性
- 反复前后台切换、重连和进出地图无状态损坏。
- 连续运行至少 30 分钟，记录 FPS、内存、CPU、温度和日志。
- 无持续增长的 Bitmap/Canvas 缓存。
- LAN 模式另行验收，不作为本机一体端首个里程碑的阻塞条件。

## 7. 重要兼容性判断

1. jootm2 使用 WIL/WIX 与其自身地图数据路径；必须用用户十周年客户端真实文件验证，不能仅凭扩展名认定完全兼容。
2. jootm2 服务端地图栅格与客户端显示资源不是同一个文件集合，地图显示成功不代表服务端碰撞/寻路数据完整。
3. Crystal（本仓库既有 Windows 项目）是另一套代码基线。可对照其角色动作、碰撞、八方向寻路和 TCP 协议，但不把 SlimDX/WinForms/Direct3D 代码直接搬入 Android。
4. 上游 MIT 许可允许代码复用，但应保留上游 LICENSE/版权声明；游戏素材仍需单独处理授权。

## 8. 本轮源码基线

- Upstream: `https://github.com/jootm2/jootm2`
- Upstream branch: `main`
- Upstream HEAD（本轮读取时）：`217e1256fd9ef12588a7fb4424bd99564ded08f4`
- Target repository: `https://github.com/we309608566/sjmir2`
- Target base: `main`
- Android implementation branch: `android-onebox-bootstrap`

## 9. 本轮状态

已完成：
- 核实上游 README、Maven 依赖、Main 启动链。
- 核实 GameWorld/GameService 的职责边界。
- 核实前端模块目录、WebSocket JSON 协议和资源模块。
- 核实 Android 主要风险：JDBC 原生驱动、Netty、文件路径、生命周期。
- 在目标仓库建立独立实施分支，避免改动原有 Crystal 源码。

未完成：
- 尚未把上游完整工程移植到 Android。
- 尚未完成 Android APK 构建或设备验证。
- 尚未使用用户本地十周年资源完成真机兼容性测试。

## 10. 数据库适配方案更新（基于上游驱动现状复核）

第一轮方案曾把“改写为 Android SQLiteDatabase”列为首选。进一步核查 Xerial 官方当前文档后，发现现代 `sqlite-jdbc` 已提供 Android API 24+ 原生库支持，并提供 `natives-android` classifier；官方要求将其中的 native libraries 映射到 Android `jniLibs` ABI 目录。

因此，实施顺序调整为：
1. 先在 Android 构建中试验 Xerial 的 `without-natives` + `natives-android` classifier，并通过 Gradle task 将 `aarch64/arm/x86/x86_64` 映射到 `arm64-v8a/armeabi/x86/x86_64` 的 JNI 目录（只保留目标设备需要的 ABI）。
2. 使用 Android 真机执行 JDBC driver load、schema 初始化、CSV 导入、注册/登录、角色保存/恢复等测试。
3. 若目标 ABI/API 上有问题，再退回 Android SQLiteDatabase 适配器；不在未实测前重写现有 DAO。

这比立即重写全部 JDBC DAO 更能保留 jootm2 现有成熟数据库逻辑。当前上游使用的 `sqlite-jdbc 3.46.1.0` 不应被直接视为 Android 已验证版本；需要单独升级并实测。参考：Xerial 官方 Android 使用说明与 classifier 文档：
- https://github.com/xerial/sqlite-jdbc/blob/master/USAGE.md
- https://github.com/xerial/sqlite-jdbc/releases

此更新是技术路线修订，不代表 SQLite 已在 Android 上运行成功。

## 11. 前端尺寸、移动协议与触控移植注意事项

从上游 `HANDOFF.md` 与前端入口进一步核实：
- 前端逻辑画布为 800×600；等距格子尺寸为 48×32；地图视口高度约 445，底部留给 HUD/UI。
- `main.mjs` 先请求 `/resources/resources.json`，再连接同源 `/ws`，然后创建 SceneManager 和 requestAnimationFrame 游戏循环。
- WIL/WIX 通过 HTTP Range 读取；全局资源调度器最多 5 并发、相同 chunk 请求去重，WIL 解包支持 8/16 位并缓存 Canvas。
- 上游当前 PlayScene 的移动输入主要是方向键/WASD 与点击寻路；HANDOFF 记录键盘移动约 120ms 一步，尚不能视为已具备 Android 虚拟摇杆。
- 服务端 `GameService.move()` 每条消息只接受一个 `dir=0..7`，设置 walk/run 后调用 `GameWorld.tryMove()`，再广播移动、更新视野并检测地图门。它是逐步移动命令，不是“按住摇杆发一个目标坐标”。

Android 触控实现应增加独立的 `TouchJoystickInput`：
1. 摇杆向量映射到八方向 dir，按住期间按节流周期发送 move 消息；首版可从 120ms 与服务端 Tick 100ms 对齐测试，不直接高频每帧发包。
2. 触点松开/取消、系统手势打断、窗口失焦时必须停止持续发送，防止人物松手后继续走。
3. run/walk 由明确阈值或独立跑步按钮决定；斜向输入归一化，避免对角线更快。
4. 客户端只做短暂视觉插值；服务端 tryMove 的阻挡/坐标结果为权威状态。处理被墙阻挡时的预测回滚。
5. 摇杆应位于逻辑 800×600 画布的 UI 安全区，并按设备宽高比缩放/留边，不能把点击寻路和摇杆事件互相吞掉。

这也说明 WebView 不能直接用 `file://` 加载 HTML：前端使用同源绝对路径 `/ws` 与 `/resources/*`。必须先启动本机 HTTP/WebSocket 服务，再让 WebView 访问 `http://127.0.0.1:<port>/`，才能保持同源 URL 语义。
