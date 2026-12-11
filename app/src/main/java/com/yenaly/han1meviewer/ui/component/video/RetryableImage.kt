package com.yenaly.han1meviewer.ui.component.video

import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.yenaly.han1meviewer.util.net.CoverUrls

private const val TAG = "CoilError"

@Composable
fun RetryableImage(
    model: Any,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    retryLimit: Int = 1,
    placeholder: Painter,
    error: Painter,
    contentScale: ContentScale? = ContentScale.Fit,
    // 重试耗尽仍失败时回调一次（例如 CDN 返回 410），供调用方做续链等兜底
    onLoadFailed: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    // 以 model 为 key：条目换了图片时重试次数归零，请求随之换成新地址
    var retryCount by remember(model) { mutableIntStateOf(0) }
    val data = if (retryCount == 0) model else model.withRetryParam(retryCount)
    // 签名封面的缓存键只取路径：令牌刷新后仍能命中之前加载过的图，链接过期也不会直接 410
    val cacheKey = CoverUrls.stableCacheKey(model.asUrlString())

    AsyncImage(
        model = ImageRequest.Builder(context)
            .data(data)
            .apply {
                if (cacheKey != null) {
                    memoryCacheKey(cacheKey)
                    diskCacheKey(cacheKey)
                }
            }
            .crossfade(true)
            .listener(
                onError = { request, result ->
                    val url = request.data.asUrlString().orEmpty()
                    val host = runCatching { java.net.URI(url).host }.getOrNull()
                    Log.e(TAG, "Image load failed: $host …${url.takeLast(30)}", result.throwable)
                }
            ).build(),
        contentDescription = contentDescription,
        placeholder = placeholder,
        error = error,
        modifier = modifier,
        onError = {
            // 空地址重试也必然失败，直接显示错误占位图
            val retryable = model !is String || model.isNotBlank()
            if (retryable && retryCount < retryLimit) {
                retryCount++
                Log.w(TAG, "图片加载失败，第 $retryCount 次重试")
            } else if (retryable) {
                onLoadFailed?.invoke()
            }
        },
        contentScale = contentScale ?: ContentScale.Fit
    )
}

private fun Any.asUrlString(): String? = when (this) {
    is String -> this
    is Uri -> toString()
    else -> null
}

/** 给图片地址追加重试参数，绕开可能已损坏的缓存；无法处理的类型原样返回。 */
internal fun Any.withRetryParam(retryCount: Int): Any = when (this) {
    is String -> when {
        endsWith("?") || endsWith("&") -> "${this}retry=$retryCount"
        contains('?') -> "$this&retry=$retryCount"
        else -> "${this}?retry=$retryCount"
    }

    is Uri -> buildUpon().appendQueryParameter("retry", retryCount.toString()).build()

    else -> this
}
