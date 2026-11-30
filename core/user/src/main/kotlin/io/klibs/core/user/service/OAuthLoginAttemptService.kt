package io.klibs.core.user.service

import io.klibs.core.user.dto.OAuthLoginAttemptDto
import io.klibs.core.user.dto.OAuthLoginCallbackDto
import io.klibs.integration.hub.configuration.properties.HubAuthenticationProperties.Companion.ENABLED_PROPERTY
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Service
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.util.Base64
import io.klibs.core.user.dto.OAuthLoginResult
import io.klibs.core.user.enums.OAuthLoginError
import io.klibs.core.user.model.OAuthState
import io.klibs.core.user.model.OAuthState.Companion.SEPARATOR

@Service
@ConditionalOnProperty(ENABLED_PROPERTY, havingValue = "true")
class OAuthLoginAttemptService(
    private val hashingService: AuthenticationHashingService,
    private val pkceService: PkceService,
    private val frontendRedirectService: FrontendRedirectService,
    private val settings: OAuthLoginSettings,
    private val clock: Clock = Clock.systemUTC(),
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    fun createLoginAttempt(returnTo: String?): OAuthLoginAttemptDto {
        val codeVerifier = pkceService.createVerifier()
        val expiresAt = clock.instant().plus(settings.attemptTtl).epochSecond
        val nonce = ByteArray(NONCE_SIZE_BYTES).also(secureRandom::nextBytes)
        val encodedReturnTo = encode(frontendRedirectService.sanitizeReturnTo(returnTo).toByteArray(Charsets.UTF_8))
        // The public challenge binds the cookie's secret verifier without exposing it in URL-visible state.
        val payload = OAuthState(
            expiresAt, encode(nonce), encodedReturnTo, pkceService.createChallenge(codeVerifier),
        ).encode()
        return OAuthLoginAttemptDto("$payload$SEPARATOR${hashingService.signOAuthState(payload)}", codeVerifier)
    }

    /** Establishes cookie ownership only; a matching but invalid/expired attempt still needs cookie cleanup. */
    fun matchesBrowserAttempt(state: String, attempt: OAuthLoginAttemptDto): Boolean =
        constantTimeEquals(state, attempt.state)

    fun validateLoginAttempt(state: String, attempt: OAuthLoginAttemptDto?): OAuthLoginResult? {
        val verifiedState = verifiedState(state) ?: return null
        val redirectUrl = settings.trustedFrontendOrigin + verifiedState.returnTo
        return when {
            attempt == null -> rejectAttempt("missing_login_attempt", redirectUrl, OAuthLoginError.EXPIRED)
            !matchesBrowserAttempt(state, attempt) ->
                rejectAttempt("unmatched_state", redirectUrl, OAuthLoginError.EXPIRED)
            verifiedState.expiresAt <= clock.instant().epochSecond ->
                rejectAttempt("expired_state", redirectUrl, OAuthLoginError.EXPIRED)
            !constantTimeEquals(verifiedState.codeChallenge, pkceService.createChallenge(attempt.codeVerifier)) ->
                rejectAttempt("verifier_mismatch", redirectUrl, OAuthLoginError.FAILED)
            else -> OAuthLoginResult.Success(attempt.codeVerifier, redirectUrl)
        }
    }

    private fun verifiedState(state: String): OAuthState? {
        val payload = state.substringBeforeLast(SEPARATOR, "")
        val signature = state.substringAfterLast(SEPARATOR, "")
        if (!constantTimeEquals(signature, hashingService.signOAuthState(payload))) return reject("invalid_signature")
        return OAuthState.fromString(payload) ?: reject("malformed_state")
    }

    private fun encode(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun constantTimeEquals(first: String, second: String): Boolean =
        MessageDigest.isEqual(first.toByteArray(Charsets.UTF_8), second.toByteArray(Charsets.UTF_8))

    private fun reject(category: String): Nothing? {
        log.warn("Rejected OAuth login attempt: {}", category)
        return null
    }

    private fun rejectAttempt(category: String, redirectUrl: String, error: OAuthLoginError): OAuthLoginResult.Failure {
        log.warn("Rejected OAuth login attempt: {}", category)
        return OAuthLoginResult.Failure(redirectUrl, error)
    }

    private companion object {
        val log = LoggerFactory.getLogger(OAuthLoginAttemptService::class.java)
        const val NONCE_SIZE_BYTES = 32
    }
}
