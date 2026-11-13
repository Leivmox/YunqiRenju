# 云栖连珠 YunqiRenju

> 坐在棋盘边的五子棋小游戏。棋盘由实体（Display / Interaction）拼装，不占用真实方块，
> 点位机制参考 Roulette 赌桌（预定义点位 + 隐形实体 + 无资源包头颅）。
> 当前版本：**1.1.13**　适用：Paper 26.2（api-version 1.21）

---

## 1. 玩法

1. 玩家**右键棋盘**（Interaction 实体）→ 打开「选择执子」GUI，选执黑或执白。
2. 自动落座到棋盘对应一侧（盔甲架座位），视角固定俯视棋盘。
3. 轮到你时，**WASD** 移动悬浮光标，**空格** 落子。
4. 回合提示显示在**血条上方的 action bar**，每秒刷新剩余秒数，不刷聊天栏。
5. 每步限时（默认 60 秒），超时判负。
6. 对局中按 **Shift** 弹出「投降并离开」确认菜单；确认后判负并离开。
7. 胜利全服播报（可关闭），并记录胜场 / 当前连胜 / 最高连胜（不记录对手）。
8. 对局结束后棋子**保留在盘上**观赏，直到下一局开始才清空重置。

---

## 2. 命令

| 命令 | 说明 | 权限 |
|---|---|---|
| `/renju create <名称> <9\|15>` | 在脚下创建棋盘，按玩家朝向吸附 90° | `renju.admin` |
| `/renju delete <名称>` | 移除棋盘（实体 + 记录 + 残局） | `renju.admin` |
| `/renju list` | 列出全部棋盘及状态 | `renju.stats` |
| `/renju stats [玩家]` | 查看战绩 | `renju.stats` |
| `/renju reload` | 重载 config.yml | `renju.admin` |
| `/renju help` | 帮助 | — |

别名：`/gomoku`、`/wzq`。仅支持 **9 路**与 **15 路**两种棋盘。

## 3. 权限

| 节点 | 说明 | 默认 |
|---|---|---|
| `renju.use` | 右键棋盘加入对局 | 所有玩家 |
| `renju.stats` | `list` / `stats` | 所有玩家 |
| `renju.admin` | `create` / `delete` / `reload` | OP |

> 若玩家右键提示无权限，多半是 LuckPerms 显式设置了 `renju.use` 负权限，
> 用 `/lp user <玩家> permission info` 排查并 `unset` 对应条目即可。

---

## 4. 配置说明（config.yml）

### 4.1 棋盘外观 `table:`

| 键 | 说明 |
|---|---|
| `grid-material` | 格子底板材质（默认 `BROWN_CONCRETE`） |
| `line-material` | 格线材质（默认 `BLACK_CONCRETE`） |
| `spacing-9` / `spacing-15` | 交点间距（9 路 0.18 / 15 路 0.15 格），即相邻两子距离 |
| `margin` | 格线边缘留白 |
| `line-width` | 格线宽 / 高（0.02） |
| `line-float` | 格线浮起高度，防 z-fighting |
| `line-extend` | 格线每端外伸长度（0 = 线止于边缘交点） |
| `line-offset-x/y/z` | **格线整体偏移（世界坐标）**，用于微调线 |
| `piece-scale` | 棋子大小 |
| `piece-offset-x/y/z` | **棋子整体偏移（世界坐标）**，用于微调子 |
| `piece-hover` | 已落棋子浮起高度（0.07） |
| `cursor-hover` | 光标（正在执的子）高度（0.12，默认高于落子以示区分） |
| `cursor-glow` | 光标是否发光（默认 `false`） |
| `cursor-black-skull` / `cursor-white-skull` | 光标头颅纹理，**留空则与落子同款** |
| `black-skull` / `white-skull` | 黑白棋子头颅纹理哈希（Roulette 筹码同源） |

> 偏移量是世界坐标（+X 东 / +Y 上 / +Z 南），不随棋盘朝向旋转，所见即所得。
> 材质、间距、格线、偏移类改动需重建棋盘生效；棋子大小/偏移/头颅在落子时实时读取。

### 4.2 规则 `game:`

| 键 | 说明 |
|---|---|
| `win-length` | 几子连珠获胜（默认 5） |
| `turn-seconds` | 每步限时，`-1` 关闭 |
| `rematch-seconds` | 双方留座时自动开始下一局的倒计时，`0` 关闭 |
| `auto-stand-on-end` | 不重赛时结束后是否自动请下座位（默认 `false` 继续坐着） |
| `move-interval-ms` | 光标移动/落子操作间隔，防连发 |
| `save-interval-seconds` | 棋局落盘间隔（默认 10 秒） |
| `first-color` | 先行方 `BLACK` / `WHITE` |

### 4.3 座位 `seat:`

`distance`（距桌边缘）、`height`（座位高度）、`pitch`（入座俯角，默认 22°）。

### 4.4 悬浮字 `hologram:`

棋盘上方 TextDisplay（始终面向玩家），高度 `height` 默认 2.0 格。

- `no-players`：无人时（两行：当前没有玩家正在游戏 / 右键棋盘加入游戏）
- `waiting`：一人等待时（`%player%`）
- `playing`：双人对局（`%black%` `%white%`）
- `turn-black` / `turn-white`：对局中第二行「正在等待 %player%（执黑/白）落子」

支持 `&` 颜色代码、`&#RRGGBB`、`\n` 换行。

### 4.5 菜单 / 播报 / 音效 / 消息

- `join-menu`：选子 GUI（标题、行数、背景/黑/白/已占用图标与 lore）
- `confirm-menu`：投降确认 GUI（投降槽位、继续槽位）
- `broadcast`：胜利全服播报开关、格式、连胜播报（`min-streak`）
- `sounds`：`place` / `win` / `lose` / `join`
- `messages`：全部提示文本；回合提示键为 `your-turn-bar` / `opponent-turn-bar`
  （占位符 `%player%` `%color%` `%seconds%`）

---

## 5. 架构与实现

### 5.1 实体棋盘（不占方块）

`Board.spawnTable()` 在棋盘中心生成一组**不可持久化**实体：

- 1 块格子底板（`grid-material`）BlockDisplay
- n 条横线 + n 条竖线（`line-material`）BlockDisplay，浮在底板上
- 1 个 `Interaction` 实体覆盖整块棋盘，承接右键
- 1 个 `TextDisplay` 悬浮字（由 `Game.updateHologram()` 刷新）

BlockDisplay 定位公式：`spawn at center`，`translation = P - center - (w/2, h/2, d/2)`，`scale = (w, h, d)`。
棋盘按创建时玩家朝向吸附 90° 倍数（`boards.yml` 存 `yaw`），因此旋转退化为坐标交换/取反，
无需四元数。

### 5.2 交点表（等价 Roulette 的 SLOT 点位）

`Board.pointLocation(row, col, hover)`：

```
lx = (col - (size-1)/2) * spacing
lz = (row - (size-1)/2) * spacing
rotate(lx, lz)  // 按 yaw 旋转
world = (cx + 0.5 + rx + piece-offset-x,
         groundY + hover + piece-offset-y,
         cz + 0.5 + rz + piece-offset-z)
```

格线使用同一间距与偏移，因此棋子正好落在**格线交叉点**上。

### 5.3 棋子与光标

- 棋子 / 光标均为 `ItemDisplay`，物品是自定义头颅（`SkullUtil`：
  `PlayerProfile` + `textures` base64，**无需资源包**，纹理由 Mojang 分发）。
- 光标 = 同一套头颅，但浮起更高、默认不发光、可用 `cursor-*-skull` 单独换样式。
- 落子时以落子点为中心 `world.playSound`（附近玩家可闻），并 `swingMainHand()` 挥臂。

### 5.4 座位与输入

- 座位：不可见 marker 盔甲架（`invisible`、`invulnerable`、`non-persistent`），
  黑方在布局 -Z 侧、白方 +Z 侧，`yaw = tableYaw` / `tableYaw + 180`。
- 输入：Paper `Player#getCurrentInput()`（1.21.2+），每 tick 读取 WASD + 空格，
  受 `move-interval-ms` 节流；打开 GUI 时不处理输入。
- 方向映射：按棋盘朝向把视角方向逆旋转回布局，再换算为行列步进。

### 5.5 事件

| 监听器 | 事件 | 职责 |
|---|---|---|
| `BoardListener` | `PlayerInteractEntityEvent` | 右键 Interaction → 所属棋盘菜单 |
| `VehicleListener` | **`EntityDismountEvent`** | Shift 下座：对局中弹投降确认，等待中直接离局 |
| `QuitListener` | `PlayerQuitEvent` | 掉线按离局/判负处理 |
| `MenuListener` | `InventoryClickEvent` / `InventoryDragEvent` | 选子、投降确认 |

> 新版 Paper 玩家下车**不再触发 `VehicleExitEvent`**，必须用 `EntityDismountEvent`；
> `Game.tick()` 另有每刻兜底检测，任何原因离座都会拉回或判离，不会卡死。

### 5.6 持久化

| 文件 | 内容 | 时机 |
|---|---|---|
| `boards.yml` | 棋盘名 / 世界 / 坐标 / 路数 / yaw | 创建、删除、卸载 |
| `games.yml` | 残局盘面（行,列,颜色） | 每 `save-interval-seconds` 秒 + 卸载 |
| `stats.yml` | 胜场 / 当前连胜 / 最高连胜 | 对局结束 |

棋局恢复语义：重启后**只恢复棋子显示**，对局不恢复（状态为等待中），
再次开局时照常清盘。空盘不写入。棋盘删除会同步清除该盘残局。

### 5.7 多盘隔离

每张棋盘的棋子数组、双方、座位、光标、倒计时、重赛计时、悬浮字均为 `Game` 实例私有；
`GameManager.seatOf(player)` 保证一人只会处于一张棋盘。全局共享的只有 config 参数
与按玩家 UUID 记的战绩。

---

## 6. 构建与部署

### 6.1 编译

`build.ps1`（**必须保存为 UTF-8 with BOM**，否则 PowerShell 5.1 读中文路径乱码）：

- JDK：`C:\Program Files\Java\jdk-25.0.2+10`
- 编译：`javac --release 21 -encoding UTF-8 -nowarn -cp <classpath> -d out <sources>`
- classpath（服务器根 `J:\BaiduSyncdisk\file\MC\my服务器端\云栖小镇\26.2`）：
  - `libraries\io\papermc\paper\paper-api\26.2.build.129-stable\paper-api-...jar`（**org.bukkit 所在，必选**）
  - adventure-api / adventure-key / examination-api / examination-string / option
  - `org\joml\joml\1.10.9`（此版本 `Transformation` 用 `org.joml`，非 `org.bukkit.joml`）
  - annotations、guava、bungeecord-chat
- 打包：`jar --create --file YunqiRenju-<ver>.jar -C out . -C src\main\resources .`

> 注意：`paper-26.2-129.jar` 是启动器，不含 API；`versions\26.2\paper-26.2.jar` 只有 CraftBukkit 实现。

### 6.2 部署

复制到 `J:\BaiduSyncdisk\file\MC\my服务器端\云栖小镇\26.2\plugins\`，
**确保只保留一个版本的 jar**（旧版被运行中的服务器锁定时需停服后删除，否则两版同时加载冲突）。

### 6.3 热重载（PlugManX）

已支持完整闭环：`onDisable` 取消 tick / 保存任务 → 落盘 → 解散对局（弹下玩家、清棋子光标）
→ 销毁全部棋盘实体（底板/格线/Interaction/悬浮字）→ 保存 yml；`onEnable` 按
`boards.yml` 重建棋盘、按 `games.yml` 恢复残局。

### 6.4 性能

不吃性能：tick 每刻只处理当前回合一人的输入与倒计时；实体全部静态（不动不发包）；
保存任务每 10 秒写一个几 KB 的 yml。整体开销在服务器总负载中可忽略。

---

## 7. 版本变更（对话整理）

| 版本 | 内容 |
|---|---|
| 1.0.0 | 初版：用真实方块铺 1:1 棋盘（**已废弃**，与需求不符） |
| 1.1.0 | 按 Roulette 赌桌点位机制重写：实体小桌（桌面/桌腿/格线/Interaction）、头颅棋子、90° yaw |
| 1.1.1 | 修复 Shift 失效（改用 `EntityDismountEvent` + tick 兜底）、WASD 四向、去除桌子改贴地格线 |
| 1.1.2 | 灰色格子底板 + 黑色格线；调整棋子与间距比例 |
| 1.1.3 | 修复 90°/270° 朝向时格线伸展方向未随棋盘旋转（线的长宽未交换） |
| 1.1.4 | 新增棋子/格线世界坐标偏移、格线长度、棋子大小与头颅纹理配置 |
| 1.1.5 | 结束后保留棋局；不持久化对局状态；平局判定与连胜规则；PlugManX 卸载清理 |
| 1.1.6 | 棋局持久化（每 10 秒 games.yml），重启恢复残局但不恢复对局 |
| 1.1.7 | 修复 `rematch-seconds: 0` 时双方永久占座 |
| 1.1.8 | `auto-stand-on-end` 配置（默认不自动下座）；棋盘上方悬浮字（无人/等待/对局） |
| 1.1.9 | 悬浮字增加「正在等待 %player%（执黑/白）落子」第二行 |
| 1.1.10 | 以服务器定制 config 作为源码默认，补齐缺失键 |
| 1.1.11 | 光标默认不发光（可开关）、光标默认高于落子、光标头颅可独立配置 |
| 1.1.12 | 回合提示从聊天栏移到 action bar，双方均显示剩余秒数 |
| 1.1.13 | 落子声以落子点为中心向附近所有玩家播放；落子者挥动手臂 |

---

## 8. 注意事项

1. **1.0.0 残留方块**：早期版本在真实世界铺过方块棋盘，升级后需手动清理并删除旧记录：
   ```
   /fill <x1> <y> <z1> <x2> <y+1> <z2> air
   /renju delete <旧棋盘名>
   ```
2. **不要同时放多个版本的 jar**：运行中的服务器会锁定旧 jar，导致删除失败。
3. **无需资源包**：棋子/光标使用玩家头颅纹理。
4. **棋盘不占方块**：无需任何破坏保护；实体不可持久化，重启按 `boards.yml` 重建。
5. **偏移调参**：先调 `line-offset-*` 让格线居中，再调 `piece-offset-*` 让棋子对准交叉点；
   两者互相独立，均为世界坐标。

---

## 9. 源码结构

```
YunqiRenju/
├─ build.ps1                  # 离线编译打包（UTF-8 BOM）
├─ src/main/resources/
│  ├─ config.yml              # 全部可调参数
│  └─ plugin.yml              # 命令与权限
└─ src/main/java/com/yunqi/renju/
   ├─ YunqiRenju.java         # 主类：装载顺序 / 卸载清理
   ├─ Board.java              # 棋盘实体拼装、交点表、座位、头颅物品
   ├─ BoardManager.java       # boards.yml 读写、按 Interaction 查找
   ├─ Game.java               # 对局状态机、输入、胜负、悬浮字、渲染
   ├─ GameManager.java        # 多盘调度、座位索引、games.yml 持久化
   ├─ Menus.java              # 选子 / 投降 GUI
   ├─ MenuListener.java       # GUI 点击
   ├─ BoardListener.java      # 右键 Interaction
   ├─ VehicleListener.java    # Shift 下座（EntityDismountEvent）
   ├─ QuitListener.java       # 掉线
   ├─ RenjuCommand.java       # 命令与补全
   ├─ StatsManager.java       # 战绩
   ├─ SkullUtil.java          # 自定义头颅
   ├─ PieceColor.java         # 黑白
   └─ Text.java               # 颜色代码 / HEX / 占位符
```
