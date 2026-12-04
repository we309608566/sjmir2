# 原版角色动作帧序列

## 依据与范围

角色基础动作表来自 lzxsz/MIR2 的 `GameOfMir/MirClient/Actor.pas`，其中定义了 `THumanAction`、`HA` 和 `HUMANFRAME = 600`。每个动作参数包括：

- `start`：动作帧区间起点
- `frame`：每方向有效帧数
- `skip`：每方向跳过的索引槽位
- `ftime`：动画帧间隔（毫秒）
- `usetick`：移动动作的逻辑节拍，不等同于帧间隔

帧索引公式：

    imageIndex = dress * 600 + action.start
               + direction * (action.frame + action.skip)
               + localFrame

## 当前 Android 实现

- `CharacterAnimationSpec.kt` 已录入站立、行走、跑步、左冲、右冲、战斗姿态、普通攻击、重击、强力攻击、施法准备、施法、坐下、受击和死亡动作。
- 动作参数同时保存原版 `usetick`，为后续把动画节拍与地图格移动时序分离提供依据。
- 角色预览面板默认读取 `Data/Hum.wil` 与 `Hum.wix`，可选动作、方向 0–7 和当前身体偏移 0–1。
- 当前预览仍然只显示身体层；Hair.wil、Weapon.wil 及其绘制顺序/偏移尚未接入。
- 当前 0/1 参数仅用于预览索引验证，不能据此推断十周年客户端完整的衣服/性别特征编码已经适配。

## HA 基础动作参数

| 动作 | 起始索引 | 每方向帧数 | 跳过槽位 | 间隔(ms) | usetick |
|---|---:|---:|---:|---:|---:|
| 站立 | 0 | 4 | 4 | 200 | 0 |
| 行走 | 64 | 6 | 2 | 90 | 2 |
| 跑步 | 128 | 6 | 2 | 120 | 3 |
| 左冲 | 128 | 3 | 5 | 120 | 3 |
| 右冲 | 131 | 3 | 5 | 120 | 3 |
| 战斗姿态 | 192 | 1 | 0 | 200 | 0 |
| 普通攻击 | 200 | 6 | 2 | 85 | 0 |
| 重击 | 264 | 6 | 2 | 90 | 0 |
| 强力攻击 | 328 | 8 | 0 | 70 | 0 |
| 施法准备 | 192 | 6 | 4 | 70 | 0 |
| 施法 | 392 | 6 | 2 | 60 | 0 |
| 坐下 | 456 | 2 | 0 | 300 | 0 |
| 受击 | 472 | 3 | 5 | 70 | 0 |
| 死亡 | 536 | 4 | 4 | 120 | 0 |

## 原版身体/头发/武器组合规则（源码已核对）

参考 `Actor.pas` 的 `FeatureChanged`、`LoadSurface`、`DrawChr`：

- 身体素材：`Data/Hum.wil`，身体偏移按 `HUMANFRAME * dress`。
- 头发素材：`Data/Hair.wil`。头发组数由 `HairImageCount / HUMANFRAME / 2` 计算；头发特征先乘 2，再结合角色性别计算偏移。头发特征为 0 时不绘制头发层。
- 武器素材：`Data/Weapon.wil`，通过武器特征与当前帧取图；原版调用 `GetWWeaponImg`，并非简单地把身体索引公式直接套用。
- 绘制顺序不是固定的“武器永远在人物前面”：原版通过 `WORDER[sex, currentFrame]` 判定武器位于身体前还是身体后。身体与头发绘制在中间层。
- 原版各图层分别读取自己的图像绘制偏移（px/py、hpx/hpy、wpx/wpy），不能只把三张位图贴在相同坐标。

## 尚待处理

1. 从十周年资源实测 Hum/Hair/Weapon 的帧数、特征编码与对应偏移。
2. 移植 `GetWHumImg`、`GetWWeaponImg` 的具体取帧/回退规则，并验证 WORDER 表。
3. 实现身体、头发、武器的多层合成和各层独立绘制偏移。
4. 将角色绘制接入 MAP 场景；以 `usetick` 驱动格移动时序，以 `ftime` 驱动动画帧节奏。
5. 在用户设备上逐动作、逐方向验证；当前实现尚未验收。

参考源码：
- https://github.com/lzxsz/MIR2/blob/master/GameOfMir/MirClient/Actor.pas
- https://github.com/lzxsz/MIR2/blob/master/GameOfMir/MirClient/Share.pas


## v0.3.2：可见的三层素材合成工作台

新增“角色三层合成预览”入口，可从主资源测试页进入。该页面直接读取本地 `Data/Hum.wil`、`Hair.wil`、`Weapon.wil`：

- 身体、头发、武器分别输入真实 WIL 帧索引；头发/武器可设为 -1 关闭。
- 合成时分别使用每帧的 `drawX/drawY` 绘制偏移，而不是强行贴在同一左上角。
- 可切换武器在身体之后或之前，直接观察两种层级结果。
- 状态区报告各层帧尺寸、偏移和实际合成顺序。

这是一项可见的素材核对工具，不等同于自动角色装备系统。当前尚未将十周年客户端的角色 feature 编码自动转换为 Hum/Hair/Weapon 索引，也尚未接入完整的逐帧 WORDER 表；手动选帧是为了先用用户本地真实素材核实每层坐标和透明叠加，避免猜测资源映射。

## 原版源码核对补充

`ClMain.pas` 中 `GetWHumImg` 的基础路径使用 `HUMANFRAME * Dress + nFrame`；`GetWWeaponImg` 使用 `HUMANFRAME * Weapon + nFrame`。超出基础资源组时会计算分组文件编号并从分组 WIL 加载，不能只假设一个 Hum.wil / Weapon.wil 覆盖所有装备。


## v0.3.3：八类素材统一预览入口

1. 人物动作：Hum、Hair、Weapon
2. 怪物素材：Mon*
3. NPC 素材：NPC*
4. 地图地砖：Tiles、SmTiles
5. 地图物件：Objects*
6. 道具素材：Items*、Item*
7. 特效素材：Magic*、Effect*、Eff*、Skill*
8. UI 素材：Prguse*、Interface*、UI*

每类均支持扫描配对文件、选择资源文件、按帧序号显示、上一/下一有效帧和自动播放。状态区报告原始帧尺寸、绘制偏移、文件名、索引总数和读取错误。命名前缀依据常见客户端资源布局设置；十周年数据若采用其他命名，会明确提示未匹配，后续根据实际目录修正规则。此通用浏览器用于素材分类验收，不替代 MAP 拼接、遮挡规则或角色装备特征映射。
