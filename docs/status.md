# Muse 项目状态快照（Status）

> 每次启动优先阅读本文件；旧审计与退役条目归档至 `docs/archive/`。

## 1. 热快照

| 维度 | 当前状态 |
| :--- | :--- |
| **应用版本** | `1.5.1`（`versionCode = 9`） |
| **构建与工具链** | Gradle `9.4.1` / AGP `8.13.2` / Kotlin `2.3.21` / KSP `2.3.9` / Hilt `2.58` / Room `2.8.4` (Schema `v14`) / Media3 `1.10.1` |
| **SDK 基线** | `minSdk = 28` / `compileSdk = 36` / `targetSdk = 36` / JDK `17` |
| **仓库与 CI** | GitHub `https://github.com/ninrry/muse`（`main` 分支，已配置 `.github/workflows/ci.yml` 自动运行单测、Lint、ktlint 与 Detekt） |
| **文档与图谱** | `AGENTS.md`、`docs/spec.md`、`docs/design/design.md`、`docs/attention.md`、`README.md`、`CHANGELOG.md` 已同步；原型已归档至 `docs/design/prototypes/archive/`；`.codegraph/` 已同步 |
| **质量门禁** | `2026-12-08` 全量受影响模块 `testDebugUnitTest`、`:app:lintDebug`、`:app:assembleDebug`、`ktlintCheck`、`detekt` 全部通过（0 warnings / 0 code smells），MuMu 模拟器（Android 15）实机验真通过 |

## 2. 活跃任务

- **当前阶段**：`v1.5.1` 沉浸歌词透明羽化、深色模式播控对比度修复、曲库顶边渐隐、2 分钟短音频过滤、有声书 ZIP 过滤及关于页动态版本号已全部落地并签名发布。
- **后续方向**：按需迭代共享元素转场动画、Release 签名打包自动化及更多 ReadAlong 排版体验打磨。

## 3. 阻塞与已知风险

- **工具链兼容线**：AGP 9 与当前 API 36 / Hilt 兼容线存在冲突，暂锁定 AGP `8.13.2`（见 `[ATT-11]`）。
- **外部依赖**：在线歌词（QQ/网易/LRCLIB/酷狗/酷我/ovh）与元数据（MusicBrainz/网易/iTunes/Deezer/QQ）可用性受第三方接口波动影响。

## 4. 近 5 条变更记录

- `2026-12-08`（v1.5.1）：歌词页改为 `BlendMode.DstIn` 真透明羽化实现无分区全屏沉浸并修复深色模式底部时间/切歌图标变黑；曲库顶部新增 `24.dp` 虚化过渡并过滤 `< 2 分钟` 短音频；有声书导入仅显示 `.zip`；关于页改为动态读取 `PackageInfo.versionName`。
- `2026-12-08`（v1.5.0）：落地审美拔高与全应用 IA 精简（播放页消除重复三横线图标并改为 `⌄`+双点+`···` 极简顶栏、播放队列移入底部 5 钮对称控制栏、封面点击切换歌词 + `0.92f` 呼吸缩放 + 低饱和氛围光晕；歌词页隐藏常驻抓词/校正条实现零干扰沉浸体验、新增 API 31+ 距离阶梯景深模糊与软边渐变卡拉 OK 扫光；曲库顶栏合并为单行分段 + 48dp 水平优雅展开搜索胶囊；阅读器顶栏/底栏 5 钮对称精简；设置页去副标题与箭头规范化；修复暂停态列表音波跳动）；版本号升至 `1.5.0`，新增 CI 与 `CHANGELOG.md` 并完成 GitHub 仓库治理。
- `2026-12-08`：完成全项目 UI 源码审查与 P0/P1 修复（多选操作坞与悬浮底栏互斥隐藏 + 底部导航栏安全区、歌手为空孤立 `·` 修复、多选封面尺寸统一、侧边索引条垂直收束与中文化标签、悬浮底栏羽化渐变隔离、全站时长/计数 `tnum` 等宽对齐、歌词长句 4 行不截断与拖拽浏览提亮、术语「艺术家」统一）。
- `2026-11-24`：按 `design特别说明.md` 重构 `docs/design/design.md` 与 `docs/spec.md`，初始化 `.codegraph/` 与 `AGENTS.md` / `docs/` 核心文档。
- `2026-08-25`（v1.4.2）：FLAC 流式 `InputStream` 原生解析、中文无空格连字符/下划线分词与 `KNOWN_ARTISTS` 消歧、曲库自愈缓存机制。
- `2026-08-25`（v1.4.1）：纯 Kotlin `FlacMetadataParser`、本地同级封面自动探测、老旧 MP3 中文 GBK 乱码恢复（`fixMojibake`）、连字符乐队名保护。
