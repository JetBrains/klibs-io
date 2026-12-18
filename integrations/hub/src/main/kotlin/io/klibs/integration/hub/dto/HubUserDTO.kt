package io.klibs.integration.hub.dto

/** Hub profile from userinfo. These fields must not be logged or persisted in the klibs DB. */
data class HubUserDTO(
    val id: String,
    val displayName: String?,
    val email: String? = null,
    val avatarUrl: String? = null,
) {
    override fun toString(): String = "HubUserDTO(<redacted>)"
}
