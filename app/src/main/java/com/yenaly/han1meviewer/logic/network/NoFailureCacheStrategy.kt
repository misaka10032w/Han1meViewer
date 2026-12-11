package com.yenaly.han1meviewer.logic.network

import coil3.annotation.ExperimentalCoilApi
import coil3.network.CacheStrategy
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.request.Options

/**
 * 不缓存失败响应的 [CacheStrategy]。
 *
 * Coil 3.6 的默认策略按 RFC 语义把 301 / 404 / **410** 等状态码也写进磁盘缓存，之后加载时先命中缓存、
 * 直接抛 `HttpException`，不再发网络请求——封面因此会在一次 410（令牌过期或 CDN 抽风）之后一直失败：
 * 换了令牌、重装应用都没用，除非缓存目录被清掉。这里改为：
 * - [write]：只写 2xx（304 按 RFC 合并头后沿用磁盘上的正文），其余一律不落盘；
 * - [read]：磁盘上若已是失败响应，视为未命中，重新发网络请求（让已有的坏条目自愈）。
 */
@OptIn(ExperimentalCoilApi::class)
object NoFailureCacheStrategy : CacheStrategy {

    private const val HTTP_NOT_MODIFIED = 304

    override suspend fun read(
        cacheResponse: NetworkResponse,
        networkRequest: NetworkRequest,
        options: Options,
    ): CacheStrategy.ReadResult = if (isCachedHit(cacheResponse.code)) {
        CacheStrategy.ReadResult(cacheResponse)
    } else {
        CacheStrategy.ReadResult(networkRequest)
    }

    override suspend fun write(
        cacheResponse: NetworkResponse?,
        networkRequest: NetworkRequest,
        networkResponse: NetworkResponse,
        options: Options,
    ): CacheStrategy.WriteResult = when {
        networkResponse.code == HTTP_NOT_MODIFIED && cacheResponse != null ->
            CacheStrategy.WriteResult(mergeNotModified(cacheResponse, networkResponse))

        shouldPersist(networkResponse.code) -> CacheStrategy.WriteResult(networkResponse)

        else -> CacheStrategy.WriteResult.DISABLED
    }

    /** 磁盘上的响应只有在是 2xx 时才可直接使用；缓存的失败（410 等）一律视为未命中。 */
    internal fun isCachedHit(code: Int): Boolean = code in 200 until 300

    /** 只有 2xx 才写盘；304 单独处理（沿用磁盘正文、合并响应头）。 */
    internal fun shouldPersist(code: Int): Boolean = code in 200 until 300

    /** 304：正文沿用磁盘上的那份，响应头用网络响应覆盖更新。 */
    internal fun mergeNotModified(
        cacheResponse: NetworkResponse,
        networkResponse: NetworkResponse,
    ): NetworkResponse = networkResponse.copy(
        headers = cacheResponse.headers.newBuilder().apply {
            networkResponse.headers.asMap().forEach { [key, values] -> set(key, values) }
        }.build(),
        body = null,
    )
}
