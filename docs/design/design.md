# Muse 视觉规范与端侧边界（Design）

> 视觉 Tokens 单点真相位于 `:core:designsystem`，通用壳层与组件位于 `:core:ui` 与 `:app`。本文仅约束视觉表现、间距节奏、路由容器、组件状态、动效与文案规范；鉴权、扫描及业务状态机见 `docs/spec.md`。

## 1. 视觉基调与反模式禁令（Anti-Patterns）

- **具象美学特征**：
  1. **暖调低饱和双主题**：浅色“米色简约风”以暖米纸底 `#F5EFE1` 配低饱和棕褐 `#765738`；深色“深夜唱片馆”以黑胶炭棕 `#191714` 配暖金陶土 `#C6A078`（`dynamicColor = false`）。
  2. **去重影大圆角容器**：主容器采用 `16–32.dp` 大圆角、`0.dp` 投影及 `1.dp` 莫奈极细描边，通过明度阶梯而非厚重阴影建立纵深。
  3. **极简几何线条图标**：全站图标统一由 `MuseIcons` 手工 Path 绘制（`24.dp` 基准、圆头圆角收尾），保持统一线宽节奏。
  4. **无波纹物理触感**：全局关闭矩形水波纹（`[ATT-02]`），以 `pressScale` 微缩弹回、色彩切换与轻量触觉反馈替代。
- **Do Not 负面清单**：
  - 严禁“卡片套卡片”多层嵌套、严禁高海拔阴影、弥散发光或高饱和装饰渐变。
  - 严禁使用 `Icons.Default.*` 现成图标或混用 Emoji 替代功能图标；严禁使用高饱和正红或荧光粉作为报错色。
  - 严禁臃肿顶栏、废话引导副标题或未经 `docs/design/prototypes/_active/` 审批（STOP-GATE）直接编写新增页面/核心重构代码。

## 2. 基础视觉 Tokens（Color / Type / Icon）

### 2.1 色彩体系（`Color.kt` / `Theme.kt`）

全量文字与可交互控件前背景对比度须满足 WCAG AA ≥ `4.5:1`（`ColorContrastTest` 守卫）。语义映射：**主色 `primary`** 承担主操作与进行中态，**暖提醒 `tertiary`** 承担强调提示，**危险 `error`** 承担破坏性确认与失败态。

| Token | Light（米色简约风） | Dark（深夜唱片馆） | 用途 |
| :--- | :--- | :--- | :--- |
| `primary` / `onPrimary` | `#765738` / `#FFF9EF` | `#C6A078` / `#24180F` | 主按钮、活跃 Tab、进度条填充 |
| `primaryContainer` / `on` | `#E7D8C2` / `#35281F` | `#5E4D3A` / `#F0E6D8` | 底栏胶囊指示器、选中列表项底色 |
| `secondary` / `secondaryContainer` | `#615448` / `#EEE4D5` | `#D6C5B4` / `#4E4133` | 次要信息、章节/队列胶囊容器 |
| `tertiary` / `tertiaryContainer` | `#93502D` / `#F2D7C4` | `#C9B08E` / `#564530` | 暖陶土/暖金强调标记 |
| `error` / `errorContainer` | `#8A4C4C` / `#F0E4E2` | `#C9A5A2` / `#4A3533` | 莫奈红破坏性确认与异常状态 |
| `background` / `onBackground` | `#F5EFE1` / `#35281F` | `#191714` / `#F3ECE4` | 页面主画布、一级主文字 |
| `surface` / `surfaceVariant` | `#FFF9EF` / `#EEE4D5` | `#201C18` / `#4E463D` | 基础表面与次级分割表面（弱文字取 `onSurfaceVariant`：`#615448` / `#D1C7BA`） |
| `surfaceContainerLowest..Highest` | `#FFFDF9`..`#E7D8C2` | `#141210`..`#3A342E` | 层级阶梯；标准卡片 `surfaceContainer`（`#FAF3E6` / `#26221E`），Sheet `Low`，Dialog `High` |
| `outline` / `outlineVariant` | `#8B7B6A` / `#D1C4B4` | `#9B9186` / `#4E463D` | 描边、`1.dp` 莫奈细边框与分隔线 |
| `scrim` | `#52000000` (32%) | `#80000000` (50%) | 模态弹层遮罩 |

### 2.2 排版字阶（`MuseTypography`）

统一使用系统 `FontFamily.SansSerif`，严禁无差别加粗；**动态时间、时长、计数、百分比与统计数值强制使用等宽数字（`fontFeatureSettings = "tnum"` 或等宽族）防抖动**。

| 语义角色 | 对应 Token | 字号 / 行高 | 字重 / 字距 |
| :--- | :--- | :--- | :--- |
| **H1 页面主标题** | `headlineLarge` / `headlineMedium` | `32/40sp` · `28/36sp` | `SemiBold` / `-0.3..-0.2sp` |
| **H2 分区/弹窗标题** | `titleLarge` / `titleMedium` | `22/28sp` · `17/23sp` | `SemiBold` / `Medium` · `0sp` |
| **Body 正文** | `bodyLarge` / `bodyMedium` | `15/21sp` · `14/20sp` | `Normal` / `0sp` |
| **Caption 辅助与标签** | `bodySmall` / `labelMedium` / `labelSmall` | `13/18sp` · `12/16sp` · `11/16sp` | `Normal` / `Medium` · `0..0.1sp` |
| **Mono 等宽数字** | 数值/时间轴覆盖样式 | 按所属字阶（`11–14sp`） | `tnum` 等宽对齐，禁折行 |

### 2.3 图标规范（`MuseIcons`）

- 唯一来源为 `:core:designsystem` `MuseIcons`，全部以 `24.dp × 24.dp`（`viewport 24f × 24f`）纯矢量线条构建。
- **描边与收尾**：常规功能图标线宽 `1.8f`；悬浮底栏未选 `1.55f`、选中 `2.15f`；统一 `StrokeCap.Round` + `StrokeJoin.Round`。
- **自定义 SVG/Path 约束**：单色描边跟随 `LocalContentColor` / `tint` 着色，禁内置固定渐变或写死亮暗色值。

## 3. 空间节奏与间隔设计（Spacing & Rhythm）

### 3.1 语义化间距标尺（`4.dp` 基准步进，映射 `AppSpacing` / `MuseDimens`）

| 语义 Token | 基准值 | 代码映射 | 唯一适用场景 |
| :--- | :--- | :--- | :--- |
| `space-micro` | `4.dp` | `AppSpacing.xxs` | 图标与配文、主副标题紧凑绑定 |
| `space-inner` | `8–12.dp` | `AppSpacing.xs` / `sm` | 同一组件或列表行内元素间距 |
| `space-card-pad` | `16–20.dp` | `AppSpacing.md` | 容器/卡片内边距（保证横向 ≥ 纵向） |
| `space-group` | `16.dp` | `AppSpacing.md` | 同类平行控件、列表项或网格卡片间距 |
| `space-section` | `28–36.dp` | `AppSpacing.xlg` | 不同功能区块间的强视觉断层 |
| `space-page-x` | `20–24.dp` | `ScreenPaddingH` / `Wide` | 页面左右安全边距（禁内容贴边） |
| `space-tail` | `48–64.dp` | `AppSpacing.xxlg` / `xxxlg` | 滚动列表底部呼吸留白（悬浮底栏页叠加 `140.dp` 避让） |

### 3.2 亲密性与光学对齐约束

- **外大于内不等式**：严格执行 `区块间距 ≥ 2 × 组内间距` 与 `容器内边距 ≥ 内部元素间距`，禁全页均分同一间隔。
- **标题上疏下密**：Section Header 顶部留白须 `≥ 2 ×` 底部留白（如上 `28.dp` / 下 `10.dp`），使标题在视觉上吸附于所属内容块。

### 3.3 去框化与细线策略

- 优先用留白与 `surfaceContainer` 明度层级区分信息归属，严禁“卡片套卡片”。
- 列表内分隔使用 `0.5–1.dp` 低饱和细线（`outlineVariant` 透明度 `6%–10%`），左端对齐正文起点（Inset Divider）；跨大区块使用通栏细线或纯留白。

### 3.4 密度分档

- **舒展档（首页 / 详情 / 设置主列表 / 空态）**：严格执行 3.1 完整标尺与负空间呼吸感。
- **紧凑档（MiniPlayer / 悬浮底栏 / 阅读器控制条 / 歌词校正条）**：视觉间隔下调一档（`4 / 8 / 12.dp`），并以透明外扩点击区守住 ≥ `48.dp` 热区下限。

## 4. 页面与子页面路由地图（Screen Map）

> 仅描述视觉容器拓扑与每页宏观视觉结构；权限校验、通道互斥与数据流转见 `docs/spec.md`。

```text
MuseScaffold（边缘延展画布 + 悬浮胶囊底栏 + 吸附式 MiniPlayer）
├─ home（Tab 水平滑动）— 时段问候头 + 歌单横滑卡组 + 每日推荐/最近添加曲目流
│  ├─ CreatePlaylistDialog（AlertDialog）
│  └─ playlist/{playlistId}（Push 页面）— 顶栏 + 封面摘要头 + 播放/随机双行动钮 + 歌单曲目流
│     ├─ EditPlaylistDialog / DeletePlaylistDialog（AlertDialog）
│     └─ 歌曲溢出菜单（DropdownMenu）
├─ library（Tab 水平滑动）— 单行顶栏(胶囊分段 歌曲/专辑/艺术家 + 48dp 搜索胶囊水平优雅展开) + 合并二级条(歌曲计数 tnum + 排序胶囊) + A-Z 索引流 / 双栏详情面板
│  ├─ MuseSelectionDock（底部多选坞，激活时互斥隐藏悬浮底栏）→ AddToPlaylistDialog（AlertDialog）
│  ├─ SongListSheet（MuseBottomSheet，紧凑屏专辑/艺人曲目单）
│  ├─ MetadataEditDialog / SearchTermsDialog / DeleteSongDialog / StoragePermissionDialog（Dialog）
│  └─ MetadataResultSheet（MuseBottomSheet）
├─ audiobook（Tab 水平滑动，可由设置隐藏）— 书架顶栏 + 2列以上自适应封面网格(导入卡 + 极简莫奈进度条)
│  ├─ ImportChooserSheet / 排序Sheet（MuseBottomSheet） & DeleteBookDialog（MuseAlertDialog）
│  └─ readalong/{bookId}（全屏沉浸 Push，隐藏底栏/MiniPlayer）— 显隐式极简顶栏(目录/排版设置/更多含搜索与书签) + WebView 正文 + 5钮对称底部控制栏(-10s/上章/播停/下章/+10s)
│     ├─ TableOfContents / ReaderSettingsSheet / SearchSheet / AnnotationsSheet / BookmarksSheet / SleepTimerSheet（MuseBottomSheet）
│     └─ AnnotationComposerDialog（MuseAlertDialog） & ReadAlongMoreMenu（DropdownMenu）
├─ settings（Tab 水平滑动）— 精简顶栏(无副标题) + 4分区高聚合卡片(外观、媒体扫描/权限展开卡、听歌/伴读双Tab仪表盘+体检、关于)
│  └─ ThemeSelectionDialog（AlertDialog） & AudioHealthDialog（AlertDialog）
└─ player（底部垂直滑入沉浸页，隐藏底栏/MiniPlayer）— 极简 TopBar(收起 + 双点指示/紧凑歌名 + ··· 更多含定时/抓歌词/校正) + 低饱和氛围光晕与点击切换歌词封面(0.92f 呼吸缩放) / 零干扰沉浸景深歌词 + 5钮对称播控含播放队列
   ├─ player/queue / QueueBottomSheet（MuseBottomSheet）
   ├─ PlayerMoreSheet（MuseBottomSheet，收纳定时关闭/抓歌词/歌词校正）
   ├─ LyricsResultSheet（MuseBottomSheet，含本地 LRC 选择与在线候选）
   └─ SleepTimerDialog（MuseAlertDialog）
```

## 5. 组件体系、布局与状态矩阵（Components & States）

### 5.1 高频组件与容器规格

- **圆角 Tokens（`MuseShapeTokens`）**：`Item = 16.dp`、`Card / Album = 24.dp`、`SectionCard = 28.dp`、`Sheet = top 32.dp`、`Dialog = 32.dp`、`Pill = 999.dp`。
- **标准卡片**：`surfaceContainer` 填充 + `0.dp` 阴影 + `1.dp` 边框（`outlineVariant.copy(alpha = 0.45f)`）+ `Card` 圆角。
- **悬浮导航胶囊**：居中悬浮（左右边距 `28.dp`，距系统导航栏 `12.dp`），高 `56.dp`，`Pill` 形状，`surfaceContainer.copy(alpha = 0.88f)` + `1.dp` 边框（`outlineVariant 40%`），纯图标无文字。
- **MiniPlayer**：贴附底栏上方 `8.dp`，高 `72 / 76 / 80.dp`（随窗口断点），顶/底部内嵌 `3.dp` 逐帧采样进度条；ReadAlong 与音乐模式共用容器壳。
- **列表项（`SongListItem`）**：最小高度 `72.dp`，左封面统一 `52.dp`（`MuseDimens.ArtworkSizeMedium`），中双行文本（空艺术家自动省略分隔点），右端格式胶囊 + `NowPlayingBars`（绑定真实 `isAudioPlaying` 状态，暂停时静止冻结）/ 等宽 `tnum` 时长 + 溢出菜单；统一 `MuseProgressSlider`（`48.dp` 触摸高 + `4.dp` 轨道）、`MuseBottomSheet`（`surfaceContainerLow` + `skipPartiallyExpanded`）、`MuseAlertDialog`（`surfaceContainerHigh`）与 `MuseSelectionDock`（顶行取消/计数/全选 + 底行等宽行动瓦片）。

### 5.2 交互态与边界态矩阵

| 状态 | 背景 / 填充 | 前景 / 描边 / 缩放 |
| :--- | :--- | :--- |
| **Default** | 列表项 `transparent` / 卡片 `surfaceContainer` | 常规前景色；卡片描边 `outlineVariant 45%` |
| **Hover / Focus** | 混入 `primaryContainer 16%`（外接键鼠焦点） | 描边提亮至 `primary 35%` |
| **Pressed** | 维持容器底色，禁全屏灰矩形 Ripple | `pressScale(0.98f)` 微缩 + 触觉点击反馈 |
| **Active / Playing** | 选中项 `primaryContainer 55%`；在播曲目 `primaryContainer 28%` | 图标切换实心加粗 `2.15f`、放大 `1.12f`、主色文字 |
| **Disabled** | 容器底色降至 `38%` 透明或去填充 | 图标与文字透明度 `0.38f`，禁响应点击 |

- **极端边界态**：`Empty`（居中极简图标 + 主副提示总计 ≤ 2 行 + 单一主 CTA）、`Loading`（轻量 `LinearProgressIndicator` 或内联提示，禁全屏阻塞转圈）、`Error`（莫奈红弱提示横幅或“原因 + 动作”引导，禁暴露堆栈）；**截断规则**：曲名/歌手/标题单行 `Ellipsis`，描述最多 2 行，时长/徽章/计数禁换行。

## 6. 交互与动效规范（Interaction & Motion）

- **手势与热区**：全部可点击组件热区须 `≥ 48.dp`（高于 `44.dp` 底线）。曲库长按歌曲进入 `MuseSelectionDock` 多选；阅读器单击切换控制栏、长按文本触发批注或跳转音频；A–Z 索引条与进度条支持连续拖拽并伴随 `HapticUtil.performTick`。
- **120Hz 动效规范（`AnimationSpecs.kt`）**：
  - 标准时长：`micro = 40ms`、`short = 90ms`、`medium1 = 180ms`、`medium2 = 280ms`、`long1 = 320ms`、`long2 = 380ms`、`long3 = 460ms`。
  - 曲线与弹簧：进入使用 `Standard / EmphasizedDecelerate`，退出使用 `Accelerate`（时长短于进入）；按压使用 `pressScale`（`damping = 0.85f, stiffness = 800f`）；曲库搜索胶囊使用 `AnimatedContent` 水平展开/收起；播放页含低饱和双光晕氛围画布与封面呼吸缩放（暂停 `0.92f` / 播放 `1.0f`）；歌词动效（`MotionLyrics`）含 API 31+ 距离阶梯景深模糊（`1/2/3.dp`，拖拽浏览瞬时清零）、活跃行 `-2.dp` 上浮与软边渐变卡拉 OK 逐字扫光。
  - 动效仅指示空间方位（Tab 左右横滑、播放器底部垂滑、阅读器上下抽屉）与状态反馈，禁无意义晃动；通过 `ProvideReduceMotion` / `LocalReduceMotion` 响应系统减弱动效，退化为 `None` / `snap()`。

## 7. 文案与信息密度规范（UX Copywriting）

- **语调与红线**：克制、中性、动词优先；禁感叹号、营销废话与说教口吻。按钮标签 `≤ 4` 字（如「播放 / 随机 / 新建 / 保存 / 删除 / 抓歌词 / 加入歌单」）；Tab 与分组标题 `≤ 4` 字（首页问候除外）；空态主副句总计 `≤ 2` 行；报错严格按「原因 + 动作」撰写（如「网络连接失败，请稍后重试」）。
- **固定术语词表**：统一使用 **首页 / 曲库 / 阅读（或有声书）/ 设置 / 歌曲 / 专辑 / 艺术家 / 歌单 / 同步阅读 / 播放队列 / 定时关闭 / 全盘扫描 / 编辑信息 / 搜索元数据 / 抓歌词 / 加入歌单 / 批注 / 书签 / 校正**，禁在同级界面混用“歌手/艺人/艺术家”或“倒计时/睡眠定时/定时关闭”。

## 8. 端侧适配、阅读器主题与原型映射边界（Platform & Mapping）

### 8.1 窗口适配、Edge-to-Edge 与阅读器色板

- `WindowSize`：`Compact (< 600.dp)` / `Medium (600–839.dp)` / `Expanded (≥ 840.dp)`。`PlayerScreen`、`LibraryRoute` 与 `SettingsScreen` 在 `Medium/Expanded` 切双栏；自适应封面 `248 / 288 / 352.dp`，MiniPlayer 高 `72 / 76 / 80.dp`。全应用开启 `enableEdgeToEdge()` 与 `SystemBarsEffect`，常规页底部避让 `140.dp`。
- **ReadAlong 阅读器内置主题（`ReadAlongChapterScripts.kt`）**：`PAPER`（`#F4F1EA / #3E3A35 / #D9D0BF / #A6805A`）、`SEPIA`（`#F1E6D0 / #4B4033 / #D9C5A4 / #9B6E42`）、`NIGHT`（`#252321 / #E9E0D3 / #4E4841 / #D8AF78`），支持 5 字体、3 字重与 `SCROLL / PAGED`。

### 8.2 HTML 双轨原型边界与审批自检

- **端侧渲染限制**：HTML 原型严禁使用目标端 Compose 不还原或高开销特性（禁 `backdrop-filter: blur()` 重高斯毛玻璃、多层弥散阴影、外链 Web 字体、复杂 `clip-path` 与纯 CSS Ripple）。
- **原型要求**：输出至 `docs/design/prototypes/_active/YYYYMMDD_<模块>_v<N>.html`，单文件内联 CSS/JS/SVG/Mock，角落内置 `Normal / Empty / Loading / Error / Long-Text` 切换条。提交审批前须确认：①无卡片套娃与粗边框 ②标题上疏下密且列表留有 `space-tail` ③`MuseIcons`/圆角/字阶严格对齐 ④文案未超红线 ⑤CSS 特性可在 Compose 无损还原。
- **裂变预案**：本文件达 `300` 行上限时禁追加，须按职责裂变为 `docs/design/01_foundations.md`、`02_screens.md`、`03_components.md`、`04_motion_copy.md` 并建立三列 `docs/design/INDEX.md`，提请同步 `AGENTS.md` 路由表。
