package com.yenaly.han1meviewer.logic

import android.util.Log
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.dao.CheckInRecordDatabase
import com.yenaly.han1meviewer.logic.dao.DownloadDatabase
import com.yenaly.han1meviewer.logic.dao.HistoryDatabase
import com.yenaly.han1meviewer.logic.dao.MiscellanyDatabase
import com.yenaly.han1meviewer.logic.entity.CheckInRecordEntity
import com.yenaly.han1meviewer.logic.entity.HKeyframeEntity
import com.yenaly.han1meviewer.logic.entity.HKeyframeHeader
import com.yenaly.han1meviewer.logic.entity.HKeyframeType
import com.yenaly.han1meviewer.logic.entity.HanimeAdvancedSearchHistoryEntity
import com.yenaly.han1meviewer.logic.entity.SearchHistoryEntity
import com.yenaly.han1meviewer.logic.entity.SideDishEntity
import com.yenaly.han1meviewer.logic.entity.WatchHistoryEntity
import com.yenaly.han1meviewer.logic.entity.download.DownloadGroupEntity
import com.yenaly.han1meviewer.logic.entity.download.HanimeDownloadEntity
import com.yenaly.han1meviewer.logic.model.SearchOption
import com.yenaly.han1meviewer.logic.state.DownloadState
import com.yenaly.han1meviewer.util.ext.applicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import java.io.FileNotFoundException

/**
 * @project Hanime1
 * @author Yenaly Liew
 * @time 2022/06/22 022 23:00
 */
object DatabaseRepo {

    object HKeyframe {
        private val hKeyframeDao = MiscellanyDatabase.instance.hKeyframeDao

        fun loadAll(keyword: String? = null) =
            if (keyword != null) hKeyframeDao.loadAll(keyword)
            else hKeyframeDao.loadAll()

        // #issue-106: 剧集分类
        @OptIn(ExperimentalSerializationApi::class)
        fun loadAllShared(): Flow<List<HKeyframeType>> = flow {
            val res = applicationContext.assets.let { assets ->
                assets.list("h_keyframes")?.asSequence()
                    ?.filter { it.endsWith(".json") }
                    ?.mapNotNull { fileName ->
                        try {
                            assets.open("h_keyframes/$fileName").use { inputStream ->
                                Json.decodeFromStream<HKeyframeEntity>(inputStream)
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                            null
                        }
                    }
                    ?.sortedWith(
                        compareBy<HKeyframeEntity> { it.group }.thenBy { it.episode }
                    )
                    ?.groupBy { it.group ?: "???" }
                    ?.flatMap { [group, entities] ->
                        listOf(HKeyframeHeader(title = group, attached = entities)) + entities
                    }
                    .orEmpty()
            }
            emit(res)
        }

        suspend fun findBy(videoCode: String) =
            hKeyframeDao.findBy(videoCode)

        /** 全量、一次性读取（年度总结统计用）。 */
        suspend fun getAll() = hKeyframeDao.getAll()

        @OptIn(ExperimentalSerializationApi::class)
        fun observe(videoCode: String): Flow<HKeyframeEntity?> {
            if (Preferences.sharedHKeyframesEnable) {
                return flow t@{
                    val find = hKeyframeDao.findBy(videoCode)
                    if (find == null || Preferences.sharedHKeyframesUseFirst) {
                        runCatching {
                            applicationContext.assets
                                .open("h_keyframes/$videoCode.json")
                                .use { inputStream ->
                                    val entity = Json.decodeFromStream<HKeyframeEntity>(inputStream)
                                    this@t.emit(entity)
                                }
                        }.onFailure { e ->
                            // 文件不存在或解析错误
                            if (e is FileNotFoundException) {
                                Log.w("HKeyframe", "未找到关键帧文件: $videoCode.json")
                            } else {
                                Log.e("HKeyframe", "读取关键帧失败: ${e.message}", e)
                            }
                        }
                    } else {
                        hKeyframeDao.observe(videoCode).collect {
                            this@t.emit(it)
                        }
                    }
                }.catch t@{ e ->
                    e.printStackTrace()
                    hKeyframeDao.observe(videoCode).collect {
                        this@t.emit(it)
                    }
                }
            }
            return hKeyframeDao.observe(videoCode)
        }

        suspend fun insert(entity: HKeyframeEntity) = hKeyframeDao.insert(entity)

        suspend fun update(entity: HKeyframeEntity) = hKeyframeDao.update(entity)

        suspend fun delete(entity: HKeyframeEntity) =
            hKeyframeDao.delete(entity)

        suspend fun modifyKeyframe(
            videoCode: String,
            oldKeyframe: HKeyframeEntity.Keyframe, keyframe: HKeyframeEntity.Keyframe,
        ) = hKeyframeDao.modifyKeyframe(videoCode, oldKeyframe, keyframe)

        suspend fun appendKeyframe(
            videoCode: String, title: String,
            keyframe: HKeyframeEntity.Keyframe,
        ) = hKeyframeDao.appendKeyframe(videoCode, title, keyframe)

        suspend fun removeKeyframe(
            videoCode: String,
            keyframe: HKeyframeEntity.Keyframe,
        ) = hKeyframeDao.removeKeyframe(videoCode, keyframe)
    }

    object SearchHistory {
        private val searchHistoryDao = HistoryDatabase.instance.searchHistory

        @JvmOverloads
        fun loadAll(keyword: String? = null) =
            if (keyword.isNullOrBlank()) searchHistoryDao.loadAll()
            else searchHistoryDao.loadAll(keyword)

        suspend fun delete(history: SearchHistoryEntity) =
            searchHistoryDao.delete(history)

        suspend fun insert(history: SearchHistoryEntity) =
            searchHistoryDao.insertOrUpdate(history)

        suspend fun deleteByKeyword(query: String) =
            searchHistoryDao.deleteByKeyword(query)

        /** 全量、一次性读取（年度总结统计用）。 */
        suspend fun getAllOnce() = searchHistoryDao.loadAllOnce()
    }

    object HanimeAdvancedSearchRepo {
        private val dao = HistoryDatabase.instance.hanimeAdvancedSearchHistory

        suspend fun saveSearch(
            query: String?,
            genre: String?,
            sort: String?,
            broad: Boolean?,
            date: String?,
            duration: String?,
            tags: Set<SearchOption>?,
            brands: Set<SearchOption>?
        ) {
            val entity = HanimeAdvancedSearchHistoryEntity(
                query = query,
                genre = genre,
                sort = sort,
                broad = broad,
                date = date,
                duration = duration,
                tags = tags?.toDbString(),
                brands = brands?.toDbString()
            )
            dao.insertHistory(entity)
        }

        fun getSearchHistories(limit: Int = 20) = dao.loadHistories(limit)
        /** 全量、一次性读取（年度总结统计用）。 */
        suspend fun getAllOnce() = dao.getAllOnce()
        suspend fun deleteHistory(id: Long) = dao.deleteHistory(id)
        fun Set<SearchOption>.toDbString(): String =
            mapNotNull { it.searchKey }.joinToString(",")
        fun String.toSearchOptionSet(): Set<SearchOption> =
            if (isBlank()) emptySet()
            else split(",").map { SearchOption(searchKey = it) }.toSet()
    }

    object WatchHistory {
        private val watchHistoryDao = HistoryDatabase.instance.watchHistory

        fun loadAll() =
            watchHistoryDao.loadAll()

        /** 全量、一次性读取（年度总结统计用）。 */
        suspend fun getAll() = watchHistoryDao.getAll()

        suspend fun delete(history: WatchHistoryEntity) =
            watchHistoryDao.delete(history)

        suspend fun deleteAll() =
            watchHistoryDao.deleteAll()

        suspend fun update(history: WatchHistoryEntity) =
            watchHistoryDao.update(history)

        suspend fun updateProgress(videoCode: String,progress: Long) =
            watchHistoryDao.updateProgress(videoCode, progress)

        suspend fun updateCoverUrl(videoCode: String, coverUrl: String) =
            watchHistoryDao.updateCoverUrl(videoCode, coverUrl)

        suspend fun insert(history: WatchHistoryEntity) =
            watchHistoryDao.insertOrUpdate(history)

        suspend fun findBy(videoCode: String) =
            watchHistoryDao.findBy(videoCode)

        suspend fun getWatched(resultList: List<String>) =
            watchHistoryDao.getWatchedCodes(resultList)
        suspend fun getRecentWatches(limit: Int) =
            watchHistoryDao.getRecentWatches(limit)

        suspend fun findByVideoCodes(videoCodes: List<String>) =
            watchHistoryDao.findByVideoCodes(videoCodes)

        suspend fun markWatched(videoCode: String) =
            watchHistoryDao.markWatched(videoCode)
    }

    /**
     * 签到记录库。UI / ViewModel / Widget 只通过这里访问，不再直接持有 DAO。
     */
    object CheckInRecord {
        private val database by lazy { CheckInRecordDatabase.getDatabase(applicationContext) }
        private val checkInDao get() = database.checkInDao()
        private val sideDishDao get() = database.sideDishDao()

        suspend fun insert(record: CheckInRecordEntity) = checkInDao.insert(record)
        suspend fun insertAll(records: List<CheckInRecordEntity>) = checkInDao.insertAll(records)
        suspend fun delete(record: CheckInRecordEntity) = checkInDao.delete(record)
        suspend fun deleteAll() = checkInDao.deleteAll()
        suspend fun getRecordsByDate(date: String) = checkInDao.getRecordsByDate(date)
        suspend fun getCountByDate(date: String) = checkInDao.getCountByDate(date)
        suspend fun getMonthlyCheckedDates(yearMonth: String) = checkInDao.getMonthlyCheckedDates(yearMonth)
        suspend fun getMonthlyCheckInTotal(yearMonth: String) = checkInDao.getMonthlyCheckInTotal(yearMonth)
        suspend fun getRecordsBetween(start: String, end: String) = checkInDao.getRecordsBetween(start, end)
        suspend fun getYearlyRecords(year: String) = checkInDao.getYearlyRecords(year)
        suspend fun getRecentRecords(limit: Int) = checkInDao.getRecentRecords(limit)
        suspend fun getRecentSideDishesTexts(limit: Int) = checkInDao.getRecentSideDishesTexts(limit)
        suspend fun getAllRecords() = checkInDao.getAllRecords()

        suspend fun insertSideDishes(sideDishes: List<SideDishEntity>) = sideDishDao.insertAll(sideDishes)
        suspend fun getAllSideDishes() = sideDishDao.getAll()
        suspend fun updateSideDishCoverUrl(videoCode: String, coverUrl: String) =
            sideDishDao.updateCoverUrl(videoCode, coverUrl)
        suspend fun findSideDishesByVideoCodes(videoCodes: List<String>) = sideDishDao.findByVideoCodes(videoCodes)
        suspend fun findExistingSideDishCoverVideoCodes(videoCodes: List<String>) =
            sideDishDao.findExistingCoverVideoCodes(videoCodes)
    }
    object HanimeDownload {
        private val hanimeDownloadDao = DownloadDatabase.instance.hanimeDownloadDao
        /** 供需要批量写入的导入流程使用 */
        internal val dao get() = hanimeDownloadDao
        private val downloadGroupDao = DownloadDatabase.instance.downloadGroupDao
        fun loadAllDownloadingHanime() =
            hanimeDownloadDao.loadAllDownloadingHanime()

        /**
         * 查询所有视频，并且每个视频要有当前他在的分类
         */
        fun loadAllDownloadedHanime(
            sortedBy: HanimeDownloadEntity.SortedBy,
            ascending: Boolean,
        ) = when (sortedBy) {
            HanimeDownloadEntity.SortedBy.TITLE ->
                hanimeDownloadDao.loadAllDownloadedHanimeByTitle(ascending)

            HanimeDownloadEntity.SortedBy.ID ->
                hanimeDownloadDao.loadAllDownloadedHanimeById(ascending)
        }
        suspend fun delete(videoCode: String, quality: String) =
            hanimeDownloadDao.delete(videoCode, quality)

        suspend fun delete(videoCode: String) =
            hanimeDownloadDao.delete(videoCode)

        suspend fun pauseAll() =
            hanimeDownloadDao.pauseAll()

        suspend fun delete(entity: HanimeDownloadEntity) =
            hanimeDownloadDao.delete(entity)

        suspend fun insert(entity: HanimeDownloadEntity) =
            hanimeDownloadDao.insert(entity)

        suspend fun update(entity: HanimeDownloadEntity) =
            hanimeDownloadDao.update(entity)

        suspend fun find(videoCode: String, quality: String) =
            hanimeDownloadDao.find(videoCode, quality)

        suspend fun find(videoCode: String) =
            hanimeDownloadDao.find(videoCode)

        suspend fun updateCoverUri(videoCode: String, quality: String, coverUri: String) =
            hanimeDownloadDao.updateCoverUri(videoCode, quality, coverUri)

        suspend fun updateProgress(videoCode: String, quality: String, downloadedLength: Long) =
            hanimeDownloadDao.updateProgress(videoCode, quality, downloadedLength)

        suspend fun updateVideoUri(videoCode: String, quality: String, videoUri: String) =
            hanimeDownloadDao.updateVideoUri(videoCode, quality, videoUri)

        suspend fun updateCoverUrl(videoCode: String, coverUrl: String) =
            hanimeDownloadDao.updateCoverUrl(videoCode, coverUrl)

        suspend fun updateState(videoCode: String, quality: String, state: DownloadState) =
            hanimeDownloadDao.updateState(videoCode, quality, state)

        suspend fun updateStateIf(
            videoCode: String,
            quality: String,
            state: DownloadState,
            expectedState: DownloadState,
        ) = hanimeDownloadDao.updateStateIf(videoCode, quality, state, expectedState)

        suspend fun finishState(
            videoCode: String,
            quality: String,
            state: DownloadState,
            downloadedLength: Long,
            expectedState: DownloadState? = null,
        ) = hanimeDownloadDao.finishState(videoCode, quality, state, downloadedLength, expectedState)

        suspend fun insertDefaultGroup() =
            downloadGroupDao.insertDefaultGroup()

        fun getAllGroups()=
            downloadGroupDao.getAllGroups()

        suspend fun getGroupById(id: Int)=
            downloadGroupDao.getGroupById(id)

        suspend fun findGroupByName(name: String)=
            downloadGroupDao.getGroupByName(name)

        data class ResolvedDownloadGroup(
            val id: Int,
            val createdName: String?,
        )

        /**
         * 按名称复用已有下载分组；不存在则创建。
         *
         * 单视频自动分组与批量入队共用这一流程，[createdName] 仅在新分组刚创建时非空。
         */
        suspend fun resolveGroupByName(rawName: String?): ResolvedDownloadGroup? {
            val groupName = rawName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val existing = findGroupByName(groupName)
            val id = existing?.id ?: createNewGroup(groupName).toInt()
            return ResolvedDownloadGroup(
                id = id,
                createdName = groupName.takeIf { existing == null },
            )
        }

        suspend fun updateVideoGroup(videoCode: String, newGroupId: Int)=
            hanimeDownloadDao.updateVideoGroup(videoCode, newGroupId)

        suspend fun findGroupIdOfSeries(videoCodes: List<String>) =
            hanimeDownloadDao.findGroupIdOfSeries(videoCodes)

        suspend fun createNewGroup(name: String): Long{
            val maxIndex = downloadGroupDao.getMaxOrderIndex() ?: 0
            val newIndex = maxIndex + 1
            val newGroup = DownloadGroupEntity(
                name = name,
                orderIndex = newIndex
            )
            return downloadGroupDao.insert(newGroup)
        }
        suspend fun deleteGroup(group: DownloadGroupEntity) {
            downloadGroupDao.deleteGroup(group)
        }

        suspend fun updateGroup(group: DownloadGroupEntity)=
            downloadGroupDao.update(group)
    }
}
