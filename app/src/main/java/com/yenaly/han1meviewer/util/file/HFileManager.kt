package com.yenaly.han1meviewer.util.file

import android.content.Context
import android.os.Environment
import com.yenaly.han1meviewer.constant.APP_NAME
import com.yenaly.han1meviewer.logic.prefs.Preferences
import java.io.File

object HFileManager {

    const val HANIME_DOWNLOAD_FOLDER = "hanime_download"
    const val DEF_VIDEO_TYPE = DownloadFileNames.DEFAULT_VIDEO_EXTENSION
    const val DEF_VIDEO_COVER_TYPE = DownloadFileNames.DEFAULT_COVER_EXTENSION

    /**
     * 获取 App 的下载主目录，如写入失败则切换为私有目录，
     * 使用 [SafFileManager] 可自定义目录
     */
    fun getAppDownloadFolder(context: Context): File {
        return if (Preferences.isUsePrivateStorage) {
            File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), APP_NAME
            )
        } else {
            File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                APP_NAME
            )
        }
    }


    /**
     * 获取某视频的下载目录
     */
    fun getDownloadVideoFolder(context: Context, videoCode: String): File {
        val folder = File(getAppDownloadFolder(context), "$HANIME_DOWNLOAD_FOLDER/$videoCode")
        return folder
    }

    /**
     * 获取视频文件。文件名由 videoCode / 清晰度生成，不包含标题（见 [DownloadFileNames]）。
     */
    fun getDownloadVideoFile(
        context: Context,
        videoCode: String,
        quality: String,
        suffix: String = DEF_VIDEO_TYPE
    ): File {
        return File(
            getDownloadVideoFolder(context, videoCode),
            createVideoName(videoCode, quality, suffix)
        )
    }

    /**
     * 获取视频封面文件。同一视频的所有清晰度共用一个固定名称的封面文件。
     */
    fun getDownloadVideoCoverFile(
        context: Context,
        videoCode: String,
        suffix: String = DEF_VIDEO_COVER_TYPE
    ): File {
        return File(
            getDownloadVideoFolder(context, videoCode),
            createVideoCoverName(suffix)
        )
    }

    fun createVideoName(videoCode: String, quality: String, suffix: String): String =
        DownloadFileNames.videoName(videoCode, quality, suffix)

    fun createVideoCoverName(suffix: String): String =
        DownloadFileNames.coverName(suffix)
}
