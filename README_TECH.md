# Han1meViewer 技术文档

本文档面向维护者和贡献者，描述当前项目的技术架构、关键模块、数据流和开发约定。用户侧介绍请看 [README.md](README.md)。

读完 §3、§4、§17、§18、§19、§21 之后，任何新页面都应该能找到唯一的正规写法；写法不在这几节里的，先在这里补约定再写代码。

## 1. 技术概览

Han1meViewer 是以 Kotlin + Jetpack Compose 为主的 Android 应用，整体采用 MVVM 风格组织。

核心技术：

- Kotlin 2.4.x，Java 21；Android Gradle Plugin 9.3.x；KSP。
- Jetpack Compose + Material 3。
- Navigation 3（`NavDisplay` + `Nav3Navigator`），路由为 `@Serializable` 数据类。
- Hilt 构造注入（ViewModel / Worker / Application）。
- ViewModel：`StateFlow` 承载页面状态，`SharedFlow<UiEffect>` 承载一次性效果。
- 偏好存储：Serialization DataStore（类型化 `AppSettings` / `SessionState`）。
- Retrofit 3 + OkHttp 5 + kotlinx.serialization converter；Jsoup 解析 HTML。
- Room + KSP；WorkManager 后台下载与更新（按需初始化）。
- Coil 3 Compose 图片加载；Media3 ExoPlayer、MPV Android 播放链路。
- Firebase Analytics、Crashlytics、Performance、Remote Config、Realtime Database。

所有页面与播放器均为 Compose 实现，不保留任何 View/XML 播放器组件。

## 2. 模块结构

Gradle 模块：

- `:app`：主应用模块，包含 UI、业务状态、网络解析、本地数据库、播放器、下载、更新和资源。
- `buildSrc`：构建辅助逻辑，维护版本号、构建来源、提交 SHA 等 Gradle 侧配置（`buildSrc/src/main/java/Config.kt`）。

主应用关键目录：

```text
app/src/main/java/com/yenaly/han1meviewer/
├── app/                  HanimeApplication、HInitializer（androidx.startup，预加载 DataStore 快照）
├── base/                 BaseActivity、BaseApplication、AppLocale、AppDisplay、PermissionRequester
├── constant/             Constants、FirebaseConstants
├── di/                   AppModule：提供 AppSettingsStore / SessionStore / @ApplicationScope 协程域
├── logic/                数据层（按层聚合）
│   ├── NetworkRepo.kt / DatabaseRepo.kt / Parser.kt / BackupManager.kt / AnnouncementRepo.kt
│   ├── getchu/           Getchu 新番预告：仓库 + 解析 + 模型
│   ├── cache/            HCacheManager 视频信息离线缓存
│   ├── network/          Retrofit Service、OkHttp、DNS、Cookie、更新服务（service/、interceptor/）
│   ├── model/            业务模型和解析后的页面模型
│   ├── dao/ entity/      Room DAO / Database 与实体
│   ├── exception/        可被 UI 理解的异常类型
│   ├── state/            PageState、PagedList、PageStateCache、DownloadState
│   ├── prefs/            AppDataStore、AppSettings、SessionState、Preferences、旧 SP 迁移、设置值类型
│   └── session/          AppSession（进程级运行时状态，@Singleton）、SessionActions（login / logout）
├── util/                 工具（按种类分组：ext/ file/ net/ analytics/ text/ clip/ ui/）
├── worker/               下载 Worker、更新 Worker、下载管理器（Manifest / WorkManager 引用，不搬）
└── ui/                   UI 层（按功能聚合）
    ├── activity/         MainActivity、登录、Cloudflare、手动 Cookie（Manifest 引用，不搬）
    ├── widget/           CheckInWidgetProvider（Manifest 引用，不搬）
    ├── navigation/       Nav3Navigator、MainNavHost、MainNavigationActions、MainTopLevelDestination、MainRoutes；settings/ 子包
    ├── main/             MainActivityContent、MainActivityScaffold
    ├── component/        跨功能共享组件：dialog/ feedback/ list/（含 lazy/）video/ settings/ text/ layout/ preview/ appbar/ animation/ content/
    ├── viewmodel/        只剩 VM 基础设施：UiEffect、PagedListLoader
    ├── player/           Compose 播放器（内核抽象、控制器、Surface、控件、VideoPageHost）
    ├── theme/            Compose 主题、颜色、尺寸
    └── <feature>/        home announcement library playlist download subscription video comment
                            preview getchu search checkin creatorcenter account settings
                            每个功能包内统一：<Feature>Route.kt + screen/ component/ viewmodel/ model/
```

## 3. 分层职责

```text
Composable ──collectAsState──▶ StateFlow<UiState>     ◀── ViewModel ──▶ Repo（NetworkRepo / DatabaseRepo / AnnouncementRepo）
Composable ◀──collect───────── SharedFlow<UiEffect>   ◀──   ▲
Composable ──回调 / VM 方法─────────────────────────────────┘   │ 构造注入（Hilt）
                                                                  SettingsStore / SessionStore / AppSession
```

### UI 层

UI 层由 Compose 页面、`*Route.kt` 和组件组成，**按功能聚合**：每个功能一个 `ui/<feature>/` 包，内部统一 `<Feature>Route.kt`（`@Serializable` 路由 + `*RouteScreen`）、`screen/`、`component/`、`viewmodel/`、`model/`；跨功能共享的才放 `ui/component/<kind>/`。新页面先找它属于哪个功能包，不要往 `ui/component` 根下加文件。

- `*Route.kt` 只做四件事：取 ViewModel（`hiltViewModel()`）、收集状态、把回调接到 VM 方法、导航。IO 协程、业务编排不写在 Route 里（下载删除 / 导入在 `DownloadViewModel`，备份与清缓存在 `HomeSettingsViewModel`）。
- 页面只消费 ViewModel 暴露的状态；写操作通过 VM 方法发起，结果经 `UiEffectHost` 回来，页面不自己发请求。
- 页面一次性消费 VM 效果统一用 `UiEffectHost(effects = viewModel.effects)`，需要页面专属处理时传 `onEffect` lambda。
- 对话框可见性用每页一个 sealed 状态，不用布尔开关（见 §18）。
- 不直接访问 Retrofit Service 或 Room DAO；数据经 `NetworkRepo` / `DatabaseRepo`。
- `LazyColumn`、`LazyRow`、`LazyVerticalGrid` 使用稳定 key 时，数据源必须提前保证唯一。

典型文件：

- `ui/home/screen/HomePageScreen.kt`
- `ui/search/screen/SearchScreen.kt`
- `ui/video/screen/VideoIntroductionScreen.kt`
- `ui/video/screen/VideoRouteHostScreen.kt`
- `ui/download/screen/DownloadScreen.kt`
- `ui/playlist/screen/MyPlayListScreen.kt`
- `ui/component/video/VideoCardItem.kt`
- `ui/component/list/lazy/AnimatedLazy.kt`
- `ui/search/SearchRoute.kt`
- `ui/download/DownloadRoute.kt`

### ViewModel 层

ViewModel 是页面状态和业务动作的入口，放在各功能包的 `ui/<feature>/viewmodel/` 下（`ui/viewmodel/` 只剩 `UiEffect`、`PagedListLoader` 两件基础设施），一律 `@HiltViewModel` + `@Inject constructor`。

约定：

- 持久页面状态使用 `StateFlow`（内部 `MutableStateFlow` 对外 `asStateFlow()`）。
- 一次性效果使用 `SharedFlow<UiEffect>`；VM 不直接调用 `GlobalToasts.show` / `ActionPrompts.show`（§17）。
- 分页列表统一用 `PagedListLoader`（§6），不手写「刷新 / 加载更多 / 翻页」状态机。
- 写操作按模板：`submitting: StateFlow<Submitting>` + 结果经 effects 或结果流交给发起页面（参考 `UserAccountViewModel`）。
- 需要 Context 时注入 `@ApplicationContext context: Context`；需要进程级状态时注入 `AppSession`（如 `appSession.csrfToken.value`）。
- 需要 Context 的 Route 层 IO（如 `DownloadRoute` 删除 SAF 目录）下沉到 VM，由 VM 持有 `@ApplicationContext`。
- 网络列表分页追加时应按稳定业务键去重，例如 `videoCode`、`listCode`、`id`（`PagedListLoader.ofItems` 的 `key` 参数已内置）。
- 登录用户相关页面先检查 `Preferences.isAlreadyLogin` 和 `Preferences.savedUserId`。
- 先赋值再调用式的可变字段（如 `viewModel.code = xxx` 后再调方法）改为方法参数；页面级可观察状态放 `StateFlow`，派生值用 `get()` 从状态计算（如 `CommentViewModel.currentUserId`）。
- 缓存按 key 存 `PageStateCache`（LRU），不用裸 `LinkedHashMap`。

依赖注入（Hilt）：

- ViewModel 一律 `@HiltViewModel` + `@Inject constructor`，依赖走构造注入；页面用 `hiltViewModel()` 获取，跨页面共享时传 `viewModelStoreOwner = activity`（如预览页与评论页共用 `CommentViewModel`）。
- 进程级状态在 `logic/session/AppSession`（`@Singleton`），页面经 `MainActivity.appSession` 访问；`AppSettingsStore` / `SessionStore` 由 `di/AppModule` 提供。
- 不要把 `@HiltViewModel` 注入到别的类里；子 ViewModel 直接由页面各自获取（`FavSubViewModel` / `WatchLaterSubViewModel`）。
- Gradle：KSP 与 Hilt 插件必须在根项目同一作用域声明；`hilt.enableAggregatingTask=false`、`ksp.incremental=false` 是 Windows 跨盘符下的必要设置。
- WorkManager 为按需初始化（Manifest 移除默认初始化器），`@HiltWorker` 配合 `HanimeApplication` 的 `Configuration.Provider`；Application 注入期间不要触碰 `WorkManager.getInstance`（`AppSession.init` 已延后到下一条主线程消息）。

典型文件：

- `ui/search/viewmodel/SearchViewModel.kt`
- `ui/video/viewmodel/VideoViewModel.kt`
- `ui/comment/viewmodel/CommentViewModel.kt`
- `ui/download/viewmodel/DownloadViewModel.kt`
- `ui/settings/viewmodel/HomeSettingsViewModel.kt`
- `ui/playlist/viewmodel/MyPlayListViewModel.kt`
- `ui/library/viewmodel/OnlineWatchHistoryViewModel.kt`
- `ui/creatorcenter/viewmodel/CreatorCenterViewModel.kt`
- `ui/account/viewmodel/UserAccountViewModel.kt`
- `ui/viewmodel/UiEffect.kt`
- `ui/viewmodel/PagedListLoader.kt`

### 数据层

数据层由 `NetworkRepo`、`DatabaseRepo`、`AnnouncementRepo`、`Parser`、Retrofit Service 和 Room DAO 组成。

网络数据流：

```text
ViewModel -> NetworkRepo -> HanimeNetwork Service -> Parser -> PageState -> ViewModel
```

本地数据流：

```text
ViewModel / Worker / Widget -> DatabaseRepo -> Room DAO -> Flow / suspend result
```

关键文件：

- `logic/NetworkRepo.kt`
- `logic/DatabaseRepo.kt`
- `logic/AnnouncementRepo.kt`
- `logic/Parser.kt`
- `logic/network/HanimeNetwork.kt`
- `logic/network/ServiceCreator.kt`
- `logic/network/service/HanimeBaseService.kt`
- `logic/network/service/HanimeMyListService.kt`
- `logic/network/service/HanimeCommentService.kt`
- `logic/dao/HistoryDatabase.kt`
- `logic/dao/DownloadDatabase.kt`
- `logic/dao/MiscellanyDatabase.kt`
- `logic/dao/CheckInRecordDatabase.kt`

## 4. 状态模型与状态载体白名单

页面状态统一为 `PageState<T>`（`logic/state/PageState.kt`），分页列表的载荷为 `PagedList<T>`（`logic/state/PagedList.kt`）：

- `Loading`：首次加载，手里没有数据。
- `Success`：有数据；分页场景下 `isNextPageLoading` / `isRefreshing` 描述后续动作，`hasMore` 表示是否还有下一页。
- `NoMoreData`：分页已到底。
- `Empty`：加载成功但没有内容。
- `Error`：加载失败；`cachedInfo` 非空表示仍可展示旧数据。

UI 统一经 `ui/component/PageContent` 消费，分页页脚用 `ui/component/LoadMoreFooter`。UI 层不要根据异常类型硬编码网络逻辑，异常映射应在 `NetworkRepo` 或 Parser 侧完成。

允许的状态载体（白名单）：

| 载体 | 用途 | 禁止用于 |
|---|---|---|
| `StateFlow<UiState>` / `StateFlow<PageState<PagedList<T>>>` | 页面可观察状态 | — |
| `SharedFlow<UiEffect>`（VM 内 `MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)`） | 一次性 UI 效果：Toast 文案、带操作提示、页面重建、滚动复位 | 承载网络请求结果供页面渲染 |
| 结果流 `SharedFlow<PageState<R>>`（`UserAccountViewModel` / `CommentViewModel` 模板） | 写操作结果交给发起页面消费 | 跨页面传递 |
| `suspend fun` 返回值 | 写操作 / 查询结果直接交给调用方（如 `VideoViewModel.findDownloadedHanime`） | 跨页面 |
| `remember` / `rememberSaveable` | 纯 UI 临时状态：输入框、折叠、滚动、对话框 sealed 状态 | 业务数据、登录态、偏好副本、`var showXxx by remember` 布尔开关 |
| `SavedStateHandle` | 进程重建后需要保留的页面参数（如 `SearchViewModel.hideWatched`） | 持久化 |
| `AppSettingsStore` / `SessionStore` | 设置与登录态的唯一持久化入口 | 直接 `DataStore` 文件读写 |
| `AppSession` | 进程级运行时状态：`csrfToken: StateFlow<String?>`、`versionFlow`、`runningWorkInfoCountFlow` | 页面 UI 状态 |
| `PageStateCache<K, V>`（`logic/state/PageStateCache.kt`） | 按 key 的页结果缓存，LRU 上限 32 | 跨进程 |

## 5. 导航架构

主导航基于 Navigation 3：`ui/navigation/MainNavHost.kt` 用 `NavDisplay` 承载 `MainRoutes.kt` 中的 typed routes；`ui/navigation/Nav3Navigator.kt` 定义 `Navigator`（`navigate` / `navigateSafely` / `goBack`）与 `NavigationState`，`navigateTopLevelDestination` 是 `MainNavigationActions.kt` 上的扩展。

关键文件：

- `ui/navigation/MainRoutes.kt`
- `ui/navigation/MainNavHost.kt`
- `ui/navigation/MainNavigationActions.kt`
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

- 普通跳转使用 `navigator.navigateSafely(...)`，避免快速点击重复入栈。
- 页面间只传递路由必要参数，不传大对象。
- 复杂搜索参数通过 JSON 字符串承载，进入 `SearchRouteScreen` 后再灌入 `SearchViewModel`。
- 视频本地文件播放使用 `VideoRoute(videoCode = "-1", localUri = uri)` 这一路径。
- 每个 `*Route.kt` 自取 ViewModel；需要跨路由共享的 VM 用 `hiltViewModel(viewModelStoreOwner = activity)`。

## 6. 搜索和分页列表

搜索入口：

- 首页搜索框进入 `SearchRoute(query = keyword)`。
- 标签点击进入 `SearchRoute(query = tag)`。
- 高级搜索进入 `SearchRoute(advancedSearchJson = json)`。
- 详情页作者区域会同时传入 `query = artist.name` 和高级搜索 JSON，以保证搜索框填充并自动搜索。

`SearchScreen` 支持：

- `initialQuery` 自动填充、初始关键词自动搜索、高级搜索条件自动搜索。
- 高级搜索面板触发的新搜索由 `SearchViewModel.triggerNewSearch()` 直接发起请求，页面只响应 `SearchEffect.NewSearchStarted` 同步输入框并回到顶部。
- 搜索历史建议、下拉刷新和加载更多；`hideWatched` 保存在 `SavedStateHandle` 并以 `StateFlow` 暴露。

### 分页列表：`PagedListLoader`

`ui/viewmodel/PagedListLoader.kt` 是全项目唯一的分页状态机。列表型载荷用工厂 `PagedListLoader.ofItems(...)`：

```kotlin
private val loader = PagedListLoader.ofItems(
    scope = viewModelScope,
    key = HanimeInfo::videoCode,                         // 翻页边界重叠时按此去重
    fetch = { page -> NetworkRepo.getMyListItems(userId, listType, page) },
    items = { it.hanimeInfo },
    wrap = { accumulated, incoming -> incoming.copy(hanimeInfo = accumulated) },
    totalPages = { it.maxPage },
    onPageLoaded = { _, info -> onPageLoaded(info) },     // 例如记录 csrfToken
    onUserRefreshFinished = { _effects.emitRefreshResult(it) }, // 用户主动刷新的 Toast 反馈
)
val itemsState: StateFlow<PageState<PagedList<...>>> get() = loader.state
```

行为约定：

- `refresh(keepCache = true)`：已有数据时保留内容并置 `isRefreshing`，有请求在飞则忽略；`keepCache = false` 丢弃现有内容重来（换了查询条件或目标），即使有请求在飞也直接打断。
- `loadMore()`：按 `PagedList.page + 1` 追加，`canLoadMore` 为 false 时忽略。
- `goToPage(page, keepVisible)`：分页模式翻页，`keepVisible = true` 时旧页保持可见直到新页到达。
- `clear()`：清空状态（登出 / 切换账号）。
- 刷新 / 翻页 / 追加的合并、去重、`hasMore`、`totalPages` 只在 loader 内实现，VM 不手写。
- 「用户主动刷新」的反馈通过 `onUserRefreshFinished(Boolean)` 回调交给 VM 发 `UiEffect`，loader 不弹 Toast。
- 非列表型载荷（如评论回复）直接用构造函数并提供自定义 `merge`。

分页列表去重规则：

- 视频列表按 `HanimeInfo.videoCode` 去重。
- 播放列表按 `Playlists.Playlist.listCode` 去重。
- 上传中 / 已上传列表按各自 `videoCode` 去重。
- 评论列表使用评论模型提供的 `stableKey`。

原因：Compose `Lazy*` 使用 `key = { ... }` 时，数据源中出现重复 key 会直接抛出：

```text
java.lang.IllegalArgumentException: Key "xxxx" was already used.
```

### 页结果缓存

按 key 缓存页结果用 `PageStateCache<K, V>`（`logic/state/PageStateCache.kt`，LRU 32），如 `GetchuPreviewViewModel` 的预览 / 详情缓存与 `PreviewViewModel` 的月预览缓存。派生流按 key 复用，不要在组合中每次新建 `stateIn`。

## 7. 视频页架构

视频页由路由、Host、播放器、Tab 内容和详情内容协作完成。

关键文件：

- `ui/video/VideoRoute.kt`
- `ui/video/screen/VideoRouteHostScreen.kt`
- `ui/video/screen/VideoCollapsingHeader.kt`
- `ui/video/screen/VideoRouteContent.kt`
- `ui/video/screen/VideoTabsContent.kt`
- `ui/video/screen/VideoIntroductionScreen.kt`
- `ui/comment/screen/CommentScreen.kt`
- `ui/comment/screen/ChildCommentScreen.kt`
- `ui/video/screen/VideoRouteActions.kt`
- `ui/video/viewmodel/VideoViewModel.kt`

主要状态：

- `hanimeVideoStateFlow`：视频加载状态。
- `hanimeVideoFlow`：当前视频数据；切换影片版本时只更新其中的 `videoUrls` / `currentVersionKey`（见 §8.7），不重发加载状态。
- `videoHostUiStateFlow`（`VideoViewModel.VideoHostUiState`）：Tab、AppBar、PIP、播放器高度、评论角标、是否内嵌相关影片等 UI 状态。
- `videoIntroUiStateMap`：按 `videoCode` 记录系列列表与简介列表的滚动位置。
- `effects`：写操作结果（清单 / 关键帧 / 快速打卡）以 `UiEffect.Toast` 发出，由 `VideoRouteHostScreen` 的 `UiEffectHost` 展示；`CommentViewModel.effects` 同样在宿主收集。
- 宿主对话框统一为 `HostDialog` sealed 状态（添加 / 编辑 / 删除关键帧、下载权限设置）。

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

评论：

- 评论目标 `videoCode` 由页面传入 `CommentViewModel` 方法，VM 不保存「当前 code」字段。
- 主评论列表的举报结果流为 `merge(页面本地流, viewModel.reportMessage)`；点赞结果经 `commentLikeStateFlow` 回到页面后再发 `UiEffect`。
- 新番预告与评论页通过 `PreviewCommentPrefetcher` 共享一个 Activity 作用域的 `CommentViewModel`，预取器默认走 `getCommentIfNeeded`，只有用户主动重试才强制刷新。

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
    ├── PlayerSideSheets.kt    气泡弹窗（倍速/清晰度/超分/版本）+ 关键帧侧栏
    ├── PlayerGestureIndicator.kt  音量/亮度/进度手势指示浮层
    └── KeyframeCountdown.kt   关键 H 帧倒计时

ui/video/screen/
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
- 收编音频焦点（`AUDIOFOCUS_GAIN_TRANSIENT`，丢失暂停、恢复续播）、非 WiFi 流量确认（`RequestWifiConfirmation` 事件交页面，由 `HanimeVideoPlayer` 内的 `ConfirmDialog` 状态驱动）、观看历史进度恢复（>5s 且允许恢复时自动 seek 并提示「从头开始」）、长按倍速（临时 ×N，抬起恢复）。
- 换清晰度 = 释放重建内核 + `startPositionMs` 保持进度；旧值 `MediaPlayer` 内核回落 ExoPlayer。
- 换版本（同一影片的「通常版 / 全裸版…」）= `switchVideoUrls` 整体替换清晰度 → 链接映射：已起播时同换清晰度，暂停态以 `startPaused` 重建并在 `onPrepared` 回到暂停态（内核以暂停方式就绪时不会再上报 `onPlaying`）；未起播 / 已播完 / 出错时回到 IDLE 并按新链接重新预加载，不自动起播。

### 8.4 视频 Surface（surface/PlayerSurface.kt）

`rememberMovablePlayerSurface` 返回一个 `movableContentOf`，在「折叠头部小窗 / 全屏覆盖层 / 平板分栏左栏」之间移动时复用同一个 `TextureView` 实例，播放不中断：

- `onSurfaceTextureDestroyed` 返回 `false`，纹理由本层持有不释放；
- 跨容器移动后系统回调新的 `onSurfaceTextureAvailable` 时，把保留的旧纹理 `setSurfaceTexture` 塞回去，渲染管线无缝衔接。

渲染层在 `HanimeVideoPlayer` 内部**始终按视频宽高比居中**（`aspectRatio(matchHeightConstraintsFirst = ratio < 1)`）——直连 Surface 不会自动 letterbox，无此约束会在全屏切换后拉伸画面。

### 8.5 播放器 UI（video/）

`HanimeVideoPlayer` 自底向上分层：渲染层（比例约束）→ 海报层 → 手势层（`Modifier.playerGestures`）→ 控件层（顶栏/底栏/中键/锁/倒计时/迷你进度条）→ 浮层（手势指示、从头开始、重试）→ 气泡弹窗。

手势层迁移自旧版 `HJzvdStd.onTouch` 全部行为：单击切换控件、双击播放暂停、长按临时倍速（触觉反馈）、横滑调进度（灵敏度可调、越界钳制、ERROR 态禁用）、左半屏竖滑亮度、右半屏竖滑音量。两个要点：

- **消费让位**：拖动中若事件被子组件（弹窗列表、进度条）消费（`change.isConsumed`），手势立即放弃，否则拖列表仍会触发音量/亮度。
- 倍速/清晰度/超分/版本弹窗为**锚定气泡**（对话泡 + 指向按钮的三角，按锚点坐标与方向定位、水平钳制在播放器内），弹出期间控件保持显示；关键帧列表内容长，仍用右侧滑入面板。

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

换版本（同一影片的通常版 / 全裸版…，站点 `#variation-switcher-bar`）：

```text
底栏版本胶囊 → 版本气泡 → onSwitchVersion(index)
→ VideoViewModel.switchVersion(key)：只替换 hanimeVideoFlow 里的 videoUrls / currentVersionKey
→ VideoRouteHostScreen 以 hanimeVideoFlow.videoUrls 为 key 的 LaunchedEffect 感知变化
→ controller.switchVideoUrls(videoUrls)：映射与当前相同则直接返回（首次加载与 setMedia 重复），
   否则按当前状态换源（保留进度 / 暂停态保持暂停 / 未起播重新预加载）
```

版本数据由 `Parser.parseVideoVersions` 从页尾脚本的 `playbackVersions` 解析（仅多版本影片非空），下载沿用 `hanimeVideoFlow.videoUrls`，因此下载到的是当前选中的版本。

进入/退出全屏：

```text
enterFullscreen → movable Surface 移至覆盖层 → 隐藏系统栏 → 锁方向
exitFullscreen  → movable Surface 移回头部小窗 → 恢复系统栏/亮度/方向
```

### 8.8 约定与常见坑

- 画质信息由 `HanimeResolution` 按视频高度解析（站点 `<source size="2160">` → `4K`），输出始终按高度从高到低排序，新增分辨率无需改解析逻辑；解析结果交给 `controller.setMedia`，播放器 UI 状态不写入网络模型，统一经 `HanimePlayerController` 状态流。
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

- `ui/download/screen/DownloadScreen.kt`
- `ui/download/screen/DownloadingScreen.kt`
- `ui/download/screen/DownloadedScreen.kt`
- `ui/download/viewmodel/DownloadViewModel.kt`
- `worker/HanimeDownloadManager.kt`
- `worker/HanimeDownloadWorker.kt`
- `logic/entity/download/HanimeDownloadEntity.kt`
- `logic/entity/download/DownloadGroupEntity.kt`
- `logic/dao/download/HanimeDownloadDao.kt`
- `logic/dao/DownloadDatabase.kt`

下载数据流：

```text
DownloadScreen -> DownloadViewModel -> HanimeDownloadManager -> WorkManager -> HanimeDownloadWorker(@HiltWorker) -> DownloadDatabase -> Flow -> UI
```

设计要点：

- 长任务交给 WorkManager，避免 Activity 生命周期影响下载；Worker 为 `@HiltWorker`，由 `HanimeApplication` 的 `HiltWorkerFactory` 创建。
- 下载进度落库，UI 通过数据库 Flow 获得刷新。
- 前台服务通知由 Worker 维护。
- 下载目录通过 SAF 相关工具处理，避免直接依赖旧外部存储权限。
- 下载完成后可走本地播放路径进入视频页。
- 删除下载项（含 SAF / 私有目录的媒体文件）与「扫描下载目录并导入」的编排在 `DownloadViewModel`（`deleteDownload` / `importDownloaded` + `ImportState`），`DownloadRoute` 只消费状态并弹出进度 / 结果对话框。
- 下载分组增删改的 Toast 由 VM 在落库后发 `UiEffect`，页面不做乐观提示。

性能注意：

- 下载进度不应过于频繁落库，否则多个任务同时下载时会造成数据库和 UI 刷新压力。
- 更新间隔应在「进度实时性」和「数据库写入频率」之间折中。

## 10. 本地数据库

Room 主要用于：

- 播放历史。
- 搜索历史。
- 高级搜索历史。
- 下载任务和下载分组。
- 共享/自定义关键 H 帧。
- 健康打卡记录。

关键入口：

- `logic/DatabaseRepo.kt`（子对象：`HKeyframe`、`SearchHistory`、`HanimeAdvancedSearchRepo`、`WatchHistory`、`CheckInRecord`、`HanimeDownload`）
- `logic/dao/HistoryDatabase.kt`
- `logic/dao/DownloadDatabase.kt`
- `logic/dao/MiscellanyDatabase.kt`
- `logic/dao/CheckInRecordDatabase.kt`

约定：

- UI 与 ViewModel 都不直接访问 DAO，统一经 `DatabaseRepo` 的子对象（签到库为 `DatabaseRepo.CheckInRecord`，Widget 亦然）；需要批量写入的导入流程通过 `DatabaseRepo.HanimeDownload.dao` 取 DAO。
- 跨页面复用的数据库操作集中到 `DatabaseRepo`。
- 高频写入要评估 Flow 回调频率和 UI 刷新成本。

## 11. 网络和解析

网络层入口：

- `NetworkRepo`：业务方法入口，统一包装状态。
- `HanimeNetwork`：Retrofit Service 聚合。
- `ServiceCreator`：OkHttp/Retrofit 创建（仍读取 `Preferences` 同步快照，`HANIME_BASE_URL` 等顶层常量为启动时快照，切换域名后依赖重启生效）。
- `Parser`：HTML/JSON 转领域模型。

拦截器和辅助：

- `CloudflareInterceptor`
- `UserAgentInterceptor`
- `SpeedLimitInterceptor`
- `UrlLoggingInterceptor`
- `HCookieJar`
- `HDns`
- `GitHubDns`
- `HProxySelector`（`@Inject constructor(AppSettingsStore)`，随设置变化重建网络栈时调用 `HProxySelector.rebuildNetwork()`）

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
- 写操作的埋点用 `HAnalytics.logResult(eventName, state, params...)`：成功记 `success`，失败记 `failure` 并附带原因，不要手写两份 `logEvent`。

### 更新链路（GitHub）

更新完全依赖 GitHub，因此必须把「限额耗尽 / 密钥失效 / 权限不足 / Artifact 过期 / 网络异常」
区分开，而不是一律报「更新失败」。

相关文件：

- `logic/network/HUpdater.kt`：版本检查与安装包下载。
- `logic/network/GitHubErrorMapper.kt`：HTTP 响应 → `HUpdaterException` 的分类映射。
- `logic/exception/HUpdaterException.kt`：分类异常 + 对应的可展示文案。
- `worker/HUpdateWorker.kt`：下载通知与失败提示（`@HiltWorker`）。
- `logic/network/Versions.kt`：版本比较与安装包落盘位置。
- `logic/session/AppSession.kt`：`versionFlow`、`showUpdateDialogIfAvailable()`，页面经 `MainActivity.appSession` 读取。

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
- `ui/account/screen/AccountScreen.kt`
- `ui/account/screen/AvatarCropScreen.kt`
- `ui/account/viewmodel/UserAccountViewModel.kt`

关键点：

- 登录态（cookie / userId）保存在 `SessionState`（`logic/prefs/SessionState.kt`），经 `AppDataStore.session` 读写；登出调用 `AppDataStore.logout()` 整体清空。同步读取走 `Preferences.isAlreadyLogin` / `Preferences.savedUserId`。
- 手动 Cookie 输入用于绕过无法自动登录或 WebView 登录失败的情况。
- Cloudflare 页面和拦截器用于处理访问保护导致的请求失败。
- 账号信息修改、密码修改、头像上传都通过 `HanimeMyListService` 和 `NetworkRepo` 包装，结果经 `UserAccountViewModel` 的 `actionFlow` 模板交给页面。

## 13. 公告系统与管理端

公告系统分为应用侧展示和管理端写入两部分。

关键文件：

- `logic/AnnouncementRepo.kt`
- `logic/model/Announcement.kt`
- `ui/home/viewmodel/HomePageViewModel.kt`
- `ui/home/screen/HomePageScreen.kt`
- `ui/announcement/AnnouncementCard.kt`
- `ui/announcement/AnnouncementDialog.kt`
- `docs/HanimeAnnouncementManagerWebUI/HanimeAnnouncementManager.html`
- `docs/HanimeAnnouncementManagerWebUI/PermitAdmin.py`

应用侧链路：

- `AnnouncementRepo.fetchActiveAnnouncements()` 从 Firebase Realtime Database 的 `announcements` 节点读取公告；用户关闭公告后 24 小时内（`AppSettings.misc.announcementDismissTime`）直接返回空列表，读取失败也容错返回空列表。
- 只有 `isActive = true` 的公告会参与展示，按 `priority` 排序。
- `HomePageViewModel.fetchAnnouncementsFromFirebase()` 只是带超时地调用上面的仓库，不再直接持有 `FirebaseDatabase`。
- 首页通过公告卡片展示公告列表；点击公告后进入 `AnnouncementDialog`，可查看标题、正文、时间、图片和按钮文案。
- 用户关闭公告后，`HomePageViewModel.dismissAnnouncements()` 写入 `announcementDismissTime` 并清空当前公告。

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

## 14. 设置体系与偏好存储

设置页采用 Compose + typed routes。

关键文件：

- `ui/navigation/settings/SettingsRoutes.kt`
- `ui/navigation/settings/SettingsNavHost.kt`
- `ui/settings/HomeSettingsRoute.kt`
- `ui/settings/NetworkSettingsRoute.kt`
- `ui/settings/DownloadSettingsRoute.kt`
- `ui/settings/HKeyframesSettingsRoute.kt`
- `ui/settings/viewmodel/HomeSettingsViewModel.kt`
- `ui/settings/viewmodel/SettingsViewModel.kt`
- `ui/settings/screen/HomeSettingsScreen.kt`
- `ui/settings/screen/PlayerSettingsScreen.kt`
- `ui/settings/screen/MpvPlayerSettingsScreen.kt`
- `ui/settings/screen/DownloadSettingsScreen.kt`
- `ui/settings/screen/NetworkSettingsScreen.kt`
- `ui/settings/screen/HKeyframeSettingsScreen.kt`

偏好存储（Serialization DataStore）：

- `logic/prefs/AppSettings.kt`：类型化设置模型，按设置页分组；新增字段必须给默认值，改名用 `@SerialName` 保留旧名。
- `logic/prefs/SessionState.kt`：登录态（cookie / userId），登出时整体清空。
- `logic/prefs/AppDataStore.kt`：DataStore 实例与 store（`AppSettingsStore` / `SessionStore` 都继承 `DataStoreHolder<T>`）。`update{}` 挂起直到写入完成（读己之写）；`set{}` 同步更新内存快照、异步落盘（同 SharedPreferences.apply）；`snapshot` 在首个快照写入内存前会等待。首个快照由 `HInitializer`（androidx.startup，早于 Application.onCreate）在 IO 协程预加载，`BaseActivity.attachBaseContext` 调 `ensureLoaded()` 保证组合前已写入内存，供 `AppLocale.wrap()` 与网络拦截器同步读取。非主进程（如崩溃查看器 `:crashx_error`）`init` 只创建临时文件占位的 store，保证 Hilt 注入能完成。
- `logic/prefs/LegacySettingsMigration.kt`：旧 SharedPreferences 键名与一次性迁移（`LegacySettingsMigration` / `LegacySessionMigration`，仅在 json 不存在时执行，两个 store 首读成功后统一删除旧文件）；旧版备份文件的键值表导入复用同一张映射。
- `logic/BackupManager.kt`：备份 v2 导出 `AppSettings` + `SessionState`（含登录态），导入兼容 v1 键值表格式；导入成功后页面经 `HomeSettingsViewModel.Effect.BackupImported` 调用 `activity.recreate()`。
- `Preferences.kt`：只读门面，所有 getter 读同步快照。

约定：

- 读设置走 `Preferences.xxx`（同步快照）或 `AppDataStore.settings.state`（可观察）；写设置一律 `AppDataStore.settings.update / set`，不要给 `Preferences` 加可写属性。
- 业务代码禁止 `runBlocking`；字符串键只允许出现在 `LegacySettingsMigration.kt`。
- UI 设置页只负责展示和修改偏好，不直接散落业务逻辑；与播放器、网络、下载有关的设置要同步检查对应模块读取点。
- 新增设置项的步骤：`AppSettings` 加字段（带默认值）→ 需要时在 `Preferences` 加只读 getter → 设置页开关写 `AppDataStore.settings.set { it.copy(...) }` → 业务读取点改读新字段。备份自动包含新字段，无需改 `BackupManager`。

## 15. 共享关键 H 帧

共享关键 H 帧仍使用 assets 中的 JSON 文件作为输入。

关键文件：

- `app/src/main/assets/h_keyframes/`
- `app/src/main/assets/h_keyframes/README.md`
- `logic/entity/HKeyframeEntity.kt`
- `logic/dao/HKeyframeDao.kt`
- `logic/DatabaseRepo.kt`
- `ui/settings/screen/HKeyframesScreen.kt`
- `ui/settings/screen/SharedHKeyframesScreen.kt`
- `ui/settings/HKeyframesSettingsRoute.kt`
- `ui/settings/viewmodel/SettingsViewModel.kt`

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

关键帧的增删改由 `SettingsViewModel` 调 `DatabaseRepo.HKeyframe`，落库后以 `UiEffect.Toast` 反馈，页面不提前提示。

## 16. Compose 列表封装

项目提供了 `ui/component/list/lazy/AnimatedLazy.kt` 封装：

- `LazyColumn`
- `LazyRow`
- `LazyVerticalGrid`
- `AnimatedLazyListScope`
- `AnimatedLazyGridScope`

目的：

- 尽量兼容原生 Lazy API 的常用调用方式。
- 为列表 item 提供轻量入场动画（淡入 + 轻微缩放，前几项错开）。
- 在全项目保持较一致的列表观感。

注意：

- 全项目列表统一使用这套封装；不要在同一页面混用 Foundation 版 `LazyColumn` 与 `Modifier.animateItem()`。曾评估用 `animateItem` 替换：它只有淡入、没有缩放，且会额外引入删除 / 位移过渡，观感不如现版本，已决定保留此实现。
- 它不会替代 Compose 对 key 唯一性的要求。
- 使用 `items(list, key = { ... })` 时，调用方仍必须保证 key 唯一。
- 网络分页列表优先在 ViewModel 层去重，不建议在 UI 层临时过滤后再展示，除非数据源来自单次接口且不参与后续业务逻辑。
- 播放页列表须关闭入场动画（`enableItemAnimation = false`，见 §8.8）。

## 17. 反馈通道

两条通道、一个视觉家族；Snackbar 体系已整体移除，不要重新引入第三套反馈系统。

| 通道 | 性质 | 用法 |
|---|---|---|
| `GlobalToasts.show(message, level, durationMillis, icon, position)`（`ui/component/feedback/GlobalToast.kt`） | 被动通知，窗口不可触摸、无按钮 | 页面层直接调用，例如校验失败、刷新结果 |
| `ActionPrompts.show(message, actionLabel, durationMillis = LONG_DURATION_MILLIS, onAction)`（`ui/component/feedback/ActionPrompts.kt`） | 必须带且只带一个操作的提示；底部非焦点 `Popup`，卡片可触摸、卡外触摸穿透，单槽新者替换 | 页面层调用；当前唯一调用点是 `MainActivity.showClipboardLinkPrompt` |

ViewModel 不直接调用上面两者，改为发 `UiEffect`（`ui/viewmodel/UiEffect.kt`）：

```kotlin
private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
val effects: SharedFlow<UiEffect> = _effects.asSharedFlow()

_effects.tryEmit(UiEffect.Toast(R.string.add_success, GlobalToasts.ToastLevel.SUCCESS))
```

页面用 `UiEffectHost`（`ui/component/feedback/UiEffectHost.kt`）收集，页面处于 `STARTED` 以上时才消费；`UiEffect.Toast` 自动展示，页面专属效果通过 `onEffect` 处理：

```kotlin
UiEffectHost(effects = viewModel.effects) { effect ->
    if (effect is HomeSettingsViewModel.Effect.BackupImported) activity.recreate()
}
```

页面专属效果实现 `UiEffect`（如 `SearchViewModel.SearchEffect.NewSearchStarted`）。列表「用户主动刷新」的反馈由 `PagedListLoader.onUserRefreshFinished` 经 `_effects.emitRefreshResult(it)` 发出。

写操作反馈一律结果驱动：先发请求，成功 / 失败后再提示，不做乐观 Toast（下载分组、关键帧、签到清除均已按此实现）。

## 18. 对话框状态与原语

对话框可见性用**每页一个 sealed 状态**，不用布尔开关：

```kotlin
private sealed interface DownloadDialog {
    data class DeleteVideoConfirm(val video: VideoWithCategories) : DownloadDialog
    data object ImportDownloadedConfirm : DownloadDialog
}
var dialog by remember { mutableStateOf<DownloadDialog?>(null) }
```

- 需要跨配置变更保留的场景（设置页编辑类对话框、观看历史）用 `rememberSaveable` + `@Parcelize` 的 sealed 接口与 `data object`。
- 禁止 `var showXxx by remember { mutableStateOf(false) }`；纯 UI 可见性（搜索栏、排序菜单、播放器控件）也用 `xxxVisible` / `xxxExpanded` 命名，不要以 `show` 开头。
- 带载荷的对话框用 `data class` 承载（要删除的项、要编辑的关键帧），不要另开一个 `pendingXxx` 变量。

对话框原语（`ui/component/`）：

| 原语 | 用途 |
|---|---|
| `ConfirmDialog` | 标题 + 文案或自定义 `content` + 确认 / 取消；`confirmText` / `dismissText` 任一可为 null，`confirmEnabled` 控制确认可用 |
| `TripleButtonDialog` | 正向 / 反向 / 中性三按钮，任一可空；用于「是的 / 不要 / 转到官方」「重置 / 取消 / 保存」这类第三操作 |
| `InfoDialog` | 单按钮说明，支持自定义 `content` |
| `ChoiceDialog` / `NetworkChoiceDialog` | 单选列表 |
| `TextInputDialog` | 多字段文本输入 |
| `PermissionSettingsDialog` | 引导去系统设置开权限 |
| `UpdateDialog` / `UsageNoticeDialog` / `LicenseDialog` | 更新、使用须知、开源许可 |

- 自定义 `content` 自己决定滚动（`heightIn(max = ...) + verticalScroll`），`ConfirmDialog` / `InfoDialog` 只对 `message` 套 `DialogBody`；不要再给带 `verticalScroll` 的内容套一层 `DialogBody`，嵌套滚动会以无限高约束崩溃。
- 第三种操作不要再塞进正文 `TextButton`，用 `TripleButtonDialog`。
- 没有按钮的进度弹窗（下载导入进度）可直接用 `AlertDialog`，需注释原因；全项目仅两处。
- `GlobalDialogs.show`（`ui/component/dialog/GlobalDialogHost.kt`）只允许两处：`util/net/Permissions.kt` 的权限说明（非 Composable 的 Context 扩展、需挂起等结果）和 `HCacheManager.showSwitchDialog`（长文案保存失败）。新增调用必须注释说明为何不能走页面状态。

## 19. 依赖注入边界与静态访问白名单

构造注入的范围：

- ViewModel：`@HiltViewModel` + `@Inject constructor`，可注入 `AppSession`、`@ApplicationContext Context`、`SavedStateHandle` 及其它 VM 不可注入。
- Worker：`@HiltWorker` + `@AssistedInject constructor(@Assisted context, @Assisted params)`，其余依赖正常注入。
- Application / Activity：`@HiltAndroidApp` / `@AndroidEntryPoint`；`MainActivity` 注入 `AppSession` 并以 `appSession` 暴露给页面。
- `di/AppModule.kt` 只提供 `AppSettingsStore`、`SessionStore`、`@ApplicationScope CoroutineScope`；两个 store 的提供方会先调用 `AppDataStore.init(context)`（幂等）。

允许以 `object` 静态访问（无状态门面或进程级单例，不必为了注入而改 class）：

- 数据：`NetworkRepo`、`DatabaseRepo`、`AnnouncementRepo`、`Parser`、`HanimeNetwork`、`ServiceCreator`、`HCacheManager`、`BackupManager`、`SafFileManager`。
- 存储：`AppDataStore`（`settings` / `session`）、`Preferences`（只读）。
- 运行时：`AppDataStore.init / ensureLoaded`、`AppDataStore.logout()`；进程级状态经注入的 `AppSession` 访问，不提供静态入口。
- 后台：`HanimeDownloadManager`、`PreviewCommentPrefetcher`。
- 反馈：`GlobalToasts`、`ActionPrompts`、`GlobalDialogs`（受限，见 §18）。
- 其它：`HAnalytics`、`HProxySelector.rebuildNetwork()`、`HanimeNetwork.rebuildNetwork()`。

边界约定：

- `*Route.kt` 不写 `scope.launch(Dispatchers.IO)`；IO 与编排下沉到 VM（`DownloadViewModel.deleteDownload / importDownloaded`、`HomeSettingsViewModel.exportBackup / importBackup / clearCache`）。
- `ui/` 下不出现 `Database.instance` / `getDatabase` / DAO 类型；数据访问只经 `DatabaseRepo`。
- 不要把 `@HiltViewModel` 注入到另一个类；跨页面共享 VM 用 `hiltViewModel(viewModelStoreOwner = activity)`。
- Gradle：KSP 与 Hilt 插件在根项目同一作用域声明；`hilt.enableAggregatingTask = false`、`ksp.incremental = false`（Windows 跨盘符下必需）。
- WorkManager 按需初始化：Manifest 已移除 `WorkManagerInitializer`，`HanimeApplication` 实现 `Configuration.Provider`；Application 注入期间（`@Inject` 字段尚未就绪）不要调用 `WorkManager.getInstance`。

## 20. 构建和版本

关键文件：

- `settings.gradle.kts`
- `build.gradle.kts`
- `app/build.gradle.kts`
- `gradle.properties`
- `gradle/libs.versions.toml`
- `buildSrc/src/main/java/Config.kt`

当前构建特征：

- `compileSdk=37`，`minSdk=27`，`targetSdk=37`，Java 21。
- Kotlin 2.4.x、AGP 9.3.x、KSP、Hilt 2.60.x + androidx.hilt 1.4.x、Navigation 3、Compose BOM 2026.08.x、Material 3 1.5.x beta。
- Compose Compiler 插件随 Kotlin 版本。
- Release 默认启用混淆和资源压缩；Release 只打 `arm64-v8a` ABI split。
- APK 文件名格式：`Han1meViewer-v{versionName}.apk`。
- Debug 包 `versionCode` 固定为 1；设备上装过 CI 包（`versionCode` 形如 `yyMMddHH`）时需 `adb install -r -d` 允许降级。

本地常用验证：

```powershell
.\gradlew.bat :app:compileDebugKotlin
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:minifyReleaseWithR8   # 改动 Hilt / Room / 反射相关代码后验证混淆
```

提交前建议至少运行：

```powershell
.\gradlew.bat :app:compileDebugKotlin
```

## 21. 开发约定

代码约定：

- 优先做最小正确修改；新 UI 优先使用 Compose。
- 页面状态用 `StateFlow`，一次性效果用 `SharedFlow<UiEffect>`；状态载体只能用 §4 白名单里的几种。
- 网络和数据库访问不写进 Composable，也不写进 `*Route.kt`。
- 列表分页用 `PagedListLoader`，合并要去重。
- 反馈走 §17 的两条通道；VM 不直接弹 Toast。
- 对话框走 §18 的 sealed 状态与原语。
- 注释只写在关键处（原因、坑、约定），不写复述代码的注释。
- 文本文件工作区行尾使用 CRLF，文件末尾保留一个换行符。

排查问题时优先看：

- 页面是否重复触发网络请求（`LaunchedEffect` 的 key 是否稳定）。
- ViewModel 是否在 Loading 状态下清空了不该清空的列表（`refresh(keepCache)` 语义）。
- `Lazy*` key 是否唯一。
- `UiEffectHost` 是否放在了收集页面（效果是 `SharedFlow`，没有订阅者时 `tryEmit` 会丢弃）。
- Parser 是否因 DOM 改动解析为空。
- 登录态或 Cookie 是否过期。
- Cloudflare / IP blocked 是否被正确映射。

## 22. 常见改动入口

新增首页模块：

- `HomePageScreen.kt` / `HomePageViewModel.kt`
- `Parser.homePageVer2`
- `HomePage` 相关 model

新增搜索过滤条件：

- `SearchScreen.kt` / `AdvancedSearchSheet.kt` / `SearchViewModel.kt`
- `logic/model/HAdvancedSearch.kt`
- `NetworkRepo.getHanimeSearchResult` / `HanimeBaseService.getHanimeSearchResult`

新增视频详情字段：

- `HanimeVideo.kt` / `Parser.hanimeVideoVer2` / `VideoIntroductionScreen.kt`
- `VideoRouteActions.kt`，如果字段涉及点击动作或外部跳转

新增一个列表页：

- VM：`PagedListLoader.ofItems(...)` 暴露 `state`，`_effects` 用 `emitRefreshResult`；写操作结果经 `UiEffect`。
- Route：`hiltViewModel()` + `UiEffectHost(effects = viewModel.effects)`，回调只接 VM 方法。
- `MainRoutes.kt` / `MainNavHost.kt` 注册路由；数据源 key 在 loader 的 `key` 参数去重。

新增我的页面列表：

- `MainRoutes.kt` / `MainNavHost.kt` / 对应的 `*RouteScreen` / 对应的 ViewModel / `NetworkRepo` 和 `Parser`

新增对话框：

- 页面内定义 `private sealed interface XxxDialog`，用原语（`ConfirmDialog` / `TripleButtonDialog` / `TextInputDialog` …）渲染；需要跨旋转保留则 `rememberSaveable` + `@Parcelize`。

新增设置项：见 §14 末尾。

新增写操作反馈：

- VM 完成后 `_effects.tryEmit(UiEffect.Toast(...))`；页面已有 `UiEffectHost` 时无需改动。

新增下载相关能力：

- `DownloadViewModel.kt` / `HanimeDownloadManager.kt` / `HanimeDownloadWorker.kt`
- `DownloadDatabase` / DAO / Entity
- 下载设置页和权限 / SAF 工具

新增后台任务：

- `@HiltWorker` + `@AssistedInject constructor`，经 `HanimeDownloadManager` 或 `AppSession` 调度；不要在 Application 注入期间调度。

新增本地数据访问：

- 在 `DatabaseRepo` 对应子对象加方法（新库则新建子对象），VM / Worker / Widget 只调仓库。

新增公告字段：

- `Announcement` 模型、管理端表单、`AnnouncementDialog` / `AnnouncementCard`，以及 §13 的字段约定。

## 23. 维护提示

- 目标网站 DOM 改版时，优先检查 `Parser.kt`。
- 出现网络请求异常时，优先检查拦截器、Cookie、Cloudflare 和备用域名逻辑。
- 出现列表崩溃 `Key "..." was already used` 时，优先检查 ViewModel 合并列表是否去重。
- 出现视频页状态错乱时，优先检查 `VideoViewModel.VideoHostUiState` 和 `videoIntroUiStateMap`。
- 出现下载进度异常时，优先检查 Worker、Room 实体和 DAO Flow。
- 出现「页面没有 Toast」时，先确认该页是否收集了对应 VM 的 `effects`（视频页宿主同时收集 `VideoViewModel` 与 `CommentViewModel`）。
- 首帧设置不对（主题 / 语言闪默认值）：检查是否在 `BaseActivity.attachBaseContext` 之后才读快照；`HInitializer` 预加载与 `ensureLoaded()` 是首帧就绪的前提。
- Hilt / KSP 构建报 `The KSP plugin was detected to be applied but its task class could not be found`：KSP 与 Hilt 插件要在根项目同一作用域声明。
- Hilt 构建报 `this and base files have different roots`：`ksp.incremental=false`（Windows 缓存与项目不在同一盘符）。
- 启动崩溃 `lateinit property hiltWorkerFactory has not been initialized`：有人在 Application 注入期间调用了 `WorkManager.getInstance`，参考 `AppSession.init` 延后到主线程消息。
- 崩溃查看器（`:crashx_error`）自身崩溃 `lateinit property session`：非主进程的 `AppDataStore.init` 占位 store 被绕过。
- 对话框点「取消」无反应：检查是不是写成了 `onDismiss = { onDismiss }`（返回函数引用而不调用），应为 `onDismiss = onDismiss` 或 `{ onDismiss() }`。
- 更新依赖版本后，优先跑 `:app:compileDebugKotlin` 与 `:app:minifyReleaseWithR8`，播放器、导航和 KSP / Room / Hilt 是高风险区域。
