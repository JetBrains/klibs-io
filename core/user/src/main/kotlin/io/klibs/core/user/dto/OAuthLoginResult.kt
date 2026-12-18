package io.klibs.core.user.dto

import io.klibs.core.user.enums.OAuthLoginError

sealed interface OAuthLoginResult {
    val redirectUrl: String

    data class Success(
        val codeVerifier: String,
        override val redirectUrl: String,
    ) : OAuthLoginResult

    data class Failure(
        override val redirectUrl: String,
        val error: OAuthLoginError,
    ) : OAuthLoginResult
}
