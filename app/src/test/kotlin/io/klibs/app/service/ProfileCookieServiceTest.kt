package io.klibs.app.service

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.klibs.app.configuration.properties.UserAuthenticationProperties
import io.klibs.core.user.dto.UserProfileDTO
import io.klibs.core.user.service.UserProfileEncryptionService
import jakarta.servlet.http.Cookie
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.mock.web.MockHttpServletRequest
import java.time.Duration
import java.util.Base64
import java.util.UUID
import javax.crypto.spec.SecretKeySpec
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfileCookieServiceTest {
    private val properties = UserAuthenticationProperties(
        hmacSecret = Base64.getEncoder().encodeToString(ByteArray(32)),
        profileEncryptionKey = Base64.getEncoder().encodeToString(ByteArray(32) { 11 }),
        trustedFrontendOrigin = "https://klibs.example",
        session = UserAuthenticationProperties.Session(
            idleTtl = Duration.ofDays(30),
            refreshInterval = Duration.ofDays(1),
            absoluteTtl = Duration.ofDays(180),
            cookieName = "__Host-test_session",
            cookieSecure = true,
        ),
    )
    private val uut = service()
    private val userId = UUID.fromString("11111111-1111-1111-1111-111111111111")

    @Test
    fun `round trips an encrypted display profile in a secure cookie bound to the local user`() {
        val cookie = uut.createProfileCookie(userId, "Jane Doe 👩‍💻", "jane@example.com", "https://example.com/avatar")

        assertEquals(
            UserProfileDTO("Jane Doe 👩‍💻", "jane@example.com", "https://example.com/avatar"),
            uut.readProfile(request(cookie.value), userId),
        )
        assertTrue(cookie.isHttpOnly)
        assertTrue(cookie.isSecure)
        assertEquals("Lax", cookie.sameSite)
        assertEquals("/", cookie.path)
        assertTrue(cookie.value.startsWith("v2:"))
        val encoded = Base64.getUrlDecoder().decode(cookie.value.removePrefix("v2:")).toString(Charsets.UTF_8)
        assertFalse(encoded.contains("Jane Doe"))
        assertFalse(encoded.contains("jane@example.com"))
        assertFalse(encoded.contains("https://example.com/avatar"))
    }

    @Test
    fun `ignores the profile next to a different user's session`() {
        val cookie = uut.createProfileCookie(userId, "Jane Doe", "jane@example.com")

        assertNull(uut.readProfile(request(cookie.value), UUID.randomUUID()))
    }

    @Test
    fun `rejects a tampered profile cookie`() {
        val cookie = uut.createProfileCookie(userId, "Jane Doe")
        val encrypted = Base64.getUrlDecoder().decode(cookie.value.removePrefix("v2:"))
        encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 1).toByte()
        val tampered = "v2:" + Base64.getUrlEncoder().withoutPadding().encodeToString(encrypted)

        assertNull(uut.readProfile(request(tampered), userId))
    }

    @ParameterizedTest
    @ValueSource(strings = ["v2:", "v2:AA", "v2:not-base64!"])
    fun `ignores a malformed encrypted profile cookie`(value: String) {
        assertNull(uut.readProfile(request(value), userId))
    }

    @Test
    fun `cannot read an encrypted profile with another encryption key`() {
        val cookie = uut.createProfileCookie(userId, "Jane Doe")

        assertNull(service(ByteArray(32) { 12 }).readProfile(request(cookie.value), userId))
    }

    @Test
    fun `issues different valid ciphertexts for the same profile`() {
        val first = uut.createProfileCookie(userId, "Jane Doe")
        val second = uut.createProfileCookie(userId, "Jane Doe")

        assertNotEquals(first.value, second.value)
        assertEquals(UserProfileDTO(displayName = "Jane Doe"), uut.readProfile(request(first.value), userId))
        assertEquals(UserProfileDTO(displayName = "Jane Doe"), uut.readProfile(request(second.value), userId))
    }

    @Test
    fun `rejects duplicate profile cookies`() {
        val cookie = uut.createProfileCookie(userId, "Jane Doe")
        val request = request(cookie.value)
        request.setCookies(Cookie(cookie.name, cookie.value), Cookie(cookie.name, cookie.value))

        assertNull(uut.readProfile(request, userId))
    }

    @Test
    fun `deletes a previous profile when Hub supplies no display data`() {
        val cookie = uut.createProfileCookie(userId, null)

        assertEquals(Duration.ZERO, cookie.maxAge)
        assertEquals("", cookie.value)
    }

    @Test
    fun `rejects unsupported avatar schemes without losing the name`() {
        val cookie = uut.createProfileCookie(userId, "Jane Doe", avatarUrl = "data:image/svg+xml,test")

        assertEquals(UserProfileDTO(displayName = "Jane Doe"), uut.readProfile(request(cookie.value), userId))
    }

    @Test
    fun `bounds the encoded cookie while preserving complete unicode characters`() {
        val cookie = uut.createProfileCookie(
            userId, "😀".repeat(150), "a".repeat(321), "https://example.com/" + "a".repeat(1024),
        )

        val profile = assertNotNull(uut.readProfile(request(cookie.value), userId))
        assertEquals("😀".repeat(100), profile.displayName)
        assertNull(profile.email)
        assertNull(profile.avatarUrl)
        assertTrue(cookie.toString().toByteArray().size < 4096)
    }

    @Test
    fun `omits the avatar when individually valid unicode fields exceed the full cookie budget`() {
        val name = "界".repeat(100)
        val email = "a".repeat(308) + "@example.com"
        val avatarUrl = "https://example.com/" + "界".repeat(950)

        val cookie = uut.createProfileCookie(userId, name, email, avatarUrl)

        val profile = assertNotNull(uut.readProfile(request(cookie.value), userId))
        assertEquals(name, profile.displayName)
        assertEquals(email, profile.email)
        assertNull(profile.avatarUrl)
        assertTrue(cookie.toString().toByteArray(Charsets.UTF_8).size <= 4096)
    }

    private fun request(value: String) = MockHttpServletRequest().apply {
        setCookies(Cookie("__Host-test_session_profile", value))
    }

    private fun service(
        key: ByteArray = Base64.getDecoder().decode(properties.profileEncryptionKey),
    ) = ProfileCookieService(
        properties, SessionCookieService(properties), jacksonObjectMapper(),
        UserProfileEncryptionService(SecretKeySpec(key, "AES")),
    )
}
