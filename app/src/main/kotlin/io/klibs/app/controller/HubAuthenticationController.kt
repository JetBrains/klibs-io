package io.klibs.app.controller

import io.klibs.app.configuration.HUB_CALLBACK_PATH
import io.klibs.app.configuration.HUB_SIGN_IN_PATH
import io.klibs.app.service.LoginCookieService
import io.klibs.app.service.ProfileCookieService
import io.klibs.app.service.SessionCookieService
import io.klibs.core.user.dto.CreatedSessionDTO
import io.klibs.core.user.dto.OAuthLoginResult
import io.klibs.core.user.enums.OAuthLoginError
import io.klibs.core.user.model.ExternalUserIdentity
import io.klibs.core.user.service.OAuthLoginAttemptService
import io.klibs.core.user.service.PkceService
import io.klibs.core.user.service.UserService
import io.klibs.core.user.service.UserSessionService
import io.klibs.integration.hub.configuration.properties.HubAuthenticationProperties.Companion.ENABLED_PROPERTY
import io.klibs.integration.hub.exception.HubAuthenticationException
import io.klibs.integration.hub.service.HubAuthenticationService
import io.micrometer.core.annotation.Timed
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.util.UriComponentsBuilder
import java.net.URI
import java.time.Duration
import java.time.Instant

@RestController
@ConditionalOnProperty(ENABLED_PROPERTY, havingValue = "true")
class HubAuthenticationController(
    private val hubAuthenticationService: HubAuthenticationService,
    private val loginAttemptService: OAuthLoginAttemptService,
    private val loginCookieService: LoginCookieService,
    private val pkceService: PkceService,
    private val profileCookieService: ProfileCookieService,
    private val userService: UserService,
    private val userSessionService: UserSessionService,
    private val sessionCookieService: SessionCookieService,
) {
    @Operation(summary = "Start Hub sign-in", description = "Sets a temporary login cookie and redirects to Hub.")
    @GetMapping(HUB_SIGN_IN_PATH)
    fun signIn(
        @Schema(
            description = "Relative frontend path to return to after login; unsafe values use /",
            example = "/search",
        )
        @RequestParam(required = false) returnTo: String?,
    ): ResponseEntity<Void> {
        val attempt = loginAttemptService.createLoginAttempt(returnTo)
        val loginCookie = loginCookieService.createLoginCookie(attempt)
        return ResponseEntity.status(HttpStatus.FOUND)
            .location(
                hubAuthenticationService.createAuthorizationUri(
                    attempt.state,
                    pkceService.createChallenge(attempt.codeVerifier),
                ),
            )
            .header(HttpHeaders.SET_COOKIE, loginCookie.toString())
            .cacheControl(CacheControl.noStore())
            .build()
    }

    @Operation(summary = "Complete Hub sign-in", description = "Creates a local session and redirects to the frontend.")
    @GetMapping(HUB_CALLBACK_PATH)
    @Timed(
        value = "klibs.auth.hub.callback",
        description = "Time spent processing a Hub callback, including rejected attempts",
    )
    fun callback(
        request: HttpServletRequest,
        response: HttpServletResponse,
        @Schema(description = "Signed state returned unchanged by Hub")
        @RequestParam state: String,
        @Schema(description = "Single-use authorization code returned by Hub")
        @RequestParam(required = false) code: String?,
        @Schema(description = "OAuth error returned by Hub instead of an authorization code", example = "access_denied")
        @RequestParam(required = false) error: String?,
    ): ResponseEntity<Void> {
        val attempt = when (val result = loginCookieService.validateAndConsumeLoginAttempt(request, response, state)) {
            null -> return badRequest()
            is OAuthLoginResult.Failure -> return redirect(result.redirectUrl, result.error)
            is OAuthLoginResult.Success -> result
        }
        if (error != null) {
            log.warn("Rejected Hub callback: oauth_error")
            val failure = if (error == ACCESS_DENIED_ERROR) OAuthLoginError.CANCELLED else OAuthLoginError.FAILED
            return redirect(attempt.redirectUrl, failure)
        }
        if (code.isNullOrBlank()) {
            log.warn("Rejected Hub callback: missing_code")
            return redirect(attempt.redirectUrl, OAuthLoginError.FAILED)
        }
        return completeLogin(attempt, response, code)
    }

    private fun completeLogin(
        attempt: OAuthLoginResult.Success,
        response: HttpServletResponse,
        code: String,
    ): ResponseEntity<Void> {
        val hubUser = try {
            hubAuthenticationService.authenticate(code, attempt.codeVerifier)
        } catch (exception: HubAuthenticationException) {
            return redirect(attempt.redirectUrl, OAuthLoginError.FAILED)
        }
        val user = userService.findOrCreate(ExternalUserIdentity(hubUser.id))
        val session = userSessionService.createSession(user)
        setSessionCookie(response, session)
        val profileCookie = profileCookieService.createProfileCookie(
            userId = user.id,
            displayName = hubUser.displayName,
            email = hubUser.email,
            avatarUrl = hubUser.avatarUrl,
        )
        response.addHeader(HttpHeaders.SET_COOKIE, profileCookie.toString())
        return redirect(attempt.redirectUrl)
    }

    private fun setSessionCookie(response: HttpServletResponse, session: CreatedSessionDTO) {
        val cookie = sessionCookieService.createSessionCookie(
            session.token,
            Duration.between(Instant.now(), session.expiresAt),
        )
        // Keep the login-cookie deletion alongside the new session cookie.
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString())
    }

    private fun redirect(url: String, error: OAuthLoginError? = null): ResponseEntity<Void> {
        val location = if (error == null) URI.create(url) else UriComponentsBuilder.fromUriString(url)
            .replaceQueryParam(SIGN_IN_ERROR_PARAMETER, error.parameterValue)
            .build(true)
            .toUri()
        return ResponseEntity.status(HttpStatus.FOUND)
            .location(location)
            .cacheControl(CacheControl.noStore())
            .build()
    }

    private fun badRequest(): ResponseEntity<Void> = ResponseEntity.badRequest()
        .cacheControl(CacheControl.noStore())
        .build()

    private companion object {
        val log = LoggerFactory.getLogger(HubAuthenticationController::class.java)
        const val SIGN_IN_ERROR_PARAMETER = "signInError"
        const val ACCESS_DENIED_ERROR = "access_denied"
    }
}
