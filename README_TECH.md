# Han1meViewer 技术文档

本文档面向维护者和贡献者，描述当前项目的技术架构、关键模块、数据流和开发约定。用户侧介绍请看 [README.md](README.md)。

## 1. 技术概览

Han1meViewer 当前是以 Kotlin + Jetpack Compose 为主的 Android 应用，整体采用 MVVM 风格组织。

核心技术：

- Kotlin 2.3.x，Java 21。
- Android Gradle Plugin 9.2.x。
- Jetpack Compose + Material 3。
- Navigation Compose typed routes。
- ViewModel + StateFlow + SharedFlow。
- Retrofit 3 + OkHttp + kotlinx.serialization converter。
- Jsoup 解析 HTML DOM。
- Room + KSP。
- WorkManager 后台下载和更新任务。
- Coil 3 Compose 图片加载。
- Media3 ExoPlayer、MPV Android 播放链路。
- Firebase Analytics、Crashlytics、Performance、Remote Config、Realtime Database。

当前主业务页面与播放器均为 Compose 实现，不再保留 JZVD 或其它播放器相关 View/XML 组件。

## 2. 模块结构

Gradle 模块：

- `:app`：主应用模块，包含 UI、业务状态、网络解析、本地数据库、播放器、下载、更新和资源。
- `buildSrc`：构建辅助逻辑，维护版本号、构建来源、提交 SHA 等 Gradle 侧配置。

主应用关键目录：

```text
app/src/main/java/com/yenaly/han1meviewer/
├── logic/                 数据、网络、解析、数据库、状态
│   ├── network/           Retrofit Service、OkHttp、DNS、Cookie、更新服务
│   ├── model/             业务模型和解析后的页面模型
│   ├── dao/               Room DAO 和 Database
│   ├── entity/            Room 实体和本地实体
│   ├── state/             PageState、PagedList、DownloadState
│   ├── NetworkRepo.kt     网络仓库入口
│   ├── DatabaseRepo.kt    本地仓库入口
│   └── Parser.kt          HTML/JSON 解析入口
├── ui/
│   ├── activity/          MainActivity、登录、Cloudflare、手动 Cookie 页面
│   ├── navigation/        主导航、设置导航、路由和安全跳转
│   ├── screen/            Compose 页面
│   ├── component/         Compose 组件
│   ├── viewmodel/         页面 ViewModel
│   ├── player/            Compose 播放器（内核抽象、控制器、Surface、控件）
│   └── theme/             Compose 主题、颜色、尺寸
├── util/                  文件、网络、权限、主题、Cookie、Toast 等工具
├── worker/                下载 Worker、更新 Worker、下载管理器
└── HanimeApplication.kt   应用入口
```

## 3. 分层职责

### UI 层

UI 层主要由 Compose 页面和组件组成。

关键职责：

- 只消费 ViewModel 暴露的状态。
- 通过回调触发导航和业务动作。
- 不直接访问 Retrofit Service 或 Room DAO。
- `LazyColumn`、`LazyRow`、`LazyVerticalGrid` 使用稳定 key 时，数据源必须提前保证唯一。

典型文件：

- `ui/screen/home/HomePageScreen.kt`
- `ui/screen/search/SearchScreen.kt`
- `ui/screen/video/VideoIntroductionScreen.kt`
- `ui/screen/video/VideoRouteHostScreen.kt`
- `ui/screen/home/download/DownloadScreen.kt`
- `ui/screen/home/myplaylist/MyPlayListScreen.kt`
- `ui/component/VideoCardItem.kt`
- `ui/component/lazy/AnimatedLazy.kt`

### ViewModel 层

ViewModel 是页面状态和业务动作的入口。

约定：

- 持久页面状态使用 `MutableStateFlow`。
- 一次性事件使用 `MutableSharedFlow` 或 UI 回调。
- 不让 Compose 页面直接处理分页合并、去重、登录态判断等业务细节。
- 网络列表分页追加时应按稳定业务键去重，例如 `videoCode`、`listCode`、`id`。
- 登录用户相关页面要先检查 `Preferences.isAlreadyLogin` 和 `Preferences.savedUserId`。

依赖注入（Hilt）：

- ViewModel 一律 `@HiltViewModel` + `@Inject constructor`，依赖走构造注入（`AppSession`、`@ApplicationContext Context`、`SavedStateHandle`）；页面用 `hiltViewModel()` 获取，共享给另一页面时传 `viewModelStoreOwner = activity`。
- 进程级状态在 `logic/session/AppSession`（`@Singleton`），页面经 `MainActivity.appSession` 访问；`AppSettingsStore` / `SessionState` 由 `di/AppModule` 提供。
- 不要把 `@HiltViewModel` 注入到别的类里；子 ViewModel 直接由页面各自获取。
- Gradle：KSP 与 Hilt 插件必须在根项目同一作用域声明；`hilt.enableAggregatingTask=false`、`ksp.incremental=false` 是 Windows 跨盘符下的必要设置。
- WorkManager 已改为按需初始化（Manifest 移除默认初始化器），`@HiltWorker` 需配合 `HanimeApplication` 的 `Configuration.Provider`；Application 注入期间不要触碰 `WorkManager.getInstance`。

典型文件：

- `ui/viewmodel/SearchViewModel.kt`
- `ui/viewmodel/VideoViewModel.kt`
- `ui/viewmodel/CommentViewModel.kt`
- `ui/viewmodel/DownloadViewModel.kt`
- `ui/viewmodel/MyPlayListViewModel.kt`
- `ui/viewmodel/OnlineWatchHistoryViewModel.kt`
- `ui/viewmodel/CreatorCenterViewModel.kt`
- `ui/viewmodel/UserAccountViewModel.kt`

### 数据层

数据层由 `NetworkRepo`、`DatabaseRepo`、`Parser`、Retrofit Service 和 Room DAO 组成。

网络数据流：

```text
ViewModel -> NetworkRepo -> HanimeNetwork Service -> Parser -> PageState -> ViewModel
```

本地数据流：

```text
ViewModel/Worker -> DatabaseRepo -> Room DAO -> Flow / suspend result -> ViewModel/UI
```

关键文件：

- `logic/NetworkRepo.kt`
- `logic/DatabaseRepo.kt`
- `logic/Parser.kt`
- `logic/network/HanimeNetwork.kt`
- `logic/network/ServiceCreator.kt`
- `logic/network/service/HanimeBaseService.kt`
- `logic/network/service/HanimeMyListService.kt`
- `logic/network/service/HanimeCommentService.kt`
- `logic/dao/HistoryDatabase.kt`
- `logic/dao/DownloadDatabase.kt`
- `logic/dao/MiscellanyDatabase.kt`

## 4. 状态模型

页面状态统一为 `PageState<T>`（`logic/state/PageState.kt`），分页列表的载荷为 `PagedList<T>`（`logic/state/PagedList.kt`）：

- `Loading`：首次加载，手里没有数据。
- `Success`：有数据；分页场景下 `isNextPageLoading` / `isRefreshing` 描述后续动作，`hasMore` 表示是否还有下一页。
- `NoMoreData`：分页已到底。
- `Empty`：加载成功但没有内容。
- `Error`：加载失败；`cachedInfo` 非空表示仍可展示旧数据。

UI 统一经 `ui/component/PageContent` 消费，分页页脚用 `LoadMoreFooter`。UI 层不要根据异常类型硬编码网络逻辑，异常映射应尽量在 `NetworkRepo` 或 Parser 侧完成。

## 5. 导航架构

主导航基于 Navigation Compose typed routes。

关键文件：

- `ui/navigation/main/MainRoutes.kt`
- `ui/navigation/main/MainNavHost.kt`
- `ui/navigation/main/MainNavigationActions.kt`
- `ui/navigation/Nav3Navigator.kt`
- `ui/navigation/settings/SettingsRoutes.kt`
- `ui/navigation/settings/SettingsNavHost.kt`

路由示例：

```kotlin
@Serializable
data class SearchRoute(
    val query: String? = null,
    val advancedSearchJson: String? = null,
)

@Serializable
data class VideoRoute(
    val videoCode: String,
    val localUri: String? = null,
)
```

导航约定：

- 普通跳转使用 `navController.navigateSafely(...)`，避免快速点击重复入栈。
- 页面间只传递路由必要参数，不传大对象。
- 复杂搜索参数通过 JSON 字符串承载，进入 `SearchRouteScreen` 后再灌入 `SearchViewModel`。
- 视频本地文件播放使用 `VideoRoute(videoCode = "-1", localUri = uri)` 这一路径。

## 6. 搜索和分页列表

搜索入口：

- 首页搜索框进入 `SearchRoute(query = keyword)`。
- 标签点击进入 `SearchRoute(query = tag)`。
- 高级搜索进入 `SearchRoute(advancedSearchJson = json)`。
- 详情页作者区域会同时传入 `query = artist.name` 和高级搜索 JSON，以保证搜索框填充并自动搜索。

`SearchScreen` 支持：

- `initialQuery` 自动填充。
- 初始关键词自动搜索。
- 高级搜索条件自动搜索。
- 搜索历史建议。
- 下拉刷新和加载更多。

分页列表去重规则：

- 视频列表按 `HanimeInfo.videoCode` 去重。
- 播放列表按 `Playlists.Playlist.listCode` 去重。
- 上传中/已上传列表按各自 `videoCode` 去重。
- 评论列表使用评论模型提供的 `stableKey`。

原因：Compose `Lazy*` 使用 `key = { ... }` 时，数据源中出现重复 key 会直接抛出：

```text
java.lang.IllegalArgumentException: Key "xxxx" was already used.
```

因此分页合并应优先在 ViewModel 层处理：

```kotlin
(previous + incoming).distinctBy(HanimeInfo::videoCode)
```

## 7. 视频页架构

视频页由路由、Host、播放器、Tab 内容和详情内容协作完成。

关键文件：

- `ui/navigation/main/VideoRoute.kt`
- `ui/screen/video/VideoRouteHostScreen.kt`
- `ui/screen/video/VideoCollapsingHeader.kt`
- `ui/screen/video/VideoRouteContent.kt`
- `ui/screen/video/VideoTabsContent.kt`
- `ui/screen/video/VideoIntroductionScreen.kt`
- `ui/screen/video/CommentScreen.kt`
- `ui/screen/video/ChildCommentScreen.kt`
- `ui/screen/video/VideoRouteActions.kt`
- `ui/viewmodel/VideoViewModel.kt`

主要状态：

- `hanimeVideoStateFlow`：视频加载状态。
- `hanimeVideoFlow`：当前视频数据。
- `videoHostUiStateFlow`：Tab、AppBar、PIP、播放器高度、评论角标等 UI 状态。
- `videoIntroUiStateMap`：按 `videoCode` 缓存详情页滚动位置、系列横向列表位置和已恢复数据。

视频详情加载：

```text
VideoRoute -> VideoViewModel.getHanimeVideo -> NetworkRepo.getHanimeVideo -> Parser.hanimeVideoVer2 -> HanimeVideo
```

本地播放：

```text
VideoRoute(videoCode = "-1", localUri) -> VideoViewModel.buildLocalPlayInfo -> HanimeVideo(videoUrls = localUri)
```

作者点击搜索：

- `VideoIntroductionScreen` 的 `ArtistSection` 触发 `onOpenArtist`。
- `VideoRouteActions.openArtistSearch` 构造 `SearchRoute`。
- 搜索页通过 `route.query` 自动填充作者名并发起搜索。

## 8. 播放器架构

播放器为纯 Compose 实现（`ui/player/`），JZVD 依赖已彻底移除。内核保留 Media3 ExoPlayer 与 libmpv 两种，通过统一接口抽象；页面、控件、手势全部 Compose 化，跨布局移动播放器不中断画面。

### 8.1 分层总览

```text
ui/player/
├── PlayerDefaults.kt          常量：倍速表、灵敏度映射、倒计时默认值
├── PlayerUtils.kt             stringForTime 等工具
├── PlayerUiState.kt           PlayerState / PlayerUiState / PlayerProgress / PlayerEvent
├── HanimePlayerController.kt  状态中枢（内核编排、进度 ticker、音频焦点等）
├── kernel/
│   ├── PlayerKernel.kt        内核接口 + KernelType + MediaRequest + 工厂
│   ├── ExoPlayerKernel.kt     Media3 ExoPlayer 实现
│   └── MpvKernel.kt           libmpv 实现（Anime4K、fd:// 本地播放）
├── surface/
│   └── PlayerSurface.kt       movableContent 视频 Surface
└── video/                     播放器 UI 组件
    ├── HanimeVideoPlayer.kt   主组件（分层组装、事件、气泡弹窗接线）
    ├── PlayerGestureLayer.kt  Modifier.playerGestures 手势层
    ├── PlayerControls.kt      顶栏 / 底栏 / 电量时钟
    ├── PlayerSlider.kt        三层轨道进度条
    ├── PlayerSideSheets.kt    气泡弹窗（倍速/清晰度/超分）+ 关键帧侧栏
    ├── PlayerGestureIndicator.kt  音量/亮度/进度手势指示浮层
    └── KeyframeCountdown.kt   关键 H 帧倒计时

ui/screen/video/
├── VideoCollapsingHeader.kt   折叠头部（嵌套滚动协议）
└── VideoRouteHostScreen.kt    播放页宿主（全屏覆盖层、PiP、平板分栏）
```

依赖方向自上而下：页面 → 控制器 → 内核。UI 组件只消费控制器状态流，不触碰内核；页面只调控制器方法，不感知内核差异。

### 8.2 内核层（kernel/）

`PlayerKernel` 接口定义一路媒体的完整生命周期：`prepare → start/pause/seekTo/setSpeed/setLooping → release`，外加 `setSurface` / `onSurfaceSizeChanged` / `setSuperResolution`（MPV 专属，其余空实现）。`KernelType.fromString` 对旧版 `MediaPlayer` 设置值回落 ExoPlayer。

**ExoPlayerKernel**：

- 播放器实例在专用 `HandlerThread` 构建与释放，避免阻塞主线程；同步查询（`isPlaying`/`currentPositionMs`/`durationMs`）经 `runOnPlayerThread` 以 300ms 超时等待结果。
- `prepare()` 内部复用 `release()` 做防重入，但会先保存并恢复 `pendingSurface` 与 `listener`——surface 丢失会导致有声无画，listener 丢失会导致收不到 READY 回调（UI 永久 loading）。
- 起播缓冲按 `ActivityManager.memoryClass` 分档（48/64/96 MB），低内存设备防 OOM。
- HLS（`.m3u8`）与普通媒体自动选择对应 MediaSource。
- 释放时延迟 500ms 再 `quitSafely()`：media3 的 `release()` 内部还会向该 looper 投递收尾消息，立即退出会触发 dead thread 警告。

**MpvKernel**：

- `MPVLib` 为进程级单例（`HanimeApplication` 中 `create` + `init`），内核实例只做选项配置与事件观察。
- **surface 迟到时延迟 loadfile**：`prepare()` 时若 surface 尚未就绪，先记下待播路径，等 `setSurface()` 到来后再 `loadfile`——否则 mpv 的 vo 初始化会因 WinID 无效直接原生崩溃（SIGABRT）。
- 换源（切清晰度）时由控制器先释放旧内核、创建新内核并把当前 surface 挂回，再 prepare。
- 本地 `file://` / `content://` 经 `ParcelFileDescriptor.detachFd()` 转为 `fd://` 播放。
- Anime4K 超分通过 `change-list glsl-shaders` 动态加载 shader。

### 8.3 控制器（HanimePlayerController）

一个播放页一个实例，取代旧版 JZVD 的静态状态机：

- **双流状态**：`uiState: StateFlow<PlayerUiState>`（低频：状态机、清晰度列表、倍速、循环、视频尺寸等）与 `progress: StateFlow<PlayerProgress>`（约 100ms 高频：position/duration/buffered）分离，避免高频进度引发整树重组。
- **进度 ticker**：播放中以 100ms 周期轮询内核位置，保证关键帧倒计时 0.1s 精度；缓冲/暂停即停。
- 收编音频焦点（`AUDIOFOCUS_GAIN_TRANSIENT`，丢失暂停、恢复续播）、非 WiFi 流量确认（事件流交页面弹框）、观看历史进度恢复（>5s 且允许恢复时自动 seek 并提示「从头开始」）、长按倍速（临时 ×N，抬起恢复）。
- 换清晰度 = 释放重建内核 + `startPositionMs` 保持进度；旧值 `MediaPlayer` 内核回落 ExoPlayer。

### 8.4 视频 Surface（surface/PlayerSurface.kt）

`rememberMovablePlayerSurface` 返回一个 `movableContentOf`，在「折叠头部小窗 / 全屏覆盖层 / 平板分栏左栏」之间移动时复用同一个 `TextureView` 实例，播放不中断：

- `onSurfaceTextureDestroyed` 返回 `false`，纹理由本层持有不释放；
- 跨容器移动后系统回调新的 `onSurfaceTextureAvailable` 时，把保留的旧纹理 `setSurfaceTexture` 塞回去，渲染管线无缝衔接。

渲染层在 `HanimeVideoPlayer` 内部**始终按视频宽高比居中**（`aspectRatio(matchHeightConstraintsFirst = ratio < 1)`）——直连 Surface 不会自动 letterbox，无此约束会在全屏切换后拉伸画面。

### 8.5 播放器 UI（video/）

`HanimeVideoPlayer` 自底向上分层：渲染层（比例约束）→ 海报层 → 手势层（`Modifier.playerGestures`）→ 控件层（顶栏/底栏/中键/锁/倒计时/迷你进度条）→ 浮层（手势指示、从头开始、重试）→ 气泡弹窗。

手势层迁移自旧版 `HJzvdStd.onTouch` 全部行为：单击切换控件、双击播放暂停、长按临时倍速（触觉反馈）、横滑调进度（灵敏度可调、越界钳制、ERROR 态禁用）、左半屏竖滑亮度、右半屏竖滑音量。两个要点：

- **消费让位**：拖动中若事件被子组件（弹窗列表、进度条）消费（`change.isConsumed`），手势立即放弃，否则拖列表仍会触发音量/亮度。
- 倍速/清晰度/超分弹窗为**锚定气泡**（对话泡 + 指向按钮的三角，按锚点坐标与方向定位、水平钳制在播放器内），弹出期间控件保持显示；关键帧列表内容长，仍用右侧滑入面板。

### 8.6 页面层：折叠头部与布局

`VideoCollapsingHeader` 取代 CoordinatorLayout + AppBarLayout + CollapsingToolbarLayout，`Column(头部 + 内容)` 结构，头部高度随折叠真实收缩：

- **性能**：折叠比例只在 `Modifier.layout` 与 `derivedStateOf` 中读取，组合期间不依赖任何折叠值——拖拽/锁定动画的每一帧只触发测量与布局，不引发整棵播放页子树重组（列表闪烁的根源）。锁定展开动画用 `Animatable`（`animateFloatAsState` 的 target 在组合期读取，会每帧重组）。
- **滚动协议**（标准 collapsing）：
  - 上滑：`onPreScroll` 先折叠头部，折完才轮到内容滚动；
  - 下滑：折叠态的下拉同样在 `onPreScroll` 拦截展开——父层 preScroll 先于子组件（列表 overscroll 拉伸与 PullToRefresh）执行，否则列表置顶时下拉量会被其消费，头部收不到；
  - 内容滚到顶后的剩余量在 `onPostScroll` 兜底展开；
  - **fling 归属**：手势期间发生过折叠消费则 `onPreFling` 吞掉惯性——否则「拖拽段折叠 + 释放惯性全给列表」会让内容总位移接近手指距离的两倍。松手即停（无端点吸附动画，保持跟手）。
- 播放中（PREPARING/BUFFERING/PLAYING）禁止折叠并平滑动画强制展开。

`VideoRouteHostScreen` 负责三种布局形态（手机折叠 / 平板横屏分栏 / PiP 全屏）与全屏覆盖层：

- 全屏 = Compose 树内覆盖层（视频页无底部导航，页面级覆盖即可全屏）+ `WindowInsetsController` 隐藏系统栏 + 方向锁定（竖屏视频全屏保持竖屏）；返回经 `BackHandler` 退全屏；**息屏/切后台只暂停不退全屏**，解锁后仍保持全屏。
- movable Surface 在头部小窗与全屏层之间移动，不重建。
- 播放中（含缓冲）`view.keepScreenOn = true` 保持屏幕常亮。
- PiP 经 `VideoPageHost` 接口桥接 Activity（`shouldEnterPip` / `enterPipMode` / 远程播放暂停按钮），控制器提供 `isActiveForPip` / `togglePlayPause`。

### 8.7 关键时序

起播（首次点中键）：

```text
startVideo → (非WiFi? → RequestWifiConfirmation 事件 → 页面弹框 → confirmWifiAndPlay)
→ reprepareKernel(释放旧内核 → 新内核 → 挂回 surface → prepare)
→ 内核 READY → listener.onPlaying → uiState=PLAYING → ticker 启动
→ 首次播放且有历史进度(>5s) → seekTo(savedProgress) + ShowResumeButton 事件
```

换清晰度：

```text
switchQuality(index) → 记录当前位置 → 释放重建内核（挂回 surface）→ prepare(startPositionMs=当前进度)
```

进入/退出全屏：

```text
enterFullscreen → movable Surface 移至覆盖层 → 隐藏系统栏 → 锁方向
exitFullscreen  → movable Surface 移回头部小窗 → 恢复系统栏/亮度/方向
```

### 8.8 约定与常见坑

- 画质信息由 `HanimeResolution` 解析后交给 `controller.setMedia`；播放器 UI 状态不写入网络模型，统一经 `HanimePlayerController` 状态流。
- 页面级状态（Tab 选中、PiP、播放器高度）归 `VideoViewModel.VideoHostUiState`；播放器内部状态由 `HanimePlayerController.uiState` 驱动。
- MPV 相关设置归 `MpvPlayerSettingsRouteScreen` 和偏好设置管理。
- **勿在组合期间读取折叠比例**（新增折叠相关 UI 时走 layout/draw 阶段），否则列表闪烁回归。
- **勿在内核 `prepare` 前让 `release()` 清掉 `pendingSurface`/`listener`**（Exo 双恢复逻辑），否则有声无画或永久 loading。
- **播放页内的列表禁用 item 入场动画**（`enableItemAnimation = false`）：折叠联动会持续扩展视口，新进入的 item 以淡入动画进场会造成闪烁，每项动画协程在快速滚动时也会掉帧。
- 评论下拉刷新常驻（PullToRefreshBox 不随折叠状态切换容器）——折叠态下拉由折叠头在 preScroll 拦截，切换容器会导致整棵列表重组重建。
- 播放页内嵌套滚动链上的子组件（列表等）不要自行消费边缘下拉/上滑，交由折叠头统一分配。

## 9. 下载架构

下载由 UI、ViewModel、下载管理器、Worker 和 Room 共同完成。

关键文件：

- `ui/screen/home/download/DownloadScreen.kt`
- `ui/screen/home/download/DownloadingScreen.kt`
- `ui/screen/home/download/DownloadedScreen.kt`
- `ui/viewmodel/DownloadViewModel.kt`
- `worker/HanimeDownloadManager.kt`
- `worker/HanimeDownloadWorker.kt`
- `logic/entity/download/HanimeDownloadEntity.kt`
- `logic/entity/download/DownloadGroupEntity.kt`
- `logic/dao/download/HanimeDownloadDao.kt`
- `logic/dao/DownloadDatabase.kt`

下载数据流：

```text
DownloadScreen -> DownloadViewModel -> HanimeDownloadManager -> WorkManager -> HanimeDownloadWorker -> DownloadDatabase -> Flow -> UI
```

设计要点：

- 长任务交给 WorkManager，避免 Activity 生命周期影响下载。
- 下载进度落库，UI 通过数据库 Flow 获得刷新。
- 前台服务通知由 Worker 维护。
- 下载目录通过 SAF 相关工具处理，避免直接依赖旧外部存储权限。
- 下载完成后可走本地播放路径进入视频页。

性能注意：

- 下载进度不应过于频繁落库，否则多个任务同时下载时会造成数据库和 UI 刷新压力。
- 更新间隔应在“进度实时性”和“数据库写入频率”之间折中。

## 10. 本地数据库

Room 主要用于：

- 播放历史。
- 搜索历史。
- 高级搜索历史。
- 下载任务和下载分组。
- 共享/自定义关键 H 帧。
- 健康打卡记录。

关键入口：

- `logic/DatabaseRepo.kt`
- `logic/dao/HistoryDatabase.kt`
- `logic/dao/DownloadDatabase.kt`
- `logic/dao/MiscellanyDatabase.kt`
- `logic/dao/CheckInRecordDatabase.kt`

约定：

- UI 不直接访问 DAO。
- 跨页面复用的数据库操作集中到 `DatabaseRepo`。
- 高频写入要评估 Flow 回调频率和 UI 刷新成本。

## 11. 网络和解析

网络层入口：

- `NetworkRepo`：业务方法入口，统一包装状态。
- `HanimeNetwork`：Retrofit Service 聚合。
- `ServiceCreator`：OkHttp/Retrofit 创建。
- `Parser`：HTML/JSON 转领域模型。

拦截器和辅助：

- `CloudflareInterceptor`
- `UserAgentInterceptor`
- `SpeedLimitInterceptor`
- `UrlLoggingInterceptor`
- `HCookieJar`
- `HDns`
- `GitHubDns`
- `HProxySelector`

异常类型：

- `CloudFlareBlockedException`
- `IPBlockedException`
- `HanimeNotFoundException`
- `LoginStateExpiredException`
- `ParseException`
- `HUpdaterException`

开发约定：

- Parser 应尽量容错，目标网站 DOM 改动时返回明确错误。
- `NetworkRepo` 应保留 `CancellationException` 语义，不吞掉协程取消。
- 登录态过期、Cloudflare、IP blocked 等应映射成可被 UI 理解的异常或状态。
- 解析列表时优先保证 `videoCode`、`listCode` 等业务键非空和稳定。

### 更新链路（GitHub）

更新完全依赖 GitHub，因此必须把「限额耗尽 / 密钥失效 / 权限不足 / Artifact 过期 / 网络异常」
区分开，而不是一律报「更新失败」。

相关文件：

- `logic/network/HUpdater.kt`：版本检查与安装包下载。
- `logic/network/GitHubErrorMapper.kt`：HTTP 响应 → `HUpdaterException` 的分类映射。
- `logic/exception/HUpdaterException.kt`：分类异常 + 对应的可展示文案。
- `worker/HUpdateWorker.kt`：下载通知与失败提示。
- `util/Versions.kt`：版本比较与安装包落盘位置。

约定：

- `HGitHubService` 的版本信息接口必须返回 `Response<T>`。返回实体类型时非 2xx 会直接抛
  `HttpException`，拿不到响应体与状态码，就永远无法区分 403 的两种含义
  （限额耗尽 vs 权限不足）。
- 渠道由 `Preferences.useCIUpdateChannel` 唯一决定，**任何情况下都不做回落**：
  CI 构建始终领先 Release，一旦因 CI 出错就回落，会把用户降级到更旧的版本。
  CI 频道出错就如实报错，由用户自己在设置页手动重试。`enable_ci_update`（Remote Config，
  默认开启）只是作者临时下线 CI 频道的开关，关闭时同样只报错、不回落。
- 更新链路**不做自动重试**：失败原因如实回报给用户，由用户在设置页手动重试。
  不要在这里重新引入退避重试，限额耗尽时重试只会让情况更糟。
- `checkForUpdate()` 失败时抛 `HUpdaterException.VersionCheck`，`injectUpdate()` 失败时抛
  `HUpdaterException.Download`；UI 侧用 `HUpdater.errorMessage(e)` 取可展示文案，
  详细诊断（状态码 + 响应体片段）用 `HUpdater.errorDetail(e)` 写日志。
- 下载必须先校验 `Response.isSuccessful` 再落盘，否则错误 JSON 会被写成假的 `update.apk`。
- `BuildConfig.HA_GITHUB_TOKEN` 为空时不再发送非法的 `Bearer `，改为匿名请求（限额更低但可用）。

## 12. 账号、Cookie 和 Cloudflare

相关页面：

- `ui/activity/LoginActivity.kt`
- `ui/activity/ManualInputCookiesActivity.kt`
- `ui/activity/CloudflareActivity.kt`
- `ui/screen/account/AccountScreen.kt`
- `ui/screen/account/AvatarCropScreen.kt`
- `ui/viewmodel/UserAccountViewModel.kt`

关键点：

- 登录态和 Cookie 由 `Preferences`、`HCookieJar` 和相关工具共同维护。
- 手动 Cookie 输入用于绕过无法自动登录或 WebView 登录失败的情况。
- Cloudflare 页面和拦截器用于处理访问保护导致的请求失败。
- 账号信息修改、密码修改、头像上传都通过 `HanimeMyListService` 和 `NetworkRepo` 包装。

## 13. 公告系统与管理端

公告系统分为应用侧展示和管理端写入两部分。

关键文件：

- `ui/screen/home/homepage/HomePageViewModel.kt`
- `ui/component/AnnouncementDialog.kt`
- `ui/screen/home/HomePageScreen.kt`
- `logic/model/Announcement.kt`
- `docs/HanimeAnnouncementManagerWebUI/HanimeAnnouncementManager.html`
- `docs/HanimeAnnouncementManagerWebUI/PermitAdmin.py`

应用侧链路：

- `HomePageViewModel.fetchAnnouncementsFromFirebase()` 从 Firebase Realtime Database 的 `announcements` 节点读取公告。
- 只有 `isActive = true` 的公告会参与展示。
- 首页通过公告卡片展示公告列表。
- 点击公告后进入 `AnnouncementDialog`，可查看标题、正文、时间、图片和按钮文案。
- 用户关闭公告后，会记录 `last_dismiss_time`，24 小时内不会再次自动弹出。

管理端链路：

- `HanimeAnnouncementManager.html` 是基于 Firebase Web SDK 的管理页面。
- 页面通过 `firebaseConfig` 连接到项目对应的 Realtime Database。
- 页面使用 `ADMIN_EMAIL` 和 `ADMIN_PASSWORD` 登录 Firebase Auth。
- 登录成功后读取 `announcements` 节点并渲染为表格。
- 页面支持新增、编辑、启用、停用和删除公告。

管理员权限：

- `PermitAdmin.py` 使用 Firebase Admin SDK 给指定 UID 写入 `isAdmin: true` 自定义声明。
- 该脚本依赖本地 `serviceAccountKey.json`。
- 运行前需要安装 `firebase-admin`，并填写目标用户 UID。
- 该自定义声明用于管理端权限校验。

公告字段约定：

- `title`：公告标题。
- `content`：公告正文。
- `imageUrl`：公告图片地址，可选。
- `positiveText`：确认按钮文本，可选。
- `negativeText`：取消按钮文本，可选。
- `priority`：排序优先级。
- `timestamp`：更新时间戳，单位为秒。
- `isActive`：是否启用。

实现约定：

- 公告数据应兼容部分字段缺失的情况。
- 管理端更新公告时会刷新 `timestamp`，便于前端显示最新时间。
- 停用公告时只更新 `isActive`，删除则直接移除节点。
- 后续如果新增公告字段，需要同步更新 `Announcement` 模型、管理端表单和展示弹窗。

## 14. 设置体系

设置页采用 Compose + typed routes。

关键文件：

- `ui/navigation/settings/SettingsRoutes.kt`
- `ui/navigation/settings/SettingsNavHost.kt`
- `ui/navigation/settings/HomeSettingsRoute.kt`
- `ui/screen/settings/HomeSettingsScreen.kt`
- `ui/screen/settings/PlayerSettingsScreen.kt`
- `ui/screen/settings/MpvPlayerSettingsScreen.kt`
- `ui/screen/settings/DownloadSettingsScreen.kt`
- `ui/screen/settings/NetworkSettingsScreen.kt`
- `ui/screen/settings/HKeyframeSettingsScreen.kt`

偏好存储（Serialization DataStore）：

- `logic/prefs/AppSettings.kt`：类型化设置模型，按设置页分组；新增字段必须给默认值，改名用 `@SerialName` 保留旧名。
- `logic/prefs/SessionState.kt`：登录态（cookie / userId），登出时整体清空。
- `logic/prefs/AppDataStore.kt`：DataStore 实例与 store。`update` 挂起直到写入完成；`set` 同步更新内存快照、异步落盘（同 SharedPreferences.apply）。首个快照由 `HInitializer`（androidx.startup，早于 Application.onCreate）在 IO 协程预加载，`BaseActivity.attachBaseContext` 调 `ensureLoaded()` 保证组合前已写入内存（预加载完成时立即返回），供 `AppLocale.wrap()` 与网络拦截器同步读取。
- `logic/prefs/LegacySettingsMigration.kt`：旧 SharedPreferences 键名与一次性迁移；旧版备份文件的键值表导入复用同一张映射。
- `Preferences.kt`：只读门面，所有 getter 读同步快照。

约定：

- 读设置走 `Preferences.xxx`（同步快照）或 `AppDataStore.settings.state`（可观察）；写设置一律 `AppDataStore.settings.update / set`，不要给 `Preferences` 加可写属性。
- 业务代码禁止 `runBlocking`；字符串键只允许出现在 `LegacySettingsMigration.kt`。
- UI 设置页只负责展示和修改偏好，不直接散落业务逻辑；与播放器、网络、下载有关的设置要同步检查对应模块读取点。

## 15. 共享关键 H 帧

共享关键 H 帧仍使用 assets 中的 JSON 文件作为输入。

关键文件：

- `app/src/main/assets/h_keyframes/`
- `app/src/main/assets/h_keyframes/README.md`
- `logic/entity/HKeyframeEntity.kt`
- `logic/dao/HKeyframeDao.kt`
- `logic/DatabaseRepo.kt`
- `ui/screen/settings/HKeyframesScreen.kt`
- `ui/screen/settings/SharedHKeyframesScreen.kt`

读取思路：

```text
assets/h_keyframes/*.json -> Json.decodeFromStream<HKeyframeEntity> -> sort/group/flatten -> UI
```

分组扁平化示意：

```kotlin
entities
    .sortedWith(compareBy<HKeyframeEntity> { it.group }.thenBy { it.episode })
    .groupBy { it.group ?: "???" }
    .flatMap { (group, entities) ->
        listOf(HKeyframeHeader(title = group, attached = entities)) + entities
    }
```

这种结构避免了在 assets 里维护复杂目录索引，也便于贡献者直接提交单个 JSON 文件。

## 16. Compose 列表封装

项目提供了 `AnimatedLazy.kt` 封装：

- `LazyColumn`
- `LazyRow`
- `LazyVerticalGrid`
- `AnimatedLazyListScope`
- `AnimatedLazyGridScope`

目的：

- 尽量兼容原生 Lazy API 的常用调用方式。
- 为列表 item 提供轻量入场动画。
- 在全项目保持较一致的列表观感。

注意：

- 它不会替代 Compose 对 key 唯一性的要求。
- 使用 `items(list, key = { ... })` 时，调用方仍必须保证 key 唯一。
- 网络分页列表优先在 ViewModel 层去重，不建议在 UI 层临时过滤后再展示，除非数据源来自单次接口且不参与后续业务逻辑。

## 17. 构建和版本

关键文件：

- `settings.gradle.kts`
- `build.gradle.kts`
- `app/build.gradle.kts`
- `gradle.properties`
- `gradle/libs.versions.toml`
- `buildSrc/src/main/java/Config.kt`

当前构建特征：

- `compileSdk=37`
- `minSdk=27`
- `targetSdk=37`
- Java 21
- Compose Compiler 插件随 Kotlin 版本
- Release 默认启用混淆和资源压缩
- Release 只打 `arm64-v8a` ABI split
- APK 文件名格式：`Han1meViewer-v{versionName}.apk`

本地常用验证：

```powershell
.\gradlew.bat :app:compileDebugKotlin
.\gradlew.bat :app:assembleDebug
```

提交前建议至少运行：

```powershell
.\gradlew.bat :app:compileDebugKotlin
```

## 18. 开发约定

代码约定：

- 优先做最小正确修改。
- 新 UI 优先使用 Compose。
- 页面状态优先使用 `StateFlow`，一次性事件用 `SharedFlow` 或回调。
- 网络和数据库访问不要写进 Composable。
- 列表分页合并要去重。
- 文本文件工作区行尾使用 CRLF，文件末尾保留一个换行符。

排查问题时优先看：

- 页面是否重复触发网络请求。
- ViewModel 是否在 Loading 状态下清空了不该清空的列表。
- `Lazy*` key 是否唯一。
- Parser 是否因 DOM 改动解析为空。
- 登录态或 Cookie 是否过期。
- Cloudflare/IP blocked 是否被正确映射。

## 19. 常见改动入口

新增首页模块：

- `HomePageScreen.kt`
- `HomePageViewModel.kt`
- `Parser.homePageVer2`
- `HomePage` 相关 model

新增搜索过滤条件：

- `SearchScreen.kt`
- `AdvancedSearchSheet.kt`
- `SearchViewModel.kt`
- `HAdvancedSearch.kt`
- `NetworkRepo.getHanimeSearchResult`
- `HanimeBaseService.getHanimeSearchResult`

新增视频详情字段：

- `HanimeVideo.kt`
- `Parser.hanimeVideoVer2`
- `VideoIntroductionScreen.kt`
- `VideoRouteActions.kt`，如果字段涉及点击动作或外部跳转

新增我的页面列表：

- `MainRoutes.kt`
- `MainNavHost.kt`
- 对应 `RouteScreen`
- 对应 `ViewModel`
- `NetworkRepo` 和 `Parser`

新增下载相关能力：

- `DownloadViewModel.kt`
- `HanimeDownloadManager.kt`
- `HanimeDownloadWorker.kt`
- `DownloadDatabase` / DAO / Entity
- 下载设置页和权限/SAF 工具

新增设置项：

- `Preferences.kt` 或对应配置类
- `HomeSettingsScreen.kt` / 子设置页面
- 实际业务读取点

## 20. 维护提示

- 目标网站 DOM 改版时，优先检查 `Parser.kt`。
- 出现网络请求异常时，优先检查拦截器、Cookie、Cloudflare 和备用域名逻辑。
- 出现列表崩溃 `Key "..." was already used` 时，优先检查 ViewModel 合并列表是否去重。
- 出现视频页状态错乱时，优先检查 `VideoViewModel.VideoHostUiState` 和 `videoIntroUiStateMap`。
- 出现下载进度异常时，优先检查 Worker、Room 实体和 DAO Flow。
- 更新依赖版本后，优先跑 `:app:compileDebugKotlin`，播放器、导航和 KSP/Room 是高风险区域。
