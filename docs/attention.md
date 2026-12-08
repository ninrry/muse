# Muse 关键设计护栏与兼容锚点（Attention）

> 修改涉及以下任意 `[ATT-xx]` 逻辑前必读对应条目；源码内仅保留稳定锚点 `// [ATT-xx]`（或 `<!-- [ATT-xx] -->`），避免绑定易漂移的行号或目录结构。

## `[ATT-01]` HyperOS 通知权限时机与 MediaSession 先行注册
- **设计 -> 解决内容**：Android 13+ 的 `POST_NOTIFICATIONS` 不在应用首屏立即弹窗，而在首次实际播放时按 Activity 会话请求一次；同时在播放器启动链路中先创建 `MediaSession` 再将 `ExoPlayer` 附加至状态容器并回放待执行操作 -> 避免 HyperOS 因未请求通知权限隐藏前台媒体卡片，或将已进入 `playWhenReady` 但尚未绑定会话的服务当作普通后台服务强杀。
- **逻辑定位**：首次播放通知权限请求逻辑（`:app`）；`MusicService` 会话构建与 `attachPlayer` 时序（`:core:media`）。
- **失效条件**：全目标 OEM/Android 版本的 `MediaSessionService` 均不再要求前台通知权或允许后台无会话延迟起播。

## `[ATT-02]` 全局禁用默认点击 Ripple（`NoIndication`）
- **设计 -> 解决内容**：`MuseTheme` 通过 `CompositionLocalProvider` 注入空节点 `NoIndication` 到 `LocalIndication`，并将 `LocalRippleConfiguration` 设为 `null`，交互反馈统一交由 `pressScale` 与色值/触觉承担 -> 彻底消除大圆角卡片与胶囊按钮在部分设备或边界裁切下出现灰色矩形点击闪光溢出。
- **逻辑定位**：`MuseTheme`（`:core:designsystem`）。
- **失效条件**：设计规范重新引入原生波纹且全部自定义容器完成无溢出适配。

## `[ATT-03]` Android 运行时 `java.awt` / `javax.imageio` 最小桩桥接
- **设计 -> 解决内容**：在 `:core:data` 内提供 `java.awt.Image`、`BufferedImage`、`javax.imageio.ImageIO` 与 `ImageInputStream` 最小兼容实现，内部桥接 `android.graphics.BitmapFactory` 解码图片尺寸 -> 解决 `jaudiotagger` 在写入或读取音频内嵌封面时调用标准 JDK AWT/ImageIO 类导致 Android 端 `NoClassDefFoundError` 崩溃。
- **逻辑定位**：`javax.imageio.ImageIO` 等桩文件（`:core:data`）。
- **失效条件**：彻底移除 `jaudiotagger` 依赖或升级至原生无 AWT/ImageIO 依赖的纯 Android/Kotlin 标签库。

## `[ATT-04]` 音频源文件编辑路径锁与原子替换回滚
- **设计 -> 解决内容**：所有修改音频物理文件的路径经由 `AtomicAudioFileWriter` 持有规范路径级 `Mutex`，先拷贝原文件至应用缓存生成修改后临时文件并做体积/头校验，再通过同目录临时文件 `fsync` + `Files.move(ATOMIC_MOVE)` 替换源文件；异常、超时或取消时在 `NonCancellable` 上下文执行备份恢复 -> 防止并发写入竞态、半截写入毁坏无损音源或中断导致标签损坏。
- **逻辑定位**：`AtomicAudioFileWriter` 与 `MetadataFileWriter`（`:core:data`）。
- **失效条件**：平台层提供受控事务型媒体存储写回且无直写 File 竞态风险。

## `[ATT-05]` ExoPlayer 自定义音频渲染管线与解码输入缓冲下限
- **设计 -> 解决内容**：`MusicService` 覆写 `DefaultRenderersFactory`，配置 `ToInt16PcmAudioProcessor`、`SilenceSkippingAudioProcessor`、`SonicAudioProcessor`，并包装 `MediaCodecAudioRenderer` 将 `getCodecMaxInputSize` 下限提升至 `256KB` -> 解决高码率无损（FLAC/ALAC/WAV 等）解码输入缓冲不足导致杂音、爆音或解码器阻塞。
- **逻辑定位**：`MusicService` 内部 `renderersFactory` 与 `CustomMediaCodecAudioRenderer`（`:core:media`）。
- **失效条件**：升级后的 Media3 版本在目标设备全格式高码率实测中不再出现输入缓冲截断。

## `[ATT-06]` 双 `MediaSessionService` 通知 ID 与会话显式隔离
- **设计 -> 解决内容**：`MusicService` 使用 `NOTIFICATION_ID = 1001`，`ReadAlongPlaybackService` 显式占用 `NOTIFICATION_ID = 4108` 与独立 `SESSION_ID`，由 `ActiveAudioCoordinator` 协调互斥播放 -> 防止双前台媒体服务在同一进程互相覆盖通知栏或引发系统媒体控件冲突。
- **逻辑定位**：`ReadAlongPlaybackService.onUpdateNotification` 与 `MusicService`（`:core:media`）。
- **失效条件**：音乐与 ReadAlong 合并为单一统一媒体服务实例。

## `[ATT-07]` ReadAlong 音频归属内容指纹隔离（Size + SHA-256）
- **设计 -> 解决内容**：`ReadAlongMediaOwnershipIndex` 从已导入 ReadAlong 书籍持久化章节提取音频字节大小与 SHA-256 指纹（先按文件字节大小剪枝，命中再算 SHA-256），在曲库扫描与物理目录兜底扫描阶段直接剔除对应源文件 -> 防止导入有声书后，位于 `Downloads/` 等共享目录的源音频副本被当成普通歌曲混入音乐库，同时避免扫描阶段对普通歌曲计算全量哈希。
- **逻辑定位**：`ReadAlongMediaOwnershipIndex` 及 `SongRepositoryImpl` 扫描链路（`:core:data`）。
- **失效条件**：导入流程改为只允许系统选定私有快照且确定不会在用户共享存储保留源文件。

## `[ATT-08]` ReadAlong EPUB 虚拟 HTTPS 域与沙箱 CSP 隔离
- **设计 -> 解决内容**：`ReadAlongChapterView` 禁用 `file://` 与 `content://` 访问、关闭 `domStorage`，通过 `ReadAlongAssetInterceptor` 拦截 `https://muse-reader.local/*` 解析包内资源；强制解码校验路径段并用 `canonicalFile` 校验不出包根目录，HTML 响应头附加 `X-Content-Type-Options: nosniff` 与禁止脚本的严格 `Content-Security-Policy` -> 防止恶意 EPUB 通过相对路径穿越读取应用私有文件或执行内置脚本。
- **逻辑定位**：`ReadAlongAssetInterceptor` 与 `ReadAlongChapterView`（`:feature:audiobook`）。
- **失效条件**：改用原生 Compose 排版引擎完全替代 WebView 渲染 EPUB。

## `[ATT-09]` 封面缓存原子写入与 `#sha256=` 缓存键刷新
- **设计 -> 解决内容**：`ArtworkCacheStorage.write` 先写入同级临时文件并 `fd.sync()` 后原子移动至目标文件，并在返回的 `file://` URI 后附加 `#sha256=<12位摘要>` 片段 -> 避免图片加载器读到未写完的半截 PNG，同时确保同路径替换封面后 Coil 内存/磁盘缓存与 Compose `StateFlow` 立即失效重绘。
- **逻辑定位**：`ArtworkCacheStorage.write`（`:core:data`）。
- **失效条件**：封面缓存文件名本身全面改为内容寻址并清理旧路径引用。

## `[ATT-10]` 扫描自愈缓存与分区存储 FLAC 流式读取
- **设计 -> 解决内容**：曲库全盘扫描允许 `dateModified` ±`2000ms` 秒级舍入容差以跳过未变曲目，但对缺少封面或处于 `未知歌手 + 含连字符/下划线标题` 的历史缓存项强制触发物理文件重读，并在无内嵌封面时保留既有 `artworkUri`；`TagEditor` 优先走 `FlacMetadataParser` 的 `ContentResolver` `InputStream` 流式解析 -> 修复分区存储（Android 10–15）下未授全盘权限时的 FLAC 读取失败与旧版本遗留脏缓存。
- **逻辑定位**：`SongRepositoryImpl.scanAll` 与 `TagEditor.readMetadata / readArtwork`（`:core:data`）。
- **失效条件**：曲库全量重构为内容指纹增量索引且不再兼容旧版遗留数据库行。

## `[ATT-11]` WorkManager 自定义 Hilt 初始化与工具链版本锁守卫
- **设计 -> 解决内容**：`AndroidManifest.xml` 移除 `androidx.work.WorkManagerInitializer`，改为 `MuseApp` 实现 `Configuration.Provider` 注入 `HiltWorkerFactory`；同时 `app/lint.xml` 忽略 AGP/Gradle/依赖升级提示，锁定 AGP `8.13.2` + API `36` + Hilt `2.58` 兼容线（AGP 9 存在已知冲突）-> 防止后台定时 Worker 注入失败崩溃及上游插件发布导致日常 Lint（`warningsAsErrors = true`）误阻断。
- **逻辑定位**：`MuseApp.workManagerConfiguration`（`:app`）与 `app/lint.xml`。
- **失效条件**：完成 AGP 9 + Hilt + API 36+ 全套工具链平滑迁移验证后移除对应锁版本忽略项。

## `[ATT-12]` 有声书书架极简布局与 ZIP 单一导入约束
- **设计 -> 解决内容**：`ReadAlongShelfRoute` 书架页保持极简纯粹，仅保留原有排序与书籍网格，以及永久占据第一格的高宽比 `0.5`「导入有声书」大卡片，不额外增加标题栏、筛选栏、统计卡片或其他常驻组件；导入弹窗仅保留「选择 `.readalong.zip` 书包」单一入口并限定 ZIP 文件 -> 符合用户对有声书书架的视觉克制偏好，避免冗余控件干扰书籍陈列与导入心智。
- **逻辑定位**：`ReadAlongShelfRoute`、`ImportShelfCard` 与 `ImportChooserSheet`（`:feature:audiobook`）。
- **失效条件**：用户明确要求扩展书架页信息架构或恢复文件夹导入入口。
