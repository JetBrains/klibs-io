package io.klibs.app.service

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.ObjectMapper
import io.klibs.app.configuration.properties.UserAuthenticationProperties
import io.klibs.core.user.dto.UserProfileDTO
import io.klibs.core.user.service.UserProfileEncryptionService
import io.klibs.integration.hub.configuration.properties.HubAuthenticationProperties.Companion.ENABLED_PROPERTY
import jakarta.servlet.http.HttpServletRequest
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.ResponseCookie
import org.springframework.stereotype.Component
import java.net.URI
import java.time.Duration
import java.util.Base64
import java.util.UUID

/**
 * Keeps display details in an encrypted cookie instead of the DB.
 * Authenticated encryption binds the profile to one local user.
 */
@Component
@ConditionalOnProperty(ENABLED_PROPERTY, havingValue = "true")
class ProfileCookieService(
    userAuthenticationProperties: UserAuthenticationProperties,
    private val sessionCookieService: SessionCookieService,
    private val objectMapper: ObjectMapper,
    private val encryptionService: UserProfileEncryptionService,
) {
    // Inherit the validated __Host- prefix and Secure policy, like the login cookie.
    private val cookieName = "${userAuthenticationProperties.session.cookieName}_profile"

    // A session can't outlive its absolute TTL, so the profile cookie never expires before the session does.
    private val maxAge = userAuthenticationProperties.session.absoluteTtl

    fun createProfileCookie(
        userId: UUID,
        displayName: String?,
        email: String? = null,
        avatarUrl: String? = null,
    ): ResponseCookie {
        val profile = UserProfileDTO(
            displayName = displayName?.let(::truncate)?.takeIf { it.isNotBlank() },
            email = email?.trim()?.takeIf { it.isNotBlank() && it.toByteArray(Charsets.UTF_8).size <= MAX_EMAIL_BYTES },
            avatarUrl = avatarUrl?.takeIf(::isValidAvatarUrl),
        )
        if (profile == UserProfileDTO()) return createProfileCookieForDeletion()
        val cookie = createEncryptedProfileCookie(userId, profile)
        // Unicode and JSON escaping can exceed the cookie budget even when every field fits its own limit.
        return cookie.takeIf { it.toString().toByteArray(Charsets.UTF_8).size <= MAX_COOKIE_BYTES }
            ?: createEncryptedProfileCookie(userId, profile.copy(avatarUrl = null))
    }

    private fun createEncryptedProfileCookie(userId: UUID, profile: UserProfileDTO): ResponseCookie {
        val encrypted = encryptionService.encrypt(userId, objectMapper.writeValueAsBytes(profile))
        val value = ENCRYPTED_PREFIX + ENCODER.encodeToString(encrypted)
        return sessionCookieService.createAuthenticationCookie(cookieName, value, maxAge)
    }

    fun createProfileCookieForDeletion(): ResponseCookie =
        sessionCookieService.createAuthenticationCookie(cookieName, "", Duration.ZERO)

    fun readProfile(request: HttpServletRequest, userId: UUID): UserProfileDTO? {
        val value = request.cookies?.singleOrNull { it.name == cookieName }?.value ?: return null
        if (!value.startsWith(ENCRYPTED_PREFIX)) return null
        return try {
            val encrypted = DECODER.decode(value.removePrefix(ENCRYPTED_PREFIX))
            val json = encryptionService.decrypt(userId, encrypted) ?: return null
            objectMapper.readValue(json, UserProfileDTO::class.java)
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: JsonProcessingException) {
            null
        }
    }

    private fun isValidAvatarUrl(url: String): Boolean {
        if (url.length > MAX_AVATAR_URL_LENGTH) return false
        return try {
            val uri = URI(url)
            uri.scheme in AVATAR_SCHEMES && uri.host != null && uri.userInfo == null
        } catch (exception: java.net.URISyntaxException) {
            false
        }
    }

    // Caps the cookie size; counts code points so a surrogate pair is never split.
    private fun truncate(name: String): String {
        val trimmed = name.trim()
        val length = trimmed.codePointCount(0, trimmed.length).coerceAtMost(MAX_DISPLAY_NAME_CODE_POINTS)
        return trimmed.substring(0, trimmed.offsetByCodePoints(0, length))
    }

    private companion object {
        const val MAX_DISPLAY_NAME_CODE_POINTS = 100
        // Keep the entire encoded profile below the browser's cookie size limit.
        const val MAX_EMAIL_BYTES = 320
        const val MAX_AVATAR_URL_LENGTH = 1024
        const val MAX_COOKIE_BYTES = 4096
        const val ENCRYPTED_PREFIX = "v2:"
        val AVATAR_SCHEMES = setOf("https", "http")
        val ENCODER: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()
        val DECODER: Base64.Decoder = Base64.getUrlDecoder()
    }
}
