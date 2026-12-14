package com.yenaly.han1meviewer.logic.crash

/**
 * 解析系统的 native 崩溃堆栈。
 *
 * `ApplicationExitInfo.getTraceInputStream()` 给的 tombstone 在 Android 12 及以上是 protobuf 格式
 * （字段定义见 AOSP `debuggerd/proto/tombstone.proto`）。这里手写一个够用的解析器，不引第三方依赖。
 * 系统给的字节流可能被截断，所以解析是「能读多少读多少」，读不下去就返回已读到的部分。
 */
internal object TombstoneProto {

    private const val MAX_FRAMES = 40

    private class Field(val number: Int, val wireType: Int, val varint: Long, val bytes: ByteArray)

    private class ThreadInfo(val id: Long, val name: String, val frames: List<List<Field>>)

    /** 渲染结果：可读文本、信号名、出事的本应用原生库（认不出时为空串）。 */
    class Result(val text: String, val signal: String, val library: String)

    private class View(
        val buildFingerprint: String?,
        val timestamp: String?,
        val pid: Long,
        val tid: Long,
        val uptimeSeconds: Long,
        val cmdline: String,
        val signalNumber: Long,
        val signalName: String?,
        val signalCode: Long,
        val signalCodeName: String?,
        val senderPid: Long?,
        val faultAddress: Long?,
        val hasFaultAddress: Boolean,
        val abortMessage: String?,
        val causes: List<String>,
        val threads: List<ThreadInfo>,
    )

    private fun parse(data: ByteArray, start: Int, end: Int): List<Field> {
        val fields = mutableListOf<Field>()
        var pos = start
        try {
            fun readVarint(): Long {
                var shift = 0
                var result = 0L
                while (true) {
                    if (pos >= end || shift > 63) throw IllegalArgumentException("varint")
                    val b = data[pos++].toInt()
                    result = result or ((b and 0x7F).toLong() shl shift)
                    if (b and 0x80 == 0) return result
                    shift += 7
                }
            }
            while (pos < end) {
                val tag = readVarint()
                val number = (tag ushr 3).toInt()
                if (number <= 0) throw IllegalArgumentException("field number")
                when ((tag and 0x7).toInt()) {
                    0 -> fields += Field(number, 0, readVarint(), ByteArray(0))
                    1 -> {
                        if (pos + 8 > end) throw IllegalArgumentException("fixed64")
                        fields += Field(number, 1, 0, data.copyOfRange(pos, pos + 8))
                        pos += 8
                    }
                    2 -> {
                        val length = readVarint()
                        if (length < 0 || length > end - pos) throw IllegalArgumentException("length")
                        fields += Field(number, 2, 0, data.copyOfRange(pos, pos + length.toInt()))
                        pos += length.toInt()
                    }
                    5 -> {
                        if (pos + 4 > end) throw IllegalArgumentException("fixed32")
                        fields += Field(number, 5, 0, data.copyOfRange(pos, pos + 4))
                        pos += 4
                    }
                    else -> throw IllegalArgumentException("wire type")
                }
            }
        } catch (_: IllegalArgumentException) {
            // 截断或根本不是 protobuf：返回已经读到的字段
        }
        return fields
    }

    private fun List<Field>.first(number: Int): Field? = firstOrNull { it.number == number }
    private fun List<Field>.all(number: Int): List<Field> = filter { it.number == number }
    private fun Field.string(): String = String(bytes, Charsets.UTF_8)
    private fun Field.message(): List<Field> =
        if (wireType == 2) parse(bytes, 0, bytes.size) else emptyList()
    private fun List<Field>.string(number: Int): String? = first(number)?.string()
    private fun List<Field>.varint(number: Int): Long? = first(number)?.varint

    private fun view(data: ByteArray): View? {
        val top = parse(data, 0, data.size)
        if (top.isEmpty()) return null
        val signal = top.first(10)?.message().orEmpty()
        // threads 是 map<uint32, Thread>，每条是一个「key=1, value=2」的条目
        val threads = top.all(16).mapNotNull { entry ->
            val body = entry.message().first(2)?.message() ?: return@mapNotNull null
            ThreadInfo(
                id = body.varint(1) ?: 0L,
                name = body.string(2).orEmpty(),
                frames = body.all(4).map { it.message() },
            )
        }
        val signalName = signal.string(2)
        if (signalName == null && threads.isEmpty()) return null
        return View(
            buildFingerprint = top.string(2),
            timestamp = top.string(4),
            pid = top.varint(5) ?: 0L,
            tid = top.varint(6) ?: 0L,
            uptimeSeconds = top.varint(20) ?: 0L,
            cmdline = top.all(9).joinToString(" ") { it.string() },
            signalNumber = signal.varint(1) ?: 0L,
            signalName = signalName,
            signalCode = signal.varint(3) ?: 0L,
            signalCodeName = signal.string(4),
            senderPid = signal.varint(7),
            faultAddress = signal.varint(9),
            hasFaultAddress = (signal.varint(8) ?: 0L) != 0L,
            abortMessage = top.string(14),
            causes = top.all(15).mapNotNull { it.message().string(1) },
            threads = threads,
        )
    }

    private fun frameLine(index: Int, frame: List<Field>): String {
        val pc = frame.varint(2) ?: frame.varint(1) ?: 0L
        val file = frame.string(6).orEmpty()
        val function = frame.string(4).orEmpty()
        val offset = frame.varint(5) ?: 0L
        val where = when {
            function.isNotEmpty() && file.isNotEmpty() -> "$file ($function+0x${offset.toString(16)})"
            function.isNotEmpty() -> "$function+0x${offset.toString(16)}"
            else -> file
        }
        return "#${index.toString().padStart(2, '0')} pc ${pc.toString(16).padStart(12, '0')}  $where"
    }

    private fun signalLine(view: View): String {
        return buildString {
            append("Signal ${view.signalNumber}")
            view.signalName?.let { append(" ($it)") }
            append(", code ${view.signalCode}")
            view.signalCodeName?.let { append(" ($it)") }
            view.senderPid?.let { append(", from pid $it") }
            if (view.hasFaultAddress) {
                view.faultAddress?.let { append(", fault addr 0x${it.toString(16)}") }
            }
        }
    }

    /**
     * 把 tombstone 渲染成可读文本。只完整展示崩溃线程的堆栈，其他线程只列名字。
     * 不是 tombstone（或一个字段都认不出）时返回 null，由调用方按纯文本处理。
     */
    fun render(data: ByteArray): Result? {
        val view = view(data) ?: return null
        val crashed = view.threads.firstOrNull { it.id == view.tid }
        val text = buildString {
            view.buildFingerprint?.let { appendLine("Build: $it") }
            view.timestamp?.let { appendLine("Timestamp: $it") }
            appendLine(
                "pid: ${view.pid}, tid: ${view.tid}, name: ${crashed?.name.orEmpty()}, " +
                    "uptime: ${view.uptimeSeconds}s"
            )
            if (view.cmdline.isNotEmpty()) appendLine("Cmdline: ${view.cmdline}")
            appendLine(signalLine(view))
            view.abortMessage?.takeIf { it.isNotBlank() }?.let { appendLine("Abort message: $it") }
            view.causes.filter { it.isNotBlank() }.forEach { appendLine("Cause: $it") }
            appendLine()
            if (crashed != null) {
                appendLine("Thread \"${crashed.name}\" (tid ${crashed.id}):")
                crashed.frames.take(MAX_FRAMES).forEachIndexed { index, frame ->
                    appendLine("  ${frameLine(index, frame)}")
                }
            }
            val others = view.threads.filter { it.id != view.tid }
            if (others.isNotEmpty()) {
                appendLine()
                appendLine(
                    "Other threads: " + others.joinToString(", ") { "\"${it.name}\"(${it.id})" }
                )
            }
        }
        // 出事的库只看崩溃线程自己的帧，别的线程里出现 libmpv 不代表是它崩的
        val library = crashed?.frames?.asSequence()
            ?.mapNotNull { it.string(6) }
            ?.firstNotNullOfOrNull { APP_LIB_REGEX.find(it)?.groupValues?.get(1) }
        return Result(text, view.signalName.orEmpty(), library.orEmpty())
    }
}
