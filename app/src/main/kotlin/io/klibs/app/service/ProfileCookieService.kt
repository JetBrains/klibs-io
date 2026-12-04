package io.klibs.app.service

import io.klibs.app.configuration.properties.UserAuthenticationProperties
import io.klibs.core.user.model.OAuthState.Companion.SEPARATOR
import io.klibs.core.user.service.AuthenticationHashingService
import io.klibs.integration.hub.configuration.properties.HubAuthenticationProperties.Companion.ENABLED_PROPERTY
import jakarta.servlet.http.HttpServletRequest
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.ResponseCookie
import org.springframework.stereotype.Component
import java.security.MessageDigest
import java.time.Duration
import java.util.Base64
import java.util.UUID

/**
 * Keeps the Hub display name in a signed cookie instead of the DB, so a DB leak can't identify a Hub user.
 * The signature binds the name to one local user id; the cookie is ignored next to any other user's session.
 */
@Component
@ConditionalOnProperty(ENABLED_PROPERTY, havingValue = "true")
class ProfileCookieService(
    userAuthenticationProperties: UserAuthenticationProperties,
    private val hashingService: AuthenticationHashingService,
    private val sessionCookieService: SessionCookieService,
) {
    // Inherit the validated __Host- prefix and Secure policy, like the login cookie.
    private val cookieName = "${userAuthenticationProperties.session.cookieName}_profile"

    // A session can't outlive its absolute TTL, so the profile cookie never expires before the session does.
    private val maxAge = userAuthenticationProperties.session.absoluteTtl

    /** Returns a deletion cookie when there is no name, so a previous user's name doesn't stay in the browser. */
    fun createProfileCookie(userId: UUID, displayName: String?): ResponseCookie {
        val name = displayName?.let(::truncate)?.takeIf { it.isNotBlank() }
            ?: return createProfileCookieForDeletion()
        val payload = ENCODER.encodeToString(name.toByteArray(Charsets.UTF_8))
        val value = "$payload$SEPARATOR${hashingService.signUserProfile(userId, payload)}"
        return sessionCookieService.createAuthenticationCookie(cookieName, value, maxAge)
    }

    fun createProfileCookieForDeletion(): ResponseCookie =
        sessionCookieService.createAuthenticationCookie(cookieName, "", Duration.ZERO)

    fun readDisplayName(request: HttpServletRequest, userId: UUID): String? {
        val value = request.cookies?.singleOrNull { it.name == cookieName }?.value ?: return null
        val separator = value.lastIndexOf(SEPARATOR)
        if (separator <= 0 || separator == value.lastIndex) return null
        val payload = value.substring(0, separator)
        val signature = value.substring(separator + 1)
        if (!constantTimeEquals(signature, hashingService.signUserProfile(userId, payload))) return null
        return try {
            String(DECODER.decode(payload), Charsets.UTF_8)
        } catch (exception: IllegalArgumentException) {
            null
        }
    }

    // Caps the cookie size; counts code points so a surrogate pair is never split.
    private fun truncate(name: String): String {
        val trimmed = name.trim()
        if (trimmed.codePointCount(0, trimmed.length) <= MAX_DISPLAY_NAME_CODE_POINTS) return trimmed
        return trimmed.substring(0, trimmed.offsetByCodePoints(0, MAX_DISPLAY_NAME_CODE_POINTS))
    }

    private fun constantTimeEquals(first: String, second: String): Boolean =
        MessageDigest.isEqual(first.toByteArray(Charsets.UTF_8), second.toByteArray(Charsets.UTF_8))

    private companion object {
        const val MAX_DISPLAY_NAME_CODE_POINTS = 100
        val ENCODER: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()
        val DECODER: Base64.Decoder = Base64.getUrlDecoder()
    }
}
