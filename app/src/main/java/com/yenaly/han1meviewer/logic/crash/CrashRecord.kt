package com.yenaly.han1meviewer.logic.crash

import kotlinx.serialization.Serializable

/** 崩溃类型。 */
@Serializable
enum class CrashKind {
    JAVA,
    NATIVE,
    ANR,
    UNKNOWN,
}

/** 记录的来源。 */
@Serializable
enum class CrashSource {
    /** 本进程的未捕获异常处理器当场写下的，只有 Java 崩溃。 */
    SELF,

    /** 系统的进程退出记录（API 30+），Java / Native / ANR 都有。 */
    EXIT_INFO,

    /** Crashlytics 报告上次运行发生过崩溃，但本地拿不到堆栈。 */
    CRASHLYTICS_FLAG,
}

/**
 * 一次崩溃的摘要与明细，只保存在本机。
 *
 * [title] 是给用户看的一行摘要：异常类与消息、信号与出事的库，或者 ANR 的原因。
 * [detail] 是原始堆栈文本，有长度上限，界面里按需展开。
 */
@Serializable
data class CrashRecord(
    val timeMillis: Long,
    val kind: CrashKind,
    val source: CrashSource,
    val title: String = "",
    val detail: String = "",
    /** 进程名里包名之后的部分，主进程是空串。 */
    val processSuffix: String = "",
    val threadName: String = "",
    /** 出事时在前台的 Activity，只有自记录拿得到。 */
    val activityName: String = "",
    /** 出事时的应用版本 */
    val appVersion: String = "",
) {
    val isMainProcess: Boolean get() = processSuffix.isEmpty()
}
