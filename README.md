# MusicLink（音律连线）

在 **Minecraft Java 版 26.3（Fabric）** 里直接控制电脑上的音乐软件：看当前播放的歌、暂停/切歌、拖进度条、调音量，不用切出游戏。

**半透明面板 · 实时卡拉 OK 歌词 HUD · 专辑封面 · 多播放器切换 · 全部按键可自定义**

[![Release](https://img.shields.io/github/v/release/1990079/MusicLink?style=flat-square&label=release)](https://github.com/1990079/MusicLink/releases/latest)
[![Minecraft](https://img.shields.io/badge/Minecraft-Java%2026.3-3fb950?style=flat-square)](https://www.minecraft.net/)
[![Fabric Loader](https://img.shields.io/badge/Fabric%20Loader-0.20.1%2B-dbb69c?style=flat-square)](https://fabricmc.net/)
[![Fabric API](https://img.shields.io/badge/Fabric%20API-0.165.0%2B-3fb950?style=flat-square)](https://modrinth.com/mod/fabric-api)
[![License](https://img.shields.io/github/license/1990079/MusicLink?style=flat-square&label=license)](LICENSE)

> 从 MelodyLink 更名而来：模组 ID、命令（`/musiclink`）、配置文件和按键分类现在都是 MusicLink。
> 旧版的 `config/melodylink.json` 会在首次启动时自动读入并另存为 `config/musiclink.json`。

底层走的是 Windows 的 **SMTC（Global System Media Transport Controls/SMTC）**，也就是按键盘媒体键时系统弹出的那个控制条。**凡是能被 Windows 媒体控制识别的播放器都能用**，不需要为每个软件单独写适配：QQ音乐、网易云音乐、酷狗音乐、酷我音乐、汽水音乐、Spotify、Apple Music、Windows Media Player、foobar2000、VLC、PotPlayer、MusicBee、AIMP、Winamp，以及 Edge / Chrome / Firefox 等浏览器里的网页播放器。**同时开着多个播放器也没问题**：模组会自动列出全部会话，默认跟随正在播放的那个，也可以固定控制其中一个（见[多个播放器](#多个播放器)）。

![游戏内音乐面板](docs/panel.png)

## 目录

- [环境要求](#环境要求)
- [下载与安装](#下载与安装)
- [功能](#功能)
- [使用](#使用)
- [工作原理](#工作原理)
- [从源码构建](#从源码构建)
- [常见问题](#常见问题)
- [已知限制](#已知限制)
- [许可](#许可)

## 环境要求

| 项目 | 版本 |
| --- | --- |
| Minecraft | 26.3（Java 版） |
| 模组加载器 | Fabric Loader 0.20.1 或更高 |
| Fabric API | 0.165.0+26.3 或更高 |
| Java | 25 |
| 操作系统 | Windows 10 / 11（SMTC 只在 Windows 上存在） |

## 下载与安装

1. 打开 [Releases](https://github.com/1990079/MusicLink/releases/latest)，下载最新的 `musiclink-1.0.0+26.3.jar`。这是**纯客户端**模组，服务器不需要安装，也不要求服务器装任何东西。
2. 用 [Fabric 安装器](https://fabricmc.net/use/installer/) 给 26.3 装好 Fabric Loader（0.20.1+），并安装 [Fabric API](https://modrinth.com/mod/fabric-api)（0.165.0+26.3 或更高）。
3. 把 `musiclink-1.0.0+26.3.jar` 和 `fabric-api-<版本>.jar` 一起放进 `.minecraft/mods/`。
4. 启动游戏，进存档后按 `M` 打开面板，按 `H` 开关 HUD。

第一次使用会在 `config/` 下生成：

```
config/musiclink.json                   ← 配置
config/musiclink/bridge/smtc-bridge.ps1 ← 与 Windows 媒体控制通信的脚本（可自行修改）
config/musiclink/bridge/state.json      ← 播放状态的实时快照
config/musiclink/bridge/bridge.log      ← 脚本日志（排查问题用）
config/musiclink/bridge/cover.img       ← 播放器给的封面（原始 JPEG）
config/musiclink/covers/<hash>.img      ← 联网补下的封面缓存
```

## 功能

- **游戏内音乐面板**（默认 `M`）：**半透明玻璃面板**（游戏画面透过面板可见，按钮也是半透明的）、**真实专辑封面**、曲名（过长自动滚动）、歌手 / 专辑 / 音源、可拖动进度条、上一首 / 播放暂停 / 下一首、音量与静音、音源切换、**歌词开关**、HUD 开关。
- **快捷键可自定义**：面板、HUD、歌词开关、播放暂停、上一首、下一首共 6 个动作，全部在
  **选项 → 控制 → 按键绑定 → MusicLink** 分类里改键或清空，跟着原版的按键存档走。
- **正在播放 HUD**（默认 `H`）：两种样式，都只显示 **歌名 + 歌手 + 当前歌词**。
  - 角落卡片：歌词按"已播放 / 未播放"双色显示，唱到哪亮到哪，长句自动折两行；**防遮挡**（画在最后一层、自动避开快捷栏/药水图标/聊天）且**自适应窗口**（宽高随 GUI 尺寸缩放、不越界）。
  - 透明条（`hud.corner = "ABOVE_HOTBAR"`）：**完全透明无背景**，只靠文字阴影，贴在**快捷栏正上方居中**显示当前曲目（开歌词时上面再叠一行歌词）。
- **歌词可随时开关**：面板右上角「歌词:开/关」按钮、`/musiclink lyrics on|off`、或配置文件 `lyrics.enabled`，三处同步，立即生效（不需要重启）。
- **歌词自动匹配**：按曲名 + 歌手 + 时长去 QQ音乐（失败再退到网易云）找 LRC，带时间轴、本地缓存，同一首歌第二次播放立即出词。
- **专辑封面**：优先用播放器通过 Windows 媒体控制提供的封面（QQ音乐、Spotify、浏览器都行）；播放器不给封面的，再按曲名 + 歌手 + 时长联网补一张，本地缓存，取不到就退回手绘唱片。
- **`/musiclink` 命令**：播放、暂停、切歌、跳转、音量、音源、HUD、歌词状态，全部支持 Tab 补全，控制台里也能用（单人游戏）。
- **多播放器**：同时开着几个播放器时会把它们全部列出来（面板的音源按钮显示 `QQ音乐`、`Spotify`、`网易云音乐` 这样的名字，`/musiclink status` 也会列出）；默认"自动"跟随正在播放的那个，也可以固定控制某一个。固定后**播放/暂停、切歌、进度条、封面、歌词**全都跟着这个播放器走，其他播放器完全不受影响。
- **纯客户端模组**：只装在客户端，进任何服务器都不会被踢；服务器不需要安装。
- **零前置依赖**：不需要 JNA、不需要 Cloth Config，安装包只有 Fabric API + 本模组。

## 使用

### 按键绑定（全部可自定义）

所有快捷键都注册成原版按键，改法和原版一模一样：**选项 → 控制 → 按键绑定**，列表最下面有一个
**MusicLink** 分类。点一下动作名右边的键位就能重新绑定（按 `Esc` 取消），`Reset` 恢复默认，
想空出键位就绑定到 `Esc` 前后的任意键、或者直接留着 `Not Bound`。

![按键绑定](docs/keybinds.png)

| 动作 | 默认键 | 说明 |
| --- | --- | --- |
| 打开音乐面板 | `M` | 再按一次或 `Esc` 关闭 |
| 开关正在播放 HUD | `H` | 卡片 / 透明条整体显示或隐藏，写入配置 |
| 开关歌词 | 未绑定 | 和面板里的「歌词」按钮、`/musiclink lyrics` 等价 |
| 播放 / 暂停 | 未绑定 | 直接控制当前播放器 |
| 上一首 | 未绑定 | |
| 下一首 | 未绑定 | |

只有面板和 HUD 占了默认键，其余四个默认空着，避免和别的模组抢键；需要时自己绑一个就行。
绑定时原版会提示冲突（比如绑到已经用过的键），和普通按键的冲突提示完全一样。
按键按压后游戏里会用动作栏文字回一句（`已发送：播放/暂停`），不会打扰聊天框。

### 面板（`M`）

| 控件 | 作用 |
| --- | --- |
| 面板背景 | 半透明深色玻璃（`panel.opacity` 默认 0.55，`0.15` – `1.0` 可调）；按钮 / 进度条 / 封面都是叠加在背景上的半透明层 |
| 封面 / 曲名 / 歌手 / 专辑 | 有封面时显示专辑图，没有则显示手绘唱片；曲名过长自动滚动 |
| 进度条 | 点击或拖动跳转；松手时才真正跳转，拖动过程中只预览 |
| ◀◀ / ▶ / ▶▶ | 上一首 / 播放暂停 / 下一首 |
| 音量 - / 静音 / 音量 + | 系统音量每次 ±`volumeStep`%（默认 1%，由桥接脚本直接调音频接口，不再按音量键） |
| 音源：自动 | 显示当前播放器名字（如「音源：QQ音乐」），点击在「自动 → 各播放器 → 自动」之间循环；悬停有完整提示。只有一个播放器时按钮为灰色，但固定了播放器后仍可点回「自动」 |
| 歌词:开 / 歌词:关 | 面板右上角，切换 HUD 是否显示歌词（立即生效） |
| HUD：开 / 关 | 开关悬浮卡片，写入配置 |
| 完成 / `Esc` | 关闭面板（游戏不会因此暂停） |

### 多个播放器

同时开着 QQ音乐、网易云音乐、Spotify、浏览器里的音乐……都可以，只要这个播放器向 Windows 的媒体控制（SMTC）报告会话：

- **自动（默认）**：跟随正在播放的那个会话；没有在播的就选暂停的那个。
- **固定某一个**：在面板里点「音源」按钮逐一切换，或输入 `/musiclink source QQMusic`、`/musiclink source 网易云`、`/musiclink source edge`（按程序名或友好名称模糊匹配，不分大小写）。
- 固定后，**面板 / HUD 显示的歌名、封面、歌词，以及播放暂停 / 上一首 / 下一首 / 进度条**都会作用在这个播放器上，其他播放器不会被误操作。选择会写进 `media.targetApp`，下次启动仍记得；点回「自动」或 `/musiclink source auto` 恢复跟随。
- 同一个程序开了多个会话（比如浏览器开了两个正在放视频的窗口）：优先选正在播放的那个；固定之后如果那个播放器退出了，会自动退回到其它会话，不会卡死。
- 某个播放器卡住不应答时，桥接脚本最多等 1.5 秒就跳过它，不会拖住其它播放器的刷新。

![多个播放器：QQ音乐和 Edge 同时开着，面板固定到 Microsoft Edge 时的样子](docs/multi-player.png)

上图：QQ音乐和 Edge 同时在播放，点击「音源」按钮切到 **Microsoft Edge**——歌名、进度条和"音源"行（`Microsoft Edge · 2`）都跟着换成了 Edge 的会话。

> 怎么判断一个播放器支不支持？按一下键盘上的播放/暂停媒体键，Windows 弹出的那个控制条里能看到歌名的播放器都支持。不支持的（太老的 foobar2000 等）仍然能通过媒体键兜底控制播放/暂停/切歌，但拿不到歌名、封面和进度。

### HUD（`H`）

![正在播放 HUD](docs/hud.png)

卡片只有三行：歌名、歌手、当前歌词。歌词按进度分成两段——**已经唱过的字是白的，还没唱到的是灰的**；
一句太长时自动折成两行。

**透明条样式**（`hud.corner = "ABOVE_HOTBAR"`）：没有背景、没有边框，只有带阴影的白字，居中贴在快捷栏上方：

```
        Now I feel you even when you're not there     ← 歌词（可关）
              Cheerleader  ·  Porter Robinson        ← 当前曲目
   [ 1 ] [ 2 ] [ 3 ] [ 4 ] [ 5 ] [ 6 ] [ 7 ] [ 8 ] [ 9 ]   ← 原版快捷栏
```

适合只想瞄一眼歌名、又不想让卡片挡视野的情况；开歌词时上面会多一行卡拉 OK 双色歌词，关歌词就只剩曲目那一行。
透明条会**整体抬到血条 / 饥饿条 / 护甲条、手持物品名称和动作栏之上**（底边距屏幕底部 72 px），
既不会压血量，也不会挡住切物品时跳出来的物品名；"底部两角"同样避开血条那一整条。
如果觉得还是偏低或偏高，用 `hud.offsetY` 微调（负数是往上）。

**防遮挡**：

- 卡片画在原版 HUD 的最后一层（`SUBTITLES` 之后），不会再被快捷栏、聊天、状态图标盖住；
- `hud.corner = "AUTO"`（默认）会自动挑一个没被占用的角：底部两角会主动避开快捷栏，左上角避开聊天栏，右上角在有药水效果图标时让位给左上角；
- 按 `F1`（隐藏 HUD）或 `F3`（调试屏）时整张卡片自动收起，不跟原版信息打架；
- 面板里 / `/musiclink hud corner` 可以循环切换 `AUTO → 左上 → 右上 → 右下 → 左下 → 快捷栏上方 → AUTO`，`hud.avoidOverlap = false` 则强制使用指定角。

**自适应窗口**：宽高每帧按当前 GUI 尺寸算——宽度跟着歌名/歌手伸缩（150–300），上限不超过屏幕可用宽度，
位置会被夹在屏幕内；GUI 特别矮（<190）时自动去掉歌词行，只留歌名和歌手，不会顶出屏幕。
改 GUI 缩放、改窗口大小都会立即生效。

歌词在换歌时自动联网查找（QQ音乐 → 网易云），结果缓存在 `config/musiclink/lyrics/`，断网时能重播缓存过的歌。
找不到歌词、纯音乐、加载中都会在第三行给出提示。不想看歌词时按面板右上角的「歌词:关」或敲 `/musiclink lyrics off`，
卡片会缩成只有歌名 + 歌手（透明条则只剩曲目一行）。

其余配置：`hud.opacity` 调背景不透明度，`hud.margin` 调边距。打开任意界面（背包、聊天）时 HUD 会暂时隐藏。

### 命令

```
/musiclink                     查看播放状态、媒体接口和歌词状态
/musiclink panel               打开音乐面板
/musiclink play|pause|toggle   播放 / 暂停 / 切换
/musiclink next|prev           下一首 / 上一首
/musiclink seek <秒>           跳到指定位置（取决于播放器是否支持）
/musiclink vol up|down|mute    音量 + / - / 静音
/musiclink source auto         跟随正在播放的音源
/musiclink source QQMusic      固定控制某个播放器（支持 /musiclink source 网易云、edge 等模糊匹配）
/musiclink hud on|off|corner   开关 HUD / 轮换位置（含"快捷栏上方"透明条）
/musiclink lyrics on|off       开关歌词（不带参数则切换）
```

`/musiclink status` 会额外打印歌词状态，例如 `歌词：39 行（来源 qq）`。

### 配置文件 `config/musiclink.json`

```json
{
  "hud": {
    "enabled": true,
    "corner": "AUTO",
    "avoidOverlap": true,
    "offsetY": 0,
    "opacity": 0.72,
    "margin": 6
  },
  "panel": {
    "opacity": 0.55
  },
  "media": {
    "targetApp": "",
    "pollIntervalMs": 300,
    "volumeStep": 1
  },
  "lyrics": {
    "enabled": true,
    "provider": "auto",
    "offsetMs": 0,
    "timeoutMs": 4000
  },
  "cover": {
    "enabled": true,
    "online": true,
    "provider": "auto",
    "timeoutMs": 4000
  }
}
```

| 字段 | 说明 |
| --- | --- |
| `hud.enabled` | 是否显示悬浮卡片（面板和 `H` 键会同步写回这里） |
| `hud.corner` | `AUTO`（自动挑空位）/ `TOP_LEFT` / `TOP_RIGHT` / `BOTTOM_LEFT` / `BOTTOM_RIGHT` / `ABOVE_HOTBAR`（完全透明、快捷栏上方） |
| `hud.avoidOverlap` | `true` 时避开快捷栏、血条/饥饿条/护甲条、药水图标和聊天区；`false` 则固定用 `hud.corner` |
| `hud.offsetY` | 额外上下微调，单位像素：**负数往上**、正数往下（默认 `0`，范围 ±100） |
| `hud.opacity` | 背景不透明度，0.25 – 1.0 |
| `hud.margin` | 距离屏幕边缘的像素 |
| `panel.opacity` | 音乐面板背景的不透明度，`0.15` – `1.0`：越小越透（默认 `0.55`，0.2 左右接近全透明、1.0 为不透明） |
| `media.targetApp` | 固定控制的程序（如 `QQMusic.exe`），空字符串 = 自动 |
| `media.pollIntervalMs` | 状态刷新间隔，120 – 2000 毫秒，越小越跟手、越费一点 CPU |
| `media.volumeStep` | 点一次音量按钮，系统音量变化几个百分点（默认 1） |
| `lyrics.enabled` | 是否显示歌词行（关掉后卡片只剩歌名 + 歌手）；面板按钮和 `/musiclink lyrics` 会即时改这一项 |
| `lyrics.provider` | `auto`（先 QQ音乐再网易云）/ `qq` / `netease` / `off` |
| `lyrics.offsetMs` | 歌词整体提前/延后，单位毫秒；觉得歌词慢半拍就填 300 |
| `lyrics.timeoutMs` | 单次歌词请求超时，1000 – 15000 毫秒 |
| `cover.enabled` | 是否在面板里显示专辑封面（`false` 就固定显示手绘唱片） |
| `cover.online` | 播放器不给封面时，是否允许联网按曲名 + 歌手补一张 |
| `cover.provider` | `auto`（先 QQ音乐再网易云）/ `qq` / `netease` / `off` |
| `cover.timeoutMs` | 单次封面请求超时，1000 – 15000 毫秒 |

改完保存即可；`hud.*` 和 `lyrics.enabled` 会被面板 / 命令 / `H` 键即时写回文件，其余字段在启动时读取。

## 工作原理

```
Minecraft 客户端（Java 25）
   │
   ├─ MusicPanelScreen / NowPlayingHud / MusicLinkCommand   界面与命令
   │
   ├─ MediaController                                    统一的媒体门面
   │     ├── SmtcBackend（首选）
   │     │     PowerShell 常驻进程 ⇄ Windows WinRT SMTC
   │     │       · 每 300ms 写一次 state.json（全部会话：曲名/歌手/状态/进度/所属程序）
   │     │       · 读取 target 文件得知当前面板显示的播放器（封面随它切换）
   │     │       · 轮询 cmd/*.json 执行播放、暂停、切歌、跳转、音量（命令带上目标程序名）
   │     │       · 父进程（游戏）消失后自动退出，不留孤儿进程
   │     │
   │     └── KeyBackend（兜底）
   │           Java FFM 调 user32!keybd_event 发媒体键 / 音量键
   │
   ├─ LyricsService                                      歌词
   │     ├── 换歌时按「曲名 + 歌手 + 时长」搜索并匹配（模糊打分）
   │     ├── QQ音乐 → 网易云（可配置），解析 LRC 时间轴
   │     └── 内存 + config/musiclink/lyrics/*.lrc 缓存
   │
   └─ 任何支持 SMTC 的播放器（可同时多个）：QQ音乐、网易云音乐、酷狗、酷我、汽水、Spotify、
      Windows Media Player、foobar2000、VLC、PotPlayer、MusicBee、Edge/Chrome/Firefox 网页播放器……
```

几个设计取舍：

- **为什么用 PowerShell 而不是 JNA/WinRT**：SMTC 只暴露给 WinRT，纯 Java 调它要做 COM 激活 + 一堆 `IAsyncOperation` 接口，代码量大且容易随系统更新失效。PowerShell 自带可用的 WinRT 投影，几十行脚本就能稳定拿到全部会话。脚本作为资源打进 jar，首次运行时释放到 `config/musiclink/bridge/`，可以直接打开看、也可以自己改。
- **为什么用文件而不是管道**：Windows 控制台默认用 OEM 代码页，中文歌名走 stdout 很容易变乱码；写成 UTF-8 的 JSON 文件就绕开了编码问题，脚本崩溃也不会把游戏卡住（读到空文件/半截文件会跳过，下一轮再读）。
- **为什么还需要媒体键**：不是所有播放器都实现了 SMTC（部分老版本 Foobar、某些网页播放器）。这时模组自动降级成系统媒体键，虽然拿不到歌名，但播放/暂停/切歌依然有效。
- **音量为什么是"系统音量"**：SMTC 规范里没有音量接口，Windows 也没有"只调某个 App 音量"的公开 API。为了做到"每次正好 1%"，桥接脚本通过 Core Audio（`IAudioEndpointVolume.SetMasterVolumeLevelScalar`）直接设置系统音量，并回读校验；只有在桥接不可用时才退回系统音量键（`VK_VOLUME_*`，固定 2% 一档）。
- **歌词为什么要"打分"**：SMTC 给的歌名常带 `(Explicit)`、`- Remastered` 之类的后缀，搜索结果的顺序也不可靠，所以先把标题/歌手归一化，再按时长差和字符串相似度打分，低于阈值就当没找到——宁可不出词，也不出别的歌的词。

## 从源码构建

需要 JDK 25：

```bash
./gradlew build
# 产物：build/libs/musiclink-1.0.0+26.3.jar
```

可用任务：

| 任务 | 作用 |
| --- | --- |
| `./gradlew build` | 编译并打包 |
| `./gradlew mediaTest` | 无头自测：启动媒体桥、读状态、暂停/播放、再验证媒体键兜底（不需要开游戏） |
| `./gradlew sourceTest` | 无头自测：多播放器层（播放器友好名称、`/musiclink source` 匹配、多会话下谁能成为"当前会话"） |
| `./gradlew lyricsTest` | 无头自测：给当前播放的歌抓歌词，打印前几行并模拟卡拉 OK 进度 |
| `./gradlew coverTest` | 无头自测：给当前播放的歌找专辑封面，打印字节数并校验图片格式 |
| `./gradlew volumeTest` | 无头自测：通过桥接把系统音量加 1% 再减回来，回读校验确实只动了 1%（需要一个媒体会话） |
| `./gradlew multiPlayerTest` | 实机联测（可选）：需要同时有两个在 Windows 媒体控制里可见的播放器，验证固定/自动切换以及命令只落在选中的播放器上 |
| `./gradlew layoutTest` | 无头自测：HUD 的避让/夹取几何（AUTO 选角、避开药水图标、小窗口不越界） |
| `./gradlew runClient` | 启动开发客户端 |
| `./gradlew runClient -PautoOpenPanel` | 启动并自动打开音乐面板（截图用） |
| `./gradlew runClient -PhudPreview` | 在标题界面也画出 HUD（截图 HUD 用，免进存档） |
| `./gradlew runClient -PquickWorld=<存档名>` | 直接进某个单人存档 |

工具链版本见 `gradle.properties`（Loom 1.19.3 / Gradle 9.8.2 / Fabric API 0.165.0+26.3）。

`tools/` 下留了几个开发/排查小工具：

| 文件 | 作用 |
| --- | --- |
| `smtc-probe.ps1` | 打印当前所有媒体会话（JSON） |
| `smtc-cmd.ps1` | 直接给 SMTC 发一条命令（toggle/pause/next/seek:秒） |
| `KeyProbe.java` | 用 FFM 发一个 Windows 虚拟键，验证媒体键注入 |
| `kill-bridges.ps1` | 清理异常退出后残留的桥进程 |

### 自测结果（本机）

```
$ ./gradlew mediaTest
== MusicLink media smoke test ==
[ OK ] SMTC bridge online
session   : QQMusic.exe | ... 
[ OK ] pause via SMTC
[ OK ] resume via SMTC
[ OK ] media key resumes playback
RESULT: PASS

$ ./gradlew lyricsTest
track : Sound Of Rain / LANY (…)
status: READY (provider=qq)
lines : 39 instrumental=false
  [00:00.000] Sound Of Rain - LANY
  ...
t= 15000ms line[2] played=95%  ...
RESULT: PASS

$ ./gradlew coverTest
track: Someday / OneRepublic (188s)
bytes: 22428
magic: FF D8 FF E0  (JPEG)
RESULT: PASS

$ ./gradlew layoutTest
[ OK ] AUTO picks top-left (6, 6)
[ OK ] TOP_RIGHT avoids effect icons (6, 6)
[ OK ] BOTTOM_RIGHT above status bars (221, 138)
[ OK ] BOTTOM_LEFT avoids chat (6, 6)
[ OK ] avoidOverlap=false keeps corner (6, 138)
[ OK ] tiny window clamped (34, 78)
[ OK ] cramped window clamped (4, 4)
[ OK ] fully blocked falls back (6, 6)
[ OK ] strip above status bars (63, 147)
[ OK ] strip above item name/action bar (63, 147)
[ OK ] strip centred above hotbar (63, 147)
RESULT: PASS

$ ./gradlew sourceTest
[ OK ] QQMusic.exe (got QQ音乐)
[ OK ] Spotify packaged id (got Spotify)
[ OK ] NetEase Cloud Music (got 网易云音乐)
[ OK ] Windows Media Player packaged id (got Media Player)
[ OK ] Edge (got Microsoft Edge)
[ OK ] unknown player with a path (got SomePlayer)
[ OK ] matches qq (got true)
[ OK ] auto prefers the playing player (got Edge video)
[ OK ] pinned player is shown even while another plays (got QQ pause)
[ OK ] pinned player with several sessions picks the playing one (got tab two)
[ OK ] pinned player that vanished falls back automatically (got Edge video)
RESULT: PASS  (20/20 checks)

# 实机：QQ音乐 + Edge 本地音频页同时播放
$ ./gradlew multiPlayerTest
[ OK ] two players visible at once — 2 sessions
[ OK ] pause command reached the pinned player (Edge) — Edge=PAUSED
[ OK ] the other player (QQ Music) was left alone — QQMusic=PLAYING
[ OK ] play command reached the pinned player (Edge) — Edge=PLAYING
[ OK ] automatic mode restored — QQ音乐
RESULT: PASS
```

另外用 `runClient` 实机验证过：面板 / HUD 渲染（含歌词双色与折行、卡片不被快捷栏遮挡）、**面板里的真实专辑封面**（QQ音乐播放 OneRepublic《Someday》时抓图确认）、按键绑定页里的 MusicLink 分类、`/musiclink status` 输出、中文/英文语言文件、游戏退出时桥进程正常结束。

## 常见问题

**面板显示"未检测到媒体会话"**
先确认播放器正在播放，并且 Windows 自带的媒体控制条（按键盘媒体键时弹出的那个）能认到它。QQ音乐需要开启"系统媒体控制/完美适配"之类的选项；太老的版本可能完全不支持 SMTC，此时会降级成媒体键模式。

**底部显示"仅媒体键（SMTC 不可用）"**
说明 PowerShell 桥没能启动。打开 `config/musiclink/bridge/bridge.log` 看报错；常见原因是公司电脑用组策略禁用了 PowerShell，或杀软拦截了 `powershell.exe -ExecutionPolicy Bypass`。此时播放/暂停/切歌仍然可用。

**进度条拖了没反应**
`TryChangePlaybackPositionAsync` 只是"请求"，部分播放器（某些版本的 QQ音乐）会返回成功但实际不跳转。Spotify、浏览器一般支持。

**切歌切到了别的软件**
说明同时有多个媒体会话（比如浏览器后台还挂着一个）。在面板里把"音源"从"自动"切到具体程序，或用 `/musiclink source QQMusic`、`/musiclink source 网易云` 固定。固定之后命令、封面和歌词都只跟着这个播放器走。
**面板里的音源按钮显示的是拼音/英文？**
内置了 QQ音乐、网易云音乐、酷狗、酷我、汽水、Spotify、Apple Music、foobar2000、VLC、PotPlayer、MusicBee、Windows Media Player、Edge/Chrome/Firefox 等的友好名称；没收录的播放器会自动去掉路径、`.exe` 和包名后缀显示可读的名字。

**中文显示成方块**
模组界面全部使用游戏内文本；曲名来自播放器，如果播放器返回的元数据编码有问题会显示异常。可以对照 `config/musiclink/bridge/state.json` 确认原始内容。

**第一次按 M 有半秒延迟**
媒体桥（PowerShell 进程）启动需要一点时间，状态从"正在连接 SMTC…"变成"SMTC 已连接"之后就正常了。

**HUD 第三行一直显示"暂无歌词 / 歌词获取失败"**
先看 `/musiclink status` 里的歌词状态：`加载中` 说明还在查；`未找到` 多半是这首是翻唱/live，或者中文名和曲库对不上——可以试 `/musiclink` 面板里换一首，或把 `lyrics.provider` 改成 `netease`。
`获取失败` 一般是网络问题（公司代理、防火墙），首次查询需要能访问 `c.y.qq.com` 或 `music.163.com`。

**歌词比声音快/慢半拍**
在配置里调 `lyrics.offsetMs`：歌词慢半拍就填正数（比如 `300`），快半拍就填负数。改完重启游戏生效。

**HUD 挡视线**
`hud.corner` 换到别的位置、`hud.opacity` 调低，或者直接按 `H` 关掉；只想留歌名/歌手的话把 `lyrics.enabled` 设成 `false`。

## 已知限制

- 仅支持 Windows 10/11；macOS / Linux 上会显示"当前系统不支持"，不会崩游戏。
- 音量是系统音量，不是单个播放器的音量。
- 精确到 1% 的音量由桥接脚本（PowerShell + Core Audio）执行；如果桥接不可用而退回系统音量键，每次会跳动 2%（Windows 音量键固定为 2% 一档）。
- 跳转进度依赖播放器实现，可能无效。
- 封面是否随播放器提供取决于该播放器是否往 SMTC 发布缩略图：QQ音乐、Spotify 会发；部分网页播放器不发，此时按曲名 + 歌手联网补图；播放器发的图或联网图只识别 JPEG/PNG，其他格式会回退到手绘唱片。
- 媒体桥是一个常驻 PowerShell 进程，空闲时约占 30–60 MB 内存、几乎不占 CPU；正常退出游戏会自动结束，异常退出由 `-ParentPid` 看门狗兜底。
- 歌词来自 QQ音乐 / 网易云的公开网页接口，不是官方 API：接口变动、地区限制或反爬都可能导致取不到词，此时只会显示"暂无歌词"，不影响其他功能。整首歌只发送「曲名 + 歌手」做检索，不上传任何本地信息。
- 没有逐字歌词（QQ音乐接口里个别歌曲带 `qrc`，但为了统一只解析标准 LRC），所以是"按行进度均匀推进"的双色效果。
- 封面优先取 Windows 媒体控制里的缩略图；播放器不给缩略图（比如部分网页播放器）时才会联网补图，网易云/QQ音乐公开接口搜不到就只能显示手绘唱片。
- 联网补图只接受 JPEG / PNG：图片站返回 WebP 时会自动改请求头重试，仍拿不到就回退。
- HUD 的避让基于能查到的原版元素：快捷栏、快捷栏高度、药水状态图标、聊天区。Boss 血条、进度条（如挑战进度）和弹窗提示（成就/配方/教学）没有公开的"是否显示"查询接口，短暂重叠时靠"绘制在最后一层"保证不被盖住；如果你常开 Boss 血条，可以把 `hud.corner` 固定成 `BOTTOM_RIGHT` 或 `BOTTOM_LEFT` 上方区域。
- 聊天占用左下角，所以 `AUTO` 不会主动选 `BOTTOM_LEFT`；确实想放那里就设 `hud.avoidOverlap = false`。

## 许可

MIT。
