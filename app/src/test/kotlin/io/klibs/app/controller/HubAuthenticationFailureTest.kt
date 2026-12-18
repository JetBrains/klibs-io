package io.klibs.app.controller

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.klibs.app.configuration.properties.UserAuthenticationProperties
import io.klibs.app.service.LoginCookieService
import io.klibs.app.service.ProfileCookieService
import io.klibs.app.service.SessionCookieService
import io.klibs.core.user.dto.CreatedSessionDTO
import io.klibs.core.user.dto.OAuthLoginAttemptDto
import io.klibs.core.user.entity.UserEntity
import io.klibs.core.user.model.ExternalUserIdentity
import io.klibs.core.user.model.OAuthState.Companion.SEPARATOR
import io.klibs.core.user.service.AuthenticationHashingService
import io.klibs.core.user.service.FrontendRedirectService
import io.klibs.core.user.service.OAuthLoginAttemptService
import io.klibs.core.user.service.OAuthLoginSettings
import io.klibs.core.user.service.PkceService
import io.klibs.core.user.service.UserProfileEncryptionService
import io.klibs.core.user.service.UserService
import io.klibs.core.user.service.UserSessionService
import io.klibs.integration.hub.dto.HubUserDTO
import io.klibs.integration.hub.enums.HubAuthenticationFailure
import io.klibs.integration.hub.exception.HubAuthenticationException
import io.klibs.integration.hub.service.HubAuthenticationService
import io.mockk.every
import io.mockk.mockk
import jakarta.servlet.http.Cookie
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.NullAndEmptySource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.HttpHeaders
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import javax.crypto.spec.SecretKeySpec
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HubAuthenticationFailureTest {
    private val settings = OAuthLoginSettings(Duration.ofMinutes(10), "https://frontend.example")
    private val properties = UserAuthenticationProperties(
        hmacSecret = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        profileEncryptionKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        trustedFrontendOrigin = settings.trustedFrontendOrigin,
        session = UserAuthenticationProperties.Session(
            idleTtl = Duration.ofDays(30),
            refreshInterval = Duration.ofDays(1),
            absoluteTtl = Duration.ofDays(180),
            cookieName = "test_session",
            cookieSecure = true,
        ),
    )
    private val hashingService = AuthenticationHashingService(ByteArray(32) { 7 })
    private val pkceService = PkceService()
    private val attemptService = OAuthLoginAttemptService(
        hashingService, pkceService, FrontendRedirectService(), settings,
        Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneOffset.UTC),
    )
    private val sessionCookieService = SessionCookieService(properties)
    private val cookieService = LoginCookieService(properties, settings, attemptService, sessionCookieService)
    private val profileCookieService = ProfileCookieService(
        properties, sessionCookieService, jacksonObjectMapper(),
        UserProfileEncryptionService(SecretKeySpec(ByteArray(32), "AES")),
    )
    private val hubAuthenticationService = mockk<HubAuthenticationService>()
    private val userService = mockk<UserService>()
    private val userSessionService = mockk<UserSessionService>()
    private val uut = MockMvcBuilders.standaloneSetup(
        HubAuthenticationController(
            hubAuthenticationService, attemptService, cookieService, pkceService, profileCookieService,
            userService, userSessionService, sessionCookieService,
        ),
    ).build()

    @Test
    fun `a cancellation without code redirects to the frontend and consumes the attempt`() {
        val attempt = attemptService.createLoginAttempt("/search")

        val response = callback(attempt, code = null, error = "access_denied")

        assertFailure(response, "https://frontend.example/search?signInError=cancelled", consumed = true)
    }

    @Test
    fun `other OAuth errors use a safe failure category`() {
        val response = callback(attemptService.createLoginAttempt("/"), error = "private-provider-details")

        assertFailure(response, "https://frontend.example/?signInError=failed", consumed = true)
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = [" "])
    fun `missing or blank code redirects to the frontend without creating a session`(code: String?) {
        val response = callback(attemptService.createLoginAttempt("/"), code = code)

        assertFailure(response, "https://frontend.example/?signInError=failed", consumed = true)
    }

    @ParameterizedTest
    @EnumSource(HubAuthenticationFailure::class)
    fun `Hub failures redirect without exposing provider details`(failure: HubAuthenticationFailure) {
        every { hubAuthenticationService.authenticate(any(), any()) } throws HubAuthenticationException(failure)

        val response = callback(attemptService.createLoginAttempt("/"))

        assertFailure(response, "https://frontend.example/?signInError=failed", consumed = true)
    }

    @Test
    fun `an expired signed state without a cookie permits only a failure redirect`() {
        val original = attemptService.createLoginAttempt("/search")
        val payload = "0$SEPARATOR${original.state.substringAfter(SEPARATOR).substringBeforeLast(SEPARATOR)}"
        val expired = OAuthLoginAttemptDto(
            "$payload$SEPARATOR${hashingService.signOAuthState(payload)}", original.codeVerifier,
        )

        val response = callback(expired, cookie = null)

        assertFailure(response, "https://frontend.example/search?signInError=expired", consumed = false)
    }

    @Test
    fun `a stale tab leaves the newer browser attempt usable`() {
        val first = attemptService.createLoginAttempt("/first")
        val second = attemptService.createLoginAttempt("/second")

        val response = callback(first, cookie = loginCookie(second))

        assertFailure(response, "https://frontend.example/first?signInError=expired", consumed = false)
        val user = UserEntity(externalUserIdHash = "user-hash")
        every { hubAuthenticationService.authenticate("authorization-code", second.codeVerifier) } returns HubUserDTO("hub-user", null)
        every { userService.findOrCreate(ExternalUserIdentity("hub-user")) } returns user
        every { userSessionService.createSession(user) } returns
            CreatedSessionDTO("new-session-token", Instant.now().plus(properties.session.idleTtl))
        val completed = callback(second)
        assertEquals(302, completed.status)
        assertEquals("https://frontend.example/second", completed.redirectedUrl)
        assertEquals("new-session-token", assertNotNull(completed.getCookie("test_session")).value)
    }

    @ParameterizedTest
    @ValueSource(strings = ["malformed", "1.two.three.four.five", ""])
    fun `an invalid state never supplies a redirect destination`(state: String) {
        val response = callback(OAuthLoginAttemptDto(state, "verifier"), cookie = null)

        assertEquals(400, response.status)
        assertNull(response.redirectedUrl)
        assertTrue(response.getHeaders(HttpHeaders.SET_COOKIE).isEmpty())
        assertTrue(assertNotNull(response.getHeader(HttpHeaders.CACHE_CONTROL)).contains("no-store"))
    }

    @Test
    fun `a failure replaces its query parameter and preserves encoded query values and fragments`() {
        val attempt = attemptService.createLoginAttempt("/search?q=C%2B%2B&signInError=cancelled#results")

        val response = callback(attempt, code = null)

        assertFailure(response, "https://frontend.example/search?q=C%2B%2B&signInError=failed#results", consumed = true)
    }

    private fun loginCookie(attempt: OAuthLoginAttemptDto): Cookie =
        cookieService.createLoginCookie(attempt).let { Cookie(it.name, it.value) }

    private fun callback(
        attempt: OAuthLoginAttemptDto,
        cookie: Cookie? = loginCookie(attempt),
        code: String? = "authorization-code",
        error: String? = null,
    ): MockHttpServletResponse = uut.get("/auth/hub/callback") {
        if (cookie != null) cookie(cookie)
        param("state", attempt.state)
        if (code != null) param("code", code)
        if (error != null) param("error", error)
    }.andReturn().response

    private fun assertFailure(response: MockHttpServletResponse, location: String, consumed: Boolean) {
        assertEquals(302, response.status)
        assertEquals(location, response.redirectedUrl)
        assertEquals("", response.contentAsString)
        assertTrue(assertNotNull(response.getHeader(HttpHeaders.CACHE_CONTROL)).contains("no-store"))
        assertNull(response.getCookie("test_session"))
        if (consumed) {
            assertEquals(0, assertNotNull(response.getCookie("test_session_login")).maxAge)
        } else {
            assertTrue(response.getHeaders(HttpHeaders.SET_COOKIE).isEmpty())
        }
    }
}
