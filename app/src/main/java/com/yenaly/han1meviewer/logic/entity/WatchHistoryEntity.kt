package com.yenaly.han1meviewer.logic.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * @project Han1meViewer
 * @author Yenaly Liew
 * @time 2022/07/02 002 13:13
 */
@Serializable
@Entity
data class WatchHistoryEntity(
    val coverUrl: String,
    val title: String,
    val releaseDate: Long,
    val watchDate: Long,
    val videoCode: String,
    val progress: Long = 0L,
    val watched: Boolean = false,
    /**
     * 影片标签（站點原文，逗號分隔）。history.db v6 起寫入，更早的行為 null。
     * 供年度總結統計「年度標籤」；寫入時始終帶上最新值。
     */
    val tags: String? = null,
    /** 影片類型（如 裏番 / 泡麵番），來自影片頁的作者信息。 */
    val genre: String? = null,
    /** 作者 / 社團名。 */
    val artist: String? = null,
    /** 影片時長（毫秒）；站點未提供時長文字時為 null。 */
    val durationMs: Long? = null,
    /**
     * 本機打開過該影片的次數。同一次觀看期間（見 [WatchHistoryDao] 的會話間隔）
     * 回到前台不重複計數。
     */
    val watchCount: Int = 1,
    /** 本機首次打開該影片的時刻；v6 之前的行遷移時取 watchDate。 */
    val firstWatchDate: Long? = null,
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
) {

    val releaseDateDays: Int
        get() = (releaseDate / (24 * 60 * 60 * 1000)).toInt()

    companion object {
        /**
         * 把站點的時長文字（`06:15` / `1:02:03`）解析成毫秒；無法識別時返回 null。
         */
        fun durationTextToMillis(text: String?): Long? {
            if (text.isNullOrBlank()) return null
            val parts = text.trim().split(":").map { it.trim().toIntOrNull() ?: return null }
            if (parts.isEmpty() || parts.size > 3) return null
            val h = if (parts.size == 3) parts[0] else 0
            val m = if (parts.size >= 2) parts[parts.size - 2] else 0
            val s = parts.last()
            if (m > 59 || s > 59) return null
            return ((h * 60L + m) * 60L + s) * 1000L
        }
    }
}
