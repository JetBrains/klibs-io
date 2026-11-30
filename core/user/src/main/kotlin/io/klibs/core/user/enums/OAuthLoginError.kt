package io.klibs.core.user.enums

enum class OAuthLoginError(val parameterValue: String) {
    CANCELLED("cancelled"),
    FAILED("failed"),
    EXPIRED("expired"),
}
