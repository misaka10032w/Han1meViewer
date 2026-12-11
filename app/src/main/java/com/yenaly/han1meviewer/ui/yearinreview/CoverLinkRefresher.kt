package com.yenaly.han1meviewer.ui.yearinreview

import com.yenaly.han1meviewer.logic.DatabaseRepo
import com.yenaly.han1meviewer.logic.NetworkRepo
import com.yenaly.han1meviewer.logic.state.PageState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * 年度总结专用的封面续链器。
 *
 * 数据库里的封面地址带着短期签名令牌，过期后 CDN 返回 410。续链就是重新拉一次影片页换取新地址，
 * 并回写数据库，之后观看历史、配菜、下载等页面也随之受益。
 *
 * 调用方（年度总结 ViewModel）在封面加载失败且令牌确实已过期时调用 [refresh]；
 * 未过期时的失败是 CDN 边缘节点的瞬时拒绝，刷新拿回的仍是同一个令牌，不值得请求。
 *
 * 只在年度总结里调用：每张封面最多一次页面请求，按影片去重、限制并发；
 * 刚续成功的影片在 [RECENT_SUCCESS_TTL_MILLIS] 内不重复请求，刚失败的在 [RECENT_FAILURE_TTL_MILLIS] 内不再重试。
 */
/** 续链尝试的结果。[error] 非空表示真的请求失败；为空且 [url] 未变化则是命中了冷却。 */
data class CoverRefreshOutcome(val url: String, val error: String? = null)

/** 影片页请求的结果：成功带新地址，失败带可读原因。 */
sealed interface CoverFetchResult {
    data class Fresh(val coverUrl: String) : CoverFetchResult
    data class Failed(val reason: String) : CoverFetchResult
}

class CoverLinkRefresher(
    private val fetchCover: suspend (videoCode: String) -> CoverFetchResult = ::fetchFromSite,
    private val persistCoverUrl: suspend (videoCode: String, coverUrl: String) -> Unit = ::persistToDatabases,
) {
    private class Attempt(val outcome: CoverRefreshOutcome?, val at: Long)

    private val perCode = ConcurrentHashMap<String, Mutex>()
    private val recent = ConcurrentHashMap<String, Attempt>()
    private val gate = Semaphore(MAX_CONCURRENT_FETCHES)

    /**
     * 续链：拉影片页换取新地址并回写。失败（离线、被拦截、影片不存在等）时原样返回，不打断页面。
     *
     * @param nowMillis 当前时刻，由调用方传入便于测试
     */
    suspend fun refresh(videoCode: String, currentUrl: String, nowMillis: Long): CoverRefreshOutcome {
        recentAttempt(videoCode, nowMillis)?.let { return it.outcome ?: CoverRefreshOutcome(currentUrl) }
        val mutex = perCode.getOrPut(videoCode) { Mutex() }
        return mutex.withLock {
            recentAttempt(videoCode, nowMillis)?.let { return it.outcome ?: CoverRefreshOutcome(currentUrl) }
            val result = gate.withPermit {
                runCatching { fetchCover(videoCode) }
                    // 拉取过程本身抛异常（离线、超时等）同样归为失败，不向外抛
                    .getOrElse { CoverFetchResult.Failed("${it.javaClass.simpleName}: ${it.message}") }
            }
            val fresh = (result as? CoverFetchResult.Fresh)?.coverUrl?.takeIf { it.isNotBlank() }
            if (fresh != null) {
                persistCoverUrl(videoCode, fresh)
                CoverRefreshOutcome(fresh).also { recent[videoCode] = Attempt(it, nowMillis) }
            } else {
                // 冷却期内不再重试；原因交给调用方决定是否记录
                val reason = (result as? CoverFetchResult.Failed)?.reason ?: "empty cover url"
                CoverRefreshOutcome(currentUrl, reason).also { recent[videoCode] = Attempt(null, nowMillis) }
            }
        }
    }

    /** 最近的尝试结果：成功在 [RECENT_SUCCESS_TTL_MILLIS] 内直接复用；失败只用于冷却，不重复上报原因。 */
    private fun recentAttempt(videoCode: String, nowMillis: Long): Attempt? {
        val attempt = recent[videoCode] ?: return null
        if (attempt.outcome != null) return attempt
        val age = nowMillis - attempt.at
        return if (age in 0 until RECENT_FAILURE_TTL_MILLIS) attempt else null
    }

    companion object {
        private val RECENT_SUCCESS_TTL_MILLIS = 6.hours.inWholeMilliseconds
        private val RECENT_FAILURE_TTL_MILLIS = 1.minutes.inWholeMilliseconds
        private const val MAX_CONCURRENT_FETCHES = 3

        /** 从影片页取新的封面地址；拿到 Loading 以外的第一个状态就结束，失败时带上原因便于排查。 */
        private suspend fun fetchFromSite(videoCode: String): CoverFetchResult {
            val state = NetworkRepo.getHanimeVideo(videoCode).first { it !is PageState.Loading }
            return when (state) {
                is PageState.Success -> CoverFetchResult.Fresh(state.info.coverUrl)

                is PageState.Error -> CoverFetchResult.Failed(
                    "${state.throwable.javaClass.simpleName}: ${state.throwable.message}",
                )

                else -> CoverFetchResult.Failed("unexpected state ${state.javaClass.simpleName}")
            }
        }

        /** 续到的地址回写到三张表，观看历史、配菜与下载页随之受益。 */
        private suspend fun persistToDatabases(videoCode: String, coverUrl: String) {
            DatabaseRepo.WatchHistory.updateCoverUrl(videoCode, coverUrl)
            DatabaseRepo.CheckInRecord.updateSideDishCoverUrl(videoCode, coverUrl)
            DatabaseRepo.HanimeDownload.updateCoverUrl(videoCode, coverUrl)
        }
    }
}
