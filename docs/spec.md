# Muse 技术规格与业务边界（Spec）

> 代码符号、模块调用链与完整文件清单以 `.codegraph/`（`codegraph_explore`）为唯一事实来源；本文档只定义架构分层、状态机与业务契约。

## 1. 架构分层与模块边界

Muse 为 15 模块四层依赖架构（版本 `1.4.2` / `versionCode = 7`，`minSdk = 28`，`compileSdk / targetSdk = 36`）：

| 层级 | 模块 | 职责边界 |
| :--- | :--- | :--- |
| **Pure JVM** | `:core:common`, `:core:model`, `:core:domain` | 通用日志/结果封装、领域模型与状态算法、Repository/Controller 接口与用例；严禁依赖 Android 框架 |
| **Android Core** | `:core:database`, `:core:data`, `:core:network`, `:core:media`, `:core:designsystem`, `:core:ui` | Room 持久化、媒体扫描/标签编辑/ReadAlong 解析、多源网络抓取、Media3 播放服务、视觉 Tokens 与通用组件 |
| **Feature** | `:feature:home`, `:feature:library`, `:feature:audiobook`, `:feature:player`, `:feature:settings` | 首页与歌单、曲库与元数据编辑、ReadAlong 书架与阅读器、音乐播放器、权限与诊断设置 |
| **App 壳层** | `:app` | Hilt 依赖装配、导航宿主、权限协调、系统状态栏与 `WorkManager` 后台调度 |

## 2. 导航与权限边界

### 2.1 路由与壳层行为

- **顶层 Tab**：`home`、`library`、`audiobook`、`settings`；其中 `audiobook` 受 `NavigationPreferenceManager` 显隐控制，关闭且当前位于 `audiobook` 时自动切回 `settings`。
- **二级路由**：`player`（含队列子路由 `player/queue`）、`readalong/{bookId}`、`playlist/{playlistId}`。
- **沉浸规则**：进入 `player*` 或 `readalong/*` 时，隐藏底部悬浮导航与 MiniPlayer，并将底部内容避让设为 `0.dp`（常规页为 `140.dp`）。

### 2.2 权限边界

| 权限 | 触发条件与降级策略 |
| :--- | :--- |
| 音频读取 | API 33+ 请求 `READ_MEDIA_AUDIO`，API 28–32 请求 `READ_EXTERNAL_STORAGE`；已授权后自动触发曲库加载 |
| 通知权限 | API 33+ 的 `POST_NOTIFICATIONS` 延迟至首次实际播放时按 Activity 会话请求一次（见 `[ATT-01]`） |
| 写入共享存储 | 写回曲库标签/封面需 Android 11+ `MANAGE_EXTERNAL_STORAGE`；未授权时只读扫描与播放正常可用 |
| 在线网络 | `INTERNET` 用于在线歌词与元数据搜索；离线状态不影响本地媒体与缓存消费 |

## 3. 双通道音频播放与互斥状态机

### 3.1 通道互斥与 MiniPlayer 优先级

`ActiveAudioCoordinator` 维护 `activeChannel` 与 `lastActiveChannel`（`NONE | MUSIC | READ_ALONG`）：

1. 任一通道开始播放（`onChannelPlayRequested`）立即暂停另一通道，并刷新两项状态。
2. 暂停（`onChannelPaused`）仅清空 `activeChannel`，保留 `lastActiveChannel` 以维持当前控制面入口。
3. 停止/销毁（`onChannelStopped`）同时清理匹配通道的 `activeChannel` 与 `lastActiveChannel`。
4. `SleepTimer` 到期触发 `pauseAll()`，统一暂停双通道。
5. `MuseScaffold` MiniPlayer 裁决优先级：**正在播 ReadAlong > 正在播音乐 > 最近活跃为 ReadAlong > 有音乐队列 > 有 ReadAlong 会话**。

### 3.2 音乐播放服务（`MusicService` + `PlayerState`）

- Media3 `ExoPlayer` + `MediaSessionService`（`stopWithTask = false`，通知 ID `1001`；见 `[ATT-01]`、`[ATT-05]`、`[ATT-06]`）。
- `PlayerState` 缓冲未附加服务前的 `pendingOperations`，附加后回放；支持队列、随机、列表/单曲循环、预设/自定义时长与“播完本首”睡眠定时，以及 `SharedPreferences` 会话恢复。
- 有声单轨（`MediaClassifier` 判定 `.ogg` / `.oga` / `.m4b`）在销毁或播放期间保存断点，距结尾 ≤ `10_000ms` 归零，> `5_000ms` 记录续播位。

### 3.3 ReadAlong 语音服务（`ReadAlongPlaybackService` + `ReadAlongPlaybackEngine`）

- 独立 `MediaSessionService`（通知 ID `4108`，与音乐通道隔离见 `[ATT-06]`），配置 `AUDIO_CONTENT_TYPE_SPEECH` 与 `WAKE_MODE_LOCAL`。
- 播放期按 `80ms` 节拍发布播放位置，通过 `readAlongActiveUnitIndex` 对齐单元时间轴（允许零长度或同起点边界，间隙保留上一有效单元，首单元前返回 `-1`）。

### 3.4 使用时长聚合

- `MonotonicUsageTracker` 与 `BatchedUsageTracker` 统计有效收听/阅读增量，按日聚合写入 `media_usage_daily`（区分 `MUSIC` 与 `AUDIOBOOK`）。

## 4. 曲库扫描、元数据清洗与标签写入

### 4.1 音频格式边界

- `AudioFileSupport.supportedAudioExtensions` 允许 16 种扩展名：`mp3`、`flac`、`ogg`、`oga`、`opus`、`m4a`、`m4b`、`alac`、`wav`、`aac`、`ape`、`aiff`、`aif`、`dsf`、`dff`、`wma`。
- `isKnownVideo` 显式排除 `video/*` MIME 与 `mp4`、`m4v`、`mkv`、`webm`、`avi`、`mov`、`3gp`、`3g2`、`wmv`、`flv`。

### 4.2 扫描与自愈缓存流水线

`SongRepositoryImpl.scanAll()` 执行以下闭环：

1. 多 URI 依次查询 `MediaStore.Audio.Media`，若因权限被拒且无成功查询则保留现有数据库曲目不清空。
2. 过滤物理文件缺失行，并通过 `ReadAlongMediaOwnershipIndex` 排除 ReadAlong 私有音频的外部源文件（见 `[ATT-07]`）。
3. 物理兜底扫描公共 `Music/` 与 `Downloads/` 目录（按 `safeCanonicalPath` 去重，跳过隐藏目录，防符号链接死循环）。
4. 自愈缓存与增量更新：对比 `dateModified`（±`2000ms` 容差）、文件路径及封面/合并标题健康度，命中缺陷项强制重读物理文件（见 `[ATT-10]`）；无内嵌图时保留既有 `artworkUri`。
5. 以 `500` 条为批次事务写入 `songs`、重建 `albums` / `artists` 表，并同步从歌单清理已失效 `songId`。

### 4.3 元数据清洗与在线补全

- **本地清洗（`AudioMetadataSanitizer`）**：`fixMojibake` 恢复 GBK/GB18030 乱码 -> 剥离扩展名、清晰度/来源噪声与前导曲目号 -> 保护连字符乐队名（`T-ara`、`AC-DC`、`Jay-Z` 等）-> 结合 `KNOWN_ARTISTS` 词库与版本标记拆分 `歌手 - 歌名` / `歌名 - 歌手`。
- **标签读写与原子替换**：`TagEditor` 按 `原生解析器（FLAC/MP4/OggOpus） -> ContentResolver 流式 FLAC -> Jaudiotagger（依赖 [ATT-03]） -> MediaMetadataRetriever` 降级读取；写入经 `MetadataFileWriter` 与 `AtomicAudioFileWriter` 持路径级 `Mutex` 在临时副本编辑校验后原子替换（见 `[ATT-04]`）。
- **在线元数据（`MetadataFetcher`）**：并行请求 MusicBrainz、网易云、iTunes、Deezer、QQ 音乐（海外源设超时），清洗查询后融合排序；封面经 `ArtworkCacheStorage` 原子落盘并刷新缓存键（见 `[ATT-09]`）。

## 5. 歌词生命周期与时间轴

- **加载优先级（`LyricsStateHolder` + `FetchLyricsUseCase`）**：本地匹配 LRC（同级或 `Lyrics/lyrics/歌词` 目录，优先同名文件，其次按歌名+歌手匹配） > Room 缓存（经 `TextNormalizer` 繁转简） > 内存 LRU > 在线抓取；支持手动选择 `.lrc` 文件导入。
- **在线源链路（`LyricsFetcher`，最大并发信号量 `5`）**：并行 QQ 音乐 + 网易云（含逐字时间戳的结果优先于纯行级结果） -> LRCLIB 精确/搜索 -> 宽松查询 -> 酷狗 -> 酷我 -> lyrics.ovh -> 纯文本兜底。
- **时间偏移与写回**：单曲偏移量持久化于 `lyrics_offset`（支持毫秒步进校准、重置、点击歌词行跳转），并可将校正后 LRC 写回或清除音频内嵌 `LYRICS` 标签。

## 6. ReadAlong 同步阅读系统

- **导入与安全沙箱**：支持 `.readalong.zip` 或完整 ReadAlong 目录导入，受 `ReadAlongArchiveSupport` 硬限额约束（单包 ≤ `500MB`、解压总量 ≤ `1GB`、单条目 ≤ `100MB`、条目 ≤ `20,000`、目录树 ≤ `5,000` 文件 / 深度 `32`），导入时剥离 `<script>`/`<iframe>`/`<object>`/`<embed>`、内联 `on*` 事件与 `javascript:` URI。
- **三态模型**：`ReadAlongSyncStatus` 依可播章节音频与对齐覆盖率判定为 `READY`、`AUDIO_ONLY` 或 `EPUB_ONLY`；全无音频章节仍可作为纯电子书阅读，初始章节优先选择带音频的正文（跳过封面/版权/导航前导页）。
- **WebView 渲染边界**：`ReadAlongChapterView` 通过 `ReadAlongAssetInterceptor` 虚拟 HTTPS 域承载正文（见 `[ATT-08]`），正文加载后一次下发预计算 `ReadAlongTextIndex`，播放 tick 仅更新高亮范围。
- **阅读工具**：支持滚动/分页模式、OPF/NCX/规则回退目录树、单书全文搜索（上限 `200` 命中）、5 色批注（`YELLOW/GREEN/PINK/BLUE/UNDERLINE`，支持 Markdown/JSON 导出）、书签与字符级阅读光标（`readalong_markers`）。

## 7. 持久化与后台任务

- **数据库**：`MuseDatabase`（`muse_player.db`，Room `v14`，`exportSchema = true`），覆盖曲库、专辑、艺术家、歌词及偏移、有声书合集、歌单、ReadAlong（书籍/进度/批注/书签/光标）与 `media_usage_daily` 共 15 张表，完整保留 `MIGRATION_1_2` 至 `MIGRATION_13_14`。
- **偏好持久化**：`ThemeManager` 持久化三态 `ThemeMode`（`SYSTEM / LIGHT / DARK`）并通过 `ComponentCallbacks` 监听系统深浅色配置变化；`NavigationPreferenceManager` 持久化底栏有声书入口显隐。
- **后台调度**：`WorkManager` 禁用默认启动器改由 `MuseApp` 注入 `HiltWorkerFactory`（见 `[ATT-11]`）；`PeriodicWorkScheduler` 调度每日周期扫描 `PeriodicScanWorker`（要求电量与存储非低、首次延迟 `6h`）并清理历史周期封面任务；`BootReceiver` 在开机广播后重建调度。
