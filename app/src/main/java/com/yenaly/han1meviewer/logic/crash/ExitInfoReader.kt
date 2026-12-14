package com.yenaly.han1meviewer.logic.crash

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import java.io.ByteArrayOutputStream

/** 打进 APK 的原生库，用来在 native 堆栈里认出是哪个库出的事。 */
internal val APP_LIB_REGEX = Regex(
    """/(libmpv|libplayer|libavcodec|libavformat|libavutil|libavfilter|libavdevice""" +
        """|libswscale|libswresample|libpostproc|libc\+\+_shared)\.so"""
)

/**
 * 读取系统记录的进程退出原因（`ApplicationExitInfo`，API 30+）。
 *
 * 只取 Java 崩溃、Native 崩溃和 ANR 三类；用户主动停止、被系统回收、升级安装这类正常退出一律忽略。
 * 系统自己维护这份记录，App 崩溃时不需要执行任何代码，所以 Native 崩溃和 ANR 也能拿到。
 *
 * 注意被 Crashlytics 接管的 Java 崩溃不会出现在这里：进程是被 CrashX 自己杀掉的，
 * 系统不会把它记成崩溃。Java 崩溃靠 [CrashRecorder] 当场记录。
 */
@RequiresApi(Build.VERSION_CODES.R)
internal object ExitInfoReader {

    private const val TAG = "ExitInfoReader"

    /** 堆栈最多读入的字节数：ANR 的线程转储和带内存快照的 tombstone 都可能有几 MB。 */
    private const val MAX_TRACE_BYTES = 512 * 1024

    /** ANR 详情里主线程堆栈最多保留的行数。 */
    private const val MAX_ANR_MAIN_LINES = 120

    private val SIGNAL_REGEX = Regex("""Fatal signal\s+\d+\s*\(\s*([A-Z0-9]+)\s*\)""")
    private val EXCEPTION_LINE_REGEX = Regex("""^[\w.$]+(?:Exception|Error)(?::.*)?$""")

    /** 纯文本堆栈里只有信号编号时用。 */
    private val SIGNAL_NAMES = mapOf(
        4 to "SIGILL",
        5 to "SIGTRAP",
        6 to "SIGABRT",
        7 to "SIGBUS",
        8 to "SIGFPE",
        11 to "SIGSEGV",
        16 to "SIGSTKFLT",
        31 to "SIGSYS",
    )

    fun read(context: Context, limit: Int): List<CrashRecord> {
        return try {
            val am = context.getSystemService(ActivityManager::class.java) ?: return emptyList()
            // pid 传 0：取本包所有进程的记录，包括崩溃页所在的 :crashx_error 进程
            am.getHistoricalProcessExitReasons(context.packageName, 0, limit)
                .mapNotNull { info -> runCatching { convert(context, info) }.getOrNull() }
        } catch (e: Throwable) {
            Log.w(TAG, "读取进程退出记录失败", e)
            emptyList()
        }
    }

    private fun convert(context: Context, info: ApplicationExitInfo): CrashRecord? {
        val kind = when (info.reason) {
            ApplicationExitInfo.REASON_CRASH -> CrashKind.JAVA
            ApplicationExitInfo.REASON_CRASH_NATIVE -> CrashKind.NATIVE
            ApplicationExitInfo.REASON_ANR -> CrashKind.ANR
            else -> return null
        }
        // 同一个 uid 下还有 WebView 的沙箱进程，它们的崩溃不算应用自己的
        val processName = info.processName
        if (!processName.startsWith(context.packageName)) return null

        val description = sanitize(info.description.orEmpty())
        val raw = readTrace(info)
        var title: String
        var detail: String
        if (kind == CrashKind.NATIVE && raw.isNotEmpty()) {
            // Android 12+ 给的是 tombstone 的 protobuf；解析不出来再退回纯文本
            val tombstone = TombstoneProto.render(raw)
            if (tombstone != null) {
                title = listOf(tombstone.signal, tombstone.library)
                    .filter { it.isNotEmpty() }
                    .joinToString(" · ")
                detail = tombstone.text
            } else {
                val text = sanitize(String(raw, Charsets.UTF_8))
                title = nativeTitle(description, info.status, text)
                detail = text
            }
        } else {
            val text = sanitize(String(raw, Charsets.UTF_8))
            title = when (kind) {
                CrashKind.JAVA -> javaTitle(description, text)
                else -> description.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: ""
            }
            detail = if (kind == CrashKind.ANR) anrDetail(text) else text
        }
        if (kind == CrashKind.NATIVE && title.isBlank()) title = nativeTitle(description, info.status, detail)

        return CrashRecord(
            timeMillis = info.timestamp,
            kind = kind,
            source = CrashSource.EXIT_INFO,
            title = title,
            detail = detail.take(MAX_CRASH_DETAIL_CHARS),
            processSuffix = processName.removePrefix(context.packageName),
        )
    }

    private fun readTrace(info: ApplicationExitInfo): ByteArray {
        val input = info.traceInputStream ?: return ByteArray(0)
        return try {
            input.use { stream ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                // tombstone 里线程堆栈排在内存快照之前，读满上限就够用了
                while (out.size() < MAX_TRACE_BYTES) {
                    val count = stream.read(
                        buffer, 0, minOf(buffer.size, MAX_TRACE_BYTES - out.size()),
                    )
                    if (count < 0) break
                    out.write(buffer, 0, count)
                }
                out.toByteArray()
            }
        } catch (_: Throwable) {
            ByteArray(0)
        }
    }

    private fun javaTitle(description: String, trace: String): String {
        return description.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
            ?: trace.lineSequence().firstOrNull { EXCEPTION_LINE_REGEX.containsMatchIn(it) }?.trim()
            ?: ""
    }

    private fun nativeTitle(description: String, status: Int, trace: String): String {
        // 被 Crashlytics 接管的 native 崩溃，系统记录里往往只有一个 "crash" 和信号编号
        val signal = SIGNAL_REGEX.find(description)?.groupValues?.get(1)
            ?: SIGNAL_NAMES[status]
            ?: ""
        val library = APP_LIB_REGEX.find(trace)?.groupValues?.get(1).orEmpty()
        return listOf(signal, library).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    private val THREAD_HEADER_REGEX = Regex("""^"\S+" prio=""")

    /**
     * ANR 的线程转储有几 MB，开头是系统的事件日志，主线程的堆栈埋在后面。
     * 只保留原因和主线程那一段，其余线程省略。
     */
    private fun anrDetail(trace: String): String {
        if (trace.isBlank()) return trace
        val lines = trace.lines()
        val subject = lines.firstOrNull { it.startsWith("Subject:") }?.trim()
        val mainStart = lines.indexOfFirst { it.startsWith("\"main\" prio=") }
        if (mainStart < 0) return trace
        var mainEnd = lines.size
        for (index in mainStart + 1 until lines.size) {
            if (THREAD_HEADER_REGEX.containsMatchIn(lines[index])) {
                mainEnd = index
                break
            }
        }
        val mainBlock = lines.subList(mainStart, mainEnd)
            .dropLastWhile { it.isBlank() }
            .take(MAX_ANR_MAIN_LINES)
        return buildString {
            if (subject != null) {
                appendLine(subject)
                appendLine()
            }
            mainBlock.forEach { appendLine(it) }
        }
    }

    /**
     * 去掉控制字符，只保留换行、回车和制表符。
     * 系统给的文本里可能混着 NUL 之类的字节，直接显示会让无障碍服务和剪贴板出问题。
     */
    private fun sanitize(text: CharSequence): String {
        val builder = StringBuilder(text.length)
        for (ch in text) {
            if (ch == '\n' || ch == '\r' || ch == '\t' || !ch.isISOControl()) builder.append(ch)
        }
        return builder.toString()
    }
}
