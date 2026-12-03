# Android 一体端实施状态

当前阶段：P1 Android 工程骨架。

- [x] 核实 jootm2 上游项目结构与 MIT 代码许可证边界。
- [x] 核实服务端启动、Tick、存档和网络入口。
- [x] 核实 HTML5 前端模块、WebSocket JSON 协议和 WIL/WIX 调度。
- [x] 核实目标仓库现有 Crystal 项目，Android 工程独立放在 `android/`。
- [x] 建立独立 Gradle Android App（Kotlin，minSdk 26 / targetSdk 35）。
- [x] 应用名称设为“东夷蛮荒”，包名暂定 `com.dongyi.manhuang`。
- [x] 启动时主动请求管理所有文件权限（Android 11+），旧系统请求存储读取权限。
- [x] 权限通过后检查 `/storage/emulated/0/mir2/` 下 Data、Map、Wav 目录。
- [x] 建立 Android Build GitHub Actions 工作流。
- [x] 首轮 CI 发现 SDK 安装 action 默认请求过时的 `tools` package，已改为显式安装 platform-tools / Android 35 / build-tools 35。
- [ ] 最新 Android Gradle 构建完成并产出 APK（CI run 47112982820 正在执行）。
- [ ] 本地复现 jootm2 上游完整运行。
- [ ] 固定并导入 jootm2 上游源码基线。
- [ ] 将 HTML5 静态前端打包进 APK 并通过本机 HTTP 提供。
- [ ] 内置 HTTP/WebSocket 服务启动与自动连接。
- [ ] Android SQLite native driver 兼容性验证。
- [ ] 十周年资源真机兼容性测试。
- [ ] 摇杆连续移动和服务端状态同步测试。

重要说明：
- 当前 APK 工程是启动权限与资源目录诊断骨架，不是可玩的传奇客户端。
- 尚未启动 jootm2 游戏服务端，尚未完成 WebView 与游戏协议连接。
- APK 构建成功也不代表游戏视觉与运行验收通过。
