package com.yenaly.han1meviewer.logic

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.yenaly.han1meviewer.BuildConfig
import com.yenaly.han1meviewer.logic.dao.CheckInRecordDatabase
import com.yenaly.han1meviewer.logic.dao.DownloadDatabase
import com.yenaly.han1meviewer.logic.dao.HistoryDatabase
import com.yenaly.han1meviewer.logic.dao.MiscellanyDatabase
import com.yenaly.han1meviewer.logic.entity.CheckInRecordEntity
import com.yenaly.han1meviewer.logic.entity.HKeyframeEntity
import com.yenaly.han1meviewer.logic.entity.SideDishEntity
import com.yenaly.han1meviewer.logic.entity.WatchHistoryEntity
import com.yenaly.han1meviewer.logic.entity.download.DownloadCategoryEntity
import com.yenaly.han1meviewer.logic.entity.download.DownloadGroupEntity
import com.yenaly.han1meviewer.logic.entity.download.HanimeCategoryCrossRef
import com.yenaly.han1meviewer.logic.entity.download.HanimeDownloadEntity
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.prefs.AppSettings
import com.yenaly.han1meviewer.logic.prefs.MapReader
import com.yenaly.han1meviewer.logic.prefs.SessionState
import com.yenaly.han1meviewer.logic.prefs.applyLegacy
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.OutputStream

/**
 * 备份 / 恢复。v2 起直接序列化 [AppSettings] 与 [SessionState]（含登录态）；
 * 仍可导入 v1 文件里的 `settings` 键值表，走与 SharedPreferences 迁移相同的键位映射。
 */
object BackupManager {
    private const val BACKUP_VERSION = 2

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        prettyPrint = true
        encodeDefaults = true
    }

    @Serializable
    private data class BackupData(
        val version: Int = BACKUP_VERSION,
        val appVersionCode: Int = BuildConfig.VERSION_CODE,
        val appVersionName: String = BuildConfig.VERSION_NAME,
        val exportedAt: Long = System.currentTimeMillis(),
        val appSettings: AppSettings? = null,
        val session: SessionState? = null,
        /** v1 格式的设置键值表，只用于导入旧文件。 */
        val settings: Map<String, PreferenceValue>? = null,
        val hKeyframes: List<HKeyframeEntity>? = null,
        val checkInRecords: List<CheckInRecordEntity>? = null,
        val sideDishes: List<SideDishEntity>? = null,
        val watchHistories: List<WatchHistoryEntity>? = null,
        val downloadGroups: List<DownloadGroupEntity>? = null,
        val downloads: List<HanimeDownloadEntity>? = null,
        val downloadCategories: List<DownloadCategoryEntity>? = null,
        val downloadCategoryCrossRefs: List<HanimeCategoryCrossRef>? = null,
    )

    @Serializable
    private sealed interface PreferenceValue {
        val raw: Any?

        @Serializable
        data class BooleanValue(val value: Boolean) : PreferenceValue {
            override val raw: Any get() = value
        }

        @Serializable
        data class FloatValue(val value: Float) : PreferenceValue {
            override val raw: Any get() = value
        }

        @Serializable
        data class IntValue(val value: Int) : PreferenceValue {
            override val raw: Any get() = value
        }

        @Serializable
        data class LongValue(val value: Long) : PreferenceValue {
            override val raw: Any get() = value
        }

        @Serializable
        data class StringValue(val value: String) : PreferenceValue {
            override val raw: Any get() = value
        }

        @Serializable
        data class StringSetValue(val value: Set<String>) : PreferenceValue {
            override val raw: Any get() = value
        }
    }

    suspend fun exportTo(context: Context, uri: Uri) {
        context.contentResolver.openOutputStream(uri)?.use { outputStream ->
            exportTo(context, outputStream)
        } ?: error("Unable to open backup file")
    }

    suspend fun importFrom(context: Context, uri: Uri) {
        val backup = context.contentResolver.openInputStream(uri)?.use { inputStream ->
            json.decodeFromString<BackupData>(inputStream.bufferedReader().readText())
        } ?: error("Unable to open backup file")

        backup.hKeyframes?.let { hKeyframes ->
            val db = MiscellanyDatabase.instance
            db.withTransaction {
                db.hKeyframeDao.deleteAll()
                db.hKeyframeDao.insertAll(hKeyframes)
            }
        }

        if (backup.checkInRecords != null || backup.sideDishes != null) {
            val db = CheckInRecordDatabase.getDatabase(context)
            db.withTransaction {
                backup.checkInRecords?.let { records ->
                    db.checkInDao().deleteAll()
                    db.checkInDao().insertAll(records.map { it.normalizeSideDishes() })
                }
                backup.sideDishes?.let { dishes ->
                    db.sideDishDao().deleteAll()
                    db.sideDishDao().insertAll(dishes)
                }
            }
        }

        backup.watchHistories?.let { watchHistories ->
            val db = HistoryDatabase.instance
            db.withTransaction {
                db.watchHistory.deleteAll()
                db.watchHistory.insertAll(watchHistories)
            }
        }

        if (backup.downloadGroups != null || backup.downloads != null ||
            backup.downloadCategories != null || backup.downloadCategoryCrossRefs != null
        ) {
            val downloadGroups = backup.downloadGroups.orEmpty()
            val groupIds = downloadGroups.mapTo(mutableSetOf()) { it.id } +
                    DownloadGroupEntity.DEFAULT_GROUP_ID
            val downloads = backup.downloads.orEmpty().map { download ->
                if (download.groupId in groupIds) {
                    download
                } else {
                    download.copy(groupId = DownloadGroupEntity.DEFAULT_GROUP_ID)
                }
            }
            val downloadCategories = backup.downloadCategories.orEmpty()
            val downloadIds = downloads.mapTo(mutableSetOf()) { it.id }
            val categoryIds = downloadCategories.mapTo(mutableSetOf()) { it.id }
            val crossRefs = backup.downloadCategoryCrossRefs.orEmpty().filter { crossRef ->
                crossRef.videoId in downloadIds && crossRef.categoryId in categoryIds
            }

            val db = DownloadDatabase.instance
            db.withTransaction {
                db.downloadCategoryDao.deleteAllCrossRefs()
                db.hanimeDownloadDao.deleteAll()
                db.downloadCategoryDao.deleteAllCategories()
                db.downloadGroupDao.deleteAll()
                db.downloadGroupDao.insertAll(downloadGroups)
                db.downloadGroupDao.insertDefaultGroup()
                db.downloadCategoryDao.insertAllCategories(downloadCategories)
                db.hanimeDownloadDao.insertAll(downloads)
                db.downloadCategoryDao.insertAllCrossRefs(crossRefs)
            }
        }

        when {
            // v2：整体恢复到导出时的设置与登录态
            backup.appSettings != null -> {
                AppDataStore.settings.update { backup.appSettings }
                backup.session?.let { session -> AppDataStore.session.update { session } }
            }
            // v1：键值表叠加到当前设置上，键位映射与 SharedPreferences 迁移共用
            backup.settings != null -> {
                val reader = MapReader(backup.settings.mapValues { it.value.raw })
                AppDataStore.settings.update { it.applyLegacy(reader) }
            }
        }
    }

    private suspend fun exportTo(context: Context, outputStream: OutputStream) {
        val backup = BackupData(
            appSettings = AppDataStore.settings.snapshot,
            session = AppDataStore.session.snapshot,
            hKeyframes = MiscellanyDatabase.instance.hKeyframeDao.getAll(),
            checkInRecords = CheckInRecordDatabase.getDatabase(context).checkInDao().getAllRecords(),
            sideDishes = CheckInRecordDatabase.getDatabase(context).sideDishDao().getAll(),
            watchHistories = HistoryDatabase.instance.watchHistory.getAll(),
            downloadGroups = DownloadDatabase.instance.downloadGroupDao.getAllGroupsOnce(),
            downloads = DownloadDatabase.instance.hanimeDownloadDao.getAll(),
            downloadCategories = DownloadDatabase.instance.downloadCategoryDao.getAllCategoriesOnce(),
            downloadCategoryCrossRefs = DownloadDatabase.instance.downloadCategoryDao.getAllCrossRefs(),
        )
        outputStream.bufferedWriter().use { writer ->
            writer.write(json.encodeToString(backup))
        }
    }

    private fun CheckInRecordEntity.normalizeSideDishes(): CheckInRecordEntity {
        if (sideDishes.isBlank()) return this
        val normalized = sideDishes
            .replace("\\u001E", "\u001E")
            .replace("\\u001e", "\u001E")
            .split(",")
            .joinToString(",") { item ->
                if (item.contains("\u001E") || !item.contains("|")) {
                    item
                } else {
                    val title = item.substringBefore("|")
                    val videoCode = item.substringAfter("|", "")
                    if (videoCode.isBlank()) title else "$title\u001E$videoCode"
                }
            }
        return copy(sideDishes = normalized)
    }
}
