package com.yenaly.han1meviewer.ui.download.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.DatabaseRepo
import com.yenaly.han1meviewer.logic.entity.download.DownloadGroupEntity
import com.yenaly.han1meviewer.logic.entity.download.HanimeDownloadEntity
import com.yenaly.han1meviewer.logic.entity.download.VideoWithCategories
import com.yenaly.han1meviewer.ui.component.feedback.GlobalToasts
import com.yenaly.han1meviewer.ui.viewmodel.UiEffect
import com.yenaly.han1meviewer.util.file.SafFileManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * @project Han1meViewer
 * @author Yenaly Liew - 创建 (2022/08/02)
 * 初始版本
 * @author Misaka10032w - 更新 (2025/11/27)
 * 实现分组展示和展开/折叠功能
 * 实现分组移动、重命名等
 */
@HiltViewModel
class DownloadViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
) : ViewModel() {

    /** 扫描并导入已下载影片的流程状态。[Finished.result] 为 null 表示没有目录访问权限。 */
    sealed interface ImportState {
        data object Idle : ImportState
        data class Running(val imported: Int, val total: Int, val currentName: String?) : ImportState
        data class Finished(val result: SafFileManager.ImportResult?) : ImportState
    }

    private val _importState = MutableStateFlow<ImportState>(ImportState.Idle)
    val importState: StateFlow<ImportState> = _importState.asStateFlow()

    private val _downloaded = MutableStateFlow<List<VideoWithCategories>>(emptyList())
    val downloaded: StateFlow<List<VideoWithCategories>> = _downloaded.asStateFlow()

    /**
     * 下载分组列表的状态流
     *
     * 观察数据库中的下载分组变化，用于驱动分组管理UI的更新。
     *
     * @return StateFlow 包含所有下载分组实体列表，初始为空列表
     */
    val downloadedGroups: StateFlow<List<DownloadGroupEntity>> =
        DatabaseRepo.HanimeDownload.getAllGroups()
            .flowOn(Dispatchers.IO)
            .catch { e ->
                e.printStackTrace()
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList()
            )

    fun loadAllDownloadingHanime() =
        DatabaseRepo.HanimeDownload.loadAllDownloadingHanime()
            .catch { e -> e.printStackTrace() }
            .flowOn(Dispatchers.IO)

    fun loadAllDownloadedHanime(
        sortedBy: HanimeDownloadEntity.SortedBy = HanimeDownloadEntity.SortedBy.ID,
        ascending: Boolean = false,
    ) {
        viewModelScope.launch {
            DatabaseRepo.HanimeDownload.loadAllDownloadedHanime(sortedBy, ascending)
                .catch { e -> e.printStackTrace() }
                .flowOn(Dispatchers.IO)
                .collect {
                    _downloaded.value = it
                }
        }
    }

    /**
     * 更新视频所属的分组
     *
     * 将指定视频移动到新的下载分组中
     *
     * @param videoCode 视频唯一标识码
     * @param selectedGroupId 目标分组的ID
     */
    fun updateVideoGroup(videoCode: String, selectedGroupId: Int) {
        viewModelScope.launch {
            DatabaseRepo.HanimeDownload.updateVideoGroup(videoCode, selectedGroupId)
        }
    }

    /**
     * 创建新的下载分组
     *
     * 在数据库中创建一个新的空分组
     *
     * @param groupName 新分组的名称，不能为空或空白字符串
     */
    fun createNewGroup(groupName: String){
        viewModelScope.launch {
            DatabaseRepo.HanimeDownload.createNewGroup(groupName)
            _effects.tryEmit(UiEffect.Toast(R.string.create_group_success, GlobalToasts.ToastLevel.SUCCESS, listOf(groupName)))
        }
    }

    /**
     * 更新下载分组的名称
     *
     * 修改指定分组的显示名称，如果分组不存在或操作失败会静默处理错误
     *
     * @param groupId 要更新的分组ID
     * @param newName 新的分组名称，不能为空或空白字符串
     *
     * @sample
     * // 将分组ID为1的名称改为"收藏视频"
     * updateGroupName(1, "收藏视频")
     */
    fun updateGroupName(groupId: Int, newName: String){
        viewModelScope.launch {
            try {
                val oldGroupName = DatabaseRepo.HanimeDownload.getGroupById(groupId)
                if (oldGroupName != null){
                    val updatedGroup = oldGroupName.copy(name = newName)
                    DatabaseRepo.HanimeDownload.updateGroup(updatedGroup)
                    _effects.tryEmit(UiEffect.Toast(R.string.group_renamed, GlobalToasts.ToastLevel.INFO, listOf(newName)))
                }
            }catch (e: Exception){
                e.printStackTrace()
            }
        }
    }
    fun deleteGroup(group: DownloadGroupEntity){
        viewModelScope.launch {
            DatabaseRepo.HanimeDownload.deleteGroup(group)
            _effects.tryEmit(UiEffect.Toast(R.string.delete_success, GlobalToasts.ToastLevel.SUCCESS))
        }
    }

    fun updateDownloadHanime(entity: HanimeDownloadEntity) {
        viewModelScope.launch {
            DatabaseRepo.HanimeDownload.update(entity)
        }
    }

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects = _effects.asSharedFlow()

    /** 仅删除数据库记录，不动媒体文件。 */
    fun deleteDownloadHanimeBy(videoCode: String, quality: String) {
        viewModelScope.launch(Dispatchers.IO) {
            DatabaseRepo.HanimeDownload.delete(videoCode, quality)
        }
    }

    /**
     * 删除某视频的下载：整个目录（私有存储 / SAF 均在此处理）连同它名下所有清晰度的记录。
     * 目录删除失败时也删记录，否则条目会一直留在列表里删不掉。
     */
    fun deleteDownload(videoCode: String) {
        viewModelScope.launch(Dispatchers.IO) {
            SafFileManager.deleteDownloadVideoFolder(context, videoCode)
            DatabaseRepo.HanimeDownload.delete(videoCode)
        }
    }

    /** 扫描下载目录并导入；进度与结果通过 [importState] 观察，页面用 [consumeImportResult] 结束。 */
    fun importDownloaded() {
        if (_importState.value is ImportState.Running) return
        _importState.value = ImportState.Running(0, 0, null)
        viewModelScope.launch(Dispatchers.IO) {
            val result = try {
                if (!SafFileManager.checkSafPermissions(context)) null
                else SafFileManager.scanAndImportHanimeDownloads(context, DatabaseRepo.HanimeDownload.dao) { imported, total, currentName ->
                    _importState.value = ImportState.Running(imported, total, currentName)
                }
            } catch (e: Exception) {
                Log.e("ImportHanime", "Failed to import downloaded videos", e)
                null
            }
            if (result != null) loadAllDownloadedHanime(sortedBy = HanimeDownloadEntity.SortedBy.ID, ascending = false)
            _importState.value = ImportState.Finished(result)
        }
    }

    fun consumeImportResult() {
        _importState.value = ImportState.Idle
    }
}