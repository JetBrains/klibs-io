package io.klibs.core.user.dto

data class UserProfileDTO(
    val displayName: String? = null,
    val email: String? = null,
    val avatarUrl: String? = null,
) {
    override fun toString(): String = "UserProfileDTO(<redacted>)"
}
