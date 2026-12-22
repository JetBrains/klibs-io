package io.klibs.app.controller

import BaseUnitWithDbLayerTest
import io.klibs.app.service.ProfileCookieService
import io.klibs.core.user.model.ExternalUserIdentity
import io.klibs.core.user.service.UserService
import io.klibs.core.user.service.UserSessionService
import jakarta.servlet.http.Cookie
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource
import org.hamcrest.Matchers.containsString
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseCookie
import org.springframework.test.context.TestPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@TestPropertySource(
    properties = [
        "klibs.auth.hub.enabled=true",
        "klibs.auth.hmac-secret=$ENCODED_HMAC_SECRET",
        "klibs.auth.trusted-frontend-origin=$TRUSTED_ORIGIN",
        "klibs.auth.session.idle-ttl=30d",
        "klibs.auth.session.refresh-interval=1d",
        "klibs.auth.session.absolute-ttl=180d",
        "klibs.auth.session.cookie-name=$SESSION_COOKIE_NAME",
        "klibs.auth.session.cookie-secure=true",
    ]
)
class AuthenticationControllerTest : BaseUnitWithDbLayerTest() {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var userService: UserService

    @Autowired
    private lateinit var userSessionService: UserSessionService

    @Autowired
    private lateinit var profileCookieService: ProfileCookieService

    @Test
    fun `current-user rejects an anonymous request without caching it`() {
        mockMvc.get("/auth/current-user")
            .andExpect {
                status { isUnauthorized() }
                header { string(HttpHeaders.CACHE_CONTROL, containsString("no-store")) }
                header { doesNotExist(HttpHeaders.SET_COOKIE) }
                content { string("") }
            }
    }

    @Test
    fun `current-user returns the user id for a valid session`() {
        val user = userService.findOrCreate(IDENTITY)
        val session = userSessionService.createSession(user)

        mockMvc.get("/auth/current-user") {
            cookie(Cookie(SESSION_COOKIE_NAME, session.token))
            header(HttpHeaders.ORIGIN, TRUSTED_ORIGIN)
        }.andExpect {
            status { isOk() }
            header { string(HttpHeaders.CACHE_CONTROL, containsString("no-store")) }
            header { string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, TRUSTED_ORIGIN) }
            header { string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true") }
            header { doesNotExist(HttpHeaders.SET_COOKIE) }
            jsonPath("$.authenticated") { doesNotExist() }
            jsonPath("$.userId") { value(user.id.toString()) }
        }
    }

    @Test
    fun `current-user returns the encrypted display profile bound to the same user`() {
        val user = userService.findOrCreate(IDENTITY)
        val session = userSessionService.createSession(user)
        val profileCookie = profileCookie(
            profileCookieService.createProfileCookie(
                user.id, "Jane Doe 👩‍💻", "jane@example.com", "https://example.com/avatar",
            ),
        )

        mockMvc.get("/auth/current-user") {
            cookie(Cookie(SESSION_COOKIE_NAME, session.token), profileCookie)
        }.andExpect {
            status { isOk() }
            jsonPath("$.userId") { value(user.id.toString()) }
            jsonPath("$.displayName") { value("Jane Doe 👩‍💻") }
            jsonPath("$.email") { value("jane@example.com") }
            jsonPath("$.avatarUrl") { value("https://example.com/avatar") }
        }
    }

    @Test
    fun `current-user ignores an encrypted display profile bound to another user`() {
        val user = userService.findOrCreate(IDENTITY)
        val session = userSessionService.createSession(user)
        val otherUser = userService.findOrCreate(OTHER_IDENTITY)
        val otherProfileCookie = profileCookie(profileCookieService.createProfileCookie(otherUser.id, "Mallory"))

        mockMvc.get("/auth/current-user") {
            cookie(Cookie(SESSION_COOKIE_NAME, session.token), otherProfileCookie)
        }.andExpect {
            status { isOk() }
            jsonPath("$.displayName") { value(null) }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["v2:", "v2:not-base64!", "v2:AA", "v2:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"])
    fun `current-user ignores a malformed or forged encrypted profile cookie`(value: String) {
        val user = userService.findOrCreate(IDENTITY)
        val session = userSessionService.createSession(user)

        mockMvc.get("/auth/current-user") {
            cookie(Cookie(SESSION_COOKIE_NAME, session.token), Cookie(PROFILE_COOKIE_NAME, value))
        }.andExpect {
            status { isOk() }
            jsonPath("$.userId") { value(user.id.toString()) }
            jsonPath("$.displayName") { value(null) }
            jsonPath("$.email") { value(null) }
            jsonPath("$.avatarUrl") { value(null) }
        }
    }

    @Test
    fun `a long display name is shortened without splitting a character`() {
        val user = userService.findOrCreate(IDENTITY)
        val session = userSessionService.createSession(user)
        val profileCookie = profileCookie(profileCookieService.createProfileCookie(user.id, "😀".repeat(150)))

        mockMvc.get("/auth/current-user") {
            cookie(Cookie(SESSION_COOKIE_NAME, session.token), profileCookie)
        }.andExpect {
            status { isOk() }
            jsonPath("$.displayName") { value("😀".repeat(100)) }
        }
    }

    @Test
    fun `current-user ignores session tokens outside cookies`() {
        val user = userService.findOrCreate(IDENTITY)
        val session = userSessionService.createSession(user)

        mockMvc.get("/auth/current-user") {
            param(SESSION_COOKIE_NAME, session.token)
            header(HttpHeaders.AUTHORIZATION, "Bearer ${session.token}")
        }.andExpect {
            status { isUnauthorized() }
            content { string("") }
        }

        assertNotNull(userSessionService.authenticateAndRefreshSessionIfAlive(session.token))
    }

    @Test
    fun `current-user rejects an unknown session token and clears its cookie`() {
        mockMvc.get("/auth/current-user") {
            cookie(Cookie(SESSION_COOKIE_NAME, "unknown-session-token"))
        }.andExpect {
            status { isUnauthorized() }
            header { string(HttpHeaders.CACHE_CONTROL, containsString("no-store")) }
            header { string(HttpHeaders.SET_COOKIE, containsString("$SESSION_COOKIE_NAME=")) }
            header { string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")) }
            content { string("") }
        }
    }

    @Test
    fun `sign-out deletes only the current session and expires its cookie`() {
        val user = userService.findOrCreate(IDENTITY)
        val session = userSessionService.createSession(user)
        val sameUserSession = userSessionService.createSession(user)
        val otherUser = userService.findOrCreate(OTHER_IDENTITY)
        val otherUserSession = userSessionService.createSession(otherUser)

        val response = mockMvc.post("/auth/sign-out") {
            cookie(Cookie(SESSION_COOKIE_NAME, session.token))
            header(HttpHeaders.ORIGIN, TRUSTED_ORIGIN)
        }.andExpect {
            status { isNoContent() }
            header {
                string(HttpHeaders.LOCATION, HUB_LOGOUT_URL)
            }
            header { string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.LOCATION) }
            header { string(HttpHeaders.CACHE_CONTROL, containsString("no-store")) }
            header { exists(HttpHeaders.SET_COOKIE) }
        }.andReturn().response

        val profileDeletion = response.getHeaders(HttpHeaders.SET_COOKIE)
            .single { it.startsWith("$PROFILE_COOKIE_NAME=") }
        assertTrue(profileDeletion.contains("Max-Age=0"))
        val setCookie = response.getHeader(HttpHeaders.SET_COOKIE)
        assertNotNull(setCookie)
        assertTrue(setCookie.startsWith("$SESSION_COOKIE_NAME="))
        assertTrue(setCookie.contains("Max-Age=0"))
        assertTrue(setCookie.contains("Path=/"))
        assertTrue(setCookie.contains("Secure"))
        assertTrue(setCookie.contains("HttpOnly"))
        assertTrue(setCookie.contains("SameSite=Lax"))
        assertNull(userSessionService.authenticateAndRefreshSessionIfAlive(session.token))
        assertNotNull(userSessionService.authenticateAndRefreshSessionIfAlive(sameUserSession.token))
        assertNotNull(userSessionService.authenticateAndRefreshSessionIfAlive(otherUserSession.token))
    }

    @Test
    fun `sign-out cannot be triggered with a get request`() {
        val user = userService.findOrCreate(IDENTITY)
        val session = userSessionService.createSession(user)

        mockMvc.get("/auth/sign-out") {
            cookie(Cookie(SESSION_COOKIE_NAME, session.token))
            header(HttpHeaders.ORIGIN, TRUSTED_ORIGIN)
        }.andExpect {
            status { is4xxClientError() }
            header { doesNotExist(HttpHeaders.SET_COOKIE) }
        }

        assertNotNull(userSessionService.authenticateAndRefreshSessionIfAlive(session.token))
    }

    @Test
    fun `sign-out with an untrusted origin leaves the session active`() {
        val user = userService.findOrCreate(IDENTITY)
        val session = userSessionService.createSession(user)

        mockMvc.post("/auth/sign-out") {
            cookie(Cookie(SESSION_COOKIE_NAME, session.token))
            header(HttpHeaders.ORIGIN, "https://attacker.example")
        }.andExpect {
            status { isForbidden() }
            header { doesNotExist(HttpHeaders.LOCATION) }
            header { doesNotExist(HttpHeaders.SET_COOKIE) }
        }

        assertNotNull(userSessionService.authenticateAndRefreshSessionIfAlive(session.token))
    }

    @Test
    fun `sign-out with a session cookie and missing origin leaves the session active`() {
        val user = userService.findOrCreate(IDENTITY)
        val session = userSessionService.createSession(user)

        mockMvc.post("/auth/sign-out") {
            cookie(Cookie(SESSION_COOKIE_NAME, session.token))
        }.andExpect {
            status { isForbidden() }
            header { string(HttpHeaders.CACHE_CONTROL, containsString("no-store")) }
            header { doesNotExist(HttpHeaders.SET_COOKIE) }
        }

        assertNotNull(userSessionService.authenticateAndRefreshSessionIfAlive(session.token))
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = [TRUSTED_ORIGIN])
    fun `sign-out without a cookie does nothing and succeeds`(origin: String?) {
        mockMvc.post("/auth/sign-out") {
            if (origin != null) {
                header(HttpHeaders.ORIGIN, origin)
            }
        }.andExpect {
            status { isNoContent() }
            header {
                string(HttpHeaders.LOCATION, HUB_LOGOUT_URL)
            }
            header { string(HttpHeaders.CACHE_CONTROL, containsString("no-store")) }
            header { doesNotExist(HttpHeaders.SET_COOKIE) }
        }
    }

    @Test
    fun `sign-out is idempotent for a stale session cookie from the trusted origin`() {
        mockMvc.post("/auth/sign-out") {
            cookie(Cookie(SESSION_COOKIE_NAME, "stale-session-token"))
            header(HttpHeaders.ORIGIN, TRUSTED_ORIGIN)
        }.andExpect {
            status { isNoContent() }
            header { string(HttpHeaders.CACHE_CONTROL, containsString("no-store")) }
            header { exists(HttpHeaders.SET_COOKIE) }
        }
    }

    @Test
    fun `unknown auth endpoint is unauthorized without creating an HTTP session`() {
        val result = mockMvc.get("/auth/unknown")
            .andExpect {
                status { isUnauthorized() }
            }
            .andReturn()

        assertNull(result.request.getSession(false))
    }

    private fun profileCookie(cookie: ResponseCookie) = Cookie(cookie.name, cookie.value)

    private companion object {
        const val HUB_LOGOUT_URL = "https://hub.example/hub/api/rest/oauth2/logout?client_id=test-klibs-client" +
            "&post_logout_redirect_uri=https%3A%2F%2Fapi.example%2Fauth%2Fhub%2Fsign-in"
        val IDENTITY = ExternalUserIdentity("hub-user-42")
        val OTHER_IDENTITY = ExternalUserIdentity("another-hub-user")
    }
}

private const val TRUSTED_ORIGIN = "https://frontend.example"
private const val SESSION_COOKIE_NAME = "test_session"
private const val PROFILE_COOKIE_NAME = "${SESSION_COOKIE_NAME}_profile"
private const val ENCODED_HMAC_SECRET = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
