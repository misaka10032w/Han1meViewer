package com.yenaly.han1meviewer.logic.prefs

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import com.yenaly.han1meviewer.logic.prefs.AppDataStore.init
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlin.time.Duration.Companion.milliseconds

private const val TAG = "AppDataStore"
private const val INITIAL_READ_ATTEMPTS = 3
private const val INITIAL_READ_RETRY_MILLIS = 50L
private const val COLLECT_RETRY_MAX = 5
private const val COLLECT_RETRY_MILLIS = 200L

/**
 * DataStore 实例与 store 的进程内唯一入口，由 [com.yenaly.han1meviewer.app.HInitializer] 在主进程启动期调用 [init]。
 *
 * [init] 不阻塞：首个快照（含旧 SharedPreferences 迁移）在 IO 协程里预加载；
 * 同步读取路径（AppLocale.wrap 的 attachBaseContext、网络拦截器）通过 [DataStoreHolder.snapshot] 惰性等待同一个结果，
 * 通常在 Application.onCreate 跑完后数据早已就绪。业务代码禁止 runBlocking。
 */
object AppDataStore {

    @Volatile
    lateinit var settings: AppSettingsStore
        private set

    @Volatile
    lateinit var session: SessionStore
        private set

    @Volatile
    private var initialized = false

    /** 线程安全、幂等；非主进程直接跳过。 */
    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        // 非主进程（如崩溃查看器的 :crashx_error）不碰真实文件：给一份临时文件背书的 store，
        // 让 Application 的依赖注入能完成，否则崩溃查看器自己会先崩掉
        if (!context.isMainProcess()) {
            val appContext: Context = context as? Application ?: context.applicationContext
            settings = AppSettingsStore(inMemoryDataStore(appContext, AppSettings.serializer(), AppSettings()), scope)
            session = SessionStore(inMemoryDataStore(appContext, SessionState.serializer(), SessionState()), scope)
            initialized = true
            _ready.value = true
            return
        }
        // attachBaseContext 阶段 getApplicationContext() 返回的可能是尚未 attach 的 Application（mBase 为 null，
        // 调 filesDir 直接 NPE）；传入的 context 若已是 Application 就直接用
        val appContext: Context = context as? Application ?: context.applicationContext

        val settingsFile = appContext.dataStoreFile("app_settings.json")
        val sessionFile = appContext.dataStoreFile("session.json")
        val settingsDataStore = DataStoreFactory.create(
            serializer = KotlinxSerializer(AppSettings.serializer(), AppSettings()),
            corruptionHandler = ReplaceFileCorruptionHandler { AppSettings() },
            migrations = listOf(LegacySettingsMigration(appContext, settingsFile)),
            produceFile = { settingsFile },
        )
        val sessionDataStore = DataStoreFactory.create(
            serializer = KotlinxSerializer(SessionState.serializer(), SessionState()),
            corruptionHandler = ReplaceFileCorruptionHandler { SessionState() },
            migrations = listOf(LegacySessionMigration(appContext, sessionFile)),
            produceFile = { sessionFile },
        )

        settings = AppSettingsStore(settingsDataStore, scope)
        session = SessionStore(sessionDataStore, scope)
        initialized = true
        initAtMillis = SystemClock.elapsedRealtime()

        scope.launch(Dispatchers.IO) {
            awaitReady()
            // 两个 store 都读成功（迁移已执行）后才删旧 SP 文件；首读失败则保留，下次启动再迁
            cleanUpLegacyFiles(appContext) { !settings.initialFailed && !session.initialFailed }
        }
    }

    private var initAtMillis = 0L

    /** 两个 store 的首个快照都已写入内存。 */
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    val isReady: Boolean
        get() = _ready.value

    suspend fun awaitReady() {
        settings.awaitInitial()
        session.awaitInitial()
        if (!_ready.value) {
            _ready.value = true
            // 启动诊断：首帧依赖这两个值（主题 / 使用须知）
            val failed = settings.initialFailed || session.initialFailed
            Log.i(
                TAG,
                "快照就绪 ${SystemClock.elapsedRealtime() - initAtMillis}ms" +
                        (if (failed) "（首读失败，沿用默认值）" else "") +
                        ": darkMode=${settings.snapshot.appearance.darkMode}, " +
                        "usageNoticeAccepted=${settings.snapshot.misc.usageNoticeAccepted}, " +
                        "loggedIn=${session.snapshot.isLoggedIn}"
            )
        }
    }

    /**
     * 供 Activity 在 attachBaseContext 开头调用：阻塞到两个 store 的首个快照都已写入内存，
     * 之后的组合不会先看到默认值。预加载已完成时立即返回。
     */
    fun ensureLoaded() = runBlocking { awaitReady() }
}

/**
 * 包一层 DataStore，对外提供同步快照。
 * - [update]：挂起直到写入完成，之后读 [snapshot] 一定拿到新值；
 * - [set]：同步更新内存快照、异步落盘（同 SharedPreferences.apply），用于设置项开关，后续同步读到的已是新值。
 *   transform 会被应用两次（一次于内存快照、一次于 DataStore 当前值），必须是绝对赋值，不能基于旧值做增量。
 * 读写的异常只记录日志，不让设置层的问题炸掉进程。
 */
abstract class DataStoreHolder<T : Any>(
    private val dataStore: DataStore<T>,
    private val default: T,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(default)
    val state: StateFlow<T> = _state.asStateFlow()

    /**
     * 首次读取只做一次；IO 预加载与同步读取的等待共享同一个结果。瞬时失败重试几次，
     * 仍失败则沿用默认值并记 [initialFailed]——此时不能当作"已就绪"去清理旧数据。
     */
    private val initial: Deferred<T> = scope.async(Dispatchers.IO) {
        var lastError: Exception? = null
        repeat(INITIAL_READ_ATTEMPTS) {
            try {
                return@async dataStore.data.first()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                delay(INITIAL_READ_RETRY_MILLIS.milliseconds)
            }
        }
        initialFailed = true
        Log.w(TAG, "首次读取失败，暂用默认值", lastError)
        default
    }

    @Volatile
    var initialFailed = false
        private set

    init {
        scope.launch {
            dataStore.data
                // 一次读失败不应让 collector 永久停掉，否则后续写入无法同步回快照
                .retryWhen { e, attempt ->
                    Log.w(TAG, "读取设置失败，第 ${attempt + 1} 次重试", e)
                    delay(COLLECT_RETRY_MILLIS.milliseconds)
                    attempt < COLLECT_RETRY_MAX
                }
                .catch { e -> Log.w(TAG, "读取设置失败，沿用当前快照", e) }
                .collect { _state.value = it }
        }
    }

    /**
     * 首次读取的结果是否已写入 [_state]。不能只看 [initial]是否完成：把结果写进 [_state] 的是主线程上的 collector，
     * 它要等当前主线程消息结束才会跑，而启动期的同步读取正是在同一条消息里发生的。
     */
    @Volatile
    private var initialApplied = false

    suspend fun awaitInitial() {
        if (initialApplied) return
        val value = initial.await()
        _state.value = value
        initialApplied = true
    }

    /** 同步快照；预加载尚未完成时当前线程阻塞等待（通常只剩 0~几 ms）。 */
    val snapshot: T
        get() {
            if (!initialApplied) runBlocking { awaitInitial() }
            return _state.value
        }

    suspend fun update(transform: (T) -> T) {
        try {
            _state.value = dataStore.updateData(transform)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "写入设置失败", e)
        }
    }

    fun set(transform: (T) -> T) {
        _state.update(transform)
        scope.launch {
            try {
                dataStore.updateData(transform)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "落盘设置失败", e)
            }
        }
    }
}

class AppSettingsStore(dataStore: DataStore<AppSettings>, scope: CoroutineScope) :
    DataStoreHolder<AppSettings>(dataStore, AppSettings(), scope)

class SessionStore(dataStore: DataStore<SessionState>, scope: CoroutineScope) :
    DataStoreHolder<SessionState>(dataStore, SessionState(), scope) {

    // 初始值用常量而不是 snapshot：构造期读 snapshot 会立刻阻塞等待加载
    val isLoggedIn: StateFlow<Boolean> =
        state.map { it.isLoggedIn }.distinctUntilChanged().stateIn(scope, SharingStarted.Eagerly, false)

    fun login(cookie: String) = set {
        it.copy(isLoggedIn = true, loginCookie = cookie)
    }

    fun logout() = set { it.loggedOut() }

    /** 同 [logout]，但等落盘完成再返回。 */
    suspend fun logoutAndPersist() = update { it.loggedOut() }
}

/** 登出：清空登录字段，保留 Cloudflare cookie。 */
private fun SessionState.loggedOut() = copy(isLoggedIn = false, loginCookie = "", userId = "")

/** 以临时文件为后端的 DataStore，仅供非主进程占位使用。 */
private fun <T : Any> inMemoryDataStore(context: Context, serializer: KSerializer<T>, default: T): DataStore<T> =
    DataStoreFactory.create(
        serializer = KotlinxSerializer(serializer, default),
        corruptionHandler = ReplaceFileCorruptionHandler { default },
        produceFile = { File.createTempFile("ds_placeholder", ".json", context.cacheDir) },
    )


internal fun Context.isMainProcess(): Boolean {
    val pid = Process.myPid()
    val am = getSystemService(ActivityManager::class.java) ?: return false
    return am.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName == packageName
}

private class KotlinxSerializer<T : Any>(
    private val serializer: KSerializer<T>,
    override val defaultValue: T,
) : Serializer<T> {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    override suspend fun readFrom(input: InputStream): T = try {
        json.decodeFromString(serializer, input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        // DataStore 约定：解析失败抛 CorruptionException，交给 corruptionHandler 回落默认值而不是崩溃
        throw CorruptionException("设置文件解析失败", e)
    }

    override suspend fun writeTo(t: T, output: OutputStream) {
        withContext(Dispatchers.IO){
            output.write(json.encodeToString(serializer, t).encodeToByteArray())
            output.flush()
        }
    }
}
