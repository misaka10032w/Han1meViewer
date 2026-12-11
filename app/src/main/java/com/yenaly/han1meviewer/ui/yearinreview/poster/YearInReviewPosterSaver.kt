package com.yenaly.han1meviewer.ui.yearinreview.poster

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import coil3.BitmapImage
import coil3.request.ErrorResult
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.yenaly.han1meviewer.ui.yearinreview.model.CoverRef
import com.yenaly.han1meviewer.util.net.CoverUrls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 海报的保存与分享。 */
object YearInReviewPosterSaver {

    private const val FILE_PREFIX = "HANi-YearInReview"
    private const val GALLERY_DIR = "Pictures/HANi"

    private fun fileName(year: Int) = "$FILE_PREFIX-$year.png"

    /**
     * 保存到系统相册的 Pictures/HANi。
     * API 28 及以下需要调用方先取得 WRITE_EXTERNAL_STORAGE。
     */
    suspend fun saveToGallery(context: Context, bitmap: Bitmap, year: Int): Boolean =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName(year))
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, GALLERY_DIR)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext false
            val written = runCatching {
                resolver.openOutputStream(uri)?.use { stream ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                } ?: false
            }.getOrDefault(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                    null,
                    null,
                )
            }
            if (!written) resolver.delete(uri, null, null)
            written
        }

    /** 写入应用缓存目录，返回可经 FileProvider 分享的 content:// 地址。 */
    suspend fun writeToCache(context: Context, bitmap: Bitmap, year: Int): Uri? =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "year_review").apply { mkdirs() }
            val file = File(dir, fileName(year))
            val written = runCatching {
                file.outputStream().use { stream -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream) }
            }.isSuccess
            if (!written) return@withContext null
            runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileProvider", file)
            }.getOrNull()
        }

    fun shareIntent(uri: Uri, title: String): Intent = Intent.createChooser(
        Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        },
        title,
    )
}

/**
 * 预加载海报用的封面位图（最多 6 张）。
 * 用软件位图，这样能被GraphicsLayer 记录并在导出时读回。
 */
@Composable
fun rememberPosterCovers(
    covers: List<CoverRef>,
    onCoverFailed: ((String) -> Unit)? = null,
): State<List<ImageBitmap>> {
    val context = LocalContext.current
    val imageLoader = context.imageLoader
    return produceState(initialValue = emptyList(), covers, onCoverFailed) {
        value = covers.take(6).mapNotNull { ref ->
            if (ref.coverUrl.isBlank()) return@mapNotNull null
            // 与 RetryableImage 共用稳定缓存键：别处加载过的封面这里直接命中磁盘缓存
            val cacheKey = CoverUrls.stableCacheKey(ref.coverUrl)
            val result = runCatching {
                val request = ImageRequest.Builder(context)
                    .data(ref.coverUrl)
                    .size(480, 270)
                    .allowHardware(false)
                    .apply {
                        if (cacheKey != null) {
                            memoryCacheKey(cacheKey)
                            diskCacheKey(cacheKey)
                        }
                    }
                    .build()
                imageLoader.execute(request)
            }.getOrNull()
            if (result is ErrorResult) onCoverFailed?.invoke(ref.videoCode)
            (result?.image as? BitmapImage)?.bitmap?.asImageBitmap()
        }
    }
}
