package com.yenaly.han1meviewer.logic.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.yenaly.han1meviewer.logic.entity.HanimeAdvancedSearchHistoryEntity
import com.yenaly.han1meviewer.logic.entity.SearchHistoryEntity
import kotlinx.coroutines.flow.Flow

/**
 * @project Hanime1
 * @author Yenaly Liew
 * @time 2022/06/22 022 17:53
 */
@Dao
abstract class SearchHistoryDao {

    @Query("SELECT * FROM SearchHistoryEntity ORDER BY id DESC")
    abstract fun loadAll(): Flow<MutableList<SearchHistoryEntity>>

    @Query("SELECT * FROM SearchHistoryEntity WHERE `query` LIKE '%' || :keyword || '%' ORDER BY id DESC")
    abstract fun loadAll(keyword: String): Flow<MutableList<SearchHistoryEntity>>

    @Delete
    abstract suspend fun delete(history: SearchHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insert(history: SearchHistoryEntity)

    @Query("SELECT * FROM SearchHistoryEntity WHERE (`query` = :query) LIMIT 1")
    abstract suspend fun find(query: String): SearchHistoryEntity?

    @Query("DELETE FROM SearchHistoryEntity WHERE (`query` = :query)")
    abstract suspend fun deleteByKeyword(query: String)

    /** 全量、一次性的普通搜索历史（年度总结统计用）。 */
    @Query("SELECT * FROM SearchHistoryEntity ORDER BY id DESC")
    abstract suspend fun loadAllOnce(): List<SearchHistoryEntity>

    @Transaction
    open suspend fun insertOrUpdate(entity: SearchHistoryEntity) {
        val dbEntity = find(entity.query)
        // 记录本次搜索时刻：年度总结按它筛选「今年的搜索词」
        val stamped = entity.copy(searchTime = System.currentTimeMillis())
        if (dbEntity != null) {
            delete(dbEntity)
            insert(stamped)
            return
        }
        insert(stamped)
    }
}

@Dao
interface HanimeAdvancedSearchHistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(history: HanimeAdvancedSearchHistoryEntity)

    @Query("SELECT * FROM HanimeAdvancedSearchHistory  ORDER BY createdAt DESC LIMIT :limit")
    fun loadHistories(limit: Int = 20): Flow<List<HanimeAdvancedSearchHistoryEntity>>

    /** 全量、一次性的高级搜索历史（年度总结统计用）。 */
    @Query("SELECT * FROM HanimeAdvancedSearchHistory ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<HanimeAdvancedSearchHistoryEntity>

    @Query("DELETE FROM HanimeAdvancedSearchHistory  WHERE id = :id")
    suspend fun deleteHistory(id: Long)

    @Query("DELETE FROM HanimeAdvancedSearchHistory ")
    suspend fun clearAll()
}