# Muse

[![Android CI](https://github.com/ninrry/muse/actions/workflows/ci.yml/badge.svg)](https://github.com/ninrry/muse/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/ninrry/muse?label=Release)](https://github.com/ninrry/muse/releases/latest)
[![License](https://img.shields.io/github/license/ninrry/muse)](LICENSE)
![Android](https://img.shields.io/badge/Android-9.0%2B%20(API%2028)-3DDC84?logo=android&logoColor=white)

一款面向本地媒体库的 Android 应用：既是音乐播放器，也是一套支持音频与文字同步的有声书阅读器。

Muse 使用 Jetpack Compose 构建界面，以 Media3 驱动后台播放，并通过 ReadAlong 将 EPUB、章节音频和对齐时间轴组织在同一个阅读体验中。

## 最新版本

| 版本 | 日期 | 下载 |
| --- | --- | --- |
| v1.6.0 | 2026-12-08 | [arm64 真机版](https://github.com/ninrry/muse/releases/download/v1.6.0/Muse_v1.6.0_arm64.apk) · [通用全架构版](https://github.com/ninrry/muse/releases/download/v1.6.0/Muse_v1.6.0_universal.apk) |
| v1.5.1 | 2026-12-08 | [arm64 真机版](https://github.com/ninrry/muse/releases/download/v1.5.1/Muse_v1.5.1_arm64.apk) · [通用全架构版](https://github.com/ninrry/muse/releases/download/v1.5.1/Muse_v1.5.1_universal.apk) |
| v1.5.0 | 2026-12-08 | [arm64 真机版](https://github.com/ninrry/muse/releases/download/v1.5.0/Muse_v1.5.0_arm64.apk) · [通用全架构版](https://github.com/ninrry/muse/releases/download/v1.5.0/Muse_v1.5.0_universal.apk) |
| v1.4.2 | 2026-08-25 | [arm64 真机版](https://github.com/ninrry/muse/releases/download/v1.4.2/Muse_v1.4.2_arm64.apk) |

## 功能概览

### 本地音乐

- 扫描设备中的音频文件，并按歌曲、专辑和艺术家整理
- 搜索、排序、批量选择和歌单管理
- 首页每日推荐与最近播放
- 自动读取本地标签和专辑封面
- 编辑标题、艺术家、专辑、年份、流派及封面
- 网络搜索抓取元数据，将元数据写回音频源文件
- 检测损坏、缺失或不可写的音频文件

### 播放与歌词

- 基于 AndroidX Media3 的后台播放
- 支持系统媒体控件、通知栏和锁屏控制
- 播放队列、随机播放、单曲循环与列表循环
- 自定义时长、快捷预设和“播完本首”睡眠定时
- 从 QQ 音乐、网易云音乐、LRCLIB、酷狗音乐和酷我音乐搜索歌词（含 lyrics.ovh 兜底）
- 自动匹配歌曲目录及常用歌词目录中的本地 LRC，并在歌名、歌手一致时优先使用
- 支持从歌词操作面板手动选择 `.lrc` 文件，文件选择器会直接过滤其他格式
- 支持普通 LRC、逐字歌词与卡拉 OK 填色，并为无逐字时间戳的行级歌词提供声学包络与语言韵律逐字修饰（可在播放器「更多」面板随时开关）
- 手动调整歌词时间偏移，点击歌词跳转播放
- 批量抓取曲库歌词

### ReadAlong 同步阅读

- 导入 `.readalong.zip` 同步书包
- 组合 EPUB 正文、章节音频和文字对齐时间轴
- 播放时同步高亮当前文字，并支持智能防抢滚自动跟随与一键「回到朗读位置」
- 支持章节切换、前后十秒、倍速播放和断点续听
- 提供目录、全文搜索、书签、可跳转批注和阅读进度统计
- 支持滚动/分页阅读模式与边缘羽化沉浸阅读
- 默认跟随全软件深浅色主题，也支持手动切换米纸、暖棕、深夜主题及字体、字重、字号、行距、段距
- 没有配套音频的章节仍可作为普通电子书阅读

## 支持的音频格式

| 格式 | 播放 | 标签读写 | 内嵌封面 |
| :--- | :---: | :---: | :---: |
| MP3 | ✓ | ✓ | ✓ |
| FLAC | ✓ | ✓ | ✓ |
| OGG / Opus | ✓ | ✓ | ✓ |
| M4A / M4B / ALAC | ✓ | ✓ | ✓ |
| WAV / AIFF | ✓ | ✓ | — |
| AAC / APE / DSD (DSF/DFF) / WMA | ✓ | △ | — |

实际播放能力还会受到设备系统解码器支持情况的影响；标有 `△` 的格式优先用于扫描与播放，标签写回能力取决于具体封装与底层标签库支持情况。修改文件标签前，建议保留重要音频的备份。

## 系统与权限

- Android 9.0（API 28）及以上
- 扫描音乐需要音频媒体读取权限
- Android 13 及以上需要通知权限，才能完整显示播放通知
- 将元数据写回共享存储中的源文件时，Android 11 及以上可能需要“管理所有文件”权限
- 在线搜索歌词和元数据需要网络连接

应用可以在未授予文件写入权限时正常扫描和播放音乐；只有修改源文件时才需要额外权限。

## 技术栈

| 领域 | 方案 |
| --- | --- |
| 语言 | Kotlin 2.3.21 |
| UI | Jetpack Compose + Material 3 |
| 播放 | AndroidX Media3 1.10.1 / ExoPlayer |
| 数据 | Room 2.8.4（Schema v14） |
| 依赖注入 | Hilt 2.58 |
| 异步 | Kotlin Coroutines 1.11.0 + Flow |
| 图片 | Coil 2.7.0 |
| 网络 | OkHttp 4.12.0 |
| 后台任务 | WorkManager 2.11.2 |
| 构建 | Gradle 9.4.1 + AGP 8.13.2 + KSP 2.3.9 |

## 项目结构

```text
Muse
├── app                    # 应用入口、导航、权限和任务调度
├── build-logic            # Android 与代码质量约定插件
├── core
│   ├── common             # 通用基础能力
│   ├── data               # 仓库实现、扫描、标签和 ReadAlong 导入
│   ├── database           # Room 数据库
│   ├── designsystem       # 主题、排版和尺寸
│   ├── domain             # 业务接口与用例
│   ├── media              # 音乐及 ReadAlong 播放服务
│   ├── model              # 领域模型
│   ├── network            # 歌词和元数据网络源
│   └── ui                 # 跨功能复用的 Compose 组件
└── feature
    ├── home               # 首页和歌单
    ├── library            # 曲库、搜索和元数据编辑
    ├── audiobook          # ReadAlong 书架与阅读器
    ├── player             # 播放器、歌词、队列和睡眠定时
    └── settings           # 权限、扫描、外观和媒体诊断
```

模块之间通过领域接口协作，播放、扫描、数据库和界面状态彼此分离，便于单独测试和维护。

## 本地构建

### 环境要求

- JDK 17
- Android SDK 36
- Gradle 9.4.1

仓库中的 Wrapper 分发地址可能依赖原维护环境。若 Wrapper 在你的机器上不可用，请安装 Gradle 9.4.1，并直接使用下面的 `gradle` 命令。

### Debug APK

```bash
gradle :app:assembleDebug
```

构建产物位于：

```text
app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
app/build/outputs/apk/debug/app-x86_64-debug.apk
```

### Release APK

在项目根目录创建不会被 Git 跟踪的 `keystore.properties`：

```properties
keystorePath=D:/keys/muse.jks
keystorePwd=your_store_password
keyAliasName=your_key_alias
keyPwd=your_key_password
```

然后执行：

```bash
gradle :app:assembleRelease
```

签名后的产物位于：

```text
app/build/outputs/apk/release/app-arm64-v8a-release.apk
app/build/outputs/apk/release/app-x86_64-release.apk
app/build/outputs/apk/release/app-universal-release.apk
```

请勿将签名文件、密码或 `keystore.properties` 提交到版本库。

## 常用检查

```bash
# 单元测试
gradle testDebugUnitTest

# Android Lint
gradle lintDebug

# Kotlin 格式检查
gradle ktlintCheck

# 静态分析
gradle detekt
```

需要运行 Compose 或数据库设备测试时，请连接模拟器或实体设备：

```bash
gradle connectedDebugAndroidTest
```

## 开发文档

- [CHANGELOG.md](CHANGELOG.md)：完整版本更新日志
- [AGENTS.md](AGENTS.md)：协作路由、STOP-GATE 规范与分层验证基线
- [docs/status.md](docs/status.md)：当前项目热快照与近期变更
- [docs/spec.md](docs/spec.md)：模块分层、双通道播放状态机与业务边界
- [docs/design/design.md](docs/design/design.md)：主题 Tokens、动效规范与端侧布局边界
- [docs/attention.md](docs/attention.md)：`[ATT-xx]` 关键设计护栏与失效条件

## 数据说明

- 音乐索引、歌单、播放记录、阅读进度、书签和批注保存在设备本地
- 删除 ReadAlong 书籍时会同时删除其本地副本与阅读进度
- 在线歌词与元数据来自第三方服务，接口可用性可能随服务端变化
- Muse 不附带音乐、有声书或 ReadAlong 内容，相关文件需由用户自行准备

## 版本历史

### v1.5.1（2026-12-08）

- **歌词页真全屏沉浸**：改用 `CompositingStrategy.Offscreen` + `BlendMode.DstIn` 透明边缘羽化，消除歌词上下纯色遮罩导致的三段式背景分区，全屏氛围光晕无断点贯通
- **修复深色模式播控对比度**：显式指定播放页 `Scaffold` `contentColor` 及时间/切歌按钮颜色，修复深色模式下底部时间与上一曲/下一曲图标变黑的问题
- **曲库顶部渐隐与短音频过滤**：曲库列表顶部增加 `24.dp` 平滑虚化过渡消除硬截断；媒体库扫描与加载自动过滤时长低于 2 分钟（`< 120s`）的短音频
- **关于页与有声书导入修复**：关于页版本号改为动态读取安装包真实 `versionName`；有声书导入文件选择器收紧为仅显示 `.zip` 文件

### v1.5.0（2026-12-08）

- **播放页视觉与入口重构**：消除顶栏重复三横线图标，改为「收起 + 双点指示/紧凑歌名 + `···` 更多」极简布局；播放队列移至底部 5 钮对称控制栏；点击专辑封面即可切换歌词，新增低饱和双光晕氛围画布与暂停态 `0.92f` 呼吸缩放
- **零干扰沉浸歌词与景深动效**：隐藏歌词页常驻抓歌词/校正条（统一收纳进 `···` 菜单，无歌词时展示单行引导按钮）；新增 Android 12+（API 31+）距离阶梯景深模糊（手动拖拽浏览时瞬时清晰）、活跃行微浮与软边渐变卡拉 OK 逐字扫光
- **曲库单行顶栏与优雅展开搜索胶囊**：将三段切换（歌曲/专辑/艺术家）与 48dp 搜索胶囊合并为单行，点击搜索胶囊以平滑水平动画展开输入框，同时合并曲目计数（`tnum` 等宽对齐）与排序胶囊为单行二级条
- **全应用信息架构与细节打磨**：修复音乐暂停时列表音波仍跳动的问题；修复多选操作坞与悬浮底栏重叠、歌手为空时孤立分隔点及侧边 A–Z 索引条遮挡；ReadAlong 阅读器顶栏与底栏精简为 3 钮 + 5 钮对称布局；设置页移除冗余副标题并规范引导图标；统一全站「艺术家」术语与 `52.dp` 列表封面尺寸
- **工程与仓库治理**：新增 GitHub Actions CI 自动质量门禁（单元测试、Lint、ktlint、Detekt）与完整 `CHANGELOG.md`

### v1.4.2（2026-08-25）

- **FLAC 流式原生解析**：重构 `FlacMetadataParser` 为基于 `InputStream` 的流式逐块解析器，在 Android 10~15 分区存储下无需全文件权限即可 100% 读取 FLAC 标签与内嵌封面
- **中文无空格连字符与下划线分词**：重构 `splitTitleArtist`，完美支持 `晴天-周杰伦`、`周杰伦-晴天`、`晴天_周杰伦` 等无空格/下划线歌名，彻底消除“歌名与歌手连在一起”的显示异常
- **知名艺术家词库智能消歧**：内置流行歌手词库（`KNOWN_ARTISTS`），在标签缺失歌手时准确区分歌名与歌手，彻底杜绝翻转
- **曲库缓存自愈机制（Self-Healing Cache）**：全盘扫描时自动检测并强制重读无封面或标题合并的旧缓存项，自动修复历史曲目
- **TagEditor 双通道解析**：深度融合 `ContentResolver` 流式解析与 `MediaMetadataRetriever(context, uri)`，大幅提高封面提取成功率

### v1.4.1（2026-08-25）

- **纯 Kotlin FLAC 解析与写入器**：新增 `FlacMetadataParser`，彻底摆脱 Android 缺少 Java AWT/ImageIO 导致的 FLAC 封面与标签解析失败
- **修复 FLAC 歌名与歌手颠倒**：彻底修复 Android 媒体扫描器索引不全及特定格式歌曲文件名回退时歌手与歌名反转的问题
- **全能封面自动探测**：音频无内嵌封面时自动按优先级探测所在文件夹同级 `cover.jpg`、`folder.jpg`、`front.jpg`、`albumart.jpg` 及同名封面
- **老旧 MP3 中文标签乱码自动修复**：引入 `fixMojibake` 算法，自动识别并恢复 Latin-1 误解码的 GBK/GB18030 中文 ID3 标签
- **连字符乐队名保护**：重构连字符分词匹配，完整保护 `T-ara`、`AC-DC`、`Jay-Z` 等含连字符的艺术家名称
- **扫描保护机制**：无内嵌图片时保留已有的媒体库封面 URI，杜绝二次扫描封面被清空

### v1.4.0（2026-08-25）

- 设置界面全新重构：提供 4 大高聚合卡片分区、3 态主题选择弹窗（跟随系统/浅色/深色）、双 Tab 听歌与伴读时长仪表盘及音频格式胶囊标签流
- 深度优化元数据写入与扫描持久化：增加 Room 数据库实体与物理文件修改时间/大小同步，避免二次扫描覆盖已编辑标签
- 扩展音频格式与解码兼容性：新增 AAC (ADTS)、APE (Monkey's Audio)、AIFF、DSD (DSF/DFF)、WMA 格式识别与标签解析
- 完善 MP4/M4A/M4B 原子标签写入器（兼容 `moov -> udta -> meta` 与 `moov -> meta` 两种 ilst 结构）
- 修复多音字/文字编码导致部分字形异常的问题，强化在线元数据抓取严格匹配与防封面串联

### v1.3.0（2026-07-30）

- 修复有声书统计始终为零，统一阅读、播放使用时长的记录和聚合
- 本地歌词生命周期调整为“同名 LRC 优先、无本地文件再联网”，并新增手动匹配 `.lrc` 文件
- 修复逐字歌词按整段平均速度填色的问题，优先使用每个字自身的时间戳
- 修复有声书继续阅读后首次播放不自动跟随文本的问题
- 修复元数据写入后曲库、播放队列和当前播放项不立即刷新的问题
- 修复部分元数据源封面缺失、初始默认封面串入其他歌曲及封面缓存非原子写入的问题
- 完成 Android Lint、ktlint、Detekt 和单元测试清理，移除显式 GC、吞异常及无效代码
- 增加隐私备份规则，并提供 arm64-v8a、x86_64 两种独立签名安装包

### v1.2.0（2026-07-30）

- 新增歌单封面持久化私有存储，解决清理后台后封面丢失问题
- 新增歌单封面智能比例裁切（竖屏取顶部，横屏按中轴切两侧）与 100% 满铺全图防护
- 优化歌单封面画质，解除 128px 采样限制，启用无损 100% PNG 编码
- 重构曲库侧边 A-Z 快速检索栏：Medium/SemiBold 优雅字重与全线纵向高度拉伸防遮挡
- 极简有声书书架卡片：移除繁琐章节文字描述，仅留存极简 LinearProgressIndicator 莫奈进度条
- 优化设置界面排版：全盘扫描媒体库位置调整至权限检测正下方
- 全量标准化设置与曲库界面卡片的 1.dp 莫奈极细边框与 surfaceContainer 统一调调

### v1.1.0（2026-07-30）

- 新增本地 LRC 自动搜索，歌名与歌手匹配时优先于缓存和在线歌词
- 新增标准 LRC、增强型 LRC 和逐字时间轴的统一卡拉 OK 动效
- 优化元数据清洗、歌手匹配、专辑排序与封面一致性校验
- 优化曲库排序栏的沉浸式背景表现
- 优化曲库搜索、拼音排序、歌词时间轴、封面下载和本地歌词扫描性能

### v1.0.0（2026-07-24）

- 首个正式发布版本
- 提供本地音乐播放、歌词、元数据编辑与 ReadAlong 同步阅读

## 许可证

Muse 使用 [MIT License](LICENSE) 开源。
