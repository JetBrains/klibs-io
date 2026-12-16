package io.klibs.integration.github

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.impl.annotations.MockK
import io.mockk.junit5.MockKExtension
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.kohsuke.github.GitHub
import org.kohsuke.github.authorization.AuthorizationProvider
import java.time.Instant
import java.time.LocalDate

@ExtendWith(MockKExtension::class)
class GetStarHistoryTest {

    @MockK
    private lateinit var githubApi: GitHub

    @Test
    fun `maps weeks onto UTC days starting on Sunday`() {
        var requestedUrl: String? = null
        val integration = newIntegration(OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            requestedUrl = chain.request().url.toString()
            response(chain, 200, HISTORY_PAYLOAD)
        }).build())

        val weeks = integration.getStarHistory("JetBrains", "kotlin")!!

        assertEquals(
            "https://api.github.com/repos/JetBrains/kotlin/stargazers/history?per_page=30&page=1",
            requestedUrl,
        )
        assertEquals(2, weeks.size)
        assertEquals(Instant.ofEpochSecond(1797120000), weeks[0].weekStart)
        assertEquals(listOf(6, 4, 1, 0, 0, 0, 0), weeks[0].days)
        val days = weeks[0].dailyCounts()
        assertEquals(LocalDate.of(2026, 12, 13) to 6, days.first())
        assertEquals(LocalDate.of(2026, 12, 19) to 0, days.last())
    }

    @Test
    fun `returns null on 404`() {
        val integration = newIntegration(respondWith(404, """{"message":"Not Found"}"""))

        assertNull(integration.getStarHistory("gone", "repo"))
    }

    @ParameterizedTest
    @ValueSource(ints = [401, 403, 429, 500, 503])
    fun `a failure is never reported as zero stars`(status: Int) {
        val integration = newIntegration(respondWith(status, """{"message":"failure"}"""))

        val exception = assertThrows<GitHubApiException> { integration.getStarHistory("JetBrains", "kotlin") }

        assertEquals(status, exception.status)
    }

    @Test
    fun `an organization IP allow list falls back to an anonymous request`() {
        val integration = newIntegration(OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val blocked = chain.request().header("Authorization") == AUTHORIZATION
            if (blocked) response(chain, 403, IP_ALLOW_LIST_BODY) else response(chain, 200, HISTORY_PAYLOAD)
        }).build())

        assertEquals(2, integration.getStarHistory("pubnub", "kotlin")?.size)
    }

    private fun newIntegration(client: OkHttpClient): GitHubIntegration =
        GitHubIntegrationKohsukeLibrary(
            SimpleMeterRegistry(),
            githubApi,
            githubApi,
            client,
            AuthorizationProvider { AUTHORIZATION },
            jacksonObjectMapper(),
            "JetBrains/klibs-io",
        )

    private fun respondWith(code: Int, body: String) = OkHttpClient.Builder()
        .addInterceptor(Interceptor { chain -> response(chain, code, body) })
        .build()

    private fun response(chain: Interceptor.Chain, code: Int, body: String): Response =
        Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("message")
            .body(body.toResponseBody(contentType = "application/json".toMediaTypeOrNull()))
            .build()

    private companion object {
        private const val AUTHORIZATION = "Bearer test-token"

        private val HISTORY_PAYLOAD = """
            [
              {"week": 1797120000, "total": 11, "days": [6, 4, 1, 0, 0, 0, 0]},
              {"week": 1796515200, "total": 70, "days": [36, 6, 6, 4, 7, 6, 5]}
            ]
        """.trimIndent()

        private val IP_ALLOW_LIST_BODY = """
            {"message":"Although you appear to have the correct authorization credentials, the organization has an IP allow list enabled, and your IP address is not permitted to access this resource."}
        """.trimIndent()
    }
}
