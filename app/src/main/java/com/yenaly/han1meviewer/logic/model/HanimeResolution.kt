package com.yenaly.han1meviewer.logic.model

import com.yenaly.han1meviewer.util.file.HFileManager
import kotlinx.serialization.Serializable
import okhttp3.MediaType.Companion.toMediaTypeOrNull

/**
 * resolution to link map
 */
typealias ResolutionLinkMap = LinkedHashMap<String, HanimeLink>

/**
 * 如果你在其他地方看到了 Quality，那就是 Resolution，我混用了。
 *
 * 站点的 `<source>` 只给出视频高度（例如 720、1080、2160），播放器与下载列表需要
 * 展示清晰度名称，因此这里统一按高度解析并输出「4K / 1080P / 720P」这类名称。
 * 结果按高度从高到低排列，与站点给源的顺序无关；无法识别的高度放到最后，
 * 避免被误当成最高画质。
 *
 * @project Han1meViewer
 * @author Yenaly Liew
 * @time 2022/10/11 011 21:19
 */
class HanimeResolution {

    /** 高度 →（清晰度名称, 链接），以高度为键可避免站点换序或重复给源造成错位。 */
    private val resolutions = mutableMapOf<Int, Pair<String, HanimeLink>>()
    private var unknownResolution: Pair<String, HanimeLink>? = null

    companion object {

        // 目前 hanime1 常见的分辨率；新增档位（如 1440P）无需改解析逻辑

        const val RES_4K = "4K"
        const val RES_8K = "8K"
        const val RES_1080P = "1080P"
        const val RES_720P = "720P"
        const val RES_480P = "480P"
        const val RES_240P = "240P"
        const val RES_UNKNOWN = "Unknown"

        /** 默认清晰度设置的可选项，按从低到高排列。 */
        val QUALITY_OPTIONS = listOf(RES_480P, RES_720P, RES_1080P, RES_4K)

        /**
         * 把站点给出的尺寸统一成视频高度。
         *
         * 既支持 `2160` / `2160P` 这种数字形式，也支持播放器菜单里的 `4K` / `8K`。
         * 解析与画质比较（例如批量下载时判断是否向下回退）共用这一套规则。
         */
        fun parseHeight(resString: String?): Int? {
            val normalized = resString
                ?.trim()
                ?.uppercase()
                ?.removeSuffix("P")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return null
            return when (normalized) {
                "4K", "UHD" -> 2160
                "8K" -> 4320
                else -> normalized.takeWhile { it.isDigit() }
                    .toIntOrNull()
                    ?.takeIf { it > 0 }
            }
        }
    }

    /**
     * 解析分辨率，最终按从高到低排列。
     *
     * @param resString 分辨率，可能是 `2160`、`2160P`、`4K`、`1080P` 或 `null`
     * @param resLink 分辨率对应网址
     * @param type 例如 video/mp4
     */
    fun parseResolution(resString: String?, resLink: String, type: String? = null) {
        val mediaType = type?.toMediaTypeOrNull()?.takeIf {
            it.type.equals("video", ignoreCase = true)
        }
        val link = HanimeLink(resLink, mediaType?.subtype)
        val height = parseHeight(resString)
        if (height == null) {
            unknownResolution = RES_UNKNOWN to link
        } else {
            resolutions[height] = qualityLabel(height) to link
        }
    }

    fun toResolutionLinkMap(): ResolutionLinkMap {
        return linkedMapOf<String, HanimeLink>().apply {
            resolutions.entries.sortedByDescending { it.key }.forEach { (_, resolution) ->
                put(resolution.first, resolution.second)
            }
            unknownResolution?.let { (quality, link) -> put(quality, link) }
        }
    }

    private fun qualityLabel(height: Int): String = when (height) {
        2160 -> RES_4K
        4320 -> RES_8K
        else -> "${height}P"
    }
}

@Serializable
data class HanimeLink(
    val link: String,
    val subtype: String?,
) {
    val suffix: String
        get() = when (subtype?.lowercase()) {
            "mp4" -> "mp4"
            "mpeg" -> "mpeg"
            "x-msvideo" -> "avi"
            "3gpp" -> "3gp"
            "3gpp2" -> "3g2"
            "ogg" -> "ogv"
            "mp2t" -> "ts"
            "webm" -> "webm"
            else -> HFileManager.DEF_VIDEO_TYPE
        }
}
