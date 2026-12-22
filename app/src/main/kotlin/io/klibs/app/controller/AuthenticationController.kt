package io.klibs.app.controller

import io.klibs.app.api.CurrentUserResponse
import io.klibs.app.service.ProfileCookieService
import io.klibs.app.service.SessionCookieService
import io.klibs.core.user.service.UserSessionService
import io.klibs.integration.hub.configuration.properties.HubAuthenticationProperties.Companion.ENABLED_PROPERTY
import io.klibs.integration.hub.service.HubAuthenticationService
import jakarta.servlet.http.HttpServletRequest
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/auth")
@ConditionalOnProperty(ENABLED_PROPERTY, havingValue = "true")
class AuthenticationController(
    private val profileCookieService: ProfileCookieService,
    private val sessionCookieService: SessionCookieService,
    private val userSessionService: UserSessionService,
    private val hubAuthenticationService: HubAuthenticationService,
) {
    @GetMapping("/current-user")
    fun currentUser(
        @AuthenticationPrincipal principalUserId: UUID,
        request: HttpServletRequest,
    ): CurrentUserResponse {
        val profile = profileCookieService.readProfile(request, principalUserId)
        return CurrentUserResponse(
            userId = principalUserId,
            displayName = profile?.displayName,
            email = profile?.email,
            avatarUrl = profile?.avatarUrl,
        )
    }

    @PostMapping("/sign-out")
    fun signOut(request: HttpServletRequest): ResponseEntity<Void> {
        val response = ResponseEntity.noContent().location(hubAuthenticationService.createLogoutUri())
        val token = sessionCookieService.getSessionToken(request) ?: return response.build()

        userSessionService.deleteSession(token)
        val deletionCookie = sessionCookieService.createSessionCookieForDeletion()
        val profileDeletionCookie = profileCookieService.createProfileCookieForDeletion()

        return response
            .header(HttpHeaders.SET_COOKIE, deletionCookie.toString(), profileDeletionCookie.toString())
            .build()
    }
}
