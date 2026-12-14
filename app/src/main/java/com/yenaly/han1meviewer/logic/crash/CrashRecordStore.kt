package com.yenaly.han1meviewer.logic.crash

import android.content.Context
import android.util.Log
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import androidx.core.content.edit

/** 本机最多保留多少条自记录。 */
internal const val MAX_SELF_RECORDS = 20

/** 单条堆栈文本的字符上限。 */
const val MAX_CRASH_DETAIL_CHARS = 64 * 1024

/** 读取自记录文件时最多读入的字节数，更早的部分直接丢弃。 */
private const val MAX_FILE_BYTES = 2L * 1024 * 1024

/**
 * 本机崩溃记录的存储。
 *
 * 自记录写在一个追加写的 JSON 行文件里；会话启动时间和「清除到哪个时间点」放在 SharedPreferences。
 *
 * [append] 会在未捕获异常的回调里被调用，所以只用同步的文件追加加 fsync，
 * 不碰 DataStore、协程、Hilt 和任何重单例。所有异常都吞掉：记录失败不能影响后面的崩溃处理链。
 */
object CrashRecordStore {

    private const val TAG = "CrashRecordStore"
    private const val FILE_NAME = "crash_history.jsonl"
    private const val PREFS_NAME = "crash_history"
    private const val KEY_LAST_SESSION_START = "last_session_start"
    private const val KEY_HIDDEN_BEFORE = "hidden_before"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** 追加一条自记录。崩溃回调里调用，必须绝对安全。 */
    fun append(context: Context, record: CrashRecord) {
        try {
            val bytes = (json.encodeToString(CrashRecord.serializer(), record) + "\n")
                .toByteArray(Charsets.UTF_8)
            val file = File(context.filesDir, FILE_NAME)
            FileOutputStream(file, true).use { fos ->
                fos.write(bytes)
                // 进程马上就会被杀，必须落盘
                fos.fd.sync()
            }
        } catch (e: Throwable) {
            Log.w(TAG, "写入崩溃记录失败", e)
        }
    }

    /** 读出全部自记录，按时间升序。坏行跳过。 */
    fun readSelfRecords(context: Context): List<CrashRecord> {
        return try {
            val file = File(context.filesDir, FILE_NAME)
            if (!file.isFile) return emptyList()
            file.inputStream().use { input ->
                // 只读尾部：文件意外超长时丢掉最旧的，也顺带丢掉被截断的半行
                var remaining = (file.length() - MAX_FILE_BYTES).coerceAtLeast(0L)
                while (remaining > 0L) {
                    val skipped = input.skip(remaining)
                    if (skipped <= 0L) break
                    remaining -= skipped
                }
                input.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.mapNotNull { line ->
                        val text = line.trim()
                        if (text.isEmpty()) {
                            null
                        } else {
                            runCatching { json.decodeFromString(CrashRecord.serializer(), text) }
                                .getOrNull()
                        }
                    }.toList()
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "读取崩溃记录失败", e)
            emptyList()
        }
    }

    /** 超过条数上限时只保留最新的若干条。在启动阶段调用，不在崩溃回调里。 */
    fun trimIfNeeded(context: Context) {
        try {
            val records = readSelfRecords(context)
            if (records.size <= MAX_SELF_RECORDS) return
            val kept = records.takeLast(MAX_SELF_RECORDS)
            val file = File(context.filesDir, FILE_NAME)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.bufferedWriter(Charsets.UTF_8).use { writer ->
                kept.forEach { writer.write(json.encodeToString(CrashRecord.serializer(), it) + "\n") }
                writer.flush()
            }
            if (!tmp.renameTo(file)) {
                tmp.delete()
            }
        } catch (e: Throwable) {
            Log.w(TAG, "整理崩溃记录失败", e)
        }
    }

    /** 用户点「清除记录」：删掉自记录，并让这个时间点之前的系统退出记录不再显示。 */
    fun clear(context: Context) {
        try {
            File(context.filesDir, FILE_NAME).delete()
            prefs(context).edit(commit = true) {
                putLong(
                    KEY_HIDDEN_BEFORE,
                    System.currentTimeMillis()
                )
            }
        } catch (e: Throwable) {
            Log.w(TAG, "清除崩溃记录失败", e)
        }
    }

    /** 这个时间点之前的记录不再展示。 */
    fun hiddenBefore(context: Context): Long {
        return try {
            prefs(context).getLong(KEY_HIDDEN_BEFORE, 0L)
        } catch (_: Throwable) {
            0L
        }
    }

    /**
     * 记下本次会话的启动时间，并返回上一次会话的启动时间（没有则返回 0）。
     * 「上次运行崩溃过但本地没有堆栈」的兜底记录用它作为时间下限。
     */
    fun beginSession(context: Context, now: Long): Long {
        return try {
            val prefs = prefs(context)
            val previous = prefs.getLong(KEY_LAST_SESSION_START, 0L)
            prefs.edit(commit = true) { putLong(KEY_LAST_SESSION_START, now) }
            previous
        } catch (_: Throwable) {
            0L
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
