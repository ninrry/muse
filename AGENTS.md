# AGENTS.md

## 1. 文档按需路由（裂变为目录后先读 `INDEX.md`）

- `docs/status.md`：**每次启动必读**（项目快照、活跃任务、阻塞、近 5 条变更）。
- `docs/spec.md`：功能设计、状态机与业务边界（改功能前读）。
- `docs/design/design.md`：视觉纲领、Tokens 与端侧边界（改 UI 前读）。
- `docs/attention.md`：关键设计注释 `特殊设计 -> 解决内容`（碰 `[ATT-xx]` 前读）。
- `README.md`：环境与构建入口；`.codegraph/`：代码依赖拓扑（只读）。

## 2. 核心执行协议

- **CodeGraph 优先**：定位与重构前优先通过 `codegraph_explore` 查询 `.codegraph/` 影响面，禁盲扫全仓或手改 `.codegraph/`；涉及非代码资产（XML/资源/Gradle/清单）、动态分发或图谱未覆盖时，允许限定目录定向检索。
- **视觉双轨闸门（STOP-GATE）**：仅在**新增页面、核心布局重构或引入新交互范式**时触发；局部文案、间距/色值微调与 UI 缺陷修复豁免。
  1. 读 `docs/design/design.md` 后，在 `docs/design/prototypes/_active/YYYYMMDD_<模块>_v<N>.html` 输出**单文件离线自包含**原型（内联资源，内置 `Normal/Empty/Loading/Error` 状态切换）。
  2. 汇报路径与改动后**立即停止**，获用户“批准”前严禁改动业务代码。
  3. 获批后新规范先回写 `docs/design/design.md` 再编码；验收后 HTML 移入 `docs/design/prototypes/archive/`。
- **护栏锚点（`[ATT-xx]`）**：编写特殊兼容或绕过逻辑时，源码仅标稳定逻辑锚点 `// [ATT-xx]`（不耦合文件路径以兼容裂变），并在 `docs/attention.md`（或裂变后的 `docs/attention/`）登记条目、定位与失效条件；废弃条目迁入 `docs/archive/`。
- **分层验证基线**：
  - 纯 JVM 模块（`:core:common` / `:core:model` / `:core:domain`）改动至少跑：`.\gradlew :core:common:test :core:model:test :core:domain:test`
  - Android Core / Feature / App 逻辑或 UI 改动至少跑受影响模块的 `testDebugUnitTest` 与 `:app:lintDebug`（跨模块改动跑 `.\gradlew testDebugUnitTest lintDebug`）
  - 改构建配置、代码质量规则、Manifest/权限、Room 迁移或阶段封板跑：`.\gradlew ktlintCheck detekt :app:assembleDebug`（需设备/模拟器验证时加跑 `.\gradlew connectedDebugAndroidTest`；若本机 Wrapper 不可用可等价替换为系统 `gradle`）

## 3. 闭环与禁令

- **交付闭环**：产生代码或文档变更的任务阶段完成或会话结束前（纯问答与只读调研除外），须实跑对应层级验证命令（纯文档变更须核验行数硬上限、锚点一致性与源码对齐；触及源码则同步 `codegraph sync` 并实跑 Gradle 验证）、覆写 `docs/status.md`，并同步受影响文档。
- **绝对禁令**：禁未批 HTML 先写触发 STOP-GATE 的重大 UI；禁未查 `docs/attention.md` 改写 `[ATT-xx]` 代码；禁未实跑验证报完成；未经授权禁改本文件（第 4 节文档裂变需同步第 1 节路由时，须先提请用户确认或按已批准计划执行）。

## 4. 文档维护约束

- **同次同步**：功能边界、架构红线、视觉规范或特殊逻辑发生变更，必须在同次任务闭环内同步更新文档，严禁遗留待补项。
- **单点真相**：跨文档仅用路径或 `[ATT-xx]` 编号引用，严禁复制粘贴正文；严禁手写可由 CodeGraph 推导的目录树或代码清单。
- **硬上限与裂变**：`AGENTS / status ≤ 150 行`，`attention ≤ 250 行`，`spec / design ≤ 300 行`（写入后用工具核验实际行数，勿凭目测）。超限禁追加，转为同名目录 + 三列 `INDEX.md`（`文件 | 一句话范围 | 读取时机`）并按第 3 节授权规则同步第 1 节路由。
- **冷热分离与退役**：`docs/status.md` 仅覆写热快照与近 5 条记录，旧审计迁入 `docs/archive/`；失效的 `[ATT-xx]` 标 `DEPRECATED` 后归档；验收或废弃原型移出 `_active/`。
- **反腐审计**：大重构或里程碑封板时，对照 CodeGraph 核验 `docs/spec.md`、`[ATT-xx]` 锚点与活跃原型，清理过期漂移内容。
