package com.yenaly.han1meviewer.logic.network

import com.yenaly.han1meviewer.logic.exception.HUpdaterException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class GitHubErrorMapperTest {

    @Test
    fun `rate limit response becomes readable summary`() {
        val body = """
            {"message":"API rate limit exceeded for user ID 12345.","documentation_url":"https://docs.github.com/rest/overview/resources-in-the-rest-api#rate-limiting"}
        """.trimIndent()

        assertEquals(
            "API rate limit exceeded for user ID 12345.",
            parseGitHubErrorSummary(body),
        )
    }

    @Test
    fun `validation errors include resource field and code`() {
        val body = """
            {"message":"Validation Failed","errors":[{"resource":"Release","field":"tag_name","code":"already_exists"}]}
        """.trimIndent()

        assertEquals(
            "Validation Failed (Release.tag_name: already_exists)",
            parseGitHubErrorSummary(body),
        )
    }

    @Test
    fun `non json error page is not exposed as summary`() {
        assertNull(parseGitHubErrorSummary("<html><body>502 Bad Gateway</body></html>"))
    }

    @Test
    fun `long summary is truncated with ellipsis`() {
        val summary = parseGitHubErrorSummary("""{"message":"${"x".repeat(300)}"}""")!!

        assertEquals(200, summary.length)
        assertTrue(summary.endsWith("…"))
    }

    @Test
    fun `truncate helper appends ellipsis and respects limit`() {
        assertEquals("abc", "abc".truncateWithEllipsis(3))
        assertEquals("ab…", "abcdef".truncateWithEllipsis(3))
        assertEquals("…", "abc".truncateWithEllipsis(1))
    }

    @Test
    fun `exception keeps raw body for diagnostics but message stays readable`() {
        val rawBody = """
            {"message":"API rate limit exceeded for user ID 12345.","documentation_url":"https://docs.github.com/rest/overview/resources-in-the-rest-api#rate-limiting"}
        """.trimIndent()
        val response = Response.error<Any>(
            403,
            rawBody.toResponseBody("application/json".toMediaType()),
        )

        val error = runCatching {
            response.orThrowVersionCheck("GET releases/latest")
        }.exceptionOrNull() as HUpdaterException.VersionCheck

        assertEquals(HUpdaterException.VersionCheck.Reason.RATE_LIMITED, error.reason)
        assertTrue(error.message.orEmpty().contains("API rate limit exceeded"))
        assertFalse(error.message.orEmpty().contains("documentation_url"))
        assertEquals(rawBody, error.responseBody)
        assertEquals("API rate limit exceeded for user ID 12345.", error.responseMessage)
    }

    @Test
    fun `raw response body is truncated before being stored on exception`() {
        val rawBody = """{"message":"${"A".repeat(6000)}"}"""
        val response = Response.error<Any>(
            500,
            rawBody.toResponseBody("application/json".toMediaType()),
        )

        val error = runCatching {
            response.orThrowVersionCheck("GET releases/latest")
        }.exceptionOrNull() as HUpdaterException.VersionCheck

        val stored = error.responseBody.orEmpty()
        assertEquals(4096, stored.length)
        assertTrue(stored.endsWith("…"))
        assertFalse(stored.contains(rawBody))
    }
}
