package com.yenaly.han1meviewer.util.file

import java.security.MessageDigest

/**
 * 下载文件的稳定命名（不依赖标题）。
 *
 * 标题可能长到超过文件系统的 255 字节上限：
 * - 私有目录会直接抛 `ENAMETOOLONG`；
 * - SAF 的 DocumentsProvider 可能自行截断或给重名文件加序号。
 *
 * 文件名一旦被系统改写，原来按完整标题 `findFile` 就会失败，后续重复 `createFile`
 * 会生成 `xxx (1).mp4` 之类的副本，甚至出现数据库 URI 与实际写入的不是同一个文档的
 * 情况。因此这里只用 videoCode / 清晰度这些短标识拼文件名，保证长度有界且可稳定
 * 复现；标题仍保存在数据库和 info.json 中，不影响界面展示。
 */
object DownloadFileNames {

    const val DEFAULT_VIDEO_EXTENSION = "mp4"
    const val DEFAULT_COVER_EXTENSION = "png"

    /** 封面文件名（不含扩展名）；同一视频的所有清晰度共用一张封面。 */
    const val COVER_STEM = "thumb"

    private const val MAX_TOKEN_LENGTH = 24
    private const val HASH_LENGTH = 8
    private const val MAX_EXTENSION_LENGTH = 8

    private val SIMPLE_TOKEN = Regex("^[A-Za-z0-9]+$")
    private val UNSAFE_CHARS = Regex("""[^A-Za-z0-9_-]+""")

    /** 视频文件名（不含扩展名）。扫描导入时用它和文件名比对，避免被清洗过的清晰度认不出来。 */
    fun videoFileStem(videoCode: String, quality: String): String =
        "${safeToken(videoCode, "video")}_${safeToken(quality, "quality")}"

    fun videoName(videoCode: String, quality: String, suffix: String): String =
        "${videoFileStem(videoCode, quality)}.${safeExtension(suffix, DEFAULT_VIDEO_EXTENSION)}"

    fun coverName(suffix: String): String =
        "$COVER_STEM.${safeExtension(suffix, DEFAULT_COVER_EXTENSION)}"

    /**
     * 判断文件名（不含扩展名）是否属于指定清晰度。
     * 同时兼容新格式 `{videoCode}_{token}_{hash}` 与旧版 `{title}_{quality}`。
     */
    fun matchesVideoStem(videoCode: String, quality: String, fileStem: String): Boolean =
        fileStem == videoFileStem(videoCode, quality) || fileStem.endsWith("_$quality")

    /**
     * 只保留 `[A-Za-z0-9_-]`，且最长不超过 [MAX_TOKEN_LENGTH]。
     * 普通值（如 `143498`、`1080P`）保持原样；被清洗或超长的值追加原始值的短 hash，
     * 避免两个不同清晰度清洗后撞名。
     */
    private fun safeToken(raw: String, fallbackPrefix: String): String {
        val trimmed = raw.trim()
        if (trimmed.length in 1..MAX_TOKEN_LENGTH && SIMPLE_TOKEN.matches(trimmed)) return trimmed
        val sanitized = UNSAFE_CHARS.replace(trimmed, "_").trim('_')
        val base = sanitized.take(MAX_TOKEN_LENGTH - HASH_LENGTH - 1).ifEmpty { fallbackPrefix }
        return "${base}_${shortHash(raw)}"
    }

    private fun safeExtension(raw: String, fallback: String): String {
        val ext = raw.trim().trimStart('.').lowercase().filter { it in 'a'..'z' || it in '0'..'9' }
        return ext.take(MAX_EXTENSION_LENGTH).ifEmpty { fallback }
    }

    private fun shortHash(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.take(HASH_LENGTH / 2).joinToString("") {
            (it.toInt() and 0xFF).toString(16).padStart(2, '0')
        }
    }
}
