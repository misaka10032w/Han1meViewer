package com.yenaly.han1meviewer.logic.crash

import android.app.Application
import android.os.Process
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.crashlytics.crashlytics
import com.yenaly.han1meviewer.BuildConfig
import com.yenaly.han1meviewer.util.ext.ActivityManager
import kotlin.system.exitProcess

/**
 * 把未捕获的异常记到本机，供「关于」页的最近崩溃展示。上报给 Firebase 的逻辑不在这里。
 *
 * 处理器在 [init] 时包在最外层，顺序是「本处理器 → Crashlytics → CrashX → 系统」，
 * 这样无论后面的 CrashX 弹不弹崩溃页，记录都会先落下。
 *
 * 这里所有公开入口都不向外抛异常：崩溃收集是附属功能，不能反过来拖垮应用。
 */
object CrashRecorder {

    private const val TAG = "CrashRecorder"

    /** 上次会话的启动时间是个下限，比较时留一点余量。 */
    private const val SESSION_TOLERANCE_MS = 60_000L

    /**
     * 在主进程的 `Application.onCreate` 末尾调用一次：安装处理器，并在后台线程整理启动标记。
     *
     * 必须是 onCreate 末尾：此时 CrashInitProvider 和 Firebase 都已装好，拿到的默认处理器才是 Crashlytics 的那一个。
     */
    fun init(application: Application) {
        try {
            install(application)
            Thread({
                try {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                } catch (_: Throwable) {
                    // 设不了优先级无所谓
                }
                onStartup(application)
            }, "crash-history-init").start()
        } catch (e: Throwable) {
            Log.w(TAG, "崩溃记录初始化失败", e)
        }
    }

    private fun install(application: Application) {
        try {
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    record(application, thread, throwable)
                } catch (e: Throwable) {
                    Log.w(TAG, "记录崩溃失败", e)
                }
                handOver(previous, thread, throwable)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "安装未捕获异常处理器失败", e)
        }
    }

    /**
     * 原样交给原来的处理器。它不存在或者自己也抛了异常时，按系统默认行为结束进程——
     * 否则这个线程会悄悄死掉而进程还活着，比崩溃更糟。
     */
    private fun handOver(
        previous: Thread.UncaughtExceptionHandler?,
        thread: Thread,
        throwable: Throwable,
    ) {
        try {
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
                return
            }
        } catch (e: Throwable) {
            Log.w(TAG, "原未捕获异常处理器自身抛出异常", e)
        }
        Process.killProcess(Process.myPid())
        exitProcess(10)
    }

    /**
     * 每次启动在后台线程调用一次。
     *
     * Crashlytics 知道「上一次运行崩溃过」。如果本机对那次崩溃一无所知（典型是低版本系统上的
     * Native 崩溃），就补一条没有堆栈的记录，免得用户看到应用消失却在本地找不到任何痕迹。
     */
    private fun onStartup(application: Application) {
        try {
            CrashRecordStore.trimIfNeeded(application)
            val now = System.currentTimeMillis()
            val lastSessionStart = CrashRecordStore.beginSession(application, now)
            val crashedLastTime = try {
                Firebase.crashlytics.didCrashOnPreviousExecution()
            } catch (_: Throwable) {
                false
            }
            if (!crashedLastTime || lastSessionStart <= 0L) return

            val since = lastSessionStart - SESSION_TOLERANCE_MS
            if (CrashHistory.load(application).any { it.timeMillis >= since }) return

            CrashRecordStore.append(
                application,
                CrashRecord(
                    // 只知道发生在上次运行期间，用那次运行的启动时间作为下限
                    timeMillis = lastSessionStart,
                    kind = CrashKind.UNKNOWN,
                    source = CrashSource.CRASHLYTICS_FLAG,
                    appVersion = describeAppVersion(),
                ),
            )
        } catch (e: Throwable) {
            Log.w(TAG, "启动时整理崩溃记录失败", e)
        }
    }

    /** 只做同步文件写入，不碰 DataStore、协程和重单例。 */
    private fun record(context: Application, thread: Thread, throwable: Throwable) {
        val stack = try {
            Log.getStackTraceString(throwable)
        } catch (_: Throwable) {
            throwable.toString()
        }
        val activity = try {
            ActivityManager.currentActivity.get()?.javaClass?.simpleName.orEmpty()
        } catch (_: Throwable) {
            ""
        }
        CrashRecordStore.append(
            context,
            CrashRecord(
                timeMillis = System.currentTimeMillis(),
                kind = CrashKind.JAVA,
                source = CrashSource.SELF,
                title = summarize(throwable),
                detail = stack.take(MAX_CRASH_DETAIL_CHARS),
                threadName = thread.name,
                activityName = activity,
                appVersion = describeAppVersion(),
            ),
        )
    }

    /**
     * 一行摘要。Activity 生命周期里抛出的异常会被框架包成
     * "Unable to start activity ComponentInfo{...}: ..."，又长又看不出原因，这时取最里面的那个 cause。
     */
    private fun summarize(throwable: Throwable): String {
        var current = throwable
        while (true) {
            val cause = current.cause ?: break
            if (current !is RuntimeException || !current.message.orEmpty().startsWith("Unable to ")) break
            current = cause
        }
        return current.toString().lineSequence()
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            .orEmpty()
    }

    private fun describeAppVersion(): String =
        "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.BUILD_TYPE}"
}
