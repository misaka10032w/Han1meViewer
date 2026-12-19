package com.yenaly.han1meviewer.logic.dao.download

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.TypeConverters
import androidx.room.Update
import com.yenaly.han1meviewer.logic.entity.download.DownloadGroupEntity
import com.yenaly.han1meviewer.logic.entity.download.HanimeDownloadEntity
import com.yenaly.han1meviewer.logic.entity.download.VideoWithCategories
import com.yenaly.han1meviewer.logic.state.DownloadState
import kotlinx.coroutines.flow.Flow

/**
 * @project Han1meViewer
 * @author Yenaly Liew
 * @time 2023/08/18 018 23:07
 */
// 查询参数里的 DownloadState 必须走与实体字段相同的转换器：Room 不会沿用实体上声明的转换器，
// 找不到时按枚举名存成文本，读回来就变成 Unknown
@Dao
@TypeConverters(HanimeDownloadEntity.StateTypeConverter::class)
abstract class HanimeDownloadDao {
    /**
     * 获取所有未下载完成的任务
     *
     * 名字起得不好
     */
    @Query("SELECT * FROM HanimeDownloadEntity WHERE state != ${DownloadState.Mask.FINISHED} ORDER BY id DESC")
    abstract fun loadAllDownloadingHanime(): Flow<MutableList<HanimeDownloadEntity>>

    @Query("SELECT * FROM HanimeDownloadEntity ORDER BY id ASC")
    abstract suspend fun getAll(): List<HanimeDownloadEntity>

    /**
     * 获取所有正在下载的任务，单次
     */
    //@Query("SELECT * FROM HanimeDownloadEntity WHERE isDownloading = 1 ORDER BY id DESC")
    @Query("SELECT * FROM HanimeDownloadEntity WHERE state != ${DownloadState.Mask.FINISHED} ORDER BY id DESC")
    abstract suspend fun loadAllDownloadingHanimeOnce(): MutableList<HanimeDownloadEntity>

    /**
     * 获取部分正在下载的任务，单次
     */
    //@Query("SELECT * FROM HanimeDownloadEntity WHERE isDownloading = 1 ORDER BY id DESC LIMIT :limit")
    @Query("SELECT * FROM HanimeDownloadEntity WHERE state != ${DownloadState.Mask.FINISHED} ORDER BY id DESC LIMIT :limit")
    abstract suspend fun loadDownloadingHanimeOnce(limit: Int): MutableList<HanimeDownloadEntity>

    @Query(
        "SELECT * FROM HanimeDownloadEntity WHERE state = ${DownloadState.Mask.FINISHED} ORDER BY " +
                "CASE WHEN :ascending THEN title END ASC, CASE WHEN NOT :ascending THEN title END DESC"
    )
    @Transaction
    abstract fun loadAllDownloadedHanimeByTitle(ascending: Boolean): Flow<MutableList<VideoWithCategories>>

    @Query(
        "SELECT * FROM HanimeDownloadEntity WHERE state = ${DownloadState.Mask.FINISHED} ORDER BY " +
                "CASE WHEN :ascending THEN id END ASC, CASE WHEN NOT :ascending THEN id END DESC"
    )
    @Transaction
    abstract fun loadAllDownloadedHanimeById(ascending: Boolean): Flow<MutableList<VideoWithCategories>>

    @Query("DELETE FROM HanimeDownloadEntity WHERE (`videoCode` = :videoCode AND `quality` = :quality)")
//    @Deprecated("查屁")
    abstract suspend fun delete(videoCode: String, quality: String)

    @Query("DELETE FROM HanimeDownloadEntity WHERE (`videoCode` = :videoCode)")
    abstract suspend fun delete(videoCode: String)

    //@Query("UPDATE HanimeDownloadEntity SET `isDownloading` = 0")
    @Query("UPDATE HanimeDownloadEntity SET `state` = ${DownloadState.Mask.PAUSED}")
    abstract suspend fun pauseAll()

    @Delete
    abstract suspend fun delete(entity: HanimeDownloadEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insert(entity: HanimeDownloadEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAll(entities: List<HanimeDownloadEntity>)

    @Query("DELETE FROM HanimeDownloadEntity")
    abstract suspend fun deleteAll()

    @Update(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun update(entity: HanimeDownloadEntity): Int

    @Query("SELECT * FROM HanimeDownloadEntity WHERE (`videoCode` = :videoCode AND `quality` = :quality) LIMIT 1")
    abstract suspend fun find(videoCode: String, quality: String): HanimeDownloadEntity?

    @Query("SELECT * FROM HanimeDownloadEntity WHERE (`videoCode` = :videoCode) LIMIT 1")
    abstract suspend fun find(videoCode: String): HanimeDownloadEntity?

    @Query("SELECT COUNT(*) FROM HanimeDownloadEntity WHERE (`videoCode` = :videoCode)")
//    @Deprecated("查屁")
    abstract suspend fun countBy(videoCode: String): Int
    // 更新已下载的某视频的分组
    @Query("UPDATE HanimeDownloadEntity SET groupId = :newGroupId WHERE videoCode = :videoCode")
    abstract suspend fun updateVideoGroup(videoCode: String, newGroupId: Int)

    /**
     * 仅更新封面 URI。
     *
     * 封面是异步下载的，完成时如果用 [update] 整行覆盖，
     * 会把期间已变化的状态字段（state/downloadedLength）用旧快照冲掉，
     * 曾导致"文件已下完却显示卡在队列中/被重新下载"。
     */
    @Query("UPDATE HanimeDownloadEntity SET coverUri = :coverUri WHERE (`videoCode` = :videoCode AND `quality` = :quality)")
    abstract suspend fun updateCoverUri(videoCode: String, quality: String, coverUri: String)

    /** 进度写：只更新长度。整行覆盖会带着下载开始时的旧数据，冲掉期间修改的分组等字段。 */
    @Query("UPDATE HanimeDownloadEntity SET downloadedLength = :downloadedLength WHERE (`videoCode` = :videoCode AND `quality` = :quality)")
    abstract suspend fun updateProgress(videoCode: String, quality: String, downloadedLength: Long)

    /**
     * 只更新视频文件的本地 URI。
     *
     * 用实际创建/找到的文档 URI 落库，后续续传、播放都以它为准，不再按标题重新拼文件名。
     */
    @Query("UPDATE HanimeDownloadEntity SET videoUri = :videoUri WHERE (`videoCode` = :videoCode AND `quality` = :quality)")
    abstract suspend fun updateVideoUri(videoCode: String, quality: String, videoUri: String)

    /** 续链：只换远端封面地址（本地封面 [HanimeDownloadEntity.coverUri] 不受影响）。 */
    @Query("UPDATE HanimeDownloadEntity SET coverUrl = :coverUrl WHERE (`videoCode` = :videoCode)")
    abstract suspend fun updateCoverUrl(videoCode: String, coverUrl: String)

    @Query("UPDATE HanimeDownloadEntity SET state = :state WHERE (`videoCode` = :videoCode AND `quality` = :quality)")
    abstract suspend fun updateState(videoCode: String, quality: String, state: DownloadState)

    @Query(
        "UPDATE HanimeDownloadEntity SET state = :state " +
                "WHERE (`videoCode` = :videoCode AND `quality` = :quality) AND state = :expectedState"
    )
    abstract suspend fun updateStateIf(
        videoCode: String,
        quality: String,
        state: DownloadState,
        expectedState: DownloadState,
    ): Int

    /**
     * 终态写：先写长度；[expectedState] 不为 null 时，只在该行仍是 [expectedState] 的情况下才写状态，
     * 避免已被新任务接管的行被旧任务的终态覆盖。
     *
     * @return 状态是否写入。带 [expectedState] 时返回 false 表示该行已被改成了别的状态
     */
    @Transaction
    open suspend fun finishState(
        videoCode: String,
        quality: String,
        state: DownloadState,
        downloadedLength: Long,
        expectedState: DownloadState? = null,
    ): Boolean {
        updateProgress(videoCode, quality, downloadedLength)
        return if (expectedState == null) {
            updateState(videoCode, quality, state)
            true
        } else {
            updateStateIf(videoCode, quality, state, expectedState) > 0
        }
    }

    /**
     * 查询这些影片中已归入非默认分组的分组 id，用于下载时推荐同系列已用的分组。
     * 同一系列散落在多个分组时，取影片数量最多的那个。
     *
     * [videoCodes] 不可为空，调用方需自行过滤。
     */
    @Query(
        "SELECT groupId FROM HanimeDownloadEntity WHERE videoCode IN (:videoCodes) " +
                "AND groupId != ${DownloadGroupEntity.DEFAULT_GROUP_ID} " +
                "GROUP BY groupId ORDER BY COUNT(*) DESC LIMIT 1"
    )
    abstract suspend fun findGroupIdOfSeries(videoCodes: List<String>): Int?

}
