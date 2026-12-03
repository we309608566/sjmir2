# Android 一体端实施状态

当前阶段：P0 源码基线 / P1 Android 工程骨架准备。

- [x] 核实 jootm2 上游项目结构与许可证。
- [x] 核实服务端启动、Tick、存档和网络入口。
- [x] 核实 HTML5 前端模块、WIL/WIX 调度和 WebSocket。
- [x] 核实目标仓库现有 Crystal 项目，确认 Android 工程应独立放置。
- [ ] 本地复现 jootm2 上游完整运行。
- [ ] 建立 Android Gradle 工程并通过 CI 构建。
- [ ] Android SQLite 适配。
- [ ] Android 内置 HTTP/WebSocket 服务。
- [ ] 十周年资源真机兼容性测试。
- [ ] 摇杆连续移动和服务端状态同步测试。

注意：源码研究完成不等于 Android 移植完成；APK 构建成功也不等于游戏视觉与运行验收通过。
