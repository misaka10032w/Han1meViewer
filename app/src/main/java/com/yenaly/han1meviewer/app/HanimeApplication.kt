package com.yenaly.han1meviewer.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.developer.crashx.config.CrashConfig
import com.google.firebase.Firebase
import com.google.firebase.analytics.analytics
import com.google.firebase.crashlytics.crashlytics
import com.google.firebase.crashlytics.setCustomKeys
import com.google.firebase.database.database
import com.google.firebase.remoteconfig.remoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings
import com.yenaly.han1meviewer.BuildConfig
import com.yenaly.han1meviewer.constant.DOWNLOAD_NOTIFICATION_CHANNEL
import com.yenaly.han1meviewer.constant.FirebaseConstants
import com.yenaly.han1meviewer.logic.crash.CrashRecorder
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.constant.UPDATE_NOTIFICATION_CHANNEL
import com.yenaly.han1meviewer.base.AppLocale
import com.yenaly.han1meviewer.base.BaseApplication
import coil3.annotation.ExperimentalCoilApi
import com.yenaly.han1meviewer.logic.network.HDns
import com.yenaly.han1meviewer.logic.network.NoFailureCacheStrategy
import com.yenaly.han1meviewer.logic.network.HProxySelector
import com.yenaly.han1meviewer.logic.network.interceptor.UserAgentInterceptor
import com.yenaly.han1meviewer.logic.prefs.AppSettingsStore
import com.yenaly.han1meviewer.logic.prefs.isMainProcess
import com.yenaly.han1meviewer.logic.session.AppSession
import com.yenaly.han1meviewer.ui.activity.MainActivity
import com.yenaly.han1meviewer.util.ui.AnimeShaders
import com.yenaly.han1meviewer.util.analytics.HAnalytics
import com.yenaly.han1meviewer.util.ui.ThemeUtils
import dagger.hilt.android.HiltAndroidApp
import `is`.xyz.mpv.MPVLib
import okhttp3.OkHttpClient
import java.net.ProxySelector
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * @project Hanime1
 * @author Yenaly Liew
 * @time 2022/06/08 008 17:32
 */
@HiltAndroidApp
class HanimeApplication : BaseApplication(), SingletonImageLoader.Factory, Configuration.Provider {

    @Inject
    lateinit var appSession: AppSession

    @Inject
    lateinit var settingsStore: AppSettingsStore

    @Inject
    lateinit var hiltWorkerFactory: HiltWorkerFactory

    // WorkManager 改为按需初始化（Manifest 已移除默认初始化器），用 Hilt 的工厂创建 @HiltWorker
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(hiltWorkerFactory).build()

    companion object {
        const val TAG = "HanimeApplication"

        /**
         * 全局图片内存缓存上限。
         *
         * Coil3 默认会使用堆的 20%，在 256 MB 堆的设备上约 51 MB；再叠加播放器缓冲后
         * 很容易触发 OOM。统一限制到 32 MB，并让所有页面共用同一个 ImageLoader。
         */
        private const val IMAGE_MEMORY_CACHE_BYTES = 32L * 1024 * 1024
    }

    @OptIn(ExperimentalCoilApi::class)
    override fun newImageLoader(context: Context): ImageLoader {
        return ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizeBytes(IMAGE_MEMORY_CACHE_BYTES)
                    .build()
            }
            // 下载封面等非 Compose 场景统一走全局 ImageLoader，在这里挂上 HDns、超时与应用统一的 UA
            //（代理沿用全局默认的 ProxySelector）。
            // 缓存策略换成 NoFailureCacheStrategy：Coil 默认会把 410 等失败响应写进磁盘缓存并直接复用，
            // 封面一旦 410 过就会一直失败（不走网络、换令牌无效），这里只缓存 2xx 并忽略已缓存的失败。
            // 手动注册的组件排在 ServiceLoader 默认组件之前，会优先生效。
            .components {
                add(
                    OkHttpNetworkFetcherFactory(
                        callFactory = {
                            OkHttpClient.Builder()
                                .connectTimeout(5, TimeUnit.SECONDS)
                                .dns(HDns())
                                .addInterceptor(UserAgentInterceptor)
                                .build()
                        },
                        cacheStrategy = { NoFailureCacheStrategy },
                    )
                )
            }
            .build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // #676 部分情况下会OOM，设置内存上限
        // UI_HIDDEN 是官方推荐释放 Bitmap 等界面资源的等级，同时也能覆盖后台内存压力。
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            SingletonImageLoader.get(this).memoryCache?.clear()
        }
    }

    private fun initCrashX() {
        CrashConfig.Builder.create()
            .backgroundMode(CrashConfig.BACKGROUND_MODE_SHOW_CUSTOM)
            .enabled(true)
            .includeDeviceInfo(true)
            .showErrorDetails(true)
            .showRestartButton(true)
            .showCloseButton(true)
            .showReportButton(true)
            .showCopyButtonInDetails(true)
            .logErrorOnRestart(true)
            .trackActivities(true)
            .minTimeBetweenCrashesMs(3000)
            .errorTitle(getString(R.string.crash_title))
            .errorDrawable(R.drawable.h_chan_cry)
            .errorMessage(getString(R.string.crash_message))
            .restartButtonText(getString(R.string.crash_restart))
            .closeButtonText(getString(R.string.crash_close))
            .detailsButtonText(getString(R.string.crash_details))
            .reportButtonText(getString(R.string.crash_report))
            .copyButtonText(getString(R.string.crash_copy))
            .restartActivity(MainActivity::class.java)
            .apply()
    }

    override fun onCreate() {
        super.onCreate()
        if (!isMainProcess()) return
        initCrashX()
        ThemeUtils.applyDarkModeFromPreferences(this)
        ProxySelector.setDefault(HProxySelector(settingsStore))
        HProxySelector.rebuildNetwork()
        initFirebase()
        initNotificationChannel()
        MPVLib.create(applicationContext)
        // Android 上禁止 mpv 的 ytdl hook：加载失败时它会启动 yt-dlp/youtube-dl 子进程，
        // 而当前 libmpv 的 raw clone 子进程路径可能触发 fdsan SIGABRT。
        // 必须在 MPVLib.init() 之前设置，避免内置 ytdl_hook.lua 被加载。
        val ytdlResult = MPVLib.setOptionString("ytdl", "no")
        if (ytdlResult < 0) {
            Log.e(TAG, "Failed to disable MPV ytdl hook: $ytdlResult")
        }
        MPVLib.init()

        if (AnimeShaders.copyShaderAssets(applicationContext) <= 0) {
            Log.w(TAG, "Shader 复制失败")
        }
        if (AnimeShaders.copyCertAssets(applicationContext) <= 0) {
            Log.w(TAG, "cert 复制失败")
        }
        val selected = Preferences.fakeLauncherIcon
        switchLauncher(selected)
        CrashRecorder.init(this)
    }

    private fun initFirebase() {
        // 用于处理 Firebase Analytics 初始化
        Firebase.analytics.setAnalyticsCollectionEnabled(Preferences.isAnalyticsEnabled)
        // 用于处理 Firebase Crashlytics 初始化
        Firebase.crashlytics.apply {
            isCrashlyticsCollectionEnabled = !BuildConfig.DEBUG
            setCustomKeys {
                key(
                    FirebaseConstants.APP_LANGUAGE,
                    AppLocale.preferredLanguage.toLanguageTag()
                )
                key(
                    FirebaseConstants.VERSION_SOURCE,
                    BuildConfig.VERSION_SOURCE
                )
            }
            // 网络环境上下文键（站点/镜像/代理/DoH 等），崩溃时用于还原用户网络配置
            HAnalytics.updateNetworkContextKeys()
        }
        // 用于处理 Firebase Remote Config 初始化
        Firebase.remoteConfig.apply {
            setConfigSettingsAsync(remoteConfigSettings {
                minimumFetchIntervalInSeconds = if (BuildConfig.DEBUG) 0 else 3 * 60 * 60
                fetchTimeoutInSeconds = 10
            })
            setDefaultsAsync(FirebaseConstants.remoteConfigDefaults)
            fetchAndActivate().addOnCompleteListener {
                appSession.getLatestVersion(delayMillis = 200)
            }
        }
        Firebase.database.setPersistenceEnabled(true)
    }

    private fun initNotificationChannel() {
        val nm = NotificationManagerCompat.from(this)

        val hanimeDownloadChannel = NotificationChannelCompat.Builder(
            DOWNLOAD_NOTIFICATION_CHANNEL,
            NotificationManagerCompat.IMPORTANCE_HIGH
        ).setName("Hanime Download").build()
        nm.createNotificationChannel(hanimeDownloadChannel)

        val appUpdateChannel = NotificationChannelCompat.Builder(
            UPDATE_NOTIFICATION_CHANNEL,
            NotificationManagerCompat.IMPORTANCE_HIGH
        ).setName("App Update").build()
        nm.createNotificationChannel(appUpdateChannel)
    }
    fun switchLauncher(alias: String) {
        val pm = packageManager

        val allAliases = listOf(
            "com.yenaly.han1meviewer.LauncherAliasDefault",
            "com.yenaly.han1meviewer.LauncherFakeCalc",
            "com.yenaly.han1meviewer.LauncherFakeCornhub",
            "com.yenaly.han1meviewer.LauncherFakeXxt"
        )

        allAliases.forEach { a ->
            val state = if (a == alias)
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED

            pm.setComponentEnabledSetting(
                ComponentName(this, a),
                state,
                PackageManager.DONT_KILL_APP
            )
        }
    }
}
