package com.yenaly.han1meviewer.util.file

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.yenaly.han1meviewer.constant.APP_NAME
import com.yenaly.han1meviewer.logic.dao.download.HanimeDownloadDao
import com.yenaly.han1meviewer.logic.entity.download.HanimeDownloadEntity
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.state.DownloadState
import com.yenaly.han1meviewer.util.file.HFileManager.DEF_VIDEO_COVER_TYPE
import com.yenaly.han1meviewer.util.file.HFileManager.HANIME_DOWNLOAD_FOLDER
import com.yenaly.han1meviewer.util.file.HFileManager.createVideoCoverName
import com.yenaly.han1meviewer.util.file.HFileManager.getDownloadVideoCoverFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

/**
 * SAF (Storage Access Framework)
 * @author misaka10032w
 * @time 2025/08/16
 * 提供通过Android存储访问框架(SAF)进行文件操作的封装，主要功能包括：
 * - 管理持久化的URI权限
 * - 创建和维护应用下载目录结构
 * - 提供视频和封面文件的读写操作
 * - 自动处理.nomedia文件防止媒体扫描
 * - 支持MIME类型自动识别
 *
 * 目录结构：
 * /选择的目录/
 *   └── [HANIME_DOWNLOAD_FOLDER]
 *       └── {videoCode}/  (单个视频存储目录)
 *           ├── video文件
 *           └── cover文件
 *
 * 注意：所有操作需要已获取有效的URI权限
 */
object SafFileManager {

    private const val TAG = "SafFileManager"
    private const val NO_MEDIA_NAME = ".nomedia"
    private const val NO_MEDIA_MIME = "application/octet-stream"
    private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "avi", "flv", "mov", "webm")
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    /** 文件名末尾的清晰度：1080P、2160P、4K、8K…，用于兼容旧版 info.json 缺失的情况。 */
    private val QUALITY_SUFFIX_REGEX = Regex("""^(?:\d+P|4K|8K)$""", RegexOption.IGNORE_CASE)

    /**
     * 匹配 DocumentsProvider 对重名 .nomedia 自动改名产生的副本，
     * 如 " (1).nomedia"、"(2).nomedia"、".nomedia (3)"。
     * 这种文件名对 MediaScanner 无效（它只认 ".nomedia"），纯属垃圾文件。
     */
    private val noMediaDupRegex = Regex("""^\s*\(\d+\)\.nomedia$|^\.nomedia\s*\(\d+\)$""")

    /**
     * 串行化 SAF 目录创建与 .nomedia 检查/创建。
     * 并发下载（多个 Worker）同时走到 findFile/createFile 时，DocumentsProvider
     * 不会复用同名文件/目录，而是自动改名为 " (1).xxx"，必须用锁消除这个竞态。
     * synchronized 可重入，getDownloadVideoFolderSaf 内部再调 ensureNoMedia 不会死锁。
     */
    private val safFolderLock = Any()

    private fun isSafReady(): Boolean = !Preferences.safDownloadPath.isNullOrBlank()
    fun buildOpenDirectoryIntent(): Intent {
        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            putExtra("android.provider.extra.SHOW_ADVANCED", true)
        }
    }

    /**
     * 持久化保存URI权限并将URI存储到SharedPreferences中。
     *
     * @param context 上下文对象，用于获取ContentResolver
     * @param data 包含URI数据的Intent对象，通常来自ActivityResult回调
     */
    fun persistUriPermission(context: Context, data: Intent?) {
        val treeUri = data?.data ?: return
        val contentResolver = context.contentResolver
        val flags = (Intent.FLAG_GRANT_READ_URI_PERMISSION
                or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        contentResolver.takePersistableUriPermission(treeUri, flags)
        AppDataStore.settings.set { it.copy(download = it.download.copy(safTreeUri = treeUri.toString())) }
    }

    /**
     * 获取已保存的URI。
     *
     * @return 从Preferences中读取的URI字符串转换而成的Uri对象，若未保存则返回null
     */
    fun getSavedUri(): Uri? {
        val uriStr = Preferences.safDownloadPath
        return uriStr?.toUri()
    }

    /**
     * 获取应用下载目录（使用Storage Access Framework）。
     *
     * 1. 检查SAF是否已初始化（已授权URI）
     * 2. 从Preferences获取保存的URI并验证有效性
     *
     * 注意：不会在用户选择的根目录上创建 .nomedia——用户可能选择的是
     * 整个存储根目录等大范围路径，那样会把无关的媒体文件全部从相册里隐藏掉。
     * .nomedia 由 [getDownloadVideoFolderSaf] 创建在应用自己的目录上。
     *
     * @return 有效的下载目录DocumentFile对象，若未准备就绪或URI无效则返回null
     */
    fun getAppDownloadFolderSaf(context: Context): DocumentFile? {
        if (!isSafReady()) return null
        val uri = runCatching { Preferences.safDownloadPath?.toUri() }.getOrNull() ?: return null
        val tree = DocumentFile.fromTreeUri(context, uri) ?: return null
        if (!tree.isDirectory) return null
        return tree
    }

    /**
     * 获取指定视频代码对应的下载目录（自动创建嵌套目录结构）
     *
     * 目录结构：/SAF根目录/[HANIME_DOWNLOAD_FOLDER]/[videoCode]/
     * 会在应用自己的 [HANIME_DOWNLOAD_FOLDER] 目录及视频目录上创建 .nomedia 防止媒体扫描
     *
     * @param videoCode 视频唯一标识码
     * @return 视频存储目录DocumentFile对象，若根目录无效或创建失败则返回null
     */
    fun getDownloadVideoFolderSaf(context: Context, videoCode: String): DocumentFile? {
        // 整个目录创建流程加锁：并发的 findFile/createDirectory 同样会被
        // DocumentsProvider 改名成 "xxx (1)" 目录，必须与 ensureNoMedia 一起串行化
        synchronized(safFolderLock) {
            val root = getAppDownloadFolderSaf(context) ?: return null
            val hanime = root.ensureChildDir(HANIME_DOWNLOAD_FOLDER) ?: return null
            hanime.ensureNoMedia()
            val videoDir = hanime.ensureChildDir(videoCode) ?: return null
            videoDir.ensureNoMedia()
            return videoDir
        }
    }

    /**
     * 获取或创建视频封面文件DocumentFile对象
     *
     * @param videoCode 视频唯一标识码
     * @param suffix 封面文件后缀（默认[DEF_VIDEO_COVER_TYPE]）
     * @return 封面文件DocumentFile对象，若目录无效或创建失败则返回null
     */
    fun getDownloadVideoCoverDoc(
        context: Context,
        videoCode: String,
        suffix: String = DEF_VIDEO_COVER_TYPE
    ): DocumentFile? {
        val dir = getDownloadVideoFolderSaf(context, videoCode) ?: return null
        val name = createVideoCoverName(suffix)
        dir.findFile(name)?.let { return it }
        val created = dir.createFile(mimeForExt(suffix), name) ?: return null
        if (created.name != name) {
            Log.w(TAG, "⚠️ DocumentsProvider 改写了封面文件名：requested=$name, actual=${created.name}")
        }
        return created
    }

    /**
     * 获取封面文件的输出流和URI（支持SAF和传统文件系统）
     *
     * @param videoCode 视频唯一标识码
     * @param suffix 封面文件后缀（默认[DEF_VIDEO_COVER_TYPE]）
     * @return Pair包含输出流和URI，若创建失败则返回Pair(null, null)
     */
    fun openOutputStreamForCover(
        context: Context,
        videoCode: String,
        suffix: String = DEF_VIDEO_COVER_TYPE
    ): Pair<OutputStream?, Uri?> {
        return if (isSafReady()) {
            val doc = getDownloadVideoCoverDoc(context, videoCode, suffix) ?: return Pair(
                null,
                null
            )
            val os = context.contentResolver.openOutputStream(doc.uri, "rwt")
            Pair(os, doc.uri)
        } else {
            val file = getDownloadVideoCoverFile(context, videoCode, suffix)
            file.parentFile?.mkdirs()
            Pair(FileOutputStream(file), file.toUri())
        }
    }

    /**
     * 确保当前目录下存在指定名称的子目录（不存在则创建）。
     *
     * @param name 子目录名称
     * @return 存在的或新建的子目录DocumentFile对象，若已存在同名文件（非目录）则返回null
     */
    private fun DocumentFile.ensureChildDir(name: String): DocumentFile? {
        findFile(name)?.let { return if (it.isDirectory) it else null }
        return createDirectory(name)
    }

    /**
     * 确保当前目录下存在 .nomedia 文件（不存在则创建），并清理历史遗留的重名副本。
     *
     * 旧实现为 `findFile(".nomedia") == null` 时 `createFile`，存在两个问题：
     * 1. 并发竞态：多个下载任务同时走到这里，都查不到 .nomedia，都去 createFile。
     *    DocumentsProvider 不会复用同名文件，而是自动改名为 " (1).nomedia"、" (2).nomedia"……
     *    （.nomedia 的 base name 为空 + 去重序号），且这种文件名对 MediaScanner 无效；
     * 2. 部分 ROM / 第三方 DocumentsProvider 的列表接口会隐藏 "." 开头的文件，
     *    导致 findFile 永远查不到，每次调用都会新建一个被改名的副本，越积越多。
     *
     * 现在的做法：进程内加锁消除竞态；发现 "(N).nomedia" 之类的重名副本直接删除；
     * createFile 后校验实际文件名，若被改名则说明目录里其实已存在 .nomedia
     * （只是列表里看不到），删掉多余副本。
     */
    private fun DocumentFile.ensureNoMedia() {
        synchronized(safFolderLock) {
            runCatching {
                val children = listFiles()
                // 清理历史版本遗留的重名副本（它们起不到防扫描作用，只会越积越多）
                children.forEach { child ->
                    val name = child.name ?: return@forEach
                    if (name != NO_MEDIA_NAME && child.isFile && noMediaDupRegex.matches(name)) {
                        child.delete()
                    }
                }
                if (children.none { it.name == NO_MEDIA_NAME }) {
                    val created = createFile(NO_MEDIA_MIME, NO_MEDIA_NAME)
                    if (created != null && created.name != NO_MEDIA_NAME) {
                        // 被改名说明目录里其实已经有 .nomedia（被 provider 的列表隐藏了），删掉多余副本
                        created.delete()
                    }
                }
            }.onFailure { Log.w(TAG, "⚠️ ensureNoMedia 失败: ${it.message}") }
        }
    }

    /**
     * 获取视频文件的 DocumentFile（适用于SAF存储）
     *
     * 文件名只用于在目录里查找到对应文档；DocumentsProvider 可能改写名称（截断、去重），
     * 此时以返回的 DocumentFile 实际 URI 为准，调用方不要把请求名当成实际文件名。
     *
     * @param videoCode 视频唯一标识码
     * @param fileName 目标文件名（包含扩展名）
     * @return 文件DocumentFile，若使用私有存储或创建失败则返回null
     *
     * 目录结构：/SAF根目录/HANIME_DOWNLOAD_FOLDER/{videoCode}/{fileName}
     */
    fun getDownloadVideoFileDoc(
        context: Context,
        videoCode: String,
        fileName: String
    ): DocumentFile? {
        if (!isSafReady()) return null
        val videoDir = getDownloadVideoFolderSaf(context, videoCode) ?: return null
        val ext = fileName.substringAfterLast('.', "")
        val mimeType = mimeForExt(ext)
        val target = videoDir.findFile(fileName)
            ?: videoDir.createFile(mimeType, fileName)
            ?: return null
        if (target.name != fileName) {
            Log.w(TAG, "⚠️ DocumentsProvider 改写了文件名：requested=$fileName, actual=${target.name}")
        }
        return target
    }

    /**
     * 获取视频文件的Uri（适用于SAF存储）
     *
     * @param videoCode 视频唯一标识码
     * @param fileName 目标文件名（包含扩展名）
     * @return 文件Uri，若使用私有存储或创建失败则返回null
     */
    fun getDownloadVideoFileUri(
        context: Context,
        videoCode: String,
        fileName: String
    ): Uri? {
        return getDownloadVideoFileDoc(context, videoCode, fileName)?.uri
    }

    /**
     * 根据文件扩展名获取对应的MIME类型
     *
     * @param ext 文件扩展名（不包含点）
     * @return 对应的MIME类型字符串，未知类型默认返回application/octet-stream
     */
    private fun mimeForExt(ext: String): String = when (ext.lowercase()) {
        "mp4" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "json" -> "application/json"
        else -> "application/octet-stream"
    }

    /**
     * 将私有下载目录的所有文件迁移到 SAF 自定义路径
     * @param context Context
     * @param dao 用于升级数据库中文件uri路径
     * @param onProgress 回调 (已迁移文件数, 总文件数)
     */
    fun migratePrivateToSaf(
        context: Context,
        dao: HanimeDownloadDao? = null,
        onProgress: ((migrated: Int, total: Int) -> Unit)? = null
    ) = CoroutineScope(Dispatchers.IO).launch {
        val privateFolder =
            File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), APP_NAME)
        val hanimeDownloadFolder = File(privateFolder, HANIME_DOWNLOAD_FOLDER)

        if (!hanimeDownloadFolder.exists() || !hanimeDownloadFolder.isDirectory) {
            Log.e("Migrate", "hanime_download 文件夹不存在")
            withContext(Dispatchers.Main) {
                onProgress?.invoke(0, 0)
            }
            return@launch
        }

        val treeUri = Preferences.safDownloadPath?.toUri()
        if (treeUri == null) {
            withContext(Dispatchers.Main) {
                onProgress?.invoke(0, -1)
            }
            Log.e("Migrate", "SAF treeUri 为空")
            return@launch
        }

        val rootDocFile = DocumentFile.fromTreeUri(context, treeUri)
        if (rootDocFile == null) {
            withContext(Dispatchers.Main) {
                onProgress?.invoke(0, -1)
            }
            Log.e("Migrate", "无法获取 DocumentFile 根目录")
            return@launch
        }

        val hanimeDownloadDoc = rootDocFile.findFile(HANIME_DOWNLOAD_FOLDER)
            ?: rootDocFile.createDirectory(HANIME_DOWNLOAD_FOLDER)

        if (hanimeDownloadDoc == null) {
            withContext(Dispatchers.Main) {
                onProgress?.invoke(0, -1)
            }
            Log.e("Migrate", "创建/获取 HANIME_DOWNLOAD_FOLDER 失败")
            return@launch
        }
        // 迁移后的内容立即防止媒体扫描
        hanimeDownloadDoc.ensureNoMedia()

        val folders = hanimeDownloadFolder.listFiles { it.isDirectory } ?: arrayOf()
        val total = folders.size
        var migrated = 0

        Log.d("Migrate", "开始迁移，总文件夹数: $total")

        for (folder in folders) {
            Log.d("Migrate", "正在迁移文件夹: ${folder.name}")

            // 检查目标文件夹是否已存在
            var folderDoc = hanimeDownloadDoc.findFile(folder.name)

            if (folderDoc == null) {
                folderDoc = hanimeDownloadDoc.createDirectory(folder.name)
                if (folderDoc == null) {
                    Log.e("Migrate", "创建视频文件夹失败: ${folder.name}")
                    continue
                }
            } else {
                folder.listFiles()?.forEach { file ->
                    if (file.isFile) {
                        val existingFile = folderDoc.findFile(file.name)
                        if (existingFile != null) {
                            existingFile.delete()
                            Log.d("Migrate", "删除冲突文件: ${file.name}")
                        }
                    }
                }
            }

            folder.listFiles()?.forEach { file ->
                if (file.isFile) {
                    if (folderDoc.findFile(file.name) == null) {
                        val mimeType = mimeForExt(file.extension.lowercase())
                        val newFile = folderDoc.createFile(mimeType, file.name)
                        if (newFile == null) {
                            Log.e("Migrate", "创建文件失败: ${file.name}")
                            return@forEach
                        }

                        try {
                            file.inputStream().use { input ->
                                context.contentResolver.openOutputStream(newFile.uri)
                                    ?.use { output ->
                                        input.copyTo(output)
                                    }
                            }
                            Log.d("Migrate", "已迁移文件: ${file.name}")
                        } catch (e: Exception) {
                            Log.e("Migrate", "复制文件出错: ${file.name}", e)
                        }
                    } else {
                        Log.d("Migrate", "文件已存在，跳过: ${file.name}")
                    }
                }
            }

            // 删除原始文件夹及文件
            folder.deleteRecursively()

            migrated++
            Log.d("Migrate", "已完成文件夹: ${folder.name} ($migrated/$total)")

            withContext(Dispatchers.Main) {
                onProgress?.invoke(migrated, total)
            }
        }
        try {
            if (dao != null) {
                scanAndImportHanimeDownloads(context, dao)
            }
        } catch (e: Exception) {
            Log.e("saf", e.message.toString())
        }
        withContext(Dispatchers.Main) {
            onProgress?.invoke(migrated, total)
        }
        Log.d("Migrate", "迁移完成，总文件夹数: $total")
    }

    enum class ImportFailureReason {
        INVALID_FOLDER_NAME,
        MISSING_INFO_JSON,
        MISSING_VIDEO,
        IMPORT_EXCEPTION,
    }

    data class ImportFailure(
        val name: String,
        val reason: ImportFailureReason,
    )

    data class ImportResult(
        val successCount: Int = 0,
        val failures: List<ImportFailure> = emptyList(),
    ) {
        val failureCount get() = failures.size
    }

    /**
     * 扫描自定义目录中的所有符合规则的视频文件夹并导入数据库
     * @param context Context
     * @param dao 用于升级数据库中文件uri路径
     */
    suspend fun scanAndImportHanimeDownloads(
        context: Context,
        dao: HanimeDownloadDao,
        onProgress: ((imported: Int, total: Int, currentName: String?) -> Unit)? = null,
    ): ImportResult {
        val treeUri = Preferences.safDownloadPath?.toUri() ?: return ImportResult()
        val rootDocFile = DocumentFile.fromTreeUri(context, treeUri) ?: return ImportResult()
        val hanimeDownloadDoc = rootDocFile.findFile(HANIME_DOWNLOAD_FOLDER) ?: return ImportResult()

        val folders = hanimeDownloadDoc.listFiles().filter { it.isDirectory }
        val total = folders.size
        val failures = mutableListOf<ImportFailure>()
        var successCount = 0

        folders.forEachIndexed { index, folderDoc ->
            var currentName: String? = folderDoc.name
            var failure: ImportFailure? = null
            try {
                val videoCode = folderDoc.name
                if (videoCode.isNullOrBlank()) {
                    failure = ImportFailure(
                        folderDoc.uri.lastPathSegment ?: "?",
                        ImportFailureReason.INVALID_FOLDER_NAME,
                    )
                } else {
                    try {
                        val infoFile = folderDoc.findFile("info.json")
                        if (infoFile == null) {
                            failure = ImportFailure(videoCode, ImportFailureReason.MISSING_INFO_JSON)
                        } else {
                            val inputStream = context.contentResolver.openInputStream(infoFile.uri)
                            if (inputStream == null) {
                                failure = ImportFailure(videoCode, ImportFailureReason.MISSING_INFO_JSON)
                            } else {
                                inputStream.use readInfo@{ input ->
                                    val json = input.bufferedReader().use { it.readText() }
                                    val jsonObj =
                                        Json.parseToJsonElement(json).jsonObject

                                    val title = jsonObj["title"]?.jsonPrimitive?.content ?: ""
                                    val coverUrl = jsonObj["coverUrl"]?.jsonPrimitive?.content ?: ""
                                    val addDate = System.currentTimeMillis()
                                    val videoUrls = jsonObj["videoUrls"]?.jsonObject

                                    // 获取视频文件的 DocumentFile
                                    val files = folderDoc.listFiles()
                                    val videoFile = files.firstOrNull { file ->
                                        file.isFile && file.name?.substringAfterLast('.', "")
                                            ?.lowercase() in VIDEO_EXTENSIONS &&
                                                documentSize(context, file.uri) != 0L
                                    }
                                    if (videoFile == null) {
                                        failure = ImportFailure(videoCode, ImportFailureReason.MISSING_VIDEO)
                                        return@readInfo
                                    }
                                    // 新文件名格式：{videoCode}_{quality}.{suffix}（不依赖标题）；
                                    // 旧下载仍可能是 {title}_{quality}.{suffix}，两种都要能认。
                                    // 旧逻辑只认「数字P」，4K 文件会被识别成 unknow，导致本地播放丢失清晰度。
                                    val videoName = videoFile.name
                                    val videoBaseName = videoName?.substringBeforeLast('.')
                                    val qualityFromInfo = videoUrls?.keys?.firstOrNull { quality ->
                                        // 新格式：{videoCode}_{清洗后的quality}；旧格式：{title}_{quality}
                                        videoBaseName != null &&
                                                DownloadFileNames.matchesVideoStem(videoCode, quality, videoBaseName)
                                    }
                                    val quality = qualityFromInfo
                                        ?: videoBaseName?.substringAfterLast('_')
                                            ?.takeIf { QUALITY_SUFFIX_REGEX.matches(it) }
                                        ?: "unknow"
                                    val videoUrl = videoUrls?.get(quality)
                                        ?.jsonObject
                                        ?.get("link")
                                        ?.jsonPrimitive
                                        ?.content

                                    // 获取封面文件的 DocumentFile
                                    // 新格式固定叫 thumb.*；旧下载可能是标题命名，找不到再退回任意图片。
                                    val coverFile = files.firstOrNull { file ->
                                        file.isFile &&
                                                file.name?.substringBeforeLast('.') == DownloadFileNames.COVER_STEM
                                    } ?: files.firstOrNull { file ->
                                        file.isFile && file.name?.substringAfterLast('.', "")
                                            ?.lowercase() in IMAGE_EXTENSIONS
                                    }

                                    val videoUri = videoFile.uri.toString()
                                    val coverUri = coverFile?.uri?.toString()
                                    val videoLength = videoFile.length()
                                    currentName = videoName ?: videoCode
                                    val existing = dao.find(videoCode)
                                    if (existing != null) {
                                        val updated = existing.copy(
                                            videoUri = videoUri,
                                            coverUri = coverUri,
                                            length = videoLength,
                                            //                               quality = quality
                                        )
                                        dao.update(updated)
                                        Log.d("ImportHanime", "已存在，更新 videoUri/coverUri: $videoCode, length:$videoLength")
                                    } else {
                                        val entity = HanimeDownloadEntity(
                                            coverUrl = coverUrl,
                                            coverUri = coverUri,
                                            title = title,
                                            addDate = addDate,
                                            videoCode = videoCode,
                                            videoUri = videoUri,
                                            quality = quality,
                                            videoUrl = videoUrl.toString(),
                                            length = videoLength,
                                            downloadedLength = 0L,
                                            state = DownloadState.Finished
                                        )
                                        dao.insert(entity)
                                        Log.d("ImportHanime", "导入完成: $videoCode, length:$videoLength")
                                    }
                                    successCount++
                                }
                            }
                        }
                    } catch (e: Exception) {
                        failure = ImportFailure(videoCode, ImportFailureReason.IMPORT_EXCEPTION)
                        Log.e("ImportHanime", "导入失败: $videoCode", e)
                    }
                }
            } finally {
                failure?.let { failures.add(it) }
                onProgress?.invoke(index + 1, total, currentName)
            }
        }
        return ImportResult(successCount, failures)
    }

    /**
     * 检查一个视频文件夹是否有效
     * @param folder 本地 File 文件夹
     * @param updateMetadata 传入一个方法，负责生成元数据
     * @return true 表示有效文件夹
     */
    fun isValidHanimeFolder(
        folder: File,
        updateMetadata: (videoCode: String) -> Unit
    ): Boolean {
        if (!folder.exists() || !folder.isDirectory) return false
        val hasVideo = folder.listFiles()?.any { file ->
            file.isFile && VIDEO_EXTENSIONS.contains(file.extension.lowercase())
        } ?: false

        if (!hasVideo) return false

        val videoCode = folder.name
        updateMetadata(videoCode)
        return true
    }

    /**
     * 升级缺少的元数据文件info.json
     * @param context context
     * @param videoCode 视频id
     * @param uri 视频目录
     * @return true 表示创建成功
     */
    fun updateMetadata(
        context: Context,
        videoCode: String,
        uri: Uri
    ): Boolean {
        //TODO 在做了在做了
        return true
    }

    /**
     * 检查当前设置的自定义目录权限
     * @param context context
     * @return true 表示创建成功
     */
    fun checkSafPermissions(context: Context): Boolean {
        val treeUri = Preferences.safDownloadPath?.toUri() ?: return false
        val docTree = DocumentFile.fromTreeUri(context, treeUri) ?: return false
        return try {
            val testFile = docTree.createFile("text/plain", ".test_permission")
            val result = testFile != null
            testFile?.delete()
            result
        } catch (e: Exception) {
            Log.w("HFileMigrator", "SAF 权限检查失败", e)
            false
        }
    }
    /**
     * 删除某视频的整个下载目录（同一视频的所有清晰度共用一个目录）。
     *
     * SAF 分支直接删目录，由文档提供商连内容一起删，不先列子项：系统的下载文档提供商列目录时
     * 可能返回无关的文档，照着列表逐项删除会钻进别的目录。
     *
     * @param context context
     * @param videoCode videoCode
     */
    fun deleteDownloadVideoFolder(context: Context, videoCode: String) {
        runCatching {
            if (Preferences.isUsePrivateStorage) {
                val folder = HFileManager.getDownloadVideoFolder(context, videoCode)
                val existed = folder.exists()
                logDelete(videoCode, storage = "私有", granted = true, existed, deleted = !existed || folder.deleteRecursively())
            } else {
                val videoDir = findDownloadVideoFolderSaf(context, videoCode)
                // 目录还在列表里就说明已授权；不在时才再查一次，用来区分"未授权"和"本来就没有"
                val granted = videoDir != null || getAppDownloadFolderSaf(context) != null
                logDelete(videoCode, storage = "SAF", granted, existed = videoDir != null, deleted = videoDir?.delete() ?: true)
            }
        }.onFailure { Log.w(TAG, "删除下载目录失败: videoCode=$videoCode", it) }
    }

    private fun logDelete(videoCode: String, storage: String, granted: Boolean, existed: Boolean, deleted: Boolean) {
        val level = if (deleted) Log.INFO else Log.WARN
        Log.println(
            level, TAG,
            "删除下载目录: videoCode=$videoCode, 存储=$storage, 目录已授权=$granted, 目录存在=$existed, 结果=${if (deleted) "成功" else "失败"}",
        )
    }

    /**
     * 新建下载文件后失败的清理：目标文件仍是 0 字节时删掉整个视频目录，已有内容的文件不动
     *
     * @param context context
     * @param videoCode videoCode
     * @param fileName 本次要写入的视频文件名
     * @param hint 本次创建或找到的视频文件 SAF URI，没有则为 null；有它时直接查文件大小，不依赖目录列表
     */
    fun cleanupFailedDownload(context: Context, videoCode: String, fileName: String, hint: Uri? = null) {
        runCatching {
            val private = Preferences.isUsePrivateStorage
            var targetSize: Long?
            val isEmptyTarget = when {
                private -> {
                    val target = File(HFileManager.getDownloadVideoFolder(context, videoCode), fileName)
                    targetSize = target.takeIf { it.isFile }?.length()
                    targetSize == 0L
                }

                hint != null -> {
                    targetSize = documentSize(context, hint)
                    targetSize == 0L
                }

                else -> {
                    val target = findDownloadVideoFolderSaf(context, videoCode)?.findFile(fileName)
                    targetSize = target?.takeIf { it.isFile }?.length()
                    targetSize == 0L
                }
            }
            Log.i(
                TAG,
                "下载失败清理: videoCode=$videoCode, 存储=${if (private) "私有" else "SAF"}, " +
                        "目标大小=${targetSize ?: "未知"}, 清理=$isEmptyTarget",
            )
            if (isEmptyTarget) deleteDownloadVideoFolder(context, videoCode)
        }.onFailure { Log.w(TAG, "清理失败的下载目录失败: videoCode=$videoCode", it) }
    }

    /** 文档大小（字节）；文档不存在、大小未知或查询失败时返回 null。 */
    private fun documentSize(context: Context, uri: Uri): Long? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_SIZE), null, null, null)
                ?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
        }.getOrNull()
    }

    /** 只查找不创建：/SAF根目录/[HANIME_DOWNLOAD_FOLDER]/[videoCode]/，不存在或不是目录时返回 null */
    private fun findDownloadVideoFolderSaf(context: Context, videoCode: String): DocumentFile? {
        val hanime = getAppDownloadFolderSaf(context)?.findFile(HANIME_DOWNLOAD_FOLDER) ?: return null
        return hanime.findFile(videoCode)?.takeIf { it.isDirectory }
    }
}
