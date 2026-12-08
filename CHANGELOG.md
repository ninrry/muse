# Changelog

本文档记录 **Muse** 的所有重要版本变更。格式参考 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)。

## [1.5.1] - 2026-12-08

### Changed
- **歌词页全屏一体沉浸**：移除 `LyricsView` 上下两块不透明背景色渐变遮罩，改为对歌词列表应用 `CompositingStrategy.Offscreen` + `BlendMode.DstIn` 真透明 Alpha 羽化，彻底消除三段式背景分区
- **曲库列表顶部平滑渐隐**：在 `LibraryContent` 顶部增加 `24.dp` 背景羽化遮罩并微调顶部留白，滚动时顶部条目柔和渐隐，告别生硬截断
- **曲库过滤低于 2 分钟短音频**：在 `MediaStoreScanner` 与 `SongRepository`（查询、游标、物理兜底与数据库加载自愈）统一过滤 `< 120_000ms` 音频
- **有声书导入仅显示 ZIP 文件**：`ReadAlongShelfCard` 文件选择器 MIME 过滤收紧为 `application/zip` 与 `application/x-zip-compressed`

### Fixed
- **修复关于页版本号硬编码**：`SettingsScreen` 动态读取 `PackageInfo.versionName` 替代写死的 `1.4.2`
- **修复深色模式播放页时间与切歌图标变黑**：为 `PlayerScreen` 透明 `Scaffold` 显式设置 `contentColor = onBackground`，并为进度时间与上一曲/下一曲图标绑定语义前景色

## [1.5.0] - 2026-12-08

### Added
- **播放页低饱和氛围光晕（`PlayerAmbientBackdrop`）**：播放态缓慢呼吸漂移，暂停态静止，契合「深夜唱片馆 / 米色简约风」美学
- **沉浸歌词景深动效**：Android 12+（API 31+）按行距分层微模糊（`1 / 2 / 3.dp`），用户滑动浏览时瞬时归零清晰；活跃行 `-2.dp` 上浮并启用软边渐变卡拉 OK 逐字扫光
- **曲库紧凑搜索胶囊**：与「歌曲 / 专辑 / 艺术家」分段同排共处单行，点击后通过 `AnimatedContent` 优雅水平展开为全宽搜索框，支持系统返回键收起
- **GitHub Actions CI（`.github/workflows/ci.yml`）**：自动运行 `ktlintCheck`、`detekt`、`testDebugUnitTest` 与 `:app:lintDebug`

### Changed
- **播放页顶栏与播控重构**：移除顶栏重复的三横线图标，改为 `收起 + 双点指示（或歌词态可点击歌名）+ ··· 更多`；定时关闭、抓歌词与歌词校正统一收纳进底部 `···` 面板；播放队列移至底部 5 钮对称播控栏右端；支持点击专辑封面直接切换歌词，暂停态封面呼吸缩放调至 `0.92f`
- **歌词页零干扰沉浸化**：移除常驻顶部「抓歌词」与「校正」胶囊，仅在无歌词空态展示清晰 CTA 按钮
- **曲库二级工具条合并**：左侧显示 `tnum` 等宽歌曲总数，右侧显示排序胶囊，释放纵向空间
- **ReadAlong 阅读器与设置页精简**：阅读器顶栏精简为 3 项（目录 / 排版设置 / 更多含搜索与书签），底部控制栏收束为对称 5 钮（`-10s / 上章 / 播停 / 下章 / +10s`）；设置页移除冗余副标题并统一箭头图标；歌单详情封面统一至 `52.dp`

### Fixed
- **修复暂停态列表音波跳动**：为 `SongListItem` 接入真实 `isAudioPlaying` 状态，音乐暂停时三柱音波指示器立即冻结静止
- **UI 审查 P0/P1 修复**：
  - 修复曲库多选模式底部 `MuseSelectionDock` 与悬浮导航底栏重叠，补充底部导航栏安全区
  - 修复歌手为空时副标题出现孤立 `·` 分隔符的问题
  - 修复曲库多选封面尺寸跳变与侧边 A–Z 索引条垂直遮挡，并中文化索引气泡标签
  - 悬浮底栏增加羽化渐变隔离层，全站时长与计数启用 `tnum` 等宽数字对齐
  - 修复长歌词截断问题（放宽至 4 行并强化拖拽浏览态亮度），全站统一术语「艺术家」

## [1.4.2] - 2026-08-25

### Changed
- 重构 `FlacMetadataParser` 为基于 `InputStream` 的流式逐块解析器，兼容 Android 10~15 分区存储
- 重构 `splitTitleArtist` 支持无空格连字符与下划线分词，内置 `KNOWN_ARTISTS` 消歧词库
- 新增曲库缓存自愈机制与 TagEditor 双通道封面提取

## [1.4.1] - 2026-08-25

### Added
- 纯 Kotlin `FlacMetadataParser` 读写器、本地同级目录封面自动探测、`fixMojibake` 中文 GBK 乱码自动修复与连字符乐队名保护

## [1.4.0] - 2026-08-25

### Changed
- 设置页重构为 4 大高聚合卡片与听歌/伴读双 Tab 仪表盘；扩展 AAC / APE / AIFF / DSD / WMA 识别与 MP4 原子标签写入

## [1.3.0] - 2026-07-30

### Fixed
- 修复有声书时长统计归零、逐字歌词按平均速度填色、继续阅读不自动跟随及元数据写回刷新延迟等问题；新增本地 `.lrc` 手动选择器与隐私备份规则

## [1.2.0] - 2026-07-30

### Added
- 歌单封面无损 PNG 私有持久化与智能比例裁切、重构 A–Z 快速检索栏与极简有声书卡片进度条

## [1.1.0] - 2026-07-30

### Added
- 本地 LRC 自动优先匹配、统一卡拉 OK 逐字动效与曲库拼音排序/搜索性能优化

## [1.0.0] - 2026-07-24

### Added
- 首个正式发布版本：本地音乐播放、多源歌词、元数据编辑与 ReadAlong 同步阅读
