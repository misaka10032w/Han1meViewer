package com.yenaly.han1meviewer.util.net

/**
 * 封面链接的签名与过期处理。
 *
 * 媒体 CDN 的缩略图地址形如
 * `https://vdownload.hembed.com/image/thumbnail/<code>h.jpg?secure=<token>,<expiry>`：
 * 路径部分稳定，`secure` 是短期令牌（实测有效期约 2～4 周），过期后 CDN 返回 410。
 * 数据库里存下的地址因此会在一段时间后失效。
 *
 * 两条对策都基于这个结构：
 * - [stableCacheKey]：去掉 query 的路径作为 Coil 缓存键，封面加载成功过一次就不再依赖链接；
 * - [isExpired]：过期时刻明写在地址里，只有真过期才值得去影片页换新地址——
 *   未过期时的 410 是 CDN 边缘节点的瞬时拒绝，站点此时返回的还是同一个令牌，换了也没用。
 */
object CoverUrls {
    private const val SECURE_PARAM = "secure="

    /**
     * 稳定缓存键：带签名令牌的地址返回去掉 query 的路径；其它地址返回 null（沿用 Coil 默认键，
     * 避免把依赖 query 做尺寸裁剪的普通图片混在一起）。
     */
    fun stableCacheKey(url: String?): String? {
        if (url.isNullOrBlank() || !url.contains(SECURE_PARAM)) return null
        return url.substringBefore('?')
    }

    /** 令牌是否已过期；地址里没有可解析的过期时间时视为未过期。 */
    fun isExpired(url: String?, nowMillis: Long): Boolean {
        val expirySeconds = expirySeconds(url) ?: return false
        return expirySeconds * 1000L <= nowMillis
    }

    /** 令牌过期时刻（秒）；地址里没有可解析的过期时间时为 null。 */
    private fun expirySeconds(url: String?): Long? {
        if (url.isNullOrBlank()) return null
        val secureIndex = url.indexOf(SECURE_PARAM)
        if (secureIndex < 0) return null
        // 形如 secure=<token>,<expiry>，后面可能还跟着 &retry=1 之类的参数
        val value = url.substring(secureIndex + SECURE_PARAM.length).substringBefore('&')
        return value.substringAfterLast(',', "").toLongOrNull()?.takeIf { it > 0 }
    }
}
