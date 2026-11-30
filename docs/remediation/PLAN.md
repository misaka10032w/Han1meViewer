# 状态管理与复用整改方案（方向与顺序）

> 状态：草案 v2（2026-11-30）
> 依据：2026-11-30 全量代码审计（约 300 个 Kotlin 文件）
> 适用范围：`app/` 模块内的状态管理、偏好存储、依赖注入、UI 反馈通道、分页列表、数据访问边界
> 更新规则：每完成一个阶段，把该阶段的「状态」改为 ✅ 并在「实施记录」补一行；方向性变更需升版（v3、v4…）并在文首记录变更摘要

**v2 变更摘要（2026-11-30）**
- D-1 ~ D-6 已拍板：保留 `GlobalToasts`；新增 `ActionPrompts` 承接"带操作按钮的提示"（剪贴板链接识别），Snackbar 全部移除；Serialization DataStore + 类型化 data class；拆 `AppSettings` / `SessionState`；`AnimatedLazy` 延后到组件阶段试验；`AppViewModel` → `AppSession`；备份**包含**登录态（补齐早期备份改造的遗漏）。
- 新增 **Phase 4「依赖注入」**（D-7：Hilt 首选、Koin 备选，先 spike 验证），原 Phase 4–7 顺延为 5–8；新增附录 D「DI 接入清单」。
- 护栏调整：DI 从"不引入"改为"作为独立阶段一次性引入"。

---

## 0. 怎么用这份文档

- §1–§3 是**方向**：目标原则、问题索引、目标架构。实施时不轻易改，改了要升版。
- §4 是**顺序**：Phase 0 → 8，每个阶段都独立可发布、可回滚，前置依赖明确。可以并行的是 Phase 1 与 Phase 2（互不相交）。
- §5 是**护栏**：明确不做的事，防止整改范围蔓延。
- §6 是**决策记录**：已拍板的写明结论；仍待定的（D-4、D-7）给出判定条件。
- 附录是实施时的查表材料（键位映射、DataStore 技术约束、问题→阶段对照、DI 接入清单）。

---

## 1. 目标与原则

### 1.1 目标

| 维度 | 现状 | 目标 |
|---|---|---|
| 分页列表状态机 | 6 份手写副本（`PagedListLoader` 只服务 1 份） | 1 个泛型加载器，全部列表页复用 |
| 偏好存储 | 3 个 SP 文件、62 个 key 双重定义、2 种响应式、6 个 `refreshKey` | 1 个类型化 `AppSettings` + 1 个 `SessionState`，基于 Serialization DataStore，天然可观察 |
| 依赖注入 | 无。`object` 单例 + `(Application)` 构造 + 反射父子 VM | Hilt（或 Koin）构造注入；ViewModel / Worker / Repo 边界依赖显式、可测试 |
| ViewModel 内部机制 | `VideoViewModel` 一个类混用 LiveData / StateFlow / SharedFlow / Compose state / 裸 Map | StateFlow（状态）+ SharedFlow\<Effect\>（一次性效果）两种，写操作统一模板 |
| 全局状态 | `object AppViewModel : AndroidViewModel`，`csrfToken` 被 5 处直接 import | DI 管理的 `@Singleton AppSession`，不伪装成 ViewModel |
| 反馈通道 | `GlobalToasts`（121 处）与 `Snackbar`（3 页 + 剪贴板提示）并存 | `GlobalToasts`（被动提示）+ `ActionPrompts`（带操作按钮），一个视觉家族，Snackbar 移除 |
| 对话框状态 | 81 个 `showXxx` 布尔 + 24 个 `pendingXxx` | 每个页面一个 `sealed class` 状态 |
| 数据访问边界 | 3 个 composable 直接拿 DAO；签到库无 Repo；Route 层做业务 | UI → ViewModel → Repo 单向 |
| 备份 | 只导出一个 SP 文件，登录态被遗漏 | `AppSettings` + `SessionState` 完整备份，兼容旧格式导入 |
| 文档 | `README_TECH.md` 描述的类型/文件已不存在 | 与代码同步，并成为新约定的来源 |

### 1.2 原则

1. **一个问题只有一种正规写法**。允许的例外必须在代码注释里写明原因（例如播放页折叠头部的性能特殊处理）。
2. **每个阶段结束时**：`.\gradlew.bat :app:compileDebugKotlin` 通过、功能可发布、可单独回滚。不允许出现跨阶段的"半成品"中间态。
3. **优先做最小正确修改**（沿用项目既有约定）。重构不改行为；发现的行为缺陷（见各阶段「顺带修复」）单独列出、单独提交，不和重构混在一个 commit。
4. **先收口、再替换**。偏好层的 SP 时代只做"访问面收口"，不投入任何 SP 响应式补丁——因为目标后端是 DataStore，所有 SP 侧的响应式工作都是弃子。
5. **框架只解决基础设施问题，不解决纪律问题**。DI 容器是基础设施（依赖显式、可测试），作为独立阶段一次性引入；MVI/状态机框架解决的是写法纪律，不引入。
6. **静态访问白名单**。引入 DI 后，只允许两处在无法注入的启动期静态访问配置：`AppLocale.wrap()`（`attachBaseContext` 早于字段注入）与 `HInitializer`（首屏快照）。其余一律构造注入。

---

## 2. 现状问题索引

严重度：🔴 结构性 / 🟠 显著 / 🟡 轻微。编号供 §4 与附录 C 引用。

### 2.1 状态管理

| # | 严重度 | 问题 | 定位 |
|---|---|---|---|
| S1 | 🔴 | 分页状态机复制 6 份，`coerceAtLeast` 下界已漂移（0 / 1 / 按空判断） | `ui/viewmodel/PagedListLoader.kt:41-150`、`MyPlayListViewModelV2.kt:61-116` 与 `146-198`、`SearchViewModel.kt:153-245`、`MySubscriptionsViewModel.kt:57-128`、`CommentViewModel.kt:133-219` |
| S2 | 🔴 | 偏好：3 个 SP 文件并存（`<pkg>`、`<pkg>_preferences`、`setting_pref`） | `util/Preferences.kt:13-16`、`Preferences.kt:33-36`、`HomePageViewModel.kt:115,153` |
| S3 | 🔴 | 62 个 key 在 `SettingsPreferenceKeys` 之外被各设置 Route 再定义一遍 | `HomeSettingsRoute.kt`、`NetworkSettingsRoute.kt`、`PlayerSettingsRoute.kt`、`MpvPlayerSettingsRoute.kt`、`DownloadSettingsRoute.kt`、`HKeyframesSettingsRoute.kt` |
| S4 | 🔴 | 两套"偏好→Flow"机制；6 个 Route 各自 `refreshKey++` 强制重读 | `Preferences.kt:45-87`、`AppearancePreferences.kt:57-73`、6 个 `*SettingsRoute.kt` |
| S5 | 🟠 | `VideoViewModel` 混用 5 种机制；`selectedTabIndex`/`isAppBarExpanded` 双写 | `VideoViewModel.kt:86-111,180-192` |
| S6 | 🟠 | `object AppViewModel : AndroidViewModel`，`init` 含副作用，`csrfToken` 全局可变 | `AppViewModel.kt:33-79`；被 `CommentViewModel`、`MyPlayListViewModelV2`、`OnlineWatchHistoryViewModel`、`VideoViewModel`、`WatchLaterSubViewModel` 直接 import |
| S7 | 🟠 | SharedFlow 承载"请求结果"（而非状态或一次性效果） | `VideoViewModel.kt:331,426,468,532`、`MyPlayListViewModelV2.kt:252-285` |
| S8 | 🟠 | 反馈通道两套：Toast 121 处 vs Snackbar 3 页 + 剪贴板提示 | `GlobalToast.kt`；`CommentScreen.kt:121`、`ChildCommentScreen.kt:88`、`MyListVideoGridScreen.kt:81`、`MainActivity.kt:250-268` |
| S9 | 🟠 | 81 个对话框布尔标志 + 24 个 `pendingXxx`，分布在 30 个文件 | 最密集：`NetworkSettingsRoute.kt:84-106`（22 个 `remember`） |
| S10 | 🟡 | 3 处手写 `linkedMapOf` 缓存，无上限无淘汰；`detailState(id)` 每次调用新建 `stateIn` | `GetchuPreviewViewModel.kt:20-31`、`PreviewViewModel.kt:24`、`VideoViewModel.kt:86` |
| S11 | 🟡 | `SavedStateHandle` 与 `rememberSaveable` 双写；`recyclerViewState` 未入 SavedStateHandle | `SearchScreen.kt:138`、`SearchViewModel.kt:130` |
| S12 | 🟡 | `refreshTriggerFlow`：VM 发事件 → Screen collect → Screen 再调 VM | `SearchViewModel.kt:320-324`、`SearchScreen.kt:233-234` |
| S13 | 🟡 | 异步返回三套：StateFlow / SharedFlow / 回调 `onResult` | `CheckInCalendarViewModel.kt:127-139` |
| S14 | 🟡 | 组合期间给 ViewModel 字段赋值（"先赋值再调用"时序耦合） | `VideoRouteHostScreen.kt:170-171`、`VideoViewModel.kt:87-93`、`CommentViewModel.kt:48,52` |
| S15 | 🟡 | `HANIME_BASE_URL`/`HANIME_LOGIN_URL` 是顶层 `val` 快照，切域名后失效（靠重启掩盖） | `Constants.kt:58-70` |
| S16 | 🟡 | ViewModel 文件位置不统一 | `HomePageViewModel`、`GetchuPreviewViewModel` 在 `ui/screen/`，其余在 `ui/viewmodel/` |
| S17 | 🟡 | `NetworkRepo` 三个 builder 不发 `Loading`，三个手写 flow 发，VM 全部写"仓库的 Loading 不透传" | `NetworkRepo.kt:563-603` vs `611-668` |
| S18 | 🟡 | `DownloadViewModel._downloaded` 是 `MutableStateFlow(mutableListOf())` | `DownloadViewModel.kt:30` |
| S19 | 🟠 | 备份只导出 `preferenceSp`，另一文件里的登录态/更新弹窗时间被静默排除（已确认是遗漏，需补齐） | `BackupManager.kt:161` |

### 2.2 依赖与构造

| # | 严重度 | 问题 | 定位 |
|---|---|---|---|
| I1 | 🟠 | 无依赖注入：约 20 个 VM 全部 `(application: Application)` 构造后自行触碰 `NetworkRepo`/`DatabaseRepo`/`Preferences` 单例；无法单测替换 | `ui/viewmodel/**` |
| I2 | 🟠 | 10 个 `object` 单例互相硬引用（`ServiceCreator`→`Preferences`、`HanimeNetwork`→`ServiceCreator`+`HANIME_BASE_URL`…），依赖图只存在于代码阅读中 | `NetworkRepo`、`GetchuNetworkRepo`、`DatabaseRepo`、`HanimeNetwork`、`ServiceCreator`、`HCacheManager`、`BackupManager`、`HanimeDownloadManagerV2`、`HAnalytics` |
| I3 | 🟡 | `BaseViewModel.sub()` 反射手搓父子 ViewModel | `base/BaseViewModel.kt:37-41` |
| I4 | 🟡 | Worker 只能通过 `WorkerMixin` 读 input、通过全局单例拿依赖 | `worker/WorkerMixin.kt`、`HanimeDownloadWorker.kt:76`、`HUpdateWorker.kt:47` |

### 2.3 重复造轮子 / 死代码

| # | 严重度 | 问题 | 定位 |
|---|---|---|---|
| R1 | 🔴 | `AnimatedLazy.kt` 402 行同名影子 API，替代品 `Modifier.animateItem()` 已可用；38 文件用影子版、5 文件用 Foundation 版 | `ui/component/lazy/AnimatedLazy.kt` |
| R2 | 🟠 | `GlobalToast.kt` 392 行自带协程作用域的手写 Toast 系统（**决定保留**，见 D-1） | `ui/component/GlobalToast.kt` |
| R3 | 🟠 | `GlobalDialogs` 为"RecyclerView/View"设计的全局弹窗队列，场景已不存在 | `GlobalDialogHost.kt:16-17` |
| R4 | 🟡 | `pageIOFlow` 与 `videoIOFlow` 逐字相同 | `NetworkRepo.kt:633-648` vs `653-668` |
| R5 | 🟡 | `getSpValue` 的 Java 序列化回退（项目已有 kotlinx-serialization） | `util/Preferences.kt:70-90` |
| R6 | 🟡 | `SettingsViewModel` 与 `HomePageViewModel` 各写一遍相同的 5 个 HKeyframe 透传 | `SettingsViewModel.kt:22-48`、`HomePageViewModel.kt:178-206` |
| R7 | 🟡 | 成功/失败埋点样板手写 8 次 | `VideoViewModel.kt`、`CommentViewModel.kt` |
| R8 | 🟡 | 24 处绕过对话框原语直接 `AlertDialog` | `NetworkSettingsScreen.kt`（6）、`DownloadDialogs.kt`（3）、`VideoIntroductionScreen.kt`（3）、`AdvancedSearchSheet.kt`（3）等 |
| D1 | — | 死代码：`HanimeDownloadManager`（`@Deprecated`，254 行） | `worker/HanimeDownloadManager.kt` |
| D2 | — | 死代码：`ui/model/DialogState.kt` 零引用 | `ui/model/DialogState.kt` |
| D3 | — | 死抽象：`IHCsrfToken` 仅 1 个实现者且无人按接口类型使用 | `ui/viewmodel/IHCsrfToken.kt` |
| D4 | — | 死代码：`HFileManager.makeFolderNoMedia`（已 Deprecated 的 private） | `HFileManager.kt:87-104` |
| D5 | — | 命名残留：`MyPlayListViewModelV2`、`HanimeDownloadManagerV2` 没有对应的 V1 存活 | — |
| D6 | — | `insertWatchHistory` / `insertWatchHistoryWithCover` 除一行 Log 外相同 | `VideoViewModel.kt:447-458` |
| D7 | — | `if (likeStatus)` 两个分支代码相同 | `VideoViewModel.kt:382-386` |
| D8 | — | `videoLanguage` 默认值 `"zhs"` 与 `?: "zht"` 不一致 | `Preferences.kt:153` |
| D9 | — | 文档漂移：`MainViewModel`、`WebsiteState`/`PageLoadingState`/`VideoLoadingState`、`NavControllerExt.kt`、`VideoCoverSize.kt` 不存在 | `README_TECH.md` |

> 注：v1 的 R5–R9 在 v2 中重新编号为 I3 / R4–R8，引用时以本文为准。

---

## 3. 目标架构（To-Be）

### 3.1 状态分层模型

```text
Composable ──collectAsState──▶ StateFlow<UiState>     ◀── ViewModel ──▶ Repo (NetworkRepo / DatabaseRepo / *Repo)
Composable ◀──collect───────── SharedFlow<Effect>     ◀──   ▲
Composable ──回调 / VM 方法─────────────────────────────────┘   │ 构造注入（Hilt）
                                                                  SettingsStore / SessionStore / AppSession
```

**允许的状态载体（白名单）**

| 载体 | 用途 | 禁止用于 |
|---|---|---|
| `StateFlow<UiState>` | 页面可观察状态（含 `PageState<PagedList<T>>`） | — |
| `SharedFlow<Effect>`（`sealed interface`，`extraBufferCapacity` 视情况） | 一次性 UI 效果：Toast 文案、操作提示、导航、弹窗 | 承载网络请求结果 |
| `suspend fun` 返回值 / 回调 | 写操作结果交给调用方 | 跨页面 |
| `remember` / `rememberSaveable` | 纯 UI 临时状态（输入框、折叠、滚动） | 业务数据、登录态、偏好副本 |
| `SavedStateHandle` | 需进程重建存活的页面参数 | 同时又在 `rememberSaveable` 里存一份 |

**明确淘汰**：`LiveData`、ViewModel 内的 `mutableStateOf`、`MutableStateFlow<MutableList>`、`MutableSharedFlow` 当请求结果、回调式 `onResult` 从 VM 返回数据、`object` 继承 `ViewModel`、`BaseViewModel(application)` 构造。

**写操作模板**（以现有 `UserAccountViewModel` 为蓝本，所有"提交/修改/删除"类操作统一照此写）：

```kotlin
@HiltViewModel
class UserAccountViewModel @Inject constructor(
    private val repo: AccountRepo,            // 依赖显式
    private val session: SessionStore,
) : ViewModel() {
    val state: StateFlow<PageState<UserAccount>>
    val submitting: StateFlow<Submitting>     // Idle / Working(kind)
    val effects = MutableSharedFlow<AccountEffect>()   // ProfileUpdated / Failed(message) / ...
    fun updateProfile(name: String)           // 内部：置 submitting → 调 repo → 发 effect → 回 Idle
}
```

**页面级缓存**：统一用 `PageStateCache<K, V>`（带 LRU 上限，默认 32 条）替换 3 处裸 `linkedMapOf`；滚动位置交给 `LazyListState`/`rememberLazyListState`（自带 `rememberSaveable`）或 `SavedStateHandle`，不再用 `Map<code, ScrollState>` + getter/setter。

### 3.2 全局状态：`AppSession`

```kotlin
@Singleton
class AppSession @Inject constructor(          // D-5：普通单例，由 DI 容器管理生命周期
    private val sessionStore: SessionStore,
    private val downloadManager: HanimeDownloadManager,   // 原 V2
) {
    val csrfToken: StateFlow<String?>          // 运行时状态，不持久化
    val isLoggedIn / userId: StateFlow<…>      // 来自 SessionState 的只读镜像
    val runningDownloadCount: StateFlow<Int>
    suspend fun refreshCsrfToken()             // 首页/视频页拉取后调用
}
```

- 不再有任何文件 `import AppViewModel.csrfToken`；需要 csrf 的 VM 构造注入 `AppSession`。
- `IHCsrfToken`、`BaseViewModel`（含 `sub()`）删除；`MyListViewModel` 的 `fav`/`watchLater` 改为页面各自 `hiltViewModel()`，或合并为一个 VM。
- 更新检查（`getLatestVersion`/`pendingUpdateDialog`）迁到 `AppSession` 或随设置页/首页 scoped 的 `UpdateViewModel`；`HanimeApplication.initFirebase()` 不再直接调 ViewModel 方法。

### 3.3 偏好与配置存储（目标形态：Serialization DataStore，D-2/D-3 已定）

> **本节是 DataStore 迁移的目标 API。Phase 2 先用 SP 实现这个 API，Phase 3 换成 DataStore 实现，Phase 4 之后由 DI 容器提供实现，调用方无感。**

**两个 store，两组模型（D-3）**

| Store | 内容 | 生命周期 |
|---|---|---|
| `AppSettings` | 网络、播放器、MPV、下载、外观、H 帧、首页、更新、杂项（≈80 项，按设置页分组成嵌套 data class） | 永久；**进备份** |
| `SessionState` | 登录态、`userId`、`loginCookie`、`cloudFlareCookie` | 登出即整体清空；**进备份**（D-6，补齐早期遗漏）。备份文件是明文 JSON，导出/导入文案必须提示"包含登录凭据" |

**API 形态**（调用方只认这个，后端 SP / DataStore 可替换）

```kotlin
interface SettingsStore {
    val settings: StateFlow<AppSettings>     // 组合期 collect；非 UI 路径读 .value
    val snapshot: AppSettings                // 同步快照（拦截器 / DNS / AppLocale.attachBaseContext 用）
    suspend fun update(transform: (AppSettings) -> AppSettings)
    // 便捷：suspend fun SettingsStore.updateNetwork { copy(useDoH = true) }
}
interface SessionStore {
    val session: StateFlow<SessionState>
    suspend fun login(userId: String, cookie: CookieString)
    suspend fun updateCookies(cookie: CookieString, cfCookie: CookieString)   // 刷新页面后回写
    suspend fun logout()                     // 整体清空
}
```

**硬约束（DataStore 特有，实施 Phase 3 必须满足）**

1. **首屏同步读**：`AppLocale.wrap()` 在 `Activity.attachBaseContext` 里同步读语言/字体缩放/密度；`HDns`/`HProxySelector`/`ServiceCreator` 在网络线程同步读代理/DoH/域名。DataStore 是异步的，因此 **`HInitializer`（androidx.startup，先于 `Application.onCreate`）必须 `runBlocking { data.first() }` 一次把首个快照灌进 `StateFlow`**，之后所有同步读取走 `snapshot`。禁止在业务代码里出现 `runBlocking`。
2. **单例**：DataStore 实例必须进程内唯一；`HInitializer` 在所有进程都会执行，**只在主进程创建**（复用 `HanimeApplication.isMainProcess()` 的判断）。Phase 4 之后由 DI 的 `@Singleton @Provides` 保证唯一。
3. **旧数据一次性迁移**：自定义 `DataMigration` 读取 3 个旧 SP 文件，按附录 A 映射到 data class，成功后清空旧文件。类型修正（如 `horizontal_card_count_*` 以 String 存 Float）在迁移里完成。
4. **备份**：新格式 = 序列化 `AppSettings` + `SessionState`；旧格式（`Map<String, PreferenceValue>`，不含登录态）导入时复用迁移的同一张键位映射表，不写第二份。
5. **依赖**：`androidx.datastore:datastore`（+ 按官方 serialization 示例所需的 `datastore-core-okio`）；迁移完成后删除 `androidx.preference:preference-ktx`（项目里它只用于 `PreferenceManager.getDefaultSharedPreferences`，5 处引用）。
6. **序列化演进**：kotlinx-serialization 字段必须给默认值；重命名用 `@SerialName` 保留旧名；删字段前先标 `@Deprecated` 一个版本。

**过渡形态（Phase 2，SP 实现，生命周期 ≈ 1 个阶段）**

- `AppSettings` / `SessionState` data class 与接口按目标形态定义。
- `SpSettingsStore` / `SpSessionStore` 实现：构造时一次性读取全部键 → `MutableStateFlow`；`update()` 写回 SP 后刷新 StateFlow。
- 删除：`AppearancePreferences`（并入 `settings.map { it.appearance }`）、`Preferences.loginStateFlow/loginCookieStateFlow/cloudFlareCookieStateFlow`（并入 SessionState）、6 个 `refreshKey`、所有 Route 私有 key 常量、`util/Preferences.kt` 的 `getSpValue/putSpValue`。
- `Preferences` 对象**保留为薄门面**（`Preferences.baseUrl` → `store.snapshot.baseUrl` 的别名），目的是让 ~300 处调用点**不必在 Phase 2 全部改写**；Phase 4 引入 DI 后按文件逐步改为注入 `SettingsStore`，门面最终删除。

### 3.4 分页列表：`PagedListLoader<P, I>`

```kotlin
class PagedListLoader<P : Any, I>(
    scope: CoroutineScope,
    key: (I) -> Any,                                   // 去重键
    fetch: suspend (page: Int) -> Flow<PageState<P>>,  // 单页请求（排序等由闭包捕获）
    items: (P) -> List<I>,                             // 从页载荷取条目
    wrap: (List<I>, P) -> P,                           // 用累积条目重建载荷（保留 csrfToken/maxPage 等字段）
    onPageLoaded: (P) -> Unit = {},
    onUserRefreshFinished: ((Boolean) -> Unit)? = null, // 替代 VM 层直接 Toast；null = 不反馈
) {
    val state: StateFlow<PageState<PagedList<P>>>
    fun refresh(keepCache: Boolean = true); fun loadMore(); fun goToPage(page: Int); fun clear(); fun removeItem(key: Any)
}
```

- `PagedList<T>`、`PageState`、`PageContent`、`LoadMoreFooter`、`LazyGridLoadMore` **不动**，UI 侧零改动。
- 游标分页（评论）：`page` 作为"第几批"计数，`fetch(page)` 内部换算 offset（现有 `CommentViewModel` 已是 `page + 1` 语义，可直接套）。
- 空页不计页数的下界统一为 **0**（现有 `PagedListLoader` 行为），删除各处的 `coerceAtLeast(1)` / 按空判断分支——这是 S1 漂移的收敛点，需要在 Phase 1 验收里专门测"首页为空"和"翻到空的下一页"两个场景。

### 3.5 反馈通道（D-1 已定：自定义 Toast；Snackbar 全部移除）

**两通道、一家族**

| 通道 | 性质 | 窗口 | 规则 |
|---|---|---|---|
| `GlobalToasts`（现有） | 被动通知 | 不可触摸（保持 `FLAG_NOT_TOUCHABLE`，这是"不拦截底层交互"的设计前提） | 无按钮；121 处调用面不动 |
| `ActionPrompts`（新增） | **必须带且只带一个操作**的提示 | 底部单槽 `Popup(focusable = false)`：卡片可触摸，卡片外区域触摸穿透到下层 | 新者替换旧者；默认 `LONG` 时长；点操作或超时消失；卡片复用 `ToastCard` 视觉 + `TextButton` |

```kotlin
object ActionPrompts {
    fun show(message: String, actionLabel: String, onAction: () -> Unit, durationMillis: Long = LONG)
    fun dismiss()
}
// 用法（剪贴板链接识别，替换 MainActivity.showClipboardLinkSnackbar）：
ActionPrompts.show(getString(R.string.detect_ha1_related_link_in_clipboard), getString(R.string.enter)) { openVideo(videoCode) }
```

- 迁移：`CommentScreen`、`ChildCommentScreen`、`MyListVideoGridScreen` 的 `showSnackbar(message)` 均无操作按钮 → 改 `GlobalToasts`；`MainActivity` 的 `snackbarHostState` 与 `MainActivityScaffold` 的 `SnackbarHost` 槽位删除。
- **为什么不是 Snackbar**：需要 Scaffold 槽位或 `SnackbarHostState` 逐层传递，正是当前"第二套系统"的根源。
- **为什么不是 Dialog**：对"要不要打开刚复制的链接"这种轻量确认过重、打断。
- **为什么不直接给 Toast 加按钮**：Toast 宿主窗口刻意 `FLAG_NOT_TOUCHABLE`；改成可触摸会让全部 Toast 变成遮挡层。
- 风险：`Popup` 非焦点模式的触摸穿透在部分 OEM 上行为不一致 → 真机清单验证；退路是带操作的提示改用 `ModalBottomSheet` 样式（同样不需要 Scaffold 槽位）。

**ViewModel 侧规则**：VM 不直接调 `GlobalToasts.show` / `ActionPrompts.show`，改为发 `Effect.ShowToast(resId, level)` / `Effect.ShowPrompt(message, actionLabel, action)`，由页面统一收集展示；`PagedListLoader` 的刷新反馈改为回调（§3.4）。

### 3.6 对话框状态

每个页面一个 `sealed interface XxxDialog` + 一个 `var dialog by remember { mutableStateOf<XxxDialog?>(null) }`：

```kotlin
sealed interface DownloadDialog {
    data class RenameGroup(val group: DownloadGroupEntity) : DownloadDialog
    data class DeleteGroup(val group: DownloadGroupEntity) : DownloadDialog
    data object CreateGroup : DownloadDialog
}
// 替代：showRenameDialog / renameTarget / showDeleteGroupConfirm / showCreateGroupDialog 四个变量
```

`pendingXxx`（"先暂存、确认后再写入"）并入对应 `Dialog` 的字段。`GlobalDialogs` 保留给真正非 Compose 上下文（若还有），Compose 页面不再使用。

### 3.7 数据访问边界

- Composable **禁止**直接持有 DAO / `FirebaseDatabase` / 写 SP。统一链路：UI → ViewModel → `DatabaseRepo.*` / `NetworkRepo` / 新增 `AnnouncementRepo`。
- 新增 `DatabaseRepo.CheckInRecord`，收编签到库的 4 处直接访问。
- `ui/navigation/**/*Route.kt` 只做：取 VM、收集状态、把回调接到 VM 方法、导航。业务编排（如 `DownloadRoute.handleEvent` 里的暂停/恢复/删除/导入）下沉到 VM 或 `HanimeDownloadManager` 的方法。
- 乐观反馈改为结果驱动：先发请求，成功后再 Toast。

### 3.8 依赖注入（目标形态：Hilt，D-7 待 spike 后定）

**容器边界**

| 位置 | 角色 |
|---|---|
| `@HiltAndroidApp class HanimeApplication` | 容器根；`onCreate` 中用注入的 `SettingsStore` 构造 `HProxySelector` 并 `ProxySelector.setDefault` |
| `@AndroidEntryPoint` × 4 | `MainActivity`、`LoginActivity`、`CloudflareActivity`、`ManualInputCookiesActivity` |
| `@HiltViewModel` × ≈20 | 构造注入 Repo / Store / `AppSession`；删除 `(application: Application)` 参数（确需 Context 的注入 `@ApplicationContext`） |
| `@HiltWorker` × 2 + `Configuration.Provider` | `HanimeDownloadWorker`、`HUpdateWorker`；Manifest 移除默认 `WorkManagerInitializer` |
| `@Singleton` 绑定 | `SettingsStore`、`SessionStore`、`DataStore<AppSettings>`、`AppSession`、`ServiceCreator`（→ class，接收 `SettingsStore`）、`HanimeNetwork`（→ class）、`NetworkRepo`/`DatabaseRepo`/`GetchuNetworkRepo`（先以 `object` 经 `@Provides` 暴露，后续再决定是否转 class）、`HanimeDownloadManager`、`HCacheManager`、`BackupManager` |
| 不进容器 | `HanimePlayerController`（页面 `remember` 生命周期）、所有 Composable、`HAnalytics`（无状态工具） |

**静态访问白名单（§1.2 原则 6）**：仅 `AppLocale.wrap()`（`attachBaseContext` 早于 Activity 字段注入，读 `HInitializer` 灌入的快照）与 `HInitializer` 本身。`HProxySelector` 不需要静态访问——由 Application 用注入的 store 构造。

**增量策略**：`hiltViewModel()` 对未标注 `@HiltViewModel` 的类会回退到默认工厂，因此可以"先容器、后逐页迁移 VM"，每页一个 commit，随时可停。

**选型规则（D-7）**：首选 **Hilt**（编译期依赖图校验、`@HiltViewModel`/`HiltWorker` 与 AndroidX 第一方集成、now-in-android 同路线）；spike 不通过则 **Koin**（无代码生成、不受 Kotlin 版本牵制、`koinViewModel()`/`koin-androidx-workmanager`）。spike 验证项见附录 D。

---

## 4. 整改阶段与顺序

> 规模：S ≈ 半天内 / M ≈ 1–2 天 / L ≈ 3–5 天（单人，含自测）。每阶段结束都要满足 §1.2 原则 2。

```text
Phase 0 清理基线 ──┬──▶ Phase 1 分页统一 ─────────────────────────────────────┐
                   └──▶ Phase 2 偏好收口(SP) ─▶ Phase 3 DataStore ─▶ Phase 4 依赖注入 ─▶ Phase 5 ViewModel 约定 ─▶ Phase 6 UI 层 ─▶ Phase 7 组件(可选) ─▶ Phase 8 文档
```

**顺序理由**：Phase 0 零风险、立刻减少表面积。Phase 1 与 Phase 2 互不相交，可并行。Phase 4（DI）放在 DataStore 之后：`DataStore<AppSettings>` / `SettingsStore` 是 DI 最自然的第一个绑定，而且此时偏好访问面已经收口，注入点清晰。Phase 4 放在 VM 约定之前：VM 约定要重写全部 VM 的构造与依赖，DI 与之相邻做只改一遍（否则先手写 `AppSession.xxx` 静态访问、再改注入，等于改两遍）。Phase 6（UI）依赖 VM 定型（Effect 收集、方法下沉）。Phase 7 收益最低、风险最不确定（R1 涉及播放页闪烁），可不做。Phase 8 校对放最后，但**每阶段收尾时就要更新 README_TECH 对应章节**。

### Phase 0 — 清理基线（S）

| 项 | 内容 |
|---|---|
| 目标 | 删除确认无用的代码，合并明显重复，建立干净基线；不改任何行为 |
| 范围 | D1–D8 全部；R4（`videoIOFlow` 并入 `pageIOFlow`）；R6（HKeyframe 5 个透传合并到 `DatabaseRepo` 直调）；`NetworkRepo.updateUserAccount*` 三段相同 lambda 提取为一个函数 |
| 不含 | 任何需要设计决策的改动（留给后续阶段） |
| 验收 | `grep` 不到 `HanimeDownloadManager\b`（V1）、`DialogState(`、`IHCsrfToken`、`videoIOFlow`；`MyPlayListViewModel`/`HanimeDownloadManager` 重命名后无 `V2`；`README_TECH.md` 中不存在的类型/文件引用已删除或标注（完整重写留 Phase 8） |
| 风险 | 极低。`MyPlayListViewModelV2` 重命名会动到 `README_TECH.md` 的引用，顺手改掉 |

### Phase 1 — 分页统一（M）

| 项 | 内容 |
|---|---|
| 目标 | 6 份分页状态机收敛为 `PagedListLoader<P, I>` 一份（§3.4） |
| 前置 | Phase 0；可与 Phase 2 并行 |
| 范围 | S1；S17（`NetworkRepo` 三个 builder 统一**不发** `Loading`，删除三个手写 flow 里的 `emit(Loading)`，VM 删除"不透传"注释与分支）；S13 中的 `toastRefreshResult` 从 VM 层移除改回调 |
| 迁移顺序 | ① 泛型化 loader（保持 `MyListSubViewModel`/`OnlineWatchHistory`/`CreatorCenter` 可用）→ ② `MyPlayListViewModel` 两处 → ③ `MySubscriptionsViewModel` → ④ `SearchViewModel` → ⑤ `CommentViewModel`（游标） |
| 验收 | `toastRefreshResult`、`isNextPageLoading = true`、`coerceAtLeast` 在 `ui/viewmodel/` 下只出现在 `PagedListLoader.kt`；6 个列表页手动回归：首屏加载 / 下拉刷新（有数据时 Toast）/ 加载更多 / 翻到空页 / 换排序清空重载 / 删除单条 |
| 顺带修复 | S1 漂移的下界统一为 0 后，若某页"首页为空"显示异常，单独提交修复 |
| 回滚 | 单 commit revert；loader 新旧 API 可短暂并存（旧 `PagedListLoader<I>` 标 `@Deprecated` 到 ⑤ 完成后删） |

### Phase 2 — 偏好收口：用 SP 实现 DataStore 形态的 API（L）

| 项 | 内容 |
|---|---|
| 目标 | 建立 §3.3 的目标 API（`AppSettings`/`SessionState`/`SettingsStore`/`SessionStore`），**SP 实现**；所有读写收口到这一处，为 Phase 3 换后端铺路 |
| 前置 | Phase 0；可与 Phase 1 并行 |
| 范围 | S2、S3、S4、S15、R5；`AppearancePreferences`、`AppLocale`、`MainActivity`、`VideoRouteContent`、`HCacheManager`、`SafFileManager`、`BackupManager` 中的直接 SP 访问全部改走 store |
| 工作内容 | ① 定义 `AppSettings` 嵌套 data class（分组与附录 A 一致）与 `SessionState`；② `SpSettingsStore`/`SpSessionStore`；③ 键位清单：把 3 个 SP 文件、~95 个键**全部**登记到附录 A（含默认值、旧文件、旧类型、新字段路径、新类型）；④ `Preferences` 改为薄门面委托给 store；⑤ 删除 Route 私有 key 常量、`refreshKey`、`SettingsPreferenceKeys`（SP 过渡期仍需字符串 key，集中保留在 `SpSettingsStore` 内部） |
| 验收 | `grep` 结果：`PreferenceManager` 只出现在 `SpSettingsStore`/`SpSessionStore`；`getSharedPreferences` 同；`refreshKey` 为 0；Route 文件中无 `"xxx_yyy"` 形式的 key 常量；`HANIME_BASE_URL` 变为 getter；`videoLanguage` 默认值唯一 |
| 风险 | 中。表面积大（~95 键 × 读写点），但每一步都是机械替换；`AppSettings` 字段分组若与设置页不一致会让后续阶段难受——以附录 A 为准，实施中若调整分组须同步更新附录 |
| 回滚 | 按 ①–⑤ 分 commit；① ② 纯新增可随时回滚；④ 之后回滚需要连带还原门面 |

### Phase 2b — 备份补齐登录态（S，行为修复，独立于重构）

| 项 | 内容 |
|---|---|
| 目标 | S19：备份导出/导入包含 `SessionState`（D-6） |
| 前置 | Phase 2 的 ①②（`SessionState` 已定义） |
| 范围 | `BackupManager` 导出加入 `session` 字段；导入时若存在则写回 `SessionStore`，不存在（旧备份）则跳过；导出/导入确认文案加"包含登录凭据，请妥善保管" |
| 验收 | 旧版本备份文件可导入且不报错；新备份在另一台设备导入后无需重新登录 |
| 风险 | 低。备份文件明文含 cookie——与 D-6 决定一致，文案提示到位即可；若后续要加密，作为独立议题 |

### Phase 3 — 迁移 DataStore（M–L）

| 项 | 内容 |
|---|---|
| 目标 | `SettingsStore`/`SessionStore` 换为 Serialization DataStore 实现，带一次性旧数据迁移；调用方零改动 |
| 前置 | Phase 2 完成（Phase 2b 可并行） |
| 已定 | D-2 Serialization DataStore + 类型化 data class；D-3 拆两个 store |
| 范围 | §3.3 六条硬约束；`HInitializer` 增加首屏快照加载与主进程判断；`BackupManager` 直接序列化两个 data class（旧 `Map` 格式导入兼容）；`libs.versions.toml` 加 `datastore`、删 `preference-ktx` |
| 实施顺序 | ① 依赖与 `DataStore` 实例（仅主进程）→ ② `AppSettingsSerializer`/`SessionStateSerializer`（kotlinx-serialization）→ ③ `DataMigration`（按附录 A，含类型修正）→ ④ `DataStoreSettingsStore`/`DataStoreSessionStore`，与 SP 实现并存、用 `BuildConfig` 开关切换 → ⑤ 真机验证：冷启动首屏、切语言/字体/深色、切域名重启、登出再登录、备份导出/导入（新旧格式各一次）、从旧版本升级（带 3 个旧 SP 文件）→ ⑥ 删除 SP 实现与 `preference-ktx` |
| 验收 | `grep` 不到 `androidx.preference`、`SharedPreferences`（`DataMigration` 内除外）；`runBlocking` 只出现在 `HInitializer`；上述 6 个真机场景通过；`BackupManager` 能导入 Phase 2 之前版本的备份文件 |
| 风险 | 中。最大风险是**首屏同步读**（约束 1）和**多进程 Widget/Worker**（约束 2）；其次是序列化字段演进纪律（约束 6）——写进 README_TECH 约定 |
| 回滚 | ④ 的开关可一键切回 SP 实现；⑥ 之前都可回滚 |

### Phase 4 — 依赖注入（M–L）

| 项 | 内容 |
|---|---|
| 目标 | 引入 DI 容器（D-7：Hilt 首选，Koin 备选），ViewModel / Worker / Application 边界依赖显式；`object` 单例经容器暴露 |
| 前置 | Phase 3 完成 |
| 待定 | D-7 的 spike 结论（附录 D） |
| 范围 | I1、I2、I4；S15 的收尾（`ServiceCreator`/`HanimeNetwork` 接收注入的 `SettingsStore`，`HANIME_BASE_URL` 快照问题彻底消失）；§3.8 容器边界 |
| 实施顺序 | ① spike（附录 D 清单，时间盒 2 小时）→ ② Gradle：插件 + KSP 编译器 +（Hilt）Manifest 移除 `WorkManagerInitializer`、Application 实现 `Configuration.Provider` → ③ `@HiltAndroidApp` + 4 个 `@AndroidEntryPoint`，确认现有 `viewModel()` 全部仍可构造 → ④ `AppModule`：绑定 `SettingsStore`/`SessionStore`/`DataStore` 实例、`AppSession`（D-5，吸收 `AppViewModel` 全部职责后删除 `AppViewModel`）、`ServiceCreator`/`HanimeNetwork` 转 class 并注入 store、其余 `object` 经 `@Provides` 暴露 → ⑤ 2 个 Worker 改 `@HiltWorker` → ⑥ VM 逐页迁移：`@HiltViewModel` + `hiltViewModel()`，去掉 `(application)` 构造（本阶段只改构造与注入，**不改状态写法**——那是 Phase 5） |
| 验收 | `grep` 结果：`class \w+ViewModel\(application` 为 0；`@HiltViewModel`（或 `@KoinViewModel`）数量 = VM 类数量；`AppViewModel` 不存在；`ProxySelector.setDefault(HProxySelector(settingsStore))` 在 `Application.onCreate`；`WorkManager` 自定义工厂生效（下载任务可正常启动）；冷启动耗时对比 Phase 3 基线增幅 < 50ms |
| 风险 | 中。① Hilt KSP 与 Kotlin 2.4.10 / AGP 9.3.1 的兼容性是 spike 第一项；② `hiltViewModel()` 与 Navigation 3 `NavDisplay` 的 `ViewModelStoreOwner` 配合需在 spike 中验证；③ 构建时间增加（KSP + 聚合任务），接受；④ 增量迁移期间两种 VM 构造方式并存——是过渡态，Phase 4 结束必须清零 |
| 回滚 | ②–④ 是新增，⑥ 逐页提交可逐步回滚；若 spike 失败转 Koin，⑥ 的 `hiltViewModel()` 换 `koinViewModel()`，其余设计不变 |

### Phase 5 — ViewModel 层约定（L）

| 项 | 内容 |
|---|---|
| 目标 | 落实 §3.1 白名单与写操作模板；消除全局可变状态与重复缓存 |
| 前置 | Phase 4 |
| 范围 | S5、S6（收尾：确认 `AppSession` 唯一入口）、S7、S10、S11、S12、S13、S14、S16、S18、I3（`BaseViewModel` 整体删除）、R7 |
| 工作内容 | ① `VideoViewModel`：去 LiveData、去 Compose state、双写状态合并、`SharedFlow<PageState<…>>` 结果流改 `Effect`；② 统一 `PageStateCache` 替换 3 处裸 Map；③ `SearchViewModel`/`SearchScreen` 的 `SavedStateHandle` 双写与 `refreshTriggerFlow` 环路消除；④ `CheckInCalendarViewModel` 回调改 StateFlow；⑤ 抽 `HAnalytics.logResult(event, params, state)` 收编 8 处样板；⑥ `HomePageViewModel`/`GetchuPreviewViewModel` 搬到 `ui/viewmodel/`，`HomePageViewModel` 的 Firebase 读取挪到 `logic/AnnouncementRepo`；⑦ "先赋值再调用"改为方法参数；⑧ `MyListViewModel` 父子结构删除，页面各自取 `FavSubViewModel`/`WatchLaterSubViewModel` |
| 验收 | `grep` 结果：`ui/viewmodel/` 下无 `LiveData`、`mutableStateOf`；`ui/` 下无 `class …ViewModel` 位于 `viewmodel/` 之外；`BaseViewModel` 不存在；`VideoViewModel` 中 `selectedTabIndex` 只有一个存储位置；`onResult:` 在 VM 签名中为 0；`import …AppSession.csrfToken` 形式的静态导入为 0 |
| 风险 | 中。`VideoViewModel` 改动面大（视频页 1273 行宿主），**逐项提交**，每项跑一次播放页手动回归：起播 / 切清晰度 / 全屏 / PiP / 收藏 / 评论 / 关键帧 |

### Phase 6 — UI 层（M–L）

| 项 | 内容 |
|---|---|
| 目标 | 页面只消费状态、发意图；反馈与对话框状态单一化；数据访问边界落实 |
| 前置 | Phase 5 |
| 范围 | S8（`ActionPrompts` 新增 + Snackbar 清零 + 3 个 VM 层 Toast 调用改 Effect）、S9、R2（保留，文档化为唯一被动提示通道）、R3、R8；§3.7 的 DAO/Firebase 收口；`DownloadRoute.handleEvent` 下沉；乐观 Toast 改结果驱动 |
| 验收 | `showSnackbar(` / `SnackbarHost` 在代码库中为 0；`ActionPrompts.show` 调用点 ≥ 1 且全部带操作；`GlobalToasts.show` 在 `ui/viewmodel/` 下为 0；`var show\w+ by remember` 在 `ui/` 下为 0；`ui/` 下无 `Database.instance`/`Database.getDatabase`；`*Route.kt` 中无 `scope.launch(Dispatchers.IO)`；`GlobalDialogs.show` 调用点 ≤ 1 且有注释说明为何不能走页面状态；`ActionPrompts` 在计划支持的全部机型上触摸穿透正常 |
| 风险 | 中低。纯页面层重构，逐页提交；`Popup` 穿透需真机清单 |

### Phase 7 — 组件与列表（可选，S–M）

| 项 | 内容 |
|---|---|
| 目标 | 评估并（若可行）用 `Modifier.animateItem()` 替换 `AnimatedLazy` 影子 API；`PageIndicator` → M3 `HorizontalPagerIndicator`（可选） |
| 前置 | Phase 6 |
| 待定 | D-4 |
| 范围 | R1 |
| 做法 | 先在 1–2 个非播放页列表（如 `AboutAppScreen`、`HKeyframesScreen`）试验 `animateItem()`，对比观感与帧率；播放页因 `VideoCollapsingHeader` 的"禁用 item 入场动画"约定（见 README_TECH §8.8）单独评估 |
| 验收 | 若替换：`ui/component/lazy/AnimatedLazy.kt` 删除，38 个文件改 import；若不替换：在 `AnimatedLazy.kt` 头注释写明"为何不用 `animateItem`"，R1 关闭 |
| 风险 | 中。38 个列表页的观感变化；播放页闪烁回归风险 |

### Phase 8 — 文档同步（S）

| 项 | 内容 |
|---|---|
| 目标 | `README_TECH.md` 重写为整改后的真实架构与约定；新增"状态载体白名单"、"偏好存储与 DataStore 约束"、"依赖注入边界与静态访问白名单"、"分页列表"、"反馈通道"、"对话框状态"六节；删除所有不存在的类型/文件引用 |
| 前置 | Phase 0–7（或决定跳过的阶段） |
| 验收 | 文档中每个 `文件名.kt` / 类名都能在代码库中 `grep` 到；新成员按文档能找到唯一的正规写法 |

---

## 5. 明确不做的事（护栏）

- **DI 只在 Phase 4 一次性引入**，此前任何阶段不得零散加入 DI 相关代码；选定框架后不再混用第二种容器。
- **不引入 MVI/状态机框架**（Orbit、Mavericks、Molecule）：`StateFlow + SharedFlow<Effect>` 足够，框架只会增加第二种写法。
- **不拆 Gradle 模块**：`:app` 单模块不是本次问题；拆模块是独立议题（Hilt 在单模块下同样适用）。
- **不做 DataStore Multi-process**：Widget 与 Worker 都在主进程（Worker 默认），用 `isMainProcess()` 守卫即可。
- **不动 `Parser.kt`、`ui/player/kernel/`、`MpvKernel`/`ExoPlayerKernel`**：这些是高风险且与本次议题无关的区域。
- **不在 Phase 2 做 SP 响应式补丁**（如给 `Preferences` 加 listener）：目标后端是 DataStore，这类工作是弃子。
- **不把重构与行为修复混在一个 commit**：Phase 2b（备份补齐）与各阶段的"顺带修复"单独提交。
- **不把 `HanimePlayerController` 纳入 DI 容器**：它随页面 `remember`/`DisposableEffect` 生灭，是 Compose 生命周期对象。

---

## 6. 决策记录

| # | 决策 | 结论 | 理由 / 备注 | 影响阶段 |
|---|---|---|---|---|
| D-1 | 瞬时提示统一为？ | ✅ **自定义 Toast**；带操作按钮的提示走新增 `ActionPrompts`；Snackbar 全部移除 | 121 vs 3 的调用面；`GlobalToasts` 有分级颜色、堆叠去重、不拦截触摸等能力。Snackbar 需要 Scaffold 槽位，是"第二套系统"的根源 | 6 |
| D-2 | DataStore 类型 | ✅ **Serialization DataStore + 类型化 data class** | 编译期类型安全，根治"Float 存成 String"；键名从代码中消失（S3 永不复发）；备份即序列化 | 2、3 |
| D-3 | 拆 `AppSettings` + `SessionState`？ | ✅ **拆** | 与现状一致；登出 = 整体清空；cookie 刷新不触发设置序列化 | 2、3 |
| D-4 | `AnimatedLazy` 去留 | ⏳ **到时看情况**：Phase 7 先试验再定 | 判定条件：非播放页试验 `animateItem()` 观感不劣于现状且帧率持平；播放页单独评估无闪烁回归 | 7 |
| D-5 | `AppViewModel` 处置 | ✅ **改普通单例 `AppSession`**（DI `@Singleton`） | 承载的是进程级状态（csrf、下载数、更新检查）；DI 后不再是静态 `object`，由容器管理 | 4 |
| D-6 | 备份是否包含登录态 | ✅ **包含**——早期备份改造遗漏，需补齐 | 备份为明文 JSON，文案提示"包含登录凭据" | 2b |
| D-7 | DI 框架 | ⏳ **Hilt 首选，Koin 备选**，先 spike（附录 D） | Hilt：编译期校验、第一方集成；Koin：无代码生成、不受 Kotlin 版本牵制。判定条件：spike 清单全部通过 → Hilt；任一失败 → Koin | 4 |

---

## 附录 A：偏好键清单与迁移映射（Phase 2 的 ③ 补全为逐键表格）

当前三个文件、按键分类的归属草案。Phase 2 要求把每一行展开为「旧文件 / 旧 key / 旧类型 / 新字段路径 / 新类型 / 默认值」。

| 分组（`AppSettings.*`） | 来源文件 | 内容 | 备注 |
|---|---|---|---|
| `network` | `_preferences` | 域名/镜像站/内置 Hosts/备用 CDN/DoH/代理 | `HProxySelector`、`HDns`、`ServiceCreator` 同步读 → `snapshot.network` |
| `player` | `_preferences` | 内核/倍速/灵敏度/长按倍速/底部进度/PiP/续播/自动连播/清晰度/语言 | `PlayerDefaults` 提供默认值 |
| `mpv` | `_preferences` | profile/gpu-next/插帧/去色带/丢帧/硬解/缓存/TLS/超时/自定义参数 | — |
| `download` | `_preferences` | 并发数/限速/私有存储/SAF uri/自动分组/分组名规则/折叠 | `SpeedLimitInterceptor` 读限速 |
| `appearance` | `_preferences` | 深色/主题色/纯黑/语言/字体缩放/显示大小 | `AppLocale.wrap()` 启动期同步读 → 必须走 `snapshot` |
| `hKeyframe` | `_preferences` | 启用/共享启用/优先共享/倒计时提醒/倒计时显示评论 | — |
| `home` | `_preferences` | 横向卡片数 ×4/搜索网格列数 ×4/分类顺序/隐藏/相关影片标签页/搜索分页/已看角标/进度阈值 | 横向卡片数当前以 String 存 Float，**迁移时修正类型** |
| `update` | `<pkg>` + `_preferences` | CI 频道/弹窗间隔/上次弹窗时间/`update_node_id` | 注意当前**跨两个文件** |
| `misc` | `_preferences` + `setting_pref` | 使用须知/剪贴板去重/假图标/分析开关/退出确认/预测返回/公告关闭时间 | `last_dismiss_time` 当前在第三个文件 `setting_pref` |
| **`SessionState`** | `<pkg>` + `_preferences` | `already_login` / `cookie` / `cf_cookie`（`<pkg>`）+ `saved_user_id`（`_preferences`） | 当前**跨两个文件**，迁移时合并；进备份（D-6） |

已知的类型/默认值问题（迁移时一并修正）：`horizontal_card_count_*`（String→Float）、`player_speed`/`long_press_speed_times`（String→Float）、`video_language`（默认值 `zhs`/`zht` 二选一）、`doh_preset`/`mpv_profile` 等字符串枚举（→ Kotlin enum，序列化名保持原字符串）。

## 附录 B：DataStore 迁移技术要点速查

| 关注点 | 结论 |
|---|---|
| 首屏同步读 | `HInitializer` 中 `runBlocking { data.first() }` 一次（主进程），之后读 `snapshot`；业务代码禁止 `runBlocking` |
| 创建时机 | androidx.startup 的 `InitializationProvider.onCreate` 先于 `Application.onCreate`，`Activity.attachBaseContext` 更晚——时序成立 |
| 多进程 | `HInitializer` 在所有进程执行，DataStore 实例只在 `isMainProcess()` 时创建；Phase 4 后改由 DI `@Singleton @Provides` 保证唯一 |
| 序列化器 | `OkioSerializer<AppSettings>` + `kotlinx.serialization.json`；文件名建议 `app_settings.json` / `session.json`（官方示例惯例） |
| 旧数据迁移 | 自定义 `DataMigration`：读 3 个 SP 文件 → 附录 A 映射 → 写入 → 清空旧文件；类型修正在此完成 |
| 备份 | 新格式 = 序列化 `AppSettings` + `SessionState`（D-6）；旧格式 `Map<String, PreferenceValue>`（无登录态）导入复用附录 A 映射 |
| 字段演进 | 新字段必须 `= 默认值`；重命名字段用 `@SerialName` 保留旧名；删字段前先标 `@Deprecated` 一个版本 |
| 写入节流 | 当前键位里没有高频写项，无需额外处理 |
| 依赖 | `+ androidx.datastore:datastore`（+ `datastore-core-okio`，以官方示例为准）；`- androidx.preference:preference-ktx`（Phase 3 结束） |

## 附录 C：问题 → 阶段 对照

| 问题 | 阶段 | 问题 | 阶段 | 问题 | 阶段 |
|---|---|---|---|---|---|---|
| S1 | 1 | S12 | 5 | R1 | 7（可选，D-4） |
| S2 | 2→3 | S13 | 1 + 5/6 | R2 | 6（保留并文档化） |
| S3 | 2 | S14 | 5 | R3 | 6 |
| S4 | 2→3 | S15 | 2→4 | R4 | 0 |
| S5 | 5 | S16 | 5 | R5 | 2 |
| S6 | 4→5 | S17 | 1 | R6 | 0 |
| S7 | 5 | S18 | 5 | R7 | 5 |
| S8 | 6 | S19 | 2b（行为修复） | R8 | 6 |
| S9 | 6 | I1 | 4 | D1–D8 | 0 |
| S10 | 5 | I2 | 4 | D9 | 0（完整重写：8） |
| S11 | 5 | I3 / I4 | 4 | — | — |

## 附录 D：DI 接入清单（Phase 4 实施材料）

**D.1 选型对比**

| 维度 | Hilt | Koin |
|---|---|---|
| 依赖图校验 | 编译期（KSP） | 运行期（`koin-annotations` 可做编译期 `checkModules`） |
| 代码生成 | 需要（`hilt-android-compiler` via KSP + 聚合任务） | 不需要（DSL 模块） |
| 与 Kotlin 版本耦合 | 有（Dagger KSP 处理器需跟进新 Kotlin） | 无 |
| Compose 入口 | `hiltViewModel()`（`androidx.hilt:hilt-navigation-compose`） | `koinViewModel()`（`koin-androidx-compose`） |
| WorkManager | `@HiltWorker` + `HiltWorkerFactory` | `koin-androidx-workmanager` + `KoinWorkerFactory` |
| 构建时间 | 冷构建约 +10–20s | 几乎不变 |
| 适用理由 | 单模块也适用；第一方推荐路线 | 无代码生成、工具链风险最低 |

**D.2 spike 清单（时间盒 2 小时，任一失败即转 Koin）**

1. `com.google.dagger.hilt.android` 插件 + `hilt-android-compiler`（KSP）在 **Kotlin 2.4.10 / AGP 9.3.1 / KSP 2.3.11** 下 `assembleDebug` 通过。
2. `@HiltAndroidApp` + `MainActivity @AndroidEntryPoint` 启动；`hiltViewModel()` 在 Navigation 3 `NavDisplay` 的入口中取到 VM（`NavEntry` 的 `ViewModelStoreOwner` 由 `rememberViewModelStoreNavEntryDecorator` 提供——验证 `LocalViewModelStoreOwner` 可用）。
3. `@HiltWorker` + `Configuration.Provider` + Manifest 移除 `WorkManagerInitializer` 后，`WorkManager.getInstance()` 按需初始化正常，`HanimeDownloadWorker` 可被调度。
4. 增量兼容：未标注 `@HiltViewModel` 的现有 `XxxViewModel(application)` 仍能被默认 `viewModel()` 构造（`HiltViewModelFactory` 回退到默认工厂）。
5. 冷构建时间对比基线。

**D.3 接入范围**

| 项 | 数量 | 改动 |
|---|---|---|
| Application | 1 | `@HiltAndroidApp`；`Configuration.Provider`；`@Inject lateinit var` 取 `SettingsStore` 构造 `HProxySelector` |
| Activity | 4 | `@AndroidEntryPoint`（`BaseActivity`/`BaseFragmentActivity` 保持不注解） |
| ViewModel | ≈20 | `@HiltViewModel @Inject constructor(...)`；去 `(application)`；`SearchViewModel` 保留 `SavedStateHandle` 注入 |
| Worker | 2 | `@HiltWorker @Inject constructor(@Assisted ctx, @Assisted params, deps…)` |
| Module | 1–3 | `AppModule`（store/session/DataStore）、`NetworkModule`（`ServiceCreator`、`HanimeNetwork`、`OkHttp`）、`DataModule`（`object` Repo 经 `@Provides`） |
| Manifest | 1 处 | `InitializationProvider` 块内 `<meta-data android:name="androidx.work.WorkManagerInitializer" tools:node="remove"/>` |
| 静态访问白名单 | 2 | `AppLocale.wrap()`、`HInitializer`——其余禁止 |

**D.4 与其他阶段的衔接**

- Phase 3 的 `DataStore` 实例、`SettingsStore`/`SessionStore` 实现直接成为 `AppModule` 的绑定，无需改动。
- Phase 5 删除 `BaseViewModel` 的前提是本阶段 ⑥ 完成（所有 VM 不再需要 `application` 构造）。
- Phase 6 的 `hiltViewModel()` 替换在本阶段 ⑥ 已完成，Phase 6 只改状态写法。

---

## 实施记录

| 日期 | 阶段 | 状态 | 备注 |
|---|---|---|---|
| 2026-11-30 | — | 文档 v1 建立 | 全量审计后建立方向与顺序 |
| 2026-11-30 | — | 文档 v2 | D-1~D-6 拍板；新增 Phase 4 DI（D-7 待 spike）；Phase 4–7 顺延为 5–8；新增 Phase 2b 备份补齐 |
| 2026-11-30 | 0 | ✅ | D1–D9、R4、R6 全部完成，`:app:compileDebugKotlin` 通过；19 文件 +81/−960，另 2 处重命名；验收通过 |
