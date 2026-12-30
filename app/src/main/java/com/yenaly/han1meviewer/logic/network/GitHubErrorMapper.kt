package com.yenaly.han1meviewer.logic.network

import com.yenaly.han1meviewer.logic.exception.HUpdaterException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.ResponseBody
import retrofit2.Response

/**
 * GitHub 接口的响应 → 更新异常的映射层。
 *
 * 关键点：GitHub 的所有 REST 接口都通过 **状态码 + 响应体提示** 来表达失败：
 *
 * - `401` Bad credentials：Token 失效/未配置（限额、密钥失效都属于这一类）
 * - `403` 两种截然不同的含义：请求频率超限（响应体含 rate limit 字样）
 *   与权限不足（Actions 权限被关、仓库私有、Artifact 过期）
 * - `429` 二级频率限制
 *
 * 以前的代码用的是「直接返回实体类型」的 Retrofit 方法，非 2xx 会直接抛
 * `HttpException`，**读不到响应体与状态码**，所以无法区分这些情况。这里统一改成
 * `Response<T>` + [orThrowVersionCheck] / [orThrowDownload]，把信息完整地保留进异常里。
 *
 * @project Han1meViewer
 * @author Misaka10032w
 */

private val RateLimitHints = listOf(
    "rate limit",
    "secondary rate",
    "too many requests",
    "api rate limit exceeded",
)

/** 诊断信息里保留的响应体长度上限 */
private const val DETAIL_LIMIT = 300

/** 可读错误摘要的长度上限 */
private const val READABLE_ERROR_LIMIT = 200

/** 保存到异常上的原始响应体长度上限（仅用于日志 / Crashlytics 诊断） */
private const val RAW_RESPONSE_BODY_LIMIT = 4096

private val GitHubErrorJson = Json { isLenient = true }
private val WhitespaceRegex = Regex("\\s+")

/**
 * 按字符数截断文本并补上省略号，结果长度不超过 [maxLength]。
 */
internal fun String.truncateWithEllipsis(maxLength: Int): String {
    if (maxLength <= 0) return ""
    if (length <= maxLength) return this
    if (maxLength == 1) return "…"
    var end = maxLength - 1
    if (this[end - 1].isHighSurrogate() && this[end].isLowSurrogate()) {
        end -= 1
    }
    return substring(0, end).trimEnd() + "…"
}

/**
 * 把 GitHub 错误响应 JSON 压缩成可读的一行说明：
 * `{"message":"Validation Failed","errors":[{"resource":"Release","field":"tag_name","code":"already_exists"}]}`
 * → `Validation Failed (Release.tag_name: already_exists)`。
 *
 * 响应不是 JSON（例如代理 / Cloudflare 返回的 HTML 错误页）时返回 null，
 * 避免把整段 HTML 当成错误信息展示给用户。
 */
internal fun parseGitHubErrorSummary(body: String): String? {
    if (body.isBlank()) return null
    val obj = runCatching {
        GitHubErrorJson.parseToJsonElement(body) as? JsonObject
    }.getOrNull() ?: return null

    val message = obj.stringOrNull("message")
    val details = (obj["errors"] as? JsonArray)
        ?.mapNotNull(::formatErrorEntry)
        .orEmpty()
    val summary = when {
        message != null && details.isNotEmpty() -> "$message (${details.joinToString("; ")})"
        message != null -> message
        details.isNotEmpty() -> details.joinToString("; ")
        else -> return null
    }
    return summary.replace(WhitespaceRegex, " ").trim()
        .truncateWithEllipsis(READABLE_ERROR_LIMIT)
}

private fun JsonObject.stringOrNull(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

private fun formatErrorEntry(element: JsonElement): String? = when (element) {
    is JsonPrimitive -> element.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    is JsonObject -> element.stringOrNull("message") ?: run {
        val target = listOfNotNull(
            element.stringOrNull("resource"),
            element.stringOrNull("field"),
        ).joinToString(".")
        val code = element.stringOrNull("code")
        listOfNotNull(target.ifBlank { null }, code).joinToString(": ")
            .takeIf { it.isNotBlank() }
    }
    else -> null
}

/**
 * 把 Retrofit 响应转换为版本信息，失败时抛出带分类的[HUpdaterException.VersionCheck]。
 *
 * @param api 出错的接口地址，仅用于生成可读的诊断信息
 */
internal fun <T> Response<T>.orThrowVersionCheck(api: String): T {
    if (isSuccessful) {
        return body() ?: throw HUpdaterException.VersionCheck(
            message = "GitHub 接口 $api 返回了空响应体",
            reason = HUpdaterException.VersionCheck.Reason.SERVER,
        )
    }
    throw toVersionCheckException(api)
}

private fun Response<*>.toVersionCheckException(
    api: String,
): HUpdaterException.VersionCheck {
    val code = code()
    val body = errorBodyText()
    val summary = parseGitHubErrorSummary(body)
    val hints = "$body ${message()}".lowercase()
    val reason = when {
        code == 429 || hints.containsAny(RateLimitHints) -> {
            HUpdaterException.VersionCheck.Reason.RATE_LIMITED
        }

        code == 401 -> HUpdaterException.VersionCheck.Reason.BAD_CREDENTIALS

        // 403 有两种含义，靠响应体里的限额提示区分
        code == 403 -> HUpdaterException.VersionCheck.Reason.FORBIDDEN

        // Artifact 过期后会返回 410 Gone，工作流被清理时可能返回 404
        code == 404 || code == 410 -> HUpdaterException.VersionCheck.Reason.NO_RELEASE

        else -> HUpdaterException.VersionCheck.Reason.SERVER
    }
    return HUpdaterException.VersionCheck(
        message = diagnostic("GitHub 请求失败（$api）", code, summary),
        reason = reason,
        statusCode = code,
        responseMessage = summary,
        responseBody = body.takeIf { it.isNotBlank() }
            ?.truncateWithEllipsis(RAW_RESPONSE_BODY_LIMIT),
    )
}

/**
 * 下载专用的响应校验。
 *
 * 下载请求以前完全不检查[Response.isSuccessful]，于是 `403 insufficient_scope` 的
 * 错误 JSON 会被原样写进 `update.apk`，用户看到的是「安装失败」——真正的失败原因
 * 在第一步就被丢掉了。
 */
internal fun Response<ResponseBody>.orThrowDownload(api: String): ResponseBody {
    if (isSuccessful) {
        return body() ?: throw HUpdaterException.Download(
            message = "下载接口 $api 返回了空响应体",
            reason = HUpdaterException.Download.Reason.SERVER,
        )
    }
    throw toDownloadException(api)
}

private fun Response<*>.toDownloadException(api: String): HUpdaterException.Download {
    val code = code()
    val body = errorBodyText()
    val summary = parseGitHubErrorSummary(body)
    val hints = "$body ${message()}".lowercase()
    val reason = when {
        code == 429 || hints.containsAny(RateLimitHints) -> {
            HUpdaterException.Download.Reason.RATE_LIMITED
        }

        code == 401 -> HUpdaterException.Download.Reason.BAD_CREDENTIALS

        // Artifact 下载走 302 到对象存储，403 基本都是过期或权限被回收
        code == 403 || code == 404 || code == 410 -> {
            HUpdaterException.Download.Reason.ARTIFACT_EXPIRED
        }

        code >= 500 -> HUpdaterException.Download.Reason.SERVER

        else -> HUpdaterException.Download.Reason.CLIENT
    }
    return HUpdaterException.Download(
        message = diagnostic("更新包下载失败（$api）", code, summary),
        reason = reason,
        statusCode = code,
        responseMessage = summary,
        responseBody = body.takeIf { it.isNotBlank() }
            ?.truncateWithEllipsis(RAW_RESPONSE_BODY_LIMIT),
    )
}

/**
 * 读取错误响应体原始内容（用于判断 403 的真实含义与排查问题）。
 */
private fun Response<*>.errorBodyText(): String {
    return runCatching { errorBody()?.string() }.getOrNull().orEmpty()
}

private fun diagnostic(prefix: String, code: Int, summary: String?): String {
    return buildString {
        append("$prefix：HTTP $code")
        if (!summary.isNullOrBlank()) append("，${summary.truncateWithEllipsis(DETAIL_LIMIT)}")
    }
}

private fun String.containsAny(keywords: List<String>): Boolean {
    return keywords.any { it in this }
}
