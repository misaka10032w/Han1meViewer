package com.yenaly.han1meviewer.logic.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * @project Hanime1
 * @author Yenaly Liew
 * @time 2022/06/11 011 20:30
 */
@Serializable
data class HanimeVideo(
    val title: String,
    val coverUrl: String,
    val chineseTitle: String?,
    val introduction: String?,
    val uploadTime: LocalDate?,
    @Transient val views: String? = null,

    // resolution to video url
    val videoUrls: ResolutionLinkMap,

    val tags: List<String>,
    /**
     * 注意，這裏的myList是指用戶的播放清單playlist
     */
    @Transient val myList: MyList? = null,
    /**
     * 注意，這裏的playlist是指該影片的系列影片，並非用戶的播放清單
     */
    @Transient val playlist: Playlist? = null,
    @Transient val relatedHanimes: List<HanimeInfo> = emptyList(),
    val artist: Artist? = null,

    @Transient val favTimes: Int? = null,
    @Transient val isFav: Boolean = false,
    @Transient val unlikesCount: Int? = null,
    @Transient val isUnlike: Boolean = false,
    @Transient val csrfToken: String? = null,
    @Transient val currentUserId: String? = null,
    @Transient val originalComic: String? = null,
    /**
     * 影片頁上的評論總數（#tab-comments-count）。
     * 2025-11 改版後評論分批加載（每批 100 條），評論 tab 角標須用此總數，
     * 不能用已加載的評論列表大小。
     */
    @Transient val commentCount: Int? = null,

    /**
     * 同一影片的不同版本（例如「通常版 / 全裸版」）。
     *
     * 來自站點影片頁的 `#variation-switcher-bar`（資料在頁尾腳本的 `playbackVersions`）。
     * 僅多版本影片非空；單版本影片為空列表，介面不展示切換入口。
     * 本地播放（下載的檔案只有下載時選中的那一個版本）同樣為空。
     */
    @Transient val versions: List<Version> = emptyList(),

    /**
     * [videoUrls] 當前對應的版本 key（例如 `main` / `v1`）；無版本資訊時為 null。
     * 切換版本後與 [videoUrls] 同步更新，兩者始終一致。
     */
    @Transient val currentVersionKey: String? = null,
) {

    /** 當前版本；無版本資訊或 key 不匹配時為 null。 */
    val currentVersion: Version?
        get() = versions.firstOrNull { it.key == currentVersionKey }

    val ratingCount: Int?
        get() = if (favTimes != null || unlikesCount != null) {
            (favTimes ?: 0) + (unlikesCount ?: 0)
        } else {
            null
        }

    val likeRatio: Int?
        get() = ratingCount?.takeIf { it > 0 }?.let { total ->
            (((favTimes ?: 0) * 100f) / total).toInt()
        }

    fun rateVideo(isPositive: Boolean): HanimeVideo {
        val liked = isFav
        val unliked = isUnlike
        val likes = favTimes ?: 0
        val unlikes = unlikesCount ?: 0
        return when {
            isPositive && liked -> copy(favTimes = (likes - 1).coerceAtLeast(0), isFav = false)
            isPositive -> copy(
                favTimes = likes + 1,
                unlikesCount = if (unliked) (unlikes - 1).coerceAtLeast(0) else unlikesCount,
                isFav = true,
                isUnlike = false,
            )

            !isPositive && unliked -> copy(
                unlikesCount = (unlikes - 1).coerceAtLeast(0),
                isUnlike = false,
            )

            else -> copy(
                favTimes = if (liked) (likes - 1).coerceAtLeast(0) else favTimes,
                unlikesCount = unlikes + 1,
                isFav = false,
                isUnlike = true,
            )
        }
    }

    // 為保證兼容性，不能直接用天數
    val uploadTimeMillis: Long
        get() = uploadTime?.let {
            it.toEpochDays() * 24 * 60 * 60 * 1000
        } ?: 0L

    data class MyList(
        var isWatchLater: Boolean,
        val myListInfo: List<MyListInfo>,
    ) {
        data class MyListInfo(
            val code: String,
            val title: String,
            var isSelected: Boolean,
        )

        val titleArray get() = Array(myListInfo.size) { myListInfo[it].title }
        val isSelectedArray get() = myListInfo.map(MyListInfo::isSelected).toBooleanArray()
    }

    data class Playlist(
        val playlistName: String?,
        val video: List<HanimeInfo>,
    ) {
        // 站點偶爾返回重複影片，列表和自動續播都以去重後的順序為準。
        fun inPlaybackOrder(reverse: Boolean): Playlist {
            val unique = video.distinctBy(HanimeInfo::videoCode)
            return copy(video = if (reverse) unique.asReversed() else unique)
        }
    }

    /**
     * 影片的一個版本。
     *
     * [videoUrls] 為該版本的清晰度 → 連結映射，結構與 [HanimeVideo.videoUrls] 完全一致，
     * 切換版本時把它整體賦給 [HanimeVideo.videoUrls]，播放器據此換源即可，
     * 下載也隨之取得當前版本的連結。
     *
     * @property key 版本唯一標識（站點 `data-var-key`，主版本為 `main`）
     * @property title 版本名稱，如「通常版」「全裸版」
     * @property durationText 該版本時長文字（如 `06:15`），站點未提供時為 null
     */
    @Serializable
    data class Version(
        val key: String,
        val title: String,
        val durationText: String?,
        val videoUrls: ResolutionLinkMap,
    )

    @Serializable
    data class Artist(
        val name: String,
        val avatarUrl: String,
        val genre: String,
        @Transient val post: POST? = null,
    ) {
        val isSubscribed: Boolean get() = post != null && post.isSubscribed

        data class POST(
            val userId: String,
            val artistId: String,
            val isSubscribed: Boolean,
        )
    }
}
