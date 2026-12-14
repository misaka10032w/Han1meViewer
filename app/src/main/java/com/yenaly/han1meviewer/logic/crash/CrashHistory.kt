package com.yenaly.han1meviewer.logic.crash

import android.content.Context
import android.os.Build
import android.util.Log
import kotlin.math.abs

/**
 * 「关于」页里最近崩溃的数据入口：把本机自记录和系统退出记录合并成一份按时间倒序的列表。
 *
 * Firebase 没有让 App 读回自己崩溃报告的接口，所以摘要只来自本机：
 * - 自记录：未捕获异常处理器当场写下，有完整 Java 堆栈、线程和前台 Activity；
 * - 系统退出记录：API 30+ 才有，但 Native 崩溃和 ANR 只有它能提供。
 */
object CrashHistory {

    private const val TAG = "CrashHistory"

    /** 界面里最多展示的条数。 */
    const val MAX_DISPLAY = 10

    /** 同一次崩溃，自记录在抛异常时写、系统在进程退出时记，两者相差不超过这个窗口。 */
    private const val DEDUPE_WINDOW_MS = 30_000L

    /** 读取失败一律返回空列表：这是界面上展示用的数据，宁可少显示也不能让页面崩掉。 */
    fun load(context: Context): List<CrashRecord> {
        return try {
            loadInternal(context)
        } catch (e: Throwable) {
            Log.w(TAG, "读取最近崩溃失败", e)
            emptyList()
        }
    }

    private fun loadInternal(context: Context): List<CrashRecord> {
        val hiddenBefore = CrashRecordStore.hiddenBefore(context)
        val self = CrashRecordStore.readSelfRecords(context)
            .filter { it.timeMillis >= hiddenBefore }
        val fromSystem = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ExitInfoReader.read(context, MAX_SELF_RECORDS + 4)
                .filter { it.timeMillis >= hiddenBefore }
                // 保险：系统万一把同一条退出记录给了两次，只留一条
                .distinctBy { Triple(it.kind, it.timeMillis / 1000, it.processSuffix) }
        } else {
            emptyList()
        }
        val merged = self.toMutableList()
        for (record in fromSystem) {
            // 同一次 Java 崩溃两条只留信息更全的自记录
            val duplicated = self.any {
                it.kind == record.kind && abs(it.timeMillis - record.timeMillis) <= DEDUPE_WINDOW_MS
            }
            if (!duplicated) merged += record
        }
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, "self=${self.size} system=${fromSystem.size} -> ${merged.size} 条: " +
                merged.joinToString { "${it.source}/${it.kind}@${it.timeMillis}" })
        }
        return merged.sortedByDescending { it.timeMillis }
    }

    fun clear(context: Context) = CrashRecordStore.clear(context)
}
